# Guilds PR 264 command reconciliation

The Nexus command must distinguish a locked second slot, missing MANAGE_HOME, locked Ally Homes and an actual lookup or save failure. Preserve service-level enforcement. Verify by dispatching through Brigadier before and after restoring the missing checks.

At 1f3603cf the new dispatch test failed because the permission message was never requested. The updated handler checks the selected slot, current permission and reward before reading location. Service rejection and check exceptions use a neutral retry message. The test also proves no early read or write and a successful second-slot save.

All 95 focused tests passed without skips (ally-green28.csv). The command cutover and both packaging tasks passed. Local only.

GuildRepository and GuildServiceBukkit already implement conditional home edits and rename. Nexus registers scheduling and listeners separately from LumaGuilds.kt. The NexoEmojiService logo shortcut change in c866cae4 affects nametags and remains deferred.
