# storeops/core — multi-stage build (pilot single-VM, ADR-7)
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# кэш зависимостей: сначала pom
COPY core/pom.xml ./pom.xml
RUN --mount=type=cache,target=/root/.m2 mvn -B -q dependency:go-offline

COPY core/src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -DskipTests package

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN addgroup -S storeops && adduser -S storeops -G storeops \
    && mkdir -p /app/data/photos && chown -R storeops:storeops /app/data

COPY --from=build /build/target/core-*.jar ./core.jar

USER storeops

ENV JAVA_OPTS="-XX:MaxRAMPercentage=70 -XX:+UseG1GC"
ENV PHOTOS_DIR=/app/data/photos

EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=3s --start-period=60s \
  CMD wget -qO- http://127.0.0.1:8080/actuator/health | grep -q '"status":"UP"' || exit 1

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar core.jar"]
