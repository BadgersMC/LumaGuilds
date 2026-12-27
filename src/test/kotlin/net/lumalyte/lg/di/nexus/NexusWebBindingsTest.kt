package net.lumalyte.lg.di.nexus

import com.google.gson.JsonParser
import com.sun.net.httpserver.HttpServer
import io.mockk.confirmVerified
import kotlinx.coroutines.cancel
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import net.badgersmc.nexus.core.NexusContext
import net.badgersmc.nexus.i18n.LangService
import net.lumalyte.lg.LumaGuilds
import net.lumalyte.lg.application.persistence.ClaimRepository
import net.lumalyte.lg.application.persistence.GuildGoldRepository
import net.lumalyte.lg.application.persistence.GuildListRepository
import net.lumalyte.lg.application.persistence.GuildRepository
import net.lumalyte.lg.application.persistence.KillRepository
import net.lumalyte.lg.application.persistence.LeaderboardRepository
import net.lumalyte.lg.application.persistence.MemberRepository
import net.lumalyte.lg.application.persistence.MembershipHistoryRepository
import net.lumalyte.lg.application.persistence.PrestigeHistory
import net.lumalyte.lg.application.persistence.PrestigeRepository
import net.lumalyte.lg.application.persistence.ProgressionRepository
import net.lumalyte.lg.application.persistence.PublicQuestCapture
import net.lumalyte.lg.application.persistence.PublicQuestSnapshotReader
import net.lumalyte.lg.application.persistence.QuestRepository
import net.lumalyte.lg.application.persistence.RewardOwnershipRepository
import net.lumalyte.lg.application.persistence.SpawnBannerRepository
import net.lumalyte.lg.application.services.BankService
import net.lumalyte.lg.application.services.ConfigService
import net.lumalyte.lg.application.services.GuildBannerService
import net.lumalyte.lg.application.services.HallThemeService
import net.lumalyte.lg.application.services.GuildDiscordProfileService
import net.lumalyte.lg.application.services.GuildListService
import net.lumalyte.lg.application.services.GuildPrestigeService
import net.lumalyte.lg.application.services.GuildService
import net.lumalyte.lg.application.services.LeaderboardService
import net.lumalyte.lg.application.services.MemberService
import net.lumalyte.lg.application.services.QuestService
import net.lumalyte.lg.application.services.RankService
import net.lumalyte.lg.application.services.RelationService
import net.lumalyte.lg.config.MainConfig
import net.lumalyte.lg.config.WebApiConfig
import net.lumalyte.lg.domain.rewards.AppliedPrestige
import net.lumalyte.lg.domain.rewards.PrestigeRecord
import net.lumalyte.lg.domain.rewards.RewardCatalog
import net.lumalyte.lg.infrastructure.listeners.SpawnBannerListener
import net.lumalyte.lg.infrastructure.persistence.guilds.RewardSqlTestFixture
import net.lumalyte.lg.infrastructure.persistence.migrations.PrestigeTombstoneSchema
import net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect
import net.lumalyte.lg.infrastructure.persistence.storage.Storage
import net.lumalyte.lg.infrastructure.services.GuildLeaderboardProjectionService
import net.lumalyte.lg.infrastructure.services.ProgressionConfigService
import net.lumalyte.lg.infrastructure.services.SeasonalEloCoordinator
import net.lumalyte.lg.infrastructure.services.SpawnBannerServiceBukkit
import net.lumalyte.lg.infrastructure.web.WebApiServer
import net.lumalyte.lg.infrastructure.web.handlers.GuildLeaderboardHandler
import org.junit.jupiter.api.Test
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.logging.Logger
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class NexusWebBindingsTest : RewardSqlTestFixture() {

    private val expectedNames = setOf(
        "guildLeaderboardProjectionService",
        "guildListService",
        "guildDiscordProfileService",
        "spawnBannerServiceBukkit",
        "spawnBannerListener",
        "guildLeaderboardHandler",
        "webApiServer",
    )

    private inline fun withContext(block: (NexusContext) -> Unit) {
        val context = NexusContext.create()
        try {
            block(context)
        } finally {
            context.close()
        }
    }

    private fun privateField(target: Any, name: String): Any? =
        target.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(target)

    @Test
    fun `registers the web and directory tranche by contract name`() = withContext { context ->
        val before = context.getBeanNames().toSet()
        context.registerWebBindings()
        val added = context.getBeanNames().toSet() - before

        assertEquals(7, expectedNames.size)
        assertEquals(expectedNames, added)
    }

    @Test
    fun `leaves other-tranche bindings alone`() = withContext { context ->
        context.registerWebBindings()
        val names = context.getBeanNames()

        listOf(
            // Nexus provides an Executor directly rather than a legacy named pool.
            "virtualThreadExecutor",
            // Owned by NexusQuestBindings / NexusProgressionBindings / NexusGuildCoreBindings / claims.
            "leaderboardService", "leaderboardRepository", "spawnBannerRepository", "guildListRepository",
            "killRepository", "seasonalEloCoordinator", "rewardOwnershipRepositorySQL",
            "guildBannerService", "guildService", "claimRepository",
        ).forEach { assertFalse(it in names, "unexpected bean $it") }
    }

    @Test
    fun `registration is lazy and touches no storage, configuration or plugin`() = withContext { context ->
        val storage = mockk<Storage<*>>()
        val config = mockk<ConfigService>()
        val plugin = mockk<LumaGuilds>()
        val claims = mockk<ClaimRepository>()
        context.registerBean("storage", Storage::class, storage)
        context.registerBean("configService", ConfigService::class, config)
        context.registerBean("plugin", LumaGuilds::class, plugin)
        context.registerBean("claimRepository", ClaimRepository::class, claims)

        context.registerWebBindings()

        // Strict mocks: config snapshots, schema init or plugin/scheduler access would be recorded.
        confirmVerified(storage, config, plugin, claims)
    }

    /** Every external dependency of the tranche, as inert mocks; no live Bukkit or database. */
    private fun registerDependencies(
        context: NexusContext,
        config: ConfigService,
        plugin: LumaGuilds,
        storage: Storage<*> = mockk(),
        prestige: PrestigeRepository = mockk(moreInterfaces = arrayOf(PrestigeHistory::class)),
    ) {
        context.registerBean("storage", Storage::class, storage)
        context.registerBean("prestigeRepository", PrestigeRepository::class, prestige)
        context.registerBean("membershipHistoryRepository", MembershipHistoryRepository::class, mockk<MembershipHistoryRepository>())
        context.registerBean("rewardCatalog", RewardCatalog::class, RewardCatalog.chapterTwo())
        context.registerBean("plugin", LumaGuilds::class, plugin)
        context.registerBean("configService", ConfigService::class, config)
        context.registerBean("langService", LangService::class, mockk<LangService>())
        context.registerBean("guildRepository", GuildRepository::class, mockk<GuildRepository>())
        context.registerBean("memberRepository", MemberRepository::class, mockk<MemberRepository>())
        context.registerBean("guildGoldRepository", GuildGoldRepository::class, mockk<GuildGoldRepository>())
        context.registerBean("killRepository", KillRepository::class, mockk<KillRepository>())
        context.registerBean("leaderboardRepository", LeaderboardRepository::class, mockk<LeaderboardRepository>())
        context.registerBean("progressionRepository", ProgressionRepository::class, mockk<ProgressionRepository>())
        context.registerBean("spawnBannerRepository", SpawnBannerRepository::class, mockk<SpawnBannerRepository>())
        context.registerBean(
            "rewardOwnershipRepository", RewardOwnershipRepository::class, mockk<RewardOwnershipRepository>(),
        )
        context.registerBean("guildService", GuildService::class, mockk<GuildService>())
        context.registerBean("memberService", MemberService::class, mockk<MemberService>())
        context.registerBean("rankService", RankService::class, mockk<RankService>())
        context.registerBean("relationService", RelationService::class, mockk<RelationService>())
        context.registerBean("guildPrestigeService", GuildPrestigeService::class, mockk<GuildPrestigeService>())
        context.registerBean("hallThemeService", HallThemeService::class, mockk<HallThemeService>())
        context.registerBean("guildBannerService", GuildBannerService::class, mockk<GuildBannerService>())
        context.registerBean("bankService", BankService::class, mockk<BankService>())
        context.registerBean("leaderboardService", LeaderboardService::class, mockk<LeaderboardService>())
        context.registerBean("seasonalEloCoordinator", SeasonalEloCoordinator::class, mockk<SeasonalEloCoordinator>())
    }

    @Test
    fun `projection service receives the claim repository when claims are enabled`() = withContext { context ->
        val claims = mockk<ClaimRepository>()
        registerDependencies(context, mockk(), mockk())
        context.registerBean("claimRepository", ClaimRepository::class, claims)
        context.registerWebBindings()

        val service = context.getBean<GuildLeaderboardProjectionService>()
        assertSame(claims, privateField(service, "claimRepository"))
        assertSame(service, context.getBean<GuildLeaderboardProjectionService>())
    }

    @Test
    fun `projection service resolves with a null claim repository when claims are disabled`() = withContext { context ->
        registerDependencies(context, mockk(), mockk())
        context.registerWebBindings()

        val service = context.getBean<GuildLeaderboardProjectionService>()
        assertNull(privateField(service, "claimRepository"))
        assertSame(service, context.getBean<GuildLeaderboardProjectionService>())
    }

    @Test
    fun `web handler and server snapshot web config once at first resolve`() = withContext { context ->
        val webConfig = WebApiConfig()
        val mainConfig = mockk<MainConfig>()
        every { mainConfig.webApi } returns webConfig
        val config = mockk<ConfigService>()
        every { config.loadConfig() } returns mainConfig
        registerDependencies(context, config, mockk())
        context.registerWebBindings()

        val server = context.getBean<WebApiServer>()
        val handler = context.getBean<GuildLeaderboardHandler>()
        assertSame(server, context.getBean<WebApiServer>())
        assertSame(handler, context.getBean<GuildLeaderboardHandler>())
        assertSame(handler, privateField(server, "guildLeaderboardHandler"))
        assertSame(webConfig, privateField(server, "config"))
        assertSame(webConfig, privateField(handler, "config"))

        // One snapshot per singleton (handler + server), exactly as the Koin graph; never per request.
        verify(exactly = 2) { config.loadConfig() }
    }

    @Test
    fun `registered web server exports the three authenticated feeds through production routes`() = withContext { context ->
        val config = mockk<ConfigService>()
        val webConfig = WebApiConfig(enabled = true, port = 0, bearerToken = "synthetic-web-fixture")
        every { config.loadConfig() } returns MainConfig(webApi = webConfig)
        val plugin = mockk<LumaGuilds>()
        every { plugin.logger } returns Logger.getLogger("NexusWebBindingsTest")
        every { plugin.server.pluginManager.isPluginEnabled("EnthusiaMarket") } returns false
        val prestige = mockk<PrestigeRepository>(moreInterfaces = arrayOf(PrestigeHistory::class))
        val history = prestige as PrestigeHistory
        val storage = openStorage()
        val player = UUID.randomUUID()
        val guild = UUID.randomUUID()
        val retired = UUID.randomUUID()
        val reachedAt = Instant.parse("2026-01-01T00:00:00Z")
        every { history.applied() } returns listOf(
            AppliedPrestige(PrestigeRecord(UUID.randomUUID(), retired, player, 1, "fixture-reward", reachedAt), 250L),
        )
        every { history.standings() } returns emptyList()
        storage.connection.connection.use { connection ->
            PrestigeTombstoneSchema.create(connection, mariaDb = storage.dialect == SqlDialect.MARIADB)
            connection.createStatement().use { sql ->
                sql.executeUpdate("CREATE TABLE members(player_id VARCHAR(36) NOT NULL, guild_id VARCHAR(36) NOT NULL)")
                sql.executeUpdate("CREATE TABLE guilds(id VARCHAR(36) PRIMARY KEY, name VARCHAR(80) NOT NULL, level INTEGER NOT NULL)")
                sql.executeUpdate("CREATE TABLE guild_banners(guild_id VARCHAR(36) NOT NULL, base_color VARCHAR(20), patterns TEXT, is_active INTEGER)")
            }
        }
        storage.connection.executeUpdate("INSERT INTO guilds VALUES (?,?,?)", guild.toString(), "Fixture guild", 42)
        storage.connection.executeUpdate("INSERT INTO members VALUES (?,?)", player.toString(), guild.toString())
        storage.connection.executeUpdate(
            "INSERT INTO ${PrestigeTombstoneSchema.TABLE} VALUES (?,?,?,?)",
            retired.toString(), "Retired fixture guild", 1, reachedAt.toEpochMilli(),
        )
        val quests = mockk<QuestRepository>(moreInterfaces = arrayOf(PublicQuestSnapshotReader::class))
        val reader = quests as PublicQuestSnapshotReader
        every { reader.readPublicQuestSnapshot() } returns PublicQuestCapture(week = null)

        registerDependencies(context, config, plugin, storage, prestige)
        val guilds = context.getBean<GuildService>()
        every { guilds.getGuild(retired) } returns null
        context.registerBean("questRepository", QuestRepository::class, quests)
        context.registerBean("questService", QuestService::class, mockk<QuestService>())
        context.registerWebBindings()

        val web = context.getBean<WebApiServer>()
        web.start()
        val running = privateField(web, "server") as HttpServer
        try {
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build().use { client ->
                fun get(path: String, authorized: Boolean = false): HttpResponse<String> {
                    val req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:${running.address.port}$path"))
                        .timeout(Duration.ofSeconds(5))
                    if (authorized) req.header("Authorization", "Bearer ${webConfig.bearerToken}")
                    return client.send(req.GET().build(), HttpResponse.BodyHandlers.ofString())
                }
                for (path in listOf("/api/community/prestige", "/api/community/guildquests", "/api/community/player-guilds?players=$player")) {
                    assertEquals(401, get(path).statusCode())
                }
                val hall = get("/api/community/prestige", authorized = true)
                val quest = get("/api/community/guildquests", authorized = true)
                val links = get("/api/community/player-guilds?players=$player", authorized = true)
                assertEquals(200, hall.statusCode(), hall.body())
                assertEquals(200, quest.statusCode(), quest.body())
                assertEquals(200, links.statusCode(), links.body())
                val archived = JsonParser.parseString(hall.body()).asJsonObject.getAsJsonArray("recent").single().asJsonObject
                assertEquals("Retired fixture guild", archived.get("name").asString)
                assertTrue(archived.get("disbanded").asBoolean)
                assertEquals("guildquests", JsonParser.parseString(quest.body()).asJsonObject.get("kind").asString)
                val membership = JsonParser.parseString(links.body()).asJsonObject.getAsJsonArray("items").single()
                    .asJsonObject.getAsJsonArray("guildMemberships").single().asJsonObject
                assertEquals(guild.toString(), membership.get("id").asString)
                assertEquals("Fixture guild", membership.get("name").asString)
                assertEquals(42, membership.get("level").asInt)
            }
            verify(exactly = 1) { history.applied() }
            verify(exactly = 1) { reader.readPublicQuestSnapshot() }
        } finally {
            web.stop()
            (running.executor as ExecutorService).shutdownNow()
        }
    }

    @Test
    fun `guild directory borrows the Nexus virtual-thread executor and rejects work after shutdown`() {
        val context = NexusContext.create(classLoader = javaClass.classLoader)
        try {
            context.registerBean("guildListRepository", GuildListRepository::class, mockk<GuildListRepository>())
            context.registerBean("guildRepository", GuildRepository::class, mockk<GuildRepository>())
            context.registerBean("configService", ConfigService::class, mockk<ConfigService>())
            context.registerBean(
                "progressionConfigService", ProgressionConfigService::class, mockk<ProgressionConfigService>(),
            )
            context.registerWebBindings()

            val directory = context.getBean<GuildListService>()
            assertSame(directory, context.getBean<GuildListService>())
            val executor = privateField(directory, "asyncExecutor") as Executor
            assertTrue(CompletableFuture.supplyAsync({ Thread.currentThread().isVirtual }, executor)
                .get(5, TimeUnit.SECONDS))

            requireNotNull(context.scope).cancel()
            assertFailsWith<RejectedExecutionException> { executor.execute {} }
        } finally {
            context.close()
        }
    }

    @Test
    fun `spawn banner service, listener and discord profile resolve as singletons without Bukkit`() =
        withContext { context ->
            registerDependencies(context, mockk(), mockk())
            context.registerWebBindings()

            val banners = context.getBean<SpawnBannerServiceBukkit>()
            assertSame(banners, context.getBean<SpawnBannerServiceBukkit>())
            val listener = context.getBean<SpawnBannerListener>()
            assertSame(listener, context.getBean<SpawnBannerListener>())
            assertSame(banners, privateField(listener, "service"))

            // The Bukkit name resolver is a callback; construction must not invoke it.
            val profiles = context.getBean<GuildDiscordProfileService>()
            assertSame(profiles, context.getBean<GuildDiscordProfileService>())
        }
}
