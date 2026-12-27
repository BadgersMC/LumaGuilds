# Invitations and prestige delivery on Nexus

1f9d2147 adapts e74f2791. Reads enforce a 24-hour deadline independent of the cleanup timer. A renewal updates the officer and name without awarding a second history credit. Preserve Apollo after persistence and deny blocked or banned targets without disclosing the cause. Both confirmation menus use the current guild name and permissions. 4b04d9e1 adapts c157e191 and deduplicates recipients across the two rosters.

Prestige delivery adapts 5aaa182b. Retry only an explicit HTTP 429 once within the bounded delay. Recheck the active destination and enabled state on the server scheduler. Do not log URLs or replay uncertain failures.

Four repository regressions failed initially in invite-red26.log. Five tests in invite-adjacent-red26.log reproduced stale guild names on both menus, party broadcast scope and a missing rate-limit retry. invite-legacy-red26.log reproduced deletion of two SQLite rows rather than one when legacy timestamps used a space.

guild-invite-verified26.log and db-invite-verified26.log document 146 passing selected tests, one passing isolated MariaDB contract and both packaging checks. Zero skips. Reopen, refresh, expiry, cleanup and original credit verified on both production schemas. The database shut down. HTTP fixtures used loopback. Verify destination rotation on an isolated server before rollout. No Discord or Minecraft client trials.
