# Stage 1: Build Spring Boot JAR
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /app
COPY . .
RUN chmod +x mvnw && ./mvnw clean package -DskipTests

# Stage 2: Lightweight Java 21 Runtime (Optimized for Render 512MB RAM)
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8087
ENTRYPOINT ["java", "-Xmx360m", "-Xms128m", "-jar", "app.jar"]
