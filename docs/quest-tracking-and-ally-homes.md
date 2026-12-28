# Personal quest tracking and ally home moves

## Requirements and plan

Let a guild member pin one weekly quest or unpin it from /g quests.
Use the existing progress writes to update a personal boss bar, share counts
by guild, week and quest, and register cleanup with the runtime.
Route the command and both menu types through the same confirmation before
replacing an occupied ally home. Keep first placement immediate.

## Behavior and review

Right-click the inventory quest or use Pin or Unpin in Java details or
Bedrock forms. The bar turns green at the target and keeps showing the actual
count. Pins end on disconnect, permission or membership loss, expiry or quest
replacement. The scheduler checks the active set every five seconds while
tracking and does not poll individual progress records.

Moves capture the original destination, retain rank access, and recheck the
slot and service authorization at acceptance. Confirmation is single-use and
expires after 60 seconds. Deletion is unchanged.

## Verification

The initial tests caught immediate overwrites and missing tracking controls
(quest47-red.log and quest47-redpin.log). Wider checks caught a second startup
call and dynamic translation keys. Registration now uses the existing runtime
scheduler and all new keys are literal. No architecture baselines changed.

Gradle offline on Java 25, quest47-wide2.log. Quest, ally home, Nexus guild,
locale, language and architecture selections passed 382 tests with 29 skipped
across BankQuestContributionMariaDbTest, BankQuestRecyclingProbeTest and
BukkitQuestTargetProviderTest. Both production command checks and the runtime
and acceptance probe packaging checks passed.

Local only. Before rollout, exercise a shared quest with two clients, check
unpin and logout, and try cancel, accept and timeout for each ally home slot
on Java and Bedrock. No live client test or deployment performed.
