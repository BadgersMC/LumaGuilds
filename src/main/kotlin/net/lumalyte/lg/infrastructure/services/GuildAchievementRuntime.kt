package net.lumalyte.lg.infrastructure.services

import net.lumalyte.lg.application.persistence.MemberRepository
import net.lumalyte.lg.application.persistence.ProgressionRepository
import net.lumalyte.lg.application.services.GuildStallReadService
import net.lumalyte.lg.application.services.StallReadResult
import net.lumalyte.lg.domain.achievements.*
import net.lumalyte.lg.domain.values.SystemAward
import org.bukkit.Bukkit
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.java.JavaPlugin
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Server-thread adapter. Progress, claimed IDs and personal XP share Minecraft's player-data save. */
internal class GuildAchievementRuntime(
    private val plugin: JavaPlugin,
    private val members: MemberRepository,
    private val progression: ProgressionRepository,
    private val stalls: GuildStallReadService = GuildStallReadClient(),
    /** When each guild was founded; drives the guild-age advancements (REQ-225). */
    private val createdAt: (UUID) -> java.time.Instant? = { null },
    private val clock: () -> java.time.Instant = java.time.Instant::now,
    /**
     * Pays guild XP at most once per payout ID (REQ-227). Only PAID_NOW or ALREADY_PAID
     * acknowledges the intent; failure (including an ambiguous acknowledgement) is retryable.
     */
    private val guildXp: (guildId: UUID, amount: Int, payoutId: UUID) -> net.lumalyte.lg.domain.values.SystemAward =
        { _, _, _ -> SystemAward.FAILED },
    /**
     * REQ-300: where each member's last known playtime is kept between restarts. Required on
     * purpose: an in-memory default would let a wiring that forgets it silently re-read every
     * member's stats on each start.
     */
    playtimeStore: net.lumalyte.lg.domain.values.MemberPlaytimeStore,
    private val outbox: GuildXpOutbox,
    /**
     * REQ-302: whether [participant]'s completion may pay [guildId]'s advancement XP. Guild-wide goals
     * (level, playtime, members, age) have no single participant and are never checked.
     */
    private val xpEligibility: (participant: Player, guildId: UUID) -> net.lumalyte.lg.domain.values.AdvancementXpEligibility.Decision =
        { _, _ -> net.lumalyte.lg.domain.values.AdvancementXpEligibility.Decision.ELIGIBLE },
) {
    internal val playtime = GuildPlaytime(plugin, members, playtimeStore)
    /** True while a member is being caught up on join, so reward-free completions stay private (REQ-229). */
    private var joining = false
    /** Guild-wide payouts confirmed this run, so the ledger is not asked again every minute. */
    private val paidGuildXp = mutableSetOf<UUID>()
    private val key by lazy { NamespacedKey(plugin, "guild_achievements_v1") }
    val engine by lazy { GuildAchievementEngine(loadDefinitions()) }
    private val projection by lazy { GuildAchievementProjection(plugin, engine.definitions) }
    private val dirty = mutableSetOf<UUID>()
    private val localIntents = linkedSetOf<UUID>()
    private var retryCursor = ""
    private var nextOutboxWarning = java.time.Instant.MIN
    private val failed = mutableSetOf<UUID>()
    private val records = mutableMapOf<UUID, AchievementRecord>()
    private val reviewRequired = mutableSetOf<UUID>()
    private val ownershipReads = mutableSetOf<UUID>()

    fun start() {
        projection.register()
        playtime.start()
        plugin.server.pluginManager.registerEvents(GuildAchievementListener(this), plugin)
        runCatching { GuildAchievementCompanions(plugin, this).start() }
            .onFailure { plugin.logger.severe("Achievement companion state unavailable; core tracking remains active: ${it.javaClass.simpleName}") }
        plugin.server.scheduler.runTaskTimer(plugin, Runnable {
            retryGuildXp()
            Bukkit.getOnlinePlayers().forEach { player ->
                if (player.uniqueId in dirty) runCatching { flush(player) }
            }
            val byGuild = mutableMapOf<UUID, MutableList<Player>>()
            Bukkit.getOnlinePlayers().forEach { player ->
                memberships(player.uniqueId).forEach { guild -> byGuild.getOrPut(guild) { mutableListOf() }.add(player) }
            }
            byGuild.forEach { (guild, players) ->
                refreshStallOwnership(players.first(), guild)
                val totals = totals(guild)
                players.forEach { player ->
                    signal(player, "ROOT", guildId = guild)
                    signalTotals(player, guild, totals)
                }
                // After members are signalled, so a goal reached this minute is announced by its first completer.
                payStanding(guild, totals)
            }
            byGuild.values.flatten().distinctBy { it.uniqueId }.forEach { player ->
                read(player)?.let { projection.project(player, it) }
            }
        }, 100L, 1200L)
    }

    fun stop() {
        Bukkit.getOnlinePlayers().filter { it.uniqueId in dirty }.forEach { flush(it) }
        projection.close()
        playtime.stop()
    }

    private fun memberships(playerId: UUID): Set<UUID> = members.getGuildsByPlayer(playerId)
    /** Without an explicit origin, more than one eligible guild is ambiguous. */
    fun guild(playerId: UUID): UUID? = memberships(playerId).singleOrNull()
    fun commonGuild(actor: UUID, other: UUID): UUID? = memberships(actor).intersect(memberships(other)).singleOrNull()
    fun isMember(playerId: UUID, guildId: UUID): Boolean = guildId in members.getGuildsByPlayer(playerId)
    fun online(guildId: UUID): List<Player> = members.getByGuild(guildId).mapNotNull { Bukkit.getPlayer(it.playerId) }

    /** Let vanilla's join-time advancement reset finish before the first custom definition packet. */
    fun initializeAfterJoin(player: Player) {
        plugin.server.scheduler.runTaskLater(plugin, Runnable {
            if (player.isOnline) initialize(player)
        }, 20L)
    }

    fun initialize(player: Player) {
        playtime.record(player)
        read(player)?.let { if (it.pendingGuildXp.isNotEmpty()) localIntents += player.uniqueId }
        val guilds = memberships(player.uniqueId)
        if (guilds.isEmpty()) return
        joining = true
        try {
            read(player)?.let { record ->
                val pending = engine.pending(record)
                if (pending.completed.isNotEmpty()) deliver(player, record, pending, guildId = null) // Legacy personal progress has no origin guild.
            }
            guilds.forEach { guild ->
                signal(player, "ROOT", guildId = guild)
                val totals = totals(guild)
                // Catch up each real guild independently; the personal tree still has one record.
                payStanding(guild, totals)
                signalTotals(player, guild, totals)
            }
            read(player)?.let { projection.project(player, it) }
        } finally {
            joining = false
        }
        guilds.forEach { refreshStallOwnership(player, it) }
    }

    /** Existing ownership qualifies. Unavailable or late data never invents a purchase or an award. */
    internal fun refreshStallOwnership(viewer: Player, guildId: UUID) {
        if (!ownershipReads.add(guildId)) return
        runCatching { stalls.read(guildId, viewer.uniqueId) }.getOrElse {
            ownershipReads.remove(guildId)
            return
        }.whenComplete { result, error ->
            plugin.server.scheduler.runTask(plugin, Runnable {
                ownershipReads.remove(guildId)
                if (error == null && viewer.isOnline && isMember(viewer.uniqueId, guildId) &&
                    result is StallReadResult.Available && result.stalls.any { it.state in setOf("OWNED", "GRACE") }) {
                    online(guildId).forEach {
                        signal(it, "GUILD_STALL_OWNED", absolute = true, guildId = guildId)
                    }
                }
            })
        }
    }

    fun read(player: Player): AchievementRecord? = runCatching {
        check(Bukkit.isPrimaryThread())
        check(player.uniqueId !in failed) { "Achievement record is quarantined until reconnect/review" }
        records[player.uniqueId]?.let { return@runCatching it }
        val raw = player.persistentDataContainer.get(key, PersistentDataType.STRING) ?: return@runCatching AchievementRecord()
        val json = JSONObject(raw)
        require(json.getInt("schema") == 1)
        check(!json.optBoolean("reviewRequired", false)) { "Ambiguous XP delivery requires administrator review" }
        val counts = json.getJSONObject("progress")
        val progress = counts.keySet().associateWith { id ->
            val count = counts.getInt(id)
            require(count >= 0)
            engine.definitions.find { it.id == id }?.let { require(count <= it.goal) }
            count
        }
        AchievementRecord(progress, strings(json.getJSONArray("rewarded")), strings(json.getJSONArray("receipts")),
            json.optString("tracked").takeIf { it.isNotBlank() && it != "null" },
            if (!json.has("pendingGuildXp")) emptySet() else json.getJSONArray("pendingGuildXp").let { a ->
                (0 until a.length()).map { i -> a.getJSONObject(i).let { o ->
                    GuildXpIntent(UUID.fromString(o.getString("guild")), o.getString("node"), o.getInt("amount"))
                } }.toSet()
            }).also { records[player.uniqueId] = it }
    }.onFailure { error ->
        if (failed.add(player.uniqueId)) plugin.logger.warning("Guild achievements unavailable for ${player.uniqueId}: ${error.javaClass.simpleName}; retained data was not cleared")
    }.getOrNull()

    fun track(player: Player, id: String?): Boolean {
        if (memberships(player.uniqueId).isEmpty() || id != null && engine.definitions.none { it.id == id }) return false
        val before = read(player) ?: return false
        write(player, before.copy(tracked = id))
        flush(player)
        return true
    }

    fun signal(player: Player, type: String, target: String? = null, amount: Int = 1,
        absolute: Boolean = false, receipt: String? = null, guildId: UUID? = null) {
        if (!Bukkit.isPrimaryThread()) {
            // An unscoped delayed action cannot reconstruct the actor's membership at occurrence.
            if (guildId == null) return
            plugin.server.scheduler.runTask(plugin, Runnable { if (player.isOnline) signal(player, type, target, amount, absolute, receipt, guildId) })
            return
        }
        if (!player.isOnline) return
        // A stale explicit origin must not fall back to another membership.
        val origin = if (guildId == null) guild(player.uniqueId) else guildId.takeIf { isMember(player.uniqueId, it) }
        if (origin == null) return
        val before = read(player) ?: return
        val change = engine.advance(before, type, target, amount, absolute, receipt)
        if (change.record == before) return
        val event = if (type == "KOTH_CAPTURE") WinterFellOpeningXp.origin(type, receipt, clock()) else null
        deliver(player, before, change, origin, event)
    }

    private fun deliver(player: Player, before: AchievementRecord, change: AchievementChange, guildId: UUID?, opening: UUID? = null) {
        if (change.completed.isEmpty()) { write(player, change.record); return }
        val xp = change.completed.sumOf { it.personalXp }
        val oldXp = Triple(player.totalExperience, player.level, player.exp)
        var personalSaved = false
        try {
            val held = mutableMapOf<String, net.lumalyte.lg.domain.values.AdvancementXpEligibility.Decision>()
            val staged = mutableMapOf<GuildAchievement, GuildXpIntent>()
            val fallback = mutableSetOf<GuildXpIntent>()
            val payouts = change.completed.associateWith { node ->
                guildId?.let { guild ->
                    val decision = if (node.guildXp > 0 && payoutId(guild, node.id) !in paidGuildXp) eligibility(player, guild) else null
                    if (decision == net.lumalyte.lg.domain.values.AdvancementXpEligibility.Decision.UNKNOWN) warnUncheckable()
                    // Only a shared connection holds XP back: a player can't hide their own address, so an
                    // unreadable one means the proxy doesn't forward addresses, and must not stop all XP.
                    if (decision == net.lumalyte.lg.domain.values.AdvancementXpEligibility.Decision.SHARED) {
                        held[node.id] = decision
                        null
                    } else if (node.guildXp <= 0) null
                    else if (payoutId(guild, node.id) in paidGuildXp) SystemAward.ALREADY_PAID
                    else {
                        val intent = GuildXpIntent(guild, node.id, node.guildXp)
                        val ready = stage(intent, opening)
                        if (ready != null) staged[node] = ready else fallback += intent
                        SystemAward.FAILED // Never show money/XP until the ledger confirms it.
                    }
                }
            }.toMutableMap()
            // A confirmed event is recoverable before the personal claim is saved: normally in SQL;
            // if SQL is unavailable, its exact intent and personal XP are instead saved together in player.dat.
            val record = change.record.copy(pendingGuildXp = change.record.pendingGuildXp + fallback)
            write(player, record)
            if (xp > 0) player.giveExp(xp)
            flush(player)
            personalSaved = true
            staged.forEach { (node, intent) -> payouts[node] = settle(intent) }
            projection.project(player, record)
            change.completed.forEach { node ->
                val decision = held[node.id]
                val payout = payouts[node]
                val public = decision == null && (node.guildXp == 0 || payout != null) && broadcasts(payout, joining)
                announce(player, node, public, payout, staged[node]?.amount, withheld = decision)
                if (decision != null) plugin.logger.info(
                    "Held guild XP for advancement ${node.id} (guild $guildId, completed by ${player.uniqueId}): ${decision.name.lowercase()} connection")
            }
        } catch (error: Exception) {
            if (personalSaved) {
                // A display/provider failure cannot undo a confirmed player save. SQL retains any unpaid intents.
                plugin.logger.warning("Could not finish achievement feedback for ${player.uniqueId}: ${error.javaClass.simpleName}")
                return
            }
            // Only a verified unchanged XP outcome is retryable. Ambiguous outcomes retain claimed IDs.
            if (Triple(player.totalExperience, player.level, player.exp) == oldXp) {
                // Keep any locally retained decision, even if personal XP delivery needs review.
                val retained = records[player.uniqueId]?.pendingGuildXp ?: before.pendingGuildXp
                write(player, change.record.copy(rewarded = before.rewarded, pendingGuildXp = retained))
                runCatching { flush(player) }
            } else {
                reviewRequired += player.uniqueId
                runCatching { flush(player) }
            }
            failed += player.uniqueId
            plugin.logger.severe("Achievement delivery needs review for ${player.uniqueId}; no automatic replay: ${error.javaClass.simpleName}")
        }
    }

    /** [public] celebrates to the server (toast, chat, Discord); otherwise only this member is told. */
    private fun announce(player: Player, node: GuildAchievement, public: Boolean, payout: SystemAward?, paidAmount: Int?,
        withheld: net.lumalyte.lg.domain.values.AdvancementXpEligibility.Decision? = null) {
        if (public) projection.celebrate(player, node.id)
        player.sendMessage(net.kyori.adventure.text.Component.text(
            when (payout) {
                SystemAward.ALREADY_PAID -> "Guild achievement: ${node.title} (your guild earned this earlier)"
                SystemAward.FAILED -> "Guild achievement: ${node.title} (guild XP pending)"
                else -> "Guild achievement: ${node.title}"
            },
            net.kyori.adventure.text.format.NamedTextColor.GOLD,
        ))
        if (withheld != null) player.sendMessage(net.kyori.adventure.text.Component.text(
            "This didn't earn your guild XP: another guild member online now is on the same connection. " +
                "It will pay out when a member on a different connection completes it.",
            net.kyori.adventure.text.format.NamedTextColor.GRAY,
        ))
        node.messages.forEach {
            player.sendMessage(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(it))
        }
        if (public && payout == SystemAward.PAID_NOW && paidAmount != null) {
            player.sendMessage(net.kyori.adventure.text.Component.text(
                "+${"%,d".format(java.util.Locale.ROOT, paidAmount)} guild XP",
                net.kyori.adventure.text.format.NamedTextColor.GOLD,
            ))
        }
        if (node.personalXp > 0) {
            player.sendMessage(net.kyori.adventure.text.Component.text("+${node.personalXp} personal Minecraft XP"))
        }
    }

    fun shared(guildId: UUID, type: String, target: String? = null, amount: Int = 1,
        absolute: Boolean = false, receipt: String? = null) {
        if (!Bukkit.isPrimaryThread()) {
            plugin.server.scheduler.runTask(plugin, Runnable { shared(guildId, type, target, amount, absolute, receipt) })
            return
        }
        online(guildId).forEach { signal(it, type, target, amount, absolute, receipt, guildId) }
    }

    fun projectionAvailable(): Boolean = projection.available

    fun refreshProjection() { if (!projection.available) projection.register() }

    fun leave(player: Player) {
        runCatching { playtime.record(player) }
        if (player.uniqueId in dirty) flush(player)
        localIntents.remove(player.uniqueId)
        records.remove(player.uniqueId)
        failed.remove(player.uniqueId)
    }

    /** Guild-wide figures read from the guild itself rather than counted while a member is online. */
    /** [hours] is null while some member's stored playtime is still being read (REQ-300). */
    private data class GuildTotals(val level: Int?, val hours: Int?, val members: Int, val ageDays: Int?)

    private fun totals(guild: UUID): GuildTotals {
        val roster = members.getByGuild(guild)
        val hours = playtime.memberTicks(guild)?.let(::playHours)
        val age = createdAt(guild)?.let { java.time.Duration.between(it, clock()).toDays().coerceIn(0L, Int.MAX_VALUE.toLong()).toInt() }
        return GuildTotals(progression.getGuildProgression(guild)?.currentLevel, hours, roster.size, age)
    }

    @Volatile private var warnedUncheckable = false

    private fun warnUncheckable() {
        if (warnedUncheckable) return
        warnedUncheckable = true
        plugin.logger.warning("Guild advancement XP: a player's connection address can't be read (is the proxy forwarding " +
            "real addresses?). The shared-connection check is skipped for such players until this is fixed.")
    }

    private fun eligibility(player: Player, guildId: UUID): net.lumalyte.lg.domain.values.AdvancementXpEligibility.Decision =
        runCatching { xpEligibility(player, guildId) }
            .getOrDefault(net.lumalyte.lg.domain.values.AdvancementXpEligibility.Decision.UNKNOWN)

    /** Each guild is paid once per advancement; the XP ledger rejects a repeated payout ID. */
    /** Null when [node] pays no guild XP, so there is no ledger entry to tell a first from a repeat. */
    private fun payGuild(guildId: UUID, node: GuildAchievement): net.lumalyte.lg.domain.values.SystemAward? {
        if (node.guildXp <= 0) return null
        val id = payoutId(guildId, node.id)
        if (id in paidGuildXp) return net.lumalyte.lg.domain.values.SystemAward.ALREADY_PAID
        return stage(GuildXpIntent(guildId, node.id, node.guildXp))?.let(::settle) ?: SystemAward.FAILED
    }

    /** Each completed public Guild round has its own event ID, including each Blitz round. */
    internal fun awardKothWin(guild: UUID, event: UUID, amount: Int) {
        val node = "koth_win_" + event.toString().replace("-", "")
        val intent = GuildXpIntent(guild, node, amount)
        if (intent.id in paidGuildXp) return
        val pending = stage(intent)
        if (pending == null) {
            plugin.logger.severe("Could not queue $amount guild XP for KOTH event=$event guild=$guild payout=${intent.id}. Reconcile this win.")
            return
        }
        settle(pending)
    }

    private fun stage(intent: GuildXpIntent, opening: UUID? = null): GuildXpIntent? = try {
        if (opening != null && intent.node == WinterFellOpeningXp.NODE && intent.amount == 2500)
            outbox.stageOpening(intent, opening)
        else outbox.stage(intent)
    } catch (e: Exception) {
        warnPending(e)
        null
    }

    private fun settle(intent: GuildXpIntent): SystemAward {
        val result = if (intent.id in paidGuildXp) SystemAward.ALREADY_PAID else try {
            guildXp(intent.guild, intent.amount, intent.id)
        } catch (e: Exception) {
            warnPending(e)
            SystemAward.FAILED
        }
        if (result != SystemAward.FAILED) {
            paidGuildXp += intent.id
            try { outbox.acknowledge(intent) } catch (e: Exception) { warnPending(e) }
        }
        return result
    }

    /** One fallback player plus at most eight SQL receipts per minute, including when nobody is online.
     * Advancing by stable key prevents a permanently failing receipt from starving its neighbors. */
    internal fun retryGuildXp() {
        localIntents.firstOrNull()?.let { owner ->
            localIntents.remove(owner)
            val player = Bukkit.getPlayer(owner)
            val record = player?.let(::read)
            if (player != null && record != null) {
                val moved = record.pendingGuildXp.take(4).filter { stage(it) != null }.toSet()
                if (moved.isNotEmpty()) write(player, record.copy(pendingGuildXp = record.pendingGuildXp - moved))
                if ((record.pendingGuildXp - moved).isNotEmpty()) localIntents += owner
            }
        }
        try {
            val pending = outbox.page(retryCursor, 8)
            pending.forEach { settle(it) }
            retryCursor = if (pending.size < 8) "" else pending.last().id.toString()
        } catch (e: Exception) { warnPending(e) }
    }

    private fun warnPending(cause: Exception) {
        val now = clock()
        if (!now.isBefore(nextOutboxWarning)) {
            plugin.logger.warning("Guild advancement XP delivery is pending: ${cause.javaClass.simpleName}")
            nextOutboxWarning = now.plusSeconds(60)
        }
    }

    /** REQ-228: guild-wide goals pay the guild once it qualifies, even if members completed them earlier. */
    private fun payStanding(guildId: UUID, totals: GuildTotals) {
        engine.definitions.filter { node ->
            when (node.requirement) {
                "GUILD_LEVEL_UP" -> (totals.level ?: 0) >= (node.target?.toIntOrNull() ?: Int.MAX_VALUE)
                "GUILD_COMBINED_PLAYTIME" -> (totals.hours ?: -1) >= node.goal
                "GUILD_MEMBER_COUNT" -> totals.members >= node.goal
                "GUILD_AGE_DAYS" -> (totals.ageDays ?: -1) >= node.goal
                else -> false
            }
        }.forEach { payGuild(guildId, it) }
    }

    private fun signalTotals(player: Player, guildId: UUID, totals: GuildTotals) {
        totals.level?.let { signal(player, "GUILD_LEVEL_UP", it.toString(), guildId = guildId) }
        totals.hours?.let { signal(player, "GUILD_COMBINED_PLAYTIME", amount = it, absolute = true, guildId = guildId) }
        signal(player, "GUILD_MEMBER_COUNT", amount = totals.members, absolute = true, guildId = guildId)
        totals.ageDays?.let { signal(player, "GUILD_AGE_DAYS", amount = it, absolute = true, guildId = guildId) }
    }

    private fun write(player: Player, record: AchievementRecord) {
        records[player.uniqueId] = record
        if (record.pendingGuildXp.isNotEmpty()) localIntents += player.uniqueId
        dirty += player.uniqueId
    }

    private fun flush(player: Player) {
        val record = records[player.uniqueId] ?: return
        val json = JSONObject().put("schema", 1).put("progress", JSONObject(record.progress))
            .put("rewarded", JSONArray(record.rewarded.toList())).put("receipts", JSONArray(record.receipts.toList()))
            .put("tracked", record.tracked ?: JSONObject.NULL)
            .put("pendingGuildXp", JSONArray(record.pendingGuildXp.map {
                JSONObject().put("guild", it.guild.toString()).put("node", it.node).put("amount", it.amount)
            }))
            .put("reviewRequired", player.uniqueId in reviewRequired)
        player.persistentDataContainer.set(key, PersistentDataType.STRING, json.toString())
        player.saveData()
        dirty.remove(player.uniqueId)
    }

    private fun strings(array: JSONArray): Set<String> = (0 until array.length()).map { array.getString(it) }.toSet()

    private fun loadDefinitions(): List<GuildAchievement> {
        val raw = requireNotNull(plugin.getResource("guild-achievements.json")).bufferedReader().use { it.readText() }
        val array = JSONObject(raw).getJSONArray("nodes")
        return (0 until array.length()).map { i ->
            val n = array.getJSONObject(i)
            fun list(name: String) = n.getJSONArray(name).let { a -> (0 until a.length()).map { a.getString(it) } }
            GuildAchievement(n.getString("id"), n.optString("parent").takeUnless { it.isBlank() || it == "null" },
                n.getString("title"), list("description"), n.getString("requirement"),
                n.optString("target").takeUnless { it.isBlank() || it == "null" }, n.getInt("goal"),
                n.getInt("personalXp"), list("messages"), n.getString("category"), n.getString("icon"),
                n.getString("frame"), n.getFloat("x"), n.getFloat("y"), n.optInt("guildXp", 0))
        }
    }

    companion object {
        /** Stable per guild and advancement, so every member's completion maps to one ledger entry. */
        /** REQ-229: the guild's first completion is public; catch-ups and repeats are private. */
        fun broadcasts(payout: net.lumalyte.lg.domain.values.SystemAward?, joining: Boolean): Boolean = when (payout) {
            net.lumalyte.lg.domain.values.SystemAward.PAID_NOW -> true
            SystemAward.ALREADY_PAID, SystemAward.FAILED -> false
            else -> !joining
        }

        fun payoutId(guildId: UUID, nodeId: String): UUID =
            GuildXpIntent.payoutId(guildId, nodeId)

        /** Sum the guild's play ticks before flooring to whole hours (REQ-226 and REQ-300). */
        fun playHours(ticks: List<Long>): Int {
            val ticksPerHour = 72_000L
            val maxCountedTicks = Int.MAX_VALUE.toLong() * ticksPerHour
            var totalTicks = 0L
            for (value in ticks) {
                val memberTicks = value.coerceAtLeast(0L)
                if (memberTicks >= maxCountedTicks - totalTicks) return Int.MAX_VALUE
                totalTicks += memberTicks
            }
            return (totalTicks / ticksPerHour).toInt()
        }
    }
}
