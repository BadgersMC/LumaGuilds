# Protect guild homes from stale guild saves

## Scope and plan

A guild description saved from an older snapshot must preserve the current main home, named homes and their rank restrictions. A stale edit must also leave deliberate deletions intact. Separate home mutations from general updates, check the expected map before changing it, then commit the legacy fallback and named rows together before publishing the cache change.

## Reproduction

SQLite probes on cdf9494 and 0811016 lost a newer main home after saving a description from a pre-home snapshot. The current-snapshot control preserved it. GuildHomeSnapshotSQLTest first failed on the stale description case with an empty map after reload. This demonstrates a loss mechanism. The sequence of events for report 534 remains unknown.

## Implementation and review

Based on b3779a1. Checked the general SQL update variants and the service calls for setting a home, removing one or all homes and editing rank access. Those explicit edits use updateHomes. Rename retains its transaction for grants, activations and outpost assignments. Rename and replacement share a repository lock. Cache updates preserve the latest home map during unrelated writes.

An injected insert failure exposed a second problem when iDB attempted rollback with a null connection. Home writes now own the JDBC connection through commit or rollback, as rename does. The regression checks both the cached result and a fresh repository read.

The expected-map check covers a single repository instance. Independent writers using another process or direct SQL remain outside that check. No schema migration, changes to ally homes, activation charges or restoration of historical data.

## Verification and deployment

On JDK 25 and Gradle 9.1.0, the SQLite regression suite passed all three cases. Four existing guild history and party assertions failed on CRLF input. A comparison of 1,861 files under src found only line-ending differences. On LF input, test and shadowJar succeeded with 3,093 passed, 115 skipped and zero failures. The development archive passed ZIP integrity checks and identifies itself as 3.0.70-SNAPSHOT.

The new tests are included in mariaDbRewardTest. MariaDB and in-game verification remain pending. This is a local development build only. The staged 3.0.69 artifact is unchanged.
