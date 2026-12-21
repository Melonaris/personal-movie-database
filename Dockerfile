# One image: the Spring Boot backend, serving the built Angular app from the same origin.
# Build context is the repository root:  docker build -t pmdb-app .   (docker compose does this for the `app` service)
# The demo image is the target runtime-demo:  docker build --target runtime-demo -t pmdb-app-demo .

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
# the changelog page's data (ChangelogService): CHANGELOG.md, plus CHANGELOG.full.md for full sessions only
COPY CHANGELOG.md CHANGELOG.full.md src/main/resources/changelog/
RUN ./mvnw -B -q -DskipTests package && cp target/backend-0.0.1-SNAPSHOT.jar /app.jar
# No demo in the real jar (docs/architecture.md → "Demo build"): the build fails on any entry whose path contains "demo",
# ignoring case, and lists them. The first check proves the listing is the real jar's (an empty listing passes nothing).
# The changelog files must be in it too (the changelog page). Nor may any file of ours name the demo's passwords or its
# login page: the real app has no login of its own.
RUN jar tf /app.jar > /tmp/jar-entries \
	&& grep -qx 'BOOT-INF/classes/com/pmdb/BackendApplication.class' /tmp/jar-entries \
	&& grep -qx 'BOOT-INF/classes/changelog/CHANGELOG.md' /tmp/jar-entries \
	&& grep -qx 'BOOT-INF/classes/changelog/CHANGELOG.full.md' /tmp/jar-entries \
	&& if grep -i demo /tmp/jar-entries; then echo "The real jar has demo entries (listed above)." >&2; exit 1; fi \
	&& mkdir /tmp/jar && cd /tmp/jar && jar xf /app.jar BOOT-INF/classes \
	&& test -f BOOT-INF/classes/com/pmdb/BackendApplication.class \
	&& if grep -rlE 'demo-(normal|full)|/dev/login' BOOT-INF/classes; then \
		echo "The real jar has the demo's login (files listed above)." >&2; exit 1; fi

# Demo stages (docs/architecture.md → "Demo build"): built only for the target runtime-demo (BuildKit builds only the
# stages a target needs). They come before runtime, so the last stage, and with it a plain `docker build .`, stays the
# real image; the real stages above never compile or copy anything of the demo.

# D1. The demo's Angular builds: the architecture check, the demo build and the full demo build, and the build check of
#     the demo pair (`npm run check:build:demo`, i.e. check-build.mjs --demo)
FROM node:24.21.0-alpine AS frontend-demo
WORKDIR /frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN node scripts/check-architecture.mjs && npm run check:build:demo

# D2. The demo backend: the Maven profile demo adds the demo sources and resources; the demo builds take the places of
#     the normal and the full build on the classpath
FROM eclipse-temurin:21.0.9_10-jdk AS backend-demo
WORKDIR /backend
COPY backend/.mvn .mvn
COPY backend/mvnw backend/pom.xml ./
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw && ./mvnw -B -q -Pdemo dependency:go-offline
COPY backend/src src
COPY --from=frontend-demo /frontend/dist/frontend-demo/browser/ src/main/resources/frontend/normal/
COPY --from=frontend-demo /frontend/dist/frontend-full-demo/browser/ src/main/resources/frontend/full/
COPY CHANGELOG.md CHANGELOG.full.md src/main/resources/changelog/
RUN ./mvnw -B -q -Pdemo -DskipTests package && cp target/backend-0.0.1-SNAPSHOT.jar /app.jar

# D3. The demo runtime, like runtime below (its configuration comes from compose's env_file as well)
FROM eclipse-temurin:21.0.9_10-jre AS runtime-demo
RUN useradd --system --no-create-home --shell /usr/sbin/nologin pmdb
USER pmdb
WORKDIR /app
COPY --from=backend-demo /app.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

# 3. Runtime: JRE only, not root. No secrets in the image: the configuration comes from the environment (compose env_file).
FROM eclipse-temurin:21.0.9_10-jre AS runtime
# links the ghcr.io package to its repository
LABEL org.opencontainers.image.source="https://github.com/Melonaris/personal-movie-database"
RUN useradd --system --no-create-home --shell /usr/sbin/nologin pmdb
USER pmdb
WORKDIR /app
COPY --from=backend /app.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
