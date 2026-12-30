# Proposition : faire échouer ou sauter visiblement deux tests muets

## Why

Deux tests rendent un signal trompeur. `RotatingOperationalLogFileTest#writersWaitingForASlowFileLeaveTheCarriersToTheOthers`
lit un tube nommé une fois par écrivain, sans délai : un enregistrement perdu, le défaut qu'il doit signaler, le bloque jusqu'à la
limite du job au lieu de le faire échouer (AUD-TST-39). Deux méthodes de `ClaudeHooksContractTest` sortent dès la première
ligne hors de Windows : le rapport Linux les compte comme réussies alors que rien n'y est vérifié (AUD-TST-40).

## What Changes

- Le test du journal vérifie d'abord que chaque écrivain a fini et qu'aucun événement n'est compté perdu, puis lit le tube ; toute
  la méthode est bornée et l'ensemble exact des messages est comparé.
- Les deux tests des hooks déclarent leur système par `@EnabledOnOs`, avec la raison, et perdent leur retour anticipé.
- Un contrôle de la suite refuse un nouveau retour anticipé conditionné par le système dans une source de test.

## Type et parties touchées

Type : outillage (tests). Parties : Gates et preuves ; Socle applicatif (test seul).

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities

- `skipped-test-justification` : un test propre à un système le déclare par une condition, jamais par un retour anticipé (ADDED).

Le bornage du test du journal n'ajoute pas d'exigence : le comportement du journal ne change pas, seule la preuve est corrigée.

## Périmètre et exclusions

**Inclus :** les deux classes de test, un contrôle textuel, la page durable `skipped-test-justification`.

**Exclus :**
- Un délai global pour toute la suite (`junit.jupiter.execution.timeout`) : il toucherait les tests longs sans mesure.
- Le code de `RotatingOperationalLogFile` et des hooks, inchangé.
- L'exécution des hooks sous Linux : ils sont lancés par Windows PowerShell.

## Acteurs et surfaces concernés

Personnes qui lisent un rapport de tests ou une jambe de CI. Aucune surface CLI, MCP ou HTTP.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| `readLine` attend sans borne, le lecteur tenant lui-même le tube ouvert en écriture | existant vérifié | la méthode citée, bloc `finally` ; blocage reproduit par l'audit (AUD-TST-39) |
| L'assertion sur les compteurs vient après la lecture | existant vérifié | la même méthode, dernière ligne |
| Deux méthodes passent sans assertion hors de Windows | existant vérifié | `ClaudeHooksContractTest#theEditingHookTellsTheModelThatAGovernanceFileChanged`, `#assertVerdict` |
| Ce sont les deux seuls retours anticipés de cette forme | existant vérifié | recherche dans tous les `src/test/java`, 27/12/2026 |
| Délai de la méthode : 60 secondes | proposition à valider | plus que la somme des attentes que le test s'accorde (2 s, 0,2 s, 5 s, 30 s) |

## Impact

- `morpheus-application` (test) et `morpheus-architecture-tests`. Aucun code de production, aucun contrat, aucune rupture.
- Sous Linux, deux sauts de plus, publiés par les validateurs ; un test sauté reste une exécution du rapport, donc les ratchets de
  présence ne baissent pas.
- ADR : non concerné.

## Questions ouvertes

Aucune.
