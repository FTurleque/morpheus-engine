# Reprise d'une nocturne tombée sur l'infrastructure (`nightly-infrastructure-retry`)

Spec de référence : [`openspec/specs/nightly-infrastructure-retry/spec.md`](../../../openspec/specs/nightly-infrastructure-retry/spec.md)
· Relevé du 2026-12-28 sur `1ec85cced`, changement `2026-12-29-retry-a-nightly-lane-that-failed-on-infrastructure`.

## Objet et périmètre

Une nocturne échoue pour deux raisons qui donnent le même rouge : un verdict (test, budget M19, gate) ou une panne passagère de
l'infrastructure. Quand la première tentative n'a rencontré que des pannes reconnues, ses jobs en échec sont relancés une fois.
Un défaut n'est jamais effacé par une relance.

- **Acteurs** : la personne qui reçoit l'alerte ou attend une répétition de release ; GitHub Actions ; Maven Central.
- **Inclus** : [`nightly-retry.yml`](../../../.github/workflows/nightly-retry.yml), qui réagit à la fin de
  [`nightly.yml`](../../../.github/workflows/nightly.yml), et
  [`classify-nightly-failure.py`](../../../scripts/classify-nightly-failure.py), qui donne une cause à chaque job.
- **Exclus** : toute reprise de `ci.yml`, `security.yml`, `codeql.yml` et `release.yml` ; un test instable, qui se corrige.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Une nocturne tombée sur la seule infrastructure est relancée une fois | première tentative en échec, tous ses échecs reconnus : les jobs en échec sont relancés sur le même commit | `[EXIGENCE]` |
| R2 | Un verdict ou une cause inconnue n'est jamais relancé | un seul échec non reconnu, et l'exécution garde son rouge | `[EXIGENCE]` |
| R3 | Une panne d'infrastructure est reconnue à une signature observée | liste fermée, chaque signature nomme l'exécution qui la prouve | `[EXIGENCE]` |
| R4 | La décision de reprise est publiée et ne peut rien publier d'autre | résumé par job ; droit de relancer et de lire, aucun secret, aucun code de l'exécution jugée | `[EXIGENCE]` |

## Comportement détaillé

- **R1** `[EXISTANT VÉRIFIÉ]` : le job ne démarre que pour une exécution planifiée ou demandée, en échec, à sa tentative 1. Le
  script relit l'exécution avant de décider : une relance faite entre-temps par une personne arrête la reprise. La fin de la
  tentative 2 redéclenche le workflow, que sa condition arrête. Les jobs verts gardent leur résultat ; un job qui dépendait
  d'un job relancé s'exécute après lui.
- **R1, même commit** `[EXISTANT VÉRIFIÉ]` : une relance garde le `github.sha` de l'exécution. Chaque job de `nightly.yml` extrait ce
  commit, jamais une branche : `actions/checkout` avec `ref: ${{ github.ref }}` prendrait la tête que la branche a au moment de la
  relance. Le contrat refuse tout autre `ref`. Les jobs tournent donc sur une tête détachée, ce que chaque script de la lane
  accepte.
- **R2** `[EXISTANT VÉRIFIÉ]` : la reprise est tout ou rien, parce que la relance de GitHub porte sur tous les jobs en échec.
  Le job macOS, consultatif (`continue-on-error`), n'est ni un motif ni un obstacle, et le résumé le dit.
- **R3** `[EXISTANT VÉRIFIÉ]` : « 429 » seul ne prouve rien, un test du serveur attend ce statut. La signature du dépôt exige la
  ligne d'erreur de Maven sur un artefact de Maven Central, et l'absence de tout test démarré.
- **R4** `[EXISTANT VÉRIFIÉ]` : le job a `actions: write`, `checks: read` et `contents: read`. Il extrait la branche par défaut,
  jamais le commit jugé. Les journaux et les annotations passent par des fichiers ; aucun de leurs textes n'est recopié, et le
  nom d'un job perd les caractères que Markdown interprète. Une demande que GitHub refuse fait échouer le job avec son motif ;
  elle n'est pas répétée.
- **Séquences d'échappement** : un journal porte les séquences qui le colorent. Un `gh` récent ne l'écrit qu'avec
  `--allow-escape-sequences`, option qu'un `gh` plus ancien refuse : le workflow la donne au `gh` dont l'aide la cite. Le script
  retire ces séquences avant de chercher une signature, un test démarré ou un test en échec.

### Les causes

| Cause | Reconnue à | Relancée | Prouvée par |
|---|---|---|---|
| `INFRASTRUCTURE_RUNNER_LOST` | annotation « The hosted runner lost communication with the server », aucune étape en échec ; le journal manque, ou ne montre aucun test en échec | oui | job `158623082503` de l'exécution `51344224333` |
| `INFRASTRUCTURE_REPOSITORY_THROTTLED` | artefact non résolu, « HTTP Status: 429 » de Maven Central, aucun test démarré | oui | job `160945575096` de l'exécution `52052175512` |
| `VERDICT` | un test a démarré ; pour un runner perdu, un test a échoué | non | — |
| `UNKNOWN` | tout le reste : job coupé par sa limite de temps ou par une personne, journal illisible, erreur jamais vue | non | — |

Une nouvelle signature s'ajoute à `SIGNATURES` dans le script, avec l'exécution et le job qui la montrent et un extrait dans les
tests. D'ici là, la panne se relance à la main.

### Lire une alerte suivie d'un vert

GitHub signale l'échec de la première tentative dès qu'elle se termine, avant la reprise. Une alerte suivie d'une exécution verte
à la tentative 2 est donc une panne reprise, si le résumé de l'exécution « MORPHEUS Nightly retry » dit que la relance a été
demandée ; sinon, une personne l'a relancée. Ce résumé donne la cause de chaque job et le lien vers la tentative 1, dont les journaux restent consultables. Si l'exécution reste rouge, il nomme le job qui a empêché la
reprise. Quand la description de l'exécution ou de ses jobs est inexploitable, il dit « No decision » et le motif, et le job échoue.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (vue de composants, adaptation UML) | Qui juge une nocturne en échec ? | Distribution et CI | R1, R3, R4 | [ci-dessous](#qui-juge-une-nocturne-en-échec-) |
| Activité | flowchart (activité, adaptation UML) | Quand une nocturne en échec est-elle relancée ? | Distribution et CI | R1, R2, R3 | [ci-dessous](#quand-une-nocturne-en-échec-est-elle-relancée-) |

Non applicables : séquence (l'activité la remplace pour un workflow) ; classes, persistance, paquets (aucun code de production) ;
états (deux tentatives au plus, montrées par l'activité) ; cas d'utilisation (aucune surface publique) ; déploiement et contexte
(mêmes runners, aucun système de plus).

### Qui juge une nocturne en échec ?

Type : flowchart (vue de composants, adaptation UML) · Existant vérifié (`nightly-retry.yml`, `classify-nightly-failure.py`) ·
Exigences R1, R3, R4.

```mermaid
flowchart LR
    nightly["nightly.yml"]
    subgraph retry["nightly-retry.yml, sur la branche par défaut"]
        read["Lire les jobs, annotations et journaux"]
        classify["classify-nightly-failure.py"]
        request["Demander la relance"]
    end
    summary["Résumé de la reprise"]
    contract["NightlyRetryWorkflowContractTest"]
    nightly -->|"fin en échec, tentative 1"| read
    read -->|"fichiers"| classify
    classify -->|"cause de chaque job"| summary
    classify -->|"decision = retry"| request
    request -->|"jobs en échec, une fois"| nightly
    request -->|"accepté ou refusé"| summary
    contract -.->|"tient droits, condition et demande unique"| retry
```

Le script ne parle pas au réseau : le workflow lui fournit les fichiers.

### Quand une nocturne en échec est-elle relancée ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`classify-nightly-failure.py`) · Exigences R1, R2, R3.

```mermaid
flowchart TD
    A(["Fin d'une nocturne"]) --> B{"En échec, et première tentative ?"}
    B -->|"non"| N["Rien n'est relancé"]
    B -->|"oui"| C["Prendre chaque job en échec, hors job consultatif"]
    C --> L{"Job coupé avant sa fin ?"}
    L -->|"oui"| U["Cause inconnue"]
    L -->|"non"| D{"Runner perdu, sans étape en échec ?"}
    D -->|"oui"| K{"Le journal, s'il existe, montre un test en échec ?"}
    K -->|"oui"| V["Verdict"]
    K -->|"non"| I["Panne"]
    D -->|"non"| J{"Journal lisible ?"}
    J -->|"non"| U
    J -->|"oui"| E{"Un test a démarré ?"}
    E -->|"oui"| V
    E -->|"non"| F{"Artefact non résolu, statut 429 ?"}
    F -->|"oui"| I
    F -->|"non"| U
    I --> G{"Tous les jobs jugés sont des pannes ?"}
    V --> G
    U --> G
    G -->|"oui"| R["Résumé, puis relance unique"]
    G -->|"non"| S["Résumé avec la raison, aucune relance"]
```

Le doute ne devient jamais une panne : tout ce que la liste ne reconnaît pas laisse l'exécution rouge.

## Écarts et questions ouvertes

- **Preuve manquante (R1, R4)** : une reprise réelle et le droit du jeton de la demander se constatent après la fusion, `workflow_run`
  ne lisant que le fichier de la branche par défaut.
- **Pannes mêlées à un verdict** : l'exécution se relance à la main ; la reprise ne traite pas un job en panne à part.
- **Limite de lecture (R3)** : l'absence de test se juge aux textes de Surefire, `T E S T S` et `Tests run:`. Un job qui échoue sur
  un contrôle sans Surefire est `UNKNOWN`, donc non relancé.
- **Fréquence des refus 429** : l'archive Maven qu'un seul job écrit en réduit la cause
  ([page](maven-artifact-integrity.md#qui-écrit-larchive-maven-partagée-)) ; aucun seuil n'est posé.

## Traçabilité

Changement : `2026-12-29-retry-a-nightly-lane-that-failed-on-infrastructure`. CNF : `scripts/tests/test_classify_nightly_failure.py`. NRW :
[`NightlyRetryWorkflowContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/d2/NightlyRetryWorkflowContractTest.java).

| Exigence | Scénario | Conception ou diagramme | Preuve |
|---|---|---|---|
| R1 | Tous les échecs sont des pannes | activité ; D2 | CNF `test_a_refused_artifact_before_any_test_is_retried`, `test_the_failed_jobs_are_run_again_by_one_request` ; relance réelle **manuelle**, après la fusion |
| R1 | La tête de la branche a avancé | composants | NRW `#everyCheckoutOfTheNightlyWorkflowTakesTheCommitOfTheRun`, `#aCheckoutOfTheNightlyWorkflowThatFollowsABranchIsRefusedByName` ; tentative 2 après une avance réelle de `main` : **manuel** |
| R1 | La reprise échoue aussi | activité ; D2 | CNF `test_only_a_first_attempt_that_failed_is_retried` ; NRW `#aRetryThatCouldRepeatItselfOrRunForAnotherReasonIsRefused` |
| R1 | Exécution verte ou annulée | activité | mêmes méthodes |
| R1 | Répétition demandée | composants | NRW `#theRetryWorkflowCanRunAFailedNightlyRunAgainOnceAndNothingElse` (événements admis) ; CNF `test_a_lost_runner_is_retried_without_a_log` |
| R2 | Budget M19 manqué | activité ; D3 | CNF `test_a_verdict_is_never_retried` |
| R2 | Échecs mêlés | activité ; D3 | CNF `test_one_verdict_among_failures_of_the_infrastructure_prevents_the_retry` |
| R2 | Un test qui reçoit un 429 | activité ; D4 | CNF `test_a_verdict_is_never_retried`, `test_a_refused_artifact_after_a_test_result_stays_a_verdict` |
| R2 | Journal ou annotations illisibles | activité | CNF `test_an_unreadable_log_is_unknown_and_the_summary_says_so`, `test_annotations_that_are_not_what_github_returns_are_unreadable` |
| R2 | Runner perdu après un test en échec | activité | CNF `test_a_runner_lost_after_a_failed_test_is_a_verdict` |
| R3 | Runner perdu | activité ; D4 | CNF `test_a_lost_runner_is_retried_without_a_log`, `test_a_lost_runner_annotation_beside_a_failed_step_is_not_a_lost_runner` |
| R3 | Dépôt Maven qui refuse | activité ; D4 | CNF `test_a_refused_artifact_before_any_test_is_retried`, `test_the_escape_sequences_of_a_log_hide_neither_a_failure_nor_a_verdict` ; lecture du journal : `test_a_log_with_escape_sequences_is_read_whether_or_not_gh_asks_to_be_told_so`, NRW `#aLogRequestThatDoesNotAllowTheEscapeSequencesOfALogIsRefused` |
| R3 | Panne jamais observée | activité ; D4 | CNF `test_a_failure_never_seen_is_unknown` |
| R3 | Signature sans exécution | D4 | CNF `test_every_signature_names_the_run_that_proves_it` |
| R4 | Reprise lancée | composants | CNF `test_a_refused_artifact_before_any_test_is_retried` (résumé et lien vers la tentative 1) ; résumé réel **manuel**, après la fusion |
| R4 | Reprise refusée par GitHub | composants | CNF `test_a_refusal_of_github_fails_the_job_and_gives_its_reason` |
| R4 | Description inexploitable | composants | CNF `test_an_unusable_input_is_refused_without_a_decision`, `test_a_list_of_jobs_that_cannot_be_read_is_said_in_the_summary_from_the_first_command` |
| R4 | Droit de trop | composants | NRW `#aPermissionOrASecretTooManyIsRefusedByName`, `#everyOtherRequestThatCouldWriteIsRefused` |
| R4 | Journal hostile | composants | CNF `test_hostile_text_is_neither_run_nor_copied` ; NRW `#codeOrTextOfTheJudgedRunThatReachesAShellIsRefused` |

## Sources

- Règles de dépôt : `.claude/rules/build.md` (« Workflows CI »), `.claude/rules/security.md` (« Chaîne d'approvisionnement CI »).
- Pages liées : [`maven-artifact-integrity.md`](maven-artifact-integrity.md), [`release-gate-rehearsal.md`](release-gate-rehearsal.md),
  [`gate-reachability.md`](gate-reachability.md), [`BUILD_AND_TEST.md`](../BUILD_AND_TEST.md#reprise-dune-nocturne-tombée-sur-linfrastructure).
