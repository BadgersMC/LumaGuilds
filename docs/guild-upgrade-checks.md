# Guilds 264 upgrade checks

## Persisted guild state

Require guild ownership to survive claims schema repair, preserve named homes over an obsolete legacy mirror and prevent an access refresh from overwriting a newer level. Exercise an interrupted migration, edits after reopening and interleaved updates before changing the repository.

The SQLite regressions reproduced on the port before repair (migration32-red.log and migration32-race-red.log). Restore the missing team_id column and index when claims are enabled. Only consult the legacy mirror if no named homes exist. Apply the access flag to the latest cached value without resurrecting removed entries.

Review checked that the parent lock precedes the home read and that the legacy mirror still commits in the same transaction. Isolated checks passed 53 SQLite and 38 MariaDB tests. A synthetic e48e991e database retained all 45 rows over three cold opens with claims enabled, disabled, then enabled. All four rehearsal checks passed. See migration32-reopen.json and migration32-populated2.log. The combined gate33 build passed 212 tests and packaging checks. Local only. Real server data was not used.
