import org.gradle.accessors.dm.LibrariesForLibs
import org.springframework.boot.gradle.plugin.SpringBootPlugin

plugins {
    kotlin("jvm")
    kotlin("plugin.spring")
    kotlin("plugin.serialization")
    id("io.spring.dependency-management")
}

// Precompiled script plugins get no type-safe `libs`; this is the supported way to reach it.
val libs = the<LibrariesForLibs>()

group = "com.farmerxential.agri"
version = "1.2.0"

// Boot's BOM pins both below what the plugins here were built against; unset, the downgrade is silent.
extra["kotlin.version"] = libs.versions.kotlin.get()
extra["byte-buddy.version"] = libs.versions.byteBuddy.get()

repositories { mavenCentral() }

// One BOM for every module, so a dependency cannot drift between them.
dependencyManagement {
    imports { mavenBom(SpringBootPlugin.BOM_COORDINATES) }
}

java {
    toolchain { languageVersion.set(JavaLanguageVersion.of(21)) }
}

dependencies {
    implementation(libs.spring.boot.starter.webflux)
    // Boot 4 split WebClient out of the webflux starter.
    implementation(libs.spring.boot.starter.webclient)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.reactor)
    implementation(libs.reactor.kotlin.extensions)

    // RbacSecurityAspect, TraceAspect. Named -aop before Boot 4.
    implementation(libs.spring.boot.starter.aspectj)

    // SmtpEmailChannel; blocking, kept off the event loop with Dispatchers.IO.
    implementation(libs.spring.boot.starter.mail)

    // jjwt mints tokens; Spring's resource server validates them on the way in.
    implementation(libs.spring.boot.starter.security)
    implementation(libs.spring.boot.starter.oauth2.resource.server)
    implementation(libs.jjwt.api)
    runtimeOnly(libs.jjwt.impl)
    runtimeOnly(libs.jjwt.jackson)

    implementation(libs.spring.boot.starter.validation)

    implementation(libs.spring.boot.starter.data.r2dbc)
    // implementation, not runtimeOnly: jsonb columns need io.r2dbc.postgresql.codec.Json at compile time.
    implementation(libs.r2dbc.postgresql)
    runtimeOnly(libs.postgresql)

    // Flyway runs over the JDBC driver above; R2DBC has no migration story. The starter, because
    // Boot 4 keeps the autoconfiguration in it — flyway-core alone never runs.
    implementation(libs.spring.boot.starter.flyway)
    implementation(libs.flyway.postgresql)

    implementation(libs.spring.boot.starter.cache)
    implementation(libs.redisson.spring.boot.starter)

    implementation(libs.resilience4j.spring.boot3)
    implementation(libs.resilience4j.kotlin)

    // Boot 4 defaults to Jackson 3; this restores the Jackson 2 autoconfiguration 49 files inject.
    implementation(libs.spring.boot.jackson2)
    implementation(libs.jackson2.module.kotlin)
    // The HTTP codecs are Jackson 3 regardless, and without this no Kotlin data class deserializes.
    implementation(libs.jackson3.module.kotlin)
    implementation(libs.kotlin.reflect)
    implementation(libs.logstash.logback.encoder)

    // EXIF/GPS off uploaded farm photos, for server-side location verification.
    implementation(libs.metadata.extractor)

    implementation(libs.springdoc.openapi.webflux.ui)

    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.micrometer.registry.prometheus)
    implementation(libs.micrometer.tracing.bridge.otel)
    implementation(libs.opentelemetry.exporter.otlp)

    runtimeOnly(variantOf(libs.netty.resolver.dns.native.macos) { classifier("osx-aarch_64") })

    testImplementation(libs.spring.boot.starter.test) {
        exclude(group = "org.mockito", module = "mockito-core")
    }
    testImplementation(libs.spring.security.test)
    testImplementation(libs.reactor.test)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    // Gradle 9 stopped putting the launcher on the test runtime classpath.
    testRuntimeOnly(libs.junit.platform.launcher)
    // Migration tests drive Flyway over JDBC; the app itself only needs this at runtime.
    testImplementation(libs.postgresql)
}

tasks.withType<Test> {
    useJUnitPlatform {
        // Benchmarks assert wall-clock time, so a loaded machine fails them. Run with -Pbenchmarks.
        if (!project.hasProperty("benchmarks")) excludeTags("benchmark")
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
    compilerOptions {
        freeCompilerArgs.addAll("-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi")
        // Springdoc reads @PathVariable/@RequestParam names from here; without it 86 paths
        // documented no parameters. The Boot plugin sets it, and only `app` applies that.
        javaParameters.set(true)
    }
}
