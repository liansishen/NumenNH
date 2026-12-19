
pluginManagement {
    repositories {
        maven {
            // RetroFuturaGradle
            name = "GTNH Maven"
            url = uri("https://nexus.gtnewhorizons.com/repository/public/")
            mavenContent {
                includeGroup("com.gtnewhorizons")
                includeGroupByRegex("com\\.gtnewhorizons\\..+")
            }
        }
        gradlePluginPortal()
        mavenCentral()
        mavenLocal()
    }
}

plugins {
    id("com.gtnewhorizons.gtnhsettingsconvention") version("2.0.33")
}

include(
    ":core:store",
    ":core:db",
    ":core:db-sqlite",
    ":core:records",
    ":core:social",
    ":core:lua",
    ":core:ai",
    ":core:script",
    ":core:agent",
    ":core:mcp",
    ":core:permission",
    ":core:ui",
    ":core:bundle",
)
