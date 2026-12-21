# 백엔드 운영 이미지 (W-9.1). 빌드는 JDK, 실행은 JRE 로 나눠 이미지를 줄인다.
# 테스트는 CI 단계에서 따로 돌리므로 여기서는 bootJar 만 만든다.
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY gradlew settings.gradle* build.gradle* ./
COPY gradle gradle
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon -q dependencies > /dev/null || true
COPY src src
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon -q bootJar -x test \
    && cp "$(ls build/libs/*.jar | grep -v plain)" /app.jar

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd -r -u 1001 app
COPY --from=build /app.jar app.jar
USER app
EXPOSE 8080
# 서버 메모리 4GB 에 DB · 웹과 함께 돌리므로 힙을 제한한다
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=45", "-jar", "app.jar"]
