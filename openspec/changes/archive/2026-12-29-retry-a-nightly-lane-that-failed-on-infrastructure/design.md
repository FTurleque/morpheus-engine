# Conception : relancer une fois une lane nocturne tombée sur une panne d'infrastructure

**Profil :** complet — des workflows changent et un workflow s'ajoute.

## Contexte

- [EXISTANT VÉRIFIÉ] Relevé du 27 décembre 2026, 60 dernières exécutions de `nightly.yml`, premières tentatives comprises :

| Cause | Jobs | Où | Signature |
|---|---|---|---|
| Refus 429 de Maven Central | 26 | Linux | « could not be resolved » et « HTTP Status: 429 » sur `maven-enforcer-plugin:pom:3.7.0`, aucune ligne `Tests run` |
| Runner perdu | 8 | Windows, après 45 à 52 minutes | journal vide, aucune étape en échec, annotation « The hosted runner lost communication with the server » |
| Test en échec | 22 | les deux | `Tests run` avec échec |
| Budget M19 manqué | 11 | les deux | étape du validateur M19 |
| Limite de temps du job | 1 | — | job annulé à 90 minutes |

- [EXISTANT VÉRIFIÉ] `actions/setup-java` avec `cache: maven` enregistre l'archive à la fin d'un job réussi quand la clé, dérivée des
  POM, n'existe pas encore. Une clé écrite ne se réécrit pas : le premier job fini fixe le contenu pour tous.
- [EXISTANT VÉRIFIÉ] Sous Linux, ce premier job est `dependency-check` de `security.yml`, qui ne lance pas les plugins du réacteur.
  Chaque nocturne télécharge alors les mêmes fichiers depuis une dizaine de jobs simultanés.
- [EXISTANT VÉRIFIÉ] La version épinglée d'`actions/setup-java` (v6.3.0) accepte `cache-read-only: true`.
- [EXISTANT VÉRIFIÉ] `release.yml` ne restaure aucun cache (`MavenArtifactIntegrityContractTest`).
- [HYPOTHÈSE] Les droits `actions: write` du jeton suffisent à relancer des jobs en échec : à constater sur une exécution réelle,
  après la fusion.
- [EXISTANT VÉRIFIÉ] `ref: ${{ github.ref }}` fait extraire la tête de la branche au moment du job : la tentative 2 de l'exécution
  `51686824740` a extrait `refs/remotes/origin/main` ; c'était le commit de l'exécution, parce que `main`
  n'avait pas avancé.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques |
|---|---|---|
| `maven-artifact-integrity` | Seul un job qui résout tout le réacteur écrit l'archive Maven partagée | §Composants, D1 |
| `nightly-infrastructure-retry` | Une nocturne tombée sur la seule infrastructure est relancée une fois | §Traitements, D2, D3 |
| `nightly-infrastructure-retry` | Un verdict ou une cause inconnue n'est jamais relancé | §Traitements, D3 |
| `nightly-infrastructure-retry` | Une panne d'infrastructure est reconnue à une signature observée | §Traitements, D4 |
| `nightly-infrastructure-retry` | La décision de reprise est publiée et ne peut rien publier d'autre | §Sécurité, §Observabilité |

## Composants et frontières

- **Écrivain de l'archive** : job `verify` de `ci.yml` (Linux et Windows). Tous les autres jobs avec `cache: maven` reçoivent
  `cache-read-only: true`, `macos-smoke` compris : son build porte `continue-on-error` et peut finir vert sur un réacteur
  incomplet.
- **Commit jugé** : les checkouts de `nightly.yml` prennent `github.sha`, qu'une relance conserve ; un contrat textuel refuse un
  autre `ref`.
- **`.github/workflows/nightly-retry.yml`** (à créer) : déclenché par la fin de « MORPHEUS Nightly » (`workflow_run`, `completed`).
- **`scripts/classify-nightly-failure.py`** (à créer) : reçoit la description des jobs, leurs annotations et leurs journaux, rend une
  cause par job et une décision. Il ne parle pas au réseau ; le workflow lui fournit les fichiers.

## Modèle de domaine et invariants

Causes : `INFRASTRUCTURE_RUNNER_LOST`, `INFRASTRUCTURE_REPOSITORY_THROTTLED`, `VERDICT`, `UNKNOWN`. Décision : relancer si et seulement
si la tentative est la première, la conclusion est `failure`, au moins un job a échoué et toutes les causes sont `INFRASTRUCTURE_…`.
Le doute ne devient jamais une panne.

Le job macOS est consultatif (`continue-on-error`) : il n'est ni un motif de reprise ni un obstacle, et le résumé le dit.

## Traitements et interactions

1. Le workflow ne démarre son job que si la conclusion est `failure` et `run_attempt` vaut 1.
2. Il lit les jobs de la tentative 1, et pour chaque échec ses annotations et son journal. Un journal absent est une information, pas
   une erreur : c'est la forme du runner perdu.
3. Le script classe : annotation de runner perdu sans étape en échec, sauf si le journal montre un test en échec, qui est un
   verdict ; sinon présence d'un résultat de test, qui exclut la panne de dépôt ;
   sinon artefact non résolu à cause d'un 429 ; sinon inconnu.
4. Selon la décision, le workflow demande la relance des jobs en échec, puis écrit le résumé.

## États et transitions

Sans objet : une exécution n'a que deux tentatives possibles ici, montrées dans la vue d'activité ; aucun état n'est stocké.

## Contrats d'interface

Le script rend zéro quand il a pu juger, la décision étant sur sa sortie, et une valeur non nulle quand son entrée est inexploitable ;
le résumé dit alors qu'aucune décision n'est prise, et pourquoi.
Aucune surface publique du produit ne change.

## Persistance et intégrité

La tentative 1, ses journaux et ses artefacts restent consultables. La tentative 2 dépose des artefacts de même nom, ce que
l'exécution `51612254495` montre possible.

L'archive incomplète de la clé courante reste en place jusqu'au prochain changement de POM : la supprimer une fois est une tâche du
mainteneur.

## Transactions, concurrence et idempotence

Le workflow de reprise a un groupe par `workflow_run.id`. La fin de la tentative 2 le déclenche encore ; la condition sur
`run_attempt` l'arrête. Une relance garde `github.run_id`, donc le groupe de concurrence de l'exécution.

## Sécurité et isolation

- `workflow_run` exécute le fichier de la branche par défaut. Le job n'extrait que cette branche, jamais le commit jugé.
- Permissions au niveau du job : `actions: write`, `checks: read`, `contents: read`. Aucun secret du dépôt.
- La nocturne n'a pas de déclencheur `pull_request` : elle ne juge que du code du dépôt. Journaux et noms restent des données : ils
  passent par des fichiers et des variables d'environnement, jamais par une expression dans un `run:`.
- Une relance s'exécute avec les droits de l'exécution d'origine ; la nocturne n'a que `contents: read`.

## Gestion des erreurs et reprise

Une lecture qui échoue donne `UNKNOWN`. Une relance refusée fait échouer le job de reprise. Il ne se relance pas lui-même.

## Observabilité

Résumé : lien vers l'exécution, tableau job, cause, signature, puis la décision et sa raison. La notification d'échec de la tentative 1
est déjà partie quand la reprise commence ; la page durable le dit, pour qu'une alerte suivie d'un vert se comprenne.

## Performance et stratégie de mesure

La reprise ne rejoue que les jobs en échec. L'effet du réglage du cache se mesure par le nombre de refus 429 des nocturnes suivantes,
sans seuil posé.

## Compatibilité, migration et retour arrière

Supprimer le workflow de reprise suffit à revenir en arrière. Le réglage du cache est indépendant et livrable seul.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui écrit l'archive Maven, et qui juge une nocturne en échec ? | Distribution et CI ; Gates et preuves | `maven-artifact-integrity` › Seul un job qui résout tout le réacteur écrit l'archive Maven partagée ; `nightly-infrastructure-retry` › les quatre | `docs/developer/specifications/maven-artifact-integrity.md` et `docs/developer/specifications/nightly-infrastructure-retry.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : la vue d'activité de la décision la remplace, comme pour tout gate, script ou workflow | | | |
| Activité ou décision | flowchart (activité) | Quand une nocturne en échec est-elle relancée ? | Distribution et CI | `nightly-infrastructure-retry` › les trois premières | `docs/developer/specifications/nightly-infrastructure-retry.md` |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type de production, port ni record ne change | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun cycle de vie persisté ne change | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma SQLite ni format persisté du produit ne change | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune dépendance entre modules n'est ajoutée ni retirée | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune commande, aucun outil MCP ni aucune route ne change | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus, port réseau ni installeur du produit ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : GitHub Actions et Maven Central sont déjà les systèmes de la CI, montrés dans la vue de composants | | | |

### Qui écrit l'archive Maven, et qui juge une nocturne en échec ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant (trait plein) et cible (pointillé) · Exigences : les cinq

```mermaid
flowchart LR
    verify["ci.yml : verify, seul écrivain"]
    subgraph readers["Lecteurs seuls (cible)"]
        security["security.yml, codeql.yml, ci.yml : sonar"]
        lanes["nightly.yml : tous les jobs qui lancent Maven"]
    end
    cache[("Archive Maven par système")]
    central["Maven Central"]
    subgraph retry["Reprise (à créer)"]
        workflow["nightly-retry.yml"]
        classifier["classify-nightly-failure.py"]
    end
    verify --> cache
    cache --> security
    cache --> lanes
    lanes -->|"ce qui manque"| central
    lanes -.->|"fin en échec"| workflow
    workflow -.-> classifier
    workflow -.->|"relance unique"| lanes
```

Aujourd'hui, les flèches entre l'archive et les lecteurs vont dans les deux sens : le premier job fini écrit.

### Quand une nocturne en échec est-elle relancée ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `nightly-infrastructure-retry` › les trois premières

```mermaid
flowchart TD
    A["Fin d'une nocturne"] --> B{"Échec, et première tentative ?"}
    B -- "non" --> N["Rien n'est relancé"]
    B -- "oui" --> C["Prendre chaque job en échec"]
    C --> D{"Annotation de runner perdu ?"}
    D -- "oui" --> K{"Le journal, s'il existe, montre un test en échec ?"}
    K -- "oui" --> V["Verdict"]
    K -- "non" --> I["Panne"]
    D -- "non" --> E{"Résultat de test dans le journal ?"}
    E -- "oui" --> V
    E -- "non" --> F{"Artefact non résolu, statut 429 ?"}
    F -- "oui" --> I
    F -- "non" --> U["Verdict ou cause inconnue"]
    I --> G{"Tous les jobs en échec sont des pannes ?"}
    V --> G
    U --> G
    G -- "oui" --> R["Relancer une fois, écrire le résumé"]
    G -- "non" --> S["Ne pas relancer, écrire la raison"]
```

Un journal sans résultat de test ni signature connue reste inconnu : l'exécution garde son rouge.

## Décisions

### D1 : Corriger la cause des refus 429 avant d'ajouter la reprise

- **Nature :** [PROPOSITION], fondée sur le relevé
- **Exigences servies :** `maven-artifact-integrity` › Seul un job qui résout tout le réacteur écrit l'archive Maven partagée
- **Choix :** écrivains nommés, lecteurs en `cache-read-only: true`, contrat textuel.
- **Alternatives écartées :** la reprise seule, qui rejouerait les mêmes téléchargements ; un miroir, une dépendance de plus ; un job
  préalable qui remplit le cache de la nocturne, inutile si l'archive est complète ; échelonner les jobs, qui allonge la nuit.
- **Compromis :** si `verify` échoue, aucune archive n'est écrite pour la clé.
- **ADR :** non concerné.

### D2 : Un workflow séparé, déclenché à la fin

- **Nature :** [PROPOSITION]
- **Exigences servies :** `nightly-infrastructure-retry` › Une nocturne tombée sur la seule infrastructure est relancée une fois
- **Choix :** `workflow_run` et relance des jobs en échec.
- **Alternatives écartées :** un job final dans `nightly.yml`, une exécution ne pouvant pas être relancée avant sa fin ; une boucle dans
  chaque étape, qui ne survit pas à la perte du runner et rejouerait un verdict ; une nouvelle exécution complète, qui perd les jobs verts.
- **Compromis :** une permission d'écriture sur les exécutions, bornée à ce job.
- **ADR :** non concerné.

### D3 : Tout ou rien

- **Nature :** [PROPOSITION]
- **Exigences servies :** `nightly-infrastructure-retry` › Un verdict ou une cause inconnue n'est jamais relancé
- **Choix :** un seul échec non reconnu empêche la reprise.
- **Alternatives écartées :** relancer les seuls jobs en panne d'une exécution mêlée : la relance de GitHub porte sur tous les jobs en
  échec, et un verdict instable pourrait repasser au vert ; borner la reprise à certaines lanes, les pannes touchant presque toutes
  celles qui lancent Maven ou durent longtemps, alors que la cause par job distingue mieux.
- **Compromis :** 10 des 40 tentatives en échec du relevé, mêlées, resteraient à relancer à la main.
- **ADR :** non concerné.

### D4 : Une liste fermée de signatures observées

- **Nature :** [PROPOSITION]
- **Exigences servies :** `nightly-infrastructure-retry` › Une panne d'infrastructure est reconnue à une signature observée
- **Choix :** deux signatures, avec leur exécution de preuve dans le script et un extrait dans ses tests.
- **Alternatives écartées :** un motif large (« timeout », « 429 », « connection reset ») : un test du dépôt échoue sur un 429 rendu par le
  produit, un autre sur `HttpConnectTimeoutException`.
- **Compromis :** une panne nouvelle demande une relance manuelle, puis une signature ajoutée avec sa preuve.
- **ADR :** non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| La première cause des pannes est une archive Maven incomplète, pas une panne externe seule | feuille de route, « une panne passagère » | journaux de `security.yml` et de la nocturne | D1 |
| La feuille de route annonce qu'une panne « ne donne plus une fausse alerte » ; la notification de la première tentative part quand même | `ROADMAP.md`, Améliorations envisagées | fonctionnement de GitHub | dit dans la page durable et la feuille de route |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Seul un job qui résout tout le réacteur écrit l'archive Maven partagée | Un job partiel, Deux écrivains | `MavenArtifactIntegrityContractTest` | à étendre |
| idem | Le scan de sécurité finit le premier ; Aucune archive | journaux « Cache saved » et « Cache restored » après fusion | manuelle |
| Une nocturne tombée sur la seule infrastructure est relancée une fois | tous | `scripts/tests/test_classify_nightly_failure.py` ; contrat du workflow | à écrire |
| Un verdict ou une cause inconnue n'est jamais relancé | tous | le même test, extraits réels | à écrire |
| Une panne d'infrastructure est reconnue à une signature observée | tous | le même test | à écrire |
| La décision de reprise est publiée et ne peut rien publier d'autre | Droit de trop | `NightlyRetryWorkflowContractTest` | à écrire |
| idem | Reprise lancée ; Reprise refusée | une exécution réelle | manuelle |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/nightly-infrastructure-retry.md` (à créer, à indexer) et `maven-artifact-integrity.md`.
- `docs/developer/BUILD_AND_TEST.md`, `docs/project/validation/RELEASE_QUALIFICATION.md`, `docs/project/governance/ROADMAP.md`,
  `.claude/rules/build.md`.

## Questions ouvertes

Aucune.
