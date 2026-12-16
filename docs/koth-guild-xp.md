# Guild KOTH victory XP

Set `koth.guild-win-xp` in LumaGuilds config.yml to an integer from 0 through 1,000,000. Zero disables win XP. Invalid values skip the award with a warning. Pending payouts keep their recorded amount. By default award 50,000 permanent guild XP once for each public completed KOTH event that reports a Guild winner. Blitz publishes a separate event ID per round, so four Guild wins pay 200,000 XP. Solo, private, cancelled and winnerless events do not qualify. Vault money, item drops and advancement XP remain separate. No historical backfill.

## Delivery and recovery

Use the existing LumaGuilds achievement companion after its event and replay checks. KOTH decides the winner. Persist the winning guild and amount before attempting payment through the existing guild XP ledger. The node key is `koth_win_` followed by the event UUID without hyphens. The payout UUID is derived from that key and guild UUID. The retry worker drains unacknowledged records even if the winning guild has no members online.

If the initial database write fails, the server logs the event, guild and payout IDs for reconciliation. Verify the ledger and pending records before any manual correction. This award requires a LumaGuilds build containing the change. Reloading the KOTH configuration alone cannot activate it.

## Regression coverage

On base 68bc7ab the new MockBukkit test expected one queued payment after a simulated delivery failure and found zero. The test exercises the event adapter with a SQLite queue, a failed first payment, retry with a fresh runtime, duplicate delivery, four separate round IDs and excluded results. The payment service is simulated.

The configuration regression initially recorded 10 attempts instead of 5 because zero and invalid settings still paid out. With validation, the GuildAchievementRuntime, WinterFellOpeningXp and guild XP outbox selection passed all 32 tests. The shadow JAR includes the default setting. Review confirmed that skipping the payment still allows streak and achievement processing. Tested locally with a simulated payment service. Production rollout is pending.
