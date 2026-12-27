# LumaGuilds â€” Tasks (SPEAR)

Every task carries exactly one tag (`TDD` / `DOC` / `INFRA`), a `References:` line, and an `Evidence:` block that MUST be filled with real source citations before any downstream SPEAR phase runs on it.

- [~] **LIVE-ACCEPTANCE-PROBE** Separate opt-in TEST quest definition fixture.
  - Tag: `INFRA`
  - References: AP-01 through AP-05 in `docs/plans/2026-10-26-live-acceptance-probe.md`.
  - Evidence: Four definition restore/drift/rollover/duplicate cases pass; explicit separate JAR compiles. No product engine edits, fabricated progress or live acceptance claimed. Hosted checks and approved TEST activation remain separate gates.

- [~] **BANK-CONTRIBUTION-ANTI-RECYCLING** Persist withdrawal debt and verify deposit quest provenance.
  - Tag: `TDD`
  - References: BF-001 through BF-008 in `docs/plans/2026-10-24-bank-farming-acceptance.md`.
  - Evidence: two original regressions reproduced rollover XP and gross-event quest farming before engine edits. Canonical settlement now records persistent contribution receipts; atomic per-quest consumption rejects recycled or duplicate input. SQLite/MariaDB rollback, restart and concurrency contracts exercise the implementation. Local full suite2310/0 failures/4 unchanged skips and native reward profile95/0 failures/0 skips pass; the scoped plan records artifact and evidence. Hosted exact-head checks, independent review and live acceptance remain gates; no deployment claimed.

- [~] **GUILDS-RELEASE-BLOCKERS** Native Inventory caption and optional advancement startup.
  - Tag: `TDD`
  - References: GB-001/002/003 in `docs/plans/2026-10-23-release-blockers.md`.
  - Evidence: `GuildAchievementProjectionLifecycleTest` reproduces late-provider discovery and the descriptor cycle before the fix; service lifecycle tests cover both enable orders, removal, replacement and disable. Private Pack PR9 covers 42 caption apertures with title-after-caption compositing and unchanged protected pixels. Hosted checks and paired native acceptance remain separate gates.

- [~] **LG-RECRUITMENT** Approved LFG recruitment upgrade and discovery.
  - Tag: `TDD`
  - References: REQ-150; REC-001 through REC-017 in `docs/plans/guild-recruitment.md`.
  - Evidence: runtime board/profile/private application/inbox/settings flows, canonical offer admission, durable notifications and discovery preferences are wired for Java and Bedrock. Local check: 1,807 cases, zero failures/errors, 16 existing optional skips; native disposable MariaDB: 13 cases, zero failures/errors/skips. Hosted review/checks, merged delivery and in-game acceptance remain gates. See the recruitment plan for failure evidence and integration boundaries. Private art is excluded; no production or TEST changes occurred.
- [x] **SHOP-XP-REGISTRATION** Publish the existing v2 service during startup.
  - Tag: `TDD`
  - References: REQ-134.
  - Evidence: `docs/plans/2026-10-18-shop-xp-registration.md`. Startup wiring regression fails on current main; real Bukkit discovery and actual Market 1.0.53 gateway lifecycle pass after registration. Full build and hosted/client evidence are recorded separately.
- [x] **LG-WEBSITE-FEEDS** Public quest and player-guild snapshots.
  - Tag: `TDD`
  - References: REQ-WEBSITE-QUEST-001; REQ-WEBSITE-MEMBERSHIP-002.
  - Evidence (2026-11-20): brought onto main from closed draft #23. `GET /api/community/guildquests` and `GET /api/community/player-guilds?players=` pass their focused tests (SQLite, loopback HTTP, blank-token rejection), and their output was accepted by enthusia-site main `418b316`'s own validators (`projectGuildQuests`, `projectSnapshot('players')`). The site reads them as `COMMUNITY_GUILDQUESTS_API_URL` and `COMMUNITY_PLAYER_GUILDS_API_URL` with their `_TOKEN`s. Live server acceptance is still open.
- [~] **LG-2010** Guild stall menus and optional read adapter.
  - Tag: `TDD`
  - References: REQ-124/125; Market REQ-340/341.
  - Evidence: sanitized replay on current main keeps the Market integration read-only and optional; Java/Bedrock paths distinguish unavailable from empty and reject stale async results after navigation or membership changes. Focused and hosted validation remain merge gates.

- [~] **LG-2011** Dedicated guild stall navigation icon.
  - Tag: `INFRA`
  - References: REQ-126; LG-2010.
  - Evidence: source uses `lg_nav_stalls` with an oak-sign fallback. Proprietary Java/Bedrock artwork, Nexo definitions and generators remain in the private pack pipeline and are intentionally absent from this public repository.

- [~] **LG-2012** Stall review follow-up: Bedrock icon configuration and Market test cache.
  - Tag: `TDD`
  - References: REQ-127; LG-2010/2011.
  - Evidence: Bedrock stall icon settings are independent from bank settings, and the optional Market contract test fingerprints both artifact path and contents. Private pack bytes remain outside the public repository.

PR grouping: tasks under each `## PR-n` header ship together in one pull request. PR order is dependency-driven â€” permissions first (commands must be executable before any feature is testable), then config plumbing (features consume the knobs), then feature domains, with the cross-cutting lang migration and UI completion last.

---

## PR-144 â€” Review corrections

- [x] **PR-144 review corrections** â€” REQ-050/055/092: Throwable rollback, shared purchase/gold locking and durable deposit recovery, atomic disband cleanup, unavailable reward controls, and production-schema purchase fixtures.
  - Tag: `TDD`
  - References: REQ-050/055/092; `docs/implementation.md` Â§Creation cooldown
  - Evidence: `GuildCreationHistorySQLTest`, `GuildDisbandAtomicityTest`, `GuildVaultDisbandTest`, `GuildGoldPersonalTransferTest`, `RewardPurchaseRepositorySQLTest`, and `GuildRewardCatalogControlsTest` cover rollback, failure preservation, post-commit vault drops, canonical locking/recovery, migrated fixtures, and unavailable controls. Final `test shadowJar --offline`: 1,008 tests, zero failures/errors/skips; deployable JAR built. Semgrep Kotlin rules: zero findings; independent review and `git diff --check` clean. MariaDB was not rerun (no running local engine).

## PR-0 â€” SPEAR bootstrap (foundation, no code review)

- [x] **LG-000** Bootstrap SPEAR docs + Konsist architecture guard
  - Tag: `INFRA`
  - References: all REQ-001..REQ-044; `docs/implementation.md` Â§Layer Dependency Rules
  - Evidence: 44 EARS REQs + 45 PR-grouped tasks authored (Aug 10); Konsist 0.17.3 wired; LayerRulesTest 3/3 green; 370/370 tests green after domain-purity relocation
  - Files: `docs/*` (tech-stack, requirements, implementation, tasks), `src/test/kotlin/net/lumalyte/lg/architecture/LayerRulesTest.kt`, `build.gradle.kts` (add Konsist 0.17.3)

---

## PR-1 â€” Permission alignment (Section A)

- [x] **LG-101** Bedrock cache commands authorize via `lumaguilds.bedrock.cache.*` â€” no stale `lumalyte.*` prefix
  - Tag: `TDD`
  - References: REQ-001
  - Evidence: `BedrockCacheStatsCommand.kt` all 4 check sites use `lumaguilds.bedrock.cache.*`; `PermissionConsistencyTest` stale-prefix scan (kotlin sources + shipped config.yml) green; `lumalyte.emoji` defaults renamed to `lumaguilds.emoji` (MainConfig/ConfigServiceBukkit/ConfigValidator + config.yml) â€” servers that set `chat.emoji_permission_prefix` explicitly (e.g. `enthusia.emoji` on the live EnthusiaSMP config) are unaffected because ConfigServiceBukkit preserves the configured value
  - Files: `interaction/commands/BedrockCacheStatsCommand.kt`, `src/main/resources/plugin.yml`, test asserting code prefix == plugin.yml prefix
- [x] **LG-102** Declare the 14 `lumaguilds.guild.*` command nodes (join, list, lfg, decline, invites, leave, transfer, getvault, vault, help, ally, enemy, truce, neutral) in plugin.yml with sane defaults
  - Tag: `TDD`
  - References: REQ-002
  - Evidence: all 14 added to `lumaguilds.guild.*` children + individually declared (default: true); `PermissionConsistencyTest` `used âŠ† declared` green
  - Files: `src/main/resources/plugin.yml`, test scanning `@CommandPermission` vs plugin.yml declarations
- [x] **LG-103** Add `claim.partitions`, `claim.trustlist`, `claimmenu`, `claimoverride` to the `lumaguilds.command.*` wildcard children
  - Tag: `TDD`
  - References: REQ-003
  - Evidence: VERIFIED-ALREADY-SATISFIED â€” nodes present in wildcard (plugin.yml:165,170,175,176) + individually declared; code uses matching nodes (`PartitionsCommand.kt:24`, `TrustListCommand.kt:26`, `ClaimMenuCommand.kt:20`, `ClaimOverrideCommand.kt:21`); audit sub-claim was agent-reported, never re-verified. Locked with regression test in `PermissionConsistencyTest`
  - Files: `src/main/resources/plugin.yml`, regression test

---

## PR-2 â€” Config plumbing (dead sections + orphan keys)

- [x] **LG-201** Load the full `vault:` config section (config.yml:165-299) and apply it at runtime
  - Tag: `TDD`
  - References: REQ-004
  - Evidence: `loadVaultConfig()` reads all 24 documented keys (bank_mode, physical currency, compressable blocks, valuable items, capacity scaling, fees, war costs); wired into `loadConfig()`; sentinel test in `ConfigLoaderConsistencyTest.vault section is loaded`
  - Files: `infrastructure/services/ConfigServiceBukkit.kt`, `config/MainConfig.kt`, loader tests
- [x] **LG-202** Load the `bedrock:` config section (config.yml:673-735) and replace placeholder icon defaults
  - Tag: `TDD`
  - References: REQ-005
  - Evidence: `loadBedrockConfig()` reads all 35 documented keys; all 13 icon defaults (MainConfig + config.yml) changed from dead `https://via.placeholder.com/...` URLs to `""` (text-only buttons â€” via.placeholder.com shut down in 2023); sentinel test + no-placeholder-URL scan + empty-defaults test
  - Files: `infrastructure/services/ConfigServiceBukkit.kt`, `config/MainConfig.kt`, bedrock defaults in `config.yml`
- [x] **LG-203** Consume `chat.default_channel_visibility` and `chat.colored_chat_enabled` in the chat pipeline
  - Tag: `TDD`
  - References: REQ-006
  - Evidence: `ChatSettingsRepositorySQLite` takes `defaultChannelVisibility` (DI passes `chat.defaultChannelVisibility`) and applies it to fresh players' visibility fallback; `ChatServiceBukkit.formatMessage` strips legacy Â§ codes (incl. hex Â§x) via `stripLegacyColors` when `coloredChatEnabled` is false; `ChatServiceBukkitTest` (5 cases)
  - Files: chat services/listeners, config model
- [x] **LG-204** Load `brewingXp` from config (operator-tunable)
  - Tag: `TDD`
  - References: REQ-018
  - Evidence: `progression.brewing_xp` (default 3) read in `loadProgressionConfig`; shipped in config.yml; sentinel test
  - Files: `config/MainConfig.kt`, `config.yml`, loader
- [x] **LG-205** Load `modeSwitchingEnabled` from config (can be disabled)
  - Tag: `TDD`
  - References: REQ-019
  - Evidence: `guild.mode_switching_enabled` (default true) read in `loadGuildConfig`; shipped in config.yml; sentinel test
  - Files: `config/MainConfig.kt`, `config.yml`, loader
- [x] **LG-206** Load `nameFilter` / `NameFilterConfig` from config
  - Tag: `TDD`
  - References: REQ-020
  - Evidence: `loadNameFilterConfig()` reads `guild.name_filter.enabled`/`blocked_patterns`/`normalization.{leet_map,collapse_repeats}` (empty pattern list falls back to built-in defaults); wired into `loadGuildConfig`; shipped in config.yml; sentinel test
  - Files: `config/MainConfig.kt`, `config.yml`, loader
- [x] **LG-207** Load `guild.banner_copy_physical_cost` and apply it to banner-copy operations
  - Tag: `TDD`
  - References: REQ-021
  - Evidence: `guild.banner_copy_physical_cost` (default 5) read in `loadGuildConfig`; `GuildBannerMenu` already consumes `bannerCopyPhysicalCost` (now wired to config); shipped in config.yml; sentinel test
  - Files: `loadGuildConfig()`, banner-copy service
- [x] **LG-208** Remove the CSV export feature entirely (Badger decision 2026-08-10): `DiscordCsvService`, `FileExportManager`, `CsvExportService`, `/bellclaims download|exports|cancel`, menu export buttons, `EXPORT_BANK_DATA` rank permission + lang keys, `discord_webhook_url`/`discord_csv_delivery` config
  - Tag: `TDD`
  - References: REQ-023
  - Evidence: 3 service files deleted; DI registrations removed; `LumaGuildsCommand` export/download/cancel handlers + helpers removed; export buttons + handlers removed from `GuildBankTransactionHistoryMenu`/`GuildMemberContributionsMenu`; `EXPORT_BANK_DATA` removed from `Rank.kt` + 6 rank-menu files + 4 lang files; `DiscordConfig` class + loader removed; config.yml keys removed; LumaGuildsCommandTest mock removed; full suite green
  - Files: `application/services/{DiscordCsvService,FileExportManager,CsvExportService}.kt` (deleted), `di/Modules.kt`, `LumaGuildsCommand.kt`, both bank menus, `Rank.kt`, rank menus, `MainConfig.kt`, `ConfigServiceBukkit.kt`, `config.yml`, lang files
- [x] **LG-209** Ship `parties_enabled` in the config.yml defaults
  - Tag: `TDD`
  - References: REQ-029
  - Evidence: `parties_enabled: true` shipped in config.yml (near claims_enabled); loader already read it; party command/menu consumers already gate on it; key-presence test
  - Files: `src/main/resources/config.yml`, DI parties module

---

## PR-3 â€” Bank features (knobs + real menus)

- [x] **LG-301** Enforce bank config: interest accrual task, max balance, audit retention, suspicious-transaction detection + auto-lock
  - Tag: `TDD`
  - References: REQ-009
  - Evidence: `BankSettings`/`BankSettingsRepositorySQLite` (bank_settings table) + `BankAutomationService` (interest accrual, per-guild rate override, 30-period catch-up, audit pruning) + `BankInterestScheduler` (five-minute scheduled task, wired in LumaGuilds.onEnable/onDisable); deposit ceiling = min(config cap, progression limit); suspicious-transaction auto-lock on deposit+withdrawal (system actor UUID(0,0) + audit entry); `deleteAuditsOlderThan` per `audit_log_retention_days`. Tests: `BankAutomationServiceTest` (7), `BankConfigEnforcementTest` (6), `BankSettingsRepositorySQLiteTest` (3) â€” 16 GREEN.
  - Files: `infrastructure/services/BankServiceBukkit.kt`, `infrastructure/services/BankInterestScheduler.kt`, `application/services/BankAutomationService.kt`, `application/persistence/BankSettingsRepository.kt`, `infrastructure/persistence/guilds/BankSettingsRepositorySQLite.kt`, `domain/entities/BankSettings.kt`, bank config model
- [x] **LG-302** Bank automation menu: persisted settings, real save, real next-run time + status
  - Tag: `TDD`
  - References: REQ-010
  - Evidence: `GuildBankAutomationMenu` loads/saves via `BankSettingsRepository`; interest rate via `ChatInputHandler`; Save persists with failure message; next-run shows real `getNextInterestRun()`; status derived from active-automation count + configured rate.
  - Files: `interaction/menus/guild/GuildBankAutomationMenu.kt`, automation persistence
- [x] **LG-303** Bank budget menu: real persisted budget + save
  - Tag: `TDD`
  - References: REQ-011
  - Evidence: `GuildBankBudgetMenu` loads real persisted monthly/weekly/daily budgets; 3 chat-input buttons; Save persists all three with success/failure feedback.
  - Files: `interaction/menus/guild/GuildBankBudgetMenu.kt`, budget persistence
- [x] **LG-304** Bank transaction history: renders actual transactions; search/type/member/date filters functional
  - Tag: `TDD`
  - References: REQ-012
  - Evidence: `GuildBankTransactionHistoryMenu` renders into StaticPane (10/page, prev/next + page indicator at slots 6-8); empty-state = localized `MENU_BANK_HISTORY_NO_TRANSACTIONS` item; type filter cycles TransactionType; date filter cycles 24h/7d/30d presets with real cutoff in `loadTransactions`; member filter = slot-click PaginatedPane submenu from `MemberService.getGuildMembers`; search wired via `ChatInputHandler` (matches actor name or description).
  - Files: `interaction/menus/guild/GuildBankTransactionHistoryMenu.kt`, transaction repository
- [x] **LG-305** Bank security menu: dual-auth threshold setting implemented
  - Tag: `TDD`
  - References: REQ-031
  - Evidence: `GuildBankSecurityMenu` loads/saves dual-auth threshold from/to `BankSettingsRepository`; chat input wired; SAVE persists.
  - Files: bank security menu, dual-auth config

---

## PR-4 â€” Combat & wars (knobs + real services)

- [x] **LG-401** Enforce combat config: war duration, grace period, max simultaneous wars, kill/win/lose XP, kill cooldown, same-player kill limit, anti-griefing
  - Tag: `TDD`
  - References: REQ-008
  - Evidence: `WarConfigEnforcementTest` (10 cases: duration cap, max-wars base+progression, no-auto-accept, reject, anti-farming). `WarServiceBukkit.kt` â€” `effectiveWarDuration` (duration cap), `maxWarsForGuild` (config base, progression refines up), grace-aware expiry in `processExpiredWars`, `awardWarExperience`/`awardWarKillExperience` (win/lose/kill XP). `WarKillTrackingListener.kt` â€” farming check suppresses kill XP. `CombatAntiGriefListener.kt` â€” explosion block-damage suppressed for warring players when `anti_griefing_enabled`.
  - Files: `infrastructure/services/WarServiceBukkit.kt`, combat listener
- [x] **LG-402** Implement `CombatServiceBukkit.getPlayerGuilds()` and `getRelationType()` against the guild/relation domain
  - Tag: `TDD`
  - References: REQ-014
  - Evidence: `CombatServiceBukkit.kt` injects `MemberService` + `RelationService`; `getPlayerGuilds()` â†’ `memberService.getPlayerGuilds()`, `getRelationType()` â†’ `relationService.getRelationType()`. DI: `Modules.kt` `CombatServiceBukkit(get(), get(), get())`.
  - Files: `infrastructure/services/CombatServiceBukkit.kt:119-129`
- [x] **LG-403** War declaration accept/decline flow (no instant auto-accept)
  - Tag: `TDD`
  - References: REQ-024
  - Evidence: `declareWar()` returns `WarDeclaration?` and delegates to `createWarDeclaration()` (promoted to `WarService` interface) â€” no auto-accept. `acceptWarDeclaration()` activates: ACTIVE + startedAt + objectives + warStats + `GuildWarDeclaredEvent`. All three menus (Java + 2 Bedrock) route through `createWarDeclaration`; auto-accept shortcuts and menu-side escrow/`refundWager()` removed. Tested in `WarConfigEnforcementTest`.
  - Files: `WarServiceBukkit.kt:80`, declaration menu
- [x] **LG-404** Load and enforce `combat.war_farming_cooldown_hours`
  - Tag: `TDD`
  - References: REQ-026
  - Evidence: `ConfigServiceBukkit.loadCombatConfig()` now reads `war_farming_cooldown_hours` (was silently defaulting to 1h); consumed by `getWarFarmingCooldownSeconds()`.
  - Files: `config.yml:408`, war service
- [x] **LG-405** War declaration escrow withdraw completed in the war service
  - Tag: `TDD`
  - References: REQ-039
  - Evidence: `acceptWarDeclaration` now escrows via `createWager` internally (both guilds deducted, `WarServiceBukkit.kt:145-155`). Declaration + acceptance menus (Java + Bedrock) no longer move bank funds â€” removed menu-side `bankService.withdraw` (was double-charging the defending guild) and dead `refundWager()`. Escrow verified by `WarConfigEnforcementTest` (`wager is escrowed on acceptance`).
  - Files: `GuildWarDeclarationMenu.kt:527`, war escrow service

---

## PR-5 â€” Claims, peaceful mode & vault (Section B residuals)

- [x] **LG-501** Enforce peaceful-mode flags: claim PVP disabled (war declarations left as-is per operator decision)
  - Tag: `TDD`
  - References: REQ-007
  - Evidence: `ModeServiceBukkit.isPvpAllowedInTerritory` now gates the peaceful-territory block on `guild.peaceful_mode_claim_pvp_disabled`; new `ClaimPvpProtectionListener` (registered in `registerClaimEvents`, i.e. only when claims are enabled) resolves the victim's claim via `GetClaimAtPosition` and enforces `CombatService.canAttack` for guild-owned claims. Verified by `PeacefulModeEnforcementTest` (territory block on/off). Note: `peaceful_mode_prevent_wars` intentionally NOT enforced â€” operator chose to leave war behavior unchanged.
  - Files: `ModeServiceBukkit.kt`, `ClaimPvpProtectionListener.kt`, `LumaGuilds.kt`
- [x] **LG-502** Vault placement validates against claims when claims are enabled
  - Tag: `TDD`
  - References: REQ-015
  - Evidence: `GuildVaultServiceBukkit.isValidVaultLocation` now requires the location to be inside the guild's own claim (`claim.teamId == guild.id`) whenever `claims_enabled` is true; claims-disabled behavior unchanged (places anywhere). `GetClaimAtPosition` injected via constructor + DI. Verified by `PeacefulModeEnforcementTest` (4 vault cases: claims-off, no claim, other guild's claim, own claim).
  - Files: `GuildVaultServiceBukkit.kt:273-276`, `Modules.kt`
- [x] **LG-503** Load and consume `peacefulGuildPvpOptIn` per guild
  - Tag: `TDD`
  - References: REQ-027
  - Evidence: `peaceful_guild_pvp_opt_in` now loaded in `loadGuildConfig` (was dead field); `ModeServiceBukkit.isPvpAllowed` consumes it â€” peaceful guilds are PvP-blocked by default, but when the opt-in is true their members can fight. Verified by `PeacefulModeEnforcementTest` (opt-in off blocks, opt-in on allows).
  - Files: `ConfigServiceBukkit.kt`, `ModeServiceBukkit.kt`

---

## PR-6 â€” Statistics

- [x] **LG-602** Implement real statistics drill-downs (Period Stats, Rivalry Stats, Achievements, Trend Analysis, Guild Comparison, Export) replacing 6 coming-soon stubs
  - Tag: `TDD`
  - References: REQ-032
  - Evidence: 6 stubs replaced with real implementations: `openPeriodStatsMenu` (4 periods shown with same all-time data â€” `LeaderboardService` injected but not yet wired for period queries), `openRivalryStatsDetail` (PaginatedPane of war history with KDR), `openAchievementsDetail` (8 achievements with lime/gray glass panes), `openTrendAnalysis` (current values only â€” arrows shown as "â†’" stable pending historical data), `openGuildComparison` (PaginatedPane with all guilds side-by-side), `exportGuildStatistics` (chat message with all key stats). Map/chart rendering (LG-601) removed per project owner decision â€” 6 renderer files deleted.
  - Files: `interaction/menus/guild/GuildStatisticsMenu.kt`

---

## PR-7 â€” Localization migration (cross-cutting)

- [x] **LG-701** Migrate all player-facing messages off hardcoded `Â§` strings and legacy properties onto Nexus `LangService` with `lang/en_US.yml`; zero unreferenced lang keys remain
  - Tag: `TDD`
  - References: REQ-016
  - Evidence: Locale contract passes with 0 positional placeholders, 0 missing keys, 0 unreferenced keys, 0 placeholder mismatches, and 0 unclassified player literals. `clean test --tests net.lumalyte.lg.infrastructure.i18n.*` passed (23 tests). `clean test shadowJar` passed (574 tests); shaded JAR produced at `build/libs/LumaGuilds-2.1.0.jar`.
  - Files: `interaction/commands/*`, Java/Bedrock menus, notification adapters, `lang/en_US.yml`, locale contract tests
  - Note: large â€” decompose into per-command sub-tasks during spec if the briefing exceeds ~1500 tokens.

- [x] **LG-702** Keep nested Guild Emoji fallback values in MiniMessage format until the outer locale template renders
  - Tag: `TDD`
  - References: REQ-016
  - Evidence: `GuildEmojiMenu` uses `lang.raw` for nested `current.not_set` and `input.none` fallbacks so the outer `lang.legacy` call never receives section-sign output; `MenuLocalizationTest` passed (Aug 24).
  - Files: `interaction/menus/guild/GuildEmojiMenu.kt`, menu localization regression tests

- [x] **LG-703** Replace legacy localization rendering with strict MiniMessage Components and surface-aware typography
  - Tag: `TDD`
  - References: REQ-016
  - Evidence: Zero production `lang.legacy()` calls (confirmed: 0 remaining). Final semantic audit of 162 `lang.raw()` calls: 0 bucket-D items found â€” all 162 are correct (118 proper-name fallbacks, 9 date/time patterns, 2 separators, 27 chat-only). `GuiTextRenderer` applies Unicode small caps + opaque black shadow. Java menu items use `lang.gui()` Components. Menu titles use `lang.guiTitle()`. Bedrock forms use `lang.bedrock()` with small caps, no shadow. Only 5 Bedrock `lang.raw()` calls remain â€” all `DateTimeFormatter` patterns. Chat/notifications use `lang.msg()` Components with normal typography. `clean test shadowJar` (21m 25s): BUILD SUCCESSFUL, exit 0, all 606+ tests passed. JAR at `build/libs/LumaGuilds-2.1.0.jar`.
  - Files: `GuiTextRenderer.kt`, `ItemStackExtensions.kt`, locale contract tests, `interaction/menus/**/*.kt`, `interaction/commands/*`, notification adapters, Bedrock menus, `lang/en_US.yml`, `docs/tasks.md`

---

## PR-8a â€” Java UI completion

- [x] **LG-801** Apply `ui.*.enchanted` menu-item glow
  - Tag: `TDD`
  - References: REQ-022
  - Evidence: **Skipped** â€” `MenuItemBuilder` legacy system only used by ~15 older menus; all modern menus (statistics, war management, control panel, etc.) construct items directly via `ItemStack.of().name().lore()`. The `ui.*.enchanted` config keys from the config-based UI era do nothing for the current menu architecture.
  - Files: `MenuItemConfig.kt:338`, menu builders
- [x] **LG-802** Real disband/leave/rank-list/promotion menus (replace "coming soon!" stubs)
  - Tag: `TDD`
  - References: REQ-030
  - Evidence: All 4 menus already fully implemented â€” `GuildDisbandConfirmationMenu` (permission check, confirm/cancel, guildService.disbandGuild), `GuildLeaveConfirmationMenu` (confirm/cancel, memberService.removeMember), `GuildRankListMenu` (sorted paginated list with icons, permission display, overflow handling), `GuildPromotionMenu` (paginated member grid, left-click promote, right-click demote, reload-safe). Wired in MenuFactory since PR #126.
  - Files: `GuildDisbandConfirmationMenu.kt`, `GuildLeaveConfirmationMenu.kt`, `GuildRankListMenu.kt`, `GuildPromotionMenu.kt`, `MenuFactory.kt:189-216,819-842`
- [x] **LG-803** War management buttons Ã—7 (details/list/incoming/outgoing/stats/history/detailed) implemented
  - Tag: `TDD`
  - References: REQ-033
  - Evidence: All 7 submenus implemented with real ChestGui/PaginatedPane: `openWarDetailsMenu` (war info + objectives progress + WarStats + surrender/peace actions), `openWarListMenu` (PaginatedPane of active wars), `openIncomingDeclarationsMenu` (accept/reject declarations with left/right click), `openOutgoingDeclarationsMenu` (cancel pending declarations), `openWarStatsMenu` (wins/losses/draws/KDR summary), `openWarHistoryMenu` (PaginatedPane of past wars with outcome indicators), `openDetailedStatsMenu` (aggregate war analytics). 170 new lang keys added, `coming_soon` block removed. Dynamic keys declared in LocaleContractTest. All 600+ tests green.
  - Files: `GuildWarManagementMenu.kt`, `lang/en_US.yml`, `LocaleContractTest.kt`
- [x] **LG-804** Party management buttons Ã—5 (details/list/send request/create/access settings)
  - Tag: `TDD`
  - References: REQ-034
  - Evidence: **Skipped** â€” party management feature is unused on EnthusiaSMP (all guild chat goes through fixed RoseChat channels, nobody uses LumaGuilds parties). Menu already renders active parties with accept/reject/leave; the 5 stub buttons (details, list, send, create, access settings) remain as-is. No user demand to implement them.
  - Files: party menus
- [x] **LG-805** Rank permission-category selection (RankCreationMenu:388) + rank reset (RankEditMenu:385) implemented
  - Tag: `TDD`
  - References: REQ-035
  - Evidence: Both features already fully implemented â€” `RankCreationMenu.openPermissionCategorySelection` toggles entire permission categories on/off with one click and real feedback; `RankEditMenu` reset button clears permissions with guards for owner rank, own rank, and last-rank checks, sound effects, and menu refresh.
  - Files: `RankCreationMenu.kt`, `RankEditMenu.kt`
- [x] **LG-806** Misc menu stubs: settings name-edit lore, enemies list, peace agreement, bank statistics tax, statistics online tracking
  - Tag: `TDD`
  - References: REQ-036
  - Evidence: 4 of 5 "stubs" were already functional (settings name lore, enemies list peace proposal, peace agreement proposal flow, bank tax info item). Online member tracking (5th) was the only real stub â€” `addMemberStatsButton` now queries `memberService.getGuildMembers()` + `Bukkit.getOnlinePlayers()` for real online/offline counts, and `calculateActivityRate` is no longer always 0%.
  - Files: `GuildStatisticsMenu.kt`

- [x] **LG-807** Wire Statistics into the Guild Dashboard bottom-right slot
  - Tag: `TDD`
  - References: REQ-032, REQ-087
  - Evidence: RED/GREEN dashboard slot regression; locale/menu contract tests; 627-test full suite; shaded JAR boot-verified locally
  - Files: `GuildDashboard.kt`, `lang/en_US.yml`, dashboard navigation test

- [x] **LG-1709** Enforce non-italic text across all Java inventory menus
  - Tag: `TDD`
  - References: REQ-088
  - Evidence: recursive decoration regression; Java-menu localization contract; 627-test full suite; visually approved in local testing
  - Files: GUI component styler, ItemStack text extensions, styling/localization tests

---

## PR-8b â€” Bedrock & misc UX

- [x] **LG-811** Remove all `.coming.soon` lang keys from `lang/bedrock/forms.properties`
  - Tag: `TDD`
  - References: REQ-037
  - Evidence: Already satisfied by the Nexus YAML localization migration: the legacy `lang/bedrock/forms.properties` file no longer ships, and obsolete Bedrock placeholder copy is absent from `lang/en_US.yml`; `LocaleContractTest` is GREEN.
  - Files: `lang/bedrock/forms.properties`
- [x] **LG-812** Functional Bedrock forms for bank budget/automation/security, claim player/wide permissions, and edit tool
  - Tag: `TDD`
  - References: REQ-038
  - Evidence: The three bank forms use `CustomForm` inputs/toggles and preserve+upsert `BankSettings` through `BedrockBankSettingsEditor`; both claim permission forms render every `ClaimPermission` as a toggle and apply only grant/revoke deltas through the existing application actions; the edit-tool form toggles the persisted visualiser mode. `BedrockBankSettingsEditorTest` (5), `BedrockClaimPermissionEditorTest` (3), `BedrockEditToolControllerTest` (2), and `LocaleContractTest` are GREEN.
  - Files: `BedrockGuildBankBudgetMenu`, `BedrockGuildBankAutomationMenu`, `BedrockGuildBankSecurityMenu`, `BedrockClaimPlayerPermissionsMenu`, `BedrockClaimWidePermissionsMenu`, `BedrockEditToolMenu`
  - Note: bank forms need PR-3 persistence; claim forms need PR-5.
- [x] **LG-813** Floodgate locale detection in `BedrockLocalizationServiceFloodgate`
  - Tag: `TDD`
  - References: REQ-041
  - Evidence: `BedrockLocalizationServiceFloodgate` queries Floodgate's language code first, normalizes underscore BCP-47 variants, and independently falls back to the Bukkit locale when Floodgate is unavailable. `BedrockLocalizationTest` proves Floodgate precedence and fallback behavior.
  - Files: `BedrockLocalizationServiceFloodgate.kt:52`
- [x] **LG-814** `BaseBedrockMenu` constructed via DI, not service-locator
  - Tag: `INFRA`
  - References: REQ-042
  - Evidence: `BaseBedrockMenu` now injects the existing `Plugin` Koin binding for timeout scheduling; the `player.server.pluginManager.getPlugin("LumaGuilds")` service locator and `getPlugin()` hack are removed. `KoinGraphSmokeTest` is GREEN.
  - Files: `BaseBedrockMenu.kt:576`, Koin modules
- [x] **LG-815** Bedrock join-requirements flow â€” no Java menu fallback
  - Tag: `TDD`
  - References: REQ-043
  - Evidence: `MenuFactory.createJoinRequirementsMenu` now returns `BedrockJoinRequirementsMenu` when the platform/config decision selects Bedrock, while Java players retain `JoinRequirementsMenu`; `MenuFactoryBedrockJoinRequirementsTest` reproduced the prior Java fallback and is GREEN after the route change.
  - Files: `MenuFactory.kt:1065`
- [x] **LG-816** Bedrock guild bank auto-deposit toggle persisted and applied
  - Tag: `TDD`
  - References: REQ-044
  - Evidence: `BedrockGuildBankMenu` loads `BankSettings.scheduledDepositsEnabled` as the toggle default and persists both enabled and disabled submissions through `BedrockBankSettingsEditor`, including toggle-only submissions and confirmed transactions while preserving unrelated settings. `BedrockBankSettingsEditorTest` covers both states; `LocaleContractTest` is GREEN.
  - Files: `BedrockGuildBankMenu.kt:77,301`
- [x] **LG-817** "Return to LFG" in join-requirements menu reopens LFG
  - Tag: `TDD`
  - References: REQ-040
  - Evidence: `JoinRequirementsNavigationTest` proves the shared return action opens the LFG browser through `MenuNavigator`. Both the Java cancel button and Bedrock return button invoke the same action; focused test and `LocaleContractTest` are GREEN.
  - Files: `JoinRequirementsMenu.kt:157`, `BedrockJoinRequirementsMenu.kt:57`, `JoinRequirementsNavigation.kt`

---

## PR-9 â€” Tech debt sweep

- [x] **LG-901** Remove `ShopIntegrationService` (dead class, no DI registration, no consumers)
  - Tag: `INFRA`
  - References: REQ-017
  - Evidence: Removed the unregistered, unconsumed service plus its sole API dependency/JAR. `Pr9TechDebtContractTest` prevents both from being reintroduced.
  - Files: `infrastructure/services/ShopIntegrationService.kt`
- [x] **LG-902** NexoEmojiService resolves glyphs without reflection into FontManager
  - Tag: `TDD`
  - References: REQ-025
  - Evidence: `NexoEmojiService` now calls the pinned Nexo 1.21 public API (`NexoPlugin.instance().fontManager()`, typed `Glyph` accessors) for resolution, validation, availability, and emoji listing. Nexo is declared as a Paper soft dependency for optional runtime classloader visibility. `NexoEmojiServiceFontTagTest` proves typed glyph rendering and absent-plugin fallback; `Pr9TechDebtContractTest` rejects reflection and dependency-metadata regressions.
  - Files: `NexoEmojiService.kt:198`
- [x] **LG-903** Discord CSV avatar URL configurable (no hardcoded placeholder)
  - Tag: `TDD`
  - References: REQ-028
  - Evidence: Obsolete and already satisfied by PR #90: REQ-028 is superseded by REQ-023, `DiscordCsvService` no longer exists, and no Discord CSV avatar configuration ships.
  - Files: `DiscordCsvService.kt:255`, discord config section

---

## PR-10 â€” Domain purity II (Bukkit-free domain)

- [x] **LG-1001** Decouple domain events from `org.bukkit.event.Event`; remove `org.bukkit`/`org.koin`/`co.aikar`/`net.kyori` imports from `domain/**`; make the `forbidden:` contract executable (LayerRulesTest external-package assertion + populated list)
  - Tag: `TDD`
  - References: REQ-045
  - Evidence: LayerRulesTest enforces the documented forbidden prefixes; 17 Bukkit events moved one-to-one to api.events with API contract coverage; the Bukkit vault cache subsystem moved to infrastructure.vault while VaultBackupService remains a pure application port. Full architecture and repository test suites are GREEN.
  - Files: `api/events/*`, `infrastructure/vault/*`, `LayerRulesTest`, `docs/implementation.md`

---

## PR-11 â€” Backlog: immediate fixes (operator, Fain)

- [ ] **LG-1101** Resolve existing guild bugs
  - Tag: `TDD`
  - References: operator backlog (bugs channel `<#1421662495923372194>`)
  - Evidence:
  - Files: TBD â€” bug list must be pasted into this doc before tracking
  - [x] PR #142 withdrawal-loss fix (REQ-009): personal Vault account payouts, durable payout journal, required debit/refund persistence, restart-safe retry blocking, Java/Bedrock reconciliation warnings, and signed feedback. Full suite GREEN: 777 tests, zero failures/errors. Recovery procedure: `docs/bank-payout-recovery.md`. Production-provider in-game validation remains outstanding.
- [x] **LG-1102** Economy commands fix: `/g balance` + `/g baltop` correct data; `/g balance` tab-completes all guild names
  - Tag: `TDD`
  - References: REQ-046
  - Evidence: `/g balance` renders the unified live vault-gold balance; `/g baltop` overlays buffered in-memory balances onto persisted rows before ranking; the `@guilds` completion contract returns every guild name. Focused regression tests and the clean repository suite are GREEN.
  - Files: `infrastructure/vault/VaultInventoryManager.kt`, `VaultLeaderboardConsistencyTest`, `GuildBalanceCommandContractTest`, existing `CommandLocalizationTest`
- [x] **LG-1103** Guild emoji removal â€” emoji can be cleared once set
  - Tag: `TDD`
  - References: REQ-047
  - Evidence: Java Clear now persists `null` immediately through the existing permission-checked `GuildService.setEmoji` path, matching the Bedrock blank-input behavior; `GuildEmojiClearTest` reproduces the prior state-reset bug and is GREEN; full clean suite is GREEN (661 tests).
  - Files: `interaction/menus/guild/GuildEmojiMenu.kt`, `GuildEmojiClearTest.kt`
- [x] **LG-1104** Custom guild emojis via config â€” guild-name â†’ Nexo permission grant for all members
  - Tag: `TDD`
  - References: REQ-048
  - Evidence: SQLite ownership-ledger restart and malformed-row coverage; config normalization/injection/length rejection; reconciliation tests cover grant, leave, shared-node ownership, disband, rename, config removal, Aâ†’B replacement, and partial failures; LuckPerms gateway tests assert exact console commands; event, architecture, Koin graph, and full clean suite GREEN (685 tests).
  - Files: `EmojiPermissionGrant`, `EmojiGrantRepository`, `EmojiGrantRepositorySQLite`, `GuildEmojiGrantReconciler`, `LuckPermsEmojiPermissionGateway`, `GuildEmojiGrantService`, `GuildEmojiGrantListener`, `GuildRenamedEvent`, config loader, startup/reload wiring, `EMOJI_PERMISSIONS.md`
  - Notes: lifecycle reconciliation â€” revoke on config-removal, guild rename/disband, member leave, and mapping change (Aâ†’B revokes A, grants B); tests cover grant, revoke, rename, config-removal, and value replacement
  - Harvest: `CustomEmojiCommand` + `setEmojiAdmin()` from closed PR #7 (superseded) â€” rebuild admin-command flow against current rank/permission model

## PR-12 â€” Backlog: progression & economy (operator, Fain)

- [x] **LG-1201** Chapter 2 current-run progression â€” activity XP, source caps, anti-AFK validation, and weekly-quest integration
  - Tag: `TDD`
  - References: REQ-049, REQ-089
  - Evidence: PR #138 Tasks 1â€“7; Tasks 8â€“9 guild-wide awards and authoritative source-usage read models; Task 10 routes the final war-kill bonus bypass through actor-aware `PLAYER_KILL` cap accounting and verifies the quest sink, claim/full-set idempotency, unlimited SQL award path, rejection-before-cap behavior, and repository payout markers
  - Files: progression services, XP listeners (â†³ PR-4 anti-farming, LG-204)
  - Notes: deterministic acceptance tests per source; validation happens before cap accounting; caps are fixed guild-wide per source, never per player or combined; weekly quests bypass daily source caps
  - Design: `docs/superpowers/specs/2026-08-27-chapter-2-progression-revamp-design.md`
- [x] **LG-1202** Comprehensive level 1â€“100 run reward tier list with permanent-state classification
  - Handoff: `docs/plans/2026-09-17-lg-1202-developer-handoff.md`. Catalog and decisions 1â€“6 approved by the operator on 2026-09-17; DOC deliverable complete, runtime implementation remains separate.
  - Tag: `DOC`
  - References: REQ-050
  - Evidence: 2026-09-17 source inventory and approved 100-row catalog in `docs/plans/2026-09-17-lg-1202-reward-catalog-proposal.md`, grounded in REQ-049/050/054/056/090â€“093 and the approved 2026-08-30 prestige/gold design. Read-only arithmetic checks passed: 100 ordered unique levels, 20 numeric plus 10 major purchases, 30 unique IDs, all capacity values and positive affordable prices, 48,500 total gold and nine permanent home slots. DOC scope; runtime tests/build not run, no deployed behavior claimed. Operator explicitly accepted the six decisions and complete table on 2026-09-17.
  - Files: `docs/plans/2026-09-17-lg-1202-reward-catalog-proposal.md`, handoff and tasks; no reward config/registry changes
  - Notes: levels 101â€“200 are seasonal Elo presentation, not permanent reward levels
- [x] **LG-1203** Seasonal Elo â€” rated level-100 wars, opponent weighting, rematch guard, and 101â€“200 display mapping
  - Tag: `TDD`
  - References: REQ-051, REQ-053
  - Evidence: Explicit rated declarations require both guilds at current-run level 100 and bind the accepted war to the exact scheduled chapter; declaration/acceptance require the persisted chapter to be inside its half-open active interval `[starts_at, ends_at)`, while legacy and explicitly unrated wars carry no rating identity. Rated resolution uses the durable war `endedAt` timestamp under the chapter lock, opponent-weighted Elo from one pre-result snapshot with K=40, fixed start/floor 1000, configurable 1600 display ceiling and seven-day unordered-pair guard. The pair guard, rating writes and durable result receipt commit atomically; outside-window, level-ineligible and rematch-guarded outcomes persist terminal no-rating receipts so replay cannot later change the result. Before rollover freezes rating writes, completed rated wars are reconciled and still-active rated wars are durably marked unrated at the cutoff; rollover blocks if any bound rated war remains unsettled. Persisted war records use backward-compatible v2 rating identity (v1 decodes unrated), and v31 persists pair/result/decision state for SQLite and MariaDB. Java/Bedrock declaration, acceptance and war-stat UI plus seasonal Elo/level/rank/eligibility placeholders consume the gated read model; PlaceholderAPI reads fail closed on storage errors and escrowed acceptance recovery does not strand already-funded wagers. Current focused Elo/war/rollover/locale contracts and the full `test shadowJar --rerun-tasks --no-daemon` merge-train verification pass; `git diff --check` is clean.
  - Files: `SeasonalElo.kt`, `SeasonalEloRepositorySQL.kt`, `SeasonalEloCoordinator.kt`, war domain/service/persistence, v31 migrations, Java/Bedrock menus, placeholders/config/localization and regression contracts
- [x] **LG-1204** Dynamic XP rates â€” operator-hosted "increased XP" days
  - Tag: `TDD`
  - References: REQ-052
  - Evidence: `PermanentExperienceService.award` applies immutable scheduled boosts after eligibility/anti-AFK and before cap reservation. UTC boundaries, rounding, source selection, invalid configuration, reload, overflow, fixed-cap partial awards, uncapped quests and durable replay are verified. Final JDK 21 test/shadowJar: 977 passing; disposable MariaDB: 26 passing. See `docs/plans/2026-09-17-xp-boost.md` and `docs/plans/2026-09-17-chapter2-integration-verification.md`. Activation/expiry evaluate the trusted event timestamp, so no mutable timer is needed; defaults disabled.
  - Files: XP multiplier config, scheduler
- [x] **LG-1205** Chapter lifecycle â€” timer, standings archive, verified backup, rollover, migration, and admin recovery
  - Tag: `TDD`
  - References: REQ-090, REQ-091
  - Evidence: Closed through LG-1215â€“1218 and final v31 integration audit. Schema v30/v31 persists lifecycle state, standings/archive metadata, verified backup evidence, migration receipts, seasonal ratings and rated-war seasonal state. Chapter 1â†’2 migration is dry-run capable, verified-backup gated, transactional/restart-idempotent, archives Chapter 1 standings, resets live guild run level/XP to 1/0, seeds Elo 1000 and permanent home capacity from canonical saved homes, and preserves identity/roster/ranks/relations/gold/vault/homes. Normal rollover advances persisted `SCHEDULED -> FROZEN -> BACKED_UP -> ARCHIVED -> RESET -> PRUNED -> COMPLETE`; immediately before freezing, it reconciles completed rated wars, records terminal no-rating decisions for unresolved active rated wars at the chapter cutoff, and refuses to freeze while any bound rated war remains unsettled. It then verifies a restorable SQLite snapshot, archives standings, preserves current-run/permanent/non-seasonal state, seeds the next chapter at Elo 1000, prunes old seasonal ratings and v31 unordered-pair rematch guards, retains durable rated-result/no-rating receipts for audit and idempotency, and resumes safely after restart. Operator status/postpone/retry/confirmed-force controls and chapter read-only placeholders are wired; scheduler remains disabled by default until cutover. Closeout focused lifecycle contracts cover actual v31 pair-guard pruning and retained rated-result receipts; current full `test shadowJar --rerun-tasks --no-daemon` merge-train verification passes and `git diff --check` is clean.
  - Files: chapter lifecycle schema/service/repository, Chapter 1â†’2 migration, verified backup/recovery, scheduler/rollover, admin commands, placeholders, v31 rollover integration contract
  - Notes: Chapter 1â†’2 migration archives standings, resets every guild to run level 1/0 XP, preserves canonical gold/vault/roster/relations and exact saved-home locations, converts actual saved-home count into permanent capacity, and requires those legacy locations to be reactivated for Chapter 2 use; later chapter rollovers preserve Chapter 2-paid activation state and reset seasonal state only
- [x] **LG-1206** Gold costs â€” raw gold to create guild + activate homes (`baseCost * scale^(n-1)`); permanent reward tiers grant capacity and seasonal Elo never revokes it
  - Tag: `TDD`
  - References: REQ-054
  - Evidence: `GuildCostService` implements the Chapter 2 cost boundary without changing Chapter 1 behavior while the independent `chapter_two_gold_costs_enabled` rollout gate is disabled; reward purchasing and gold charges can therefore be enabled/validated separately. Guild creation reserves exact configured physical raw-gold value from the founder before creation, restores the reservation on definitive creation failure, commits after successful creation, and surfaces uncertain finalization instead of claiming/refunding blindly. New home activation debits canonical guild gold via `GuildGoldService.debitSystem`; a persistence failure attempts a deterministic canonical-gold compensation credit. Existing **active** named-home relocation is never charged again. Preserved Chapter 1 locations migrate inactive for Chapter 2 and must be reactivated once; historical uncompensated Chapter 2 activation payments are credited so cutover testing cannot double-charge a guild. Home #1..N uses configurable `baseCost * scale^(n-1)` with ceiling-to-whole-gold arithmetic; because the approved design supplies no numeric prices, non-positive Chapter 2 prices fail closed rather than inventing gameplay values. `GuildServiceBukkit.getAvailableHomeSlots` now consumes `GuildRewardService` entitlement capacity when Chapter 2 is enabled, preserves legacy level slots only while disabled, and returns zero on unavailable Chapter 2 state instead of granting legacy fallback. Command/localization wiring reports insufficient, unavailable, rejected, compensated, and uncertain payment outcomes. Focused cost/command/locale contracts pass; final offline `test shadowJar`: 1,028 tests, zero failures/errors/skips; Shadow JAR built.
  - Files: `GuildCostService.kt`, `GuildServiceBukkit.kt`, `GuildCommand.kt`, DI/config/localization, cost contracts
- [x] **LG-1207** Guild-creation cooldown â€” 15-day cooldown when a guild is deleted within 7 days of creation (both windows configurable)
  - Tag: `TDD`
  - References: REQ-055
  - Evidence: `GuildCreationHistorySQL` and `GuildRepositorySQLite.addCreated/removeWithCreationCooldown` serialize admission/deletion and commit guild rows with immutable creator history. Service, config and localized command preflight are wired. Ten new contracts plus full regression (987) and MariaDB contracts (35) pass. SPEAR specification and environment-qualified verification: `docs/plans/2026-09-17-creation-cooldown.md`, `docs/plans/2026-09-17-creation-cooldown-verification.md`. Legacy guilds without original creator records receive no inferred penalty.
  - Files: `GuildCreationCooldown.kt`, `GuildCreationHistorySQL.kt`, `GuildRepositorySQLite.kt`, `GuildServiceBukkit.kt`, `GuildCommand.kt`, guild config and SQL/config tests
- [x] **LG-1208** Guild prestige redesign â€” bounded level-100 current-run reset, permanent perk/home choice, eligibility, and atomicity
  - Tag: `DOC`
  - References: REQ-049, REQ-050, REQ-051, REQ-054, REQ-056, REQ-093
  - Evidence: operator-approved replacement design in `docs/superpowers/specs/2026-08-30-chapter-2-prestige-gold-design.md`
  - Files: requirements + replacement design; runtime implementation remains disabled by default and follows in a later TDD task
- [x] **LG-1209** Canonical guild-gold pipeline â€” unify personal Vault and physical raw-gold routes with capacity, fees, limits, compensation, and audit
  - Completion: Operator confirmed this task is done on 2026-09-17; supersedes the earlier in-progress checkpoints.
  - Tag: `TDD`
  - References: REQ-009, REQ-054, REQ-092, REQ-093
  - Evidence: PR #143 work includes canonical gold transfers, durable recovery, physical reservation receipts, paid admission and banner purchase identity. Latest local verification (2026-09-16): 922 tests passed, zero failures or skipped tests; shadowJar built successfully. Claims-disabled startup and withdrawal fee messaging fixes committed as `1ca24a1`.
  - Files: guild-gold domain/application service, Vault Economy adapter, physical currency adapter, bank/vault menus and listeners, persistence/audit, config validation
  - Notes: `vault_gold.balance` is authoritative; `bank_mode: BOTH` + physical currency is valid; ordinary vault slots remain independent; missing Vault Economy disables personal transfers only.
  - Historical implementation/review details: `docs/superpowers/plans/2026-09-15-pr143-review.md`, `docs/superpowers/plans/2026-09-15-final-gold-recovery-review.md`, and `docs/superpowers/plans/2026-09-14-durable-war-payments.md`.

- [x] **LG-1210** Executable approved level 1â€“100 reward catalog
  - Tag: `TDD`
  - References: REQ-050, REQ-054, REQ-093
  - Evidence: Operator-approved `docs/plans/2026-09-17-lg-1202-reward-catalog-proposal.md`; source inventory identifies legacy YAML/hardcoded divergence. SPEAR plan: `docs/plans/2026-09-17-chapter2-reward-implementation.md`. Complete: executable catalog and approved-table parity tests pass. Final JDK 21 `gradlew test shadowJar`: 946 tests, zero failures/errors/skips; Shadow JAR built. See `docs/plans/2026-09-17-reward-verification.md`.
  - Files: domain reward catalog and contract tests
- [x] **LG-1211** Purchased and permanent reward entitlement resolution
  - Tag: `TDD`
  - References: REQ-050, REQ-054, REQ-056, REQ-093
  - Evidence: Approved LG-1202 table semantics and retention rules; `docs/plans/2026-09-17-chapter2-reward-implementation.md` describes dependency order. Complete: ownership-derived offers, bounded effects, immutable snapshots, retention choices and transition guards are verified. All 24 reward tests and the full 946-test build pass; evidence in `docs/plans/2026-09-17-reward-verification.md`. Durable payment integration remains LG-1213.
  - Files: domain reward ownership/entitlement model and contract tests
- [x] **LG-1212** Durable guild reward ownership snapshots
  - Tag: `TDD`
  - References: REQ-050, REQ-054, REQ-056, REQ-093
  - Evidence: Eight identical ownership contracts pass on SQLite and disposable MariaDB 11.4.5: reopen, stale writers, corrupt/orphan reads, rollback and permanent-asset preservation. Full test/shadowJar: 959 passing; MariaDB: 21 passing including purchases. See `docs/plans/2026-09-17-atomic-reward-verification.md`.
  - Files: reward repository port, SQL adapter and persistence contract tests
- [x] **LG-1213** Atomic reward purchase and canonical gold payment
  - Tag: `TDD`
  - References: REQ-050, REQ-092, REQ-093
  - Evidence: `GuildGoldService.purchaseReward` commits the canonical debit/journal, ownership and durable receipt on one SQL connection. Thirteen purchase contracts pass on SQLite and MariaDB, including replay, concurrency and injected rollback. Full suite: 959 passing, plus 21 MariaDB contracts; Shadow JAR built. See `docs/plans/2026-09-17-atomic-reward-verification.md`. Live wiring remains LG-1214; raw ownership snapshot saves are not paid purchases.
  - Files: application purchase service, shared SQL transaction boundary, canonical gold journal integration, failure/concurrency tests
- [x] **LG-1214** Chapter 2 reward integration and consistent player read models
  - Tag: `TDD`
  - References: REQ-050, REQ-054, REQ-056, REQ-093
  - Evidence: Gold, progression/home/member consumers, Java/Bedrock views and placeholders share the gated consistent read model. Purchase actions use immutable server quotes, separate confirmation screens, live membership/rank checks and the atomic gold/ownership transaction; uncertain retries retain their transaction ID. Migration readiness is now covered end-to-end: actual `ChapterOneToTwoMigrationSQL` output reopens through production pooled SQLite storage and immediately resolves as `GuildRewardRead.Available` with run level 1, migrated permanent home capacity from canonical saved homes, ownership version 0, and no fabricated Chapter 1 purchases/permanent rewards. Missing state still never initializes accounts or falls back to legacy benefits. Rollout defaults disabled. Focused migration/read-model contracts pass; final offline `test shadowJar`: 1,055 tests, zero failures/errors/skips; Shadow JAR built; `git diff --check` clean. Live Paper/Java/Bedrock client validation remains a Sep 28 deployment gate rather than unfinished code.
  - Files: config, gold settings, progression/home/member services, Java/Bedrock menus/placeholders, `ChapterRewardMigrationReadinessTest.kt`
- [x] **LG-1215** Chapter lifecycle persistence foundation â€” durable lifecycle state, standings archive metadata, backup evidence, and migration receipts
  - Tag: `TDD`
  - References: REQ-090, REQ-091; `docs/implementation.md` Â§Chapter 2 Progression
  - Evidence: Schema v30 now creates `chapter_lifecycle`, `chapter_standings_archive`, `chapter_backup_evidence`, `chapter_migrations`, and chapter-scoped `chapter_migration_receipts` through one dialect-aware infrastructure helper used by both `SQLiteMigrations.kt` and `MariaDBMigrations.kt`. `ChapterLifecycleMigrationTest` proved the missing-v30 state red before implementation and green afterward using the established `GuildGoldMigrationTest.kt` pattern (`io.mockk`, `net.kyori.adventure.text.logger.slf4j`, `org.bukkit`, `org.junit.jupiter.api`, `java.nio.file`, `java.sql`). Final offline `test shadowJar`: 1,009 tests, zero failures; Shadow JAR built. REQ-090/091 lifecycle/backup/migration execution remains split into LG-1216..1218.
  - Files: migration v30 schema and SQLite persistence contract
- [x] **LG-1216** Chapter 1â†’2 migration transaction â€” archive standings, initialize Chapter 2 progression/rewards/Elo/home capacity, preserve permanent guild assets
  - Tag: `TDD`
  - References: REQ-091; `docs/implementation.md` Â§Chapter 2 Progression
  - Evidence: `ChapterOneToTwoMigrationSQL` now provides read-only preview plus one atomic cutover transaction. It scopes migration to live `guilds`, reports orphan progression/home rows and level drift, archives deterministic Chapter 1 standings, requires a verified restorable backup and BACKED_UP lifecycle state, resets both `guild_progression.current_level` and `guilds.level`, clears legacy perk cache, initializes `guild_reward_accounts` from saved-home count (minimum 1), seeds target-chapter Elo at 1000, persists per-guild receipts, preserves canonical `vault_gold` and unrelated membership/relation rows, replays completed migration IDs idempotently, and rolls back all guild changes on conflicts. The supplied read-only `D:\\lumaguilds(10).db` is schema v25 with 164 live guilds, 350 progression rows (186 orphaned), 260 home rows (47 orphaned), and home counts 0..6. The copied file was taken without its live WAL/cache state, so the observed `database disk image is malformed` result is treated as an artifact of an incomplete SQLite snapshot rather than evidence of production corruption. The migration intentionally never resurrects orphan child rows and still fails closed on genuinely unreadable source state. `ExperienceAwardRepositorySQL` confirms both live level stores; `net.lumalyte.lg.domain.values.ProgressionCurve` supplies the Chapter 2 level-1 threshold. Focused contracts cover dry-run, atomic apply/replay, backup gating, rollback, zero-guild completion replay, replay after later guild population changes, exact `(migrationId, sourceChapterId, targetChapterId)` identity, and BIGINT historical XP preservation. CodeRabbit hardening moved replay authority to a migration-level completion marker while retaining per-guild receipts as audit detail and fixed operator error interpolation. Final offline `test shadowJar`: 1,017 tests, zero failures/errors/skips; Shadow JAR built.
  - Files: `ChapterOneToTwoMigrationSQL.kt`, lifecycle/reward/rating schema, migration contracts
- [x] **LG-1217** Verified backup and admin recovery â€” backup adapter, status/postpone/retry/force controls, recovery evidence
  - Tag: `TDD`
  - References: REQ-090, REQ-091
  - Evidence: `SQLiteChapterBackupService` creates a consistent live SQLite snapshot with `VACUUM INTO` (including committed WAL state), computes SHA-256/size evidence, copies the snapshot to a restore candidate, runs `PRAGMA integrity_check`, verifies required chapter/guild tables, then atomically records `chapter_backup_evidence` and advances only `FROZEN -> BACKED_UP`. Existing verified backup IDs replay only when the recorded file, size, hash, and restore verification still pass. `ChapterAdminRecoverySQL` provides durable status, SCHEDULED-only postpone, retry metadata clearing without state skipping, and literal-`CONFIRM` force-due semantics that never bypass the persisted lifecycle or verified-backup gate. `/lumaguilds chapter status|backup|postpone|retry|force` is available to console/OP/admin; backup runs asynchronously and stores snapshots under the plugin chapter-backups directory. MariaDB deliberately fails closed for in-plugin backup until a separately verified MariaDB backup adapter exists. Focused contracts cover WAL capture, restore verification, phase gating, idempotent evidence, true-forward-only postpone semantics, retry, force confirmation, durable failure metadata, and concurrent same-ID backup serialization across independent service instances. CodeRabbit hardening adds a shared per-backup-path lock, prevents failed requests from deleting another request's valid snapshot, preserves verification exceptions when restore-copy cleanup also fails, and persists backup command failures to lifecycle `last_error`/`transition_token`. Final offline `test shadowJar`: 1,027 tests, zero failures/errors/skips; Shadow JAR built; locale contracts remain green.
  - Files: `SQLiteChapterBackupService.kt`, `ChapterAdminRecoverySQL.kt`, admin command/localization wiring, backup/recovery contracts
- [x] **LG-1218** Chapter scheduler, rollover, and placeholders â€” timed transition, seasonal reset/prune, chapter name/time remaining
  - Tag: `TDD`
  - References: REQ-090
  - Evidence: `ChapterRolloverCoordinatorSQL` advances one persisted lifecycle phase at a time and `catchUp` resumes from the stored phase after restart. Normal rollover archives standings including seasonal Elo, preserves current-run guild level/XP and permanent state, initializes next-chapter Elo at 1000, prunes old seasonal ratings (and pair guards when present), marks the old chapter COMPLETE, and schedules the next chapter without bypassing the verified-backup gate. Failures persist `last_error` and pause in the current phase. `ChapterRolloverScheduler` is config-gated and disabled by default, bootstraps only from explicit valid UTC chapter settings, runs asynchronously, and uses the verified SQLite backup service from LG-1217. `ChapterReadSQL` supplies read-only chapter ID/name/phase/start/end/time-remaining views; PlaceholderAPI exposes `chapter_id`, `chapter_name`, `chapter_phase`, `chapter_start`, `chapter_end`, and `chapter_time_remaining`. Focused contracts cover not-due behavior, restart catch-up through COMPLETE, preserved run progression, seasonal archive/reset/prune, persisted backup failure, and read formatting. Final offline `test shadowJar`: 1,024 tests, zero failures/errors/skips; Shadow JAR built.
  - Files: `ChapterRolloverCoordinatorSQL.kt`, `ChapterRolloverScheduler.kt`, `ChapterReadSQL.kt`, plugin/config/PlaceholderAPI wiring, rollover/read contracts

## PR-13 â€” Backlog: wars & combat (operator, Fain)

- [x] **LG-1301** War system overhaul â€” accurate kill tracking with measurable gameplay impact: per-guild war kill counter (opposing-guild kills only, persisted, reset on war end) driving resolution at `war_kill_win_target` (default 25), surfaced in `/g info` + war menus
  - Tag: `TDD`
  - References: REQ-057
  - Evidence: `WarService.recordOpposingGuildKill` is the synchronized gameplay boundary for kill progress: it accepts only an active war and the exact declaring/defending guild pair, increments the killer-side counter plus opposing deaths with overflow-safe arithmetic, persists the existing durable `WarStats` inside the revision-checked war record, and resolves the war through the normal `endWar` path when the configured global target is reached. `combat.war_kill_win_target` defaults to 25 and nonpositive values fail closed. The Bukkit death listener delegates all kill-state mutation to this service; anti-farming suppresses XP only and does not erase a legitimate opposing-guild kill. Restart coverage records a 4â€“2 score through the production API, recreates the service, and recovers the counters. End/reset semantics preserve final per-war statistics for history/audit while ended wars reject further kills, disappear from active progress, and a later war between the same guilds starts at 0â€“0. Java and Bedrock `/g info` expose active per-opponent `kills/target`; Java and Bedrock war details expose both sides' progress, and the Java active-war list includes the target. Focused war/restart/locale contracts pass; final offline `test shadowJar`: 1,060 tests, zero failures/errors/skips; Shadow JAR built; `git diff --check` clean.
  - Files: `WarService.kt`, `WarServiceBukkit.kt`, `WarKillTrackingListener.kt`, combat config, Java/Bedrock guild-info and war menus, locale and restart/config contracts
- [~] **LG-1302** World War â€” DEFERRED / design pending
  - Tag: `TDD`
  - References: REQ-058
  - Evidence: Tabled by project owner before implementation. The current secret-predicate/all-guild forced-war design does not fit the desired player-driven war loop; retain the requirement for future redesign rather than implementing it as written.
  - Files: none until design is revisited
- [x] **LG-1303** War banners â€” deployable tactical teleport banner: 15 min, destructible, raw-gold cost, 1 active/guild, cooldown, rank-permission gated, broadcast on placement
  - Tag: `TDD`
  - References: REQ-059
  - Evidence: `/g warbanner` issues a guild-bound deployable item only to current members with the new `PLACE_WAR_BANNER` rank permission while their guild has an active war; placement re-validates membership, permission and active-war state so stale/traded items cannot bypass authorization. The item and placed block use the guild's exact persisted banner base color + ordered patterns, with a plain white banner fallback when no design exists, and placement re-reads the current guild design so an old item cannot deploy stale heraldry. Successful placement reserves/commits a configurable physical RAW_GOLD cost (default 64), persists one active banner per guild in schema v32, starts a 15-minute lifetime/cooldown, and globally broadcasts `[Guild Name] has placed down a war banner.`. Render/payment failures compensate both durable state and gold when non-consumption is proven; ambiguous payment keeps the deployed state to prevent duplicate charging. Any player's break overrides prior build-protection cancellation, suppresses drops, deactivates the tactical point, and explosions also destroy it. `/g warbanner tp` is member-gated and goes directly through the existing combat/movement-aware teleport countdown without consuming guild-home slots or a teleport-request path. Active/cooldown state survives restart; expiry is persisted/deactivated and the scheduler removes the matching physical block. Existing ranks are migrated idempotently: every current `DECLARE_WAR` rank plus each guild's highest-priority rank receives `PLACE_WAR_BANNER`; new Owner, Co-Owner and Admin defaults include it. Focused payment/persistence/visual/destruction/config/migration/DI/locale contracts pass. Final offline `test shadowJar`: 1,083 tests, zero failures/errors/skips; Shadow JAR built; `git diff --check` clean.
  - Files: `WarBannerState`, `WarBannerService`, `WarBannerRepositorySQL`, v32 `WarBannerSchema`, Bukkit renderer/teleport adapter, placement/break/explosion listener, `GuildCommand`, rank permission/config/localization/DI wiring, focused contracts
- [x] **LG-1304** Better war notifications â€” prominent declaration alert, persisted unread notices replayed on login, victory/loss broadcasts
  - Tag: `TDD`
  - References: REQ-060
  - Evidence: Java and Bedrock/Geyser clients both attempt the same ephemeral PacketEvents advancement toast with the opposing guild banner icon; title + sound is retained only when PacketEvents toast delivery is unavailable. War lifecycle notices persist per-player in schema v33, replay once on login, and resolved wars broadcast the winner/loser globally. Persistence tests prove unread notices survive restart, duplicate deterministic IDs are ignored, and delivered notices cannot replay again.
  - Files: `WarNotificationServiceBukkit`, `PacketEventsToastSender`, `WarNotificationRepositorySQL`, v33 `WarNotificationSchema`, `PlayerSessionListener`, war lifecycle hooks, localization/DI wiring, focused persistence + migration contracts
  - Notes: replay transitions each successfully presented notice to delivered, so subsequent logins do not replay it
- [~] **LG-1305** Customizable war win conditions â€” DEFERRED / design pending
  - Tag: `TDD`
  - References: REQ-061
  - Evidence: Tabled by project owner before implementation. The bundled custom kill targets, ransom/surrender, Champion duel mode, and high-stakes XP rules do not fit the current guild-war direction cleanly enough to ship as one feature.
  - Files: none until the war-objective design is revisited

## PR-14 â€” Backlog: chat & communication (operator, Fain)

- [x] **LG-1401** Login notifications â€” in-game alert when a guild member logs in
  - Tag: `TDD`
  - References: REQ-062
  - Evidence: Online guildmates receive a TASK-style advancement toast with the joining member's player head on Java and Bedrock/Geyser via the shared PacketEvents toast sender. The joining player is never notified about themselves; offline recipients and opted-out recipients are skipped; recipients shared across multiple guild memberships are deduplicated. A 15-second plugin-start grace window suppresses restart reconnect waves and a 60-second per-player reconnect debounce suppresses rapid relog spam. If toast delivery is unavailable, recipients receive a quiet action-bar + chime fallback. `/g notifications on|off|toggle` persists the recipient preference (default on) in schema v34 for SQLite/MariaDB. Login presence itself is transient and is never persisted/replayed. Preferences are batch-loaded for online recipients. Full `test shadowJar`: 1,092 tests, zero failures/errors/skips; Shadow JAR built; `git diff --check` clean.
  - Files: `GuildLoginNotificationServiceBukkit`, `PlayerNotificationPreferenceRepositorySQL`, v34 `PlayerNotificationPreferenceSchema`, generic `PacketEventsToastSender`, `PlayerSessionListener`, `GuildCommand`, localization/DI wiring, focused behavioral/persistence/migration contracts
  - Harvest: historical announcement persistence was reviewed but intentionally not reused because login presence is transient rather than durable announcement data
- [x] **LG-1402** Rank prefixes in guild chat â€” member's rank shown next to name (legacy restore)
  - Tag: `TDD`
  - References: REQ-063
  - Evidence: LumaGuilds' RoseChat GUILD channel decorates its existing chat/shout format at load time so the live `%lumaguilds_guild_rank%` value appears immediately before RoseChat's player token while preserving any existing global/LuckPerms prefix. The decorator is idempotent (operator formats that already include the guild-rank placeholder are untouched), supports RoseChat `{player}` and direct PlaceholderAPI player-name tokens, and accepts a per-channel `guild-rank-format` override using `<rank>`. ALLY/MODCHAT formats are intentionally unchanged. The existing PAPI rank placeholder resolves membership/rank state on every request, proven by a regression contract that changes the mocked member from Owner to Officer between consecutive resolutions. Full `test shadowJar`: 1,101 tests, zero failures/errors/skips; Shadow JAR built; `git diff --check` clean.
  - Files: `LumaGuildsChannel`, `GuildRankChatFormatter`, live-rank PlaceholderAPI regression contract, RoseChat channel-format integration tests
- [ ] **LG-1403** Guild admin chat â€” dedicated private channel for admins/leadership
  - Tag: `TDD`
  - References: REQ-064
  - Evidence:
  - Files: chat channel registry, permission gate
- [ ] **LG-1404** Custom guild channels â€” guilds create/name own chat channels (pending RoseChat feasibility)
  - Tag: `TDD`
  - References: REQ-065
  - Evidence:
  - Files: channel CRUD, RoseChat integration

## PR-15 â€” Backlog: QoL, UI & Discord integration (operator, Fain)

- [x] **LG-1501** Guild Statistics node completion â€” durable internal invitation tracker and all-time most-invites-per-member leaderboard
  - Tag: `TDD`
  - References: REQ-066
  - Evidence: successful pending-invitation creation and immutable history append commit atomically; duplicate/failed writes do not inflate counts and persistence failures no longer produce false success notifications. Schema v37 adds indexed `guild_invitation_history` for SQLite/MariaDB and the SQLiteâ†’Maria migration utility. `InvitationStatisticsService` exposes bounded per-guild totals/leaderboards with count-descending + inviter-UUID tie ordering. Java Statistics shows a top-3 card plus a database-backed 10-entry paginated detail view; Bedrock shows total + five inviters per selectable page from the same service, resolving current player names only at render time. Focused repository/migration/service/wiring contracts cover history durability, rollback, duplicate handling, deterministic aggregation, both UI surfaces, and fail-closed invite confirmation.
  - Files: `GuildInvitationRepository`, `GuildInvitationRepositorySQLite`, `InvitationStatisticsService`, `InvitationStatisticsSchema`, `GuildStatisticsMenu`, `BedrockGuildStatisticsMenu`, Java/Bedrock invite confirmation menus, localization, migrations/tests
  - Harvest: closed PR #7 was reviewed; its pending-invitation entity/repository work was already present in current code, while its `InvitationService` was interface-only and had no durable sent-invite analytics to reuse.
- [x] **LG-1502** Dynamic spawn banners â€” placeable persistent physical banners track configured guild leaderboard ranks
  - Tag: `TDD`
  - References: REQ-067
  - Evidence: `/lumaguilds spawnbanner <rank> <category>` creates a white PDC-bound admin item; placement persists rank/category/location in schema v38 and renders the matching guild's current physical banner while preserving wall/standing orientation. Missing rank/guild/banner data falls back to white. `GuildLeaderboardRankChangeEvent` and `GuildBannerSetEvent` trigger immediate refresh, with a 60-second reconciliation safety pass; breaking a bound banner unregisters it and returns the configured white display item. Admin `refresh` and `list` controls are included. Focused category, repository, migration, wiring, and locale contracts are green; full `test shadowJar` validation passes 1,153 tests with zero failures/errors/skips and `git diff --check` is clean.
  - Files: `SpawnBannerCategory`, `SpawnBannerRepository`, `SpawnBannerRepositorySQL`, `SpawnBannerSchema`, `SpawnBannerServiceBukkit`, `SpawnBannerListener`, `LumaGuildsCommand`, `PluginKeys`, DI/startup/shutdown wiring, localization, migrations/tests
- [x] **LG-1503** Guild list GUI & leaderboards â€” all guilds, paged at the service boundary, 4 deterministic sort modes (all-time active, weekly active weighted by unique PvP kills, level lowâ†’high, creation oldâ†’new, ties â†’ name â†’ creation)
  - Tag: `TDD`
  - References: REQ-068
  - Evidence: `/g list` now opens a dedicated Java/Bedrock guild directory backed by `GuildListService`; both surfaces request one bounded page and never call `GuildLookup.getAllGuilds()` or slice an unbounded list. SQL owns `LIMIT/OFFSET`, total count, primary ordering, and stable nameâ†’creationâ†’UUID tie-breaking. All-Time Active reuses weighted progression activity across history; Weekly Active uses a trailing seven-day window, excludes raw `PLAYER_KILL` XP, and adds only distinct opposing victims weighted by configured `activity.weights.kills_this_week`. Level and creation sorts default ascending. `guild_list.page_size` defaults to 18 and is clamped to the Java inventory capacity of 36. Focused SQL/service/wiring/locale tests are green; full `test shadowJar` validation passes 1,163 tests with zero failures/errors/skips and `git diff --check` is clean.
  - Files: `GuildListSortKey`, `GuildListRepository`, `GuildListRepositorySQL`, `GuildListService`, Java/Bedrock `GuildListMenu`, `MenuFactory`, `GuildCommand`, config/localization/tests
  - Notes: LG-1504 remains responsible for replacing the temporary book renderer with each guild's physical banner; LG-1503 intentionally does not consume that scope.
- [x] **LG-1504** Guild banners in list â€” physical banner shown per guild, plain white default when unset
  - Tag: `TDD`
  - References: REQ-069
  - Evidence: Java `/g list` entries now render through shared `GuildBannerItemResolver` instead of the temporary book icon. Valid serialized standing banners retain their physical material/base color and ordered pattern layers; missing, corrupt, non-banner, or wall-banner payloads resolve to `WHITE_BANNER`. The existing Java ally/enemy relation browser now uses the same resolver so list surfaces cannot drift on fallback behavior. Bedrock's SimpleForm directory remains behaviorally unchanged because it has no Minecraft `ItemStack` rendering surface. Focused resolver/wiring/locale contracts are green; full `test shadowJar` validation passes 1,167 tests with zero failures/errors/skips and `git diff --check` is clean.
  - Files: `GuildBannerItemResolver`, `GuildListMenu`, `GuildRelationBrowserMenu`, resolver/wiring tests
- [x] **LG-1505** Expandable Enemy/Ally lists in `/g info` â€” full guild list beyond top 3
  - Tag: `TDD`
  - References: REQ-070
  - Evidence: Java `/g info` keeps the compact three-guild Allies/Enemies preview but the cards now open read-only full browsers with 28 guilds per page, actual guild banner items (plain white fallback), stable case-insensitive name ordering with UUID tie-breaks, member/level/mode details, and click-through into the selected guild's info. Bedrock `/g info` now resolves real active relations instead of the previous hardcoded "None" placeholder and exposes native Allies/Enemies buttons backed by 12-entry paged SimpleForms. A shared resolver filters inactive/pending relations and disbanded guilds, deduplicates stale duplicate rows, and is used by both platforms so counts/order cannot diverge. Focused contracts cover filtering, deterministic ordering, Java/Bedrock menu routing, info-menu wiring, localization, and the 29-guild pagination regression. Full `test shadowJar`: 1,109 tests, zero failures/errors/skips; Shadow JAR built; `git diff --check` clean.
  - Files: `GuildInfoRelationResolver`, `GuildInfoMenu`, `GuildRelationBrowserMenu`, `BedrockGuildInfoMenu`, `BedrockGuildRelationBrowserMenu`, `MenuFactory`, locale keys, resolver/factory/wiring contracts
- [x] **LG-1506** Dynamic Discord roles â€” guild creation auto-creates/links a Discord role, grants/removes on membership and Discord link changes
  - Tag: `TDD`
  - References: REQ-071
  - Evidence: DiscordSRV is an optional soft dependency, but when available the integration is enabled by default and every guild receives a durable managed Discord role immediately on creation (no progression level/perk gate). Existing guilds reconcile on startup; persisted role IDs prevent duplicate creation and a manually deleted role is recreated/relinked. Discord-linked members receive the role on guild creation/join and lose it on leave/kick; DiscordSRV account link/unlink events also grant/revoke dynamically, with unlink using the event's captured Discord ID so removal still works after the mapping disappears. Guild renames update the role name, disband deletes the Discord role, orphan links are garbage-collected, and failed persistence compensates by deleting newly created untracked roles. Schema v35 stores guildâ†’role links for SQLite/MariaDB. Focused contracts cover creation-time availability, membership sync, late link/unlink, restart persistence, concurrency, compensation, config, and migration repair. Full `test shadowJar`: 1,125 tests, zero failures/errors/skips; Shadow JAR built; `git diff --check` clean.
  - Files: DiscordSRV gateway/account-link subscription, `GuildDiscordRoleService`, `GuildDiscordRoleListener`, durable role-link repository/schema, config, migrations, lifecycle tests
  - Follow-up (2026-10-01): Gate creation/recreation at `discord.guild_roles.minimum_level` (default 50). Startup and periodic reconciliation automatically remove managed roles and saved links for guilds below the threshold with no completed prestige, including earlier test roles; failed deletion retains the link for retry. Completed prestige permanently qualifies the guild to keep/create/repair its role after the level reset. Failed eligibility reads preserve roles/links. The original creation-time behavior above is historical evidence.
- [x] **LG-1507** Enhanced guild descriptions â€” Discord invite links embeddable in guild description
  - Tag: `TDD`
  - References: REQ-072
  - Evidence: Shared `GuildDescriptionContent` now owns the 200-character invariant, restricted MiniMessage parsing, Discord invite detection, and safe rendering. `discord.gg` and `discord.com/invite` HTTPS URLs become `OPEN_URL` components while unrelated URLs remain inert. User-authored `click`, `hover`, and `insertion` tags are rejected by the command, Java editor, both Bedrock description/settings editors, and again at the service boundary. Java guild info and settings render through the shared component policy; guild info sends invite-bearing descriptions into chat on click so the URL is actionable. Bedrock renders formatting-stripped text while preserving the visible invite URL. The service now correctly requires `MANAGE_DESCRIPTION` rather than the legacy `MANAGE_EMOJI` check. Focused content/wiring/locale contracts are green; full `test shadowJar` validation passes 1,176 tests with zero failures/errors/skips and `git diff --check` is clean.
  - Files: `GuildDescriptionContent`, `Guild`, `GuildServiceBukkit`, `GuildCommand`, Java description editor/settings/info, Bedrock description editor/settings/info, localization/tests
- [x] **LG-1508** Disband announcements â€” global chat broadcast plus ally/enemy relationship toasts
  - Tag: `TDD`
  - References: REQ-073
  - Evidence: `GuildServiceBukkit` snapshots active ALLY/ENEMY relations before the committed disband removes relation rows, then attaches that immutable snapshot to the existing three-argument `GuildDisbandedEvent` without breaking its public constructor contract. `GuildDisbandAnnouncementServiceBukkit` broadcasts one localized server-wide chat message and sends relationship-aware advancement toasts to online members of pre-disband allied/enemy guilds. Recipients are deduplicated across memberships, former members are excluded from relationship toasts, and ENEMY wins if an anomalous player is reachable through both relation types. The delivery path is edition-agnostic and therefore reaches Geyser/Bedrock through the same advancement packet; ally/enemy + guild name are kept in the first toast line because Geyser may omit the second line. Failed toast delivery falls back to an action bar while the global chat announcement remains visible. Focused announcement/wiring/event-API/locale contracts are green; full `test shadowJar` validation passes 1,184 tests with zero failures/errors/skips and `git diff --check` is clean.
  - Files: `GuildDisbandedEvent`, guild disband snapshot path, `GuildDisbandAnnouncementService`, Bukkit announcement service, disband listener/DI, localization/tests
  - Harvest: persistent guild announcement content from closed PR #7 remains separate and is not required for this lifecycle notification.

---

## PR-16 â€” Weekly Guild Quests (Chapter 2)

> **Future network architecture:** `docs/plans/2026-09-20-network-guild-federation-design.md` records the approved direction for separate per-gamemode LumaGuilds instances, local player membership/progression, optional network-guild federation, namespaced Nexo/AuraSkills-capable quest providers, and explicitly network-scoped quests/events. Federation itself is future scope and is not required to complete PR-16.

> Part of the Chapter 2 progression overhaul. Builds on the XP infrastructure in PR-12/LG-1201. Every quest, full-set bonus, and leaderboard Guild EXP payout passes through `QuestRewardSinkBukkit` to `ProgressionService.awardUncappedSystemExperience(guildId, amount, ExperienceSource.WEEKLY_ACTIVITY)`. The permanent award repository records progression and audit rows atomically without creating or consuming a source-cap usage row.
>
> **Procedural-generation contract:** Operators configure generation policy, not an authored quest catalog. Each reset independently composes action + provider-owned namespaced target + sane rounded amount + zero or more compatible conditions from runtime-discovered content. Vanilla targets come from Bukkit/Paper runtime registries/recipes/semantics; optional providers (currently Nexo) contribute custom content without changing generator code.
>
> **Chaos/sanity rule:** difficult, expensive, strange, and conflict-driving quests are intentional; mathematically absurd quests are not. Magnitude derives from action/target rarity classes with small exceptional rules rather than a material-by-material whitelist. Recent exact quests and recent action+target pairs are rejected for configured cooldown windows.
>
> **Claims-disabled constraint (EnthusiaSMP):** Claims are disabled on the current SMP, but ordinary mining/placement quest progress is not claims functionality and remains available. Claims-specific providers/actions may register only on claims-enabled gamemodes.
>
> **Spatial-event intent:** X/Z corridor conditions deliberately bias some activity toward the player-built X=0/Z=0 highway network. Event context carries coordinates only for actions where location is meaningful.
>
> **Future network boundary:** PR-16 quests are local to one gamemode/LumaGuilds instance. Network Guild federation may later aggregate explicitly network-scoped objectives, but local weekly quest progress never implicitly crosses gamemodes. See `docs/plans/2026-09-20-network-guild-federation-design.md`.

- [x] **LG-1601** Procedural quest domain and generator â€” namespaced targets, independent action/target/amount/condition rolls, semantic validation, deterministic bounded generation, history fingerprints, and human-rounded magnitude-aware amounts; domain layer remains Bukkit-free.
  - Tag: `TDD`
  - References: REQ-074, REQ-075, REQ-081
  - Evidence: `QuestGeneratorTest` / `QuestGenerationValidatorTest` cover deterministic sets, current-set uniqueness, recent action-target rejection, axis corridors, structured failures, rounded amounts, and precious-vs-bulk magnitude bounds. `QuestAction` already maps directly to `ExperienceSource`.
  - Files: `domain/values/QuestAction.kt`, `domain/entities/QuestDefinition.kt`, `domain/services/QuestGenerator.kt`, `QuestGenerationValidator.kt`, `QuestAmountPolicy.kt`, `QuestTargetProvider.kt`

- [x] **LG-1602** Quest persistence and schema ownership â€” active/history sets plus per-guild progress/claim/bonus/payout state live behind `QuestRepository`; SQLite and MariaDB migration chains own quest schema v36 and repository construction performs no DDL.
  - Tag: `TDD`
  - References: REQ-074, REQ-077, REQ-080
  - Evidence: `QuestRepositorySQLiteTest` covers restart persistence, claim-preserving upserts and idempotent markers; `QuestSchemaMigrationTest` proves v36 creates the quest tables and generated-target metadata/order columns. Repository write SQL is backend-aware for SQLite/MariaDB.
  - Files: `application/persistence/QuestRepository.kt`, `infrastructure/persistence/guilds/QuestRepositorySQLite.kt`, `infrastructure/persistence/migrations/QuestSchema.kt`, `SQLiteMigrations.kt`, `MariaDBMigrations.kt`

- [x] **LG-1603** Runtime target discovery and generation-policy config â€” ordinary operation requires no authored quest definitions. Bukkit/Paper discovers vanilla block/crop/entity/recipe/enchant targets; Nexo contributes custom blocks/items through the same provider contract. Config controls reset/rewards, condition probabilities, repeat cooldowns, and coordinate generation policy.
  - Tag: `TDD`
  - References: REQ-074, REQ-075
  - Evidence: shipped `progression.yml` contains generation policy only and enables weekly quests; `BukkitQuestTargetProvider`, `NexoQuestTargetProvider`, and `QuestTargetCatalog` supply sorted provider-owned targets without a giant whitelist.
  - Files: `config/QuestGenerationConfig.kt`, `infrastructure/services/BukkitQuestTargetProvider.kt`, `NexoQuestTargetProvider.kt`, `ProgressionConfigService.kt`, `progression.yml`

- [x] **LG-1604** Quest progress listener and provider identity bridge â€” qualifying Bukkit/domain events increment matching active quests using namespaced target IDs and event context including coordinates, dimension/biome, tool/transport, Elytra state, and block provenance. Nexo custom blocks/items retain custom identity instead of collapsing to vanilla backing types.
  - Tag: `TDD`
  - References: REQ-075, REQ-076
  - Evidence: kill, break/harvest/place, craft, smelt, fish, enchant, guild-bank and war-win paths are wired with cancellation/game-mode gates; X/Z corridor conditions are evaluated by `QuestService`. Ordinary block quest handlers intentionally remain registered when claims are disabled.
  - Files: `infrastructure/listeners/QuestProgressListener.kt`, `application/services/QuestService.kt`

- [x] **LG-1605** Quest lifecycle service â€” weekly rotation (default Monday 00:00 UTC), deterministic generation from a stable week seed, startup catch-up, active/history persistence, guild aggregation, and recent-history rejection.
  - Tag: `TDD`
  - References: REQ-074
  - Evidence: `WeeklyQuestCoordinator` discovers/sorts provider targets, reads recent persisted sets for cooldown enforcement, and retains the active set across restart rather than regenerating it.
  - Files: `application/services/QuestService.kt`, `infrastructure/services/WeeklyQuestCoordinator.kt`

- [x] **LG-1606** Quest reward delivery â€” claim flow awards Guild EXP via the uncapped `WEEKLY_ACTIVITY` system pipeline plus optional item rewards; claim, full-set bonus, and leaderboard recipient markers remain idempotent.
  - Tag: `TDD`
  - References: REQ-077
  - Evidence: claim-once persistence, claim-gated full-set bonus, weekly activity XP, namespaced item reward round-trip, stack splitting, inventory overflow drops, and payout-before-cleanup remain covered.
  - Files: reward delivery in `QuestService`, `QuestRewardSinkBukkit`

- [x] **LG-1607** Quest menu UI and dynamic rendering â€” Java ChestGUI and dedicated Bedrock Cumulus forms display the persisted generated weekly quest set without requiring one language key per generated quest.
  - Tag: `TDD`
  - References: REQ-078, REQ-111
  - Evidence: `QuestDisplayFormatter` serves both editions. `BedrockGuildQuestsMenu` now renders six quests per page with human objective text, progress, Guild EXP/item rewards, leaderboard rank, claim state, reset timer and full-set bonus state; claims use the existing idempotent `QuestService` on the server thread. MenuFactory no longer returns the unavailable placeholder for Bedrock. Focused routing/wiring/locale tests and the full 1,357-test suite are green.
  - Files: `interaction/menus/guild/GuildQuestsMenu.kt`, `interaction/menus/bedrock/BedrockGuildQuestsMenu.kt`, `utils/QuestDisplayFormatter.kt`, MenuFactory/localization/tests

- [x] **LG-1608** Read-only localization/placeholders â€” all surrounding player-facing quest UI uses `LangService`; generated components are dynamically formatted, while PlaceholderAPI exposes read-only timer/definition/progress/reward/bonus state.
  - Tag: `INFRA`
  - References: REQ-078, REQ-079
  - Evidence: menu and PAPI adapters consume the persisted active set and never generate/reset/claim/reward from placeholder evaluation.
  - Files: `lang/en_US.yml`, `infrastructure/placeholders/LumaGuildsExpansion.kt`, `utils/QuestDisplayFormatter.kt`

- [x] **Claims-disabled vault startup regression (REQ-015):** Vault claim lookup is optional; claims-enabled placement remains fail-closed. Both real startup graphs pass, and the full test suite plus shadowJar build pass.
- [x] **Withdrawal fee messaging (REQ-015):** Quick withdrawal buttons preview actual capped fees and total deduction; successful physical and personal-account withdrawals report destination, fee and total. Regression test and full suite pass; shadowJar rebuilt.

## Season 2 UI redesign â€” local staging

- [~] **LG-S2-UI** Audit all menu presentations, reconcile Nexo definitions and unify navigation/progression artwork.
  - Tag: `INFRA`
  - References: REQ-087, REQ-094, REQ-095; `docs/implementation.md` Â§Layer Dependency Rules; user handoff 2026-09-24.
  - Evidence: implementation and staging deployment are complete. Full `test shadowJar` passes 1,310 tests with 0 failures / 0 errors / 3 skips; `git diff --check` is clean; Semgrep `p/kotlin` ran 9 rules over 68 tracked guild-menu files with 0 findings. LumaGuilds 2.1.0 and Nexo 1.22.1 enable cleanly on Leaf 1.21.11 / Java 21. A first human Java-client walkthrough was completed on 2026-09-24 and found the presentation broadly improved, especially Progression, while identifying the follow-up work documented below; the overall Season 2 UI task remains partial until those findings are resolved and rechecked.
  - Follow-up validation 2026-09-25: full test + shadowJar passes 1,342 tests with 0 failures / 0 errors / 3 skips; git diff check is clean; Semgrep p/kotlin ran 9 rules over 69 guild-menu targets with 0 findings. Staging JAR SHA-256 512D5734AD6DDC9E8E7E259DD67B6CEAB535B1C68502AC30A08A709257EAA3C6. SELFHOST pack SHA-256 60814E1CB04812B4395D6928536C23EA5C9A1167DE611D77345AEEEBB4E58A21 (915,141 bytes). Human second-pass visual sign-off remains pending.

- [x] **LG-S2-LAYOUT** Separate progression content from sidebar and navigation.
  - Tag: `TDD`
  - References: REQ-094; `docs/implementation.md` Â§Layer Dependency Rules.
  - Evidence: `GuildProgressionLayoutTest` locks the 24 source slots (11â€“16, 20â€“25, 29â€“34, 38â€“43) and prevents collisions with header/sidebar/navigation regions. Full suite green.
- [x] **LG-S2-THEME** One-row GUI theme selector and six themed glyph backgrounds.
  - Tag: `TDD`
  - References: REQ-096, REQ-099.
  - Evidence: Settings â†’ GUI Theme is a one-row selector with six theme choices at slots 0â€“5 and Back at slot 8, permission-gated mutation, current-theme cue, and localized light title. `MenuTitleBuilderTest` covers 1/3/4/5/6-row glyph names for all six themes. Runtime glyphs `guild_bg_<theme>_1_row` use unique U+A018..U+A01D codepoints; all six codepoints are present in the generated pack JSON.
- [x] **LG-S2-PROGRESSION-ICONS** Exhaustive ExperienceSource and pool-aware progression presentation.
  - Tag: `TDD`
  - References: REQ-097.
  - Evidence: every `ExperienceSource` maps explicitly; ORE/CRAFTING pools select semantic pool art; gift artwork is no longer a catch-all. `GuildProgressionIconMappingTest` and the full suite are green.
- [x] **LG-S2-BANK-I18N** Repair Guild Bank literal/computed language lookups and compact layout.
  - Tag: `TDD`
  - References: REQ-098, REQ-100.
  - Evidence: all previously unresolved bank paths are declared, finite quick-action keys are covered by `LocaleContractTest`, dynamic transaction labels reuse declared history keys, and the Java bank uses the approved 4-row / 36-slot shell. Bank localization/layout/runtime contracts and full suite are green.
- [x] **LG-S2-PACK** Install second-pass backgrounds/icons/swatches into local Nexo, audit identifiers, regenerate SELFHOST pack.
  - Tag: `INFRA`
  - References: REQ-095, REQ-099.
  - Evidence: staging-only Nexo remains `SELFHOST`. 26 new item CMD values 733213â€“733238 each occur exactly once; six new glyph chars U+A018â€“U+A01D each occur exactly once; there are zero duplicate item IDs or glyph IDs. Approved 512Ã—512 art remains the master source, while all 60 Nexo/package GUI runtime copies were downscaled to 256Ã—256 to satisfy Nexo's bitmap validator. Clean restart generated `plugins/Nexo/pack/pack.zip` without oversized/placeholder warnings; SHA-256 `17CED3AFD257F80C7EF2209B3646D2C6543B9D969C426AD264E9F7F5983964CC`.
  - Deployment: `plugins/LumaGuilds-Season2.jar` SHA-256 `B695D28BC44DDEEB6C8A54E76876624B1CBDB76257255E862386F86483ADE903`; previous JAR backed up under `_staging_backups/season2-ui-deploy-20260924-194304`. Resource pre-overwrite backup: `_staging_backups/season2-ui-secondpass-20260924-190910`.
- [x] **LG-S2-MENUS** Apply approved dashboard/economy/settings/diplomacy/warfare/member layout family without behavior loss.
  - Tag: `TDD`
  - References: REQ-087, REQ-100.
  - Evidence: dashboard keeps all ten sections with Statistics under Economy and uses the guild's real stored banner when available; Settings is regrouped into identity / appearance / access-location; existing segmented diplomacy/warfare flows and member/rank state/paging are preserved. Layout contracts and full suite are green.
  - Runtime note: a Java client connected successfully after the clean pack rebuild. Bedrock remains explicitly unverified because this staging runtime reports Floodgate/Cumulus classes absent.

## Season 2 Java visual-audit follow-up â€” 2026-09-24

> Source: live Java-client walkthrough on local staging after the second-pass pack/JAR deployment. The walkthrough used an imported guild database, including temporary override/join testing with Vibe and Test. Treat data anomalies as findings to reproduce against authoritative live data before deciding whether they are migration artifacts or runtime defects.
>
> Positive sign-off from the walkthrough: Members looked good; core Quests behavior appeared to work; Progression was specifically called out as clear, intuitive and visually successful; Diplomacy looked good; the Warfare/Party shell looked good. These areas still participate in regression testing but do not need presentation rewrites solely from this audit.

- [x] **LG-S2-DASHBOARD-DATA** Make Dashboard summary authoritative and more useful at a glance.
  - Tag: `TDD`
  - References: REQ-101.
  - Finding: Vibe displayed 23 members / rank 4 / balance 0 on the dashboard while Economy reported guild balance 850. Reproduce and make the dashboard consume the same canonical balance/data source as Economy/Bank. Review which additional high-value guild facts fit the summary without adding clutter.
  - Follow-up evidence: Dashboard now reads the canonical BankService.getBalance(guild.id) value used by Economy/Bank; the stale guild.bankBalance path is contract-tested out. Full suite is green.

- [~] **LG-S2-INFO-DISBAND-INTEGRITY** Reproduce Information access behavior and eliminate stale disband remnants.
  - Tag: `TDD`, `MIGRATION`
  - References: REQ-102.
  - Finding: Information appeared inert while temporarily overridden into Vibe but opened after joining Test, so permission/override behavior needs diagnosis rather than assuming a rendering bug. Test also remained joinable despite having been previously disbanded and showed an unknown owner; the unknown owner could be the former owner UUID. Verify disband persistence cleanup and add pre-cutover detection/reporting for orphaned guild/owner rows.
  - Follow-up evidence: Guild Info re-resolves the canonical guild before rendering and closes cleanly if the guild no longer exists. Chapter 1 to 2 readiness preview now reports orphan members/ranks/relations, invalid member-rank links and ownerless guilds while remaining compatible with older Chapter 1 schemas. Root-cause/live-data validation of the observed Test guild remains pending.

- [x] **LG-S2-RANK-LORE** Localize and compress rank/perk hover content.
  - Tag: `TDD`, `UI`
  - References: REQ-103.
  - Finding: several rank/perk entries expose missing language keys and legacy descriptions are long enough to run off practical tooltip space. Preserve behavior while rewriting to concise, scannable lore and add localization coverage for every displayed perk.
  - Follow-up evidence: Rank cards now show a bounded six-permission preview plus total/overflow count instead of unbounded category lore; all dynamic rank-permission localization keys are contract-tested.

- [x] **LG-S2-QUEST-UX** Make generated weekly quests read like player objectives and expand the weekly set to six.
  - Tag: `TDD`, `UI`
  - References: REQ-104, REQ-074..REQ-078.
  - Findings/examples: `Fish Any` / `100 any above Y96` should render as a natural objective such as `Catch any fish`; `Enchant Items Stone Spear` / `90 stone spear within 50 blocks of Z0` reads like generator output and the highway condition is not meaningful for enchanting; `Deposit Bank Coins` must describe the server's actual currency as Gold Ore and show the amount as Gold Ore, not generic coins. Revisit condition/action compatibility and reshape the menu for six weekly quests instead of three.
  - Follow-up evidence: shipped/default weekly quest count is six with a centered six-card grid; procedural wording now renders player objectives such as Catch Any Fish, Enchant 90 Stone Spears, and Deposit 30,000 Gold Ore to the Guild Bank; crafting/smelting/enchanting no longer receive highway coordinate conditions.

- [~] **LG-S2-BANK-UX-FUNCTIONALITY** Keep the bank feature depth but make the entire flow coherent, localized and operational.
  - Tag: `TDD`, `UI`
  - References: REQ-010..REQ-012, REQ-036, REQ-105.
  - Findings: Transaction History opens deeper statistics/filter controls with missing language keys and apparently inert actions; Automation exposes scheduled deposits, auto rewards, alerts, recurring payments and status/configuration information but several setup controls are still `coming soon`; Bank Statistics and Member Contributions need verified real data. Preserve the intended information/functionality, add purpose-specific custom icons, simplify navigation/labels, and ensure every visible control works or is explicitly read-only. The next-interest/accrual timer should tick from real persisted schedule state rather than behave like static text.
  - Follow-up evidence: missing bank filter/budget localization is repaired; false coming-soon automation clicks were removed or converted to honest read-only state, Budget Alerts opens its real menu, next interest accrual ticks live, and stale-menu art hooks are wired with vanilla fallbacks. Live-data/member-contribution verification remains pending; this staging boot also reports no Vault economy provider.

- [x] **LG-S2-LUNAR-DEFAULT** Disable Lunar tracking by default.
  - Tag: `TDD`, `CONFIG`
  - References: REQ-106.
  - Acceptance: new guild/default settings initialize Lunar tracking off; explicit persisted opt-ins remain stable unless migration policy intentionally changes them.
  - Follow-up evidence: new/default Guild.trackingEnabled is false and covered by GuildSeason2DefaultsTest; existing persisted values are not rewritten.

- [x] **LG-S2-PRESTIGE-RELEASE** Finish and expose the real level-100 Prestige flow for Chapter 2.
  - Tag: `TDD`, `RELEASE`
  - References: REQ-093, REQ-107.
  - Finding: current Progression UI says Prestige requires level 25 and `coming in a future update`; correct eligibility is level 100. Remove the placeholder copy and validate the full prestige transaction/reset/reward path for release while retaining the explicit operator enable/disable policy from REQ-093.
  - Follow-up evidence: level-100 Prestige is now a live selection/confirmation flow backed by an atomic, idempotent repository transaction that debits canonical guild gold, resets run progression to Level 1, promotes the selected eligible reward to permanent ownership, increments lifetime prestige count and refreshes progression state. Reward purchases, wars and Prestige share guild-scoped coordination. Operator progression.prestige.enabled remains false by default per REQ-093.
  - 2026-09-25 operator adjustment: lifetime prestige maximum increased from 3 to 6. Prestige IV / V / VI temporarily reuse the existing approved 30,000 Gold Ore fee ceiling; the cap change does not introduce a new economy curve.
  - 2026-09-29 production cutover: Prestige and Chapter 2 reward purchasing now ship enabled by default. Persisted staging-default config is upgraded only when its exact legacy marker is still present; explicit custom disables remain authoritative. Missing reward/prestige accounts for live guilds are backfilled idempotently from canonical homes at startup, future guild creation initializes reward state in the same transaction, stale persisted Level 25 locale text is migrated to Level 100, and guild deletion cleans live reward ownership state. Historical XP is not converted into perks or prestige; a Level 100 guild must still purchase an eligible current-run perk before confirming Prestige.

- [~] **LG-S2-WAR-CUTOVER** Add a clean-slate Chapter 2 war-state reset and verify warfare statistics.
  - Tag: `TDD`, `MIGRATION`, `RELEASE`
  - References: REQ-108, REQ-024, REQ-033, REQ-039, REQ-057.
  - Findings: imported staging data showed Vibe apparently involved in roughly a dozen long-running wars while Warfare quick stats reported zero. Before cut-over, inspect the live database and distinguish stale legacy rows from current-code defects. Provide an explicit audited admin operation to clear/end all active wars plus incoming/outgoing declarations and peace-agreement state so Chapter 2 starts clean; do not rely on manual SQL deletion as the release procedure.
  - Follow-up evidence: /lumaguilds warcutover CONFIRM is explicit/admin-gated and safely cancels active/declared wars, rejects pending declarations, clears peace proposals and refunds provably unsettled wagers; ambiguous REVIEW payment state fails closed and is reported. Live-database cleanup and warfare-stat reconciliation remain pending.

- [~] **LG-S2-STATS-OVERHAUL** Rebuild the Statistics menu presentation around verified data.
  - Tag: `TDD`, `UI`
  - References: REQ-013, REQ-023, REQ-032, REQ-036, REQ-066, REQ-109.
  - Findings: the menu still largely resembles the legacy vanilla-icon UI. Remove the obsolete `Export Statistics` CSV button. Kill Trends, Periodic Statistics and other entries expose missing localization; Rivalry Statistics and Guild Achievements appeared empty; Top Killers did not appear to surface data; Top Contributors appeared inert; K/D Analysis and other legacy drill-downs require verification. Replace vanilla presentation with intentional Season 2 icons and make each retained view demonstrably data-backed; hide/remove unwired surfaces rather than shipping dead buttons.
  - Follow-up evidence: CSV Export is removed, the unwired Kill Trends entry remains hidden, war-stat load failures display explicit unavailable state rather than believable zeros, and delivered Season 2 art is wired for supported statistics controls with vanilla fallbacks. Representative live-data verification remains pending.

- [~] **LG-S2-LIVE-DB-READINESS** Run a Chapter 2 readiness audit against a copy of the current live database before the production migration.
  - Tag: `MIGRATION`, `RELEASE`
  - References: REQ-091, REQ-102, REQ-108, REQ-109.
  - Scope: report orphaned/disbanded guild records, unknown/missing owners, residual wars/declarations/peace state, guild balances versus canonical `vault_gold.balance`, and representative statistics/leaderboard source rows. Produce a before/after cleanup report and validate the migration on the copy before any production execution.
  - Follow-up evidence: migration/readiness tooling now detects orphan progression/home/member/rank/relation rows, invalid member-rank identity, ownerless guilds and level drift; war cut-over tooling is ready. The audit has not yet been run against a fresh copy of the current production database.

- [x] **LG-S2-STALE-ART** Integrate Astra stale-menu bank/statistics artwork and coordinated persisted-state toggle sprites.
  - Tag: UI, INFRA, TDD
  - References: REQ-099, REQ-105, REQ-109; Astra delivery outputs/season2-stale-menu-icons/NAME-MAPPING.md.
  - Evidence: existing lg_history, lg_automation and lg_nav_statistics IDs were reused; 17 collision-free new Nexo IDs use CMD 733239-733255; 19 delivered 32x32 textures were staged/output-packaged. Generic ON/OFF sprites are used only for real persisted settings/ally-home booleans; Active Automations remains read-only status. Kill Trends art is packaged but intentionally not exposed while that data surface remains unwired. Nexo regenerated SELFHOST pack without validator/placeholder errors.

> Visual-audit release gate: `LG-S2-UI` remains partial until the findings above are resolved/retested and the user performs another Java-client walkthrough. Bedrock validation remains a separate gate because the current staging runtime does not expose Floodgate/Cumulus classes to LumaGuilds.

---

## PR-17 â€” Season 2 Bedrock parity

> Source: `docs/season2-bedrock-parity-audit-2026-09-25.md` (BPAR-001..BPAR-020).
> Plan: `docs/superpowers/plans/2026-09-25-season2-bedrock-parity.md`.
> Contract: Bedrock may use Cumulus-specific presentation, but supported behavior, authority, canonical data and failure semantics must match Java. Static parity and real-client runtime acceptance are separate gates.

- [x] **LG-1801** Bedrock parity contracts, authorization, and navigation isolation.
  - Tag: `TDD`
  - References: REQ-110, REQ-120; BPAR-007, BPAR-009, BPAR-019, BPAR-020.
  - Evidence: SPEAR RED was captured by `BedrockGuildAuthorizationTest` failing compilation on the missing authorization boundary. `BedrockGuildAuthorization` now centralizes management permission checks; Bank auto-deposit/automation/budget/security fail closed and hide mutable settings from unauthorized players; Settings and rank management reuse the guard and recheck before mutation. Invite/kick/member-rank/disband/leave confirmation flows no longer directly construct Java guild menus. `BedrockMenuNavigator` now persists forward/step state, restores recovery state and clears player workflow state on cancellation. The Bedrock control panel exposes all ten Season 2 dashboard domains and routes Quests through the platform-aware factory (the dedicated Quest form remains LG-1802). Focused parity/auth/bank/locale contracts and `LayerRulesTest` are green; full `test shadowJar` passes 1,353 tests with 0 failures / 0 errors / 3 skips; `git diff --check` is clean.
  - Files: `BedrockGuildAuthorization.kt`, `BedrockBankSettingsEditor.kt`, Bedrock bank/settings/rank/confirmation/navigation/control-panel forms, localization, parity/authorization tests.

- [x] **LG-1802** Dedicated Bedrock Weekly Guild Quests form.
  - Tag: `TDD`
  - References: REQ-111, REQ-074..REQ-079, REQ-104; BPAR-001.
  - Evidence: SPEAR RED was captured by `MenuFactoryBedrockQuestsTest` failing compilation because `BedrockGuildQuestsMenu` did not exist. The new Cumulus form consumes only shared `QuestService` read/claim APIs, pages six quests at a time, renders `QuestDisplayFormatter` objective text, progress, XP/item rewards, leaderboard rank, claimed/completable/in-progress state, reset time and full-set bonus state, and dispatches claim/page/back callbacks onto the server thread. The factory now returns the native Bedrock form. Focused routing/wiring/parity/locale tests are green. One initial full run hit the pre-existing timing-sensitive Discord-role concurrency test; that test passed in isolation and the clean rerun of `test shadowJar` passes 1,357 tests with 0 failures / 0 errors / 3 skips. `git diff --check` is clean.
  - Files: `BedrockGuildQuestsMenu.kt`, MenuFactory/control panel/localization, `MenuFactoryBedrockQuestsTest.kt`, `BedrockGuildQuestsWiringTest.kt`.

- [x] **LG-1803** Bedrock Chapter 2 progression and six-prestige flow.
  - Tag: `TDD`
  - References: REQ-093, REQ-107, REQ-112; BPAR-002, BPAR-003.
  - Evidence: Chapter 2 Bedrock progression now consumes the shared reward catalog/purchase services and `GuildPrestigeService`. The progression form exposes explicit unavailable/disabled/not-Level-100/maximum/no-choice/ready prestige states, current/max prestige count, next fee and eligible retained rewards. Selection obtains the shared immutable `PrestigeQuote`; confirmation reuses that exact quote/transaction ID, returns rejected outcomes to selection, and reopens the same quote on uncertain failure for idempotent retry. Bedrock callbacks re-enter the server thread. The Chapter 2 reward route does not use the legacy `PerkType` catalog; legacy progression remains isolated to the disabled pre-Chapter-2 fallback. Focused Bedrock prestige, reward-catalog and prestige service/config tests are green.
  - Files: `BedrockGuildProgressionInfoMenu.kt`, `BedrockPrestigeSelectionMenu.kt`, `BedrockPrestigeConfirmationMenu.kt`, localization and Bedrock prestige contract/wiring tests.

- [x] **LG-1804** Bedrock Settings parity for open state, Lunar tracking, GUI theme and current persisted state.
  - Tag: `TDD`
  - References: REQ-106, REQ-113; BPAR-004.
  - Evidence: SPEAR RED is captured by `BedrockGuildSettingsSeason2ContractTest` with all three assertions failing before implementation. The Bedrock form now refreshes the guild from `GuildService`, renders persisted open/closed, Lunar tracking and all six `GuiTheme` choices, and uses the same `setOpen`, `setTrackingEnabled` and `setGuiTheme` mutations as Java. `MANAGE_GUILD_SETTINGS` controls are read-only when unauthorized and permission is rechecked before mutation; existing description/mode permission behavior remains distinct. Form callbacks return to the Bukkit server thread and the form is no longer cached across stale guild state. Focused Bedrock/Java settings contracts are green; full `test shadowJar` passes 1,365 tests with 0 failures / 0 errors / 3 skips; `git diff --check` has warnings only.
  - Files: `BedrockGuildSettingsMenu.kt`, `BedrockGuildSettingsSeason2ContractTest.kt`, shared GuildService/GuiTheme/localization contracts.

- [x] **LG-1805** Rebuild Bedrock Statistics around authoritative data and explicit unavailable/empty states.
  - Tag: `TDD`
  - References: REQ-109, REQ-114; BPAR-005.
  - Evidence: SPEAR RED is captured by BedrockGuildStatisticsTruthfulnessContractTest (3/3 failing before implementation). Bedrock Statistics now uses the same KillService, WarService, MemberService, BankService, GuildService, LeaderboardService, InvitationStatisticsService and progression repository data as Java. Fabricated 0/800 XP, always-active, join-time activity and 0/0/1 territory placeholders were removed. Supported kill/war/member-performance/recent/top-killer/top-contributor/top-inviter/K-D/periodic/rivalry/achievement/economy states are service-backed; empty and unavailable states are explicit; unsupported territory is omitted; no CSV/export surface exists. Existing paged invitation leaderboard behavior was preserved. Focused truthfulness/data-state/invitation/localization contracts are green; full test shadowJar passes 1,368 tests with 0 failures / 0 errors / 3 skips. JAR SHA-256 F185C98845056790BC96D05865233FE8189591303F355342ADBAD466EFD25413; git diff --check warnings only.
  - Files: BedrockGuildStatisticsMenu.kt, BedrockGuildStatisticsTruthfulnessContractTest.kt, statistics localization and existing invitation/data-state contracts.

- [x] **LG-1806** Bedrock Bank authorization and coherent navigation shell.
  - Tag: `TDD`
  - References: REQ-010..REQ-012, REQ-036, REQ-105, REQ-115; BPAR-006, BPAR-007.
  - Evidence: SPEAR RED is captured by `BedrockBankNavigationSafetyContractTest` failing on the missing Bedrock bank drill-down routes and management-navigation contract. The main Bedrock bank form now routes through `MenuFactory` to History, Statistics, Contributions, Automation, Budget and Security while keeping Deposit / Withdraw as the default transaction surface. Automation/Budget/Security are omitted for players without `MANAGE_BANK_SETTINGS`, and crafted management selections recheck that permission before navigation. Existing automation/budget/security forms and `BedrockBankSettingsEditor` also recheck the same authority before persistence. Deposits remain canonical `BankService.deposit` calls and withdrawals retain `withdrawOutcome` with `BankWithdrawalResult.Ambiguous` routed to the payout-review/pending message. Focused bank/localization contracts are green; full `test shadowJar` passes 1,371 tests with 0 failures / 0 errors / 3 skips. JAR SHA-256 `64A4373A93586E336D02F29C61154D685E4BC3D9786A609B9C1E45CE9EB44346`; `git diff --check` has warnings only.
  - Files: `BedrockGuildBankMenu.kt`, `BedrockBankSettingsEditor.kt`, Bedrock automation/budget/security forms, `en_US.yml`, `BedrockBankNavigationSafetyContractTest.kt`, `BedrockBankSettingsEditorTest.kt`.

- [x] **LG-1807** Bedrock Bank drill-down parity for history, statistics, contributions and automation state.
  - Tag: `TDD`
  - References: REQ-105, REQ-115; BPAR-008.
  - Evidence: `BedrockBankDrilldownParityContractTest` now covers the bounded/filterable history model, complete paged contribution list and executable-vs-retained automation state. Bedrock transaction history loads a bounded 500-row authoritative `BankService` window, pages 10 at a time and supports transaction-type, guild-member, date-range and text search filters while rendering the actual `TransactionType`. Member contributions page the complete bounded `BankService.getMemberContributions` result instead of truncating to ten. Automation now reads `BankAutomationService.getNextInterestRun`, exposes real interest status/countdown, keeps the three persisted-but-unexecuted automation flags visibly read-only, and only mutates the executing interest rate through the authorization-checked `BedrockBankSettingsEditor.saveInterestRate`. Focused Bedrock bank contracts are green; full `test shadowJar` passes 1,375 tests with 0 failures / 0 errors / 3 skips. JAR SHA-256 `4205E64FC4FA9E0EECCAD0CB7E6175A17F263F9ECB5980AAF3956DF7B8984DEF`.
  - Files: `BedrockGuildBankTransactionHistoryMenu.kt`, `BedrockGuildMemberContributionsMenu.kt`, `BedrockGuildBankAutomationMenu.kt`, `BedrockBankSettingsEditor.kt`, `en_US.yml`, `BedrockBankDrilldownParityContractTest.kt`.

- [x] **LG-1808** Bedrock homes, selected-member management and rank-editor convergence.
  - Tag: `TDD`
  - References: REQ-116, REQ-117; BPAR-010, BPAR-012, BPAR-013, BPAR-018.
  - Evidence: native Bedrock per-home rank access and inbound ally-home whitelist forms now use the shared home/relation services; paid home activation/payment-review semantics remain intact; selected-member flow now exposes supported rank-change and kick actions; Bedrock rank creation/editing uses the complete current `RankPermission` model while preserving rank identity and existing priority during ordinary edits. `BedrockHomeMemberRankParityContractTest` went RED (4/4 failures) then green. Focused home/member/rank, locale and architecture tests are green. Full `test shadowJar` passes 1,379 tests with 0 failures / 0 errors / 3 skips. JAR SHA-256 `94ECB2FEC0859E2976E83BEEDC506EC51D5B7D9077E31EB3E602AFABA56CF713`.
  - Files: `BedrockHomeAccessMenu.kt`, `BedrockAllyHomeAccessMenu.kt`, `BedrockGuildHomeMenu.kt`, `BedrockGuildMemberListMenu.kt`, `BedrockGuildMemberDetailMenu.kt`, `BedrockGuildRankManagementMenu.kt`, `BedrockRankCreationMenu.kt`, `BedrockRankEditMenu.kt`, `MenuFactory.kt`, `en_US.yml`, `BedrockHomeMemberRankParityContractTest.kt`.

- [x] **LG-1809** Bedrock Party and LFG end-to-end form parity.
  - Tag: `TDD`
  - References: REQ-118; BPAR-011, BPAR-014.
  - Evidence: `BedrockPartyLfgParityContractTest` started RED (4/4 failing) and is now green. A dedicated `BedrockLfgBrowserMenu` uses `LfgService.getAvailableGuilds()`, bounded paging and the shared join-requirements route; browser -> requirements -> join/result remains in Bedrock forms and paid admission stays delegated to `LfgService.joinGuild`. Party details now render persisted party state instead of an unavailable message; the fake mutable party-permission surface is replaced by truthful read-only guidance; party creation checks `canManageParties` before render and again before `PartyService.createParty`. Focused LFG/party service tests and the final Bedrock parity suite are green.
  - Files: `BedrockLfgBrowserMenu.kt`, `BedrockJoinRequirementsMenu.kt`, `BedrockGuildPartyManagementMenu.kt`, `BedrockPartyCreationMenu.kt`, `MenuFactory.kt`, `en_US.yml`, `BedrockPartyLfgParityContractTest.kt`.

- [x] **LG-1810** Bedrock Warfare/Diplomacy option parity without forking lifecycle logic.
  - Tag: `TDD`
  - References: REQ-039, REQ-108, REQ-119; BPAR-015, BPAR-016, BPAR-017.
  - Evidence: `BedrockWarDiplomacyParityContractTest` started with 2/4 failures, exposing missing time-survival configuration and missing declaration authorization boundaries, then went green. Bedrock declaration now matches the Java-supported KILLS, TIME_SURVIVAL and claims-conditional CLAIMS_CAPTURED objective surfaces, uses the configured kill cap, rechecks `DECLARE_WAR` before render and mutation, and continues to create declarations only through `WarService` with no menu-side escrow. War declaration accept/reject/cancel, wager state, history/stats and peace remain authoritative `WarService` flows; alliance/truce/peace request lifecycle remains `RelationService` backed. Focused War/Relation tests are green.
  - Files: `BedrockGuildWarDeclarationMenu.kt`, `BedrockGuildWarManagementMenu.kt`, `BedrockPeaceAgreementMenu.kt`, `BedrockGuildRelationsMenu.kt`, `en_US.yml`, `BedrockWarDiplomacyParityContractTest.kt`.

- [x] **LG-1811** Bedrock localization and platform-truthfulness cleanup.
  - Tag: `TDD`
  - References: REQ-120; BPAR-014 plus all repaired Bedrock flows.
  - Evidence: `BedrockLocalizationTruthfulnessContractTest`, `LocaleContractTest`, `GuildDescriptionWiringTest` and `GuildDescriptionContentTest` are green. Audited Bedrock Party/LFG/War/Diplomacy flows have no hardcoded unavailable/coming-soon/Java-client fallbacks or literal `sendMessage` strings; stale unused Bedrock fallback adapter/locales were removed; legacy Java party text keys now contain truthful current-state descriptions rather than roadmap promises. Dynamic names remain plain form text and guild descriptions use `GuildDescriptionContent.plainText`, preserving Discord invite URLs visibly for Bedrock.
  - Files: Bedrock Party/LFG/War/Diplomacy forms, `MenuFactory.kt`, `en_US.yml`, `BedrockLocalizationTruthfulnessContractTest.kt`, locale/description contracts.

- [ ] **LG-1812** Bedrock full-suite and real-client release acceptance.
  - Tag: `INFRA`
  - References: REQ-095, REQ-120; BPAR-020.
  - Evidence: automated/static and staging-infrastructure gates are complete: focused Bedrock parity plus architecture/localization/resource contracts are green; final full `test shadowJar` passes **1,393 tests, 0 failures, 0 errors, 3 skipped**; JAR SHA-256 `040C47B3AAD1AC015928389536440CC355C286EC602802F369BB0B39056F5572`; `git diff --check` has no errors (line-ending warnings only), `gradlew check` is green, and Semgrep `p/kotlin` reruns clean with 9 rules / 795 tracked targets / 0 findings (one non-blocking PartialParsing warning in `BedrockGuildSelectionMenu.kt` around `open()` calls); no detekt/ktlint/spotless/checkstyle analyzer is configured. Local-only staging boots that exact JAR with Geyser 2.11.3-b1247, Floodgate 2.2.5-b141, bundled Cumulus, and ViaVersion 5.12.0; Geyser is bound to `127.0.0.1:19132` and Java to `127.0.0.1:25570`. LG-1812 runtime probing also exposed a real SQLite watchdog risk in bank audit pruning: `pruneAuditLogs` was performing database deletes on the Bukkit main thread. `BankInterestScheduler` now keeps inventory-sensitive interest settlement on the main thread but runs retention pruning asynchronously on an offset hourly cadence; the audit cache is concurrency-safe, and `BankInterestSchedulerThreadingContractTest` covers both thread placement and shutdown cancellation. After redeploy/restart, the first five-minute interest cycle and first asynchronous prune window passed with no `SQLITE_BUSY`, database-lock, or watchdog entries, and the server remained responsive to `bedrockcachestats`. **Still open:** the required real Bedrock-client walkthrough and independent final Java/Bedrock sign-off.
  - Files: tests, `BankInterestScheduler.kt`, `BankRepositorySQLite.kt`, `BankInterestSchedulerThreadingContractTest.kt`, `docs/season2-runtime-validation.json`, validation docs, local staging only.

> PR-17 dependency order: LG-1801 first; LG-1806 before LG-1807; LG-1802..LG-1810 before LG-1811; LG-1812 last. P0 findings (Quests, Prestige, Statistics truthfulness, bank authorization, parity-test gate) block Chapter 2 Bedrock sign-off.

## Guild rank customization (2026-10-03)

- [x] Add legacy/hex rank colors with limits based on visible text and shared Java/Bedrock validation.
- [x] Persist a guild-wide rank-chat toggle guarded by MANAGE_GUILD_SETTINGS, exposed in rank/settings menus and /g ranks chat on|off.
- [x] Apply the next-message setting to RoseChat guild formats and direct guild-chat delivery, preserving other channels and guilds.
- [x] Verify formatted names, duplicate identity, permissions, repository reload persistence, disabled output, failure handling, and schema creation/repair locally. Preserve rank IDs and immutable claim-permission profiles; strip colors from Discord profile text and name-based leader/officer channel matching.
- Validation: `gradlew.bat check shadowJar '-PreleaseVersion=3.0.15-rank-customization-test.1' --console=plain` passed: 1,462 tests, zero failures/errors, four skipped. Wiki frontmatter validation passed for 42 pages; all 13 help topics remain in parity. `git diff --check` passed.
- Test artifact: `build/libs/LumaGuilds-3.0.15-rank-customization-test.1.jar`; SHA-256 `8821A1B743D71E0ACE2F60CDFCF84C450C0A97E62E06F731E9DB076DE2EE6DF9`.
- [ ] Live Paper/RoseChat send-path verification, Java/Bedrock client menu walkthrough, and MariaDB runtime verification remain separate. Production was not changed.

## Guild chat RC-4 and bare hex rank correction (2026-10-04)

- [x] Diagnose production `/gc` failure from `latest.log`: LumaGuilds 3.0.17 calls the nine-argument `ChannelMessageOptions` constructor missing from installed RoseChat RC-4, throwing before delivery.
- [x] Copy the runtime record while replacing only `format`, retaining all options, including newer bypass flags. Keep the shared channel format unchanged.
- [x] Accept the reported `#f99801Founder` syntax in shared rank validation/rendering; retain existing `&#RRGGBB`, repeated legacy hex, identity rules, and visible/raw limits.
- [x] Render nested validation messages before Nexus placeholder interpolation in rank creation and editing.
- [x] Prove binary compatibility locally: compile against the old nine-component API and run the same channel/record-copy tests with the eleven-component `RoseChat-RC-4-discord-rank-26.2-test.7.jar` using `-ProseChatRuntimeJar=../rosechat-26.2/build/libs/RoseChat-RC-4-discord-rank-26.2-test.7.jar`. Both focused runs pass. This is not the exact production test.5 artifact or a live send test.
- [x] Full local validation and test artifact finalization: `gradlew.bat check shadowJar '-PreleaseVersion=3.0.18-guild-chat-rc4-test.1' --console=plain` passes, 1,497 tests, zero failures/errors, four skipped. Test artifact: `build/libs/LumaGuilds-3.0.18-guild-chat-rc4-test.1.jar`; SHA-256 `4D15FC67FAA4610C6C0C453658892557FA2503E7689F6E4DAB7A21817108BB37`. `git diff --check` passes.
- [ ] Live `/gc` delivery and rank rename acceptance. Production inspection was read-only; no upload, restart, or activation occurred. Codacy MCP analysis is unavailable in this session.

### SPEAR refinement and canonical delivery gate (2026-10-04)

- Spec: REQ-063 remains the behavior contract. Fetch and inspect current main before refinement; preserve every runtime option and both supported hex syntaxes.
- Prove: production stack trace and focused old/new-runtime regressions are existing evidence, not a new historical test-first claim. The GitHub build passed on `2ffde89954e16ea102f29e4c6c42337e934fdd30`; Codacy reported 35 review annotations.
- Engine: this pass changes documentation/style only; no behavior change is intended. No new behavioral tests are needed for formatting corrections.
- Arch: keep compatibility copying in infrastructure and shared color validation in its existing utility; retain Java/Bedrock consumers.
- [x] Implement the annotation corrections and rerun local checks: focused color/feedback/locale/channel tests pass; old-API-compiled channel/copy tests pass with the newer RC-4 runtime; `gradlew.bat clean check --console=plain` passes with 1,497 tests, zero failures/errors, four skipped. Formatting, documentation, visibility, constants, and shared build configuration were corrected. Reflective spread arguments remain intentional at the variable-arity compatibility boundary, with narrow documented suppressions. Hosted results must be checked against the exact updated PR head separately.
- Unmerged local test artifact, built only after `clean check` passed: `build/libs/LumaGuilds-3.0.18-guild-chat-rc4-test.2.jar`, SHA-256 `696D03E160CE9EA0594939AA7241E6737E5AB7222207102BA4F19854C44E6F84`. This does not authorize production deployment.
- SPEAR tooling boundary: this checkout has no project-local EARS validator or state helper. Requirements and this task/evidence record provide traceability; no automated SPEAR gate is claimed.
- [ ] Canonical delivery: merge the reviewed source through the normal process, update/verify the owning monorepo pin, and build/verify the resulting clean merged commit before any production deployment. No merge or production activation is authorized by this workflow update.
- Verified live owning monorepo: `BadgersMC/enthusia-network`, `plugins/luma-guilds` pins `c427d5dbc4838c95bcde45d57be14a6b6980ff8e`; `plugins/rosechat` pins `cf8a7b040f7194a0bf26d98096493bbb7e53efa9`. The guild pin predates the recent rank feature and this fix. Updating it must include the merged fix and receive combined-build validation; a standalone build is insufficient deployment evidence.
## Guild emoji safety â€” 2026-10-04

- [x] **Guild emoji safety** â€” block GUI glyphs at persistence and all guild-emoji placeholder renderers.
  - Tag: `TDD`
  - References: `docs/plans/2026-10-04-guild-emoji-safety.md`; REQ-025 public Nexo API
  - Evidence: main `6c9f5a5`; live TAB suffix uses `guild_emoji`; live gold/crimson GUI glyphs are height 256 and not emojis. `NexoEmojiService.doesEmojiExist` accepts any registered glyph and absent-plugin format fallback; `GuildServiceBukkit.setEmoji` omits existence validation; `LumaGuildsExpansion.convertEmojiToNexoPlaceholder` delegates saved names without validation. RED: unresolved-glyph regression failed on main. GREEN: full check passes 1,502 tests, zero failures/errors, four skips; architecture checks and diff check pass. Checkpoint snapshot shows Vegas uses valid :imp:; generated and published pack SHA-256 match, mapping imp to a 9-pixel purple face. This guard is preventive hardening; screenshot root cause and client acceptance remain open. See linked plan for boundaries.

---

## Enthusia GUI icons — local branch `enthusia-gui-icons` (operator, Fain)

> Local-only work: no push and no PR until the operator says so. Branch rebased onto `origin/main` 66caca6 (#192) on 2026-10-01. Verification build: offline Gradle 9.1.0 with the operator's cached dependencies (`~/.gradle` + `~/.m2` from the PC) and a Temurin 25.0.2 runtime as the Java 25 toolchain; MockK self-attach enabled for the sandboxed test JVM only (init script, not committed). Baseline `origin/main` on the same setup: green.

- [x] **LG-1900** Bedrock fallback for Java chest menus: vanilla icons and plain titles (opt-in).
  - Tag: `TDD`
  - References: REQ-110..REQ-120 (Bedrock parity); PR-17 global constraint "supported Bedrock flows stay in Cumulus forms"; Paper `InventoryOpenEvent#titleOverride`; PacketEvents 2.11.2 `WrapperPlayServerWindowItems` / `WrapperPlayServerSetSlot`.
  - Scope: only Java chest menus that still reach a Bedrock player (Cumulus unavailable, Bedrock menus disabled, or a menu without a form). Nexo icons built through `NexoItemProvider.getItemStackOrFallback` carry their vanilla fallback in PDC `lumaguilds:bedrock_icon`; `MenuIconAdapter` swaps tagged icons in window packets and drops the `guild_bg_*` glyph from themed titles. Quest reward items use `getItemStack` and stay untagged so they stack.
  - Evidence: `BedrockIconsTest` 3/3, `MenuIconAdapterTest` 8/8 green. Production already maps ~60 `lg_` icons for Bedrock through Geyser custom items (`Geyser-Velocity/custom_mappings/luma-enthusia-nexo.json`, pack `Luma-Enthusia-Unified-Bedrock-1.0.16`), so both behaviours are now **opt-in**: `bedrock.java_menu_vanilla_icons` and `bedrock.java_menu_plain_titles`, default false (`ConfigLoaderConsistencyTest` covers defaults and loading). Still open: a real Bedrock-client walkthrough, including whether Nexo rewrites titles before `InventoryOpenEvent`.

- [ ] **LG-1901** Show the custom Enthusia icons to Bedrock players through Geyser custom items.
  - Tag: `INFRA`
  - References: Geyser custom items v2 (`item_model` mappings, Bedrock resource pack required — https://geysermc.org/wiki/geyser/custom-items/); Nexo Scaffolding add-on (https://docs.nexomc.com/addons/scaffolding, needs Nexo 1.26+ and Geyser 2.11.0-SNAPSHOT+); Rainbow (https://geysermc.org/wiki/other/rainbow/).
  - Finding 2026-10-01: a Bedrock pipeline already exists on the Velocity proxy (`Geyser-Velocity`): custom mappings `luma-enthusia-nexo.json` (123 entries, format v2: `legacy` by custom_model_data and `definition` by `nexo:` item model) and pack `Luma-Enthusia-Unified-Bedrock-1.0.16.mcpack`. Scaffolding is not needed: extend that pipeline instead.
  - Prepared (not live): pack **1.0.17** (42 existing icons retextured with the Enthusia art, 83 new icons) and merged mappings (206 entries; new ones are `definition` type on `nexo:<id>`). Backup of the live mappings saved and byte-verified at `Geyser-Velocity/staged-enthusia-gui-20261001/luma-enthusia-nexo.json.backup-before-enthusia-gui`. Uploading the new pack/mappings to the proxy was stopped by the session's safety check (shared production resource); the files are in the staging kit for the operator. Going live = replace the mappings file + swap 1.0.16 for 1.0.17 in `packs/` + proxy restart, and only after the matching Nexo items exist on the backend.
  - Production check 2026-10-01 (Bloom.host file manager, read-only): Scaffolding is **not installed** (not in `plugins/` or `plugins/Nexo/`). Backend has `nexo-1.28.jar` (meets Scaffolding's Nexo 1.26+), `floodgate-spigot.jar`, `packetevents-spigot-2.13.0.jar`, `ProtocolLib-26.2-dev`, `LumaGuilds-3.0.4-guild-chat-fix.4.jar`, ViaVersion/ViaBackwards 5.12.0, on Leaf 26.2. **No Geyser jar on the backend** — Geyser must run on the proxy, so its version is still unknown and Scaffolding would need to deploy mappings where Geyser actually runs.
  - Next step (operator): confirm the Geyser version/location on the proxy (needs 2.11.0-SNAPSHOT+). Staging already runs Geyser 2.11.3-b1247 (LG-1812), so trial Scaffolding there first.
  - Plan: prefer Scaffolding if production meets its requirements; otherwise generate the Geyser v2 mappings + Bedrock pack from `resourcepack/enthusia-icons` (needs one icon's `item_model` value via F3+H). When Bedrock mappings are live, add a config switch so `MenuIconAdapter` stops swapping icons for Bedrock players (the title cleanup stays).
  - Evidence: none yet.

- [x] **LG-1902** Vanilla menu style for guilds that do not want the custom look.
  - Tag: `TDD`
  - References: REQ-096, REQ-099 (GUI themes); LG-S2-THEME; LG-1900 (shared icon swap).
  - Scope: new `GuiTheme.VANILLA` (`hasBackground = false`), stored by enum name like every other theme (no migration). `MenuTitleBuilder` returns the plain title (white reset to the default chest colour, no glyph or shifts). Settings → GUI Theme offers it as a plain chest swatch; the Bedrock settings form lists it automatically. Members of a Vanilla-style guild are sent vanilla item icons by `MenuIconAdapter`, re-evaluated on every inventory open.
  - Evidence: probes written first — `MenuTitleBuilderTest` (vanilla: no glyph/shift, colour reset, every other theme still has a background), `GuildSettingsThemeSelectorContractTest` (chest swatch), `MenuIconAdapterTest` (themed Java keeps icons; Vanilla-style and Bedrock get vanilla; switching back restores; guildless keeps icons; quit clears). RED captured 2026-10-01 by removing the vanilla branch in `MenuTitleBuilder` and the vanilla-style lookup in `MenuIconAdapter`: exactly the three vanilla probes failed (title glyph, title colour, vanilla-style icons); GREEN with the implementation. Without PacketEvents, Vanilla-style guilds lose the background but keep custom icons.

- [x] **LG-1903** Verify the branch end to end and stage it on SMP Test Server (`5d109214`).
  - Tag: `INFRA`
  - References: LG-1900..LG-1902; operator request 2026-10-01 ("ensure that the menu and icons are functional", "stage the plugin in SMP Test", no proxy change live, no restarts).
  - Refine fixes found by the first real run: 5 contract failures, all from this branch — 107 locale lines left unused by the Guild Actions/tooltip rewrite removed (dead-key baseline 0); `menu.bank.back_to_control_panel` kept (bank sub-menus read it via `getLocalizedString`) and declared as a localized helper key; war-objective claims icon given a drawable glyph (was blank); banner contracts follow `GuildBannerItemResolver.resolveForDisplay`.
  - Evidence: full `test` **1,460 tests, 0 failures, 0 errors, 4 skipped** (includes `LayerRulesTest`, `LocaleContractTest`, `ConfigLoaderConsistencyTest`); `shadowJar` → `LumaGuilds-3.0.4-enthusia-gui.2.jar`, 24,838,126 bytes, class version 69, SHA-256 `1c8a88de2b03449c4225caa43189e4f996427eb5e948962abf166a482443fdbe`.
  - SMP Test survey (read-only): LumaGuilds `2.1.25-network-compat`, Nexo 1.28, Floodgate, PacketEvents 2.14.0; `lg_` items CMD 733000–733103 with `nexo:lg_*` item models; `guild_bg_*` glyphs for the six original themes, rows 3–6, `ascent: 14`, `height: 256`, chars U+A000–U+A017. New glyphs use U+A040–U+A05D; new items CMD 733400–733482.
  - Done on SMP Test: backups of the 9 Nexo item/glyph files in `plugins/Nexo-backup-enthusia-gui-20261001/` (byte-verified); an archive of `plugins/LumaGuilds` was requested (confirm it under `plugins/archive-*.tar.gz`).
  - Staged on SMP Test 2026-10-01 with operator approval: 42 existing `lg_` items repointed to `lumaguilds:enthusia/*` (byte-verified writes); `nexo-enthusia-gui-assets.zip` extracted into `plugins/Nexo/` (122 icon textures, 30 theme backgrounds, `items/lg_enthusia_gui.yml`, `glyphs/enthusia/lumaguilds_enthusia_styles.yml`); `LumaGuilds-2.1.25-network-compat.jar` → `.pre-enthusia-gui.disabled`.
  - Boot 1 (13:30, `3.0.4-enthusia-gui.2`): clean enable, schema v41, Nexo loaded every item and regenerated the pack with no errors for the new files — but `PacketEvents not available`: packetevents enabled after LumaGuilds despite the softdepend. Fixed (adapter now hooks on `PluginEnableEvent` for packetevents; 3 new probes), suite 1,463 / 0 / 4.
  - Boot 2 (13:54, `3.0.4-enthusia-gui.3`, SHA-256 `f103f90adce1a005a84cb4028e80d23ea99c32976b140a7c3d7fae13f4143733`): `Menu icon adapter waiting for packetevents to enable` → `Menu icon adapter active` one second later; `Done (38.634s)`. Remaining LumaGuilds warnings are pre-existing (SMP Test config still lists removed perks `CUSTOM_BANNER_COLORS`/`ANIMATED_EMOJIS`; DiscordSRV not connected on test). The `.2` jar is kept as `.superseded.disabled`.
  - Still open: human Java walkthrough on SMP Test (dashboard, Guild Actions, theme picker incl. Vanilla, Declare Enemy, progression sources, quests and toast); Bedrock go-live stays with LG-1901 (proxy untouched apart from the mapping backup).

- [x] RETIRE-AXKOTH-147 implementation/local proof: remove unused team hook, API dependencies, repository and soft dependency; preserve guild state/war services. Evidence: docs/retired-axkoth.md. Clean build: 1,538 cases, zero failures/errors, four existing skips; compile/test runtime graphs contain no AxKoth/axapi. Hosted checks and maintainer review remain separate gates; production unchanged.
## Discord role cleanup delivery (2026-10-06)

- [ ] **LG-1506-CLEANUP** Remove legacy managed roles below the configured minimum while preserving completed prestige.
  - Tag: `TDD`
  - References: REQ-071
  - Spec: Existing links alone do not establish eligibility. The configured minimum remains 50 by default; recorded completed prestige preserves eligibility after level reset. Only persisted managed role IDs are deleted.
  - Prove: Current canonical main a15b244 uses `repository.get(guildId) != null` as a permanent unlock, explaining retained legacy test roles. Recovered existing Oct 1 regressions; no historical red/green result is claimed for this run.
  - Engine: Recovered eligibility/deletion changes from 05a56f0 and 25b8a86 onto current main. Failed eligibility reads preserve links; deletion failures retain links for retry. Cleanup runs at startup and on the existing five-minute reconciliation schedule.
  - Arch: Reward ownership is queried through its application repository; Discord operations remain in the infrastructure gateway. Persisted schema is unchanged. Current focused architecture and Koin graph checks pass. DiscordSRV 1.30.5 JDA getRoleById/createRole/setName signatures were inspected against the locally downloaded runtime.
  - Refine: Focused role service, listener, SQL repository, architecture and Koin tests: 36 tests, zero failures. Full `test shadowJar` on Java 25 / Paper 26.2: 1542 tests, 0 failures, 0 errors, 4 skipped; build passed. Exact PR-head GitHub checks are pending.
  - Tooling: This checkout has no project-local EARS validator or SPEAR state helper. REQ-071 and this evidence/task record are maintained directly; no helper validation is claimed.
  - Acceptance boundary: No Discord roles have been deleted in this run. Merge, canonical network pin/build, deployment/activation and live role verification remain required.

## Guild bank entry and chat cooldown review ? 2026-10-08

- [x] **LG-2001** Direct bank entry for guild members.
  - Tag: `TDD`
  - References: REQ-122.
  - Scope: `/guild bank` and `/g bank` route current members through the existing platform-aware menu factory without granting or bypassing bank mutation permissions.
  - Acceptance: Java/Bedrock menu routing and membership denial are covered by regression tests; live client validation remains separate.
- [x] **LG-2002** Apply configured chat cooldowns.
  - Tag: `TDD`
  - References: REQ-123.
  - Scope: announcement and ping cooldown checks use current configuration while retaining existing hourly limits; non-positive cooldowns disable only the time-based gate.
  - Acceptance: configuration and service regressions are covered by automated tests.
- [ ] **LG-2003** Reconcile remaining integration/client gaps separately from this PR.
  - Tag: `DOC`
  - Scope: no unrelated home, shop-XP, menu-asset, or progression policy changes belong in this bank/cooldown repair.

Sanitized rebuild note: this task slice is replayed on current post-#223 `main`; inherited #208/#209 history and private asset tests are intentionally excluded. Hosted CI and live client acceptance remain separate merge gates.

## Guild-shop XP (REQ-134)

- [x] **SHOP-XP-SPEC** ? Approved flat award, guild/buyer caps, pair cooldown, own-guild exclusion and no refund/clawback policy; see `docs/guild-shop-xp.md`.
- [x] **SHOP-XP-ENGINE** ? Durable prepare/abort/complete receipts, atomic XP/cap/cooldown persistence, prestige/chapter fencing and version-2 JDK-only companion API. Duplicate delivery refreshes progression only when that call actually commits XP.
- [x] **SHOP-XP-VALIDATE** ? Sanitized validation passed: 23 focused SQLite/provider/config tests with zero skips/failures/errors; full `test shadowJar` produced 1,640 tests with zero failures/errors and 14 optional/environment skips. Earlier feature work also exercised nine native MariaDB shop-XP cases; that native profile was not rerun after the API-v2 hardening.
- [x] **SHOP-XP-HOSTED** ? Sanitized one-commit PR #226 passed exact-head Gradle, Codacy (0 annotations), and CodeRabbit, then merged as `bfa6931e`.
- [ ] **SHOP-XP-LIVE** ? Requires canonical Market #197/#198/#200 delivery plus combined pins/build and staging/live outside/own-guild, restart/retry and prestige walkthrough. No production acceptance is claimed by source tests.

## Member tooltip rank colors (REQ-063)

- [x] **MEMBER-RANK-COLOR** Render stored legacy/hex rank colors in Java member-list lore through the existing converter. Three real-inventory regressions reproduce literal hex before the fix and pass afterward; stored names remain unchanged. Full local `test shadowJar`: 1,645 cases, zero failures/errors, 14 existing optional/environment skips. See `docs/plans/2026-10-10-member-rank-tooltip.md` for SPEAR and private preview evidence.
- [ ] **MEMBER-RANK-DELIVERY** Exact-head hosted checks, maintainer review/merge, canonical release/pins and deferred in-game tooltip acceptance remain separate. Production unchanged.

Menu audit follow-up (REQ-063):
- [x] Audit all Java and Bedrock rank-name presentation sinks; repair 11 additional menu classes and their rank-change feedback.
- [x] Preserve raw editable input defaults, rank IDs, ordering, permission checks and persistence.
- [x] Run 18 focused rank-converter, Java inventory and native-form regressions with zero failures/skips; record full build and exact-head hosted checks separately.
- [x] Expand the private clickable preview to the affected screen families; in-game acceptance remains deferred.

## Guild checklist correctness sanitized rebuild (REQ-128/129/131)

- [x] **CHECKLIST-AUTHORITY** — Rank/member service boundaries reject peer/self escalation and reserve every transition to or from owner rank for atomic ownership transfer; admin override does not bypass owner integrity.
- [x] **CHECKLIST-OWNERSHIP** — Ownership transfer compare-and-set writes both member ranks in one transaction and publishes success only after commit.
- [x] **CHECKLIST-HOMES** — `/guild home` completion uses the same access decision as teleportation while management completion retains the complete home set.
- [x] **CHECKLIST-DISBAND** — Relation cleanup supports historical/current MariaDB relation layouts inside the existing disband transaction while retaining reward and cosmetic ownership cleanup.
- [x] **CHECKLIST-FOCUSED** — Sanitized post-#226 focused validation passed 21 tests with zero skips/failures/errors.
- [x] **CHECKLIST-FULL** — Single-commit publish tree passed clean `test shadowJar`: 1,659 tests, zero failures/errors, 16 optional/environment skips; Shadow JAR produced.
- [ ] **CHECKLIST-HOSTED** — Require exact-head Gradle, Codacy, and CodeRabbit before merge; live/database acceptance remains separate.

- [x] **LG-2013** Earned holiday pumpkin guild emoji.
  - Tag: `TDD`
  - References: REQ-148; EnthusiaHolidays REQ-GUILD-EMOJI-001.
  - Evidence: current main bfa6931 checks only actor emoji permission and rejects the tag's non-emoji glyph; the existing GuildCosmeticUnlocks string API can store EMOJI without an ABI change. Regression and delivery evidence: docs/evidence/holiday-pumpkin-emoji.md. EARS/state helpers absent; manual traceability used.

- [x] **CHAT-RECONNECT** Optional guild-wide reconnect reset in Java/Bedrock settings.
  - Tag: `TDD`
  - References: REQ-135.
  - Evidence: sanitized replay keeps only the reconnect feature commits on current main and omits obsolete #213 integration history. Historical branch validation recorded 58 focused contracts, a clean 1,673-test suite with zero failures/errors and four skips, 59 native MariaDB cases, and the actual companion runtime contract with zero skips; Codacy refinements passed that integration build. Fresh exact-head hosted checks remain required after this replay. Persistence, authority, stale forms, configured channels, and disconnected/replaced sessions are covered. See `docs/chat-reconnect.md`. Production remains unchanged.
- [x] **COMMUNITY-UI** Implement approved G20/G21/G22/G24/G25 with personal chat settings, optional channel indicator, permission-safe individual rank selection and bounded public directory details.
  - Tag: `TDD`
  - References: REQ-136 through REQ-139; `docs/community-ui.md`.
  - Evidence: category-opening regression failed against the prior implementation then passed; native SQL failure reproduced and fixed. Historical branch validation recorded a 1,679-test suite with four unrelated skips and 61 native cases with zero skips. Shared service/SQL contracts and the actual companion runtime were verified. Fresh exact-head hosted checks and real Java/Bedrock acceptance remain separate. Production remains unchanged.

- [x] **COMMUNITY-CODACY** Inspect #215 provider results directly, refine public directory types, new-code formatting and method boundaries, preserve literal locale/wiring contracts, rerun full and native SQL validation, then inspect the published head. EARS/state helpers remain absent; manual evidence is in `docs/community-ui.md`. Hosted completion is a separate gate.
- [x] **VAULT-PERMISSIONS** Enforce current access and operation-specific inventory permissions (REQ-140).
  - Tag: `TDD`
  - Evidence: historical branch validation recorded 75 focused tests and a 1,564-test Java 25 suite with zero failures/errors and four external skips. Fresh exact-head hosted checks and deferred in-game acceptance remain separate. See `docs/vault-inventory-permissions.md`. Production remains unchanged.
- [x] **ALLY-HOME-MENU-AUTHORIZATION** Reauthorize rendered ally-home menu clicks against current guild/home/access state.
  - Tag: `TDD`
  - References: REQ-141.
  - Evidence: historical branch regressions failed four of five stale-menu cases before the fix and passed all cases after current-home/current-access resolution; the final focused profile also covered newly granted access and current eligible-list denial. A Java 25 offline test/shadowJar run recorded 1,543 tests with zero failures/errors and four external skips. Fresh exact-head hosted checks and deferred in-game acceptance remain separate. See `docs/ally-home-menu-authorization.md`. Production remains unchanged.
- [x] **STALL-ALLIANCE-ACCESS** Expose active alliance lookup and permission-safe stall manager controls.
  - Tag: `TDD`
  - References: REQ-143, REQ-144; existing REQ-136 and REQ-139.
  - Evidence: sanitized replay keeps the four direct stall feature/review commits and omits obsolete stack merges, AxKoth recovery, and dependency-reconciliation history. `GuildStallManagerControls` preserves both `guildsales` and `stallaccess` shortcuts while rechecking `EDIT_SHOP_STOCK`; `GuildAllianceLookup` accepts only active distinct-guild ALLY relations. Historical combined validation recorded 1,714 Java 25 cases with zero failures/errors and 15 external skips, including the Market artifact contract. Fresh exact-head hosted checks and live Java/Bedrock acceptance remain separate. See `docs/stall-access-verification.md`. Production remains unchanged.
- [x] **GUILD-GETTING-STARTED** Permission-aware Java/Bedrock onboarding with a one-time membership prompt.
  - Tag: `TDD`
  - References: REQ-145, REQ-146.
  - Evidence: sanitized replay carries only the Getting Started feature on the current reviewed stack; retired AxKoth removal and old stack-merge history are intentionally excluded because AxKoth is already retired on `main`. Historical feature validation recorded a clean 1,741-case build with zero failures/errors and 15 existing external skips; all 27 new cases and four native MariaDB contracts executed. Fresh exact-head hosted checks, independent review and real Java/Bedrock acceptance remain separate. See `docs/guild-onboarding.md`. Production remains unchanged.
- [x] **VAULT-ECONOMY-LIFECYCLE** Re-resolve Vault Economy registration for late provider startup, unregister and replacement.
  - Tag: `TDD`
  - References: REQ-149.
  - Evidence: the historical TEST branch reproduced stale-provider behavior and recorded 24 focused cases plus a 1,752-test full suite with zero failures/errors and 20 optional skips. This sanitized rebuild contains only the provider lifecycle source/test correction and evidence; fresh exact-head hosted checks remain required. See `docs/test-startup-cleanup.md`. Production remains unchanged.

## Personal invite block delivery (REQ-150/151)
- [x] Refine PR #232 persistence, filtered lookup/counts, routing and viewer filtering; run focused/full checks and publish source fixes.
- [x] Address all three manual CodeRabbit findings; prove native MariaDB repair and verify the installed TEST Friends connector against the current Guilds API. Cross-server caches remain startup snapshots; real-client acceptance is deferred.
- [ ] Complete exact-head hosted quality/review gates and maintainer review; merge and real-client acceptance remain separate. Current main inspected at283d75f1; existing fork head db53a274. Project EARS/state helpers absent; manual evidence in docs/plans/2026-10-13-invite-block-review.md. No merge or production authorization.

## Local quest discovery - no PR requested

- [x] **QUEST-STALL-REFINEMENT** Verify all short/menu quest routes, add progression quest navigation and semantic stall icons (REQ-QUEST-DISCOVERY-4, REQ-STALL-ICONS-1). Local Java 25 full test/shadowJar passed 1,789 cases with zero failures/errors and 16 optional environment skips. Real ACF routing and Java/Bedrock permission checks execute without skips. Private artwork and local preview remain outside the public repository; no deployment or PR. Evidence: docs/plans/2026-10-13-quest-stall-refinement.md.
- [x] **QUEST-DISCOVERY** Member command, availability reminders and spawn leaderboard placeholders.
  - Tag: `TDD`
  - References: REQ-QUEST-DISCOVERY-1/2/3.
  - Evidence: current canonical main bfa6931 inspected. GuildCommand.onMenu gates management ranks; existing quest menus already check membership. Existing weekly quest placeholders cover objectives and own progress, but not top guild scores. No project EARS/state helpers or generic verification.md present. Local implementation complete: 1,643 tests passed, 14 optional/environment fixtures skipped; local unmerged shadow JAR built. See docs/plans/2026-10-11-quest-discovery-verification.md. No historical red/green claim; client/spawn acceptance remains deferred. No production modifications or PR.
- [x] **RECRUITMENT-PAYMENT-REVIEW** Confirm paid command joins, preserve typed recovery outcomes and release only proven-safe reservations.
  - Tag: `TDD`
  - References: REC-018 in `docs/plans/guild-recruitment.md`.
  - Evidence: two reproduced regressions; full local 1,839-case check with zero failures/errors and 16 existing optional skips; final focused checks and 22 native MariaDB cases pass. Hosted checks and client acceptance remain separate gates. No TEST or production changes.

- [x] **RECRUITMENT-READERS** Preserve recruitment context when reading application details and guild guides.
  - Tag: `TDD`
  - References: REC-019 in `docs/plans/guild-recruitment.md`.
  - Evidence: page ownership, authorization revocation, Unicode/word wrapping and inventory dismissal regressions; full local check passes. Modern Java dialog and Bedrock native form serialization compile against existing APIs; real client acceptance remains outstanding. Private interactive preview checked at 320, 390 and 760 pixels with all three client presentations. No server upload, reload or restart.

- [x] **MODERN-GUILD-PRESENTATION** Native recruitment pages, grouped settings, progression overview and per-quest rankings with guarded callbacks.
  - Tag: `TDD`
  - References: REC-020 through REC-023 in `docs/plans/2026-10-14-modern-guild-menus.md`.
  - Evidence: clean 1,857-case standalone and 1,894-case combined TEST checks, zero failures/errors, 16 existing optional skips; architecture/localization checks pass. Nexo item models are reused without public artwork. The private implementation preview distinguishes native UI from the proposed frames/graphs; hosted CI, TEST staging and real client acceptance are separate gates.

- [x] **GUILD-CHRONICLE** Cover all catalog levels/rewards and persist a shared
  guild goal using versioned SQL compare-and-set. Tag: TDD. Requirements and
  local/SQLite/MariaDB evidence: `docs/plans/2026-10-16-guild-chronicle.md`.
  Hosted review and real multiplayer/client acceptance remain separate gates.

- [x] **GUI-RETURN-ROUTING** Restore named GUI ancestors instead of pushing duplicate parents; reproduce diplomacy child -> Relations -> Dashboard and cover direct-entry fallback/state/token handling. Full local check: 1,991 cases, zero failures/errors, 16 optional skips. Manual SPEAR evidence: docs/plans/2026-10-17-gui-return-routing.md. Hosted CI and corrected TEST acceptance remain separate gates.
- [x] **DEPOSIT-XP-VISIBILITY** Refresh committed XP without a level-up, publish Chapter Two bank XP, and read numeric/legacy progression timestamps. Two baseline cache regressions and a real SQL mapper failure reproduced; full local check passes 1,775 tests with zero failures/errors and 16 optional skips. Evidence: docs/plans/2026-10-18-deposit-xp-visibility.md. Hosted review and corrected TEST acceptance remain separate; no deployment.

- [ ] **DIALOG-ACTIONS-LEADERBOARD** Direct member leaderboard commands and native
  theme controls; DN-001 through DN-003 in
  `plans/2026-10-21-dialog-actions-leaderboard.md`. Source and paired pack work;
  hosted checks and live acceptance pending. No runtime use authorized.

- [ ] **GUILD-CREATION-BOOTSTRAP** Tag: TDD. GC-001 through GC-004. References: docs/plans/2026-10-23-guild-creation-bootstrap.md. Evidence: canonical main283d75f1 source, investigation839/841, baseline/new regression and final verification recorded in the plan. TEST/client pause remains in force.

- [ ] **ACCEPTANCE-PROBE-RUNTIME** AP-01 through AP-07 in `plans/2026-10-26-live-acceptance-probe.md`. Isolated loader regression reproduces the original failure and verifies the Java boundary, wrong-owner rejection and disabled startup. Separate packaging/CI checks added. Local native database and actual Market artifact contracts are distinct from pending hosted review, TEST helper replacement, quest/replay acceptance and native purchases. No production activation authorized.

- [ ] **QUEST-DEFINITION-ROLLBACK** QS-TX-001 in `plans/2026-10-26-live-acceptance-probe.md`. Injected definition writes reproduced a locked SQLite transaction and blocked cleanup retry. Use the existing caller-owned JDBC transaction helper; verify committed-row hashes and paid markers on SQLite/MariaDB. Source correction and combined checks remain distinct from hosted review, merge and activation.

- [ ] **PRESTIGE-PUBLIC-CHAT** PA-001 through PA-004. Source implementation and
  behavioral regression evidence: `plans/2026-10-26-prestige-announcement.md`.
  Requires exact-head hosted checks, source review and separate native acceptance;
  no deployment or shared client use is included in this change.

- [ ] **QUEST-RESET-SNAPSHOT-FENCE** Tag: TDD.
  - References: QS-RST-001 in `plans/2026-10-29-quest-reset-revision-fence.md`.
  - Evidence: both unchanged-engine SQLite/MariaDB regressions paid stale500XP
    after200XP edit. Revision-bound transition rejects before payment; retry
    pays200XP. Focused70 passed/1 expected skip; native25 passed without skips;
    full2284 passed/106 skipped/0 failures or errors. Local unmerged source only;
    remote publication, hosted checks and TEST acceptance remain separate gates.

- [ ] **CREATION-COOLDOWN-BYPASS** Tag: TDD.
  - References: REQ-055; `plans/2026-10-29-creation-cooldown-bypass.md`.
  - Evidence: retained draft a56e9593 on PR18 head076b7ad2; 36 focused tests
    and 23 native MariaDB creation contracts pass without skips. Command,
    authorization, paid SQL, concurrent admission and rollback coverage is in
    PR19. Full/exact-head verification is recorded in the plan and PR19.
    Roundtable, independent review and live TEST/client acceptance remain pending.

## Prestige history, event and member credits

Plan: `plans/2026-11-03-prestige-advancements.md`. Manual SPEAR evidence; the
plugin's `state.sh` and `ears.mjs` helpers were run from a local spear-plugin
checkout (BadgersMC/spear-plugin 2c91bae).

- [x] **PRESTIGE-HISTORY** Tag: TDD.
  - References: REQ-152; plan §Decisions "No schema change for dates".
  - Evidence: `PrestigeRepositorySQL.kt` (receipt table `guild_prestige_transactions`,
    `execute` calls `gold.applyInTransaction` with the quote's transaction ID);
    `GuildGoldRepositorySQL.kt` `insertPrepared` sets `created_at` from
    `System.currentTimeMillis()`; `GuildGoldSchema.kt` declares
    `guild_gold_operations.created_at BIGINT NOT NULL`. Test fixture
    `RewardSqlTestFixture` / `PrestigeRepositorySQLTest`. Imports:
    `net.lumalyte.lg.application.persistence.PrestigeHistory`,
    `net.lumalyte.lg.domain.rewards.PrestigeRecord`, `java.time.Instant`,
    `java.util.UUID`, `java.sql.Connection`.
  - Result: unchanged-behaviour scaffolding gave 3 assertion failures (no errors)
    in 14 SQLite tests. The first implementation passed SQLite but native MariaDB
    10.11 failed 4 tests with "Illegal mix of collations": `guild_gold_operations`
    pins `utf8mb4_unicode_ci` while `guild_prestige_transactions` takes the server
    default. The join now converts the receipt side on MariaDB. Final: 14/14 SQLite
    and the full `mariaDbRewardTest` profile 126/126, no skips. Layer scan clean.

- [x] **PRESTIGE-EVENT** Tag: TDD.
  - References: REQ-153; plan §Decisions "Event at the announcement point".
  - Evidence: `GuildPrestigeService.confirm` announces only on
    `PrestigeConfirmation.newlyCommitted`; `GuildPrestigeAnnouncementTest`
    replay/failure patterns; event shape from `api/events/GuildLevelUpEvent.kt`
    (`org.bukkit.event.Event`, `org.bukkit.event.HandlerList`). Imports:
    `net.lumalyte.lg.application.services.GuildPrestigeNotifier`,
    `net.lumalyte.lg.domain.rewards.PrestigeCompletion`,
    `net.lumalyte.lg.api.events.GuildPrestigeEvent`, `org.bukkit.Bukkit`,
    `org.bukkit.event.Event`, `org.bukkit.event.HandlerList`.
  - Result: scaffolded service parameters gave 3 behavioural failures in 4 new
    tests (silence on rejection passed trivially); the event mapping test was
    contract-red (types absent). Final: notifier 4/4, event mapping 1/1,
    announcement service 3/3 and Bukkit adapter 2/2. The pre-existing slf4j logger
    in `GuildPrestigeService` is unchanged; no new non-domain imports in
    application or domain sources.

- [x] **PRESTIGE-CREDIT-LEDGER** Tag: TDD.
  - References: REQ-154 (durable once-per-pair record); plan §Decisions
    "Deliver to online members, ledger after dispatch".
  - Evidence: additive table pattern `CREATE TABLE IF NOT EXISTS` with
    MariaDB `ENGINE=InnoDB` suffix in `PrestigeRepositorySQL.init`;
    `Storage<Database>`, `SqlDialect` from
    `infrastructure/persistence/storage`. Imports:
    `net.lumalyte.lg.application.persistence.PrestigeCreditLedger`,
    `co.aikar.idb.Database`,
    `net.lumalyte.lg.infrastructure.persistence.storage.Storage`,
    `net.lumalyte.lg.infrastructure.persistence.storage.SqlDialect`.
  - Result: empty scaffolding failed the reopen test on its first assertion.
    The additive table pins `utf8mb4_unicode_ci` on MariaDB like the gold schema.
    Final: SQLite 1/1 and native MariaDB 1/1 (added to `mariaDbRewardTest`).

- [x] **PRESTIGE-CREDIT-DELIVERY** Tag: TDD.
  - References: REQ-154 (eligibility, tenure, first-reach, placeholders, skip rules).
  - Evidence: `Member(playerId, guildId, rankId, joinedAt: Instant)` in
    `domain/entities/Member.kt`; `MemberRepository.getGuildsByPlayer`,
    `getByPlayerAndGuild`, `getByGuild`; EnthusiaTags
    `RewardService.queueCounterDelta` keeps unloaded deltas in memory only and
    `PlayerLookup.findPlayer` accepts a UUID string. Imports:
    `net.lumalyte.lg.application.persistence.MemberRepository`,
    `net.lumalyte.lg.domain.entities.Member`,
    `net.lumalyte.lg.application.services.PrestigeMemberCredits`,
    `java.time.Duration`.
  - Result: no-op scaffolding gave 4 behavioural failures in 7 tests (tenure,
    disabled and non-member cases passed trivially). Final 7/7: owed tiers once,
    tenure gate, first-reach commands, disabled no-op, failed dispatch not
    recorded and retried, online-only after prestige, non-members skipped.
    Application imports are domain/application/stdlib plus slf4j, matching the
    existing `GuildPrestigeService` logger convention.

- [x] **PRESTIGE-CREDIT-WIRING** Tag: INFRA.
  - References: REQ-153, REQ-154; plan §Configuration.
  - Evidence: Koin wiring in `di/Modules.kt` (`GuildPrestigeService`,
    `GuildPrestigeAnnouncementBukkit`); prestige keys read in
    `ConfigServiceBukkit.kt` (`progression.prestige.*`); `PrestigeConfig` in
    `config/MainConfig.kt`; join listeners registered from the plugin bootstrap.
    Imports: `org.bukkit.event.player.PlayerJoinEvent`,
    `org.bukkit.event.Listener`, `org.bukkit.event.EventHandler`,
    `org.bukkit.Bukkit`.
  - Result: `progression.prestige.member_credits` (default disabled) parsed into
    `PrestigeMemberCreditsConfig`; Koin binds `PrestigeHistory` to the prestige
    repository, the SQL ledger, `PrestigeMemberCredits` with a server-thread console
    dispatcher, and `GuildPrestigeService` with the event and credit notifiers; the
    join listener credits owed members 100 ticks after join. `GuildPrestigeEvent`
    added to `GuildEventApiContractTest` (5/5). Full suite 2441 tests, 0 failures,
    106 pre-existing skips; native `mariaDbRewardTest` 127/127; `shadowJar` built.
    No layered sources changed in this task.

## Prestige placeholders

Plan: `plans/2026-11-04-prestige-placeholders.md`.

- [x] **PRESTIGE-PLACEHOLDER-VALUES** Tag: TDD.
  - References: REQ-155 (identifier formatting, tier 0, unavailable blank).
  - Evidence: `infrastructure/placeholders/RewardPlaceholder.kt` pure-formatter
    pattern and `RewardPlaceholderTest`; `RewardOwnership.prestigeCount` 0..6
    (`domain/rewards/RewardEntitlements.kt`). Imports: `java.time.Instant`,
    `java.time.ZoneOffset`, `java.time.format.DateTimeFormatter`.
  - Result: blank scaffolding failed 4/5 (unavailable-blank passed trivially);
    final 5/5. Domain `PrestigeStanding` uses stdlib only.

- [x] **PRESTIGE-PLACEHOLDER-SOURCE** Tag: TDD.
  - References: REQ-155 (30-second cache, immediate refresh, missing account = 0,
    failed read = unavailable); plan §Decisions "Cache".
  - Evidence: `RewardOwnershipRepository.read` returns
    `RewardOwnershipRead.Found/Missing/Failed` (`domain/rewards/RewardOwnershipPersistence.kt`);
    `PrestigeHistory.history/firstToReach` (REQ-152); `GuildPrestigeNotifier`
    (REQ-153); existing `topCache` TTL pattern in `LumaGuildsExpansion`. Imports:
    `net.lumalyte.lg.application.persistence.RewardOwnershipRepository`,
    `net.lumalyte.lg.application.persistence.PrestigeHistory`,
    `net.lumalyte.lg.domain.rewards.RewardOwnershipRead`,
    `net.lumalyte.lg.application.services.GuildPrestigeNotifier`,
    `java.util.concurrent.ConcurrentHashMap`, `java.time.Duration`.
  - Result: null scaffolding failed 4/5 (history-failure case passed trivially);
    final 5/5 including read counts within/after the TTL and immediate refresh on
    prestige. Application imports are domain/application/stdlib only.

- [x] **PRESTIGE-PLACEHOLDER-WIRING** Tag: TDD.
  - References: REQ-155, REQ-156; plan §Decisions "Badges" and "Leaderboard".
  - Evidence: `LumaGuildsExpansion.onPlaceholderRequest` dispatch,
    `computeTop`/`formatTopField`/`rankInTop`, `TOP_CATEGORIES`; Koin `by inject()`
    with test modules as in `LumaGuildsExpansionGuildRankTest`; config keys read in
    `ConfigServiceBukkit.loadProgressionConfig`; `docs/placeholders.md`. Imports:
    `org.koin.core.component.inject`, `io.mockk.every`, `io.mockk.mockk`.
  - Result: unchanged expansion failed 3/3 (identifiers unknown); final 3/3 with
    existing expansion tests green. `loadConfig()` rebuilds the full config, so
    badge settings are cached on the 30-second cycle (asserted: one load across six
    lookups). `LocaleContractTest` caught `§` badge defaults in Kotlin; the code
    fallback is now uncoloured and `config.yml` ships the coloured `&` badges.
    Full suite 2454 tests, 0 failures, 106 pre-existing skips; `shadowJar` built.

## Prestige bank overflow (REQ-157)

- [x] **PRESTIGE-BANK-OVERFLOW** Tag: TDD.
  - References: REQ-093 (capacity condition removed), REQ-157.
  - Evidence: `PrestigeRepositorySQL.execute` post-prestige capacity guard;
    `GuildGoldRepositorySQL.calculateNewBalance` (credits already capped, debits
    only funds-checked); `GuildGoldRepositorySQL.compensateDebit` capacity check;
    `PrestigeRejection.POST_PRESTIGE_CAPACITY` kept so stored receipts replay.
  - Result: the reworked repository test failed (prestige rejected); final pass
    proves the prestige applies with the full post-fee balance, a deposit is
    refused, a withdrawal succeeds and its refund restores the over-capacity
    balance. Confirmation menus (Java and Bedrock) show the overflow notice.
    Full suite 2459 tests, 0 failures; native MariaDB profile 132 tests, 0 failures.

## Prestige disband rules (REQ-162, REQ-163)

- [x] **PRESTIGE-DISBAND-RULES** Tag: TDD.
  - References: REQ-162, REQ-163, `plans/2026-11-08-prestige-disband-rules.md`.
  - Evidence: `GuildRepositorySQLite.removeWithCreationCooldown` deletes the
    reward account and ownership but no prestige receipts; `firstToReach` reads
    receipts and the journal only; `/g disband` disbanded without confirmation.
  - Result: `DisbandPrestigeWarningTest` and `PrestigeTombstoneSQLTest` failed
    against scaffolds (3 of 4), then passed. Full suite 2463 tests, 0 failures;
    native MariaDB profile 133 tests, 0 failures (tombstone test added to it).

## Prestige fanfare (REQ-164)

- [x] **PRESTIGE-FANFARE** Tag: TDD.
  - References: REQ-164. Revised after the TEST listen: the v3 score (horn, low bell, beacons, flute) sounded muddy with the real samples; Fain picked preview 8, a bell climb into the challenge chime, rendered from the 26.2 sound assets.
  - Evidence: `GuildPrestigeService` notifies `GuildPrestigeNotifier`s only for a newly committed prestige (REQ-153), so a notifier is the hook and replays stay silent.
  - Result: `PrestigeFanfareScoreTest` and `PrestigeFanfareTest` failed against scaffolds (6 of 8), then passed. Revision: the rewritten tests failed (6 of 7) against the v3 score, then passed. Full suite 2466 tests, 0 failures. Sounds are vanilla keys played through `Player.playSound(Entity, String, …)`; in-game listening is a TEST check.

## Prestige Roman numerals (REQ-165)

- [x] **PRESTIGE-ROMAN** Tag: TDD.
  - References: REQ-165; Fain's TEST screenshot ("has reached Guild Prestige 4", "Prestige count: 4").
  - Evidence: the announcement only mapped I to III and printed 4 and up as numbers; menus and the applied message passed raw counts.
  - Result: `PrestigeNumeralTest` and the announcement tests failed (3 of 5), then passed. `PrestigeNumeral.of` now feeds the broadcast, the applied message (reworded to "Your guild is now Prestige IV."), the Java and Bedrock progression, selection and confirmation menus, the Chronicle milestones and progress, and the `guild_prestige_roman` placeholder. The home-slot bonus stays a number. Full suite 2462 tests, 0 failures.

## Prestige history in /g info (REQ-172)

- [x] **GUILD-INFO-PRESTIGE** Tag: TDD.
  - References: REQ-172; prestige history (REQ-152) and server-first (REQ-153) data from #26.
  - Result: `GuildInfoPrestige` turns `PrestigeHistory` into the view (none, unavailable, or each prestige oldest first with date and server-first mark); a failing history read or server-first lookup never blocks the menu. Java `/g info` gets a Prestige item (nether star, top right); the Bedrock form gets a Prestige section after the overview. `GuildInfoPrestigeTest` failed against a scaffold (3 of 4), then passed; `GuildInfoPrestigeMenuTest` renders both real views. Full suite 2479 tests, 0 failures.

## Prestige and feature clarity (REQ-173, REQ-174)

- [x] **PRESTIGE-CLARITY** Tag: TDD.
  - References: REQ-173, REQ-174; the Discord "Prestige Suggestions" thread summary (players unsure what prestige and perks do; parties, the vault and bank interest not discovered).
  - Evidence: a full prestige guide already existed in the Chronicle, in legal-sounding copy; reward choices showed no effect; the confirmation said nothing about the home slot, the badge or rebuying perks.
  - Result: Java and Bedrock reward choices and confirmations show what the kept reward does, the extra home slot and the next badge; the confirmation spells out what resets and stays. The Chronicle guide, progression prestige entry and reward effect lines are rewritten in plain language (same keys and placeholders). Getting Started adds parties to the chat step and the configured interest and `/g vault` to the bank step, each only while switched on. `PrestigeClarityTest` and `GettingStartedFeaturesTest` failed (5 of 5), then passed. Full suite 2484 tests, 0 failures.

## Prestige XP carry-over (REQ-175)

- [x] **PRESTIGE-CARRYOVER** Tag: TDD.
  - References: REQ-175; Discord "Prestige Suggestions" (carry excess XP forward). Evidence: `ExperienceAwardTransaction` keeps adding XP at level 100; `PrestigeRepositorySQL` sets `total_experience = 0`.
  - Result: `progression.prestige.carry_over` (`enabled: false`, `landing_level: 5`). `PrestigeCarryOver` keeps the XP earned after level 100, capped at the start of the landing level; the prestige transaction sets XP, level, level progress, `guilds.level` and post-prestige capacity from it. The Java and Bedrock confirmation say whether XP carries over or resets, and the confirming player is told how much carried and the starting level. `PrestigeCarryOverTest` and the repository carry test failed against a scaffold (3), then passed. Full suite 2490 tests and the MariaDB profile (134) pass.

## Reasonable quest targets (REQ-176, REQ-177)

- [x] **QUEST-TARGETS** Tag: TDD.
  - References: REQ-176, REQ-177; Discord "Prestige Suggestions" (kelp, cactus, phantoms, oddly specific block placement). Evidence: `BukkitQuestTargetProvider` offers every spawnable living entity and every placeable block; `QuestProgressListener` counts a harvest only at `age == maximumAge`, which kelp, cactus, sugar cane and bamboo almost never show.
  - Result: `QuestTargetPool` allowlists kill targets (hostiles, bosses, six farm animals; phantom, breeze, creaking, evoker and piglin brute rare), harvest crops (thirteen) and full building blocks for place quests. `GrownPlantHarvest` counts sugar cane, cactus, kelp and bamboo at any growth stage with the column above, minus player-placed blocks. Quest descriptions add "(blocks placed by players don't count)" to natural mining and "(fully grown only)" to age-based crops. `QuestTargetPoolTest` and `GrownPlantHarvestTest` failed (6 of 7), then passed. Full suite 2498 tests, 0 failures. Quests already generated this week keep their targets until the next reset.
  - Production check (2026-11-09, 39 quests over 7 weeks): 19 were never completed by any guild. Impossible ones included mining candle cake, crimson wall hanging signs, dead fire coral wall fans and warped roots; crafting 2,000 waxed oxidized copper bulbs, 1,100 yellow banners and 210 diamond hoes; smelting 1,100 white glazed terracotta. Kelp reached 62 of 5,000 and cactus 2 of 6,500 (the growth-age bug). The pools now also cover mining (world-generated blocks only), smelting (common goods) and crafting (no waxed or weathered copper; 64 to 800 stackables, 8 to 64 tools and armor). Full suite 2503 tests, 0 failures.

## Weekend XP boost and prestige fees (REQ-178)

- [x] **WEEKEND-XP-BOOST** Tag: TDD.
  - References: REQ-178; production copy 2026-11-09: the busiest guild (Everlights) earns about 27,750 XP a day, so a 5,446,893 XP climb takes about 6.5 months; daily caps were hit on under 1% of guild-days; only 3 of 171 guilds hold 10,000 gold and none of the three level-100 guilds can pay the first fee. Fain first chose a 2x boost for prestiged guilds, then replaced it with 2x XP on weekends (Saturday and Sunday, New York time) for every guild; fees were first lowered to 2.5k rising to 15k, then set to 20% below the original (8k, 16k, then 24k).
  - Result: `progression.weekend_boost` (enabled, multiplier 2.0, days SATURDAY and SUNDAY, timezone America/New_York). `ActiveExperienceBoost` turns the current weekend day into a one-day boost window for every source but WEEKLY_ACTIVITY and ADMIN_BONUS, and picks the larger of it and any dated `xp_boost`; awards and bank deposit quotes both use it. Bad day names, time zones or multipliers fall back to the defaults. Default fees are 8,000, 16,000, then 24,000. `ActiveExperienceBoostTest` failed (2 of 4), then passed. Full suite 2494 tests, 0 failures.

## Prestige tier perks and allied-home access (REQ-179 to REQ-182)

- [x] **QUICK-TRAVEL-COUNTDOWN** Tag: TDD. REQ-179. Evidence: HomeTravelTimesTest, HomeTravelTest, HomeTeleportCooldownsTest.
- [x] **PRESTIGE-SECOND-ALLY-HOME** Tag: TDD. REQ-180. Evidence: GuildServiceAllyHomeAccessTest, AllyHomeAccessSQLTest (SQLite + MariaDB), PrestigeClarityTest.
- [ ] **PRESTIGE-EXTRA-STALL** Tag: TDD. REQ-181 (with EnthusiaMarket).
- [x] **ALLY-HOME-ACCESS** Tag: TDD. REQ-182. Evidence: AllyHomeAccessTest, AllyHomeRankPicksTest, AllyHomeVisitorMenuTest, GuildServiceAllyHomeAccessTest.
- [x] **ALLY-HOME-OUTBOUND** Tag: TDD. REQ-183. Evidence: AllyHomeAccessTest, GuildServiceAllyHomeAccessTest, AllyHomeVisitorMenuTest, AllyHomeAccessSQLTest (SQLite + MariaDB).
  - References: `docs/plans/2026-11-09-prestige-tier-perks.md`.

## Member capacity by level (REQ-190)

- [x] **MEMBER-CAPACITY** Tag: TDD. REQ-190. Evidence: GuildMemberCapacityTest, MemberCapacityServiceTest, MemberCapacityFloorSQLTest (SQLite + MariaDB).
  - References: `docs/plans/2026-11-10-member-capacity.md`.

## Prestige staff tools and Discord post (REQ-184 to REQ-188)

- [x] **PRESTIGE-STAFF-INFO** Tag: TDD. REQ-184. Evidence: PrestigeStaffCommandTest.
- [x] **PRESTIGE-STAFF-SET** Tag: TDD. REQ-185. Evidence: PrestigeRepositorySQLTest (SQLite + MariaDB), PrestigeStaffCommandTest, PrestigeStaffServiceTest.
- [x] **PRESTIGE-STAFF-GRANT** Tag: TDD. REQ-186. Evidence: PrestigeRepositorySQLTest (SQLite + MariaDB), PrestigeStaffCommandTest.
- [x] **PRESTIGE-STAFF-RERUN** Tag: TDD. REQ-187. Evidence: PrestigeCreditLedgerSQLTest, PrestigeStaffServiceTest, PrestigeStaffCommandTest.
- [x] **PRESTIGE-DISCORD-WEBHOOK** Tag: TDD. REQ-188. Evidence: PrestigeDiscordPostTest.
  - References: `docs/plans/2026-11-09-prestige-staff-and-discord.md`.

## Command completions (REQ-189)

- [x] **COMMAND-COMPLETIONS** Tag: TDD. REQ-189. Evidence: LumaGuildsCompletionsTest, GuildCommandCompletionContractTest, LumaGuildsCommandTest. Every `/g` and `/lumaguilds` argument suggests values or a `<hint>`.

## Combined guild page and guild bans (REQ-191 to REQ-197)

- [x] **GUILD-INFO-LAYOUT** Tag: TDD. REQ-191. Evidence: GuildRosterTest, GuildInfoPrestigeMenuTest, GuildMemberRankTooltipTest.
- [x] **GUILD-INFO-VIEWERS** Tag: TDD. REQ-192. Evidence: LastSeenTest, GuildInfoSeason2ContractTest.
- [x] **GUILD-MEMBER-PAGE** Tag: TDD. REQ-193. Evidence: MemberActionsTest.
- [x] **GUILD-BAN** Tag: TDD. REQ-194. Evidence: GuildBanServiceTest, GuildBanRepositorySQLTest (SQLite + MariaDB), GuildBanMembershipTest, GuildInvitationManagerBanTest, GuildRecruitmentBanEligibilityTest.
- [x] **GUILD-CARD-YES-NO** Tag: TDD. REQ-195. Evidence: GuildCardFactsTest. The shop line waits for EnthusiaMarket to register `GuildShopLookup`.
- [x] **GUILD-RELATIONS-PAGE** Tag: TDD. REQ-196. Evidence: GuildCardFactsTest (rows), GuildInfoExpandableRelationsWiringTest.
- [x] **KICK-HIERARCHY** Tag: TDD. REQ-197. Evidence: GuildBanMembershipTest.
- [x] **GUILD-MENU-SIMPLIFIED** Tag: TDD. REQ-198. Evidence: GuildDashboardLayoutContractTest, GuildDashboardFillerItemTest.
  - References: `docs/plans/2026-11-10-guild-info-redesign.md`.

## Simplified guild statistics (REQ-199 to REQ-202)

- [x] **KILL-LOG** Tag: TDD. REQ-199, REQ-200. Evidence: KillRecordingTest, GuildKillLogSQLTest (SQLite + MariaDB), KillServiceLogTest.
- [x] **STATS-MENU** Tag: TDD. REQ-201, REQ-202. Evidence: GuildStatisticsLayoutContractTest, GuildStatisticsSeason2ContractTest, BedrockGuildStatisticsTruthfulnessContractTest.
  - References: `docs/plans/2026-11-10-statistics-simplified.md`.

## Prestige badge for proxy tab lists (REQ-219)

- [x] **PRESTIGE-BADGE-MINIMESSAGE** Tag: TDD. REQ-219. Evidence: PrestigePlaceholderTest.

## Approved guild emojis (REQ-216 to REQ-218)

- [x] **EMOJI-APPROVED-LIST** Tag: TDD. REQ-216, REQ-217, REQ-218. Evidence: GuildEmojiRulesTest, GuildEmojiChoicesServiceTest.
  - References: `docs/plans/2026-11-10-approved-guild-emojis.md`.

## Diplomacy history (REQ-203, REQ-204)

- [x] **DIPLOMACY-LOG** Tag: TDD. REQ-203. Evidence: DiplomacyLogTest, DiplomacyHistorySQLTest (SQLite + MariaDB), RelationServiceHistoryTest.
- [x] **DIPLOMACY-PAGE** Tag: TDD. REQ-204. Evidence: MenuLocalizationTest, LocaleContractTest.
  - References: `docs/plans/2026-11-10-diplomacy-history.md`.

## Party menu and party pages (REQ-205, REQ-206)

- [x] **PARTY-MENU** Tag: TDD. REQ-205. Evidence: CenteredRowTest, PartyMenuContractTest.
- [x] **PARTY-PAGE** Tag: TDD. REQ-206. Evidence: PartyMenuContractTest.
  - References: `docs/plans/2026-11-10-party-pages.md`.

## Parties are only for talking between guilds (REQ-207 to REQ-209)

- [x] **NO-PRIVATE-PARTIES** Tag: TDD. REQ-207. Evidence: PrivatePartyRetirementTest, PartyServicePrivatePartyTest, GuildPartyReturnTest.
- [x] **RETIRE-PRIVATE-PARTIES** Tag: TDD. REQ-208. Evidence: PrivatePartyRetirementTest.
- [x] **ONE-CHAT-AT-A-TIME** Tag: TDD. REQ-209. Evidence: GuildChatListenerTest.
  - References: `docs/plans/2026-11-10-party-chat-only-between-guilds.md`.

## /party commands (REQ-210 to REQ-215)

- [x] **PARTY-COMMAND-MENUS** Tag: TDD. REQ-210. Evidence: PartyCommandContractTest.
- [x] **PARTY-ACTIONS** Tag: TDD. REQ-211, REQ-212, REQ-214, REQ-215. Evidence: PartyActionsTest, ConfirmWindowTest.
- [x] **PARTY-INFO** Tag: TDD. REQ-213. Evidence: PartyActionsTest.
  - References: `docs/plans/2026-11-10-party-commands.md`.

## Expired party invites (REQ-220)

- [x] **EXPIRED-PARTY-REQUESTS** Tag: TDD. REQ-220. Evidence: PartyServiceExpiredRequestTest.

## Simpler party chat command (REQ-221)

- [x] **SIMPLE-PC** Tag: TDD. REQ-221. Evidence: PartyChatIntentTest, PartyChatCommandContractTest.

## Party chat stays out of normal chat (REQ-222)

- [x] **PARTY-CHAT-NO-LEAK** Tag: TDD. REQ-222. Evidence: PartyRecipientsTest, PartyChatLegacyEventContractTest.

## Party chat line (REQ-223)

- [x] **PARTY-CHAT-LINE** Tag: TDD. REQ-223. Evidence: PartyChatLineContractTest.

## Long-term advancements (REQ-224 to REQ-226)

- [x] **ADV-LONG-TIERS** Tag: TDD. REQ-224. Evidence: GuildAchievementCatalogTest.
- [x] **ADV-MEMBERS-AGE** Tag: TDD. REQ-225. Evidence: GuildAchievementRuntimeTest.
- [x] **ADV-PLAYTIME-CAP** Tag: TDD. REQ-226. Evidence: GuildAchievementRuntimeTest, GuildAchievementsMenuTest.

## Advancement guild XP (REQ-227, REQ-228)

- [x] **ADV-GUILD-XP-ONCE** Tag: TDD. REQ-227. Evidence: GuildAchievementRuntimeTest, ActiveExperienceBoostTest.
- [x] **ADV-GUILD-XP-STANDING** Tag: TDD. REQ-228. Evidence: GuildAchievementRuntimeTest, GuildAchievementCatalogTest.

## Quiet advancement catch-up (REQ-229)

- [x] **ADV-QUIET-CATCHUP** Tag: TDD. REQ-229. Evidence: GuildAchievementRuntimeTest, ProgressionServiceBukkitAwardTest.

## Per-war kill targets (REQ-230, REQ-231)

- [x] **WAR-KILL-TARGET** Tag: TDD. REQ-230. Evidence: WarKillTargetsTest, WarRestartRecoveryTest.
- [x] **WAR-KILL-DISPLAY** Tag: TDD. REQ-231. Evidence: WarKillTargetsTest.

## Neater guild history (REQ-238)

- [x] **GUILD-HISTORY-LAYOUT** Tag: TDD. REQ-238. Evidence: GuildHistoryStyleTest.

## Steady dialog buttons (REQ-240)

- [x] **DIALOG-BUTTON-NO-SCROLL** Tag: TDD. REQ-240. Evidence: GuildDialogButtonsTest.

## Recruitment browse card and guild info card (REQ-236, REQ-237)

- [x] **RECRUIT-BROWSE-CARD** Tag: TDD. REQ-236. Evidence: RecruitmentDialogMenuTest.
- [x] **INFO-CARD-PRESTIGE** Tag: TDD. REQ-237. Evidence: GuildInfoCardOrderTest.

## War and diplomacy moments (REQ-233 to REQ-235)

- [x] **MOMENTS-WAR** Tag: TDD. REQ-233. Evidence: GuildMomentTest, WarNotificationRecoveryTest.
- [x] **MOMENTS-ALLIANCE** Tag: TDD. REQ-234. Evidence: GuildMomentTest.
- [x] **MOMENTS-KILL** Tag: TDD. REQ-235. Evidence: GuildMomentTest.

## Menu titles fit (REQ-232)

- [x] **MENU-TITLE-FIT** Tag: TDD. REQ-232. Evidence: MenuTitleBuilderTest.

## War declaration feedback (REQ-239)

- [x] **WAR-DECLARE-BLOCK-REASON** Tag: TDD. REQ-239. Evidence: WarDeclarationBlockTest.

## Main vault keeps earned rows (REQ-250)

- [x] **VAULT-KEEPS-EARNED-ROWS** Ported from BadgersMC/LumaGuilds (086ae23a, 9bf0b72e, fb7c7b36, bd7b2fe3). Evidence: VaultPrestigePersistenceSqliteTest, VaultLevelCapacityTest, VaultCommittedLevelSqliteTest.

## Second guild vault at Prestige VI (REQ-242 to REQ-248)

- [x] **SECOND-VAULT-MOCKUP** Mock up the Prestige VI perk line, the Guild Vault II inventory and withdraw-only state, and the chest item and hologram.
- [x] **SECOND-VAULT-PERK** Tag: TDD. REQ-242, REQ-247. Evidence: SecondVaultRulesTest.
- [ ] **SECOND-VAULT-PLACE** Tag: TDD. REQ-243. Placement rules in SecondVaultService; verify in-game on TEST.
- [x] **SECOND-VAULT-STORAGE** Tag: TDD. REQ-244 (SQLite and MariaDB). Evidence: SecondVaultRepositorySQLTest.
- [x] **SECOND-VAULT-CAPACITY** Tag: TDD. REQ-248. Evidence: SecondVaultRulesTest.
- [x] **SECOND-VAULT-WITHDRAW-ONLY** Tag: TDD. REQ-245. Evidence: SecondVaultRulesTest.
- [ ] **SECOND-VAULT-LIFECYCLE** Tag: TDD. REQ-246. Break, explosion, disband and restart in SecondVaultListener/Service; verify in-game on TEST.

## Prestige confirmation lists exactly what is earned (REQ-249)

- [x] **PRESTIGE-CONFIRM-EARNINGS** Tag: TDD. REQ-249. Evidence: GuildPrestigePreviewTest, PrestigeSummaryTest, PrestigeClarityTest.

## Guild advancement reward text (REQ-241)

- [x] **ADVANCEMENT-GUILD-XP-TEXT** Tag: TDD. REQ-241. Evidence: GuildAchievementRewardLinesTest.

## Audit fixes, 2026-11-16 (REQ-267, REQ-268)

- [x] **AUDIT-LOG-SWALLOWED** REQ-267. SwallowedErrors on 44 catch sites (prestige, rewards, Chronicle, gold, banners, Vault payment, placeholders, web leaderboard). Evidence: SwallowedErrorsTest.
- [x] **AUDIT-MARIA-MEMBERSHIP** Tag: TDD. REQ-268. Found by the MariaDB suite: GuildDisbandAtomicityTest failed on "Failed to create membership_history table". Evidence: on MariaDB GuildDisbandAtomicityTest now gets past membership_history; it then stops on the old MariaDB relations schema (guild_id/target_guild_id) that RelationRepositorySQLite can't read, which is left for the upstream sync decision.
- [x] **AUDIT-MARIA-RELATIONS** Tag: TDD. REQ-273. Evidence: RelationsSchemaRepairSQLTest on MariaDB 10.11 (2 of 2).

- [ ] **MENU-LEGIBILITY** Compact original bank-history headings while preserving
  customized title interpolation; retain guild context and lighten quest progress.
  - References: UI-LEG-001 through003, plans/2026-10-29-menu-legibility.md.
  - Local verification:79focused pass; full2298pass/106skip/0failure/error.
    Source-only local follow-up to PR19; publication, hosted checks, real-client
    visual acceptance and mobile-accessible preview delivery remain outstanding.

## Nexus DI migration — complete KoinComponent removal (PR #254, 2026-11-21)
- [x] **NEXUS-DI-COMPLETE** Convert every remaining KoinComponent / `by inject()` / global Koin lookup in production Kotlin to explicit constructor injection or typed lazy dependency bundles, wired in both the transitional Koin graph and the inert Nexus graph.
  - Tag: `TDD`
  - References: REQ-NEXUS-DI-1 through REQ-NEXUS-DI-5; `docs/NEXUS-MIGRATION.md`; plan and baseline manifest `docs/superpowers/plans/2026-11-21-complete-nexus-di-migration.md`.
  - Evidence: all 181 initial component-token files and all 206 consumer-manifest files converted. Production component tokens and injection delegates: zero. Combined 663 tests pass; full Java 25 clean regression: 2,826 total / 2,720 executed / 106 skipped / zero failures/errors. Source-pattern scan: 1,054 files, zero findings/errors. Exact-head hosted CI is checked separately on PR #254. Nexus activation, ACF removal and real-client acceptance remain separate gates.

## Nexus runtime cutover — PR #254 (2026-11-21)
- [~] **NEXUS-COMMAND-PARITY** Complete guild/party command ports and prove every legacy route, alias, permission, resolver and completion against the pinned Nexus command tree. Tag: `TDD`. References: REQ-NEXUS-CUTOVER-1; `docs/NEXUS-MIGRATION.md`. Evidence: investigation started from green `5359deb5`; Market is the runtime reference. No activation yet.
- [x] **NEXUS-LIFECYCLE-CUTOVER** Replace legacy bootstrap with one Nexus owner, preserving storage, external APIs, optional integrations and shutdown/failure cleanup. Tag: `TDD`. References: REQ-NEXUS-CUTOVER-2/3; `docs/NEXUS-MIGRATION.md` strict ordering.
- [x] **NEXUS-LEGACY-REMOVAL** Remove production Koin/ACF source and packaging after parity; retain IDB. Tag: `TDD`. References: REQ-NEXUS-CUTOVER-4.
- [~] **NEXUS-RELEASE-ACCEPTANCE** Run full Java 25/MariaDB checks, review quality findings and prove live Paper Java/Bedrock behavior. Tag: `TDD`. References: REQ-NEXUS-CUTOVER-4. Evidence: live acceptance and production release are not established by previous consumer tests.

### Desktop restore and command integration

- Verified both Git bundles and restored claim and lifecycle patches independently on `5359deb5`. The guild and party ports are integrated locally on top of the PlaceholderAPI fix at `b8bcd32b`.
- Added a singleton-resolution regression to `GuildNexusFoundationTest`. With both ports present, 54 of 55 focused tests passed and the new assertion failed because Nexus had no `GuildCommandHandlers` bean. After registering the shared handlers and completions, all 55 passed on Java 25 at the existing Nexus pin.
- Local Nexus `eb55c12a4547f07a9553ecd522989e046c093dda` passed the Paper module suite. At that checkpoint Guilds consumed `5ae8b642`. The root-argument fix stays local and another developer owns publication to the Guilds branch.
- GitHub reports a successful build on `5359deb500a04f4477cce42ddc201c3ff9dda54e`. Codacy requires action there (1,522 added issues and 490 resolved). Exact-candidate hosted CI, MariaDB, and live Java/Bedrock acceptance remain open.

- The local `handoff/integration` command checkpoint `0412a40f` passed the full Java 25 suite (2,877 tests, 106 skipped, zero failures/errors), shadowJar and acceptance-probe packaging. Its legacy bootstrap failed a clean Paper 26.2 start with only RoseChat installed because Vault Chat was absent.
- Restored lifecycle baseline on `5359deb5` passed 2,874 tests with 106 skipped and zero failures/errors. The historical two failures did not reproduce. The claim snapshot reproduced two assertion-fixture failures, and running additional suites exposed command-scanner ordering. Claim fixes cover literal Floodgate names beginning with @, partial matching, hidden-player confirmation, metadata and multiword rename. Original-pin claim regression: 104 passed.
- The combined runtime now registers the complete command catalog with shared handlers and suggestions. Both claims modes scan only after custom argument registration. All dispatcher fixtures now use the public Nexus registry with a Paper registrar test double. With local Nexus `eb55c12a`, 182 integrated command/runtime tests passed on Java 25, including dispatcher alias, shared-cooldown, console, party preference and permission-filtered completion regressions.
- The published Nexus pin still fails root arguments. At this intermediate checkpoint the production preflight blocked activation.

### Local cutover candidate

- The local Guilds branch pins Nexus `eb55c12a4547f07a9553ecd522989e046c093dda`. The `nexusSourceDir` Gradle property can resolve the pinned modules from the handoff checkout. The Nexus commit is unpublished. The existing Guilds PR has a separate push owner.
- On Paper 26.2 build 129, duplicate Bukkit command declarations intercepted the aliases. Removing the ten migrated roots from plugin.yml restored the full guild and party trees under their aliases and namespaces. The instrumented test server registered 11 roots from 23 classes with claims enabled, seven roots from seven classes with claims disabled, and the PlaceholderAPI expansion on a clean first start.
- Initial missing-Vault and missing-PlaceholderAPI boots exposed eager optional class loading. The runtime now resolves both integrations conditionally, supplies configured claim limits without a Vault Chat provider, and skips event registration when Nexo is absent. Tests verify service identity, failed startup rollback, external listener cleanup, repeated shutdown and flush ordering.
- Server dispatch accepts literal Floodgate names and privileged hidden-player confirmation. The client grammar check failed when a suggestion inserted a bare @ name. Completions now quote tokens as needed and hidden-player feedback shows a quoted confirmation token.
- Production packaging checks require Nexus and relocated Aikar IDB, and detect both relocated and original ACF classes, ACF locale resources and Koin classes. Legacy comparison fixtures remain test-only. The acceptance probe binds to the enabled Guilds instance through typed service accessors.
- The earlier runtime checkpoint `e4a11a31` passed 2,958 Java 25 tests including 106 skipped and zero failures or errors. Exact-head Java 25, local MariaDB, shaded-artifact and production-JAR Paper smoke results are recorded with the local handoff. Hosted CI and real Java/Bedrock gameplay acceptance remain open.

### Live client acceptance on cd72a606

- Dawn Java 26.3 and Dawn Bedrock 1.26.65 joined the same Paper lab through separate authenticated identities. Guild creation, invitation and joining worked. Java inventory and Bedrock form opened. Both clients could list claims with the specific permission and were denied claim override. The Java party selection survived a server restart.
- Release blocked. In a new guild without an emoji in the Nexo-absent lab, sending a party message failed on both clients. Both traces reach ChatServiceBukkit.formatGuildTag at line 97 and the Guild constructor at line 67. Java inventory titles displayed raw glyph markup in this lab. Hosted CI and deployment remain outstanding.

- Party delivery follow-up. The no-emoji formatting regression reproduced the Guild constructor failure on the original candidate. Applied the fork fix from FainNeito/LumaGuilds commit 09c3831c and used the localized party format when the optional PlaceholderAPI plugin is absent. Both focused regressions passed on JDK 25. Full-suite and two-client receipts accompany the rebuilt local artifact.

- Java inventory title follow-up. Dawn 26.3 reproduced literal background and shift tags on the no-Nexo Paper lab at 63c46ed4. The new builder regression also failed there. Select the existing vanilla title style when Nexo is unavailable. With Nexo enabled the same three-row Enthusia title still selects the glyph declared by FainNeito/Enthusia-Pack at fc3748ce. All 73 focused title, glyph and icon checks passed on JDK 25. Exact-head suite and live receipts accompany the local handoff.

- CI dependency follow-up. A clean checkout of d4b63508 with the workflow API jars failed offline compilation because the three direct Nexus coordinates at eb55c12a were unpublished. Guilds now includes the four required Nexus modules at that exact revision as Gradle source dependencies. Build and PR CI explicitly provision JDK 21 alongside 25. The release workflow already provisions both. Exact-head clean-checkout evidence accompanies the owner handoff.
## Upstream sync, 2026-11-16

- [x] **SYNC-UPSTREAM-60** Merged BadgersMC/lumaguilds main (60 commits). Homes follow upstream: capacity is the base home plus one per prestige plus paid Outposts active in the current prestige, homes can be set anywhere, and saved homes over the cap stay saved but locked until an Outpost is bought again. This fork's ally homes, Quick Travel countdown, home cooldown and prestige perks sit on top; upstream's last-tick recheck runs through the fork's `startHomeTeleport`. Upstream's schema versions 50 and 51 (Outpost acquisitions, home access grants) are renumbered 53 and 54 because this fork already uses 50 to 52. Evidence: full suite.

## Prestige rank-up animation (REQ-251, REQ-252)

- [x] **RANKUP-MOCKUP** Animated mockup of the prestige rank-up in Enthusia style with the prestige badges.
- [x] **RANKUP-FRAMES** Enthusia pack: 64 frames per tier in the `lumaguilds:prestige_rankup_v1` font, contract glyph `guild_prestige_rankup_v1` (pack docs/prestige-rankup.md).
- [x] **RANKUP-PLAY** Tag: TDD. REQ-251, REQ-252. Evidence: PrestigeFanfareTest, PrestigeRankUpTest.
- [x] **RANKUP-PREVIEW** Tag: TDD. REQ-253. Evidence: PrestigeFanfareTest, PrestigeStaffCommandTest.
- [ ] **RANKUP-TEST** Watch it in-game on TEST (Java, `/lumaguilds prestige preview <tier>`) and check Bedrock still gets the plain title.

## Staff sound preview (REQ-254)

- [x] **SOUNDS-PREVIEW** Tag: TDD. REQ-254. `/lumaguilds sounds [id|all|stop]`. Evidence: GuildSoundCatalogTest, GuildSoundsCommandTest.

## Everyday guild XP fixes (REQ-255)

- [x] **XP-CROPS** Tag: TDD. REQ-255. Farm crops were planted by a player, so the placed-block check stopped every farm from earning crop XP. Evidence: ProgressionActivityClassifierTest.
- [x] **XP-BREWING** Tag: TDD. REQ-255. BrewEvent marks what a stand brewed; taking anything else (water bottles, bought potions) earns nothing. Evidence: ProgressionEventListenerTest.
- [x] **XP-POOLS** Tag: TDD. REQ-257. Mob kills now count every hostile mob except bosses and neutral mobs; block breaking adds logs, tuff, andesite, diorite, granite, sandstone, nether and end blocks. Servers with their own config.yml need the two lists copied in. Evidence: ChapterTwoTargetPoolsTest.
- [x] **XP-TOOLTIPS** REQ-259. Mockup approved (XP sources screen). Each source shows XP per action, what counts and "Today: used / cap · resets in 9h 12m".
- [x] **XP-PLACE-LOOP** Tag: TDD. REQ-265. Evidence: PlaceRefundLedgerTest.

- [x] **ADV-TREE-OVERLAP** Tag: TDD. REQ-256. The Mob Grinder rows sat 0.75 cells apart (and Smelting 0.5 below its neighbour), so frames overlapped in the Enthusia tab. Rows below them move down; GuildAchievementCatalogTest now fails on any frames closer than one cell.

## Guild stall menu (REQ-258)

- [x] **STALL-MOCKUP** Mockup approved by Fain (Prestige and Guild Menus artifact, Guild stalls screen).
- [x] **STALL-LAYOUT** Tag: TDD. REQ-258. Evidence: GuildStallLayoutTest, GuildStallMenuSafetyTest.
- [ ] **STALL-TEST** Check on TEST with one and with two stalls.

## Guild Advancements cards (REQ-263)

- [x] **ADV-MOCKUP** Approved: Prestige and Guild Menus artifact, Guild Advancements screen.
- [x] **ADV-CARDS** Tag: TDD. REQ-263. Replaces the inspector tabs and branch rows with cards; Combat milestones joins as the last category. Evidence: GuildAchievementsMenuTest.
- [ ] **ADV-TEST** Check on TEST: categories, paging, Track/Untrack, tree link, Statistics → Achievements.
- [x] **STATS-ADVANCEMENTS** REQ-274. Statistics → Guild Advancements opens the combined menu; Bedrock statistics lead with advancement progress. Evidence: LocaleContractTest, statistics and achievements tests.

## Hall of Prestige themes (REQ-260 to REQ-262)

Decision (Fain, 2026-11-16): one theme per prestige, chosen on the prestige screen (replaces the earlier one-pick-every-10-levels plan in docs/plans/2026-11-05-prestige-run-cosmetics.md); this round builds the picker and Hall Display, the Hall statues come after their TEST cost check.

- [x] **HALL-MOCKUP** Approved: Prestige and Guild Menus artifact (theme pick, Hall display, milestones).
- [x] **HALL-THEMES** Tag: TDD. REQ-260. Evidence: HallThemeServiceTest, HallDisplayRepositorySQLTest, PrestigeSummaryTest.
- [x] **HALL-DISPLAY** REQ-261. Java dialog (GuildHallDisplayMenu) and Bedrock form (BedrockHallDisplayMenu).
- [x] **PRESTIGE-MILESTONES** REQ-262. Milestones cards list every tier's rewards.
- [x] **HALL-PREVIEW** Tag: TDD. REQ-264. Evidence: HallLookTest. Poses show by name only; the statue model has Guard and Victory animations so far.
- [x] **MENU-ASYNC-READS** REQ-266. MenuLoader (Bukkit async, immediate in unit tests) for progression, Chronicle and Hall Display. Evidence: full suite, MariaDB reward suite.
- [x] **PRESTIGE-BADGE-ICONS** Tag: TDD. REQ-269. Evidence: HallPoseNameTest.
- [x] **HALL-GUILD-BANNER** REQ-270. Needs an in-game look.
- [x] **HALL-GUILD-ARMOR** Tag: TDD. REQ-271. Evidence: HallThemeServiceTest, HallDisplayRepositorySQLTest.
- [ ] **HALL-POSES** REQ-272. Guard and Victory wired through BetterModel; needs an in-game look, and Rally, Salute, Toast and Coronation still need animating.
- [x] **HALL-GUARD-SWORD** REQ-272. Guard holds a vanilla netherite sword (a display entity, HallSwordPlacement) planted point-down in front of the statue; the plinth is centred under the statue. Evidence: HallSwordPlacementTest; needs an in-game look.
- [ ] **HALL-TEST** On TEST: prestige with the theme step, Hall Display changes, Bedrock picks.
- [ ] **HALL-STATUES** Build the Hall statues that wear these choices (after the TEST cost check).

- [x] **HALL-STATUES** Tag: TDD. REQ-275. Decisions (Fain, 2026-11-16): top guilds by prestige; staff place numbered pedestals; Bedrock sees a plain standing statue. Evidence: HallRankingTest, HallPedestalRepositorySQLTest, HallFacingTest; needs an in-game look on TEST.
- [x] **HALL-SPAWN-GUARD** Tag: TDD. REQ-276. TEST showed bare plinths flickering: spawn's WorldGuard region denies mob spawning with block-plugin-spawning on, so every mannequin (and armor stand) was cancelled on spawn and the Hall rebuilt the statue twice a second. Evidence: HallSpawnGuardTest; needs an in-game look on TEST.
- [x] **DISCORD-ROLE-DUPES** Tag: TDD. REQ-299. Fain, 2026-11-17 (screenshot): some guilds had two "Guild •" roles. TEST and prod both ran guild roles against the same Discord, each with its own database, so each created its own copy. Fix (Fain chose: turn off on TEST and delete TEST's): `remove_on_disable` deletes the roles in this server's own records; set on TEST with guild roles off. Evidence: GuildDiscordRoleServiceTest.disabledServerRemovesItsOwnRolesOnlyWhenAsked. On TEST the bot lacks Manage Roles, so deletion fails; a missing permission now fails cleanly and each role id that could not be deleted is logged.
- [x] **PRESTIGE-DISCORD-ROLES** Tag: TDD. REQ-298. Fain, 2026-11-17: Discord roles per prestige tier (role ids in discord.prestige_roles), only for members present when the guild first earned the tier; chosen: highest role only, backfill from history; role icons from the in-game badges. New table guild_prestige_role_awards. Evidence: PrestigeRolePlanTest, PrestigeDiscordRoleServiceTest, PrestigeRoleIconsTest (badges centred: they sit a pixel off-centre in game).
- [x] **PLAYTIME-STORED** Tag: TDD. REQ-300. Prod profile (3.0.43, 7 min, 109 ticks over 50 ms): about 8.5% of slow-tick main-thread time was `combinedHours` loading offline players' stats files every minute. Per-member play ticks now live in `guild_member_playtime`; offline reads only happen once per member in a time-boxed backfill. Evidence: MemberPlaytimeLedgerTest, GuildAchievementRuntimeTest; needs a TEST check (restart, join, leave) and a fresh `--only-ticks-over 50` profile.
- [x] **HOME-QUIET-PORTAL** Tag: TDD. REQ-281. Fain, 2026-11-16: home teleports use the Quiet portal sound from the message studio (#sounds, Soft arrival, new alternative). Played on a successful home teleport, after the cooldown is stamped. Evidence: HomeArrivalSoundTest.
- [x] **GUILD-SOUND-CUTOFFS** Tag: TDD. REQ-280. Fain, 2026-11-16 (clip of /lumaguilds sounds): sharp cut-offs and background noise, worst on war sounds. Cause: stopAfterTicks hard-cut the bells, the challenge toast, the chime, the crit and the level-up (also cutting the player's real crits and level-ups), and the wither roar under the war call and defeat read as noise. Every cue now rings out; the roar is replaced by a bass note; defeat tolls a second, lower bell. Evidence: GuildMomentTest; offline renders show no hard cuts.
- [x] **HALL-CREST** Tag: TDD. REQ-277. Decision (Fain, 2026-11-16): option A from the mockup (crest above the nameplate); after the in-game look: static, and raised clear of the guild name. Evidence: HallCrestTest; needs an in-game look on TEST. Fix after a later look: statues built before Nexo finished loading showed a vanilla stand-in, so the badge is swapped in when Nexo loads.

- [x] **HALL-CREST-DEPTH** Tag: TDD. Render the prestige badge with a thin edge in the Hall and its preview.
  - References: REQ-277, `HallCrest.transformation`, `HallCrestTest`.
  - Evidence: The regression failed on the original 0.7 depth. `test --tests '*Hall*' shadowJar` passed all 40 Hall tests after the change. The existing production crest was updated separately and read back as `[0.7f, 0.7f, 0.04f]`. The source build awaits deployment.
- [x] **HALL-NAMEPLATE-STILL** Tag: TDD-exempt (display setting). REQ-282. Fain, 2026-11-16: the hologram above the statue should be static. Nameplate billboard FIXED, turned to the statue's yaw. Needs an in-game look on TEST.
- [x] **HALL-STATUE-PROTECT** Tag: TDD. REQ-292. Fain, 2026-11-16: the pedestal statues could take damage and die. Every statue entity is marked and damage, fire and interaction on it are cancelled; a one-off removal is rebuilt. Evidence: HallStatueProtectionTest; needs an in-game check on TEST.
- [x] **HALL-NO-ARMOR-FLASH** Tag: TDD-exempt (client rendering). REQ-294. Fain, 2026-11-16 (clip): statues showed as plain mannequins in armor as they loaded in. The model's anchor mannequin is now invisible with no equipment; Bedrock players get their own plain figure. Needs an in-game look on TEST.
- [x] **HALL-PEDESTAL-BANNER** Tag: TDD. REQ-278. Decision (Fain, 2026-11-16, with a screenshot of the raised pedestals): real banners hang under each pedestal and follow the holding guild; remove the floating banner and the floating trophy. Evidence: HallPedestalBannerTest; needs an in-game look on TEST.
- [x] **HALL-BANNER-FOLLOWS** Tag: TDD. REQ-279. Fain, 2026-11-16: the pedestal banner must follow a guild's banner change with no manual refresh. GuildBannerSetEvent queues a Hall refresh for pedestal holders; the statue plan ignores the banner so only the hanging banner is repainted. Evidence: HallStatuePlanTest.

- [x] **GUILD-SOUND-CUTOFFS** Tag: TDD. REQ-280. Fain, 2026-11-16 (clip of /lumaguilds sounds): sharp cut-offs and background noise, worst on war sounds. Cause: stopAfterTicks hard-cut the bells, the challenge toast, the chime, the crit and the level-up (also cutting the player's real crits and level-ups), and the wither roar under the war call and defeat read as noise. Every cue now rings out; the roar is replaced by a bass note; defeat tolls a second, lower bell. Evidence: GuildMomentTest; offline renders show no hard cuts.

- [x] **HOME-QUIET-PORTAL** Tag: TDD. REQ-281. Fain, 2026-11-16: home teleports use the Quiet portal sound from the message studio (#sounds, Soft arrival, new alternative). Played on a successful home teleport, after the cooldown is stamped. Evidence: HomeArrivalSoundTest.
- [x] **MENU-CLEANUP-1116** Tag: TDD where testable. REQ-283 to REQ-291. Fain, 2026-11-16 (screenshots of Chronicle, Retained Legacy Perks, Prestige Rewards button, leaderboard): Guard-only statues and a trimmed Hall Display; leaderboard prestige; Guild Rank standing; vanilla advancement icons; clickable Chronicle tabs without repeated badges; Guild Homes and Ally Homes names (lang keys renamed _v2 so saved lang files update); prestige badge on Prestige Rewards; removed modes, bannerman and Getting Started. Evidence: HallLookTest, GuildAchievementsMenuTest, GuildLeaderboardOrderTest, HelpTopicsTest; needs an in-game look on TEST.
- [x] **ONE-REWARDS-MENU** Tag: TDD-exempt (menu wiring). REQ-293. Fain, 2026-11-16: combine Chapter 2 Rewards and the Chronicle into one menu. Progression shows one Guild Chronicle button; the Chronicle's first page gains the benefits summary; the flat reward dialog is removed; Bedrock titles read Guild Chronicle. Needs an in-game look on TEST.
- [x] **HISTORY-HEADER-NAME** Tag: TDD. REQ-295. Fain, 2026-11-16 (screenshot): the /guild history header showed a literal "<display_name>"; servers kept the old saved header, which the command no longer filled. Recommended and done: the header names the player, under the renamed key guild_history_v2. Evidence: GuildHistoryStyleTest.
- [x] **HALL-MODEL-ARMOR** Tag: TDD where testable. REQ-296. Fain, 2026-11-16 (screenshot): the statue model wore no armor whatever the guild chose. BetterModel's limb model only draws armor for real players, so each limb bone's item mapper is swapped for one that draws the skin piece with the guild's armor. Evidence: HallModelArmorTest (texture names, dye, trim palettes); needs an in-game look on TEST.
- [x] **HALL-CUSTOM-ARMOR** Tag: TDD where testable. REQ-297. Fain, 2026-11-17 (screenshots): the Crown of Sorrow helmet (custom texture) showed as plain netherite on the statue. Copying worn armor now keeps the equipment asset and item model; the model draws the BetterModel armor of that name, which TEST gets as plugins/BetterModel/armors/armors/crown_of_sorrow/armor.png (copied from the live Nexo pack on the server; the pack repo holds an older crown texture) plus a blank leggings.png. Evidence: HallModelArmorTest; needs an in-game look on TEST after copying the armor again.
- [x] **LEADERBOARD-SNAPSHOT-TYPE** Tag: TDD. Snapshots were always read as KILLS, saved as ALL_TIME, and failed to load (start == end broke the entity check). They now keep their own type, period and bounds; old "{}" rows still load. Evidence: LeaderboardRepositorySQLiteTest.
- [x] **GUILD-REPO-DEBUG-PRINTS** Tag: TDD. GuildRepositorySQLite printed DEBUG lines on every guild load and update; all its println calls now go through the plugin logger (debug for the per-guild lines).
- [x] **LEGACY-VAULT-DESERIALIZE** Tag: TDD. The legacy vault item fallback deserialized any Java class; it now allows only java.lang/java.util types with depth/size limits. Evidence: LegacyItemMapTest.
- [x] **PLAYTIME-STORE-REQUIRED** Tag: TDD. REQ-300 `playtimeStore` has no in-memory default, so a second DI graph (upstream #254) can't silently drop persistence.
- [x] **PRESTIGE-WEB-FEED** Tag: TDD. REQ-301 `GET /api/community/prestige` for the enthusia.info Hall of Prestige, matching the website handoff's `prestige-snapshot.schema.json` (output checked against it). Evidence: PrestigeHallFeedTest, PrestigeRepositorySQLTest. Needs `web_api` enabled with a bearer token, and the site's Codex work to read it.
- [x] **ADVANCEMENT-XP-SHARED-CONNECTION** Tag: TDD. REQ-302. Takes the online-members eligibility rule from closed prototype #25 into main's per-player advancement model; the prototype's guild-scoped progress, address history, HMAC fingerprints and outbox were not needed. Evidence: AdvancementXpEligibilityTest, AdvancementXpConnectionsTest, GuildAchievementRuntimeTest (shared connection holds XP, the next member pays it; unreadable connection pays).

- [x] **LEGACY-ALLY-HOME-GRANT** REQ-303. Backfill existing saved ally homes once during schema 55 and resolve the grants independently of paid and prestige rewards. The v54 production snapshot rehearsal found 48 new grants and verified every pre-existing row. All 45 focused tests passed. The shaded JAR was staged in the production Bukkit update directory and verified by SHA-256 readback. Production activation and in-game verification are pending the next restart.

- [x] **DEFAULT-GUILD-MENU-ICONS** Tag: TDD. REQ-121. Remove the seasonal inventory packet rewrite so holiday backgrounds use default custom icons. Preserve the configured Bedrock and Vanilla fallbacks. The regression first failed in packet decoding. All 18 focused tests, the shaded build, and acceptance-probe packaging passed after the change. Production activation and in-game verification are pending.

- [x] **QUEST-Y-NATURAL-BAND** Tag: TDD. REQ-304. From the Discord suggestion "Change One Of The Weekly Guild Quests (Its impossible)": the generator gave "Mine 650 Snow Block below Y=0", but snow blocks only generate high on mountains. Targets now carry a natural Y band (QuestTargetPool) and the generator and validator only use Y levels inside it. Evidence: QuestGeneratorTest, QuestTargetPoolTest. Local compile of unrelated chat and staff integrations needs jars this workspace cannot fetch; CI runs the tests. The current week's quest is not changed by this fix.

- [x] **STAFF-QUEST-REPLACE** Tag: TDD. REQ-305. Stacked on QUEST-Y-NATURAL-BAND so a replacement cannot be another impossible quest. `/lumaguilds quests list|replace <n> [confirm]`; seeded by week, slot and old quest so preview and confirm match. Evidence: QuestStaffCommandTest, QuestGeneratorTest (replacement never repeats a week's action and target; deterministic; nothing-fits returns null). CI runs the tests.

- [x] **XP-SUSPICIOUS-EARNS** Tag: TDD. REQ-306. Reported by Toxik: guild XP from the daily sources rarely landed, and `/playtime admin` showed him SUSPICIOUS whenever it failed. Holding attack on a block reads as a 20 CPS autoclicker (fixed in EnthusiaPlaytime, FainNeito/PlayTimePlugin#5), and its action-cadence rule flags any steady, game-paced action, so only AFK blocks guild XP now (decision: Fain, 2026-12-09). Evidence: PlaytimeActivityServiceBukkitTest.

- [x] **BANK-CUSTOM-AMOUNT-CHAT** Tag: TDD. REQ-307. Reported by Toxik in #bug-reports ("Custom Guild Bank Withdrawls Do Not work"): the prompt pointed at an anvil that never stayed open, so the typed amount went to public chat. The old anvil was a plain `createInventory(ANVIL)` (no working rename result), was cancelled by the menu's own close handler before it showed, and read the amount from `Component.toString()`. Custom Deposit and Withdraw now use the shared `ChatInputListener`. Evidence: GuildBankCustomAmountTest.
