# ---- Этап 1: сборка jar (Maven + JDK 21) ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN mvn -B -q -DskipTests package

# ---- Этап 2: лёгкий образ для запуска ----
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
# не запускаем приложение от root
RUN addgroup -S app && adduser -S app -G app
COPY --from=build /app/target/*.jar app.jar
USER app
EXPOSE 8080
# 384 МБ кучи: на бесплатном Render всего 512 МБ ОЗУ на контейнер. SerialGC экономит память.
# Порт берётся из переменной PORT (её задаёт Render) — см. application.yml.
ENTRYPOINT ["java", "-Xmx384m", "-XX:+UseSerialGC", "-jar", "app.jar"]
