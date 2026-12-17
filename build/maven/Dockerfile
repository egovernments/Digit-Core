# ──────────────── BUILD STAGE ────────────────
FROM maven:3.9-eclipse-temurin-17 AS build
ARG WORK_DIR
WORKDIR /app

# Copy project files
COPY ${WORK_DIR}/pom.xml ./pom.xml
COPY ${WORK_DIR}/src ./src

# Build the project
RUN mvn -B -f /app/pom.xml package -DskipTests

# ─────────────── RUNTIME STAGE ───────────────
# Java4Shell (CVE-2026-114938): distroless java17 (JDK 17.0.18) is unpatched; use Temurin 17 JRE floating on the minor line (auto-patches on rebuild, currently >= 17.0.21.1), keep non-root
FROM eclipse-temurin:17-jre

WORKDIR /opt/egov

# Copy artifact from the build stage
COPY --from=build /app/target/*.jar ./application.jar

# Preserve the distroless nonroot uid (65532) dropped by the fuller Temurin base
USER 65532:65532

ENTRYPOINT ["java", "-jar", "application.jar"]
