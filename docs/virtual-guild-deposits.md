# Virtual Raw Gold deposits

## Requirement and approach

Guild members should be able to deposit virtual Raw Gold without withdrawing items. Keep the existing inventory buttons and shortcuts available. Offer an explicit wallet choice in the Java guild bank, the guild vault deposit window and the Bedrock bank navigation list. These open the same numeric inventory menu. Enter the guild credit or choose Maximum, then review the fee and total debit before confirming. Closing or cancelling the keypad does not transfer funds.

## Payment and review

Use the existing personal payment journal, contribution history, XP delivery and recovery process. Check DEPOSIT_TO_BANK or DEPOSIT_TO_VAULT according to the entry point at execution. Recheck the fee, guild capacity, frozen state and available wallet. A confirmation is single use. An uncertain payment returns a reference for reconciliation. Do not repeat the payment manually.

EnthusiaCurrency exposes a combined Vault balance. Read getCurrencyService().getBankBalance(UUID) separately and require the virtual funds to cover the entire debit on the server thread. Missing provider or incompatible wallet API disables this option. The local EnthusiaCurrency 1.4.5 JAR (SHA-256 ad284cbce9b5bb0819247ea7f59118ff16a373eefdffda9452ea628c0583bf14) spends bank funds before inventory in withdrawTotal. Recheck that ordering if changing providers. This integration assumes serialized main-thread payments.

## Verification

The initial bank and vault menu tests found empty slots with a 4,084 wallet and empty inventory. A second regression caught a combined balance of 60 when only 10 was available virtually.

The final filtered Gradle run passed 116 tests with no failures or skips. The shadow JAR build and git diff --check passed. MockBukkit coverage uses a simulated wallet. Live client and provider verification remain pending.

Before deployment, check both clients with a wallet-only account, with mixed funds and after revoking deposit permission. Verify a single ledger credit, fee and correct guild balance after reopening. Confirm that existing physical deposits still accept Raw Gold.
