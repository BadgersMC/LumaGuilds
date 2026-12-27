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
