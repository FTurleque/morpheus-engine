# Tâches : refuser un répertoire de changements OpenSpec qui est un lien

Alias : **R-LIEN** = `openspec-provider-reading` › Un répertoire OpenSpec atteint par un lien est refusé par son nom sans être énuméré ; **R-DOC** = `openspec-provider-reading` › Un document OpenSpec atteint par un lien est refusé par son nom, quelle que soit sa cible.

## Précisions de réalisation

- S'applique après `give-the-archive-its-own-ingestion-budget` : `archive` est contrôlé avant l'énumération, et chaque dossier archivé seulement s'il est dans la fenêtre lue.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Reproduire

- [x] 1.1 Écrire `OpenSpecLinkedDirectoryRefusalTest` (`morpheus-provider-openspec`) : lien à l'archive et à `openspec/changes`, cible contenant `dossier-client-alpha` — exigence : R-LIEN ; vérification : rouge, le diagnostic porte ce nom avant 2.1
- [x] 1.2 Y ajouter le dossier de changement lié, avec et sans `proposal.md` dans la cible, et le lien rompu — exigence : R-LIEN ; vérification : rouge, textes différents puis statut ABSENT
- [x] 1.3 Y ajouter le lien à `openspec/specs` et au `specs` d'un changement — exigence : R-LIEN ; vérification : rouge, l'exception sort de `read`
- [x] 1.4 Y ajouter la jonction Windows, qui ne demande aucun privilège — exigence : R-LIEN ; vérification : exécutée sous Windows, sautée ailleurs avec sa raison

## 2. Corriger

- [x] 2.1 Contrôler puis énumérer dans `OpenSpecWorkspaceListing`, rendre `OpenSpecChangeListing` (à créer) avec les refus attribués, contrôler de nouveau après la liste — exigence : R-LIEN ; vérification : 1.1, 1.2 et 1.4 passent
- [x] 2.2 Compter les refus comme des changements rejetés dans `OpenSpecSpecificationContentReader` ; faire lever le premier refus par les lectures directes de `OpenSpecChangeMetadataReader` et `OpenSpecRequirementDeltaReader` — exigence : R-LIEN ; vérification : statuts des scénarios, `IncompleteProjectReadException` à la publication
- [x] 2.3 Compter un lien comme présent dans `OpenSpecSpecificationProvider#detectCapabilities` — exigence : R-LIEN ; vérification : le lien rompu donne FAILED
- [x] 2.4 Attribuer au lien les refus de `OpenSpecBoundedTraversal` — exigence : R-LIEN ; vérification : 1.3 passe, aucun chemin absolu dans le diagnostic
- [x] 2.5 Lancer les suites existantes du module — exigence : R-LIEN, scénario « Un espace sans lien » ; vérification : vertes, aucune assertion éditée

- [x] 2.6 Écrire les tests des documents liés (`proposal.md`, `design.md`, `tasks.md`, `config.yaml`, `openspec`, définition de schéma), une cible après l'autre — exigence : R-DOC ; vérification : rouge avant 2.7
- [x] 2.7 Chercher le lien avant tout test de type dans `OpenSpecChangeMetadataReader` et `OpenSpecSpecificationProvider` — exigence : R-DOC ; vérification : 2.6 passe
- [x] 2.8 Contrôler chaque entrée avant de l'ouvrir dans `OpenSpecBoundedTraversal` — exigence : R-LIEN ; vérification : jonction rompue refusée sous son nom, `OpenSpecBoundedTraversalTest` vert sans édition

## 3. Documentation

- [x] 3.1 Mettre à jour `docs/developer/specifications/openspec-provider-reading.md` (exigence, comportement, vues « Séquence » et « Activité », traçabilité) et `docs/developer/OPENSPEC_PROVIDER.md` — exigence : R-LIEN ; vérification : `RepositoryDocumentationCoherenceTest` vert, diagrammes rendus

## 4. Vérification d'ensemble

- [x] 4.1 Lancer `openspec validate refuse-a-linked-openspec-change-directory --strict` — vérification : aucun avertissement
- [x] 4.2 Lancer les tests du module sous Linux, où un lien symbolique ne demande aucun privilège — vérification : décomptes, sautés compris
- [x] 4.3 Lancer les tests du module sous Windows, jonction comprise — vérification : décomptes, sautés compris
- [x] 4.4 Compléter la matrice de traçabilité de la page durable — vérification : chaque scénario a une preuve ou « preuve manquante »
- [x] 4.7 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale et sa page durable.
