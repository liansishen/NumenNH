import com.gtnewhorizons.retrofuturagradle.minecraft.RunMinecraftTask
import org.gradle.api.attributes.Category
import org.gradle.api.attributes.Usage
import org.gradle.api.file.DuplicatesStrategy
import org.gradle.jvm.tasks.Jar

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

dependencies {
    coreBundleUnpacked(project(path = ":core:bundle", configuration = "bundledDir"))
}

tasks.named<Jar>("jar") {
    dependsOn(coreBundleUnpacked)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(coreBundleUnpacked) {
        exclude("META-INF/MANIFEST.MF")
    }
}

val pocAutocheck = providers.gradleProperty("numenPocAutocheck")
    .orElse(providers.systemProperty("numen.poc.autocheck"))
    .map { it == "true" }
    .orElse(false)

tasks.withType<RunMinecraftTask>()
    .matching { it.name.startsWith("runServer") }
    .configureEach {
        args("nogui")
        if (pocAutocheck.get()) {
            extraJvmArgs.add("-Dnumen.poc.autocheck=true")
        }
    }
