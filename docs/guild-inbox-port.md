# Guild Discord inbox port

Local reconciliation of submission e48e991e onto Nexus. Runtime registration remains disabled.
Do not start a real bot during local tests.

## Required behavior

Linked Discord users may chat while offline in Minecraft. Preserve stream membership,
moderation, bidirectional links, channel generation checks, visibility and ignores.
Do not interpret a missing Bukkit player as permission to chat.

## Authorization

Capture the current Bukkit session on the main thread. Online senders must keep that
session and pass Bukkit's lumaguilds.guild.chat permission before and after moderation.
For an offline sender, load a missing LuckPerms user on the inbox worker with a two
second timeout. Both decisions read the same provider and cached user under static
server contexts. Require a positive result. Undefined permission, unavailable provider,
user eviction or a changed session drops the message. World-specific grants may not
apply offline. Verify effective grants on an isolated server before any rollout.

## Verification and outstanding gates

GuildInboxAccessTest covers revocation, disconnect and session replacement, missing
permissions, ban and mute, and Staff outages. GuildInboxOfflineTest exercises the
LuckPerms adapter with a fake provider. Companion tests cover policy and management.
These checks do not exercise a live JDA session or prove the entire inbound path.

Before enabling registration, verify provider identity through shutdown and reconnect,
credential file access, stale role cleanup, link and membership changes during queued
delivery, and exactly one private delivery with no public fallback. Verify the paired
RoseChat and Staff bridge on an authorized isolated server. Keep the existing RoseChat hold.

## Delivery checks

The worker repeats the SQL admission and both account lookups after moderation.
For DiscordSRV 1.28 the JDBC bypass methods query storage. Only cache lookups
run on the server thread. An expired cache entry drops the message.

GuildInboxDelivery consumes each callback once, snapshots unique recipient UUIDs
and checks recipient eligibility during fanout. Recheck sender authorization,
both cached links and provider identity before each send. Abort on provider
failure or revocation. A partial delivery is never retried. This is per-task
deduplication. The inbound filter separately handles repeated Discord events.

GuildInboxDeliveryTest uses fake links, audience, provider and private transport.
Still verify the real scheduler and provider lifecycle in isolation. In particular,
a database change outside this process after the worker check can be invisible to
local caches. Cache checks cannot promise atomicity across servers.

## Dedicated bot credentials and lifecycle

Use LUMAGUILDS_DISCORD_BOT_TOKEN or guild-chat-bot.token in the plugin data
directory. Explicit environment input takes priority, even when invalid.
The file must be a regular file with mode 0400 or 0600 and the same owner
as the data directory. The directory cannot be a symlink or writable by
group or others. Use the environment variable on non-POSIX filesystems.
Input is limited to 4096 bytes for files and 4096 characters for environment
values. Only a single printable ASCII token is accepted after trimming
surrounding spaces and line endings. Keep it distinct from the network bot.

The inbox serializes startup and shutdown. A partially started companion
is closed on failure. An active notice sink cannot be replaced. Client
shutdown still runs when cleanup fails. The lifecycle tests use fake resources
and token tests use synthetic data. Live JDA registration remains unverified.

## Rank reconciliation and reconnects

Guilds records a proposed role assignment before sending it to Discord. It
rechecks current membership, the paired server and both account links before
the request. A failed removal keeps the record and blocks a different rank for
that account. Other accounts can proceed. A failed acknowledgment leaves a
record for reconciliation after reconnect. Only tracked assignments are removed.

JDA status changes invalidate pending chat, webhook verification and role passes,
including when JDA reuses the same objects. A new pass can start after connection
recovery. This cannot cancel an already submitted Discord request.

CompanionRoleGrantsTest exercises SQLite, disposable loopback MariaDB, simulated
provider failure and reconnects. It does not connect to Discord or test actual JDA
event timing. Verify hierarchy, permission changes, deletion, unlinking, shutdown
and reconnect with two isolated guilds before enabling registration.

## Guild activity notices on Nexus

Only send notices after accepted applications, persisted invites, applied bank
transfers and level-up effects. Never include application answers, transaction
descriptions, invitee identity or moderation reasons. Member and progress events
can reach an active Companion sink with ordinary webhooks disabled. Webhook
delivery still requires its own configured runtime. Inbound Discord and Companion
startup remain disconnected. These handlers alone never start a bot.

All five new tests failed before wiring. After wiring they passed with an
intentionally failing sink, including denied and failed writes, a rejected
withdrawal, the no-perk case and preservation of webhook delivery. The first
local run passed 127 tests and both packaging checks. Four tests required
separate MariaDB or Market fixtures. See the local notices-green26 report.
Verify opt-in private channel routing and real provider failure in isolation
before enabling delivery.
