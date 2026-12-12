FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

ARG JAR_FILE=target/kanban-server-0.1.0-SNAPSHOT.jar
COPY ${JAR_FILE} app.jar

RUN mkdir -p /app/storage /app/backups
EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
