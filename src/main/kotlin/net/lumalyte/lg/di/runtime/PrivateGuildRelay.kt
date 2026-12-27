package net.lumalyte.lg.di.runtime

import dev.rosewood.rosechat.RoseChat
import dev.rosewood.rosechat.api.RoseChatAPI
import dev.rosewood.rosechat.api.staff.ChannelClassification
import dev.rosewood.rosechat.hook.channel.rosechat.RoseChatChannel
import net.lumalyte.lg.LumaGuilds
import net.lumalyte.lg.infrastructure.services.*
import java.sql.Connection
import java.util.concurrent.Callable
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** A replacement, even with the same ID, has not been authorized by this runtime. */
internal class PrivateChannelGuard(
    private val original: Map<String, Any>,
    private val current: (String) -> Any?,
) {
    private val revoked = AtomicBoolean(false)
    fun active() = !revoked.get()
    fun verify(): Boolean {
        if (!active()) return false
        val matches = try {
            original.isNotEmpty() && original.all { (id, channel) -> current(id) === channel }
        } catch (_: RuntimeException) {
            false
        } catch (_: LinkageError) {
            false
        }
        if (!matches) revoked.set(true)
        return active()
    }
}

internal fun startPrivateRelay(
    plugin: LumaGuilds,
    settings: GuildWebhookStartupSettings,
    slot: GuildWebhookRuntimeSlot,
    connection: () -> Connection,
    onReady: (RoseChat, () -> Boolean) -> Unit,
): Boolean {
    val expected = settings.classifierOwner?.takeIf { it.isNotBlank() } ?: return false
    val rose = plugin.server.pluginManager.getPlugin("RoseChat") as? RoseChat ?: return false
    val staff = rose.staffService ?: return false
    val type = RoseChatChannel::class.java
    type.getDeclaredMethod("captureRenderedPrivateChatAdmission", RoseChatChannel.AcceptedPrivateChat::class.java)
    type.getDeclaredMethod("requiresPrivateLocalOnly")
    val required = LumaGuildsChannel.requiredChannels
    fun resolve(id: String): LumaGuildsChannel? {
        val channel = RoseChatAPI.getInstance().channelManager.getChannel(id) as? LumaGuildsChannel ?: return null
        val provider = channel.provider as? LumaGuildsChannelProvider ?: return null
        return channel.takeIf { provider.webhookSlot === slot && channel.channelType == required[id] }
    }
    val guard = PrivateChannelGuard(required.keys.associateWith { resolve(it) ?: return false }, ::resolve)
    fun ready(): Boolean = try {
        guard.active() && rose.isEnabled && staff.bridgeOwner.orElse(null) == expected &&
            required.keys.all { staff.classifyChannel(it) == ChannelClassification.PRIVATE }
    } catch (_: RuntimeException) {
        false
    } catch (_: LinkageError) {
        false
    }
    // ChannelManager uses a HashMap. Only read it on the server thread, never on the HTTP worker.
    val scheduler = plugin.server.scheduler
    fun verifyChannels(): Boolean {
        if (!ready()) return false
        val check = scheduler.callSyncMethod(plugin, Callable { guard.verify() })
        return try {
            check.get(500, TimeUnit.MILLISECONDS)
        } catch (_: java.util.concurrent.ExecutionException) {
            false
        } catch (_: java.util.concurrent.TimeoutException) {
            check.cancel(false)
            false
        }
    }
    val runtime = GuildWebhookRuntime.open(settings.delivery, settings.key, connection, ::ready) {
        GuildDiscordWebhookDispatch(GuildWebhookHttpDelivery(), verifyChannels = ::verifyChannels)
    } ?: return false
    if (!slot.install(runtime)) return false
    runtime.ingress.primeActivityRoutes()
    onReady(rose) {
        runtime.ingress.isAvailable() && rose.staffService === staff &&
            (!org.bukkit.Bukkit.isPrimaryThread() || guard.verify())
    }
    return true
}
