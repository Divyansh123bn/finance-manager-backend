# syntax=docker/dockerfile:1

# ---- build stage: Maven wrapper + JDK 21 (matches <java.version> in pom.xml) ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/main/ src/main/
# Tests run in CI (./mvnw clean test); skipping them here also skips resolving test dependencies.
RUN chmod +x mvnw && ./mvnw -B -q -Dmaven.test.skip=true package && cp target/*.jar /workspace/app.jar

# ---- runtime stage: JRE only, non-root user ----
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S -G app -h /app app
WORKDIR /app
COPY --from=build --chown=app:app /workspace/app.jar /app/app.jar
USER app

# The production profile (application-prod.properties) requires MONGODB_URI, JWT_SECRET and CORS_ALLOWED_ORIGINS
# at start-up; nothing secret is baked into the image. Render injects PORT; 10000 is Render's default.
ENV SPRING_PROFILES_ACTIVE=prod \
    PORT=10000 \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+UseSerialGC -Xss512k"
EXPOSE 10000

# Exec form: java is PID 1 and receives SIGTERM, so Spring's graceful shutdown runs on redeploys and restarts.
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
