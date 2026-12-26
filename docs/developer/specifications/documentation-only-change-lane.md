# Voie courte d'une pull request de documentation seule (`documentation-only-change-lane`)

Spec de référence : [`openspec/specs/documentation-only-change-lane/spec.md`](../../../openspec/specs/documentation-only-change-lane/spec.md)
· Changement archivé `2026-12-26-run-a-short-lane-for-documentation-only-pull-requests`
· Relevé du 2026-12-25 sur `2e0ca72a8`.

## Objet et périmètre

Une pull request qui ne change que de la documentation ne construit ni n'installe les deux installeurs Windows : sur la
jambe Windows de `ci.yml`, `clean verify` remplace le gate M28. Tout le reste de la CI est le même.

- **Acteurs** : auteur d'une pull request ; workflow `ci.yml` ; protection de la branche `main`.
- **Inclus** : [`config/documentation-only-paths.txt`](../../../config/documentation-only-paths.txt),
  [`scripts/classify-pull-request-lane.py`](../../../scripts/classify-pull-request-lane.py), les étapes de la jambe Windows
  du job `verify`.
- **Exclus** : `security.yml` et `codeql.yml`, sans voie courte ; toute réduction de la CI d'une pull request de code.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Une pull request de documentation seule exécute la voie courte | réacteur complet sur les deux systèmes, sans le gate M28 ; les contrôles requis gardent leur nom et rendent un verdict | `[EXIGENCE]` |
| R2 | Le classement d'une pull request échoue fermé | fichier hors liste, comparaison impossible ou vide, autre événement : voie complète | `[EXIGENCE]` |
| R3 | La liste des chemins documentaires est déclarée une fois et gardée | un seul fichier ; le build refuse un chemin exécuté, public ou lu par le gate M28 | `[EXIGENCE]` |

## Comportement détaillé

Ce que chaque voie exécute, dans le job `verify` :

| Jambe | Voie complète | Voie courte |
|---|---|---|
| `exact-head (ubuntu-latest)` | `validate-m21.sh`, tests des scripts, couverture différentielle | la même chose |
| `exact-head (windows-latest)` | tests des scripts, `validate-m28.ps1` | tests des scripts, `.\mvnw.cmd -B -ntp clean verify` |

- **R1** `[EXISTANT VÉRIFIÉ]` : la voie courte garde `clean verify` sur Linux et sur Windows
  ([ADR-0133](../../architecture/adr/GEN-0133-toolchain-java-21-et-maven-wrapper.md), point 4). Elle omet, avec le gate M28,
  les contrôles propres à `validate-r2.ps1` et `validate-m27.ps1`, le gestionnaire de clients MCP, la mise à jour
  transactionnelle, le portable et les deux installeurs. Le job n'est jamais sauté : seules ses étapes sont conditionnées. Un
  filtre `paths` sur le déclencheur laisserait le contrôle requis en attente et bloquerait la fusion.
- **R2** `[EXISTANT VÉRIFIÉ]` : le script compare `<base>...HEAD`, c'est-à-dire ce que la pull request change depuis son
  ancêtre commun avec le commit de base de l'événement, sans détection de renommage : un script déplacé dans `docs/` est vu
  à son ancien chemin. La liste est lue au commit de base : une pull request n'est pas jugée par la liste qu'elle élargit.
  Une base mal formée ou inconnue, une liste absente, vide ou portant un motif non compris, une comparaison refusée ou sans
  fichier donnent la voie complète, et le journal en dit la raison. Si le script ne tourne pas, sa sortie reste vide et
  l'étape M28, conditionnée par « autre que `documentation-only` », s'exécute.
- **R3** `[EXISTANT VÉRIFIÉ]` : la liste admet `docs/`, `openspec/` et les pages Markdown de la racine, et en retire les
  contrats OpenAPI, les règles Archgate (`.rules.ts`) et les pages que lit le gate M28. Le contrat relève ces pages dans les
  scripts que `validate-m28` enchaîne : une page qu'il se met à lire est refusée tant que la liste ne la retire pas.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Activité | flowchart (activité, adaptation UML) | Comment la CI choisit-elle la voie d'une exécution ? | Distribution et CI | R1, R2, R3 | [ci-dessous](#comment-la-ci-choisit-elle-la-voie-dune-exécution-) |

Non applicables : composants (un workflow, un script et une liste, tous dans la vue d'activité) ; séquence (la vue d'activité la
remplace) ; classes, états, persistance, paquets (aucun code de production) ; cas d'utilisation (aucune surface publique) ;
déploiement et contexte (mêmes runners, aucun système de plus).

### Comment la CI choisit-elle la voie d'une exécution ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`ci.yml`, `scripts/classify-pull-request-lane.py`) ·
Exigences R1, R2, R3.

```mermaid
flowchart TD
    e(["Déclenchement de ci.yml"]) --> pr{"Événement pull_request ?"}
    pr -->|"non"| full["Voie complète : M21 sur Linux, M28 sur Windows"]
    pr -->|"oui"| list{"Liste du commit de base lue et comprise ?"}
    list -->|"non"| full
    list -->|"oui"| diff{"Fichiers modifiés établis, au moins un ?"}
    diff -->|"non"| full
    diff -->|"oui"| tous{"Tous admis par la liste ?"}
    tous -->|"non"| full
    tous -->|"oui"| court["Voie courte : M21 sur Linux, clean verify sur Windows"]
    court --> verdict(["Contrôles exact-head : verdict rendu"])
    full --> verdict
```

Une seule branche mène à la voie courte : c'est le sens de « échoue fermé ».

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **Ce que la liste de base ne protège pas** : le workflow et le script exécutés sont ceux de la pull
  request, comme pour tout workflow déclenché par `pull_request`. Une pull request qui les modifie n'est pas documentaire ;
  sa revue est ce qui empêche une modification qui s'accorderait la voie courte.
- `[EXISTANT VÉRIFIÉ]` **Première exécution** : le commit de base de la pull request qui introduit la liste ne la porte pas ;
  elle prend la voie complète.
- **Preuve manquante (R1)** : la voie courte sur une vraie pull request et sa durée se constatent après la fusion.

## Classement rejoué sur des fusions de `main`

Relevé du 2026-12-25 : le script appliqué à chacune des trente dernières fusions de `main` jusqu'à `f6464e169`, la liste
étant ajoutée au parent de chaque fusion. Sept prennent la voie courte. Trois cas représentatifs :

| Fusion | Nature | Voie | Premier fichier hors liste |
|---|---|---|---|
| `f6464e169` (#721) | documentation : 72 fichiers `docs/` et `openspec/` | courte | — |
| `3543586da` (#714) | code | complète | `morpheus-api/src/main/java/com/morpheus/api/remote/MorpheusRemoteProxyTransport.java` |
| `1b525a974` (#719) | mixte : relevé de release et script de distribution | complète | `distribution/README.md` |

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Une page de docs modifiée | activité ; D1, D2 | `2026-12-26-run-a-short-lane-for-documentation-only-pull-requests` | [`DocumentationOnlyLaneContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/DocumentationOnlyLaneContractTest.java)`#eachLaneRunsItsSteps`, `#aLaneThatLosesOrGainsAStepIsRefused` ; `test_classify_pull_request_lane.py` › `test_a_page_alone_takes_the_short_lane` ; exécution réelle **manuelle**, après la fusion |
| R1 | Un test d'architecture refuse la page | D1 | idem | idem › `#eachLaneRunsItsSteps` (réacteur complet sur les deux jambes) ; `#everyRequiredCheckAlwaysReportsUnderItsName` |
| R2 | Un fichier Java parmi des pages | activité ; D3 | idem | `test_classify_pull_request_lane.py` › `test_a_java_file_among_pages_takes_the_complete_lane_and_is_named` |
| R2 | Un workflow modifié | idem | idem | idem › `test_each_path_outside_the_list_takes_the_complete_lane` |
| R2 | Un script déplacé parmi les pages | idem | idem | idem › `test_a_script_moved_into_docs_is_seen_at_its_old_path` |
| R2 | Liste des fichiers indisponible | idem | idem | idem › `test_a_base_that_cannot_be_compared_takes_the_complete_lane_and_says_why`, `test_a_pull_request_without_a_changed_file_takes_the_complete_lane` |
| R2 | Fusion sur main | idem | idem | idem › `test_an_event_that_is_not_a_pull_request_takes_the_complete_lane` |
| R3 | Un chemin de source ajouté à la liste | D4 | idem | `DocumentationOnlyLaneContractTest#aPathThatIsNotDocumentationIsRefusedByName` ; `morpheus-cli/**` planté dans le fichier réel, refusé et nommé |
| R3 | Liste conforme | D4 | idem | `DocumentationOnlyLaneContractTest#theListAdmitsDocumentationOnly` |

## Sources

- Workflow : [`.github/workflows/ci.yml`](../../../.github/workflows/ci.yml) ; décision :
  [ADR-0133](../../architecture/adr/GEN-0133-toolchain-java-21-et-maven-wrapper.md).
- Pages liées : [`gate-reachability.md`](gate-reachability.md), [`workflow-job-time-limit.md`](workflow-job-time-limit.md),
  [`BUILD_AND_TEST.md`](../BUILD_AND_TEST.md#voie-courte-dune-pull-request-de-documentation-seule).
