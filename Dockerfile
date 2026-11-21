# One image: the Spring Boot backend, serving the built Angular app from the same origin.
# Build context is the repository root:  docker build -t pmdb-app .   (docker compose does this for the `app` service)

# 1. Angular build: the architecture check (incl. "nothing names a .full file"), the normal and the full build, and the
#    build check (no full-mode trace in the normal build)
FROM node:24.21.0-alpine AS frontend
WORKDIR /frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN node scripts/check-architecture.mjs && npm run check:build

# 2. Backend build, with both Angular builds on the classpath (WebConfig serves the one of the request's session)
FROM eclipse-temurin:21.0.9_10-jdk AS backend
WORKDIR /backend
COPY backend/.mvn .mvn
COPY backend/mvnw backend/pom.xml ./
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw && ./mvnw -B -q dependency:go-offline
COPY backend/src src
COPY --from=frontend /frontend/dist/frontend/browser/ src/main/resources/frontend/normal/
COPY --from=frontend /frontend/dist/frontend-full/browser/ src/main/resources/frontend/full/
RUN ./mvnw -B -q -DskipTests package && cp target/backend-0.0.1-SNAPSHOT.jar /app.jar

# 3. Runtime: JRE only, not root. No secrets in the image: the configuration comes from the environment (compose env_file).
FROM eclipse-temurin:21.0.9_10-jre AS runtime
RUN useradd --system --no-create-home --shell /usr/sbin/nologin pmdb
USER pmdb
WORKDIR /app
COPY --from=backend /app.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
