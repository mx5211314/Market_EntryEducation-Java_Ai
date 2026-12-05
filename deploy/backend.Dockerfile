ARG MAVEN_IMAGE=maven:3.9-eclipse-temurin-21
ARG JRE_IMAGE=eclipse-temurin:21-jre-jammy
FROM ${MAVEN_IMAGE} AS build
WORKDIR /build
COPY smart-assistant/pom.xml ./pom.xml
RUN mvn -B -ntp dependency:go-offline
COPY smart-assistant/src ./src
RUN mvn -B -ntp -DskipTests package

FROM ${JRE_IMAGE}
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 10001 app && useradd --uid 10001 --gid app --create-home app
WORKDIR /app
COPY --from=build --chown=app:app /build/target/smart-assistant-*.jar /app/app.jar
RUN mkdir -p /app/uploads && chown app:app /app/uploads
USER app
ENV SPRING_PROFILES_ACTIVE=prod
EXPOSE 8081
HEALTHCHECK --interval=30s --start-period=90s --timeout=5s --retries=3 CMD curl -fsS http://localhost:8081/actuator/health/readiness || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-jar", "/app/app.jar"]
