# Guild XP on Nexus

## Requirements and implementation

Combine partial playtime hours before rounding. Attribute wins to the event guild and reject ambiguous or stale membership. Store each earned award with its original amount and stable transaction ID before payment. Retain advancement receipts through history cleanup. Use the progression database in both Nexus and the test graph.

The fork's public KOTH guild win amount defaults to 50,000 XP. Zero disables it. If the initial queue write fails, reconcile the logged event, guild and payout ID against the ledger. A retry cannot recover an intent that never reached storage.

Keep the historical WinterFell opening adjustment separate. Only the real server console can preview or confirm it. The exact proof provider, two receipt checks and unchanged quote are required. The protected slot rejects boosts and caps. Never substitute a manual XP grant. No automatic settlement or live command is part of this port.

## Verification and review

The initial attribution run failed five cases. The original runtime then failed ledger retry across reopen and public victory tests. Importing the outbox alone left two failures, a doubled supplement under an explicit boost and deleted receipts after cleanup. The missing console route failed the unavailable-provider response test. Keep those regressions covered when rebasing. See the local XP handoff for run evidence.

Review receipt retention and database growth before rollout. Exercise the matching KOTH provider on an isolated server before any settlement. Keep the branch local until reviewed.
