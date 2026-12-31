# Conception : resserrer les permissions d'agent partagées

**Profil :** complet — un gate est ajouté et l'approbation de commandes change ; la vue d'activité y remplace la séquence.

## Contexte

- [EXISTANT VÉRIFIÉ] `permissions.allow` a cinq règles. `./mvnw *` et `mvnw.cmd *` ont leur joker en dernier mot ; les trois autres
  l'ont avant le nom du script.
- [EXISTANT VÉRIFIÉ] Claude Code signale lui-même une règle dont le joker précède un mot décisif, et découpe une commande composée :
  `script && autre` demande une règle pour `autre`. Un joker final n'approuve donc que des arguments du script nommé.
- [EXISTANT VÉRIFIÉ] `ClaudeHooksContractTest` lit déjà `.claude/settings.json` ; il ne regarde que les hooks.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `agent-configuration-trust` | Une autorisation partagée nomme exactement la commande qu'elle approuve | §Contrats d'interface, D1, D2 |

## Composants et frontières

- **Configuration d'agent** : `.claude/settings.json`, lue par Claude Code.
- **Gates et preuves** : `AgentConfigurationTrustTest` (à créer) dans `com.morpheus.architecture`, marqué `@CoherenceCheck` : il ne lit
  aucune source de production.

## Modèle de domaine et invariants

Sans objet : aucun type du produit.

## Traitements et interactions

Sans objet : une lecture de fichier.

## États et transitions

Sans objet : aucun état.

## Contrats d'interface

Autorisations retenues, une ligne par script :

| Forme | Scripts |
|---|---|
| `Bash(./mvnw *)`, `Bash(mvnw.cmd *)` | inchangées |
| `Bash(powershell -NoProfile -ExecutionPolicy Bypass -File scripts/<nom>.ps1 *)` | `validate-d2`, `validate-m19`, `validate-m21` à `validate-m27` |
| `Bash(bash scripts/<nom>.sh *)` | les mêmes |
| `Bash(powershell -NoProfile -File .claude/skills/live-numbers/numbers.ps1)` et `Bash(bash .claude/skills/live-numbers/numbers.sh)` | sans argument |

Un joker final accepte aussi la commande sans argument. Ne sont pas repris : `validate-m20`, qui peut créer un certificat de test sur le
poste ; `validate-m28`, qui installe un vrai Setup sous Windows ; `validate-r2` et `validate-r3`, hors des gates actifs ; le répartiteur `validate.ps1`, qui les atteindrait tous ; les scripts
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
- les réglages propres à un poste s'ajoutent à ceux du dépôt et peuvent les élargir.

La frontière reste la confirmation humaine et le bac à sable de l'outil ; ces règles réduisent ce qui l'évite.

## Gestion des erreurs et reprise

| Échec | Effet | Reprise |
|---|---|---|
| règle non conforme | build rouge, règle nommée | corriger la configuration |

## Observabilité

Sans objet : le verdict du test est celui des contrôles de cohérence.

## Performance et stratégie de mesure

Sans objet : la lecture d'un fichier.

## Compatibilité, migration et retour arrière

Retour arrière : la configuration précédente.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Non applicable : un fichier de configuration et un test, décrits en texte | | | |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : pour un gate, la vue d'activité la remplace | | | |
| Activité ou décision | flowchart (activité) | Quand une commande d'agent s'exécute-t-elle sans question, et quand le build refuse-t-il la règle qui l'approuverait ? | Configuration d'agent ; Gates et preuves | `agent-configuration-trust` › Une autorisation partagée nomme exactement la commande qu'elle approuve | `docs/developer/specifications/agent-configuration-trust.md` |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type du produit | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun état | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucune table | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucun module touché | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune action nouvelle | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun déploiement du produit | | | |
| Contexte externe | flowchart (contexte) | Non applicable : aucun système externe | | | |

### Quand une commande d'agent s'exécute-t-elle sans question, et quand le build refuse-t-il la règle qui l'approuverait ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `agent-configuration-trust` › Une autorisation partagée nomme exactement la commande qu'elle approuve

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
        regle["Règles allow"] --> joker{"Joker ailleurs qu'en dernier mot, joker sans script avant lui, ou script absent ?"}
        joker -->|"oui"| rouge(["Build rouge, règle citée"])
        joker -->|"non"| vert(["Vert"])
    end
```

Le hook ne remplace pas la confirmation : il laisse passer en cas de défaut interne.

## Décisions

### D1 : une règle par script, sous une forme écrite
- **Nature** : [PROPOSITION], action de l'audit
- **Exigences servies** : `agent-configuration-trust` › Une autorisation partagée nomme exactement la commande qu'elle approuve
- **Choix** : les gates actifs qui n'écrivent rien hors de l'arbre de travail et du répertoire temporaire.
- **Alternatives écartées** : le répartiteur seul (une règle au lieu de dix-huit, mais il approuve aussi `m20`) ; retirer toute règle de script
  (chaque validateur demanderait une confirmation).
- **Compromis** : une ligne à ajouter par nouveau validateur ; une forme voisine demande une confirmation.
- **ADR** : non concerné.

### D2 : un contrôle de texte dans la suite d'architecture
- **Nature** : [PROPOSITION]
- **Exigences servies** : `agent-configuration-trust` › Une autorisation partagée nomme exactement la commande qu'elle approuve
- **Choix** : analyser le JSON, juger chaque règle par sa forme, sans liste d'exceptions. Intention : aucune règle partagée n'approuve un texte
  libre avant le nom du programme.
- **Alternatives écartées** : interdire les seules trois chaînes actuelles (une quatrième passerait).
- **Compromis** : le comportement de Claude Code n'est pas prouvé par le build.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| `Bash(bash scripts/*.sh *)` approuve un chemin qui remonte hors de `scripts/` | `.claude/settings.json` | AUD-SEC-30, qui ne décrivait que PowerShell | D1 |
| `ClaudeHooksContractTest` compte exactement deux `-ExecutionPolicy Bypass -File` dans tout le fichier ; les règles de validateurs en ajoutent neuf | `ClaudeHooksContractTest` | table des autorisations | l'assertion compare la liste complète des hooks aux deux lanceurs attendus |
| Sur le poste du mainteneur, un réglage local non versionné approuve tout PowerShell précédé de `rtk` | `.claude/settings.local.json` | but de ce changement | hors dépôt : signalé au mainteneur |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Une autorisation partagée nomme exactement la commande qu'elle approuve | les quatre refus du build | `AgentConfigurationTrustTest`, configurations fautives en chaîne et configuration réelle | écrit |
| idem | Une commande arbitraire qui cite un script autorisé ; Un validateur lancé sous sa forme documentée | essai manuel dans une session sans réglage local, après la fusion, par le mainteneur | à faire |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/agent-configuration-trust.md` : page à créer et à indexer.
- `.github/AI_GOVERNANCE.md` : ligne « Permissions » et limites.
- `.claude/rules/security.md`, `.claude/rules/tooling.md` (forme des commandes autorisées), `CONTRIBUTING.md`.

## Questions ouvertes

Aucune.
