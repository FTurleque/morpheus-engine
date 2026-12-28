# Tâches : resserrer les permissions d'agent partagées et épingler les marketplaces

Alias : **R-REGLE** = `agent-configuration-trust` › Une autorisation partagée nomme exactement la commande qu'elle approuve ; **R-SHA** =
`agent-configuration-trust` › Un marketplace déclaré par le dépôt est fixé à un commit relu.

## 1. Les autorisations (AUD-SEC-30)

- [ ] 1.1 Écrire `AgentConfigurationTrustTest` (`morpheus-architecture-tests`, `@CoherenceCheck`) pour R-REGLE : joker avant le nom, joker collé, script absent, et une configuration conforme acceptée — exigence : R-REGLE ; vérification : rouge sur la configuration actuelle, les trois règles citées
- [ ] 1.2 Remplacer les trois règles par la table de `design.md` — exigence : R-REGLE ; vérification : 1.1 passe ; `ClaudeHooksContractTest` et `CoherenceCheckMarkerTest` verts
- [ ] 1.3 Essayer dans une session sans réglage local : un validateur sous sa forme autorisée, puis `powershell -Command "Get-Date" scripts/validate-m21.ps1` — exigence : R-REGLE ; vérification : exécution sans question, puis confirmation demandée ; version de Claude Code et date notées

## 2. Les marketplaces (AUD-SEC-31)

- [ ] 2.1 Relire le plugin `archgate` au commit choisi (hooks, agents, skills, scripts) et relever son SHA par `git ls-remote` ou `git rev-parse` — exigence : R-SHA ; vérification : une personne nommée dans la pull request l'a lu
- [ ] 2.2 Écrire ce SHA dans `ref` et charger le marketplace sur un poste sans clone — exigence : R-SHA ; vérification : le commit chargé est le commit fixé ; s'il ne se récupère pas, s'arrêter et le consigner
- [ ] 2.3 Refaire 2.1 et 2.2 pour `ai-toolkit-registry` et son plugin `code-supervisor` — exigence : R-SHA ; vérification : idem
- [ ] 2.4 Vérifier au commit retenu que `openspec` n'est pas publié, puis retirer son activation — exigence : R-SHA ; vérification : contenu de `marketplace.json` au SHA fixé
- [ ] 2.5 Ajouter R-SHA à `AgentConfigurationTrustTest` : `ref` absent, `main`, SHA abrégé, plugin sans marketplace — exigence : R-SHA ; vérification : chaque configuration fautive est refusée par son nom, la configuration réelle passe
- [ ] 2.6 Fixer pour essai un commit antérieur à la tête, puis mettre les marketplaces à jour — exigence : R-SHA ; vérification : le commit chargé ne bouge pas ; essai annulé

## 3. Documentation

- [ ] 3.1 Créer `docs/developer/specifications/agent-configuration-trust.md`, l'indexer, y reporter les deux vues — vérification : `RepositoryDocumentationCoherenceTest` vert, diagrammes rendus
- [ ] 3.2 Mettre à jour `.github/AI_GOVERNANCE.md`, `.claude/rules/security.md`, `.claude/rules/tooling.md` et `CONTRIBUTING.md` : version minimale, dates de relecture, limites — vérification : `GovernanceSurfaceCoherenceTest` vert

## 4. Vérification d'ensemble

- [ ] 4.1 Lancer `openspec validate narrow-the-shared-agent-permissions-and-pin-the-marketplaces --strict` — vérification : aucun avertissement
- [ ] 4.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque scénario a une preuve, essais manuels datés compris
- [ ] 4.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes de tests, sautés compris
- [ ] 4.4 Lancer `archgate check` — vérification : verdict et nombre de règles

## Workflow follow-up

- Justifier `.claude/settings.json` dans la description de la pull request (fichier de gouvernance).
- Archiver le changement après la revue, sur demande explicite.
