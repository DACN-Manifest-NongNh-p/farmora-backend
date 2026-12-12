# Spring Boot API image. Keycloak has its own image: keycloak/Dockerfile.

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src src
RUN mvn -q -B package -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 10001 farmora
# Evidence files (APP_STORAGE_DIR); a named volume mounted here takes this owner when first created.
RUN mkdir -p /data/uploads && chown farmora /data/uploads
COPY --from=build /build/target/*.jar app.jar
USER farmora
EXPOSE 8082
# Configuration comes from environment variables (see .env.example); no .env file is copied in.
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
