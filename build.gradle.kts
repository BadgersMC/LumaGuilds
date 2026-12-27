import java.util.jar.JarFile

plugins {
    kotlin("jvm") version "2.3.20"
    id("com.gradleup.shadow") version "8.3.11"
    idea
}

group = "net.lumalyte.lg"
version = findProperty("releaseVersion")?.toString() ?: "3.0.0"

repositories {
    mavenLocal()
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.aikar.co/content/groups/aikar/")
    maven("https://jitpack.io")
    maven("https://repo.codemc.io/repository/maven-snapshots/")
    maven("https://repo.codemc.io/repository/maven-releases/")
    maven("https://repo.opencollab.dev/main/")
    maven("https://nexus.scarsz.me/content/groups/public/")
    maven("https://hub.spigotmc.org/nexus/content/repositories/snapshots/")
    maven {
        name = "sirblobman-public"
        url = uri("https://nexus.sirblobman.xyz/public/")
    }
    maven {
        name = "nexomc-releases"
        url = uri("https://repo.nexomc.com/releases")
    }
    maven {
        name = "lunarclient-public"
        url = uri("https://repo.lunarclient.dev/")
    }
    // Sonatype OSS snapshots — kept as last-resort fallback because
    // the domain has frequent outages (HTTP 504).  All key SNAPSHOT
    // deps are covered by dedicated repos above:
    //   - PlaceholderAPI → JitPack
    //   - Geyser / Floodgate / Cumulus → OpenCollab
    //   - ACF / IDB → Aikar
    //   - CombatLogX → SirBlobman
    maven("https://central.sonatype.com/repository/maven-snapshots/") {
        mavenContent { snapshotsOnly() }
    }
    maven("https://oss.sonatype.org/content/repositories/snapshots") {
        mavenContent { snapshotsOnly() }
    }
}

dependencies {
    testImplementation(kotlin("test"))
    // InventoryFramework expects this server-provided library when constructing real GUIs.
    testRuntimeOnly("commons-lang:commons-lang:2.6")
    testImplementation("io.mockk:mockk:1.13.11")
    testImplementation("org.mockbukkit.mockbukkit:mockbukkit-v26.2:4.116.1")
    testImplementation("io.papermc.paper:paper-api:26.2.build.129-stable")
    testImplementation("com.github.retrooper:packetevents-spigot:2.11.2")
    testImplementation("com.github.MilkBowl:VaultAPI:1.7") {
        exclude(group = "org.bukkit", module = "bukkit")
    }
    testImplementation("org.junit.jupiter:junit-jupiter:6.1.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:6.1.3")
    testImplementation("org.xerial:sqlite-jdbc:3.45.1.0")
    testImplementation("com.lemonappdev:konsist:0.17.3")

    compileOnly("io.papermc.paper:paper-api:26.2.build.129-stable")
    compileOnly("com.github.retrooper:packetevents-spigot:2.11.2")
    compileOnly("net.luckperms:api:5.4")
    testImplementation("net.luckperms:api:5.4")
    compileOnly("com.discordsrv:discordsrv:1.28.0")
    testCompileOnly("com.discordsrv:discordsrv:1.28.0")
    // Provider-neutral EnthusiaStaff lifecycle API; CI builds the exact pinned source into libs/.
    // Runtime classes are supplied by the EnthusiaStaff plugin through the soft dependency.
    val enthusiaStaffModerationApi = files("libs/EnthusiaStaff-moderation-api.jar")
    compileOnly(enthusiaStaffModerationApi)
    testImplementation(enthusiaStaffModerationApi)
    shadow("org.jetbrains.kotlin:kotlin-stdlib")

    implementation("org.slf4j:slf4j-nop:2.0.13")
    implementation("com.zaxxer:HikariCP:5.1.0")
    implementation("org.mariadb.jdbc:mariadb-java-client:3.3.2")
    testImplementation("co.aikar:acf-paper:0.5.1-SNAPSHOT")
    implementation("co.aikar:idb-core:1.0.0-SNAPSHOT")
    implementation("com.github.stefvanschie.inventoryframework:IF:0.12.2-SNAPSHOT")
    testImplementation("io.insert-koin:koin-core:4.0.2")
    implementation("org.json:json:20240303")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-jdk8:1.10.2")

    // Pin all Nexus modules to the same reviewed Paper 26.2 command-composition commit.
    val nexusCommit = providers.gradleProperty("nexusCommit").get()
    implementation("com.github.BadgersMC.Nexus:nexus-core:$nexusCommit")
    implementation("com.github.BadgersMC.Nexus:nexus-paper:$nexusCommit")
    implementation("com.github.BadgersMC.Nexus:nexus-i18n:$nexusCommit")

    // QR Code generation
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.google.zxing:javase:3.5.3")

    compileOnly("com.github.MilkBowl:VaultAPI:1.7") {
        exclude(group = "org.bukkit", module = "bukkit")
    }
    compileOnly("com.github.placeholderapi:placeholderapi:2.11.6")
    // The Koin graph smoke test constructs services using PlaceholderAPI.
    testImplementation("com.github.placeholderapi:placeholderapi:2.11.6")
    // RoseChat is required at compile-time for the GuildChatListener channel switch.
    // Drop the built jar into libs/ from the RoseChat project (libs/ is gitignored).
    val roseChatApi = files(findProperty("roseChatJar") ?: "libs/RoseChat-RC-2.jar")
    compileOnly(roseChatApi)
    compileOnly(files("libs/EnthusiaPlaytime-api.jar"))
    testCompileOnly(roseChatApi)
    testRuntimeOnly(findProperty("roseChatRuntimeJar")?.let { files(it) } ?: roseChatApi)
    testImplementation(files("libs/EnthusiaPlaytime-api.jar"))

    // Nexo API (com.nexomc.nexo.api.NexoItems) for custom item textures/icons.
    // compileOnly — Nexo bundles its API at runtime; shading would conflict.
    compileOnly("com.nexomc:nexo:1.21.0")
    // REQ-272: Hall statue poses through BetterModel player limbs (soft dependency).
    compileOnly("io.github.toxicity188:bettermodel-api:3.6.0")
    compileOnly("io.github.toxicity188:bettermodel-bukkit-api:3.6.0")

    // LiteBans API (litebans.api.* — Events/Entry/Database) for Guild Strikes.
    // Resolved from JitPack (official API repo: gitlab.com/ruany/LiteBansAPI),
    // so CI needs no local jar — see the API wiki's Gradle setup. Must stay
    // compileOnly: LiteBans bundles the API at runtime, shading it would cause
    // a version conflict. jitpack.io is declared in repositories above.
    compileOnly("com.gitlab.ruany:LiteBansAPI:0.6.1")
    // The Koin graph smoke test constructs every service, including the LiteBans
    // strike hook — the API must be on the test classpath too.
    testImplementation("com.gitlab.ruany:LiteBansAPI:0.6.1")

    // geyser
    compileOnly("org.geysermc.geyser:api:2.9.4-SNAPSHOT")
    compileOnly("org.geysermc.floodgate:api:2.2.5-SNAPSHOT") {
        // The legacy Geyser implementation embeds Gson 2.3.1; only Floodgate's API is required.
        exclude(group = "org.geysermc.geyser", module = "common")
    }
    compileOnly("org.geysermc.cumulus:cumulus:2.0.0-SNAPSHOT")
    // Exercise actual Bedrock form responses in the reward confirmation contracts.
    testImplementation("org.geysermc.cumulus:cumulus:2.0.0-SNAPSHOT")

    //combatlogX api
    compileOnly("com.github.sirblobman.api:core:2.9-SNAPSHOT")
    compileOnly(files("libs/CombatLogX-api.jar"))

    // Lunar Client Apollo API
    compileOnly("com.lunarclient:apollo-api:1.2.3")
    compileOnly("com.lunarclient:apollo-extra-adventure4:1.2.3")
    // Constructor/provider regressions exercise Apollo contracts without starting the optional plugin.
    testRuntimeOnly("com.lunarclient:apollo-api:1.2.3")
    testRuntimeOnly("com.lunarclient:apollo-extra-adventure4:1.2.3")

}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

// Keep local tooling trees (e.g. Claude worktree copies) out of the IDE module so
// Kotlin does not see duplicate sources like TeleportationService.kt twice.
idea {
    module {
        excludeDirs.add(file(".claude"))
        excludeDirs.add(file(".worktrees"))
    }
}

tasks.test {
    // A review artifact is allowed to exercise a deliberately blocked migration.
    useJUnitPlatform { excludeTags("production-cutover") }
    // This optional integration profile must not reuse a skipped/stale result when
    // the companion path or the JAR's contents change.
    val marketApiJar = providers.environmentVariable("MARKET_API_JAR").filter { it.isNotBlank() }.orElse("")
    inputs.property("marketApiJarPath", marketApiJar)
    inputs.files(marketApiJar.map { path -> if (path.isBlank()) files() else files(path) })
        .withPropertyName("marketApiJarContents")
    environment("MARKET_API_JAR", marketApiJar.get())
    val marketRuntimeJar = providers.environmentVariable("MARKET_RUNTIME_JAR").filter { it.isNotBlank() }.orElse("")
    inputs.property("marketRuntimeJarPath", marketRuntimeJar)
    inputs.files(marketRuntimeJar.map { path -> if (path.isBlank()) files() else files(path) })
        .withPropertyName("marketRuntimeJarContents")
    environment("MARKET_RUNTIME_JAR", marketRuntimeJar.get())
    val testMariaPort = providers.environmentVariable("GUILD_SHOP_XP_TEST_MARIA_PORT")
    inputs.property("guildShopXpTestMariaPort", testMariaPort.orElse(""))
    testMariaPort.orNull?.let { environment("GUILD_SHOP_XP_TEST_MARIA_PORT", it) }
    val ownershipMariaPort = providers.environmentVariable("GUILD_OWNERSHIP_TEST_MARIA_PORT")
    inputs.property("guildOwnershipTestMariaPort", ownershipMariaPort.orElse(""))
    ownershipMariaPort.orNull?.let { environment("GUILD_OWNERSHIP_TEST_MARIA_PORT", it) }
    outputs.upToDateWhen { !testMariaPort.isPresent && !ownershipMariaPort.isPresent }
}

// Release publications must pass the same command gate as a normal Paper startup.
tasks.register<Test>("verifyProductionCommandCutover") {
    group = "verification"
    description = "Require production command readiness in both claims modes before publishing"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("production-cutover") }
    filter { includeTestsMatching("net.lumalyte.lg.di.runtime.ProductionCommandCutoverTest") }
}

// Explicit opt-in: the same ownership contract runs against a disposable loopback
// MariaDB instance. Ordinary test runs remain self-contained SQLite tests.
tasks.register<Test>("mariaDbRewardTest") {
    group = "verification"
    description = "Run Chapter 2 reward and XP boost contracts against a disposable local MariaDB instance"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform()
    filter {
        includeTestsMatching("*Reward*RepositorySQLTest")
        includeTestsMatching("*GuildHomeAccessGrantRepositorySQLTest")
        includeTestsMatching("*GuildHomeSnapshotSQLTest")
        includeTestsMatching("*ClaimRepositorySQLitePersistenceTest")
        includeTestsMatching("*RankMigrationSQLTest")
        includeTestsMatching("*GuildXpOutboxSQLTest")
        includeTestsMatching("*GuildInvitationContractTest")
        includeTestsMatching("*GuildOutpostCombinedAcceptanceTest")
        includeTestsMatching("*ExperienceBoostRepositorySQLTest")
        includeTestsMatching("*PrestigeRepositorySQLTest")
        includeTestsMatching("*PrestigeCreditLedgerSQLTest")
        includeTestsMatching("*PrestigeTombstoneSQLTest")
        includeTestsMatching("*AllyHomeAccessSQLTest")
        includeTestsMatching("*MemberCapacityFloorSQLTest")
        includeTestsMatching("*GuildBanRepositorySQLTest")
        includeTestsMatching("*GuildKillLogSQLTest")
        includeTestsMatching("*DiplomacyHistorySQLTest")
        includeTestsMatching("*ChronicleGoalSQLTest")
        includeTestsMatching("*GuildCreation*SQLTest")
        includeTestsMatching("*GuildCosmeticUnlockRepositorySQLiteTest")
        includeTestsMatching("*GuildInsertColumnOrderTest")
        includeTestsMatching("*GuildDescriptionPersistenceTest")
        includeTestsMatching("*GuildThemeUpdateSQLTest")
        includeTestsMatching("*GuildChatReconnectSettingsRepositorySQLTest")
        includeTestsMatching("*GuildOnboardingRepositorySQLTest")
        includeTestsMatching("*ChatPreferencesPersistenceTest")
        includeTestsMatching("*GuildDirectoryDetailsTest")
        includeTestsMatching("*GuildRecruitmentAccessSQLTest")
        includeTestsMatching("*InviteBlockMigrationSQLTest")
        includeTestsMatching("*InviteBlockDurabilitySQLTest")
        includeTestsMatching("*QuestFixturePersistenceTest")
        includeTestsMatching("*PartyInvitationMigrationSQLTest")
        includeTestsMatching("*RelationsSchemaRepairSQLTest")
        includeTestsMatching("*HallDisplayRepositorySQLTest")
        includeTestsMatching("*HallPedestalRepositorySQLTest")
        includeTestsMatching("*SecondVaultRepositorySQLTest")
        includeTestsMatching("*DialogV2PreferencesSQLTest")
        includeTestsMatching("*GuildRecruitment*Test")
        includeTestsMatching("*Recruitment*SQLTest")
        includeTestsMatching("*VaultGuildCreationPaymentSQLTest")
        includeTestsMatching("*PublicPlayerGuildSnapshotSqlTest")
    }
    doFirst {
        val port = providers.gradleProperty("mariaDbTestPort").orNull
            ?: error("Supply -PmariaDbTestPort for a disposable local MariaDB instance")
        require(port.toInt() in 1024..65535 && port.toInt() != 3306)
        systemProperty("lg.test.mariadb.port", port)
    }
    outputs.upToDateWhen { false }
    shouldRunAfter(tasks.test)
}

// Only the installable shaded plugin belongs in the release artifact directory.
tasks.jar {
    destinationDirectory.set(layout.buildDirectory.dir("intermediates/plain"))
}

// Keep upstream's notice with its classes in the standalone, distributable JAR.
val nexusLicense = layout.projectDirectory.file("vendor/nexus/LICENSE")
val packagedNexusLicense = "META-INF/licenses/nexus/LICENSE"

tasks.shadowJar {
    from(nexusLicense) { into("META-INF/licenses/nexus") }
    archiveBaseName.set("LumaGuilds")
    archiveClassifier.set("")
    archiveVersion.set(version.toString())

    mergeServiceFiles()

    relocate("com.zaxxer.hikari", "net.lumalyte.lg.shaded.hikari")
    relocate("co.aikar.idb", "net.lumalyte.lg.shaded.idb")

    exclude("META-INF/maven/**")
    exclude("META-INF/versions/**")
    exclude("**/module-info.class")
}

tasks.processResources {
    val props = mapOf("version" to version)
    inputs.properties(props)
    filteringCharset = "UTF-8"
    filesMatching("plugin.yml") {
        expand(props)
    }
}

// Explicit opt-in test tooling. Never included in the production shadow JAR.
val acceptanceProbe = sourceSets.create("acceptanceProbe") {
    compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
    runtimeClasspath += output + compileClasspath
}
sourceSets.test {
    compileClasspath += acceptanceProbe.output
    runtimeClasspath += acceptanceProbe.output
}
tasks.register<Jar>("acceptanceProbeJar") {
    archiveBaseName.set("GuildsAcceptanceProbe")
    archiveVersion.set("0.1.1-UNMERGED-TEST")
    from(acceptanceProbe.output)
}

val verifyRuntimePackaging = tasks.register("verifyRuntimePackaging") {
    group = "verification"
    val pluginJar = tasks.shadowJar.flatMap { it.archiveFile }
    inputs.file(pluginJar)
    inputs.file(nexusLicense)
    doLast {
        JarFile(pluginJar.get().asFile).use { jar ->
            val notice = checkNotNull(jar.getEntry(packagedNexusLicense)) { "Missing Nexus license" }
            check(jar.getInputStream(notice).use { it.readBytes() }.contentEquals(nexusLicense.asFile.readBytes())) {
                "Packaged Nexus license differs from the reviewed source"
            }
            val forbiddenPrefixes = listOf("org/koin/", "co/aikar/commands/", "co/aikar/locales/",
                "net/lumalyte/lg/shaded/acf/", "acf-core_", "acf-minecraft_", "META-INF/koin-")
            val leftovers = jar.entries().asSequence().map { it.name }
                .filter { path -> forbiddenPrefixes.any { path.startsWith(it) } }.take(10).toList()
            check(leftovers.isEmpty()) { "Legacy command or DI framework packaged: $leftovers" }
            for (required in listOf("net/lumalyte/lg/shaded/idb/DB.class", "net/badgersmc/nexus/core/NexusContext.class",
                "net/badgersmc/nexus/paper/commands/PaperCommandRegistry.class")) {
                check(jar.getEntry(required) != null) { "Missing runtime class $required" }
            }
        }
    }
}
tasks.register("verifyAcceptanceProbePackaging") {
    group = "verification"
    dependsOn(verifyRuntimePackaging, "acceptanceProbeJar")
    doLast {
        JarFile(tasks.shadowJar.get().archiveFile.get().asFile).use { jar ->
            check(jar.entries().asSequence().none { it.name.startsWith("net/lumalyte/lg/acceptance/") })
        }
        val probeJar = tasks.named<Jar>("acceptanceProbeJar").get().archiveFile.get().asFile
        JarFile(probeJar).use { jar ->
            check(jar.getEntry("net/lumalyte/lg/acceptance/ProbeServices.class") != null)
            check(jar.entries().asSequence().none { it.name.startsWith("kotlin/") || it.name.startsWith("org/koin/") })
        }
    }
}
