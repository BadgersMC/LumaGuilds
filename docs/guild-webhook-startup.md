# Guild webhook startup and verification

## Configuration

If any of the following environment variables is present, the plugin uses only environment configuration. A value of `false` also overrides local configuration.

- `LUMAGUILDS_WEBHOOK_SETUP_PREVIEW=true` enables the owner setup forms.
- `LUMAGUILDS_WEBHOOK_DELIVERY_ENABLED=true` requests outbound delivery.
- `LUMAGUILDS_WEBHOOK_CLASSIFIER_OWNER` identifies the trusted private channel classifier.
- `LUMAGUILDS_WEBHOOK_KEY` supplies the external Base64-encoded 32-byte key. All servers sharing routes must use the same key.

Only a single SQLite server with POSIX permissions may use the local option `discord-webhooks.enabled`. Setting it to true requests both setup and delivery with the EnthusiaStaff classifier. Back up the original key separately from the database. Keep the webhook-credentials directory at 0700 and its key file at 0600, owned by the server user. Missing keys with existing routes require restoration. Never print keys or webhook URLs in logs, chat, support tickets or source control.

## Verification

The startup check runs after 40 ticks. Verify the paired RoseChat build exposes the private rendered-message callback and that the expected classifier marks all four channels private. Each channel must use the LumaGuilds provider for the current runtime.

| Channel | Type |
| --- | --- |
| guild | GUILD |
| guild-ally | ALLY |
| guild-modchat | MODCHAT or OFFICER |
| guild-adminchat | ADMINCHAT |

Check the startup log for delivery status. Verify the existing command whitelist, player permissions and native forms in an isolated environment with synthetic messages and a fake transport. Check disconnection, ownership transfer and provider replacement before deployment. A channel replacement can stop delivery until the next normal startup. Do not change the live classifier or forward player messages as a test.

To deactivate, disable setup and delivery in the active configuration for the next authorized startup. Preserve the key and database together. Verify no new messages are sent.
