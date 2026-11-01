FROM eclipse-temurin:17-jdk AS build

WORKDIR /workspace
COPY gradlew ./
COPY gradle/wrapper/ gradle/wrapper/
COPY backend/ backend/
RUN chmod +x gradlew && ./gradlew --no-daemon -p backend bootJar

FROM eclipse-temurin:17-jre

WORKDIR /app
COPY --from=build /workspace/backend/build/libs/backend-0.1.0.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
