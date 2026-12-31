# Tâches : resserrer les permissions d'agent partagées

Alias : **R-REGLE** = `agent-configuration-trust` › Une autorisation partagée nomme exactement la commande qu'elle approuve.

## Précisions de réalisation

- AUD-SEC-31 est porté par `pin-the-agent-marketplaces-to-a-read-commit`.
- `validate-m28.ps1` n'entre pas dans la liste autorisée : il installe un vrai Setup.
- Le contenu de `.claude/settings.json` est celui que le mainteneur a approuvé, à la lettre.
- L'essai dans une session sans réglage local est une vérification d'après fusion.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Les autorisations (AUD-SEC-30)

- [x] 1.1 Écrire `AgentConfigurationTrustTest` (`morpheus-architecture-tests`, `@CoherenceCheck`) pour R-REGLE : joker avant le nom, joker collé, script absent, et une configuration conforme acceptée — exigence : R-REGLE ; vérification : rouge sur la configuration actuelle, les trois règles citées
- [x] 1.2 Remplacer les trois règles par la table de `design.md` — exigence : R-REGLE ; vérification : 1.1 passe ; `ClaudeHooksContractTest` et `CoherenceCheckMarkerTest` verts

## 2. Documentation

- [x] 2.1 Créer `docs/developer/specifications/agent-configuration-trust.md`, l'indexer, y reporter la vue — vérification : `RepositoryDocumentationCoherenceTest` vert, diagrammes rendus
- [x] 2.2 Mettre à jour `.github/AI_GOVERNANCE.md`, `.claude/rules/security.md`, `.claude/rules/tooling.md` et `CONTRIBUTING.md` : formes autorisées et limites — vérification : `GovernanceSurfaceCoherenceTest` vert

## 3. Vérification d'ensemble

- [x] 3.1 Lancer `openspec validate narrow-the-shared-agent-permissions --strict` — vérification : aucun avertissement
- [x] 3.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque scénario a sa ligne ; les quatre refus nomment leur test, les deux essais manuels sont marqués « après la fusion, par le mainteneur »
- [x] 3.3 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris

## Workflow follow-up

- Justifier `.claude/settings.json` dans la description de la pull request (fichier de gouvernance).
- Archiver le changement après la revue, sur demande explicite.
