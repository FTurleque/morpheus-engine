---
id: DATA-0144
title: "Publication complète d'un snapshot, en CLI comme en HTTP"
domain: data
rules: false
---

# Publication complète d'un snapshot, en CLI comme en HTTP

> **Archivé.** Cette décision est reprise par [ADR-0193](../../../architecture/adr/DATA-0193-publication-complete-par-un-seul-cas-d-usage.md). Ce texte n'est plus en vigueur et n'est pas tenu à jour.

- Statut : **Remplacée par ADR-0193**
- Date : 2026-10-24
- Remplace : ADR-0126, ADR-0067

## Context

La détection de changement (ADR-0175) sait planifier `INCREMENTAL` ou `FULL_REBUILD`, mais aucun exécuteur incrémental
du graphe métier n'existe : la seule publication est complète. Il faut décider dans quel ordre publier sans exposer de
baseline partielle, ce que devient une tentative qui échoue, et ce que dit le reçu d'une synchronisation. L'API doit
aussi permettre d'enregistrer un projet, de le synchroniser et de l'interroger sans repasser par la CLI.

### Ordre d'une publication

```text
enregistrer le projet ; résoudre l'ACTIVE précédent et sa version
enregistrer le candidat en BUILDING
allouer une séquence durable, puis créer et lier la SpecificationVersion
persister exigences CURRENT, contenu métier et traçabilité dérivée
valider les diagnostics
READY puis ACTIVE, atomiquement
```

Le candidat `BUILDING` est la première trace durable : aucune `SpecificationVersion` n'existe sans candidat observable.
Un `FAILED` garde donc une version jamais publiée et une séquence consommée : 1 `ACTIVE`, 2 `FAILED`, 3 `ACTIVE` de
prédécesseur 1. La séquence est un ordre de création, pas une chaîne de prédécesseurs.

### Reçus de la commande CLI `sync`

| Situation | `mode` | `fullRebuildReason` | `published` |
|---|---|---|---|
| aucun snapshot actif, ou `--force` | `FULL_REBUILD` | `FORCED` | `true` |
| aucune source modifiée | `INCREMENTAL` | `none` | `false`, `snapshotId` du snapshot actif |
| une source modifiée | `FULL_REBUILD` | `INCREMENTAL_EXECUTOR_UNAVAILABLE` | `true` |

Le CLI et le HTTP diffèrent quand rien n'a changé : le CLI ne publie pas, le HTTP publie. Cet écart est voulu.

### Critères de décision

1. L'état publié n'est jamais partiel, même après un échec. Ce critère prime.
2. Un reçu dit ce qui a été exécuté, pas ce qui avait été envisagé.
3. Les contrats publics ne changent pas pour un cas que leur vocabulaire exprime déjà.

### Alternatives

Pour le reçu d'une synchronisation CLI dont une source a changé, analyse du 2026-10-18 (ADR-0117) :

- **Forcer toujours `FULL_REBUILD` côté CLI** — supprime la synchronisation sans changement et crée une version à
  chaque appel.
- **Garder `mode` comme étiquette de planification et ajouter un champ d'exécution** — change un contrat public et
  laisse un `mode` trompeur.
- **Réutiliser la raison `FORCED`** — elle dit « demandé par l'opérateur », ce qui est faux.

## Decision

**Statut : acceptée le 2026-10-24, remplacée le 2026-12-25.** Responsable : mainteneur du dépôt.

Toute publication est complète et passe par un seul service, qui n'active qu'à la fin : c'est ce qui garde la baseline
intacte en cas d'échec.

1. `ProjectSnapshotImportService` (`morpheus-application`) publie un `NormalizedProjectContent` : candidat `BUILDING`,
   séquence et `SpecificationVersion`, contenu et traçabilité, validation (seul un `ERROR` mène à `FAILED`), puis
   `READY` et `ACTIVE`, l'ancien passant `RETIRED` (ADR-0143). Ni la CLI ni le HTTP ne définissent de transition.
2. Chaque `publishFull` accepté crée une `SpecificationVersionId` ; sa séquence, unique par projet
   (`(project_id, sequence)`), vaut `max(séquence de toutes les tentatives durables) + 1`. Une reprojection technique
   passe par un contrat distinct, jamais par `publishFull`.
3. Un `FAILED` reste durable avec ses artefacts, sa séquence jamais réutilisée ; un nouvel essai a pour prédécesseur la
   version de l'`ACTIVE`.
4. Identités : `PersistentEntityIdentityResolver` sur SQLite ; `TraceabilityLinkId` généré à chaque publication, sans
   hash sémantique.
5. **Reçu** : `mode` et `lastSuccessfulMode` disent ce qui a été exécuté ; aucune publication n'est `INCREMENTAL`. Le
   seul CLI pose `INCREMENTAL_EXECUTOR_UNAVAILABLE` (`SyncPlan.Trigger.withoutIncrementalExecutor()`) ; une raison plus
   spécifique prime. `fullRebuildReason` est une chaîne libre.
6. **HTTP** : `POST /api/v1/projects/{projectId}/sync` (`MorpheusProjectSyncApiService`, `revision` optionnelle)
   publie toujours en `FULL_REBUILD` forcé, sans `APPLY`, `PROMOTE` ni activation directe. L'état de synchronisation
   n'est complet qu'après une publication réussie, en échec sinon ; un scan incomplet ne publie rien.
7. `POST /api/v1/projects` est idempotent par `SourceLocator` racine.

Périmètre : publication, CLI `sync`, routes HTTP de projet. Hors périmètre : détection (ADR-0175), provider lu
(ADR-0178).

## Do's and Don'ts

### Do

- Enregistrer le candidat avant d'allouer sa séquence, et activer en dernier.
- Compter les tentatives `FAILED` dans le calcul de la séquence.
- Lire `published`, pas `mode`, pour savoir si un snapshot a été créé.
- Rendre le projet existant quand sa racine est déjà enregistrée.

### Don't

- Ne pas publier un candidat dont la validation porte un diagnostic `ERROR`.
- Ne pas annoncer `INCREMENTAL` pour une synchronisation qui a publié.
- Ne pas appliquer, promouvoir ni activer un `RequirementDelta` depuis la route de synchronisation.
- Ne pas utiliser de hash sémantique comme `TraceabilityLinkId`.

## Consequences

### Positive

- Un nouvel essai après un échec tardif ne heurte aucune séquence, et l'échec reste inspectable.
- Une synchronisation échouée laisse la baseline lisible.
- Enregistrer, synchroniser et interroger se fait entièrement par HTTP.

### Negative

- Un seul fichier modifié réécrit tout le snapshot.
- Les séquences publiées ne sont pas contiguës.
- Le CLI et le HTTP n'ont pas la même politique quand rien n'a changé.

### Risks

- L'asymétrie CLI/HTTP peut passer pour une dérive : un test commun aux deux surfaces la tient.
- Un exécuteur incrémental, s'il arrive, rouvre les points 5 et 6.

### Réversibilité

Un exécuteur incrémental pourrait s'ajouter sans migration : la planification et le vocabulaire existent. Changer le
sens de `mode` romprait le contrat des reçus CLI et HTTP.

## Compliance and Enforcement

### Automated Enforcement

- `ProjectSnapshotImportServiceFailureOrderingTest` (`morpheus-application`) : candidat avant version, `FAILED`,
  séquence consommée.
- `FailedPublishSequenceContractTest`, `FailedPublishRecoveryContractTest` et `ProjectSnapshotImportContractTest`
  (`morpheus-architecture-tests`) : nouvel essai, candidat invalide, remplacement atomique, réouverture.
- `SourceSynchronizationCoreTest` (`morpheus-application`) : planification sans exécuteur incrémental.
- `MorpheusCliTest` (`morpheus-cli`) : reçus du CLI.
- `SyncReceiptSaysWhatRanOnEverySurfaceTest` (`morpheus-architecture-tests`) : CLI et HTTP sur une même base.
- `MorpheusApiProjectSyncIntegrationTest` (`morpheus-api`) : enregistrement idempotent, `ACTIVE` gardé après un échec.
- `contracts/public-surfaces.tsv`, ligne `project.sync` : `EXPLICITLY_NOT_EXPOSED` côté MCP.

### Manual Enforcement

- La revue vérifie qu'aucune reprojection technique n'appelle `publishFull`.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 6.1, synchronisation d'un projet](../../../architecture/arc42/06-vue-execution.md).
- Étude ou PR : [VALIDATION_M9](../../validation/VALIDATION_M9.md),
  [VALIDATION_M11](../../validation/VALIDATION_M11.md).
- Remplace : [ADR-0126](0126-publication-complete-d-un-snapshot.md),
  [ADR-0067](0067-explicit-conservative-http-sync.md) · Remplacé par : [ADR-0193](../../../architecture/adr/DATA-0193-publication-complete-par-un-seul-cas-d-usage.md)
- Voir aussi : [ADR-0143](../../../architecture/adr/DATA-0143-snapshots-versionnes-et-concurrence-bornee.md) (activation),
  [ADR-0175](../../../architecture/adr/DATA-0175-detection-de-changement-des-sources-sans-watcher.md) (détection),
  [ADR-0141](../../../architecture/adr/DATA-0141-contenu-metier-par-snapshot.md) (contenu),
  [ADR-0183](../../../architecture/adr/ARCH-0183-deriver-persister-et-parcourir-la-tracabilite-par-snapshot.md) (traçabilité dérivée).
