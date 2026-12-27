# Ally home feedback · 566

The full release suite caught the unused generic permission hint in LocaleContractTest. Removed the obsolete default key without changing the locale test baseline.

Keep the existing command permission, guild selection, slot validation and service checks. Distinguish missing MANAGE_HOME from a missing Ally Homes entitlement. Use the same language keys as the menus and a neutral message for persistence or lookup failures.

The original command returned the same permissions hint for all service failures. With the new command contract test, one of 29 focused tests failed before implementation. After adding the rank and reward checks, all 29 passed and shadowJar built. The service still enforces both checks at write time. No grant or reward change.

The command check inspects source order. Service and menu tests exercise access behavior. The affected player's exact denial is unverified. Check both denials, an allowed location save, and a locked second slot in game before closing the ticket. Local change only, excluded from the existing staged release.
