# Virtual Raw Gold deposits on Nexus

Port f2c16877 and dde692d3. Keep physical deposits and add a wallet choice to the Java bank, vault and Bedrock bank. Check the correct permission, fee quote, capacity, freeze state and wallet funds at confirmation. Use the existing payment journal. Never repeat a payment with uncertain status. Reconcile its transaction ID first.

Both empty inventory buttons failed before the port (wallet-red26.log). The first port passed its original cases but failed a new delayed-switch test (wallet-race-red26.log). Adding 40 Raw Gold between the click and the scheduled menu open raised the balance from 1000 to 1040 because closing a vault window confirms physical deposits. The new guard checks both at click and at transition. The regression confirms items remain, an empty window can switch, and closing the keypad makes no payment.

295 selected tests passed without skips and both packaging checks passed in wallet-verified26.log. Includes the prior Nexus progression and leaderboard changes. MockBukkit, simulated Vault transfers and local storage do not establish real provider behavior. Before rollout verify the target EnthusiaCurrency build, primary-thread wallet reads, bank-first withdrawal ordering, refunds, real Bedrock navigation and payment recovery in isolation. No production or pack changes.
