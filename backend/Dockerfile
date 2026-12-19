# syntax=docker/dockerfile:1

# Build stage
FROM maven:3.9-eclipse-temurin-25 AS build

WORKDIR /workspace

# Cache dependencies separately from sources.
COPY pom.xml ./
RUN mvn -B -q dependency:go-offline

COPY src/ src/

RUN mvn -B -q -DskipTests package \
    && cp target/onlineclipboard-*.jar /workspace/app.jar


# Runtime stage
FROM eclipse-temurin:25-jre

RUN apt-get update \
    && apt-get upgrade -y --no-install-recommends \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*

RUN groupadd --system app && useradd --system --gid app --home-dir /app app

WORKDIR /app

COPY --from=build /workspace/app.jar /app/app.jar

USER app

EXPOSE 8080

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-XX:+UseSerialGC", "-jar", "app.jar"]
