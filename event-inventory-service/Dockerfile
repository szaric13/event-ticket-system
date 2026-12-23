# syntax=docker/dockerfile:1
# Build from the repository root: docker build -f event-inventory-service/Dockerfile .

FROM maven:3.10.2-eclipse-temurin-27-alpine AS build
WORKDIR /src
# Every module's POM is needed for Maven to resolve the reactor, but only this module's sources are.
COPY pom.xml ./
COPY event-inventory-service/pom.xml event-inventory-service/
COPY booking-service/pom.xml booking-service/
COPY notification-service/pom.xml notification-service/
COPY event-inventory-service/src event-inventory-service/src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -ntp -pl event-inventory-service package -Dmaven.test.skip=true
# Split the jar so that dependencies form a layer that rarely changes.
RUN java -Djarmode=tools -jar event-inventory-service/target/event-inventory-service-*.jar extract --layers --launcher --destination /extracted

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
# The base image lags behind Alpine's security fixes.
RUN apk upgrade --no-cache && addgroup -S app && adduser -S app -G app
COPY --from=build /extracted/dependencies/ ./
COPY --from=build /extracted/spring-boot-loader/ ./
COPY --from=build /extracted/snapshot-dependencies/ ./
COPY --from=build /extracted/application/ ./
USER app
EXPOSE 8083
# Size the heap from the container's memory limit, and exit on OOM so the orchestrator restarts the task.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
