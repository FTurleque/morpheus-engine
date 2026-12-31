# Conception : fixer chaque marketplace d'agent à un commit relu

**Profil :** léger — une configuration est fixée et un gate est complété.

## Contexte

- [EXISTANT VÉRIFIÉ] `ClaudeHooksContractTest` lit déjà `.claude/settings.json` ; il ne regarde que les hooks.
- [EXISTANT VÉRIFIÉ] Têtes de branche relevées par `git ls-remote` le 2026-12-27, **non relues** :

| Marketplace | Source | Tête relevée |
|---|---|---|
| `archgate` | `https://plugins.archgate.dev/archgate.git` | `187eddbef8116e82baf27c3df45a8765b8d068e6` |
| `ai-toolkit-registry` | `FTurleque/ai-toolkit-registry` | `0ad28c8780fa7cc96f71ecd0caeeceac0c3fc2b3` |

Ces valeurs datent le relevé ; la tâche 1.1 fixe le commit relu, qui peut être un autre.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `agent-configuration-trust` | Un marketplace déclaré par le dépôt est fixé à un commit relu | §Traitements, D1, D2 |

## Composants et frontières

- **Configuration d'agent** : `.claude/settings.json`, lue par Claude Code.
- **Gates et preuves** : `AgentConfigurationTrustTest` (à compléter) dans `com.morpheus.architecture`, marqué `@CoherenceCheck` : il ne lit
  aucune source de production.

## Modèle de domaine et invariants

Sans objet : aucun type du produit.

## Traitements et interactions

Fixer un marketplace :
1. relire le contenu des plugins activés au commit choisi : hooks, agents, skills, scripts ;
2. écrire le SHA complet dans `ref`, et la date de relecture dans `.github/AI_GOVERNANCE.md` ;
3. constater que Claude Code charge le marketplace à ce commit.

Une mise à jour refait les trois étapes, avec la différence entre l'ancien et le nouveau SHA pour lecture. Les plugins activés ont une
source relative (`./plugins/...`) : le `ref` du marketplace fixe aussi leur contenu. Un plugin à source distante demanderait son propre
`sha` dans l'entrée du marketplace, donc chez son propriétaire : la relecture refuse alors ce plugin.

## États et transitions

Sans objet : aucun état.

## Contrats d'interface

Champ `ref` de chaque `source` : SHA complet, en 40 chiffres hexadécimaux minuscules.

## Persistance et intégrité

Sans objet : aucune donnée.

## Transactions, concurrence et idempotence

Sans objet : un fichier de configuration lu au démarrage d'une session.

## Sécurité et isolation

Ce qui reste ouvert, à écrire dans `.github/AI_GOVERNANCE.md` :
- le SHA prouve que le contenu n'a pas changé, pas qu'il est sûr : la relecture le dit ;
- les réglages propres à un poste s'ajoutent à ceux du dépôt et peuvent les élargir.

La frontière reste la confirmation humaine et le bac à sable de l'outil ; ces règles réduisent ce qui l'évite.

## Gestion des erreurs et reprise

| Échec | Effet | Reprise |
|---|---|---|
| Claude Code trop ancien | marketplace non chargé ; plugins absents | mettre Claude Code à jour |
| commit retiré du dépôt du marketplace | marketplace non chargé | relire et fixer un commit présent |
| règle ou `ref` non conforme | build rouge, règle ou marketplace nommé | corriger la configuration |

## Observabilité

Sans objet : le verdict du test est celui des contrôles de cohérence.

## Performance et stratégie de mesure

Sans objet : la lecture d'un fichier.

## Compatibilité, migration et retour arrière

Chaque contributeur met Claude Code à la version 2.1.324 au moins avant de recevoir la configuration. Un clone de marketplace déjà présent
est rafraîchi à la prochaine mise à jour. Retour arrière : la configuration précédente.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Non applicable : un fichier de configuration et un test, décrits en texte | | | |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : pour un gate, la vue d'activité la remplace | | | |
| Activité ou décision | flowchart (activité) | Non applicable : la procédure tient en trois étapes de texte | | | |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type du produit | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun état | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucune table | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucun module touché | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune action nouvelle | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun déploiement du produit | | | |
| Contexte externe | flowchart (contexte) | D'où vient le code tiers que le dépôt fait installer sur un poste ? | Configuration d'agent ; marketplaces | `agent-configuration-trust` › Un marketplace déclaré par le dépôt est fixé à un commit relu | `docs/developer/specifications/agent-configuration-trust.md` |

### D'où vient le code tiers que le dépôt fait installer sur un poste ?

Type : flowchart (contexte) · Portée : existant et cible · Exigences : `agent-configuration-trust` › Un marketplace déclaré par le dépôt est fixé à un commit relu

```mermaid
flowchart LR
    tiers["Dépôt archgate (tiers)"]
    registre["Dépôt ai-toolkit-registry (même compte que MORPHEUS)"]
    relecture["Relecture humaine d'un commit"]
    config[".claude/settings.json : ref = SHA complet"]
    claude["Claude Code du contributeur"]
    plugins["Hooks, agents et skills, sous son compte"]
    tiers --> relecture
    registre --> relecture
    relecture -.->|"SHA relu"| config
    config --> claude
    claude -->|"charge ce commit"| plugins
```

Aujourd'hui l'étape de relecture n'existe pas : Claude Code suit la branche par défaut.

## Décisions

### D1 : fixer le marketplace par `ref`, après relecture
- **Nature** : [PROPOSITION], action de l'audit
- **Exigences servies** : `agent-configuration-trust` › Un marketplace déclaré par le dépôt est fixé à un commit relu
- **Choix** : `archgate` d'abord.
- **Alternatives écartées** : fixer la tête du jour sans la lire (fige un contenu inconnu) ; copier les plugins dans le dépôt (code tiers à
  maintenir) ; retirer les marketplaces (les agents et skills de revue des ADR servent au dépôt).
- **Compromis** : les corrections des plugins arrivent à la prochaine relecture.
- **ADR** : non concerné.

### D2 : un contrôle de texte dans la suite d'architecture
- **Nature** : [PROPOSITION]
- **Exigences servies** : `agent-configuration-trust` › Un marketplace déclaré par le dépôt est fixé à un commit relu
- **Choix** : analyser le JSON et juger la forme de chaque `ref`.
- **Alternatives écartées** : vérifier en ligne que le SHA existe (le
  build dépendrait du réseau).
- **Compromis** : la relecture et l'existence du commit ne sont pas prouvées par le build.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| `openspec@ai-toolkit-registry` est activé, mais ce marketplace ne publie que `code-supervisor` et `fury` ; absent d'AUD-SEC-31 | `.claude/settings.json`, `enabledPlugins` | `marketplace.json` du dépôt à la tête relevée | activation retirée |
| Le commit de tête d'`archgate` porte la date du 1er janvier 1970 : l'historique semble produit par un outil, et un ancien commit peut disparaître | `git log` du clone local, 2026-12-27 | hypothèse d'un historique stable | tâche 1.2 : constater que le commit fixé se récupère depuis un poste sans clone |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Un marketplace déclaré par le dépôt est fixé à un commit relu | les trois refus du build | `AgentConfigurationTrustTest` | à écrire |
| idem | La branche du marketplace avance | essai manuel : fixer un commit antérieur à la tête, mettre à jour, lire le commit chargé | à faire |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/agent-configuration-trust.md` : exigence et vue ajoutées.
- `.github/AI_GOVERNANCE.md` : ligne des marketplaces, limites, procédure de relecture, version minimale.
- `.claude/rules/security.md` (chaîne d'approvisionnement), `CONTRIBUTING.md`.

## Questions ouvertes

Aucune.
