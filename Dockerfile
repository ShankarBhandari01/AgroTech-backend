# Build with the Gradle the repo pins, on JDK 21.
#
# The distribution comes from `./gradlew`, not from the base image. A `gradle:x.y` base meant the
# version here and the one in gradle/wrapper/gradle-wrapper.properties had to be kept in step by
# hand, and they drifted: the image built on 8.8 while the wrapper moved to 9.7.1.
FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /app

# The wrapper and the build logic first, so the Gradle distribution download — the slow part —
# is cached in its own layer and only redone when the pinned version changes.
COPY gradlew ./
COPY gradle gradle
RUN ./gradlew --version --no-daemon

# Sources in one copy rather than a list of modules. The list was the bug: it named contracts,
# platform and app, and went stale the moment the build grew features/*, migrations and buildSrc,
# so the build context was missing most of the project. `COPY .` cannot fall out of date, and
# .dockerignore is what keeps build output, .git and secrets out.
COPY . .

# The commit is passed in, not read: there is no .git directory in the build context (.dockerignore
# excludes it), so buildInfo cannot discover the SHA on its own. Defaults to "unknown" for local
# builds; CI passes --build-arg GIT_SHA=${{ github.sha }}.
ARG GIT_SHA=unknown

# Build the production executable JAR. Tests run in CI, not here — a broken test should fail the
# pipeline without also making every image build pay for the test run.
# :app is the only module that produces a boot jar; every other module is a library.
RUN ./gradlew :app:bootJar --no-daemon -x test -Pgit.sha="$GIT_SHA"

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
