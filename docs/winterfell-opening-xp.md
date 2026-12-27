# One manual WinterFell guild win: 50,000 XP total

Draft only. No automatic or global XP change. Never run a regular XP grant
to fill a gap: it creates a random transaction ID, so an uncertain reply or a
queued achievement could permanently overpay the winner.

## Conditions

KOTH owns event identity and victory. The companion KOTH proof must have been
present when the public, manual WinterFell guild Conquest started and settled
on Dec 12, 2026. The eligible opener may start from 3:00 through 3:14:59 PM
Eastern. The KOTH server validates the ordinary planned match header, actual
winner and any enabled protection decision. Neither a protection opt-in
nor a First Standard prerequisite is needed. Private, unranked, scheduled and
unrelated matches never qualify. Never infer a winner from the live roster.

The winning guild must have a committed 2,500 XP Taking the High Ground
receipt. The slot for that permanent achievement is **not** reused. Its time
relative to the match and the exact native queue origin control the balance:

| Verified native receipt | Opener contribution | Supplement |
| --- | ---: | ---: |
| Before this match started | 0 | 50,000 |
| At/after this match's reservation with this exact event ID in the origin table | 2,500 | 47,500 |
| Absent, pending, wrong amount, wrong guild, other actor, unbound new grant or ambiguous | unknown | HOLD |

A hold is not permission to create a missing receipt, clear a queue, change
the amount, grant XP manually or backfill data. Never infer the native 2,500
from a timestamp or correlation alone. A receipt predating the opener cannot
also claim this opener's origin.

## Durable correlation for a late native award

Only the existing public winner's KOTH_CAPTURE signal carries its exact
`koth:<event UUID>` through the ordinary eligibility path. During the bounded
completion window, when a newly eligible Taking the High Ground payout would
be admitted, an additive SQL table can store its origin alongside a **fresh**
pending insert, in the same transaction. It does not rewrite or adopt an old
pending row or receipt. The event ID is checked against KOTH's separate
match proof; this callback alone cannot authorize XP. The origin is retained
after acknowledgment and across restarts. Delayed retries are acceptable
only for that exact event and only after the queue is clear.

If the first SQL stage was unavailable and player.dat was the only fallback,
or if correlation could not be stored, normal native delivery still uses
the original payout ID. A new, unbound native receipt holds the supplement
regardless of timing. Never inject, repair or infer its origin manually.

## Operator review

This private subcommand is for the actual server console only. No player,
operator player, RCON, command block, new public command or whitelist change.
Nothing runs at startup, on match completion or on player join.

1. After the match, preview with `lumaguilds winterfellxp preview`. This is a
   read-only operation. Cross-check the returned event UUID, victor guild UUID,
   native receipt and amount against the authoritative match evidence.
2. Only after operator approval and independent review, the **same** event,
   guild and quoted supplement must be given to
   `lumaguilds winterfellxp settle <event-uuid> <guild-uuid> <supplement>`.
   The server rechecks identity and receipts. The number is an assertion,
   never an arbitrary XP input.
3. Recheck using preview. “Confirmed” requires the matching permanent second
   receipt after commit, not a provider response or chat line. If delivery is
   ambiguous, do not switch IDs or use another command. A safe replay of the
   exact confirmation uses the same ID.

## Restricted read-only verification

Use an authorized host-local read-only connection, never a full database
download. The native ID is Java's UTF-8 name-based UUID over
`lumaguilds:advancement-xp:<winner guild UUID>:taking_the_high_ground`.
The permanent balance slot is `06da16ab-b4bd-3ca9-83bb-972ecae5b522`.
Bind those IDs only; do not retrieve unrelated player history.

```sql
SELECT id, guild_id, amount, source, timestamp, actor_id IS NULL AS system_receipt
FROM experience_transactions WHERE id IN (?, ?);
SELECT id, guild_id, amount, node_id
FROM guild_advancement_xp_pending WHERE id=?;
-- If present, verify the same native ID, winning guild, 2500 and the exact match UUID.
SELECT id, guild_id, event_id, amount FROM guild_winterfell_xp_origin WHERE id=?;
```

Both ledger entries must belong to the authoritative winner, be
GUILD_ADVANCEMENT system receipts with the exact amounts and no pending
native row. The opening slot explicitly rejects modified amounts **before**
the ledger can write (including a custom boost). Standard XP rules, boosts
and retention remain unchanged for every other transaction. The fixed slot
is global to this one opening, never per operator or retry.

No manual SQL mutation, old-row migration, provider bypass, payout on a bare
event, release or remote action is authorized by this document.
