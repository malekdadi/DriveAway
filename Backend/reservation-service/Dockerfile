# syntax=docker/dockerfile:1
# Stage 1: Build Spring Boot executable JAR (with shared BuildKit Maven cache)
FROM maven:3.9.9-eclipse-temurin-17-alpine AS build
WORKDIR /app

COPY pom.xml .
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B package -DskipTests

# Stage 2: Lightweight Java 17 runtime
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
RUN apk add --no-cache curl
COPY --from=build /app/target/*.jar app.jar

EXPOSE 8082
HEALTHCHECK --interval=15s --timeout=5s --start-period=40s --retries=8 \
  CMD curl -fsS http://localhost:8082/actuator/health | grep -q UP || exit 1

ENTRYPOINT ["java", "-jar", "app.jar"]