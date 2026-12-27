# Enthusia Guild Companion

## Phase 1

The dedicated guild bot supplies private, linked-account views and optional
Minecraft-to-Discord rank sync. The existing DiscordSRV application stays private.
Keep the bot credentials and gateway settings in [guild chat setup](discord-guild-inbox.md).
Discord guild installation must support bot and application commands. The bot
registers global commands on its own application. Allow time for propagation.

### Restricted rollout

At startup the plugin reads `plugins/LumaGuilds/guild-bot-access.txt`.
Use one `guild=<Minecraft guild UUID>` or `owner=<Minecraft player UUID>`
per line. Either match permits the guild, subject to existing ownership,
membership and Discord checks. A file containing only `all` allows a public
rollout. Missing, empty or invalid files deny bot access for every guild.

This controls in-game invites, pairing, views, role sync and Discord-to-game
delivery, including existing pairings. Existing one-way webhook delivery
remains available. Discord installation alone confers no guild access.
Changes take effect on the next normal startup.

### Connect a guild

1. Use /link on SMP. The Minecraft owner opens /g webhook and chooses Invite Bot.
2. Install the dedicated bot without Administrator. Restrict its channel access.
3. As the linked guild owner with Manage Server, run /guild setup. Confirm the
   guild name with Connect guild. Each Discord server pairs to one Minecraft
   guild and vice versa. No chat or role grants are enabled by pairing.
4. Optionally grant the bot Manage Roles. Keep its highest role below staff
   and privileged roles, above its cosmetic roles. The owner also needs Manage
   Roles to enable sync. Use Enable role sync and Refresh to check progress.
5. For chat, separately connect a private webhook and enable two-way delivery
   in Minecraft. Disconnecting the companion does not change that consent.

### Member commands

- /guild info shows guild level, total XP, vault gold, member and visible online counts.
- /online excludes hidden staff and vanished players.
- /roster lists current names and ranks. Only the Minecraft owner can open Lifetime.
  It includes recorded former members and their latest departure category.
  Rejoining restores the current rank. Removal notes stay in game.

Replies are ephemeral. Each click rechecks the account link, server and guild.
A missing name uses a short identifier. Historical records are limited to data
already captured by the Minecraft roster.

### Operations

Every pass removes obsolete tracked grants first and checks up to 25 linked
accounts per server in rotation. Passes run 60 seconds after the last finishes.
A setup change also requests reconciliation. The bot creates zero-permission
roles keyed by Minecraft rank ID. Never repurpose them for moderation or grants.
It ignores unrelated roles and refuses roles with channel overrides.
Changing rank, leaving, unlinking, disabling sync, transferring ownership or
disbanding causes tracked grants to be reconciled. Keep the bot installed
with Manage Roles until assignments are removed. Empty role definitions remain.
A removed bot cannot clean up Discord assignments. Remove those manually if
necessary. Permissions and Discord outages can delay cleanup.

### Acceptance checks

Use two isolated test servers and two linked guilds. Verify private setup,
denied cross-guild requests and stale buttons, current and lifetime pagination,
hidden presence, level and balance parity, role promotion and revocation after
unlink and restart. Test permission loss and recovery, owner transfer, disband
and disconnect. Existing webhook messages should continue exactly once.

## Phase 2

The pilot allowlist still applies. Run these commands in the paired Discord server.
Use the linked Minecraft owner with Manage Server for all configuration.
Pairing alone enables no channel posts, voice grants or new permissions.

| Command | Result |
|---|---|
| `/guild roster` | Current ranks and visible online status. Hidden staff appear offline. |
| `/guild history` | Owner-only membership periods, including departures and returns. No notes. |
| `/guild stats` | Level, XP, vault balance, counts and public guild KOTH wins when available. |
| `/guild leaderboard` | Top ten current members by positive net gold from bank history, after withdrawals and fees. |
| `/guild alerts topic:dashboard enabled:true` | Post a dashboard here and edit it about once a minute. |
| `/guild brand color:#FF9900 name:Enthusiast` | Change the title and accent. Omitted values are preserved. Use name:reset for the guild name. |
| `/guild voice enabled:true` | Create a private voice room. Members request access with `/guild voice`. |

### Image branding

The paired owner can set a thumbnail and a wide image for dashboard and activity embeds.
Use `/guild brand logo:https://cdn.example.org/logo.png banner:https://cdn.example.org/banner.jpg`
with your own direct public HTTPS links (PNG, JPEG, WebP or GIF, up to 120 characters each,
without query strings). Use `logo:reset` or `banner:reset` to clear one. Discord loads the images.
The bot account avatar, profile banner and webhook chat identity stay unchanged.

### Activity feeds

Run `/guild alerts` in a private text channel you manage. Pick one destination per
topic. Everyone with channel access can see the posts, including unlinked users.
Review role permissions before enabling. Deny View Channel for everyone by
default and grant the bot View Channel, Send Messages and Embed Links.
Avoid DiscordSRV bridges, the console and duplicate activity webhooks.

- members covers guild joins, departures, removals, rank changes and renames.
- presence covers visible SMP logins and logouts. Run `/guild alerts topic:presence enabled:true`
  in the private destination. This feed starts disabled. Wait five seconds for join visibility
  to settle. Hidden joins, hidden quits and sessions shorter than the delay are suppressed.
  Test a normal session and a vanished session with a second account before wider rollout.
- bank reports deposited and withdrawn gold without transaction descriptions.
- progress reports levels, unlocked perks and prestige.
- koth announces public starts and the paired guild's wins.
- invites and applications report new activity without names or answers.
- dashboard includes vault balance and visible online count.

Use enabled:false to stop a topic. Existing posts remain. Disable and enable
the dashboard again if its message was deleted. Delivery is best effort.
Check `/guild setup` for routes. A new pairing starts with empty settings.

### Voice access

The owner and bot need Manage Channels and Manage Roles to enable voice.
The bot needs Connect. Keep Administrator off. Leave the room's permission
overrides under bot control. The bot checks tracked access approximately once
per minute. Disable with `/guild voice enabled:false` before uninstalling.
Channels stay in place. Check overrides manually if you remove the bot or
change its permissions before cleanup. Discord administrators retain access.

### Pilot checks after restart

Check the global commands after Discord propagates them. Compare the dashboard
with in-game stats, test an unlinked account and a vanished member, then move
a feed and verify only the new channel receives activity. Confirm voice access
is revoked after leaving. Verify a non-pilot guild cannot pair or configure a feed.

## Phase 3

Use the existing pilot pairing and /link. Commands reply privately. Minecraft
guild rank permissions control access. Discord roles alone grant no authority.

- `/guild applications` requires MANAGE_RECRUITMENT. Read pending answers and
  offer membership or deny. An offer leaves admission and fee confirmation in game.
- `/guild promote`, `/guild demote` and `/guild kick` require MANAGE_MEMBERS.
  Choose a linked Discord user below your rank. Confirm within 60 seconds.
  Rank changes move one step and cannot reach your own rank or ownership.
  Kick removes the Minecraft membership only.
- `/guild poll question minutes` and `/guild event title utc` require
  SEND_ANNOUNCEMENTS. Polls last 1 minute to 7 days. Schedule events up to
  365 days ahead in UTC using YYYY-MM-DD HH:mm. Discord displays local times.
- Members use `/guild polls` and `/guild events` to browse newest first,
  vote or RSVP. One response per linked Minecraft account can change until
  the deadline. Disconnecting hides old posts from future installations.
- The owner can use `/guild alerts topic:community enabled:true` in a private
  channel for new posts, results and event starts. Notices are best effort,
  checked about once per minute with a ten-minute catch-up window.
- `/guild audit` requires VIEW_AUDIT_LOGS. It records bot moderation,
  application decisions and post creation for the Minecraft guild. Answers
  and individual votes stay out of this log. Check pending or unconfirmed
  actions in game before retrying.

After restart, test a denied member, a valid offer, a cancelled kick, a
changed vote, an event start and a private audit read in the pilot guild.
