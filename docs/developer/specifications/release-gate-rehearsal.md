# Répétition du gate d'installeur avant le tag (`release-gate-rehearsal`)

Spec de référence : [`openspec/specs/release-gate-rehearsal/spec.md`](../../../openspec/specs/release-gate-rehearsal/spec.md)
· Changement archivé `2026-12-26-rehearse-the-tag-time-installer-gate-before-tagging`
· Relevé du 2026-12-25 sur `c9fbca773`.
· Relevé de R4 et de ses deux vues : 2026-12-28, changement `2026-12-28-keep-a-waiting-release-rehearsal-in-the-queue`.

## Objet et périmètre

Un tag de release est immuable : un refus du gate d'installeur sur le tag consomme un numéro de version. La répétition de
release exécute donc ce gate avant que le tag existe, tel que le workflow de release l'exécute.

- **Acteurs** : mainteneur qui crée le tag ; workflows `nightly.yml` et `release.yml` ; suite d'architecture.
- **Inclus** : le job `release-rehearsal` de [`nightly.yml`](../../../.github/workflows/nightly.yml), le job
  `windows-release` de [`release.yml`](../../../.github/workflows/release.yml), la procédure
  [`RELEASE_QUALIFICATION.md`](../../project/validation/RELEASE_QUALIFICATION.md).
- **Exclus** : l'installation de l'asset publié sur une machine propre et l'installeur complet lancé depuis PowerShell 7, que
  prouve l'[essai de l'installeur publié](published-installer-trial.md) après la publication ; la signature de release,
  l'attestation et la publication.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | La répétition de release exécute le gate d'installeur du tag | `validate-m28.ps1` sur Windows, mêmes arguments, version du POM ; un refus fait échouer la répétition | `[EXIGENCE]` |
| R2 | L'invocation du gate ne diverge pas entre la répétition et la release | le build compare la commande et l'interpréteur, et nomme les deux fichiers et l'écart | `[EXIGENCE]` |
| R3 | Un tag de release suit une répétition verte du même commit | la procédure l'exige ; le relevé nomme l'exécution et les deux commits | `[EXIGENCE]` |
| R4 | Une répétition demandée n'est ni annulée ni remplacée par une autre exécution | un groupe de concurrence par exécution demandée, un groupe commun pour les exécutions planifiées ; le build refuse le même groupe pour les deux | `[EXIGENCE]` |

## Comportement détaillé

- **R1** `[EXISTANT VÉRIFIÉ]` : l'étape du gate tourne chaque nuit et sur `workflow_dispatch`, sous Windows PowerShell. Elle
  précède le build répété, comme sur un tag : une machine où rien n'a été installé, et aucune étape antérieure dont l'échec
  la ferait sauter. Le checkout prend le commit de l'exécution, y compris à une relance
  ([page](nightly-infrastructure-retry.md)), et tout l'historique (`fetch-depth: 0`), ce qui fournit `origin/main` à `-BaseRef`. Le
  relevé `validation-output/m28/validation-summary.txt` nomme le gate, le commit, la base et la version, et dit si
  l'installeur a été construit (`installer=True`) ; il est téléversé même quand une étape suivante échoue. Un gate refusé
  n'écrit pas de relevé : son motif est dans le journal de l'étape.
- **R2** `[EXISTANT VÉRIFIÉ]` : `ReleaseGateRehearsalContractTest` lit l'étape qui lance le gate dans chacun des deux jobs, et
  refuse un fichier où il n'en trouve pas exactement une. Il compare les arguments, la valeur de `-Version` neutralisée, et
  toutes les clés de l'étape sauf son nom, sa condition et son script : `shell`, mais aussi une clé `env` ajoutée d'un seul
  côté. La version doit venir d'une variable, et la ligne qui suit le gate doit échouer sur son code de sortie.
- **R2, suite** : le même contrat refuse ce qui rendrait la répétition muette : un déclencheur retiré, une condition autre que
  `runner.os == 'Windows'`, `continue-on-error`, le gate placé après le build, un relevé téléversé seulement en cas de
  succès.
- **R3** `[EXISTANT VÉRIFIÉ]` : à partir de la version qui suit 1.2.4, le contrat refuse un relevé
  `VALIDATION_RELEASE_<version>.md` sans les lignes `commit`, `répétition` et `commit répété`. L'égalité des deux commits
  et le verdict de l'exécution se vérifient à la revue.
- **R4** `[EXISTANT VÉRIFIÉ]` : GitHub Actions ne garde par défaut qu'une exécution en attente par groupe de concurrence, et
  l'annule quand une autre du même groupe arrive
  ([documentation](https://docs.github.com/en/actions/how-tos/write-workflows/choose-when-workflows-run/control-workflow-concurrency)) ;
  `cancel-in-progress: false` ne protège que celle qui tourne. Le groupe de `nightly.yml` dépend donc de l'événement :
  `schedule` pour une exécution planifiée, `github.run_id` pour une exécution demandée. Cet identifiant est unique et une
  relance le garde. Une répétition demandée démarre sans attendre la nocturne, et les deux peuvent occuper des runners en même
  temps : ses jobs peuvent attendre un runner libre. Entre exécutions planifiées, la plus récente remplace celle qui attend.
- **R4, suite** : le contrat refuse un groupe commun aux deux événements, un groupe par commit, que la nocturne et la répétition
  de la tête de `main` partageraient, un groupe par exécution pour le cron, `cancel-in-progress: true`, un bloc absent et un
  groupe déclaré par un job.

### Qui exécute le gate, et comment

| Workflow | Job | Commande | Quand |
|---|---|---|---|
| `ci.yml` | `verify` (Windows) | `validate-m28.ps1 -Version <version>` | push sur `main`, pull request non documentaire |
| `nightly.yml` | `release-rehearsal` (Windows) | `validate-m28.ps1 -Version <version> -BaseRef origin/main` | chaque nuit, à la demande |
| `nightly.yml` | `windows-validators`, cible `r3` | par le dispatcher, puis `validate-r3.ps1`, avec la base `origin/main` | chaque nuit, à la demande |
| `release.yml` | `windows-release` | `validate-m28.ps1 -Version <version> -BaseRef origin/main` | tag `v*` |

La cible `r3` lance le même script, mais à travers deux scripts de plus et sans contrat qui la lie à la release ; elle refuse
aussi une branche qui modifie un workflow. Elle ne remplace pas la répétition.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (vue de composants, adaptation UML) | Quel workflow exécute quel gate ? | Distribution et CI | R1, R2 | [ci-dessous](#quel-workflow-exécute-quel-gate-) |
| Activité | flowchart (activité, adaptation UML) | Par quelles étapes un commit devient-il une release ? | Distribution et CI | R1, R2, R3 | [ci-dessous](#par-quelles-étapes-un-commit-devient-il-une-release-) |
| Composants | flowchart (vue de composants, adaptation UML) | Quel événement va dans quel groupe ? | Distribution et CI | R4 | [ci-dessous](#quel-événement-va-dans-quel-groupe-) |
| Activité | flowchart (activité, adaptation UML) | Que devient une exécution qui arrive pendant qu'une autre tourne ? | Distribution et CI | R4 | [ci-dessous](#que-devient-une-exécution-qui-arrive-pendant-quune-autre-tourne-) |

Non applicables : séquence (la vue d'activité la remplace pour un workflow) ; classes, états, persistance, paquets (aucun code
de production) ; cas d'utilisation (aucune surface publique) ; déploiement et contexte (mêmes runners, aucun système de plus).

### Quel workflow exécute quel gate ?

Type : flowchart (vue de composants, adaptation UML) · Existant vérifié (`ci.yml`, `nightly.yml`, `release.yml`) ·
Exigences R1, R2.

```mermaid
flowchart LR
    subgraph wf["Workflows"]
        ci["ci.yml : verify (Windows)"]
        night["nightly.yml : release-rehearsal"]
        rel["release.yml : windows-release"]
    end
    subgraph gates["Validateurs"]
        m28["validate-m28.ps1"]
        m28b["validate-m28.ps1 -BaseRef origin/main"]
        m20["validate-m20"]
    end
    contrat["ReleaseGateRehearsalContractTest"]
    ci --> m28
    night --> m28b
    night --> m20
    rel --> m28b
    contrat -.->|"compare"| night
    contrat -.->|"compare"| rel
```

### Par quelles étapes un commit devient-il une release ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`RELEASE_QUALIFICATION.md`, `release.yml`) · Exigences R1, R2,
R3.

```mermaid
flowchart TD
    c(["Commit candidat sur main"]) --> r["Répétition par workflow_dispatch sur ce commit"]
    r --> v{"Gate du tag accepté ?"}
    v -->|"non"| fix["Corriger sur main, aucun tag créé"]
    fix --> c
    v -->|"oui"| tag["Créer le tag vX.Y.Z sur ce commit"]
    tag --> rel["Workflow de release : même gate, puis build, attestation, publication"]
    rel --> q["Relevé de qualification : exécution de la répétition et commit nommés"]
```

La boucle de correction ne consomme aucun numéro de version.

### Quel événement va dans quel groupe ?

Type : flowchart (vue de composants, adaptation UML) · Existant vérifié (`concurrency` de `nightly.yml`) · Exigence R4.

```mermaid
flowchart LR
    cron["schedule"]
    manual["workflow_dispatch"]
    subgraph nightly["nightly.yml"]
        shared["Groupe commun : morpheus-nightly-schedule"]
        own["Groupe propre : morpheus-nightly-run_id"]
        rehearsal["Jobs release-rehearsal"]
    end
    contract["ReleaseGateRehearsalContractTest"]
    cron --> shared
    manual --> own
    shared --> rehearsal
    own --> rehearsal
    contract -.->|"lit le bloc concurrency"| nightly
```

Les deux déclencheurs lancent les mêmes jobs ; seul le groupe diffère.

### Que devient une exécution qui arrive pendant qu'une autre tourne ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`concurrency` de `nightly.yml`, règle de concurrence de
GitHub Actions) · Exigence R4.

```mermaid
flowchart TD
    A(["Nouvelle exécution"]) --> B{"Événement = schedule ?"}
    B -->|"non"| C["Démarre dans son propre groupe"]
    B -->|"oui"| D{"Une exécution planifiée tourne ?"}
    D -->|"non"| E["Démarre"]
    D -->|"oui"| F["Attend, sans annuler celle qui tourne"]
    F --> G{"Une autre planifiée arrive avant la fin ?"}
    G -->|"oui"| H["Annulée, remplacée par la plus récente"]
    G -->|"non"| E
```

Le remplacement ne subsiste qu'entre exécutions planifiées, où la plus récente vaut mieux.

## Écarts et questions ouvertes

- **Durée** : la limite de `release-rehearsal` et celle de `windows-release` valent deux fois la durée attendue la plus longue,
  arrondie à la dizaine ; la mesure est dans le commentaire au-dessus de chaque clé. La part des scénarios de mise à jour
  interrompue y est estimée, à remplacer par les premières exécutions.
- **Preuve manquante (R1)** : l'exécution du gate par la répétition sur un runner, installeurs compris, se constate après la
  fusion.
- **R3 reste une règle de procédure** : rien n'empêche techniquement de créer un tag sans répétition. Une vérification dans
  `release.yml` arriverait trop tard, le tag étant déjà consommé.
- **Limite de preuve (R4)** : le build tient le texte de la clé, pas la file de GitHub. Deux lancements manuels rapprochés de
  `nightly.yml`, lus par `gh run list`, se vérifient après la fusion.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Répétition sur un commit de main | activité ; D1 | `2026-12-26-rehearse-the-tag-time-installer-gate-before-tagging` | [`ReleaseGateRehearsalContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m20/ReleaseGateRehearsalContractTest.java)`#nothingSwitchesTheRehearsedGateOffOrHidesItsVerdict`, `#aRehearsalThatCanSkipOrMaskTheGateIsRefused` ; exécution réelle **manuelle**, après la fusion |
| R1 | Répétition verte | idem | idem | commande de l'étape exécutée hors installeur sur le poste, voir `tasks.md` 2.3 ; exécution complète **manuelle**, après la fusion |
| R2 | Argument ajouté à la release seule | composants ; D2 | idem | `#anInvocationThatDivergesIsRefusedAndNamesBothWorkflows` |
| R2 | Interpréteur différent | idem | idem | même méthode |
| R2 | Invocations alignées | idem | idem | `#theRehearsalRunsTheInstallerGateExactlyAsTheReleaseDoes` |
| R3 | Relevé de qualification | activité ; D3 | idem | `#aQualificationRecordNamesTheRehearsalOfTheTaggedCommit`, `#aRecordThatDoesNotNameItsRehearsalIsRefused` ; le prochain relevé est **manuel** |
| R3 | Commit différent | idem | idem | les deux lignes de commit sont exigées par les mêmes méthodes ; leur comparaison est **manuelle** |
| R4 | Le cron arrive pendant une répétition | composants, activité ; D1 | `2026-12-28-keep-a-waiting-release-rehearsal-in-the-queue` | clé tenue par `#aRequestedRehearsalOwnsItsConcurrencyGroupAndScheduledRunsShareOne` ; exécution réelle **manuelle**, après la fusion |
| R4 | Deux répétitions demandées | idem | idem | même méthode ; deux lancements rapprochés, **manuels**, après la fusion |
| R4 | Deux exécutions planifiées | activité ; D1 | idem | même méthode pour le groupe commun et `cancel-in-progress: false` ; l'attente relève de la règle de GitHub, aucun test ne l'exécute |
| R4 | Groupe commun réintroduit | composants ; D1 | idem | `#aConcurrencyThatCanCancelARequestedRehearsalIsRefused` |

## Sources

- Procédure : [`RELEASE_QUALIFICATION.md`](../../project/validation/RELEASE_QUALIFICATION.md) ; origine :
  [`VALIDATION_RELEASE_1.2.4.md`](../../project/validation/VALIDATION_RELEASE_1.2.4.md), « Chemin parcouru avant le tag ».
- Pages liées : [`gate-reachability.md`](gate-reachability.md), [`workflow-job-time-limit.md`](workflow-job-time-limit.md),
  [`release-attestation-isolation.md`](release-attestation-isolation.md), [`published-installer-trial.md`](published-installer-trial.md),
  [`BUILD_AND_TEST.md`](../BUILD_AND_TEST.md#répétition-de-la-release).
