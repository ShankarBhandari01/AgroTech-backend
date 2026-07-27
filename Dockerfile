# STAGE 1: Build Application with Gradle 8.8 & JDK 21
FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /app

# Copy Gradle wrappers and configuration
COPY gradle gradle
COPY build.gradle.kts settings.gradle.kts ./
COPY gradle/wrapper/gradle-wrapper.properties gradle/wrapper/

# Pre-fetch Gradle dependencies
RUN ./gradlew dependencies --no-daemon || true

# Copy source code
COPY src src

# Build production executable JAR
RUN ./gradlew bootJar --no-daemon -x test

# STAGE 2: Lightweight Runtime Container
FROM eclipse-temurin:21-jre-alpine AS runner
WORKDIR /app

# Create non-root system user
RUN addgroup -S agri && adduser -S agri -G agri
USER agri:agri

# Copy built JAR artifact from builder
COPY --from=builder /app/build/libs/agri-saas-kotlin-backend-0.0.1-SNAPSHOT.jar app.jar

EXPOSE 8080

ENV JAVA_OPTS="-XX:+UseG1GC -XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError"

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
