FROM maven:3.9.6-amazoncorretto-17 AS build
ARG WORK_DIR
WORKDIR /app

# Copy project files
COPY ${WORK_DIR}/pom.xml ./pom.xml
COPY build/maven/start.sh ./start.sh
COPY ${WORK_DIR}/src ./src

# Build the project
RUN mvn -B -f /app/pom.xml package

# Runtime image – using a multi-arch base image
# Java4Shell (CVE-2026-114938): pin patched Corretto 17.0.21.1; keep start.sh so JAVA_OPTS/JAVA_ARGS still apply
FROM amazoncorretto:17.0.21-alpine@sha256:45f029c659c0205534dee537231ba394daaea0b14ecbad59b55af9135a2c5211

WORKDIR /opt/egov

# Copy artifacts from the build stage
COPY --from=build /app/target/*.jar /app/start.sh /opt/egov/

# Ensure the start script has correct line endings and is executable
RUN dos2unix /opt/egov/start.sh && chmod +x /opt/egov/start.sh

# Verify architecture inside the container
RUN uname -m

CMD ["/opt/egov/start.sh"]