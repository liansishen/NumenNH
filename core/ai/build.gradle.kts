plugins {
    `java-library`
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

sourceSets {
    val main by getting
    val snapshotTool by creating {
        compileClasspath += main.output + main.compileClasspath
        runtimeClasspath += main.output + main.runtimeClasspath
    }
    val test by getting {
        compileClasspath += snapshotTool.output
        runtimeClasspath += snapshotTool.output
    }
}

dependencies {
    api("com.google.code.gson:gson:2.10.1")
    api("org.slf4j:slf4j-api:2.0.9")
    api(project(":core:store"))

    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}
