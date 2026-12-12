# --- Frontend ---
FROM node:24-alpine AS frontend
WORKDIR /app/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

# --- Backend (fat jar with the frontend on the classpath) ---
FROM eclipse-temurin:21-jdk AS backend
WORKDIR /app
COPY gradlew settings.gradle.kts gradle.properties ./
COPY gradle/ gradle/
COPY backend/build.gradle.kts backend/
RUN ./gradlew --no-daemon -PskipFrontend :backend:dependencies -q > /dev/null
COPY backend/src backend/src
COPY --from=frontend /app/frontend/dist backend/src/main/resources/static
RUN ./gradlew --no-daemon -PskipFrontend :backend:buildFatJar

# --- Runtime ---
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=backend /app/backend/build/libs/scoresheet-generator.jar app.jar
ENV PORT=8080
EXPOSE 8080
USER 1000
CMD ["java", "-jar", "app.jar"]
