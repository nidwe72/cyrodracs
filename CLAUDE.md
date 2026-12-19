# cyrodracs backend

Java 17, Spring Boot 4, JPA/Hibernate on SQLite, GraphQL via a custom
code-first `JavaSchemaGenerator`, Janino for DB-stored expressions.

Two Maven projects (separation phase S4c1):
- the repo root is the **framework**, a plain library jar; package root
  `src/main/java/sciens/cyrodracs/`; only unit tests (no Spring, no database);
- `photracs/` is the **application** (camera and lens catalogue), a standalone
  Maven project on the installed framework jar: app code (`photracs/src/main/java/photracs/`),
  its settings, its A migration scripts, the framework's Spring tests (they
  run on photracs data) and the app tools (`photracs/tools/`: importer, lens
  sources, `config-diff.sh`, `apply-migrations.sh`, `ensure-framework.sh`,
  `backup.sh`).

- **Specs are not in this repo.** They live in `../cyrodracs_docs/docs/specs/`
  (see `SPECS.md`). A comment like `gridElement.md G7.8` or `CF3.4.3` means
  the heading with that ID in that spec file.
- Tests: `./mvnw test` at the root (framework unit tests), then
  `photracs/tools/ensure-framework.sh && (cd photracs && ../mvnw test)` (Spring
  tests on a temporary copy of `../photracs_tests_ui/snapshot/photracs.db`);
  framework checks: `tools/gate.sh fast` (small gate: verify, schema, library
  `flutter test`, docs); all checks: `../photracs/tools/gate.sh fast|full`. Run: `photracs/dev-app.sh start|status|stop`
  (backend 8090 from a jar copy, web app 8383).
- DB paths: `photracs/src/{main,test}/resources/application.properties` and the
  bootstrap DB in `../cyrodracs_db/`; dev DB and the UI-test snapshot both get every DB change
  (`photracs/tools/apply-migrations.sh <db>`).
- After changing spec-relevant behaviour, update the spec in `cyrodracs_docs`
  and run `../cyrodracs_docs/build.sh check`; it also lists guide pages
  whose code changed — update those too (`../cyrodracs_docs/CLAUDE.md`, "Done rule").

Workspace overview: `../CLAUDE.md`.
