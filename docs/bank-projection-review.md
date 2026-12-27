# Guilds 264 regression review

## Bank chat and menus

REQ-307 requires private custom deposits and withdrawals that follow the same banking path as preset amounts. A replacement prompt or disconnect must invalidate an already queued callback. A Paper event paired with a legacy event must stay private and execute at most once.

Before the fix a queued 500 withdrawal reduced the fixture account from 1,000 to 500 after replacement. The paired Paper event was not cancelled and malformed 1,2 became 12. Each prompt now belongs to one Player instance. A queued reply retains the claim until the main thread removes the exact prompt. Party chat checks ownership during that interval. Cancellation, re-entry and simultaneous delivery share this path. A withdrawal or deposit supplies its own feedback. Group separators must be consistent and followed by groups of three digits.

The integration test expects all three deposit controls to stay out of the physical gold adapter, including slot 11 for the wallet. The English locale has the missing guild admin permission and literal admin toggle messages. Removed obsolete quick-chat help and the former anvil read error. No change to the localization baseline.

## Projection lifecycle

Register cleanup before startup can fail. When a projection stops, queued work can no longer publish banner updates or Mastery standings to another schedule. An already running database write cannot be cancelled by this guard. The banner wiring test checks the Mastery callback and banner update path together.

## Local evidence

The first full run had 5 failures across localization, spawn banner wiring and wallet control coverage. Added 6 failing regression cases for private banking, parsing, stale updates and rollback. After implementation 144 targeted tests passed without skips. Both claims modes and both packaging checks passed. See full-guild27.log, bank-schedule-red2-27.log and bank-schedule-green27.csv in the test job.

The chat tests use MockBukkit and explicit legacy and Paper callbacks. Check real event order with paired RoseChat and party chat in isolation, including rapid submissions and reconnects. No live transfer, artwork change or deployment was performed.

## Follow-up review

At aa0be1e9 the main suite passed 3,783 tests with 16 skips. The separate MariaDB suite passed all 236 contracts, including both relations schema checks. The MariaDB-only bank fence ran under BankQuestContributionMariaDbTest. The nine POSIX cases passed separately on Jimfs. Three MockBukkit quest tests and an offline schema rehearsal still need fixtures.

Two follow-up regressions reproduced overlapping reconciliations and stale banner refreshes after stop. Hold one writer lock across schedule generations and scope each banner callback to its own active refresh. The final selection passed all 272 tests and both command modes, runtime packaging and acceptance probe packaging. Full-suite and targeted results refer to successive revisions.
