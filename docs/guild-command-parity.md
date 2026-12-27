# Guild command parity on Nexus

Preserve ban and kick labels in membership history. Keep management notes restricted to current managers. Verify through Brigadier and check that a private note cannot be added after a demotion or departure.

On the local port at 63403965 the new history test returned Kicked and 1969 instead of Kicked and Banned. The missing branch now selects the localized ban label. The second test allows a manager to save one multiword note and verifies that no further write occurs after either access change. All 79 selected command tests passed with no skips, as did command cutover and both packaging checks. Evidence in the local leaf2641 job includes cmd-red32.log, cmd32-history-before.xml, cmd-green32.csv and cmd32-history-after.xml.

The separate Paper 26.4.1 loopback rehearsal used 63403965 before this label change. The initial invitation needed confirmation. In the second run two synthetic players completed the invitation and opened the lifetime roster. The console preview showed 45 gold. The console credit brought it to 90. A case variant of the same reference with a different amount paid nothing. Player attempts changed neither balance nor ownership. After both disconnected the console transferred ownership once. The old owner could not repeat the transfer. SQLite after shutdown showed two 45-gold operations across both trials, one Owner and one Co-Owner. See the client-wire32b.log and paper27-wire32b.log records in the private job.

Review the separate REQ-182 unsafe ally-home confirmation path before rollout. Ensure the destination and access are still valid at confirmation and arrival. No production commands were run.
