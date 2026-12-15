# Rename a guild home without another payment

[Suggestion](https://discord.com/channels/1410303324745371709/1579016216801054791). A home manager can rename an unlocked home without changing its location, rank restrictions, activation, access state or outpost purchase. The command uses the existing sethome permission and MANAGE_HOME. Use the exact current name and a free destination of 1–64 ASCII letters, digits, underscores or hyphens. Confirm, activate, unlock and unsafe are reserved. The name main determines the default command target.

Update names in the location, activation, grant and outpost tables in one transaction. Reject orphan destination records. Publish the changed map after commit. No schema change or payment operation. Review covered missing access, destination collisions, rollback and reload.

Tests failed to compile before renameHome existed. On Java 25, 100 focused tests passed with shadowJar, including SQLite paid-outpost restart, stale activation, restricted ranks, permission denial, forced rollback, command localization, progression and help. MariaDB runs in CI. In-game verification pending. No deployment in this PR.
