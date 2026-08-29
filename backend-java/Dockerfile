# Dependencies first: they change far less often than the source, so a code-only
# edit reuses this layer instead of re-resolving the whole tree.
FROM maven:3.9-eclipse-temurin-25 AS deps
WORKDIR /src
COPY backend-java/pom.xml ./
COPY backend-java/buildingblocks/contracts/pom.xml buildingblocks/contracts/
COPY backend-java/buildingblocks/outbox/pom.xml buildingblocks/outbox/
COPY backend-java/modules/catalog/pom.xml modules/catalog/
COPY backend-java/modules/attempt/pom.xml modules/attempt/
COPY backend-java/modules/scoring/pom.xml modules/scoring/
COPY backend-java/modules/report/pom.xml modules/report/
COPY backend-java/modules/admin/pom.xml modules/admin/
COPY backend-java/api/pom.xml api/
RUN mvn -B -q dependency:go-offline -DskipTests

FROM deps AS build
COPY backend-java/ ./
RUN mvn -B -q package -DskipTests

FROM eclipse-temurin:25-jre AS runtime
WORKDIR /app
# The OpenTelemetry agent ships with the image but stays off: instrumentation is
# opt-in, and a deployment with no collector should not pay for it.
ADD https://github.com/open-telemetry/opentelemetry-java-instrumentation/releases/latest/download/opentelemetry-javaagent.jar /app/opentelemetry-javaagent.jar
ENV OTEL_JAVAAGENT_ENABLED=false \
    OTEL_SERVICE_NAME=ielts-api
COPY --from=build /src/api/target/ielts-api-*.jar /app/ielts-api.jar
RUN useradd --system --uid 10001 ielts && chown -R ielts /app
USER ielts
EXPOSE 8080
ENTRYPOINT ["java", "-javaagent:/app/opentelemetry-javaagent.jar", "-jar", "/app/ielts-api.jar"]
