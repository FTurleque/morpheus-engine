# Une seule branche longue (`single-integration-branch`)

Spec de référence : [`openspec/specs/single-integration-branch/spec.md`](../../../openspec/specs/single-integration-branch/spec.md)
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

`main` est la seule branche longue du dépôt. Toute pull request la vise, chaque fusion y reçoit la CI complète et une
analyse statique, et une release est un tag `v*` posé sur un commit atteignable depuis `main`.

- **Acteurs** : le mainteneur, qui ouvre et fusionne les pull requests et règle le ruleset GitHub ; GitHub Actions
  (`ci.yml`, `codeql.yml`, `security.yml`, `nightly.yml`, `release.yml`) ; Dependabot ; les validateurs
  `scripts/validate-*` ; Archgate.
- **Inclus** : la configuration versionnée qui nomme une branche (filtres des workflows, base de la garde de
  couverture des lignes modifiées, branche cible de Dependabot, base par défaut des validateurs, `baseBranch`
  d'Archgate) ; l'analyse SonarQube Cloud de chaque fusion.
- **Exclus** : le ruleset lui-même, qui vit hors du dépôt et se vérifie par `gh api` ; une branche de maintenance
  d'une version publiée, que `release.yml` refuse aujourd'hui (tag non atteignable depuis `main`) ; les relevés
  datés, qui citent les branches de leur date.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Aucune configuration versionnée ne DOIT nommer une branche d'intégration autre que main | workflows, Dependabot, validateurs et Archgate ne nomment pas `develop` ; un test nomme chaque fichier fautif | `[EXIGENCE]` |
| R2 | Toute pull request DOIT être comparée à main pour la couverture des lignes modifiées | `origin/main...HEAD`, minima inchangés ; une autre base est refusée par son nom | `[EXIGENCE]` |
| R3 | Chaque fusion dans main DOIT recevoir une analyse statique | le job `sonar` de `ci.yml` analyse chaque push sur `main` ; aucun autre workflow ne porte `SONAR_TOKEN` | `[EXIGENCE]` |
| R4 | Dependabot DOIT viser la branche par défaut | aucune clé `target-branch` | `[EXIGENCE]` |
| R5 | La base de comparaison par défaut d'un validateur DOIT être main | `origin/main`, repli `main`, échec qui nomme les deux | `[EXIGENCE]` |
| R6 | Le run d'une fusion dans main NE DOIT PAS être annulé par une fusion suivante | `ci.yml` et `codeql.yml` groupent un push sur `main` par commit et n'annulent que les pull requests ; un test nomme le fichier et l'événement `push` | `[EXIGENCE]` |

## Comportement détaillé

- **Pull request.** `codeql.yml` et `security.yml` s'exécutent sur toute pull request vers `main`, `ci.yml` sur toute pull request. La voie
  Linux de `ci.yml` passe `git diff origin/main...HEAD` à `scripts/check-diff-coverage.py`. Une base autre que `main`
  arrête l'étape sur `Unsupported pull-request base branch` (code 2).
- **Concurrence.** Le groupe de concurrence de `ci.yml` et de `codeql.yml` est, pour une pull request, sa référence et, pour tout autre
  événement, le SHA du commit ; l'annulation ne vaut que dans le premier cas : deux fusions rapprochées ne partagent aucun
  groupe, donc chacune termine son run et publie ses checks `exact-head` et son analyse `sonar`. Sans cela, GitHub
  abandonne le run en attente quand un troisième arrive, même sans annulation.
- **Fusion.** Le push sur `main` relance `ci.yml` (dont le job `sonar`), `codeql.yml` et `security.yml`. Ce dernier
  rafraîchit la base Dependency-Check et publie le cache que les pull requests suivantes restaurent.
- **Planification.** `security.yml` et `nightly.yml` tournent chaque jour sur la tête de `main`, la branche par
  défaut. Un `workflow_dispatch` de `nightly.yml` sur une autre branche analyse cette branche.
- **Release.** Un tag `v*` déclenche `release.yml`, qui refuse un tag non atteignable depuis `main` avant tout build.
- **Protection.** Le ruleset « Protect main » interdit suppression et force-push sur `main`, exige une pull request et
  quatre checks requis : `exact-head (ubuntu-latest)`, `exact-head (windows-latest)`, `dependency-check (ubuntu-latest)`
  et `java (ubuntu-latest)`.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Activité | flowchart (activité, adaptation UML) | Par quels événements passe une modification, de sa branche jusqu'à une release ? | Distribution et CI | R1, R2, R3 | [ci-dessous](#par-quels-événements-passe-une-modification-de-sa-branche-jusquà-une-release-) |
| Séquence | sequenceDiagram (UML, séquence) | Que deviennent les runs de deux fusions rapprochées dans `main` ? | Distribution et CI | R6 | [ci-dessous](#que-deviennent-les-runs-de-deux-fusions-rapprochées-dans-main-) |
| Activité | flowchart (activité, adaptation UML) | Quelle base est comparée, et quand est-elle refusée ? | Distribution et CI ; Gates et preuves | R2, R5 | [ci-dessous](#quelle-base-est-comparée-et-quand-est-elle-refusée-) |

Non applicables : composants (les workflows sont les nœuds de la première vue) ; classes (aucun type de production) ; états (le cycle d'une modification est la première vue) ; persistance (aucune table) ; paquets (aucune frontière de module) ; cas d'utilisation (aucune commande, aucun outil, aucune route de MORPHEUS) ; déploiement (des runners hébergés, sans processus MORPHEUS) ; contexte (GitHub, SonarQube Cloud et Dependabot sont nommés dans « Acteurs » ; aucun n'est un pair du produit).

### Par quels événements passe une modification, de sa branche jusqu'à une release ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`.github/workflows/`) · Exigences R1, R2, R3.

```mermaid
flowchart LR
    F[branche de travail] -->|pull request| PR{"checks requis<br/>+ couverture origin/main...HEAD"}
    PR -->|refus| F
    PR -->|fusion| M[(main)]
    M -->|push| CI["ci.yml dont sonar<br/>codeql.yml<br/>security.yml"]
    M -->|schedule quotidien| N["security.yml<br/>nightly.yml"]
    M -->|tag v*| R["release.yml<br/>tag atteignable depuis main"]
```

Le diagramme couvre R2 et R3 (pull request, fusion), et le comportement que R1, R4 et R5 rendent possible : aucun
autre nœud n'existe à côté de `main`.

### Que deviennent les runs de deux fusions rapprochées dans `main` ?

Type : sequenceDiagram (UML, séquence) · Existant vérifié (`concurrency` de `ci.yml`) · Exigence R6.

```mermaid
sequenceDiagram
    participant A as fusion A (SHA a)
    participant G as groupes de concurrence
    participant B as fusion B (SHA b)
    A->>G: groupe morpheus-ci-MORPHEUS CI-a
    B->>G: groupe morpheus-ci-MORPHEUS CI-b
    Note over G: deux groupes distincts : rien à annuler, rien à abandonner
    G-->>A: run termine, verdicts exact-head et sonar de a
    G-->>B: run termine, verdicts exact-head et sonar de b
```

Le groupe se termine par le SHA de la fusion, donc deux fusions n'en partagent jamais un. `codeql.yml` suit la même règle avec le
préfixe `morpheus-codeql-`. Une pull request garde sa référence comme groupe : son run périmé est annulé.

### Quelle base est comparée, et quand est-elle refusée ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`ci.yml` ; `scripts/validate-{d2,m25,m26,m27}.{ps1,sh}`) · Exigences R2, R5.

```mermaid
flowchart TD
    subgraph CIL["Voie Linux de ci.yml, sur une pull request"]
        B{"Base de la pull request = main ?"} -- "non" --> X1["Unsupported pull-request base branch,<br/>code 2"]
        B -- "oui" --> D["git diff origin/main...HEAD<br/>vers check-diff-coverage.py"]
        D --> M{"Minima de lignes et<br/>de branches tenus ?"}
        M -- "non" --> X2["Étape en échec"]
        M -- "oui" --> OK1["Garde tenue"]
    end
    subgraph VAL["Validateur qui prend une base"]
        A["Base demandée,<br/>origin/main par défaut"] --> R{"Référence trouvée ?"}
        R -- "oui" --> OK2["Comparaison à cette base"]
        R -- "non" --> F{"main trouvée ?"}
        F -- "oui" --> OK3["Comparaison à main"]
        F -- "non" --> X3["base ref not found,<br/>fallback main also missing"]
    end
```

Les deux moitiés n'ont pas la même politique : la CI refuse toute autre base, le validateur accepte celle qu'on lui demande et se
replie sur `main` quand elle n'existe pas. Les minima passés à `check-diff-coverage.py` se lisent dans `ci.yml`.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **Base refusée tard** : `ci.yml` n'a pas de filtre de base sur `pull_request` ; une pull request vers une
  autre branche lance donc la CI, et seule l'étape de couverture de la voie Linux la refuse. La voie Windows n'en dit rien.
- `[EXISTANT VÉRIFIÉ]` **Base demandée absente (R5)** : un validateur à qui l'on nomme une base introuvable se replie aussi sur
  `main` ; la spec ne décrit le repli que pour la base par défaut.
- **Écart (R5, `validate-r3`)** : `scripts/validate-r3.sh` et `scripts/validate-r3.ps1` lancent `git diff --check <base>...HEAD`
  sur la base demandée sans la chercher d'abord. Sans `origin/main`, ils échouent sur l'erreur de Git, sans repli sur `main` ni
  message qui nomme les deux. `validate-r2` et `validate-m28` transmettent leur base jusqu'à `validate-m27`, qui porte le repli.
- Corriger une version publiée sans livrer `main` demanderait une branche de maintenance et un assouplissement de la
  garde de `release.yml`. Aucun correctif de ce type n'a été nécessaire ; la question reste au mainteneur.
- Les checks requis restent en mode strict : une pull request doit être à jour avec `main` avant fusion.

## Traçabilité

| Exigence | Scénario | Conception (changement) | Preuve |
|---|---|---|---|
| R1 | Un workflow qui filtre encore develop est refusé ; Un mot qui contient develop n'est pas une branche ; Un relevé daté peut citer develop | D1 | `D2RepositoryHardeningArchitectureTest#noVersionedConfigurationNamesAnIntegrationBranchOtherThanMain` |
| R2 | Une pull request vers main est comparée à main ; Une pull request vers une autre base est refusée | D2 | `AuditHardeningWorkflowContractTest#pullRequestCoverageGateIncludesChangedBranches` |
| R3 | Une fusion est analysée ; La lane nocturne ne porte plus le jeton | D3 | `AuditHardeningWorkflowContractTest#everyMergeIsAnalysedByTheMainBranchJobAndNoOtherWorkflowCarriesTheToken`, `SonarQualityGateClassificationContractTest#anUnreadableGateIsAnErrorBecauseOnlyMainIsAnalysed`, `scripts/tests/test_classify_sonar_quality_gate.py` ; job `sonar` du push de fusion (constat manuel) |
| R4 | Une mise à jour ouvre sa pull request vers main | D1 | `D2RepositoryHardeningArchitectureTest#dependencySecurityGateCoversMainAndDependabotUpdatesWithoutPrUpdatesOrCacheWrites` et la règle de R1 |
| R5 | Le validateur prend main sans argument ; Aucune base n'existe | D4 | `scripts/tests/test_validator_verdicts.py` (`baseRef=main`, `no_base_ref`), `scripts/tests/test_validator_entry_refusals.py` |
| R6 | Deux fusions rapprochées reçoivent chacune leur verdict ; Trois fusions rapprochées | D1 | `AuditHardeningWorkflowContractTest#aMergeOnMainIsNeverCancelledByTheNextOne` ; le constat sur deux fusions réelles reste **manuel** (`gh run list --workflow ci.yml --branch main`, aucun run `cancelled`), non fait avant la fusion |
| R6 | Une pull request garde l'annulation de son run périmé | D1 | même méthode (`cancel-in-progress` vrai pour `pull_request`) |
| R6 | Une concurrence qui annule un run de main est refusée | D1 | même méthode, qui refuse un groupe `morpheus-ci-${{ github.workflow }}-${{ github.ref }}` commun à deux pushes ; message qui nomme le fichier et `push` |

## Sources

- Workflows : `.github/workflows/{ci,codeql,security,nightly,release}.yml`, `.github/dependabot.yml`.
- Validateurs : `scripts/validate-{d2,m25,m26,m27,m28,r2,r3}.{ps1,sh}`.
- Ruleset : `gh api repos/FTurleque/morpheus-engine/rulesets`.
- Pages liées : [`gate-reachability.md`](gate-reachability.md), [`vulnerability-feed-freshness.md`](vulnerability-feed-freshness.md).
