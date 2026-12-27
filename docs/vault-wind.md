# Vault explosion handling on Nexus

Keep both vaults intact for KEEP and TRIGGER_BLOCK. A wind charge can list a
chest even if it cannot destroy it. Only DESTROY and DESTROY_WITH_DECAY
continue into the existing vault removal and drop policy. The fork guarded the
main listener. Inspection found the second vault also removes listed chests
on both entity and block events, so both paths need the same check.

Before the change, six of twelve parameterized listener cases failed. All
three listener paths processed both non-destructive outcomes. The tests now
pass for all four outcomes, including secondary removal and block-list
mutation. The main-vault test checks lookup with an unowned chest.
Still verify actual placed vaults, holograms, drops and viewers on isolated
Paper before rollout.

The local noticeVault26 job passed 260 tests with zero skips, including
Companion role grants against disposable MariaDB and stall contracts against
EnthusiaMarket 1.0.126. One additional MariaDB invitation contract and both
packaging checks passed. Database shutdown was verified. No server changes.
