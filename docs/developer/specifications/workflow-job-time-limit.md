# Limite de durée de chaque job de workflow (`workflow-job-time-limit`)

Spec de référence : [`openspec/specs/workflow-job-time-limit/spec.md`](../../../openspec/specs/workflow-job-time-limit/spec.md)
· Changement : archive `2026-12-15-bound-every-workflow-job-in-time`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Aucun job d'un workflow GitHub Actions du dépôt ne peut retenir un runner, ni un check requis, jusqu'à la limite par
défaut de la plateforme (360 minutes). Chaque job déclare sa propre limite, et un test du build refuse un job qui n'en
déclare pas.

- **Acteurs** : mainteneur qui écrit ou change un workflow ; build (suite d'architecture) ; GitHub Actions.
- **Inclus** : tout job de tout `*.yml` de `.github/workflows/`, dont la clé `timeout-minutes` se lit au niveau du job.
- **Exclus** : la valeur de chaque limite, qui se requalifie sur mesure ; un job qui appelle seulement un workflow
  réutilisable (`uses:` au niveau du job), où GitHub Actions n'accepte pas la clé.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Every job of a workflow SHALL declare its own time limit | `timeout-minutes` au niveau du job, dans chaque workflow ; le refus nomme le fichier et le job | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` ([`AuditHardeningWorkflowContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m21/AuditHardeningWorkflowContractTest.java)`#everyJobOfEveryWorkflowDeclaresItsOwnTimeLimit`, [`WorkflowText`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/WorkflowText.java)).

- **Lecture** : la méthode lit chaque `*.yml` de `.github/workflows/`, coupe la section `jobs:` en jobs (clés indentées de
  deux espaces), ignore un job dont `uses:` est au niveau du job, et exige une ligne `timeout-minutes:` au niveau du job
  (quatre espaces), jamais dans une étape. Le refus énumère tous les jobs fautifs en une fois.
- **Garde contre la règle vide** : un workflow dont la coupe ne donne aucun job est refusé, et la méthode refuse de
  conclure si elle n'a lu aucun job. Un workflow ajouté est lu sans toucher au test.
- **Valeur de `verify`** : le job `verify` de [`ci.yml`](../../../.github/workflows/ci.yml) porte une limite commune aux
  deux voies, fixée à deux fois le maximum de la voie la plus lente arrondi à la dizaine ; la mesure et sa date sont dans
  le commentaire au-dessus de la clé.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Activité | flowchart (activité, adaptation UML) | Quel job de workflow est refusé ? | Gates et preuves ; Distribution et CI | R1 | [ci-dessous](#quel-job-de-workflow-est-refusé-) |

Non applicables : composants (une classe de test lit un dossier) ; séquence (gate statique, remplacée par l'activité) ; classes (aucun type de production) ; états (un job déclare sa limite ou non) ; persistance (aucune table) ; paquets (aucune frontière de module) ; cas d'utilisation (aucune surface publique) ; déploiement (des runners hébergés, sans processus MORPHEUS) ; contexte (GitHub Actions applique la limite, le test ne lit que le texte).

### Quel job de workflow est refusé ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`AuditHardeningWorkflowContractTest`, `WorkflowText`) · Exigence R1.

```mermaid
flowchart TD
    F["Chaque *.yml de .github/workflows"] --> J{"Au moins un job lu<br/>sous jobs: ?"}
    J -- "non" --> X1["Échec : has no job the cut can read"]
    J -- "oui" --> U{"uses: au niveau du job ?"}
    U -- "oui" --> I["Hors règle : workflow réutilisable"]
    U -- "non" --> T{"timeout-minutes: au niveau du job,<br/>pas d'une étape ?"}
    T -- "oui" --> OK["Job borné"]
    T -- "non" --> X2["Faute : fichier / job"]
    F -. "aucun job dans aucun fichier" .-> X3["Échec : the rule is vacuous"]
```

Toutes les fautes sont rendues en un seul échec. Le niveau se lit à l'indentation : une limite d'étape ne borne ni les autres
étapes ni l'attente entre elles. L'exemption du workflow réutilisable est prouvée par
`WorkflowTextTest#aJobThatOnlyCallsAReusableWorkflowIsRecognised`.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **Mesure du job, pas de l'étape** : le commentaire de l'étape M28 de `ci.yml` mesure une étape de la
  voie Windows ; la limite du job se fonde sur la durée du job entier (checkout, Java et téléversement compris), relevée
  sur les runs réussis du 15/11/2026 au 14/12/2026.
- **Écart avec la conception** : la conception attendait une limite d'environ 60 minutes ; la voie Windows a atteint
  38,1 minutes, donc la règle de deux fois le maximum arrondi à la dizaine donne 80.
- **Indentation** : un workflow écrit avec une autre indentation que deux espaces pour les jobs échapperait à la coupe ;
  la garde contre la règle vide le refuse, faute de job lu.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | The required verification job is bounded | organigramme ; D1 | archive `2026-12-15-bound-every-workflow-job-in-time` | clé `timeout-minutes` du job `verify` de `ci.yml`, contrôlée par `AuditHardeningWorkflowContractTest#everyJobOfEveryWorkflowDeclaresItsOwnTimeLimit` ; dépassement non provoqué |
| R1 | A job without a limit is refused | organigramme ; D2 | idem | `AuditHardeningWorkflowContractTest#everyJobOfEveryWorkflowDeclaresItsOwnTimeLimit` (rouge avant la clé, nomme `ci.yml / verify` ; violation plantée sur `security.yml`, nomme `security.yml / dependency-check`) |
| R1 | A limit declared on a step only is not enough | organigramme ; D2 | idem | [`WorkflowTextTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/WorkflowTextTest.java)`#aTimeLimitCountsOnlyAtTheLevelOfTheJob` |
| R1 | A new workflow is covered without editing the test | organigramme ; D2 | idem | même méthode de contrat, qui énumère le dossier ; `WorkflowTextTest#aWorkflowWithoutAJobsSectionYieldsNoJobSoTheCallerCanRefuseIt` pour la garde |

## Sources

- Règle de dépôt : `.claude/rules/architecture-enforcement.md` (assertion textuelle sur un `.yml`).
- Pages liées : [`single-integration-branch.md`](single-integration-branch.md), [`vulnerability-feed-freshness.md`](vulnerability-feed-freshness.md).
