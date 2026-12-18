# cyrodracs backend

Java 17, Spring Boot 4, JPA/Hibernate on SQLite, GraphQL via a custom
code-first `JavaSchemaGenerator`, Janino for DB-stored expressions.
Package root: `src/main/java/sciens/cyrodracs/`.

- **Specs are not in this repo.** They live in `../cyrodracs_docs/docs/specs/`
  (see `SPECS.md`). A comment like `gridElement.md G7.8` or `CF3.4.3` means
  the heading with that ID in that spec file.
- Tests: `./mvnw test` (on a temporary copy of `../photracs_tests_ui/snapshot/photracs.db`). Run: `./dev-app.sh start|status|stop`
  (backend 8090 from a jar copy, web app 8383).
- DB paths: `src/{main,test}/resources/application.properties` and the
  bootstrap DB in `../cyrodracs_db/`; dev DB and the UI-test snapshot both get every DB change.
- After changing spec-relevant behaviour, update the spec in `cyrodracs_docs`
  and run `../cyrodracs_docs/build.sh check`; it also lists guide pages
  whose code changed — update those too (`../cyrodracs_docs/CLAUDE.md`, "Done rule").

Workspace overview: `../CLAUDE.md`.
