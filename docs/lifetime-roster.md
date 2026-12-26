# Lifetime guild roster

Current guild members can open /g roster [page] or use the roster button on the members screen. Java uses a six-row inventory and Bedrock uses forms. Search by username, filter by current status or sort by newest join, first join or name. Former includes all nonmembers. Each player appears once. Select a player to see their membership periods, UTC dates, total time and departure reasons. A missing name falls back to the UUID.

## Implementation and access

Group visits by UUID before filtering or paging. Use live membership and bans for current status. Preserve the removal reason on each historical visit. Store the removal actor alongside the departure in the same transaction when available. Show Unknown for missing actors. Only guild members with MANAGE_MEMBERS can review the actor and append private kick or ban notes. Unbanning also requires lumaguilds.guild.ban and a separate confirmation that checks the ban again. Notes stay attached to the original visit. Avoid sensitive information because input can be logged.

## Persistence and review

Store changes to members and membership_history in one SQL transaction, then update the cache. The existing disband transaction already closes open periods. Distinguish bans from kicks through the persisted guild ban on removal. Preserve historical reasons when a ban is lifted. Recover missing open periods from current members at startup with the original join time and suppress retrospective recruit XP. Never invent a historical join or infer a departure reason from a missing player. Former members absent from all surviving records cannot be recovered. Older bans recorded as kicks retain their original labels. Bans of people who never joined do not create membership periods.

On 68bc7ab the direct SQL admission test expected one history row and found zero. Regression coverage includes separate periods, ban and kick notes, cross-guild isolation, disband, recruitment and membership cache integrity. SQLite tests use temporary databases. MariaDB and client acceptance are pending. No deployment.

## GUI verification

The initial duplicate-player regression returned three entries for two people. RosterIndex now groups before pagination. Tests exercise rejoining, overlapping periods, gaps, search, sorting, removal attribution and retained history after unbanning. The filtered Gradle run passed 111 tests with no skips and shadowJar succeeded. Evidence is in the guildxp job under outputs/guired.log and outputs/guifinal.log. Client checks still needed on Java and Bedrock include page navigation, closing input, permission loss and confirmation after a ban changes. The menu reads the guild history on open. Large guild latency has not been measured.
