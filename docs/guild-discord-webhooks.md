# Guild Discord webhooks

Webhook delivery is disabled by default. It is one-way, from Minecraft to Discord, for independently opted-in player guild activity, guild chat, moderator chat, guild admin chat or ally chat. The separate guild admin channel does not include network staff chat.

- The owner uses /guild webhook (alias /g webhook), the existing guild-chat command permission and the matching native form. Owner checks apply on both input and save. Never put a webhook URL in a slash command, chat log, issue, or build environment shared with other operators.
- Setup-only mode can store a route without sending. Live delivery requires the matching RoseChat private-render capability, exact guild channel types, an explicitly recognized private classifier, and a separate deployment encryption key protected outside the repository.
- Chat uses the visible in-game line. Cancelled and rewritten echoes, public chat, server staff chat, and unauthorized audiences are not relayed. Discord mentions and embeds are suppressed. All guilds in an ally audience must opt in. Rotation, removal and entitlement changes invalidate queued delivery.
- Before staging: review and build the exact merged LumaGuilds and RoseChat revisions, verify the intended server's private classification and CommandWhitelist policy, and validate native Java and supported Bedrock setup. Existing command permissions must not be broadened. Verify one opted-in guild in a restricted channel before expanding.
- Rollback: disable outbound delivery, and preserve current guild data and encrypted configuration. Verify no further delivery after disabling, allowing for any request already accepted by Discord.
