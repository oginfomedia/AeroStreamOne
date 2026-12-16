# One Dockerfile for every backend service: docker compose passes SERVICE=<folder name>.
FROM maven:3.9-eclipse-temurin-17 AS build
ARG SERVICE
WORKDIR /src

# common-lib is a shared dependency of most services - build/install it first
# so this layer is cached and reused by every service build.
COPY common-lib ./common-lib
RUN --mount=type=cache,target=/root/.m2 mvn -q -B -f common-lib/pom.xml install -DskipTests

COPY ${SERVICE} ./${SERVICE}
# Newer pg_dump adds psql-only restrict/unrestrict meta-commands that Flyway cannot run.
# Stripped here (image only) so the git-tracked migration and its checksum stay untouched.
RUN find ${SERVICE}/src -name 'V*.sql' -exec sed -i -E '/^[\\](un)?restrict /d' {} +
# common-lib is installed again in this same step: the layer above can be served from the
# layer cache while the /root/.m2 cache mount has been emptied (builder prune / cache GC),
# which would leave common-lib missing here ("Could not find artifact common-lib").
RUN --mount=type=cache,target=/root/.m2 mvn -q -B -f common-lib/pom.xml install -DskipTests \
    && mvn -q -B -f ${SERVICE}/pom.xml package -DskipTests \
    && cp ${SERVICE}/target/*.jar /app.jar

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
COPY --from=build /app.jar app.jar
# Lightweight JVM settings for microservices running in constrained environments (VPS or 8GB laptop):
# - SerialGC: cuts GC memory overhead & eliminates multi-thread GC contention (stops 100% CPU lockups)
# - TieredStopAtLevel=1: cuts JIT compiler memory & startup CPU spike
# - Xss256k: reduces thread stack size from default 1MB (saves ~75% thread memory)
# - Xmx180m / MaxMetaspace: prevents heap/metaspace ballooning (each service stays under ~220MB RSS)
ENV JAVA_TOOL_OPTIONS="-Xms32m -Xmx180m -Xss256k -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:MaxMetaspaceSize=96m"
ENTRYPOINT ["java", "-jar", "app.jar"]
