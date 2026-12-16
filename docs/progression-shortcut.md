# Direct guild XP usage

[Suggestion](https://discord.com/channels/1410303324745371709/1581356127667626035). Members with the guild menu permission should reach their own XP sources and caps directly. Reuse the existing usage data and keep dashboard navigation unchanged.

Use the existing factory with a default-off details flag. Java enters the paged source inventory and Bedrock opens a source-only form. Both check membership. No guild argument or payment path.

Against f2777bf1 the command and details argument were missing (test compile failed). CommandLocalizationTest, GuildProgression and HelpTopic tests and shadowJar passed on Java 25. Reviewed menu defaults and membership guards. Client verification pending. No deployment in this PR.
