# ADR-0049 — Couverture task → requirement et gap explicite d'acceptance coverage

> **Archivée.** Cette décision est consolidée dans [ADR-0124](../../../architecture/adr/ARCH-0124-qualite-findings-et-faits-tri-etat.md). Ce texte n'est plus en vigueur et n'est pas tenu à jour.

> Lecture : à lire avec [ADR-0081](../../../architecture/adr/DATA-0081-first-class-acceptance-verification-evidence.md) (le critère d'acceptation y devient un type du modèle) et [ADR-0108](0108-a-response-says-what-it-could-not-observe.md) (le ratio d'une population vide). (note éditoriale du 21 octobre 2026 : le texte de la décision n'est pas modifié)

- Statut : **Remplacée par ADR-0124**
- Date : 23 juillet 2026
- Dépend de : ADR-0037, ADR-0038, ADR-0039, ADR-0044, ADR-0048
- Portée : M6-S2, qualité des `ImplementationTask` et capacité d'acceptance coverage

## Contexte

M6-S1 est validée et intégrée :

```text
merge = 5b0984ec7777eabb6f2d1417b4c900c08a038947
gate  = 234/234 PASS
```

M6-S2 doit détecter les tâches d'implémentation qui ne sont reliées à aucun requirement pertinent et rendre explicite l'impossibilité actuelle de mesurer une couverture d'acceptance criteria sans inventer de concept métier.

Le modèle existant impose :

```text
ImplementationTask -> ChangeId
```

mais M4 ne dérive pas de relation `ImplementationTask -> Requirement`.

Les requirements affectés par un changement sont explicitement représentés par des liens persistés :

```text
Change --AFFECTS--> Requirement
```

Par ailleurs :

```text
ProviderCapability.READ_ACCEPTANCE_CRITERIA existe
```

mais le modèle normalisé/persisté production ne contient pas encore de type `AcceptanceCriterion`.

Donc l'invariant suivant reste bloquant :

```text
Scenario != AcceptanceCriterion
```

## Décision

Étendre la couche `application.quality` avec :

```text
TaskRequirementCoverage
TaskQualityService
AcceptanceCoverageStatus
AcceptanceCoverageAssessment
AcceptanceQualityService
```

et étendre `QualityFindingCode` avec :

```text
IMPLEMENTATION_TASK_WITHOUT_REQUIREMENT
ACCEPTANCE_COVERAGE_UNAVAILABLE
```

Aucune nouvelle entité métier, persistance ou relation de trace n'est créée.

## Couverture des ImplementationTask

Population analysée :

```text
SnapshotBusinessContent.tasks
snapshot publié ACTIVE ou RETIRED
```

Pour une task `T` :

```text
T.changeId = C
```

`T` est couverte si le snapshot contient au moins un lien persisté :

```text
Change(C) --AFFECTS--> Requirement(R)
```

et si `R` possède une occurrence `RequirementVersionRecord` `CURRENT` dans le même snapshot.

Aucun `TraceabilityLink` `Task -> Requirement` n'est synthétisé.

Une task est non couverte si aucun `Requirement CURRENT` ne peut être atteint par ce mécanisme structurel.

```text
AFFECTS -> CURRENT          = couvert
AFFECTS -> PROPOSED only    = non couvert
AFFECTS -> cible absente    = non couvert
aucun AFFECTS               = non couvert
```

Calcul :

```text
totalTasks
coveredTasks
uncoveredTasks
coverageRatio = covered / total
```

Pour `totalTasks = 0` :

```text
coverageRatio = 1.0
```

## Finding task

Chaque task non couverte produit :

```text
code = IMPLEMENTATION_TASK_WITHOUT_REQUIREMENT
severity = WARNING
evidenceKind = DETERMINISTIC
subject = TraceabilityEntityRef(IMPLEMENTATION_TASK, taskId)
confidence = empty
evidenceIds = task.provenance.evidenceId
```

Les détails conservent au minimum :

```text
taskId
changeId
snapshotId
```

La finding ne prétend pas que le changement est sans requirement au sens absolu : elle affirme uniquement qu'aucun `AFFECTS -> Requirement CURRENT` n'est publié pour ce change dans le snapshot analysé.

## Acceptance coverage

Le statut S2 est explicite :

```text
AcceptanceCoverageStatus.UNAVAILABLE_IN_NORMALIZED_MODEL
```

Tant qu'aucun `AcceptanceCriterion` normalisé/persisté n'existe, MORPHEUS ne calcule :

```text
ni acceptance criteria count
ni verified count
ni coverage ratio
```

Il ne transforme jamais un `Scenario` en `AcceptanceCriterion`.

`AcceptanceQualityService` retourne une `AcceptanceCoverageAssessment` snapshot-scoped avec le statut ci-dessus et des findings déterministes par `Specification` :

```text
code = ACCEPTANCE_COVERAGE_UNAVAILABLE
severity = WARNING
evidenceKind = DETERMINISTIC
subject = TraceabilityEntityRef(SPECIFICATION, specificationId)
confidence = empty
evidenceIds = specification.provenance.evidenceId
```

Le finding signifie : **la couverture d'acceptance ne peut pas être évaluée avec le modèle normalisé courant**. Il ne signifie pas que la source ne contient nécessairement aucun critère.

## Snapshot policy

```text
active(projectId) -> ACTIVE uniquement
snapshot(snapshotId) -> ACTIVE ou RETIRED uniquement
BUILDING / VALIDATING / READY / FAILED rejetés
```

L'absence de snapshot ACTIVE reste distincte d'un rapport vide.

## Déterminisme

- tasks triées par `TaskId` ;
- requirements `CURRENT` résolus dans le même snapshot ;
- findings triées selon l'ordre canonique `QualityFinding` ;
- résultat identique Memory / SQLite ;
- reopen SQLite identique.

## Frontières

M6-S2 ne fait pas :

```text
nouvelle relation Task -> Requirement
inférence textuelle
fuzzy matching
semantic search
LLM
conversion Scenario -> AcceptanceCriterion
persistance de finding
nouvelle migration
modification du provider
change completeness
lifecycle blockers
```

## Preuves validées

`TaskAcceptanceQualityContractTest` : **7/7 PASS**.

Les preuves couvrent :

- task couverte via `task.changeId` + `Change --AFFECTS--> Requirement CURRENT` ;
- task non couverte -> finding déterministe ;
- AFFECTS vers requirement PROPOSED uniquement ne couvre pas la task ;
- AFFECTS vers cible absente/non résolue ne couvre pas la task ;
- zero task -> 100 % ;
- ACTIVE par défaut ;
- RETIRED explicite autorisé ;
- READY rejeté ;
- absence ACTIVE distincte d'une population vide ;
- Memory == SQLite ;
- SQLite reopen ;
- acceptance status explicite `UNAVAILABLE_IN_NORMALIZED_MODEL` ;
- aucun type production `AcceptanceCriterion` ;
- aucun `Scenario` converti.

Gate local Windows complet :

```text
TaskAcceptanceQualityContractTest        7/7 PASS
Architecture tests                    114/114 PASS
TOTAL                                 241/241 PASS
Failures                                0
Errors                                  0
Skipped                                 0
BUILD SUCCESS
Total time                            18.871 s
Finished at                2026-07-23T22:08:29+02:00
```

Warnings connus non bloquants uniquement : Xerial SQLite/JDK restricted native access et SLF4J NOP.

Head de code effectivement testé :

```text
10c1313fbdbab2abcfb53a71a2d610dcc6167614
```

## Acceptation

**Acceptée — M6.**

La couverture task → requirement et le gap d'acceptance sont déterministes, snapshot-scoped et backend-neutral, sans relation ni critère synthétique.
