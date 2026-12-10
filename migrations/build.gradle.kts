// The schema: 55 Flyway migrations and nothing else. Its own module so a feature's database tests
// can reach it in test scope without depending on `app`, which would invert the module graph.
//
// Not agri.kotlin-conventions: that convention carries the whole Spring dependency stack, and a
// schema module needs none of it. Kotlin is here only for MigrationTestSupport in testFixtures.
plugins {
    id("org.jetbrains.kotlin.jvm")
    `java-library`
    `java-test-fixtures`
    id("io.spring.dependency-management")
}

group = "com.farmerxential.agri"
version = "1.2.0"

repositories { mavenCentral() }

// Same toolchain as every other module, or its variant is tagged JVM 25 and nothing can consume it.
java {
    toolchain { languageVersion.set(JavaLanguageVersion.of(21)) }
}

// Must precede the BOM import: it pins kotlin.version below the plugin's own, and the Kotlin
// daemon then dies on a mismatched kotlin-build-tools-impl. Same override as agri.kotlin-conventions.
extra["kotlin.version"] = libs.versions.kotlin.get()

// The same BOM the other modules use, so the fixtures' Flyway and driver versions cannot drift
// from the ones the application runs.
dependencyManagement {
    imports { mavenBom("org.springframework.boot:spring-boot-dependencies:${libs.versions.springBoot.get()}") }
}

// MigrationTestSupport applies these migrations to a copy of the production schema; anything that
// wants a real database in a test gets it from testFixtures(project(":migrations")).
dependencies {
    testFixturesApi(libs.flyway.core)
    testFixturesApi(libs.flyway.postgresql)
    testFixturesApi(libs.postgresql)
    testFixturesApi(libs.r2dbc.postgresql)
    testFixturesApi(libs.spring.r2dbc)
    testFixturesApi(libs.junit.jupiter.api)

    testImplementation(testFixtures(project(":migrations")))
    testImplementation(libs.spring.boot.starter.test) {
        exclude(group = "org.mockito", module = "mockito-core")
    }
    testImplementation(libs.kotlinx.coroutines.test)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.withType<Test> { useJUnitPlatform() }
