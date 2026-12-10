# Master Specification Index

Overview of all specification documents and their implementation status.

## Specification Documents

| Document | Topic | Status |
|---|---|---|
| `appConfig.md` | AppConfig tree model, type system, persistence | Done |
| `dataForms.md` | DataForm elements, field types, form rendering | Done |
| `dataBinding.md` | Entity binding, EntityProvider, EntityRenderer, filters | Done |
| `domainEntities.md` | Camera domain model (Producer, LensMount, Camera) | Done |
| `viewIntegration.md` | ViewTree navigation, ViewNode types, view data endpoint | Done |
| `frontendStyling.md` | Theme, panel styling, table consistency | Done |
| `expressions.md` | Expression system, FilterInjectable, type resolver | Done |
| `gridElement.md` | GRID element, EditorStack, AddAction, context bindings, pending children | Done |
| `filteredEntitySelect.md` | Filtered ENTITY_SELECT via FilterInjectable, reloadOnChangeOf, mandatory, save validation | Done |
| `graphql.md` | GraphQL migration — code-first with JavaSchemaGenerator, partial data loading | Done |
| `components.md` | Table component refactor — per-column widths, sticky header, two-row header (label+sort / filter), server-side sort; adopted `trina_grid` | Done |
| `columnFilters.md` | User-driven column filters and sort for ENTITY_LIST and GRID tables, User entity, advanced filter editor, SavedFilter | v1 Done (incl. CF3.4.3–CF3.4.6, CF3.6); v2/v3 Pending |
| `entityTableUnification.md` | Future refactor — unify ENTITY_LIST and GRID under a single GRID abstraction | Future |

## Pending Items

### Recently shipped (2026-04-28 – 2026-05-03)

- **CF3.4.3 – CF3.4.6** (`columnFilters.md`): picker / ENUM-dropdown
  candidate restriction by distinct row values, pending-row augmentation
  in create-new mode, admin opt-out `restrictByVisibleRows`.
- **CF2.5** (`columnFilters.md`): client-side sort of pending rows.
- **CF3.6** (`columnFilters.md`): dot-path autoproposal for
  `TableColumn.key` / `GridTableColumn.key`.
- **G1.6.8 / G1.6.9 / G7.8** (`gridElement.md`): embedded-GRID
  hug-content sizing, row-count badge, pending-row dot-path resolution.

### ⚠️ High priority: UI test automation (Playwright) + token-lean verification

- **🔜 Playwright end-to-end tests** (added to the roadmap 2026-12-10,
  high priority, not yet specified). Today a "does the app still work"
  check after an implementation step is done by hand or ad hoc (e.g.
  2026-12-10: release web build + headless Chrome screenshots driven by
  a throwaway CDP script). Goal: a committed, repeatable E2E suite
  against the real backend + Flutter web frontend.
- **🔜 Discuss: how to test after implementation steps with few AI
  tokens.** Verification by an AI assistant should not mean reading
  screenshots and logs on every step. Points to discuss before the spec:
  - One command (e.g. `./e2e.sh` / `npm test`) that builds, starts
    backend + frontend against the **test DB**, runs the suite, stops
    everything and prints only a short pass/fail summary.
  - Screenshots, traces and logs only on failure, written to files —
    read only when something is red.
  - Assertions on data/text (row counts like "503 total", cell values)
    instead of visual comparison by the assistant.
  - Layering: backend JUnit (106 tests) + GraphQL smoke checks via
    `curl` are cheapest; Playwright only for UI flows that need it.
  - Which suite runs when: a fast smoke set after every step, the full
    set before commits / on request.
  - Capturing the launch recipe as a project skill so it is not
    rediscovered each session.
- **Open technical question:** Flutter web renders to a canvas, so
  Playwright cannot find widgets via the DOM by default. Options:
  enable Flutter semantics (`SemanticsBinding.instance.ensureSemantics()`
  / `Semantics(identifier: …)` as stable test IDs), coordinate-based
  clicks (fragile), or Flutter's own `integration_test` for widget-level
  flows. To be decided in the spec.
- Ordering relative to the Lenses feature: to be decided with the user.

### Next feature: Lenses (Objektive)

- **🔜 Lens domain + bulk import** (not yet specified). Add lenses to
  the domain model and import an existing list of **~8,000 lenses from
  ~300 producers** (added to the roadmap 2026-12-10). Open questions
  for the spec:
  - Entity shape: `CameraLens` (name, producer, lens mount(s), focal
    length / range, max aperture, release year, …) — which attributes
    does the source list actually carry?
  - Producer matching: ~300 source producers vs. the handful in
    `CameraProducer` today — match by name, create missing ones,
    handle spelling variants / aliases.
  - Mount matching: link lenses to `CameraLensMount` (one or many per
    lens; adapters out of scope?).
  - Import mechanism: one-off import (CSV / JSON → SQL or a Java
    importer) vs. a repeatable importer that can be re-run on an
    updated list (idempotency, natural keys).
  - Scale: first real data volume in the app — check ENTITY_LIST
    paging, column-filter / picker performance (CF3.4.x DISTINCT
    queries), and indexes on SQLite.
  - AppConfig: ViewNode, DataForm, EntityProvider/Renderer for lenses;
    possibly a lenses GRID on the producer and mount editors.

### Small open items (no new spec needed)

- **`*NodeId` SDL exclusion → duplicate AppConfig child rows**
  (`appConfig.md`, *Maintenance* section). Every save in the admin
  detail panel adds a new single-cardinality child instead of updating
  the existing one. Preferred fix: option 1 (per-class whitelist in
  `JavaSchemaGenerator` exposing the `*NodeId` fields), followed by a
  one-off cleanup of the accumulated duplicate child rows.

- **`filteredEntitySelect.md` F7.1 example out of date.** The camera-form
  tree example still shows the producer element as `producer` with
  `entityProviderRef: "allCameraProducers"` / `entityRendererRef:
  "producerCaption"` and `reloadOnChangeOf: ["producer"]`. The real
  config uses element `cameraProducer` (binding `producer`, provider
  `cameraProducers`, renderer `cameraProducerName`, mandatory) and
  `reloadOnChangeOf: ["cameraProducer"]` — see `CameraFormSeederTest`.
  Update the example (and F7.2 wording) to match.

### Other open tracks

- **CF7 — Advanced Filter Editor v2** (`columnFilters.md`) — next larger feature: Nested AND/OR editor in
  EditorStack frame, session-only named filters, LITERAL + PARENT_ENTITY bindings.
  v1 (CF1–CF6) is shipped; see `columnFilters.md` "v1 implementation notes" for
  intentional v1 simplifications carried into v2 (picker concurrency, EditorStack-
  preserved filter state for GRID, admin autoproposals, wildcard escaping).
- **CF8 — SavedFilter v3** (`columnFilters.md`): Per-user persisted filters with
  dropdown selector and CURRENT_USER binding.
- **Entity Table Unification** (`entityTableUnification.md`): Aspirational refactor,
  not scheduled. Column-filter work must remain surface-agnostic so unification can
  land without rework.
- **Editor Tabs**: Concurrent editing of related entities in sibling tabs.
  Horizontal/breadth pattern complementing the vertical EditorStack. Not yet specified.
- **AppConfig Reload Mechanism**: Today the frontend loads the AppConfig tree
  once per session; admin-published config changes are only picked up on a
  browser reload. This affects anything derived from the config — notably
  the column-filter metadata cache (`columnFilters.md` CF3.1). A future
  mechanism is needed, combining (a) a time-interval reload baseline and
  (b) a fine-grained invalidation signal (e.g. a backend-issued
  `configVersion` stamp on responses that the frontend compares against its
  cached version and reloads on change). Scope, cadence, and scope-of-
  invalidation (whole tree vs. sub-tree) to be specified. Not yet
  scheduled.
- **Selectable GRID**: Today GRID is a table embedded in a DataForm editor
  for displaying related entities (e.g. a producer's lens-mount
  assignments). A future extension lets a DataForm **field** bind to a
  GRID as its picker source — clicking a row selects that row's entity as
  the field's value. This provides a columnar alternative to
  `ENTITY_SELECT` for use cases where a dropdown is insufficient
  (e.g. choosing a specific `CameraLensMount2CameraProducer` with
  visibility of multiple attributes). **`ENTITY_SELECT` itself is
  unchanged by this track** — it remains the dropdown option. Admin picks
  which form-element type to use per field at config time.
  - **Rendering choices to specify:** inline vs. overlay placement;
    single- vs. multi-select in table mode; how the GRID's selected
    row(s) write back to the field binding; how an existing value
    initializes the GRID's selection state.
  - **Existing dependent-source behavior preserved:** when the source
    field of a dependent picker is unset, the GRID is not displayed at
    all — matches today's dependent `ENTITY_SELECT` UX.
  - **Column filtering inside the selectable GRID** works via
    `columnFilters.md` CF1 without protocol change: user filters AND
    with the GRID's existing base filter (static + `FilterInjectable`),
    which CF5.1 already handles.
  - **Entity-ref column pickers inside a selectable GRID** are
    handled uniformly by CF3.4.3 (DISTINCT-from-current-rows, shipped
    2026-04-28) — the algorithm already covers static
    filters, FilterInjectable-built filters, and mixed cases via
    one query. No further extension specific to selectable GRIDs is
    needed.
  - **Host widget:** `TrinaGrid` (per `components.md` C1, shipped
    2026-04-28) is the natural renderer. Column filter UI from CF1
    applies directly via the same `buildTrinaColumn` adapter.
  - **Relationship to `entityTableUnification.md`:** compatible and
    reinforcing. If unification lands first, the selectable GRID
    capability applies uniformly to both ENTITY_LIST-style and
    form-embedded tables (they'd be the same underlying primitive).
  - Cross-refs: `filteredEntitySelect.md` (the untouched ENTITY_SELECT
    dropdown track), `gridElement.md` (current GRID spec extended by
    this track), `columnFilters.md` CF3.4.1, `components.md` C1,
    `entityTableUnification.md`. Not yet scheduled.

## Architectural Direction

- **GraphQL**: Full migration from REST to GraphQL using a custom `JavaSchemaGenerator`
  (~180 lines) that generates the GraphQL SDL at startup from Java classes via reflection.
  Served by Spring for GraphQL with `@QueryMapping`/`@MutationMapping` controllers.
  Pure Java — no Kotlin, no external schema library. See `graphql.md` for full specification.

## Tooling

- **Spec Toolkit (Future)**: The project spans multiple directories (`cyrodracs` backend,
  `cyrodracs_frontend`, `cyrodracs_db`). Currently there is no mechanism to make cross-project
  structure discoverable at specification time — e.g., an AI assistant working on backend specs
  may not know that the frontend project exists one level up. A lightweight spec toolkit or
  project manifest should be introduced to declare the project topology, so that specification
  and implementation work can reliably span all subprojects without manual hints. Not yet
  specified.
