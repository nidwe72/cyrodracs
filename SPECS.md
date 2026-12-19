# Specifications moved

The development specifications no longer live in this repo. Since 2026-12-10
they are in the sibling repo **cyrodracs_docs**
(https://github.com/nidwe72/cyrodracs_docs), with their full git history:

    ../cyrodracs_docs/docs/specs/<file>.md

The application's specs (`lenses.md`, `domainEntities.md`) moved on to the
sibling repo **photracs_docs** in repo split F3 (2026-12-19):

    ../photracs_docs/docs/specs/<file>.md

Code comments cite them as `<file>.md <ID>` or by bare ID, e.g.
`gridElement.md G7.8` or `CF3.4.3`. The ID is a heading in that file
(`### G7.8 …`); in the built docs it is the anchor `specs/gridElement.html#G7.8`.
Each ID prefix belongs to one spec:

| Spec file | Prefix | Topic |
|---|---|---|
| specifications.md | – | Master index and roadmap |
| appConfig.md | – | AppConfig tree model, type system, persistence |
| dataForms.md | – | DataForm elements, field types, form rendering |
| dataBinding.md | – | Entity binding, EntityProvider, EntityRenderer, filters |
| domainEntities.md | D | Camera domain model (in photracs_docs) |
| viewIntegration.md | V | ViewTree navigation, ViewNode types |
| frontendStyling.md | S | Theme, panel styling, table consistency |
| expressions.md | E | Expression system, FilterInjectable |
| gridElement.md | G | GRID element, EditorStack, context bindings |
| filteredEntitySelect.md | F | Filtered ENTITY_SELECT |
| graphql.md | – | GraphQL, JavaSchemaGenerator |
| components.md | C | Table component (trina_grid) |
| columnFilters.md | CF | Column filters and sort |
| entityTableUnification.md | U | Future: ENTITY_LIST/GRID unification |
| lenses.md | L | Lenses (in photracs_docs) |

`../cyrodracs_docs/build.sh check` verifies that every spec reference in this
repo's code points to an existing section (one index over both docs sites,
so a file name or prefix never says which site holds the spec). History of these files before the
move: `git log -- <file>.md` here, or `history/backend-commit-map.txt` in the
docs repo for the matching new commit hashes.
