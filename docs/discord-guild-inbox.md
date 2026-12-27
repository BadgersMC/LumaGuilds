# Discord guild chat

## Scope and setup

Guild, mod and admin chat each require separate opt-in for replies. Ally chat stays outbound only.
The sending guild must opt into ally sharing. Its own webhook and each configured ally receive
a copy. An ally without a webhook receives none and no longer blocks configured destinations.
An alliance change or a captured route change invalidates queued copies.
Keep DiscordSRV private for account links. The separate bot runs within
LumaGuilds, reusing the JDA library without sharing a session or listeners.
Outgoing messages still use the encrypted webhook.

1. Create a dedicated public Discord application with Guild Install, bot scope,
   zero requested permissions, no OAuth code grant and
   [Message Content](https://docs.discord.com/developers/events/gateway#message-content-intent).
   Supply its raw token privately via LUMAGUILDS_DISCORD_BOT_TOKEN or a
   server-only `plugins/LumaGuilds/guild-chat-bot.token` before startup.
   Never use the network token or put secrets in chat, source or logs.
   Missing configuration disables invites and inbound messages. Check for
   "Dedicated guild chat bot connected." after startup.
2. The owner opens `/g webhook` and clicks Invite Bot or shares Copy Link
   with someone who has Manage Server. Restrict inherited @everyone access.
   Administrator permission blocks the relay.
   Deny View Channel to @everyone and grant it to the bot and intended members
   in a dedicated private text channel. Setup and inbound delivery require this
   privacy setting. Making the channel public pauses inbound chat. Restrict
   other roles separately. Outbound webhook delivery is independent. Do not map the
   channel to DiscordSRV game chat or the console. Tell participants that
   ordinary text from linked guild members will be visible in Minecraft.
3. The Minecraft guild owner uses `/link` and must have Manage Channels there.
   Connect the guild chat webhook via `/g webhook guild connect` in the private
   form. Keep the URL secret. Enable inbound with `/g webhook guild twoway`.
   Check the channel ID in `/g webhook`. Never move a connected webhook in
   Discord without first turning off inbound. Reconnect after moving.
4. For officer channels create separate private Discord channels. Deny View Channel to
   everyone except the bot and intended officers. Review custom role overrides separately.
   Run `/g webhook mod connect` followed by `/g webhook mod twoway`. Repeat with `admin`.
   Use `oneway` for the selected stream to disable replies. A channel cannot bind twice.
   Both sender and recipient must be current guild members. Mod chat requires the owner,
   MODERATE_CHAT or MANAGE_MEMBERS. Admin chat requires the owner or GUILD_ADMIN_CHAT.
5. Each sender uses `/link` on SMP once. Post ordinary messages in that
   channel even while offline in Minecraft. Only online guild members with
   guild chat visible who have not ignored the sender receive the message.
   The prefix identifies Discord and the linked Minecraft name.

One line up to 256 UTF-16 units, one message per sender per 1.5 seconds.
Messages with attachments are dropped, including captions. No edits, commands beginning with slash or !, bot messages, webhook
echoes, chat replay or cross-guild broadcasts. Outages and slow checks drop
messages. Discord handles server-side filtering. The inbound bridge checks
guild, Bukkit and RoseChat restrictions plus Staff Discord preflight and current UUID
sanctions (BAN, NETWORK_BAN, NETWORK_IDENTITY_BAN, MUTE and PUBLIC_MUTE). A failed
or unavailable Staff lookup drops the message. The read-only adapter depends on Staff
fa355ee4 storageValue and sanctionLookup signatures. Recheck on Staff upgrades. It delivers
literal components. It does not simulate player chat or run public chat filters.

## Review and recovery

The bot resolves the stored webhook through Discord's HTTPS endpoint only at
setup. The binding stores a channel ID, encrypted route revision and random
generation. The listener filters unrelated channels before resolving links.
The worker verifies membership and consent before and after moderation.
Replacement, disconnect, disband and ownership transfer invalidate the route.

Run `/g webhook guild oneway` to stop inbound and preserve outgoing delivery.
Disconnect to stop both. No existing route is opted in by migration.
After normal startup verify the dedicated bot connection, then use a consenting
test guild to check one message each way, an unlinked sender, ignored sender,
muted sender, a different guild, visibility off, and the one-way switch.
