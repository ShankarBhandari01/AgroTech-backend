plugins {
    // Applied per-module below, not here: only `app` produces a Spring Boot jar, and applying the
    // boot plugin to a library module makes it build one too.
    id("org.springframework.boot") version "3.3.2" apply false
    kotlin("jvm") version "2.4.10" apply false
    kotlin("plugin.spring") version "2.4.10" apply false
    kotlin("plugin.serialization") version "2.4.10" apply false
}

allprojects {
    group = "com.farmerxential.agri"
    version = "1.2.0"

    repositories {
        mavenCentral()
    }
}

subprojects {
    apply(plugin = "org.jetbrains.kotlin.jvm")
    apply(plugin = "org.jetbrains.kotlin.plugin.spring")
    apply(plugin = "org.jetbrains.kotlin.plugin.serialization")

    extensions.configure<JavaPluginExtension> {
        toolchain { languageVersion.set(JavaLanguageVersion.of(21)) }
    }

    // The Boot 3.3.2 BOM sets kotlin.version=1.9.24, and the enforced platform below would hold the
    // whole Kotlin runtime there while the compiler emits 2.4 bytecode. That combination compiles
    // clean and then dies at runtime on NoClassDefFoundError for kotlin.coroutines.jvm.internal
    // .SpillingKt, which the 2.4 compiler references and the 1.9 stdlib does not carry.
    //
    // Scoped to the four Java resolvable configurations on purpose. Reaching every configuration —
    // which is what io.spring.dependency-management did, and why it had to go — also rewrites the
    // ones the Kotlin plugin keeps its own compiler classpath in, and that breaks the build outright.
    val kotlinVersion = "2.4.10"
    configurations.matching {
        it.name in setOf("compileClasspath", "runtimeClasspath", "testCompileClasspath", "testRuntimeClasspath")
    }.configureEach {
        resolutionStrategy.force(
            "org.jetbrains.kotlin:kotlin-stdlib:$kotlinVersion",
            "org.jetbrains.kotlin:kotlin-stdlib-common:$kotlinVersion",
            "org.jetbrains.kotlin:kotlin-stdlib-jdk7:$kotlinVersion",
            "org.jetbrains.kotlin:kotlin-stdlib-jdk8:$kotlinVersion",
            "org.jetbrains.kotlin:kotlin-reflect:$kotlinVersion",
        )
    }

    dependencies {
        // Every module resolves versions from the same Boot BOM, so a dependency cannot drift
        // between them. The boot plugin itself stays off — see the plugins block above.
        //
        // Gradle's native `platform()` rather than the io.spring.dependency-management plugin: that
        // plugin rewrites resolution on *every* configuration in the project, including the ones the
        // Kotlin plugin creates for its own compiler classpath. From Kotlin 2.2 on that drops
        // kotlin-compiler-embeddable out of the classpath-snapshot transform and the build dies with
        // NoClassDefFoundError: ClasspathEntrySnapshotter$Settings. A platform only applies to the
        // configuration it is declared on. testImplementation and the runtime classpaths all extend
        // implementation, so one declaration still covers every module's whole graph.
        //
        // enforcedPlatform, not platform: redisson-spring-boot-starter targets Spring Boot 4, so a
        // merely-constraining platform lets Gradle's newest-wins pull netty 4.2, reactor 3.8,
        // byte-buddy 1.18 and snakeyaml 2.6 in under a Boot 3.3.2 app. Forcing reproduces exactly
        // what the dependency-management plugin used to do, so the resolved graph is unchanged.
        // The one thing that must NOT be forced is Kotlin — see the resolutionStrategy above.
        "implementation"(enforcedPlatform(org.springframework.boot.gradle.plugin.SpringBootPlugin.BOM_COORDINATES))

        // Spring Boot WebFlux & Coroutines
        "implementation"("org.springframework.boot:spring-boot-starter-webflux")
        "implementation"("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")
        "implementation"("org.jetbrains.kotlinx:kotlinx-coroutines-reactor:1.8.1")
        "implementation"("io.projectreactor.kotlin:reactor-kotlin-extensions")

        // AOP (RbacSecurityAspect, TraceAspect)
        "implementation"("org.springframework.boot:spring-boot-starter-aop")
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
        "implementation"("com.fasterxml.jackson.module:jackson-module-kotlin")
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
        "testImplementation"("io.mockk:mockk:1.13.11")
        // The migration tests drive Flyway over JDBC against a real Postgres (see
        // MigrationTestSupport). The driver is runtimeOnly for the application, which does its own
        // work over R2DBC, so tests need it on their compile classpath explicitly.
        "testImplementation"("org.postgresql:postgresql")

        // dev tools

        // netty-resolver-dns-native-macos. Version deliberately omitted so the Boot BOM supplies it:
        // netty requires the native transport to match netty-common exactly, and the 4.1.115 that
        // used to be pinned here sat against a 4.1.111 netty-common. The enforced platform would
        // silently correct that anyway; taking the version out makes it stay correct on the next
        // Boot bump instead of drifting apart again.
        "runtimeOnly"("io.netty:netty-resolver-dns-native-macos::osx-aarch_64")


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
