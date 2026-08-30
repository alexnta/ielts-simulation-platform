# Dependencies first: they change far less often than the source, so a code-only
# edit reuses this layer instead of re-resolving the whole tree.
#
# Every module's pom is listed by hand because the classic builder cannot copy a
# glob across directories. Adding a module means adding a line here; forgetting
# breaks the build with "Child module ... does not exist".
FROM maven:3.9-eclipse-temurin-25 AS deps
WORKDIR /src
COPY backend/pom.xml ./
COPY backend/buildingblocks/contracts/pom.xml buildingblocks/contracts/
COPY backend/buildingblocks/outbox/pom.xml buildingblocks/outbox/
COPY backend/buildingblocks/security/pom.xml buildingblocks/security/
COPY backend/modules/catalog/pom.xml modules/catalog/
COPY backend/modules/attempt/pom.xml modules/attempt/
COPY backend/modules/scoring/pom.xml modules/scoring/
COPY backend/modules/report/pom.xml modules/report/
COPY backend/modules/admin/pom.xml modules/admin/
COPY backend/modules/candidate/pom.xml modules/candidate/
COPY backend/modules/classroom/pom.xml modules/classroom/
COPY backend/api/pom.xml api/
RUN mvn -B -q dependency:go-offline -DskipTests

FROM deps AS build
COPY backend/ ./
RUN mvn -B -q package -DskipTests

FROM eclipse-temurin:25-jre AS runtime
WORKDIR /app
# The OpenTelemetry agent ships with the image but stays off: instrumentation is
# opt-in, and a deployment with no collector should not pay for it.
#
# Pinned, not `latest`: the agent is loaded with -javaagent into every process
# this image runs, so an unpinned URL means two builds of the same commit can
# behave differently and a bad agent release lands in production without a
# commit to point at. Bump this deliberately.
ARG OTEL_AGENT_VERSION=2.31.1
ADD https://github.com/open-telemetry/opentelemetry-java-instrumentation/releases/download/v${OTEL_AGENT_VERSION}/opentelemetry-javaagent.jar /app/opentelemetry-javaagent.jar
ENV OTEL_JAVAAGENT_ENABLED=false \
    OTEL_SERVICE_NAME=ielts-api
COPY --from=build /src/api/target/ielts-api-*.jar /app/ielts-api.jar
RUN useradd --system --uid 10001 ielts && chown -R ielts /app
USER ielts
EXPOSE 8080
ENTRYPOINT ["java", "-javaagent:/app/opentelemetry-javaagent.jar", "-jar", "/app/ielts-api.jar"]
