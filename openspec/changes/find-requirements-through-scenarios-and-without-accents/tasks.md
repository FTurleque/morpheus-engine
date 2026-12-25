# Tâches : trouver une exigence par ses scénarios et sans tenir compte des accents

## 1. Relevés préalables

- [ ] 1.1 Relever dans les migrations la colonne de `requirement_versions` que référence `snapshot_scenarios.requirement_id` et l'existence d'un index sur `(snapshot_id, requirement_id)` — vérification : fait écrit dans `design.md`, rubrique Persistance ; si l'index manque, le signaler au mainteneur avant le groupe 3
- [ ] 1.2 Rejouer le budget M19 de la page profonde et consigner la mesure de départ — exigence : `requirement-page-reads` › The cost of a deep page SHALL be held by a performance budget that runs ; vérification : `scripts/validate.cmd m19`, relevé daté

## 2. Repli des diacritiques

- [ ] 2.1 Écrire les tests de `RequirementPageCriteria#normalize` et de `RequirementSearchQuery` (requête sans accent, requête accentuée, deux termes confondus par le repli) — exigence : `requirement-page-reads` › Un terme correspond sans tenir compte des signes diacritiques ; vérification : tests à écrire dans `morpheus-application`, rouges avant 2.2
- [ ] 2.2 Replier les diacritiques dans `RequirementPageCriteria#normalize` — vérification : 2.1 passe ; le scénario existant « An accented upper-case term » reste vert sur les deux stores
- [ ] 2.3 Lister les appelants de `normalize` par une recherche et vérifier qu'aucun n'en attend l'ancien résultat — vérification : liste écrite dans la PR

## 3. Scénarios dans le corpus

- [ ] 3.1 Écrire le test de contrat de store (terme seulement dans un scénario, deux termes répartis, scénario sans exigence, scénario d'un autre snapshot), exécuté sur `store-memory` et `store-sqlite` — exigence : `requirement-page-reads` › Le corpus de recherche d'une exigence inclut ses scénarios ; vérification : test à écrire, rouge avant 3.2 et 3.3
- [ ] 3.2 Élargir `RequirementPageCriteria#corpus` et `#matches` aux textes de scénarios, puis `morpheus-store-memory` — vérification : 3.1 passe sur le store mémoire
- [ ] 3.3 Élargir la fonction SQL et la lecture de `SqliteVersionedRequirementStore` — vérification : 3.1 passe sur SQLite ; les gates de `sqlite-read-shaping` et `sqlite-index-coverage` restent verts
- [ ] 3.4 Étendre le test du scénario « A percent sign is a percent sign » à un `%` présent dans un seul scénario — exigence : `requirement-page-reads` › Moving the page SHALL NOT change what a paged read returns ; vérification : test nommé vert
- [ ] 3.5 Rejouer le budget M19 sur la fixture enrichie de scénarios — vérification : mesure consignée à côté de 1.2 ; en cas de dépassement, s'arrêter et porter la question au mainteneur
- [ ] 3.6 Ajuster la description de `find_requirements`, celle du paramètre `query` dans OpenAPI, `docs/user/CLI.md` et `docs/developer/QUERY_PLATFORM.md` — vérification : gates de convergence verts sans changement de schéma
- [ ] 3.7 Reporter les quatre vues dessinées dans `docs/developer/specifications/requirement-page-reads.md` — vérification : diagrammes rendus, `RepositoryDocumentationCoherenceTest` vert

## 4. Vérification d'ensemble

- [ ] 4.1 Lancer `openspec validate find-requirements-through-scenarios-and-without-accents --strict` — vérification : aucun avertissement
- [ ] 4.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque exigence a sa preuve
- [ ] 4.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes de tests
- [ ] 4.4 Lancer `archgate check` — vérification : verdict consigné
- [ ] 4.5 Lancer `scripts/validate.cmd m19` (Windows) — vérification : relevé lu
- [ ] 4.6 Lancer `bash scripts/validate-m19.sh` (Linux) — vérification : relevé lu
- [ ] 4.7 Rejouer sur le dépôt MORPHEUS `requirements find --query loopback` et `--query specification` — vérification : résultats non vides, consignés

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
