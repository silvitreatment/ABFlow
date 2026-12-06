FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY project/build.properties project/repositories project/
ENV JAVA_TOOL_OPTIONS="-Dsbt.override.build.repos=true -Dsbt.repository.config=/workspace/project/repositories"
RUN apt-get update && apt-get install -y --no-install-recommends curl ca-certificates \
    && rm -rf /var/lib/apt/lists/* \
    && sbt_version="$(cut -d= -f2 project/build.properties)" \
    && curl --fail --silent --show-error --location \
       "https://repo.maven.apache.org/maven2/org/scala-sbt/sbt-launch/${sbt_version}/sbt-launch-${sbt_version}.jar" \
       --output /opt/sbt-launch.jar
COPY build.sbt ./
RUN --mount=type=cache,target=/root/.cache/coursier \
    --mount=type=cache,target=/root/.sbt \
    java -jar /opt/sbt-launch.jar service/update
COPY db ./db
COPY service ./service
RUN --mount=type=cache,target=/root/.cache/coursier \
    --mount=type=cache,target=/root/.sbt \
    java -jar /opt/sbt-launch.jar dist

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /workspace/target/dist/ ./
USER 10001
EXPOSE 8080
ENTRYPOINT ["java", "-cp", "/app/*", "abflow.Main"]
