# Tâches : lire les changements OpenSpec archivés comme historique

## 1. Cadrage, avant tout code

- [x] 1.1 Relire `openspec-provider-reading` et `provider-ingestion-budget` et relever toute exigence qui dit que l'archive n'est pas lue — vérification : liste écrite dans `design.md` ; un MODIFIED ajouté aux specs de ce changement si une exigence le dit
- [x] 1.2 Relire les réponses du mainteneur (modèle, budget, date, archive mal formée, version) — vérification : `design.md`, D4, D5 et Questions ouvertes
- [x] 1.3 Relever chaque appelant de `findSnapshotContent` et le classer (vue non archivée, lecture filtrée, publication) — vérification : table écrite dans `design.md`, D5
- [x] 1.4 Mesurer la synchronisation de ce dépôt avant le changement (durée, sources) — vérification : chiffres datés dans `design.md`

## 2. Provider

- [x] 2.1 Écrire la fixture OpenSpec avec archive et les tests du provider (archive lue, deltas archivés non publiés, archive illisible) — exigence : `historical-change-reading` › Un changement archivé est publié comme historique ; vérification : tests à écrire dans `morpheus-provider-openspec`, rouges avant 2.2
- [x] 2.2 Faire lister et lire les racines archivées, rapporter `ARCHIVES` lue, retirer le message de report — vérification : 2.1 passe ; `ProviderAntiLockInTest` vert
- [ ] 2.3 Reporter la vue « Activité ou décision » dans `docs/developer/OPENSPEC_PROVIDER.md` — vérification : diagramme rendu

## 3. Modèle et stores

- [x] 3.1 Écrire le test de parité des stores sur un snapshot avec changements archivés, datés ou non — vérification : test à écrire, rouge avant 3.3
- [x] 3.2 Déclarer le niveau de schéma publié par 1.2.4 dans l'historique des schémas publiés, avec sa base et ses formes de lignes — vérification : gates de `released-schema-upgrade` verts avant toute migration nouvelle
- [x] 3.3 Porter `ChangeSourceFiling` dans le domaine, `store-memory` et `store-sqlite` (migration nouvelle) — vérification : 3.1 passe ; gates de `sqlite-schema-history` verts ; constructeurs de `ChangeProposal` listés par une recherche, tests compris
- [x] 3.4 Écrire le guide UPGRADE de 1.2.5 et monter la version produit selon `.claude/rules/governance.md` — vérification : gates de `schema-upgrade-guidance` verts ; `bash .claude/skills/live-numbers/numbers.sh`

## 4. Surfaces et qualité

- [x] 4.1 Écrire les tests du filtre par surface, de la forme publique et de l'exclusion par défaut des contraintes, décisions, tâches et critères — exigence : `historical-change-reading` › Une lecture de changements ne rend l'historique que sur demande ; vérification : tests à écrire, rouges avant 4.2
- [x] 4.2 Écrire la vue non archivée (D5) et y faire passer les appelants relevés en 1.3 ; ajouter le filtre à la CLI, à `list_changes` et à la route HTTP ; mettre à jour manifeste et OpenAPI — vérification : 4.1 passe ; gates de convergence verts
- [x] 4.3 Écrire puis faire passer les tests « rapport qualité » et « transition sur un historique » — exigence : `historical-change-reading` › Un changement historique ne compte pas comme travail en cours ; vérification : tests à écrire dans `morpheus-application`
- [x] 4.4 Créer la page durable, y reporter les vues dessinées, mettre à jour arc42 §5.4 et `docs/user/CLI.md` — vérification : `RepositoryDocumentationCoherenceTest` vert
- [x] 4.5 Mesurer les trois espaces de travail réels, archives comprises, et porter la borne d'évidence à 12 Mio avec son corpus de qualification — exigence : `provider-ingestion-budget` › The default evidence budget is qualified on measured corpora ; vérification : relevé du 2026-12-26 dans `design.md`, D8 ; `OpenSpecEvidenceBudgetQualificationTest` et `RepositorySpecificationCorpusFitsTheDefaultBudgetTest` verts
- [x] 4.6 Synchroniser le plus gros des trois avec le jar construit et une base jetable — vérification : durée et tas consignés dans `docs/developer/specifications/provider-ingestion-budget.md` ; faite sur une copie dont le schéma déclare `derives: spec-driven`, que l'original ne déclare pas

## 5. Vérification d'ensemble

- [x] 5.1 Lancer `openspec validate read-archived-openspec-changes-as-history --strict` — vérification : aucun avertissement
- [x] 5.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque exigence a sa preuve
- [ ] 5.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes
- [x] 5.4 Lancer `archgate check` — vérification : verdict consigné (2026-12-26, clone LF de `0ccb04171` : 40 règles, 40 réussies, aucun avertissement)
- [ ] 5.5 Lancer `scripts/validate.cmd m21` avec la version courante (Windows) — vérification : relevé lu
- [ ] 5.6 Lancer `bash scripts/validate-m21.sh` avec la version courante (Linux) — vérification : exécuté dans un clone LF placé dans WSL, retiré ensuite ; relevé lu
- [x] 5.7 Synchroniser ce dépôt dans une base jetable avec le jar construit, puis lister sans filtre et avec `--archived` — vérification : décomptes, durée et écart avec 1.4 consignés dans la page durable

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
