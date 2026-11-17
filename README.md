# Personal Movie Database

A personal app for tracking watched and want-to-watch movies and series.
Angular frontend, Spring Boot backend, Postgres in Docker. See `docs/plan.md`.

## Prerequisites
JDK 21+, Node 20+ with npm, Docker.

## Configuration
1. Copy `.env.example` to `.env` (database settings for docker compose) and to `backend/.env` (backend: same Postgres values plus the hashes below). Fill in the values. Never commit them.
2. Create BCrypt password hashes (one for normal, one for full access; they must differ):
   `java -jar backend/target/backend-0.0.1-SNAPSHOT.jar hash-password`
   and paste them into `backend/.env` as `APP_PASSWORD_HASH_NORMAL` / `APP_PASSWORD_HASH_FULL`.
   The file is read as a properties file, so paste the hash as printed.
3. Optionally set `TMDB_API_KEY`.

## Run
```
docker compose up -d                      # Postgres (named volume pmdb-pgdata)
cd backend && ./mvnw spring-boot:run      # Windows: mvnw.cmd spring-boot:run
cd frontend && npm install && npm start   # http://localhost:4200, /api proxied to the backend
```
Tests: `./mvnw test` in `backend/` (needs Docker), `npm test -- --watch=false` in `frontend/`.

Never run `docker compose down -v`: it deletes the database volume.
