FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /workspace
COPY . .
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -Dmaven.test.skip=true package

FROM eclipse-temurin:25-jre
WORKDIR /app
ARG SERVICE
COPY --from=build /workspace/${SERVICE}/target/${SERVICE}-*.jar app.jar
USER 10001
HEALTHCHECK --interval=5s --timeout=4s --start-period=60s --retries=6 \
    CMD bash -ec 'exec 3<>/dev/tcp/127.0.0.1/$SERVER_PORT; \
        printf "GET /actuator/health HTTP/1.0\r\nHost: localhost\r\n\r\n" >&3; \
        read -r protocol status rest <&3; test "$status" = 200'
ENTRYPOINT ["java", "-jar", "app.jar"]
