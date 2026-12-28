---
id: DATA-0193
title: "Publication complète d'un snapshot, par un seul cas d'usage en CLI, HTTP et MCP"
domain: data
rules: false
---

# Publication complète d'un snapshot, par un seul cas d'usage en CLI, HTTP et MCP

> **Archivé.** Cette décision est reprise par [ADR-0194](../../../architecture/adr/DATA-0194-publication-complete-simple-ou-composee-par-les-cas-d-usage-de-l-application.md). Ce texte n'est plus en vigueur et n'est pas tenu à jour.

- Statut : **Remplacée par ADR-0194**
- Date : 2026-12-25
- Remplace : ADR-0144

## Context

La détection de changement (ADR-0175) sait planifier `INCREMENTAL` ou `FULL_REBUILD`, mais aucun exécuteur incrémental
du graphe métier n'existe : la seule publication est complète. Il faut décider dans quel ordre publier sans exposer de
baseline partielle, ce que devient une tentative qui échoue, et ce que dit le reçu d'une synchronisation. L'API doit
aussi permettre d'enregistrer un projet, de le synchroniser et de l'interroger sans repasser par la CLI.

Un agent qui ne dispose que de MCP doit pouvoir rafraîchir ce qu'il lit : après avoir modifié une spécification, il
lirait sinon un snapshot périmé sans pouvoir y remédier. Enregistrer un workspace est un autre pouvoir : il choisit quel
répertoire du poste MORPHEUS lit.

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

### Reçus de la CLI et de MCP

| Situation | `mode` | `fullRebuildReason` | `published` |
|---|---|---|---|
| aucun snapshot actif, ou `--force` | `FULL_REBUILD` | `FORCED` | `true` |
| aucune source modifiée | `INCREMENTAL` | `none` | `false`, `snapshotId` et décomptes du snapshot actif |
| une source modifiée | `FULL_REBUILD` | `INCREMENTAL_EXECUTOR_UNAVAILABLE` | `true` |

MCP n'a pas de `--force`. Quand rien n'a changé, la CLI et MCP ne publient pas, le HTTP publie. Cet écart est voulu,
et il est le seul : préconditions, publication, état de synchronisation et reçu sont les mêmes.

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

Pour la synchronisation par MCP, analyse du 2026-12-25 :

- **Laisser MCP en lecture seule** — l'agent dépend d'un terminal pour un effet déjà ouvert en CLI et en HTTP.
- **Forcer la publication comme HTTP** — un agent qui appelle souvent créerait une version à chaque appel.
- **Exiger une confirmation** — la publication ne modifie que la base de MORPHEUS, jamais la source ; la confirmation
  protège les mutations du cycle de vie (ADR-0187).
- **Recopier l'enchaînement dans l'adaptateur MCP** — trois copies d'un même enchaînement divergent.

## Decision

**Statut : acceptée le 2026-12-25, remplacée le 2026-12-28.** Responsable : mainteneur du dépôt.

Toute publication est complète et passe par un seul service, qui n'active qu'à la fin : c'est ce qui garde la baseline
intacte en cas d'échec.

1. `ProjectSnapshotImportService` (`morpheus-application`) publie un `NormalizedProjectContent` : candidat `BUILDING`,
   séquence et `SpecificationVersion`, contenu et traçabilité, validation (seul un `ERROR` mène à `FAILED`), puis
   `READY` et `ACTIVE`, l'ancien passant `RETIRED` (ADR-0143). Aucune surface ne définit de transition.
2. Chaque `publishFull` accepté crée une `SpecificationVersionId` ; sa séquence, unique par projet, vaut
   `max(séquences des tentatives durables) + 1`. Une reprojection technique n'appelle jamais `publishFull`.
3. Un `FAILED` reste durable, sa séquence jamais réutilisée ; un nouvel essai a pour prédécesseur la version `ACTIVE`.
4. Identités : `PersistentEntityIdentityResolver` sur SQLite ; `TraceabilityLinkId` généré à chaque publication.
5. **Un cas d'usage** de l'application enchaîne scan, plan, lecture, publication, état et reçu ; CLI, HTTP et MCP
   l'appellent et n'en recopient rien. Un scan incomplet ne publie rien ; l'état n'est complet qu'après une publication
   réussie, en échec sinon.
6. **Reçu** : `mode` et `lastSuccessfulMode` disent ce qui a été exécuté ; aucune publication n'est `INCREMENTAL`. CLI
   et MCP posent `INCREMENTAL_EXECUTOR_UNAVAILABLE` ; une raison plus spécifique prime. `fullRebuildReason` est une
   chaîne libre. Sans changement, décomptes de l'`ACTIVE`.
7. **HTTP** : `POST /api/v1/projects/{projectId}/sync` publie toujours en `FULL_REBUILD` forcé. `POST /api/v1/projects`
   est idempotent par `SourceLocator` racine.
8. **MCP** : `sync_project`, `WRITE`, prend un `projectId` enregistré, jamais un chemin ni un forçage, sans
   confirmation. MCP n'enregistre aucun projet.

Périmètre : publication et ses surfaces. Hors périmètre : détection (ADR-0175), provider lu (ADR-0178).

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
- Ne pas accepter par MCP un chemin de workspace, ni y servir d'outil qui enregistre un projet.
- Ne pas recopier dans un adaptateur l'enchaînement d'une synchronisation.

## Consequences

### Positive

- Un nouvel essai après un échec tardif ne heurte aucune séquence, et l'échec reste inspectable.
- Une synchronisation échouée laisse la baseline lisible.
- Enregistrer, synchroniser et interroger se fait entièrement par HTTP ; synchroniser et interroger, par MCP.
- Les trois surfaces ont les mêmes préconditions et le même reçu.

### Negative

- Un seul fichier modifié réécrit tout le snapshot.
- Les séquences publiées ne sont pas contiguës.
- La CLI et MCP d'un côté, le HTTP de l'autre, n'ont pas la même politique quand rien n'a changé.
- Un premier enregistrement passe par la CLI ou HTTP.

### Risks

- L'asymétrie avec HTTP peut passer pour une dérive : un test commun aux surfaces la tient.
- Un exécuteur incrémental, s'il arrive, rouvre les points 6 et 7.
- Un client MCP qui enchaîne les synchronisations occupe la base : l'échéance des handlers (ADR-0106) borne chaque
  appel.

### Réversibilité

Un exécuteur incrémental pourrait s'ajouter sans migration : la planification et le vocabulaire existent. Changer le
sens de `mode` romprait le contrat des reçus. Retirer `sync_project` romprait les clients MCP qui l'appellent.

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
- `contracts/public-surfaces.tsv`, lignes `project.sync` et `project.register` : surfaces servies et sentinelles.

### Manual Enforcement

- La revue vérifie qu'aucune reprojection technique n'appelle `publishFull`.

## References

- Changements OpenSpec : `synchronize-a-project-through-one-application-use-case`,
  `let-an-mcp-client-list-projects-and-synchronize-one`.
- Vues arc42 : [section 6.1, synchronisation d'un projet](../../../architecture/arc42/06-vue-execution.md).
- Étude ou PR : [VALIDATION_M9](../../validation/VALIDATION_M9.md),
  [VALIDATION_M11](../../validation/VALIDATION_M11.md).
- Remplace : [ADR-0144](DATA-0144-publication-complete-cli-et-http.md) · Remplacé par :
  [ADR-0194](../../../architecture/adr/DATA-0194-publication-complete-simple-ou-composee-par-les-cas-d-usage-de-l-application.md)
- Voir aussi : [ADR-0143](../../../architecture/adr/DATA-0143-snapshots-versionnes-et-concurrence-bornee.md) (activation),
  [ADR-0175](../../../architecture/adr/DATA-0175-detection-de-changement-des-sources-sans-watcher.md) (détection),
  [ADR-0141](../../../architecture/adr/DATA-0141-contenu-metier-par-snapshot.md) (contenu),
  [ADR-0183](../../../architecture/adr/ARCH-0183-deriver-persister-et-parcourir-la-tracabilite-par-snapshot.md) (traçabilité dérivée).
