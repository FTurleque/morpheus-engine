# Tâches : dessiner la vue en blocs depuis les dépendances de compilation des POM

## 1. Contrôle d'abord

- [x] 1.1 Écrire le test `@CoherenceCheck` qui lit les POM et les diagrammes Mermaid de `05-vue-blocs.md` (D1, D2) —
  exigences : `reactor-module-documentation` › Une arête dessinée entre deux modules de la vue en blocs DOIT être une
  dépendance de compilation, › Un module de la vue en blocs DOIT atteindre par ses arêtes tout ce que ses POM lui font
  atteindre ; vérification : rouge sur la page actuelle, nomme les trois arêtes provider → SDK et les treize arêtes
  manquantes ; `CoherenceCheckMarkerTest` vert ; justification de PR (test d'architecture ajouté)
  Fait : `BlockViewDependenciesCoherenceTest`. Rouge avant le redessin : trois arêtes provider → SDK refusées par leur nom,
  treize atteignabilités manquantes (api 3, cli 9, mcp 1) ; vert après. Marqué `@CoherenceCheck`, `CoherenceCheckMarkerTest` vert.
  Justification de PR à écrire : test d'architecture ajouté.
- [x] 1.2 Couvrir les scénarios de bord (dépendance de test, page sans diagramme, libellé ambigu) par des pages plantées
  dans un répertoire temporaire — vérification : chaque cas échoue avec son message

  Fait : pages plantées en chaîne dans le test (pas de fichier) : dépendance de test, dépendance sous `build`/`profiles`/
  `dependencyManagement`, page sans diagramme, diagramme sans module, libellé à deux modules ou à module inconnu, arête
  omise portée par un autre chemin (acceptée).
## 2. Page

- [x] 2.1 Redessiner §5.1 et §5.4 de `docs/architecture/arc42/05-vue-blocs.md` (D1, D3), en suivant l'état de
  `AUD-ARC-27` au moment de l'application — vérification : test de 1.1 vert ; diagrammes rendus (validation Mermaid)
  Fait : §5.1 et §5.4 redessinés ; l'arête `mcp` → SDK avait déjà disparu avec AUD-ARC-27 ; le SPI et l'hôte d'AUD-ARC-30
  ne changent rien au niveau des modules. Rendu §5.1 validé par l'outil Mermaid ; §5.4 relu seulement (nœuds et arêtes simples).
- [x] 2.2 Ajouter les deux exigences et leur matrice à `docs/developer/specifications/reactor-module-documentation.md`
  — vérification : `RepositoryDocumentationCoherenceTest` vert

  Fait : R3 et R4, comportement détaillé et matrice de traçabilité. `RepositoryDocumentationCoherenceTest` vert.
## 3. Vérification d'ensemble

- [x] 3.1 Lancer `openspec validate draw-the-block-view-from-the-compile-dependencies-of-the-poms --strict` —
  vérification : aucun avertissement

- [x] 3.2 Compléter la matrice exigence → scénario → D1-D3 → tâche → test — vérification : chaque scénario a sa preuve

- [x] 3.3 Lancer `./mvnw test -pl morpheus-architecture-tests -Dgroups=coherence` — vérification : vert ;
  `morpheus-architecture-tests/target/enforcement-verdict.txt` sans désynchronisation

  Fait : 265 exécutions du groupe `coherence`, `documentationDrift=0`.
## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
