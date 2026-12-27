# Guild Discord inbox port

Local reconciliation of submission e48e991e onto Nexus. Runtime registration defaults to off.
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
delivery still requires its own configured runtime. Only explicit registration can start the inbox and
Companion. These event handlers alone never start a bot.

All five new tests failed before wiring. After wiring they passed with an
intentionally failing sink, including denied and failed writes, a rejected
withdrawal, the no-perk case and preservation of webhook delivery. The first
local run passed 127 tests and both packaging checks. Four tests required
separate MariaDB or Market fixtures. See the local notices-green26 report.
Verify opt-in private channel routing and real provider failure in isolation
before enabling delivery.

## Local Nexus registration and rollout gates

The optional inbox requires both management and delivery, a working private
channel classifier, DiscordSRV and exactly `LUMAGUILDS_DISCORD_INBOX_ENABLED=true`.
Leave this switch unset during rollout until isolated provider testing is
complete. Webhook setup alone does not attempt to load the inbox. A successful
registration schedules a credential check. It does not prove a connected bot.
Inspect guild-bot-access.txt separately before enabling any pilot.

The dedicated worker pins the network plugin, JDA and link manager. A stale
provider prevents admission. The server thread verifies the original private
channels. A failed lookup invalidates the channel guard for the rest of that
runtime. Shutdown detaches the provider before invoking close. A partial
startup releases the attempted provider without removing the outgoing relay.

GuildInboxRegistrationTest initially reproduced two failures. A failed provider
close left a reference attached and a throwing channel lookup did not revoke
admission. The local suite uses fake providers to test those failures, duplicate
installation, lost admission, optional linkage errors and explicit opt-in.
It does not exercise a real JDA connection, command registration or a server
restart. The network account, command scope, private guild allowlist, role
hierarchy and account links must still be tested on an isolated setup.

The fork audit additionally exercises all 60 bundled achievements, receipt
retention beyond 90 days and the bot permission matrix. audit-check26.csv
records 165 passes and five POSIX skips on Windows. All five passed separately
with synthetic credentials on Jimfs (token-posix26.log). Native Linux file
permissions still require verification on the target filesystem.
The final registration selection passed 83 tests with no skips and both packaging checks.

## Paper 26.4.1 local integration

Keep webhook cleanup available on Java-only servers. Verify a migration twice on a healthy schema and recover missing claim tables without disturbing sibling rows. Run with synthetic data and no external delivery.

At b43aa265 Paper build 90 skipped GuildWebhookManagement because a synthetic callback required CustomFormResponse. GuildInboxRegistrationTest reproduced NoClassDefFoundError with Geyser libraries hidden. The form callback now lives outside the listener. The first corrected trial passed all nine checks but logged a needless SQLite repair. ClaimVerificationTest reproduced two false warnings. Validation now uses the same canonical claim table list for detection and repair, creates missing tables with idempotent DDL and leaves party_requests to its repository. The test drops each permissions table in turn and checks that an unrelated flag survives. Recreating an absent table cannot recover lost rows.

The final run passed 179 tests with no skips, both packaging gates and verifyProductionCommandCutover. The offline schema rehearsal used a SQLite backup of the first disposable boot. The second probe used the existing local database with no missing-table warning or LumaGuilds error. Both Paper and disposable SQL exited cleanly. Local review JAR SHA-256 ac0d72e9605cf93fc7ae5b8e8607d11260a8c1172b6db2ac199e6a486fbb0751.

With LuckPerms, RoseChat RC-4 and EnthusiaStaff in shadow migration, the probe saw one transfer and one disband cleanup registration. It checked four channel classifications, cancellation and empty audiences for synthetic legacy and Paper input, one next-tick delivery and replacement revocation. It called registered Guilds and RoseChat handlers in order on the main thread. This does not cover actual async player traffic, Staff interception, Discord delivery or Floodgate forms. External update and hash lookups failed in isolation. No production or client changes.
