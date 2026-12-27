## ADDED Requirements

### Requirement: Une révision de source n'est attachée qu'à un snapshot publié

La révision de l'état de synchronisation DOIT (MUST) être, après toute synchronisation réussie, celle du snapshot `ACTIVE`. Une
synchronisation qui ne publie rien NE DOIT PAS (MUST NOT) enregistrer une révision demandée qui en diffère, et son reçu DOIT
dire que cette révision n'a pas été attachée.

#### Scenario: Révision différente sans source modifiée
- **GIVEN** un projet publié avec la révision `A`, dont aucune source n'a changé
- **WHEN** `sync --revision B` ou `sync_project` avec la révision `B` est appelé
- **THEN** le reçu porte `published=false` et `unattachedRevision=B`
- **AND** `sync-status` rend la révision `A`, et l'`ACTIVE` est inchangé

#### Scenario: Première révision donnée à un projet publié sans révision
- **GIVEN** un projet publié sans révision, dont aucune source n'a changé
- **WHEN** `sync --revision B` est appelé
- **THEN** le reçu porte `published=false` et `unattachedRevision=B`, et `sync-status` ne rend aucune révision connue

#### Scenario: Même révision
- **GIVEN** un projet publié avec la révision `A`, dont aucune source n'a changé
- **WHEN** `sync --revision A` est appelé
- **THEN** le reçu porte `published=false` et aucune révision non attachée

#### Scenario: Révision différente avec une source modifiée
- **GIVEN** un projet publié avec la révision `A`, dont une source a changé
- **WHEN** `sync --revision B` est appelé
- **THEN** un snapshot est publié avec la révision `B`, `sync-status` rend `B` et le reçu ne porte aucune révision non attachée

#### Scenario: Publication forcée
- **GIVEN** un projet publié avec la révision `A`, dont aucune source n'a changé
- **WHEN** `sync --force --revision B` ou `POST /api/v1/projects/{projectId}/sync` avec la révision `B` est appelé
- **THEN** un snapshot est publié avec la révision `B`, et l'état porte `B`

#### Scenario: Base dont l'état est déjà en écart
- **GIVEN** une base écrite par une version antérieure, dont l'état porte `B` et l'`ACTIVE` porte `A`, sans source modifiée
- **WHEN** `sync --revision B` est appelé
- **THEN** l'état porte `A` et le reçu porte `unattachedRevision=B`
