import com.gtnewhorizons.retrofuturagradle.minecraft.RunMinecraftTask
import org.gradle.api.attributes.Category
import org.gradle.api.attributes.Usage
import org.gradle.api.file.DuplicatesStrategy
import org.gradle.jvm.tasks.Jar
import org.gradle.language.jvm.tasks.ProcessResources

plugins {
    id("com.gtnewhorizons.gtnhconvention")
}

val coreBundleUnpacked = configurations.create("coreBundleUnpacked") {
    isCanBeConsumed = false
    isCanBeResolved = true
    attributes {
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(Usage.USAGE_ATTRIBUTE, objects.named("numen-unpacked-bundle"))
    }
}

val clientOnlyRuntime = configurations.create("clientOnlyRuntime") {
    isCanBeConsumed = false
    isCanBeResolved = true
}

dependencies {
    coreBundleUnpacked(project(path = ":core:bundle", configuration = "bundledDir"))
    clientOnlyRuntime("com.github.GTNewHorizons:Angelica:2.2.56:dev") {
        isTransitive = false
    }
}

tasks.named<ProcessResources>("processResources") {
    from(file("skills/minecraft")) {
        into("numen_minecraft/skills/minecraft")
    }
    from(file("skills/gregtech")) {
        into("plugins/gregtech/numen/skills/gregtech")
    }
    from(file("skills/tconstruct")) {
        into("plugins/tconstruct/numen/skills/tconstruct")
    }
    from(file("skills/nei")) {
        into("plugins/nei/numen/skills/nei")
    }
    from(file("skills/cropsnh")) {
        into("plugins/cropsnh/numen/skills/cropsnh")
    }
    from(file("skills/forestry")) {
        into("plugins/forestry/numen/skills/forestry")
    }
    from(file("skills/thaumcraft")) {
        into("plugins/thaumcraft/numen/skills/thaumcraft")
    }
}

tasks.named<Jar>("jar") {
    dependsOn(coreBundleUnpacked)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(coreBundleUnpacked) {
        exclude("META-INF/MANIFEST.MF")
    }
    from(file("LICENSE"))
    from(file("licenses")) {
        into("licenses")
    }
    from(file("licenses/THIRD-PARTY.txt")) {
        into("META-INF/third-party")
    }
    from(file("licenses/third-party")) {
        into("META-INF/third-party")
    }
}

tasks.named<Jar>("sourcesJar") {
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(file("LICENSE"))
    from(file("licenses")) {
        into("licenses")
    }
}

tasks.named("check") {
    dependsOn(subprojects.map { it.tasks.matching { t -> t.name == "test" } })
}

val pocAutocheck = providers.gradleProperty("numenPocAutocheck")
    .orElse(providers.systemProperty("numen.poc.autocheck"))
    .map { it == "true" }
    .orElse(false)

val clientAutocheck = providers.gradleProperty("numenClientAutocheck")
    .orElse(providers.systemProperty("numen.client.autocheck"))
    .map { it == "true" }
    .orElse(false)

val clientAutojoin = providers.gradleProperty("numenClientAutojoin")
    .orElse(providers.systemProperty("numen.client.autojoin"))
    .map { it == "true" }
    .orElse(false)

val clientDocShots = providers.gradleProperty("numenClientDocShots")
    .orElse(providers.systemProperty("numen.client.docshots"))
    .map { it == "true" }
    .orElse(false)

val clientScreenshotDir = providers.gradleProperty("numenClientScreenshotDir")
    .orElse(providers.systemProperty("numen.client.screenshotDir"))
    .orElse("")

val clientWorld = providers.gradleProperty("numenClientWorld")
    .orElse(providers.systemProperty("numen.client.world"))
    .orElse("")

val clientFlat = providers.gradleProperty("numenClientFlat")
    .orElse(providers.systemProperty("numen.client.flat"))
    .map { it == "true" }
    .orElse(false)

val clientPeaceful = providers.gradleProperty("numenClientPeaceful")
    .orElse(providers.systemProperty("numen.client.peaceful"))
    .map { it == "true" }
    .orElse(false)

val devLog4jConfig = layout.buildDirectory.file("tmp/log4j2-dev.xml").get().asFile

fun writeDevLog4jConfig() {
    devLog4jConfig.parentFile.mkdirs()
    devLog4jConfig.writeText(
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <Configuration status="WARN" packages="net.minecraft,com.mojang">
            <Appenders>
                <Console name="SysOut" target="SYSTEM_OUT">
                    <PatternLayout pattern="[%d{HH:mm:ss}] [%t/%level] [%logger]: %msg%n" />
                </Console>
                <RollingRandomAccessFile name="File" fileName="logs/latest.log" filePattern="logs/%d{yyyy-MM-dd}-%i.log.gz">
                    <PatternLayout pattern="[%d{HH:mm:ss}] [%t/%level] [%logger]: %msg%n" />
                    <Policies>
                        <TimeBasedTriggeringPolicy />
                        <OnStartupTriggeringPolicy />
                    </Policies>
                </RollingRandomAccessFile>
            </Appenders>
            <Loggers>
                <Logger name="GregTech GTNH" level="warn" />
                <Root level="info">
                    <filters>
                        <MarkerFilter marker="NETWORK_PACKETS" onMatch="DENY" onMismatch="NEUTRAL" />
                    </filters>
                    <AppenderRef ref="SysOut" />
                    <AppenderRef ref="File" />
                </Root>
            </Loggers>
        </Configuration>
        """.trimIndent() + "\n"
    )
}

tasks.withType<RunMinecraftTask>()
    .matching { it.name.startsWith("runServer") }
    .configureEach {
        extraJvmArgs.add("-Xmx4G")
        extraJvmArgs.add("-Dgt.recipebuilder.debug=false")
        extraJvmArgs.add("-Dlog4j.configurationFile=${devLog4jConfig.toURI()}")
        doFirst {
            writeDevLog4jConfig()
        }
        if (pocAutocheck.get()) {
            extraJvmArgs.add("-Dnumen.poc.autocheck=true")
        }
    }

tasks.withType<RunMinecraftTask>()
    .matching { it.name.startsWith("runClient") }
    .configureEach {
        classpath(clientOnlyRuntime)
        extraJvmArgs.add("-Xmx4G")
        extraJvmArgs.add("-Dgt.recipebuilder.debug=false")
        extraJvmArgs.add("-Dlog4j.configurationFile=${devLog4jConfig.toURI()}")
        doFirst {
            writeDevLog4jConfig()
        }
        if (clientAutocheck.get()) {
            extraJvmArgs.add("-Dnumen.client.autocheck=true")
        }
        if (clientAutojoin.get()) {
            extraJvmArgs.add("-Dnumen.client.autojoin=true")
        }
        if (clientDocShots.get()) {
            extraJvmArgs.add("-Dnumen.client.docshots=true")
            args("--width", "1280", "--height", "720")
        }
        val shotDir = clientScreenshotDir.get()
        if (shotDir.isNotBlank()) {
            extraJvmArgs.add("-Dnumen.client.screenshotDir=$shotDir")
        }
        val worldName = clientWorld.get()
        if (worldName.isNotBlank()) {
            extraJvmArgs.add("-Dnumen.client.world=$worldName")
        }
        if (clientFlat.get()) {
            extraJvmArgs.add("-Dnumen.client.flat=true")
        }
        if (clientPeaceful.get()) {
            extraJvmArgs.add("-Dnumen.client.peaceful=true")
        }
    }
