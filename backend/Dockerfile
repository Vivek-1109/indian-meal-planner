FROM maven:3.9-eclipse-temurin-21-alpine AS build
WORKDIR /app
COPY pom.xml .
RUN for i in 1 2 3; do mvn -B -Dmaven.artifact.threads=2 dependency:go-offline && break || sleep 15; done
COPY src ./src
RUN mvn -B package -DskipTests

FROM eclipse-temurin:21-jre-noble
WORKDIR /app
RUN groupadd -r app && useradd -r -g app -m app
USER app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]

