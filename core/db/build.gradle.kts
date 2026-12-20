plugins {
    `java-library`
    `java-test-fixtures`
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

    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")

    testFixturesApi(project(":core:db-sqlite"))
    testFixturesApi("com.h2database:h2:2.5.252")
    testFixturesApi(platform("org.junit:junit-bom:5.11.4"))
    testFixturesApi("org.junit.jupiter:junit-jupiter-api")
}

tasks.test {
    useJUnitPlatform()
}
