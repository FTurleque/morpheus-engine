# Conception : faire échouer ou sauter visiblement deux tests muets

**Profil :** complet — le verdict de deux tests change et un contrôle s'ajoute à la suite.

## Contexte

- [EXISTANT VÉRIFIÉ] `RotatingOperationalLogFile` perd et compte (`operational.log.write.failed`) un événement qu'il ne peut pas
  écrire : le test doit donc voir une perte, pas l'attendre.
- [EXISTANT VÉRIFIÉ] Aucun délai JUnit global ni `forkedProcessTimeout` n'existe dans le dépôt ; des tests isolés portent un `@Timeout`.
- [EXISTANT VÉRIFIÉ] `SkippedTestReasonGateTest` n'accepte qu'un saut dont la raison est une condition de système ;
  `OperatingSystemConditionLeavesACiPlatformTest` vérifie qu'un test reste actif sur Linux ou Windows. Ni l'un ni l'autre ne voit
  un retour anticipé, qui est un succès dans le rapport.
- [EXISTANT VÉRIFIÉ] `CoverageScaleSeparationTest#availableGuards` rend une valeur selon le système : forme légitime.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques |
|---|---|---|
| `skipped-test-justification` | Un test propre à un système le déclare par une condition, jamais par un retour anticipé | §Traitements, D2, D3 |

Le test du journal (D1) ne répond à aucune exigence nouvelle : il corrige la façon de prouver un comportement inchangé.

## Composants et frontières

- `RotatingOperationalLogFileTest` reste dans `morpheus-application`, le module qui porte la classe prouvée.
- `ClaudeHooksContractTest` reste un contrôle de cohérence de `morpheus-architecture-tests`.
- `OperatingSystemEarlyReturnTest` se place à côté et lit les sources par `RepositoryTree` et `TestSourceText`, comme
  `OperatingSystemConditionLeavesACiPlatformTest`.

## Modèle de domaine et invariants

Sans objet : aucun type du produit ne change.

## Traitements et interactions

Test du journal, dans l'ordre : ouvrir le tube pour libérer les écrivains ; attendre chacun, 30 secondes au plus pour tous ; vérifier qu'aucun n'est encore
vivant ; vérifier que les compteurs sont vides ; lire autant de lignes que d'écrivains ; vérifier que le tube est vide ; comparer l'ensemble des messages à
`event-0` … `event-(n-1)`. La méthode porte `@Timeout` en mode `SEPARATE_THREAD`.

Contrôle des retours anticipés : sur le code sans commentaires ni chaînes, repérer un `if` dont la condition nomme un système (Windows,
Linux, macOS, `os.name`, constante de `OS`) et dont une branche finit par `return;`, ou qui termine une méthode de test sans `else`. Un `return` qui rend une valeur n'est pas visé.
Le nom d'une propriété système étant une chaîne, `os.name` se cherche avant le retrait des chaînes, les identifiants et les branches après.

## États et transitions

Sans objet : un test est exécuté ou sauté, sans cycle de vie.

## Contrats d'interface

Sans objet : aucune surface ne change.

## Persistance et intégrité

Sans objet : le tube vit dans un répertoire temporaire du test.

## Transactions, concurrence et idempotence

Lire une ligne d'un tube est un appel natif qu'une interruption ne débloque pas. Le mode `SEPARATE_THREAD` rend le verdict sans
attendre ce fil. Le fil de JUnit peut rester en vie jusqu'à la fin de la JVM de Surefire ; ce reste n'existe que dans un build déjà
rouge, et l'ordre des assertions le rend improbable : une perte est vue avant toute lecture.

## Sécurité et isolation

Les hooks protègent d'une commande destructive ; leur preuve reste entière sous Windows, où ils s'exécutent. Le rapport Linux cesse
de la revendiquer.

## Gestion des erreurs et reprise

| Défaut | Verdict |
|---|---|
| Un événement perdu | échec sur les compteurs, qui nomment `operational.log.write.failed` |
| Un écrivain qui ne finit pas | échec sur l'écrivain vivant, avec son numéro |
| Une ligne en moins sans perte comptée | échec au délai, avec le nom de la méthode |
| Une ligne en double ou mêlée | échec sur l'ensemble des messages |

## Observabilité

Le nom du test et la cause sont dans le rapport Surefire. Les validateurs publient deux sauts de plus sous Linux.

## Performance et stratégie de mesure

Sans objet : le chemin nominal du test garde sa durée ; le délai de 60 s est une borne de blocage, pas un budget.

## Compatibilité, migration et retour arrière

Aucune migration. Les ratchets de présence ne bougent pas pour les tests sautés ; le contrôle nouveau ajoute des tests déclarés.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Quel contrôle voit un test qui ne prouve rien sur un système ? | Gates et preuves ; Socle applicatif | `skipped-test-justification` › Un test propre à un système le déclare par une condition, jamais par un retour anticipé | `docs/developer/specifications/skipped-test-justification.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : la vue d'activité de la décision la remplace, comme pour tout gate, script ou workflow | | | |
| Activité ou décision | flowchart (activité) | Dans quel ordre le test du journal arrive-t-il à un verdict borné ? | Socle applicatif ; Gates et preuves | aucune exigence (preuve corrigée, D1) | Javadoc de la méthode ; la vue reste dans ce changement archivé |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type de production, port ni record ne change | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun cycle de vie persisté ne change | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma SQLite ni format persisté du produit ne change | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune dépendance entre modules n'est ajoutée ni retirée | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune commande, aucun outil MCP ni aucune route ne change | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus, port réseau ni installeur du produit ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe nouveau | | | |

### Quel contrôle voit un test qui ne prouve rien sur un système ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant · Exigences : `skipped-test-justification` › Un test propre à un système le déclare par une condition, jamais par un retour anticipé

```mermaid
flowchart LR
    early["Test à retour anticipé"]
    condition["Test à condition de système"]
    subgraph gates["Gates et preuves"]
        reason["SkippedTestReasonGateTest"]
        platforms["OperatingSystemConditionLeavesACiPlatformTest"]
        returns["OperatingSystemEarlyReturnTest"]
    end
    report["Rapport Surefire"]
    condition -->|"sauté, raison écrite"| report
    early -->|"réussi sans preuve"| report
    report --> reason
    condition --> platforms
    early -->|"refusé sur la source"| returns
```

Le rapport ne distingue pas un retour anticipé d'une preuve : seul un contrôle sur la source peut le refuser.

### Dans quel ordre le test du journal arrive-t-il à un verdict borné ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : aucune exigence nouvelle (D1)

```mermaid
flowchart TD
    A["Ouvrir le tube, attendre les écrivains"] --> B{"Un écrivain encore vivant ?"}
    B -- "oui" --> X["Échec : écrivain nommé"]
    B -- "non" --> C{"Compteurs vides ?"}
    C -- "non" --> Y["Échec : événement perdu"]
    C -- "oui" --> D["Lire une ligne par écrivain"]
    D --> E{"Délai de la méthode atteint ?"}
    E -- "oui" --> Z["Échec : délai dépassé"]
    E -- "non" --> F{"Messages = ensemble attendu ?"}
    F -- "non" --> W["Échec : messages en écart"]
    F -- "oui" --> V["Réussi"]
```

La lecture, seule étape qui peut attendre sans fin, vient après les deux vérifications qui expliquent une ligne manquante.

## Décisions

### D1 : Vérifier avant de lire, et borner la méthode

- **Nature :** [PROPOSITION]
- **Exigences servies :** aucune nouvelle ; preuve du comportement de `RotatingOperationalLogFile`
- **Choix :** l'ordre ci-dessus et `@Timeout(value = 60, unit = SECONDS, threadMode = SEPARATE_THREAD)`.
- **Alternatives écartées :** `@Timeout` par défaut, qui interrompt un fil que la lecture native n'écoute pas ; une lecture dans un fil
  dédié avec attente, qui réécrit ce que JUnit offre ; un délai global, hors périmètre.
- **Compromis :** le corps du test tourne sur un autre fil ; il ne dépend d'aucun état propre au fil.
- **ADR :** non concerné.

### D2 : Déclarer Windows par `@EnabledOnOs`

- **Nature :** [PROPOSITION], forme imposée par la capacité
- **Exigences servies :** `skipped-test-justification` › Un test propre à un système le déclare par une condition, jamais par un retour anticipé
- **Choix :** `@EnabledOnOs(value = OS.WINDOWS, disabledReason = …)` sur les deux méthodes ; retrait de `windows()` et de l'import devenu
  inutile ; la Javadoc de classe dit ce qui est prouvé où.
- **Alternatives écartées :** `Assumptions.assumeTrue`, refusé par `SkippedTestReasonGateTest` ; exécuter les hooks par PowerShell 7 sous
  Linux, un autre interpréteur que celui des réglages.
- **Compromis :** deux sauts visibles de plus sous Linux.
- **ADR :** non concerné.

### D3 : Refuser la forme sur le texte

- **Nature :** [PROPOSITION]
- **Exigences servies :** la même
- **Choix :** intention : « aucune source de test ne quitte une méthode sans valeur selon le système ». La cible est dans les sources de
  tous les modules, que `morpheus-architecture-tests` n'importe pas : le texte est la seule prise.
- **Alternatives écartées :** s'en tenir aux deux corrections, sans rien contre une troisième occurrence.
- **Compromis :** un booléen au nom neutre calculé ailleurs échappe au contrôle, comme un `switch`, un `catch` qui sort ou une condition dans une boucle ; la Javadoc et la page durable écrivent ces limites.
- **ADR :** non concerné.

## Écarts constatés

Aucun entre les constats et le code : les deux formes sont celles que l'audit décrit.

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Un test propre à un système le déclare par une condition, jamais par un retour anticipé | Retour anticipé hors de Windows ; Preuve enfermée dans une condition ; Choix d'une valeur selon le système | `OperatingSystemEarlyReturnTest` | écrite |
| idem | Test déclaré pour Windows, exécuté sous Linux | rapport Surefire de la jambe Linux, `SkippedTestReasonGateTest` | vérifiée |
| idem | Test déclaré pour Windows, exécuté sous Windows | `ClaudeHooksContractTest` sur la jambe Windows | annotée |
| — (D1) | événement perdu | violation plantée dans `RotatingOperationalLogFile`, sous Linux | exécutée |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/skipped-test-justification.md` : exigence, vue, traçabilité.
- `.claude/rules/testing.md` : une phrase sur le retour anticipé.

## Questions ouvertes

Aucune.
