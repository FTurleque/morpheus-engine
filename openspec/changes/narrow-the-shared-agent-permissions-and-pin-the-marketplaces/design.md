# Conception : resserrer les permissions d'agent partagées et épingler les marketplaces

**Profil :** complet — un gate est ajouté et l'approbation de commandes change ; la vue d'activité y remplace la séquence.

## Contexte

- [EXISTANT VÉRIFIÉ] `permissions.allow` a cinq règles. `./mvnw *` et `mvnw.cmd *` ont leur joker en dernier mot ; les trois autres
  l'ont avant le nom du script.
- [EXISTANT VÉRIFIÉ] Claude Code signale lui-même une règle dont le joker précède un mot décisif, et découpe une commande composée :
  `script && autre` demande une règle pour `autre`. Un joker final n'approuve donc que des arguments du script nommé.
- [EXISTANT VÉRIFIÉ] `ClaudeHooksContractTest` lit déjà `.claude/settings.json` ; il ne regarde que les hooks.
- [EXISTANT VÉRIFIÉ] Têtes de branche relevées par `git ls-remote` le 2026-12-27, **non relues** :

| Marketplace | Source | Tête relevée |
|---|---|---|
| `archgate` | `https://plugins.archgate.dev/archgate.git` | `187eddbef8116e82baf27c3df45a8765b8d068e6` |
| `ai-toolkit-registry` | `FTurleque/ai-toolkit-registry` | `0ad28c8780fa7cc96f71ecd0caeeceac0c3fc2b3` |

Ces valeurs datent le relevé ; la tâche 2.1 fixe le commit relu, qui peut être un autre.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `agent-configuration-trust` | Une autorisation partagée nomme exactement la commande qu'elle approuve | §Contrats d'interface, D1, D3 |
| `agent-configuration-trust` | Un marketplace déclaré par le dépôt est fixé à un commit relu | §Traitements, D2, D3 |

## Composants et frontières

- **Configuration d'agent** : `.claude/settings.json`, lue par Claude Code.
- **Gates et preuves** : `AgentConfigurationTrustTest` (à créer) dans `com.morpheus.architecture`, marqué `@CoherenceCheck` : il ne lit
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

Autorisations retenues, une ligne par script :

| Forme | Scripts |
|---|---|
| `Bash(./mvnw *)`, `Bash(mvnw.cmd *)` | inchangées |
| `Bash(powershell -NoProfile -ExecutionPolicy Bypass -File scripts/<nom>.ps1 *)` | `validate-d2`, `validate-m19`, `validate-m21` à `validate-m28` |
| `Bash(bash scripts/<nom>.sh *)` | les mêmes |
| `Bash(powershell -NoProfile -File .claude/skills/live-numbers/numbers.ps1)` et `Bash(bash .claude/skills/live-numbers/numbers.sh)` | sans argument |

Un joker final accepte aussi la commande sans argument. Ne sont pas repris : `validate-m20`, qui peut créer un certificat de test sur le
poste ; `validate-r2` et `validate-r3`, hors des gates actifs ; le répartiteur `validate.ps1`, qui les atteindrait tous ; les scripts
`verify-*` et `write-*` ; les deux hooks, que Claude Code lance sans passer par ces règles et que `ClaudeHooksContractTest` exerce. Ces commandes
restent possibles, avec une confirmation.

## Persistance et intégrité

Sans objet : aucune donnée.

## Transactions, concurrence et idempotence

Sans objet : un fichier de configuration lu au démarrage d'une session.

## Sécurité et isolation

Ce qui reste ouvert, à écrire dans `.github/AI_GOVERNANCE.md` :
- `Bash(./mvnw *)` approuve tout but Maven, y compris un plugin qui exécute un programme ; un script autorisé exécute aussi ce que contient
  l'arbre de travail, qu'un agent peut modifier ;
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
| Activité ou décision | flowchart (activité) | Quand une commande d'agent s'exécute-t-elle sans question, et quand le build refuse-t-il la règle qui l'approuverait ? | Configuration d'agent ; Gates et preuves | les deux exigences | `docs/developer/specifications/agent-configuration-trust.md` |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type du produit | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun état | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucune table | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucun module touché | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune action nouvelle | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun déploiement du produit | | | |
| Contexte externe | flowchart (contexte) | D'où vient le code tiers que le dépôt fait installer sur un poste ? | Configuration d'agent ; marketplaces | `agent-configuration-trust` › Un marketplace déclaré par le dépôt est fixé à un commit relu | `docs/developer/specifications/agent-configuration-trust.md` |

### Quand une commande d'agent s'exécute-t-elle sans question, et quand le build refuse-t-il la règle qui l'approuverait ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `agent-configuration-trust` › Une autorisation partagée nomme exactement la commande qu'elle approuve ; `agent-configuration-trust` › Un marketplace déclaré par le dépôt est fixé à un commit relu

```mermaid
flowchart TD
    subgraph poste["Poste d'un contributeur"]
        commande(["Commande demandée par l'agent"]) --> interdite{"Une règle deny, ou le hook, la refuse ?"}
        interdite -->|"oui"| bloquee(["Refusée"])
        interdite -->|"non"| exacte{"Une règle allow nomme ce script, suivi d'arguments ?"}
        exacte -->|"oui"| execution(["Exécutée sans question"])
        exacte -->|"non"| question(["Confirmation demandée"])
    end
    subgraph build["AgentConfigurationTrustTest (cible)"]
        regle["Règles allow, marketplaces, plugins"] --> joker{"Joker ailleurs qu'en dernier mot, ou script absent ?"}
        joker -->|"oui"| rouge(["Build rouge, règle citée"])
        joker -->|"non"| epingle{"SHA complet, et plugin d'un marketplace déclaré ?"}
        epingle -->|"non"| rouge
        epingle -->|"oui"| vert(["Vert"])
    end
```

Le hook ne remplace pas la confirmation : il laisse passer en cas de défaut interne.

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

### D1 : une règle par script, sous une forme écrite
- **Nature** : [PROPOSITION], action de l'audit
- **Exigences servies** : `agent-configuration-trust` › Une autorisation partagée nomme exactement la commande qu'elle approuve
- **Choix** : les gates actifs qui n'écrivent rien hors de l'arbre de travail et du répertoire temporaire.
- **Alternatives écartées** : le répartiteur seul (une règle au lieu de dix, mais il approuve aussi `m20`) ; retirer toute règle de script
  (chaque validateur demanderait une confirmation).
- **Compromis** : une ligne à ajouter par nouveau validateur ; une forme voisine demande une confirmation.
- **ADR** : non concerné.

### D2 : fixer le marketplace par `ref`, après relecture
- **Nature** : [PROPOSITION], action de l'audit
- **Exigences servies** : `agent-configuration-trust` › Un marketplace déclaré par le dépôt est fixé à un commit relu
- **Choix** : `archgate` d'abord.
- **Alternatives écartées** : fixer la tête du jour sans la lire (fige un contenu inconnu) ; copier les plugins dans le dépôt (code tiers à
  maintenir) ; retirer les marketplaces (les agents et skills de revue des ADR servent au dépôt).
- **Compromis** : les corrections des plugins arrivent à la prochaine relecture.
- **ADR** : non concerné.

### D3 : un contrôle de texte dans la suite d'architecture
- **Nature** : [PROPOSITION]
- **Exigences servies** : les deux exigences
- **Choix** : analyser le JSON, juger chaque règle par sa forme, sans liste d'exceptions. Intention : aucune règle partagée n'approuve un texte
  libre avant le nom du programme.
- **Alternatives écartées** : interdire les seules trois chaînes actuelles (une quatrième passerait) ; vérifier en ligne que le SHA existe (le
  build dépendrait du réseau).
- **Compromis** : la relecture et l'existence du commit ne sont pas prouvées par le build.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| `openspec@ai-toolkit-registry` est activé, mais ce marketplace ne publie que `code-supervisor` et `fury` ; absent d'AUD-SEC-31 | `.claude/settings.json`, `enabledPlugins` | `marketplace.json` du dépôt à la tête relevée | activation retirée |
| `Bash(bash scripts/*.sh *)` approuve un chemin qui remonte hors de `scripts/` | `.claude/settings.json` | AUD-SEC-30, qui ne décrivait que PowerShell | D1 |
| Le commit de tête d'`archgate` porte la date du 1er janvier 1970 : l'historique semble produit par un outil, et un ancien commit peut disparaître | `git log` du clone local, 2026-12-27 | hypothèse d'un historique stable | tâche 2.2 : constater que le commit fixé se récupère depuis un poste sans clone |
| Sur le poste du mainteneur, un réglage local non versionné approuve tout PowerShell précédé de `rtk` | `.claude/settings.local.json` | but de ce changement | hors dépôt : signalé au mainteneur |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Une autorisation partagée nomme exactement la commande qu'elle approuve | les trois refus du build | `AgentConfigurationTrustTest`, configurations fautives en chaîne et configuration réelle | à écrire |
| idem | Une commande arbitraire qui cite un script autorisé ; Un validateur lancé sous sa forme documentée | essai manuel dans une session sans réglage local, résultat daté dans la pull request | à faire |
| Un marketplace déclaré par le dépôt est fixé à un commit relu | les trois refus du build | `AgentConfigurationTrustTest` | à écrire |
| idem | La branche du marketplace avance | essai manuel : fixer un commit antérieur à la tête, mettre à jour, lire le commit chargé | à faire |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/agent-configuration-trust.md` : page à créer et à indexer.
- `.github/AI_GOVERNANCE.md` : lignes « Permissions » et marketplaces, limites, procédure de relecture, version minimale.
- `.claude/rules/security.md` (chaîne d'approvisionnement), `.claude/rules/tooling.md` (forme des commandes autorisées), `CONTRIBUTING.md`.

## Questions ouvertes

Aucune.
