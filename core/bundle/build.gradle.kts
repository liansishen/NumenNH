import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import java.io.File
import java.util.zip.ZipFile
import org.gradle.api.DefaultTask
import org.gradle.api.attributes.Category
import org.gradle.api.attributes.Usage
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.DuplicatesStrategy
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.gradle.jvm.tasks.Jar

plugins {
    `java-library`
    id("com.gradleup.shadow")
}

group = "com.liansishen.numen"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.add("-parameters")
}

repositories {
    mavenCentral()
}

dependencies {
    api(project(":core:store"))
    api(project(":core:db"))
    api(project(":core:db-sqlite"))
    api(project(":core:records"))
    api(project(":core:social"))
    api(project(":core:lua"))
    api(project(":core:ai"))
    api(project(":core:script"))
    api(project(":core:agent"))
    api(project(":core:mcp"))
    api(project(":core:permission"))
    api(project(":core:ui"))

    // Only used to compile the SLF4J -> Log4j2 bridge; provided by MC 1.7.10 at runtime.
    compileOnly("org.apache.logging.log4j:log4j-api:2.0-beta9")
}

tasks.named<Jar>("jar") {
    enabled = false
}

val shadowJar = tasks.named<ShadowJar>("shadowJar") {
    archiveBaseName.set("numen-core-bundle")
    archiveClassifier.set("all")
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    mergeServiceFiles()

    relocate("com.google.gson", "com.liansishen.numen.shaded.gson")
    relocate("org.commonmark", "com.liansishen.numen.shaded.commonmark")
    relocate("org.slf4j", "com.liansishen.numen.shaded.slf4j")

    // Exclude signatures, module descriptors, and colliding META-INF license files (redistributed via META-INF/third-party/).
    exclude("META-INF/*.SF")
    exclude("META-INF/*.DSA")
    exclude("META-INF/*.RSA")
    exclude("META-INF/LICENSE", "META-INF/LICENSE.txt", "META-INF/NOTICE", "META-INF/NOTICE.txt")
    exclude("module-info.class")
    exclude("META-INF/versions/*/module-info.class")
}

abstract class UnpackBundleTask : DefaultTask() {
    @get:InputFile
    abstract val archiveFile: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun unpack() {
        val targetRoot = outputDir.get().asFile.canonicalFile
        if (targetRoot.exists()) {
            targetRoot.deleteRecursively()
        }
        targetRoot.mkdirs()

        ZipFile(archiveFile.get().asFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory || entry.name.equals("META-INF/MANIFEST.MF", ignoreCase = true)) {
                    continue
                }
                val outFile = File(targetRoot, entry.name).canonicalFile
                if (!outFile.toPath().startsWith(targetRoot.toPath())) {
                    throw SecurityException("Zip entry escapes target directory: ${entry.name}")
                }
                outFile.parentFile?.mkdirs()
                zip.getInputStream(entry).use { input ->
                    outFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }
        }
    }
}

val unpackBundle = tasks.register<UnpackBundleTask>("unpackBundle") {
    archiveFile.set(shadowJar.flatMap { it.archiveFile })
    outputDir.set(layout.buildDirectory.dir("unpacked"))
}

val bundledJar = configurations.create("bundledJar") {
    isCanBeConsumed = true
    isCanBeResolved = false
    attributes {
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
    }
}

val bundledDir = configurations.create("bundledDir") {
    isCanBeConsumed = true
    isCanBeResolved = false
    attributes {
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(Usage.USAGE_ATTRIBUTE, objects.named("numen-unpacked-bundle"))
    }
}

artifacts {
    add(bundledJar.name, shadowJar.flatMap { it.archiveFile }) {
        builtBy(shadowJar)
    }
    add(bundledDir.name, unpackBundle.flatMap { it.outputDir }) {
        builtBy(unpackBundle)
    }
}
