---
id: DATA-0194
title: "Publication complète d'un snapshot, simple ou composée, par les cas d'usage de l'application"
domain: data
rules: false
---

# Publication complète d'un snapshot, simple ou composée, par les cas d'usage de l'application

## Context

La détection de changement (ADR-0175) sait planifier `INCREMENTAL` ou `FULL_REBUILD`, mais aucun exécuteur incrémental
du graphe métier n'existe : la seule publication est complète. Il faut décider dans quel ordre publier sans exposer de
baseline partielle, ce que devient une tentative qui échoue, et ce que dit le reçu d'une synchronisation. L'API doit
aussi permettre d'enregistrer un projet, de le synchroniser et de l'interroger sans repasser par la CLI.

Un agent qui ne dispose que de MCP doit pouvoir rafraîchir ce qu'il lit : après avoir modifié une spécification, il
lirait sinon un snapshot périmé sans pouvoir y remédier. Enregistrer un workspace est un autre pouvoir : il choisit quel
répertoire du poste MORPHEUS lit.

Un workspace peut être lu par plusieurs providers : `composition sync` réunit leurs contenus dans un snapshot composé,
que décrit un état de composition (ADR-0084). Une synchronisation simple ne lit que le provider du projet. Lancée sur un
snapshot composé, elle en retirerait le contenu des autres providers sans que son reçu le dise. Et un snapshot composé
activé avant que son état soit enregistré passerait pour simple si le processus s'arrêtait entre les deux écritures.

### Ordre d'une publication

```text
enregistrer le projet ; résoudre l'ACTIVE précédent et sa version
enregistrer le candidat en BUILDING
allouer une séquence durable, puis créer et lier la SpecificationVersion
persister exigences CURRENT, contenu métier et traçabilité dérivée
publication composée : enregistrer l'état de composition du candidat, encore BUILDING
valider les diagnostics
READY puis ACTIVE, atomiquement
```

Le candidat `BUILDING` est la première trace durable : aucune `SpecificationVersion` n'existe sans candidat observable.
Un `FAILED` garde donc une version jamais publiée et une séquence consommée : 1 `ACTIVE`, 2 `FAILED`, 3 `ACTIVE` de
prédécesseur 1. La séquence est un ordre de création, pas une chaîne de prédécesseurs. Un état de composition peut rester
sur un candidat `FAILED` : aucune lecture ne part de lui.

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

Pour un snapshot composé, analyse du 2026-12-28 :

- **Étendre la synchronisation simple à une liste de providers** — deux reçus et deux politiques dans une classe.
- **Enregistrer l'état de composition après l'activation, et réparer au démarrage** — rien ne permet de reconnaître un
  état oublié.
- **Une transaction commune aux stores** — chaque store ouvre la sienne, et le port n'en exprime pas.
- **Remplacer une composition par `--force`** — des scripts l'emploient pour republier, pas pour perdre un provider.
- **Offrir le remplacement par HTTP ou MCP** — un agent l'enverrait pour lever le refus.

## Decision

**Statut : acceptée (2026-12-28).** Responsable : mainteneur du dépôt.

Toute publication est complète et n'active qu'à la fin : un échec laisse la baseline intacte.

1. `ProjectSnapshotImportService` publie un `NormalizedProjectContent` : candidat `BUILDING`, séquence et
   `SpecificationVersion`, contenu et traçabilité, validation (seul un `ERROR` mène à `FAILED`), `READY` puis `ACTIVE`
   (ADR-0143). Nulle surface ne définit de transition.
2. Chaque `publishFull` crée une `SpecificationVersionId`, de séquence `max(tentatives durables) + 1` ; une reprojection
   ne l'appelle jamais.
3. Un `FAILED` reste durable, sa séquence non réutilisée ; l'essai suivant part de la version `ACTIVE`.
4. `PersistentEntityIdentityResolver` sur SQLite ; `TraceabilityLinkId` généré à chaque publication.
5. **Cas d'usage** : l'application enchaîne scan, plan, lecture, publication, état et reçu, en un cas simple et un
   composé ; nul transport ne publie. Un scan incomplet ne publie rien ; l'état n'est complet qu'après succès.
6. **Composition** : chaque provider suit la règle de publication d'un seul ; l'état de composition s'enregistre avant
   la validation du candidat.
7. **Garde** : si un autre provider que celui du projet a contribué à l'`ACTIVE`, toute surface refuse la
   synchronisation simple, avant le scan puis avant l'activation. Seule la CLI remplace, par
   `sync --replace-composition` ; `--force` ne suffit pas.
8. **Reçu** : `mode` et `lastSuccessfulMode` disent l'exécuté, jamais `INCREMENTAL` si publié. CLI et MCP posent
   `INCREMENTAL_EXECUTOR_UNAVAILABLE`, sauf raison plus précise. Sans changement : décomptes de l'`ACTIVE`.
9. **HTTP** : la route `sync` publie en `FULL_REBUILD` forcé, garde comprise ; `POST /api/v1/projects` est idempotent
   par racine.
10. **MCP** : `sync_project`, `WRITE`, prend un `projectId`, ni chemin ni forçage, sans confirmation ; aucun outil
    n'enregistre un projet.

Périmètre : publication, surfaces. Hors : ADR-0175, ADR-0178, ADR-0084.

## Do's and Don'ts

### Do

- Enregistrer le candidat avant d'allouer sa séquence, et activer en dernier.
- Compter les tentatives `FAILED` dans le calcul de la séquence.
- Lire `published`, pas `mode`, pour savoir si un snapshot a été créé.
- Rendre le projet existant quand sa racine est déjà enregistrée.
- Nommer dans le refus les providers et `composition sync`.

### Don't

- Ne pas publier un candidat dont la validation porte un diagnostic `ERROR`.
- Ne pas annoncer `INCREMENTAL` pour une synchronisation qui a publié.
- Ne pas appliquer, promouvoir ni activer un `RequirementDelta` depuis la route de synchronisation.
- Ne pas utiliser de hash sémantique comme `TraceabilityLinkId`.
- Ne pas accepter par MCP un chemin de workspace, ni y servir d'outil qui enregistre un projet.
- Ne pas recopier dans un adaptateur l'enchaînement d'une synchronisation, simple ou composée.
- Ne pas activer un snapshot composé dont l'état de composition n'est pas enregistré.
- Ne pas offrir par HTTP ou MCP le remplacement d'une composition.

## Consequences

### Positive

- Un nouvel essai après un échec tardif ne heurte aucune séquence, et l'échec reste inspectable.
- Une synchronisation échouée laisse la baseline lisible.
- Enregistrer, synchroniser et interroger se fait entièrement par HTTP ; synchroniser et interroger, par MCP.
- Les trois surfaces ont les mêmes préconditions et le même reçu.
- Le contenu d'un provider ne disparaît d'un projet composé que sur demande explicite.

### Negative

- Un seul fichier modifié réécrit tout le snapshot.
- Les séquences publiées ne sont pas contiguës.
- La CLI et MCP d'un côté, le HTTP de l'autre, n'ont pas la même politique quand rien n'a changé.
- Un premier enregistrement passe par la CLI ou HTTP.
- Un client HTTP ou MCP ne rafraîchit pas un projet composé : il est renvoyé à la CLI.
- Une composition dont un provider rejette une source est refusée en entier.

### Risks

- L'asymétrie avec HTTP peut passer pour une dérive : un test commun aux surfaces la tient.
- Un exécuteur incrémental, s'il arrive, rouvre les points 8 et 9.
- Un client MCP qui enchaîne les synchronisations occupe la base : l'échéance des handlers (ADR-0106) borne chaque
  appel.

### Réversibilité

Un exécuteur incrémental pourrait s'ajouter sans migration : la planification et le vocabulaire existent. Changer le
sens de `mode` romprait le contrat des reçus. Retirer `sync_project` romprait les clients MCP qui l'appellent, et
retirer `--replace-composition` les scripts qui remplacent une composition.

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
- `SynchronizationHasOneUseCaseArchitectureTest` (`morpheus-architecture-tests`) : aucun transport n'appelle le
  planificateur de synchronisation ni ne publie un snapshot ; seule la CLI remplace une composition.
- `ProjectCompositionSynchronizationTest` (`morpheus-application`) : ordre des écritures d'une publication composée,
  chaque interruption, règle de publication appliquée à chaque provider, provider indécis ou perdu, scan incomplet.
- `ProjectSynchronizationTest` (`morpheus-application`) : garde avant le scan sans aucune écriture, puis avant
  l'activation, composition concurrente comprise.
- `ComposedSnapshotRefusalOnEverySurfaceTest` (`morpheus-architecture-tests`) : même refus par CLI, MCP et HTTP, et
  remplacement par la CLI. `RemoteSynchronizationOfAComposedProjectTest` (`morpheus-api`) : le refus du serveur distant.
- `MorpheusCompositionCliTest` (`morpheus-cli`) : état de synchronisation après une composition, refus d'une lecture
  incomplète.
- `contracts/public-surfaces.tsv`, lignes `project.sync` et `project.register` : surfaces servies et sentinelles.

### Manual Enforcement

- La revue vérifie qu'aucune reprojection technique n'appelle `publishFull`.

## References

- Changements OpenSpec : `synchronize-a-project-through-one-application-use-case`,
  `let-an-mcp-client-list-projects-and-synchronize-one`,
  `2026-12-30-publish-a-composed-snapshot-through-an-application-use-case`.
- Vues arc42 : [section 6.1, synchronisation d'un projet](../arc42/06-vue-execution.md).
- Étude ou PR : [VALIDATION_M9](../../project/validation/VALIDATION_M9.md),
  [VALIDATION_M11](../../project/validation/VALIDATION_M11.md).
- Remplace : [ADR-0193](../../project/history/adr/DATA-0193-publication-complete-par-un-seul-cas-d-usage.md) · Remplacé par : —
- Voir aussi : [ADR-0084](ARCH-0084-provider-neutral-multi-provider-composition.md) (composition),
  [ADR-0143](DATA-0143-snapshots-versionnes-et-concurrence-bornee.md) (activation),
  [ADR-0175](DATA-0175-detection-de-changement-des-sources-sans-watcher.md) (détection),
  [ADR-0141](DATA-0141-contenu-metier-par-snapshot.md) (contenu),
  [ADR-0183](ARCH-0183-deriver-persister-et-parcourir-la-tracabilite-par-snapshot.md) (traçabilité dérivée).
