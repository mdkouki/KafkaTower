FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY . .
RUN mvn -B -q package -DskipTests

FROM eclipse-temurin:21-jre
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/*
RUN useradd -r -u 10001 app
WORKDIR /app
COPY --from=build /build/backend/kafkatower-app/target/kafkatower-backend-*.jar app.jar
EXPOSE 8089
USER app
ENTRYPOINT ["java", "-jar", "app.jar"]
