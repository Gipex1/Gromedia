# ---------- Этап сборки ----------
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app

# Сначала копируем только pom.xml, чтобы кэшировать зависимости
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

# Затем исходники и сборка
COPY src ./src
RUN mvn -B -q clean package -DskipTests

# ---------- Этап запуска ----------
FROM eclipse-temurin:17-jre
WORKDIR /app

# Не запускать от root
RUN groupadd -r app && useradd -r -g app app

COPY --from=build /app/target/*.jar app.jar

# Каталоги под файлы (можно вынести в volume)
RUN mkdir -p /app/uploads /app/temp && chown -R app:app /app
USER app

EXPOSE 8080

ENTRYPOINT ["java", "-Xms256m", "-Xmx1024m", "-jar", "/app/app.jar"]