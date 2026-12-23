# cyrodracs backend

Java 17, Spring Boot 4, JPA/Hibernate on SQLite, GraphQL via a custom
code-first `JavaSchemaGenerator`, Janino for DB-stored expressions.

This repo is the **framework** only (since repo split phase E4), a Maven
reactor (since playground phase D2a): the parent `pom.xml`
(`sciens:cyrodracs-parent`, packaging `pom`, carries the one version) and
the module `framework/`, a plain library jar `sciens:cyrodracs`, package
root `framework/src/main/java/sciens/cyrodracs/`, only unit tests
(no Spring, no database), the V migration scripts and the shared migration
runner (`tools/apply-migrations.sh`); and the module `test-support/`
(`sciens:cyrodracs-test-support`, since playground phase D2b): `Workspace`,
the generic `TestDatabaseSession` and `FrameworkSwitchOnCheck` for an app's
tests (test scope); and the module `testkit/` (`sciens:cyrodracs-testkit`,
since playground phase D8a): the Playwright UI testkit for an app's browser
tests (package `cyrodracs.testkit`, own JUnit 5.12.2, Gson and Playwright
versions; released since 0.3.0, used by photracs_tests_ui and the demo's
browser tests `../cyrodracs_demo/ui-tests`). The **application** (camera and lens
catalogue) is the photracs repo, `../photracs`: a standalone Maven project on
the framework jar (a release from JitPack; locally the installed jar through
its private switch) with its app code, settings, A migration
scripts, its app tests and app-side guards (`photracs.guards`) and the
app tools (importer, lens sources, `config-diff.sh`, `apply-migrations.sh`,
`ensure-framework.sh`, `backup.sh`, `dev-app.sh`, the full gate).
The framework's **Spring tests** run in the demo app `../cyrodracs_demo`
(contact book, since playground phases D6–D7e, on a database built from
its dump `db/demo.sql`), its browser tests in `../cyrodracs_demo/ui-tests`;
its web app is `../cyrodracs_demo_frontend`.
History of the app before the split: `git log -- photracs/` here.

- **Specs are not in this repo.** They live in `../cyrodracs_docs/docs/specs/`
  (see `SPECS.md`); the application's (`lenses.md`, `domainEntities.md`) in
  `../photracs_docs/docs/specs/`. A comment like `gridElement.md G7.8` or
  `CF3.4.3` means the heading with that ID in that spec file.
- Tests: `./mvnw test` here (framework unit tests of every module); `./mvnw
  install` at the root puts the jar where the app finds it (`../photracs/tools/ensure-framework.sh` does it
  when needed). Spring tests: `../cyrodracs_demo/tools/ensure-framework.sh
  && (cd ../cyrodracs_demo && ./mvnw test)` (on a temporary database built
  from the demo's dump); photracs' app tests: `../photracs/tools/ensure-framework.sh
  && (cd ../photracs && ./mvnw test)` (on a temporary copy of
  `../photracs_tests_ui/snapshot/photracs.db`).
- Version: one framework version for this repo and `../cyrodracs_frontend`
  (root `pom.xml` and every module's `<parent><version>` = its `pubspec.yaml`); a release tags both `vX.Y.Z` and pushes
  the tags, JitPack builds the jar (`jitpack.yml`). How-to "Release a
  framework version" in `cyrodracs_docs` (`dev/howtos.md`). Tags only on the
  user's word.
- Framework checks: `tools/gate.sh fast` (small gate: verify, schema, library
  `flutter test`, the demo's tests, its dump ledger and release check, docs of the framework and the demo; `full` also the
  demo's browser tests `../cyrodracs_demo/ui-tests/run.sh`); all checks:
  `../photracs/tools/gate.sh fast|full` (runs this gate first, in the same
  mode, then photracs' part). The release check of an app is
  `tools/app-release-check.sh <backend> <frontend> [<ui tests>]` (both gates call it).
  Run: `../photracs/dev-app.sh start|status|stop` (backend 8090 from a jar
  copy, web app 8383); the demo: `../cyrodracs_demo/dev-app.sh
  start|status|stop|reset|dump` (backend 8091, web app 8384); the demo's
  browser tests use 8191/8292.
- V migration scripts: `framework/src/main/resources/db/migrations/`.
  photracs' DBs get them with `../photracs/tools/apply-migrations.sh <db>`;
  the demo's dump is updated with `../cyrodracs_demo/db/demo-db.sh build`
  then `dump` (the small gate notes a dump whose ledger lags behind a new
  V script, model v5 5.6; red only with an explicit `--strict`).
- DB paths: `../photracs/src/{main,test}/resources/application.properties`
  and the bootstrap DB in `../cyrodracs_db/`; dev DB and the UI-test snapshot
  both get every DB change (`../photracs/tools/apply-migrations.sh <db>`).
- After changing spec-relevant behaviour, update the spec in `cyrodracs_docs`
  and run `../cyrodracs_docs/build.sh check`; it also lists guide pages
  whose code changed — update those too (`../cyrodracs_docs/CLAUDE.md`, "Done rule").

Workspace overview: `../CLAUDE.md`.
