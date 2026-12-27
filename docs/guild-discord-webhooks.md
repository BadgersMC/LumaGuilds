# Guild Discord webhooks

Delivery defaults to off. Each guild owner can configure separate destinations for activity, guild chat, guild moderator chat, guild admin chat and ally chat. This integration sends outbound messages only. Network staff chat is outside its scope.

## Owner setup

Use `/g webhook` with the guild chat permission. The database must identify the player as the current owner of exactly one candidate guild. Enter the URL only in the private Java or Bedrock form. Each destination should be visible only to the appropriate guild ranks. Setup preview can save a destination without sending any messages.

Use `/g adminchat` to toggle guild admin chat. With setup available, `/g adminchat quick` opens a private form for one message. Guild owners and ranks with the guild admin chat permission may participate. Moderator permission alone does not grant access.

## Who receives a message

The source guild must opt in to the stream. For ally chat, the source destination and configured allies can receive the accepted message. An ally without a configured destination receives no Discord copy and does not block other destinations. New allies and new destinations never receive earlier queued messages.

The relay uses the rendered private chat line. It suppresses Discord mentions and embeds. It checks the audience and route revisions again before sending and retrying. Ownership changes clear saved bindings. Replacing an authorized RoseChat channel invalidates pending delivery when the worker detects the replacement. Requests already accepted by Discord cannot be recalled.

See [startup and verification](guild-webhook-startup.md) for operational checks.
