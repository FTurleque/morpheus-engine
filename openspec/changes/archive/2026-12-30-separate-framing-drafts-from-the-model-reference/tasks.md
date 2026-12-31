# Tâches : séparer les ébauches de cadrage de la référence du modèle

## Précisions de réalisation

- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Référence de l'existant

- [x] 1.1 Écrire `docs/developer/reference/domain/CURRENT_MODEL.md` : types principaux par paquet de `morpheus-domain`, états temporels, du cycle de vie et de résolution, renvois à arc42 §8.1 et à l'ADR-0119 — exigence : aucune modifiée ; constat AUD-DOC-09 ; vérification : chaque nom est un lien vers son fichier source, et chaque paquet du domaine a sa ligne
- [x] 1.2 Écrire `docs/developer/reference/contracts/CURRENT_PORTS.md` : ports publics de `morpheus-application`, rôle, implémentations, renvoi au SDK provider — exigence : aucune modifiée ; constat AUD-DOC-09 ; vérification : liste comparée aux interfaces publiques que `morpheus-store-sqlite`, `morpheus-store-memory`, les providers et les intégrations implémentent

## 2. Renvois

- [x] 2.1 Dans `docs/developer/reference/README.md` et `docs/developer/README.md`, citer les deux pages comme référence et les quatre ébauches sous « Cadrage C0 (historique) » — exigence : aucune modifiée ; constat AUD-DOC-09 ; vérification : `RepositoryDocumentationCoherenceTest` vert
- [x] 2.2 Rediriger `docs/developer/ARCHITECTURE.md` et `docs/architecture/arc42/08-concepts-transverses.md` vers la référence, libellé du lien compris — exigence : aucune modifiée ; constat AUD-DOC-09 ; vérification : aucune des deux pages ne mène plus directement à une ébauche
- [x] 2.3 Classer `ECOSYSTEME.md` « daté » dans `docs/project/README.md` et qualifier sa mention dans `docs/architecture/arc42/03-contexte-perimetre.md` — exigence : aucune modifiée ; constat AUD-DOC-09 ; vérification : relecture contre la notice de la page
- [x] 2.4 Casser un lien de `CURRENT_PORTS.md`, voir `RepositoryDocumentationCoherenceTest` échouer, puis rétablir le lien — exigence : aucune modifiée ; constat AUD-DOC-09 ; vérification : l'échec nomme la page et la cible (lien `TraceabilityStore` cassé : 1 échec de `RepositoryDocumentationCoherenceTest`)

## 3. Vérification d'ensemble

- [x] 3.1 Lancer `openspec validate separate-framing-drafts-from-the-model-reference --strict` — vérification : valide, aucun avertissement
- [x] 3.2 Lancer `./mvnw test -pl morpheus-architecture-tests -Dgroups=coherence` — vérification : 0 échec, avec le décompte (346 tests, 0 échec, 0 sauté, le 2026-12-30)
- [x] 3.5 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris (BUILD SUCCESS le 2026-12-30 sur ce change : 7409 tests, 0 échec, 30 sautés, hors CoverageQualityGateTest)

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Mettre à jour les deux pages quand un changement ajoute un type principal ou un port.
