# Guild Mastery on Nexus

Port 04466b07 and 42a1c9ea. Publish the best positive top-ten guild rank from each fully reconciled board, including unchanged standings for late joiners. Exclude partial writes and stale rows. Isolate banner refresh failures from achievement publication and keep callbacks on the server thread. Use the existing Nexus runtime and achievement listener.

The two-guild fixture initially returned no mastery ranks despite confirmed standings (mastery-red26.log). The direct typed assertion now expects both board leaders at rank one. All 89 selected tests passed (mastery-port26.log), covering repeats, thresholds, zero scores, invalid rows, partial writes and a failing banner callback. Verify actual player awards on an isolated server before rollout.
