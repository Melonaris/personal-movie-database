# Progress

Updated after **every** sub-task, in the same commit as the work. This file plus `git log` is all a new session needs to continue.

- `[ ]` not started · `[~]` started, not finished (see the notes) · `[x]` done and committed

## Current position
- **Next:** Step 1, sub-task 1.4
- **Model choice changes:** none

## Checklist

### Step 1: Scaffold (sonnet, medium)
- [x] 1.1 git init, .gitignore, README
- [x] 1.2 docker-compose, named volume, .env.example
- [x] 1.3 Spring Boot backend, application.yml, Flyway placeholder
- [ ] 1.4 hash-password command, password startup checks
- [ ] 1.5 Angular shell, routing, proxy
- [ ] 1.6 Testcontainers smoke test
- [ ] Step 1 done criteria verified

### Step 2: Fields foundation (opus, high)
- [ ] 2.1 V1__init.sql full schema + base field_definition rows
- [ ] 2.2 JPA entities
- [ ] 2.3 @EntryField, FieldType, FieldRegistry, startup check
- [ ] 2.4 FieldStateService
- [ ] 2.5 GET /api/fields
- [ ] 2.6 Frontend field service + "value or unknown" input
- [ ] 2.7 Tests
- [ ] Step 2 done criteria verified

### Step 3: Auth, hidden mode, entry CRUD, trash (fable, high)
- [ ] 3.1 Login, sessions, cookie, expiry, rate limit
- [ ] 3.2 SessionContext, filters, shared repository layer
- [ ] 3.3 Normal / full DTOs
- [ ] 3.4 Entry CRUD + list filters
- [ ] 3.5 Hidden tags and genres
- [ ] 3.6 Trash
- [ ] 3.7 Frontend: login, list, detail, edit form, icon, trash
- [ ] 3.8 Tests (whole leak checklist)
- [ ] Step 3 done criteria verified

### Step 4: TMDB and add flow (opus, high)
- [ ] 4.1 TmdbClient + TmdbMapper
- [ ] 4.2 similar / search / preview endpoints
- [ ] 4.3 tmdb-diff + take over values
- [ ] 4.4 Frontend add stepper
- [ ] 4.5 Frontend comparison screen
- [ ] 4.6 Tests
- [ ] Step 4 done criteria verified

### Step 5: Watch tracking (sonnet, medium)
- [ ] 5.1 Watch events + lastWatched
- [ ] 5.2 Watchthroughs
- [ ] 5.3 Automatic status change
- [ ] 5.4 Frontend
- [ ] 5.5 Tests
- [ ] Step 5 done criteria verified

### Step 6: Dynamic search (fable, high)
- [ ] 6.1 FilterNode + validation
- [ ] 6.2 SpecificationBuilder
- [ ] 6.3 Search endpoint
- [ ] 6.4 Frontend query builder
- [ ] 6.5 Tests
- [ ] Step 6 done criteria verified

### Step 7: Tasks (opus, medium)
- [ ] 7.1 TaskService
- [ ] 7.2 Task endpoints
- [ ] 7.3 Frontend inbox + quick-fill
- [ ] 7.4 V2 rating demo migration
- [ ] 7.5 Tests
- [ ] Step 7 done criteria verified

### Step 8: Backup and export (sonnet, medium)
- [ ] 8.1 Backup / restore scripts
- [ ] 8.2 Export
- [ ] 8.3 Import
- [ ] 8.4 Frontend
- [ ] 8.5 Tests
- [ ] Step 8 done criteria verified

### Step 9: Polish (sonnet, medium)
- [ ] 9.1 Saved searches
- [ ] 9.2 Error format
- [ ] 9.3 Manual end-to-end check
- [ ] 9.4 Final ports and hosting (ask the user first)
- [ ] Step 9 done criteria verified

## Notes
Newest first. One entry per session or interruption: what was done, what is half-finished and where, decisions made that aren't in plan.md, and anything the next session must know.

_(none yet)_
