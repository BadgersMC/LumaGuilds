# Guild progression shortcut on Nexus

Port e4653169 to the Nexus dispatcher and GuildCommandHandlers. Only players with the menu permission may request their own guild. Do not accept a target guild. Recheck membership in both menu paths. Leave normal dashboard and scoped inspection behavior intact.

The initial dispatcher and route parity tests failed because progression was missing (progression-red26.log). The new route brings the expected total to 74. The Bedrock test uses the real form builder with a mocked service and checks access denial before a member lookup succeeds. Match the usage timestamp dynamically. The Java check exercises membership with an active inspection override. The shared Java grid remains paginated.

All 147 selected tests passed without skips, including routing, localized guildless response, source selection, membership, menu wiring and graph checks. Both packaging tasks passed (progression-verified26.log). Real client rendering, navigation and server integration remain unverified. No pack work or deployment.
