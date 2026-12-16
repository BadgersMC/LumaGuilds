# Guild advancement XP recovery

A member's personal XP and completed nodes are saved in player data. They are not a ledger of guild payments. Do **not** use historical personal completions to backfill guild XP: they do not establish the guild or the eligibility decision at the time.

A new eligible guild award writes its guild, node and amount to `guild_advancement_xp_pending` in the **configured Guilds database** before the personal claim is saved. The existing once-only progression ledger pays the stable guild/node transaction ID. Only a confirmed new payout announces guild XP. An already-paid receipt is private; a failed/ambiguous call is private and pending. A shared-connection hold remains ineligible and does not enter either queue.

The minute timer attempts up to eight pending SQL rows, rotating through stable IDs even if a provider keeps rejecting one of them. An eligible award can therefore finish with no members online. Retrying a committed payment with a lost acknowledgement must resolve as already paid; never delete its progression receipt to “fix” a pending row.

If the SQL outbox itself is unavailable when the player completes a node, the exact intent is saved with their personal reward in the optional schema-1 `pendingGuildXp` field. Up to four such intents from one online member can be transferred per pass; when the player is offline this fallback waits for their next login. It does not recompute the award against current memberships. Back up the configured Guilds database and server player data together. Shared SQL workers rely on the same unique transaction-ID ledger; independent SQLite servers are not a shared economy. Restoring an older database snapshot, or amounts whose receipts were deleted before this fix, needs operator reconciliation, not speculative replay.

This changes the delivery of newly observed completions. The four existing standing guild goal checks (level, playtime, member count, age) still run against actual guild totals.
