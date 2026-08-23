# Build Application with Gradle 8.14.5 & JDK 21
# The Gradle distribution comes from the image, not `./gradlew` — this repo ships
# gradle/wrapper/ but no wrapper script, so the wrapper can't be invoked here.
# Keep this version in sync with gradle/wrapper/gradle-wrapper.properties.
FROM gradle:8.14.5-jdk21-alpine AS builder
WORKDIR /app

# Build config first, so the dependency layer only re-resolves when deps actually change.
# Every module's build file, not just the root's — settings.gradle.kts includes three projects and
# Gradle cannot configure the build without them.
COPY build.gradle.kts settings.gradle.kts ./
COPY contracts/build.gradle.kts contracts/
COPY platform/build.gradle.kts platform/
COPY app/build.gradle.kts app/
RUN gradle dependencies --no-daemon || true

# Copy source code — one tree per module
COPY contracts contracts
COPY platform platform
COPY app app

# The commit is passed in, not read: there is no .git directory in the build context (.dockerignore
# excludes it), so buildInfo cannot discover the SHA on its own. Defaults to "unknown" for local
# builds; CI passes --build-arg GIT_SHA=${{ github.sha }}.
ARG GIT_SHA=unknown

# Build production executable JAR. Tests run in CI, not here — a broken test should fail
# the pipeline without also making every image build pay for the test run.
# :app is the only module that produces a boot jar; the other two are libraries.
RUN gradle :app:bootJar --no-daemon -x test -Pgit.sha="$GIT_SHA"

#  Lightweight Runtime Container
FROM eclipse-temurin:21-jre-alpine AS runner
WORKDIR /app

# Create non-root system user
RUN addgroup -S agri && adduser -S agri -G agri

# STORAGE_BASE_PATH (/data/uploads in prod) is a named volume mount point. Docker only copies
# ownership into a volume from a directory that already exists in the image — without this the
# mount point is created as root:root and the non-root app cannot mkdir its staging/ subdirectory,
# so every upload fails with AccessDeniedException: /data/uploads/staging.
RUN mkdir -p /data/uploads && chown -R agri:agri /data/uploads

USER agri:agri

# Glob, not the versioned filename — bumping `version` in build.gradle.kts shouldn't break the build.
# Only `:app:bootJar` runs above, so app/build/libs holds exactly one jar.
COPY --from=builder /app/app/build/libs/*.jar app.jar

EXPOSE 8080

ENV JAVA_OPTS="-XX:+UseG1GC -XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError"

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
