# Tâches : fixer chaque marketplace d'agent à un commit relu

Alias : **R-SHA** = `agent-configuration-trust` › Un marketplace déclaré par le dépôt est fixé à un commit relu.

## 1. Les marketplaces (AUD-SEC-31)

- [ ] 1.1 Relire le plugin `archgate` au commit choisi (hooks, agents, skills, scripts) et relever son SHA par `git ls-remote` ou `git rev-parse` — exigence : R-SHA ; vérification : une personne nommée dans la pull request l'a lu
- [ ] 1.2 Écrire ce SHA dans `ref` et charger le marketplace sur un poste sans clone — exigence : R-SHA ; vérification : le commit chargé est le commit fixé ; s'il ne se récupère pas, s'arrêter et le consigner
- [ ] 1.3 Refaire 1.1 et 1.2 pour `ai-toolkit-registry` et ses plugins activés — exigence : R-SHA ; vérification : idem
- [ ] 1.4 Vérifier au commit retenu que `openspec` n'est pas publié, puis retirer son activation — exigence : R-SHA ; vérification : contenu de `marketplace.json` au SHA fixé
- [ ] 1.5 Ajouter R-SHA à `AgentConfigurationTrustTest` : `ref` absent, `main`, SHA abrégé, plugin sans marketplace — exigence : R-SHA ; vérification : chaque configuration fautive est refusée par son nom, la configuration réelle passe
- [ ] 1.6 Fixer pour essai un commit antérieur à la tête, puis mettre les marketplaces à jour — exigence : R-SHA ; vérification : le commit chargé ne bouge pas ; essai annulé

## 2. Documentation

- [ ] 2.1 Reporter l'exigence et sa vue dans `docs/developer/specifications/agent-configuration-trust.md` — vérification : `RepositoryDocumentationCoherenceTest` vert, diagramme rendu
- [ ] 2.2 Mettre à jour `.github/AI_GOVERNANCE.md`, `.claude/rules/security.md` et `CONTRIBUTING.md` : version minimale, dates de relecture, limites — vérification : `GovernanceSurfaceCoherenceTest` vert

## 3. Vérification d'ensemble

- [ ] 3.1 Lancer `openspec validate pin-the-agent-marketplaces-to-a-read-commit --strict` — vérification : aucun avertissement
- [ ] 3.2 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes de tests, sautés compris

## Workflow follow-up

- Appliquer après `narrow-the-shared-agent-permissions`.
- Archiver le changement après la revue, sur demande explicite.
