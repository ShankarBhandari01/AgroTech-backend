plugins {
    // Applied per-module below, not here: only `app` produces a Spring Boot jar, and applying the
    // boot plugin to a library module makes it build one too.
    id("org.springframework.boot") version "4.1.1" apply false
    id("io.spring.dependency-management") version "1.1.7"
    kotlin("jvm") version "2.4.20" apply false
    kotlin("plugin.spring") version "2.4.20" apply false
    kotlin("plugin.serialization") version "2.4.20" apply false
}

allprojects {
    group = "com.farmerxential.agri"
    version = "1.2.0"

    // Boot 3.3.2's BOM is imported into every configuration below, so anything it pins wins over
    // what a dependency asks for — including the Kotlin plugin's own internal tooling. Both
    // overrides below exist for that reason, and both come out when the Boot version catches up.
    //
    // kotlin: the BOM says 1.9.24. Left alone it hands the plugin a 1.9 kotlin-build-tools-impl,
    // which fails on a class that moved, before a line is compiled.
    extra["kotlin.version"] = "2.4.20"
    // byte-buddy: the BOM says 1.14.18 and MockK asks for 1.18.2, so MockK was being silently
    // downgraded four minor versions below what it was built against. It survives that on a Java
    // 21 test JVM and does not on a 25 one, where every mocked suspend function fails to match
    // its own signature — so this is pinned to what MockK actually asks for rather than left to
    // be discovered again by whoever next moves the toolchain.
    extra["byte-buddy.version"] = "1.18.2"

    repositories {
        mavenCentral()
    }
}

subprojects {
    apply(plugin = "org.jetbrains.kotlin.jvm")
    apply(plugin = "org.jetbrains.kotlin.plugin.spring")
    apply(plugin = "org.jetbrains.kotlin.plugin.serialization")
    apply(plugin = "io.spring.dependency-management")

    // Every module resolves versions from the same Boot BOM, so a dependency cannot drift between
    // them. The boot plugin itself stays off — see the plugins block above.
    the<io.spring.gradle.dependencymanagement.dsl.DependencyManagementExtension>().apply {
        imports {
            mavenBom(org.springframework.boot.gradle.plugin.SpringBootPlugin.BOM_COORDINATES)
        }
    }

    extensions.configure<JavaPluginExtension> {
        toolchain { languageVersion.set(JavaLanguageVersion.of(21)) }
    }

    dependencies {
        // Spring Boot WebFlux & Coroutines
        "implementation"("org.springframework.boot:spring-boot-starter-webflux")
        // Boot 4 split WebClient out of the webflux starter into its own module.
        "implementation"("org.springframework.boot:spring-boot-starter-webclient")
        "implementation"("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")
        "implementation"("org.jetbrains.kotlinx:kotlinx-coroutines-reactor:1.8.1")
        "implementation"("io.projectreactor.kotlin:reactor-kotlin-extensions")

        // AOP (RbacSecurityAspect, TraceAspect)
        "implementation"("org.springframework.boot:spring-boot-starter-aspectj")
        // JavaMail, for the SMTP notification channel (Hostinger Business Email). Blocking by nature —
        // SmtpEmailChannel keeps it off the event loop with Dispatchers.IO.
        "implementation"("org.springframework.boot:spring-boot-starter-mail")

        // Security & JWT — jjwt mints tokens (JwtTokenProvider); Spring's own OAuth2 Resource Server
        // support (NimbusReactiveJwtDecoder) validates and decodes them on the way in, rather than a
        // hand-rolled ServerAuthenticationConverter re-implementing what Spring Security already does.
        "implementation"("org.springframework.boot:spring-boot-starter-security")
        "implementation"("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
        "implementation"("io.jsonwebtoken:jjwt-api:0.12.6")
        "runtimeOnly"("io.jsonwebtoken:jjwt-impl:0.12.6")
        "runtimeOnly"("io.jsonwebtoken:jjwt-jackson:0.12.6")

        // Jakarta Bean Validation (@Valid on @RequestBody, @field:NotBlank/@field:Email/etc. on DTOs)
        "implementation"("org.springframework.boot:spring-boot-starter-validation")

        // Reactive R2DBC PostgreSQL
        "implementation"("org.springframework.boot:spring-boot-starter-data-r2dbc")
        // implementation (not runtimeOnly): jsonb columns need io.r2dbc.postgresql.codec.Json at compile time
        // for the custom R2dbcCustomConversions in R2dbcCustomConversionsConfig.kt
        "implementation"("org.postgresql:r2dbc-postgresql")
        "runtimeOnly"("org.postgresql:postgresql")

        // Flyway (uses the JDBC driver above; R2DBC has no migration story of its own)
        "implementation"("org.flywaydb:flyway-core")
        "implementation"("org.flywaydb:flyway-database-postgresql")

        // Redisson for Reactive Redis & Queues
        "implementation"("org.springframework.boot:spring-boot-starter-cache")
        "implementation"("org.redisson:redisson-spring-boot-starter:4.6.1")


        // Resilience4j Circuit Breaker
        "implementation"("io.github.resilience4j:resilience4j-spring-boot3:2.2.0")
        "implementation"("io.github.resilience4j:resilience4j-kotlin:2.2.0")

        // JSON Serialization & Logging
        // Boot 4 ships Jackson 3 (tools.jackson) and no longer auto-configures a Jackson 2
        // ObjectMapper. 49 files here are on com.fasterxml.jackson, and this module brings the
        // Jackson 2 autoconfiguration back — the Jackson 3 rewrite is its own piece of work.
        "implementation"("org.springframework.boot:spring-boot-jackson2")
        "implementation"("com.fasterxml.jackson.module:jackson-module-kotlin")
        // ...and the Jackson 3 Kotlin module for the HTTP codecs, which are Jackson 3 under Boot 4
        // whatever the injected ObjectMapper is. Without it every request body that maps to a Kotlin
        // data class fails to deserialize: "no Creators, like default constructor, exist".
        "implementation"("tools.jackson.module:jackson-module-kotlin")
        "implementation"("org.jetbrains.kotlin:kotlin-reflect")
        "implementation"(
            "net.logstash.logback:logstash-logback-encoder:8.0"
        )

        // EXIF/GPS metadata extraction for uploaded farm photos (drives server-side location verification).
        "implementation"("com.drewnoakes:metadata-extractor:2.19.0")

        // OpenAPI / Swagger documentation support for API Contract Interfaces
        "implementation"("org.springdoc:springdoc-openapi-starter-webflux-ui:2.6.0")

        // Testing
        "testImplementation"("org.springframework.boot:spring-boot-starter-test") {
            exclude(group = "org.mockito", module = "mockito-core")
        }
        "testImplementation"("org.springframework.security:spring-security-test")
        "testImplementation"("io.projectreactor:reactor-test")
        "testImplementation"("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
        "testImplementation"("io.mockk:mockk:1.14.11")
        // Gradle 9 no longer puts the JUnit Platform launcher on the test runtime classpath by
        // itself — 8.x did, and warned it would stop. Without it the test JVM starts and finds no
        // platform to run. Version comes from the Boot BOM.
        "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
        // The migration tests drive Flyway over JDBC against a real Postgres (see
        // MigrationTestSupport). The driver is runtimeOnly for the application, which does its own
        // work over R2DBC, so tests need it on their compile classpath explicitly.
        "testImplementation"("org.postgresql:postgresql")

        // dev tools

        //netty-resolver-dns-native-macos
        "runtimeOnly"("io.netty:netty-resolver-dns-native-macos:4.1.115.Final:osx-aarch_64")


        // Monitoring
        "implementation"("org.springframework.boot:spring-boot-starter-actuator")
        "implementation"("io.micrometer:micrometer-registry-prometheus")

        // Distributed tracing
        "implementation"("io.micrometer:micrometer-tracing-bridge-otel")
        "implementation"("io.opentelemetry:opentelemetry-exporter-otlp")

        // OpenTelemetry tracing
        "implementation"("io.micrometer:micrometer-tracing-bridge-otel")
        "implementation"("io.opentelemetry:opentelemetry-exporter-otlp")
    }

    tasks.withType<Test> {
        useJUnitPlatform {
            // Benchmarks assert wall-clock time, so they fail on a loaded machine rather than on a
            // regression — four false reds in one working session, every one of them passing again
            // in isolation. A suite that goes red for reasons unrelated to the change teaches
            // people to ignore red, which costs more than the regression it might catch.
            //
            // Run them deliberately:  :app:test -Pbenchmarks
            if (!project.hasProperty("benchmarks")) excludeTags("benchmark")
        }
    }

    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
        compilerOptions {
            freeCompilerArgs.addAll("-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi")
        }
    }
}
