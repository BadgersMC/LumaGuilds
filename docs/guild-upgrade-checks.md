# Guilds 264 upgrade checks

## Persisted guild state

Require guild ownership to survive claims schema repair, preserve named homes over an obsolete legacy mirror and prevent an access refresh from overwriting a newer level. Exercise an interrupted migration, edits after reopening and interleaved updates before changing the repository.

The SQLite regressions reproduced on the port before repair (migration32-red.log and migration32-race-red.log). Restore the missing team_id column and index when claims are enabled. Only consult the legacy mirror if no named homes exist. Apply the access flag to the latest cached value without resurrecting removed entries.

Review checked that the parent lock precedes the home read and that the legacy mirror still commits in the same transaction. Isolated checks passed 53 SQLite and 38 MariaDB tests. A synthetic e48e991e database retained all 45 rows over three cold opens with claims enabled, disabled, then enabled. All four rehearsal checks passed. See migration32-reopen.json and migration32-populated2.log. The combined gate33 build passed 212 tests and packaging checks. Local only. Real server data was not used.

## Private bank replies

Require mutable chat to stay empty and cancelled even when another handler changes the message and restores recipients. Capture the reply once before suppression, then reapply suppression to the same Paper event at HIGHEST. Treat a legacy replay as already consumed even if cancellation changed.

Five regressions failed before the fix. The two-client Paper 26.4.1 trial on 63403965 also delivered a competing handler's replacement text to the observer. After the fix, the first trial stopped at the public chat control while Staff storage initialized. Waiting for migrations before joining resolved the fixture issue. With the gate33 JAR, all four prompts stayed blank and cancelled with zero recipients in both event phases. Public controls reached the observer before and after. Deposits of 25 and 15 and a single withdrawal of 17 moved the bank from 23 to 46. The unavailable provider caused no debit for 12. See client-wire33ready.log and paper27-wire33ready.log.

This protects ordinary routing. Plugins can still inspect immutable originals or signed content. The two loopback clients were unsigned and no live Discord delivery or staff spy audience was tested.

## Reopening existing claims

Use the shared timestamp reader for both MariaDB DATETIME values and legacy SQLite text. Before the change one SQLite case and two MariaDB cases failed. All four cases now pass on each engine, including reopening an ownership-checked update. See migration32-claim-{red,green}-{sqlite,maria}.log. Include this suite in the MariaDB task for future runs. Combined Gradle verification of this additional fix is pending.

## Persisting claim settings

The combined34 run reproduced one rejected-write cache failure on SQLite and the same failure plus three ON CONFLICT syntax failures on MariaDB. Two more tests per engine exposed premature removal of cached settings on rejected deletes. Treat duplicate settings as a no-op, propagate other errors and publish changes only after a successful SQL update. Review covered UUID text binding and all seven delete paths across two players and two claims. The isolated final tests passed 11/11 on each engine (migration32-delete-green-*.log).

## REQ-182 ally-home confirmations

An unsafe terrain confirmation must never grant access to another destination. Preserve the original source guild, host, slot, world and block, isolate the prompt from set-home and verify access at confirmation and after countdown. The ten-second override must still be valid at arrival. Late confirmations can therefore expire during travel. Safe visits also recheck the destination. Review confirmed the menu separately compares the selected home and applies the service policy. The command uses block coordinates for centered destinations.

The isolated Nexus harness recorded 16 failing dispatch tests and two further lookup failure cases (ally33-red.log and ally33-lookup-red.log). All 115 isolated checks passed afterward in ally33-green-c.log.

## REQ-176 quest discovery

The local Paper 26.4.1 comparison failed the old cave vine assertion in paper27-quest28b.log. Only kelp among these four tips is a farm crop under REQ-176. The corrected Paper probe in paper27-quest28c.log passed all four tip and segment checks. Align the two test expectations with the specified list. The three discovery and enchantment cases still require Paper item component support missing from MockBukkit. No quest generation changes.

## PR 264 CI dependency verification

Guilds uses ChannelClassification and AcceptedPrivateChat. All three upstream workflows pinned official RoseChat 17948312, which has neither type. The earlier local build used a paired dependency instead. The red source comparison is in rose36-red.log. Apply the fork's paired dependency steps to the current Nexus workflows, retain Java 21 for the dependency fallback and Java 25 for Guilds. Restore the documented discord-webhooks.enabled switch with a disabled default.

Verified the paired archive against its pinned SHA-256 and GitHub source 298c6434, an ancestor of RoseChat PR 12. The harness extracted a byte-identical JAR and rejected a corrupt fixture, intercepting the fallback before a source build. The exact dependency passed 257 selected tests with six conditional skips, both packaging checks and the production command gate. See pinned36.csv and bash36.log. Remote CI and the fallback source build remain unverified. This is a compile dependency only. The RoseChat server hold remains in force.

## Integration review for PR 264

Keep a delayed admin quick-chat reply bound to the guild that opened the prompt. Recheck access at submission even if the client bypasses the validation callback. AdminQuickChatPromptTest reproduced an unintended send after switching guilds. The isolated fix passed 18 checks including a same-ID rename and permission revocation.

Use the physical timestamp type of each XP table. A migrated MariaDB fixture rejected an epoch value for last_level_up and failed to read an existing DATETIME receipt. A direct progression save also failed on SQLite-specific syntax. GuildXpOutboxSQLTest covers replay, subsecond receipts, existing history and cleanup. ProgressionRewardRepositorySQLTest covers the direct save path and the recent level-up boundary. Keep the original creation timestamp across awards.

Before deployment, rehearse on a protected copy of the target database. Back up the ledger and measure the lock and disk impact of widening the original MariaDB experience_transactions.timestamp from DATETIME to DATETIME(3). This ALTER may rebuild the table. The migration preserves existing seconds but cannot recover previously discarded milliseconds. Verify historic and recent receipts before enabling payouts. Existing integer ledgers and SQLite keep epoch milliseconds.

CI runs the reward SQL suite once and retains its reports. Both claims modes run in the production command startup check. A dependency pin used to compile private chat does not authorize a RoseChat server update.
