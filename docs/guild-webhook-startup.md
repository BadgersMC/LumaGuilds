# Guild webhook activation on managed hosts

Discord forwarding is disabled by default. Existing environment-controlled setups keep their
current precedence. On a single POSIX-backed server using SQLite, an operator can instead
set `discord-webhooks.enabled: true` in the LumaGuilds config and use the next normal startup.
This does not opt in any guild or send historical activity or chat.

The local mode requires the live EnthusiaStaff bridge to classify `guild`, `guild-modchat`,
`guild-adminchat`, and `guild-ally` as private and for RoseChat to resolve their matching
LumaGuilds types. Verify that global and staff channels retain their existing classifications.
Guild owners configure each desired private destination separately with `/g webhook`.
Ally chat keeps its existing all-participants opt-in rule.

## Protect and restore credentials

The server makes an owner-only key directory and file inside the LumaGuilds data folder.
Keep the key backed up separately with access limited to server operators. Treat it as a
secret; never put it in Git, support tickets, chat, logs, Java command-line flags, or an
ordinary shared backup. A backup of only the database cannot recover encrypted routes.
If the key is missing and routes already exist, the plugin does not generate a replacement.
Restore the original key with mode 0600, with its directory owned by the server user and mode
0700. Unsupported filesystems and insecure permissions fail closed. Shared/MariaDB deployments
must use the existing externally provisioned shared key, not local mode.

After startup, verify the live private classifier and the enabled status in the log.
Use a disposable guild and a mock receiver for preproduction checks; do not forward real
player content as a setup test. Turn the local option off and use a normal startup to
deactivate setup and delivery together. Do not delete the key as a deactivation method.
