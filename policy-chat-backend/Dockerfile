FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY gradlew build.gradle.kts settings.gradle.kts ./
COPY gradle gradle
COPY src src
# 테스트는 Docker가 필요하므로 이미지 빌드에서 실행하지 않는다
RUN --mount=type=cache,target=/root/.gradle sh gradlew bootJar --no-daemon

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/build/libs/*.jar app.jar
RUN mkdir -p /data/files && chown 1000 /data/files
USER 1000
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
