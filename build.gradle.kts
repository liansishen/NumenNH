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

tasks.withType<RunMinecraftTask>()
    .matching { it.name.startsWith("runServer") }
    .configureEach {
        extraJvmArgs.add("-Xmx4G")
        if (pocAutocheck.get()) {
            extraJvmArgs.add("-Dnumen.poc.autocheck=true")
        }
    }

tasks.withType<RunMinecraftTask>()
    .matching { it.name.startsWith("runClient") }
    .configureEach {
        classpath(clientOnlyRuntime)
        extraJvmArgs.add("-Xmx4G")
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
    }
