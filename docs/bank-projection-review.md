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

## Bank view lifetime and asynchronous chat

REQ-307 must consume one private reply and reopen the bank without stacking listeners. A pending transfer must stay with the view and guild that requested it. Exercise the custom slots with the account and SQLite fixture, including menu changes between submission and scheduler execution. Check the resulting JAR on local Paper.

At 6a96a4a9 the first deposit increased the menu quit listener count from one to two. Rebinding retained a queued chat withdrawal, and a pending quick deposit consumed all 40 fixture items after rebinding. The shared chat listener now owns disconnect cleanup. Closing the bank stops its animations and invalidates scheduled quick operations. Rebinding also revokes this menu's pending prompt without clearing a replacement handler.

The expanded test dispatches InventoryClickEvent through ChestGui.click because the global InventoryFramework adapter did not survive switching MockBukkit servers across the suite. The fixture now returns its real guild on service refresh. A 40-gold deposit, cancel, malformed grouping and 1_000 withdrawal left 40 guild gold and 1,000 personal gold from an initial 1,000 and zero. Both rebind tests passed. All 69 targeted tests ran without skips. Both packaging checks and the command gate passed.

Paper 26.4.1 build 90 ran 23 local probe assertions with synthetic players and external delivery disabled. The JAR SHA-256 was e2bcea2c23eb709bfad5969bc70e46de1efeeba1841f71686999fb521750e1d5. Bukkit dispatched paired legacy and modern events and a standalone modern event from asynchronous tasks. Guilds, Staff and RoseChat listeners were installed. Audiences were cleared, both paths were canceled and each input produced one main-thread callback. This did not exercise a signed player packet or external delivery.

Three MockBukkit discovery tests cannot read default item components. An initial direct Paper comparison exposed an outdated assertion that expects all vine tips as harvest quests. The current REQ-176 allowlist and QuestTargetPoolTest require farm crops. A separate probe verified 1,415 discovered targets, kelp eligible, other tested vines excluded, body segments omitted, legacy enum constants present, and expected enchant and mining eligibility. The skipped tests remain skipped. No gameplay changes were made for quests.

## Private bank input across ticks

REQ-307 requires a private amount to reach only its original handler. Exercise a main-thread callback between legacy and modern chat, replace the prompt between priorities, then open a different inventory before a queued transfer runs.

At f6a95fa4 a delayed modern event reached the party preference lookup after a withdrawal completed. A replacement handler received the previous amount. Opening another inventory still debited 500 from a 1,000 balance. The tests establish a potential disclosure path, not a confirmed message to live players.

The chat listener now keeps weak references on the dispatch thread for the current legacy player and modern event. Party routing checks line ownership even after the pending callback is removed. This assumes Paper's same-worker event sequence and inherited cancellation, as inspected in build 90 ChatProcessor. Independent modern chat still works. Successful inventory opens supersede bank input only. Denied opens, unrelated input and explicit cancel retain their prior behavior.

The first mock viewer check and the synthetic inventory needed real event data. The final 100 focused tests passed without skips, including a real Paper viewer set and control cases for ordinary chat and unrelated prompts. Command cutover and both packaging gates passed. All 27 local Paper 26.4.1 checks passed against SHA-256 e11cff85b4fc1f6a8c4a4bf2d470e74b82f8982f9ee7a02e8663801c5e6d75e3. The synthetic probe forced a main-thread round trip and installed a replacement prompt before dispatching the canceled modern event. The replacement stayed available and accepted the next independent message. The registered inventory listener was exercised directly with accepted and denied events. Both local services shut down. No live player, external Discord, pack or production test was run. The previous full primary and MariaDB results apply to f6a95fa4.
