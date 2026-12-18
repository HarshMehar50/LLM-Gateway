# Builds and runs the gateway. Settings and keys come from the environment at run time, never from the image.

FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src src
# Maven's downloads are kept between builds, so only the first build fetches them.
RUN --mount=type=cache,target=/root/.m2 mvn -B --no-transfer-progress package -DskipTests \
    && java -Djarmode=tools -jar "$(ls target/*.jar | grep -v plain)" extract --layers --launcher --destination /app

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S gateway && adduser -S gateway -G gateway
WORKDIR /app
# Layers that change least go first.
COPY --from=build /app/dependencies/ ./
COPY --from=build /app/spring-boot-loader/ ./
COPY --from=build /app/snapshot-dependencies/ ./
COPY --from=build /app/application/ ./
USER gateway
EXPOSE 8088
HEALTHCHECK --interval=10s --timeout=3s --start-period=40s --retries=3 \
    CMD wget -qO- http://localhost:8088/actuator/health > /dev/null || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "org.springframework.boot.loader.launch.JarLauncher"]
