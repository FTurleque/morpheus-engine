# §8 — Concepts transverses

> **Sources actives** : `pom.xml`, ADR, code du HEAD `main`, preuves R3/D2,
> `morpheus-architecture-tests/` et contrats publics.

---

## 8.1 Modèle du domaine et identité

Un **projet** est synchronisé en **versions de spécification**, publiées par des **snapshots** ; un seul snapshot est actif
à la fois. Une version porte des exigences et des changements. Un changement porte ses tâches, ses décisions et ses
contraintes, et décrit par des deltas les exigences qu'il modifie. Un lien de traçabilité relie deux entités.

```mermaid
classDiagram
  class ProjectSpecification
  class KnowledgeSnapshotMetadata {
    state
  }
  class SpecificationVersion
  class EntityVersion {
    temporalState
  }
  class Requirement
  class Scenario
  class ChangeProposal
  class RequirementDelta
  class ImplementationTask
  class DesignDecision
  class Constraint
  class AcceptanceCriterion {
    verificationStatus
  }
  class TraceabilityLink {
    relationType
    origin
    resolution
  }

  ProjectSpecification "1" --> "*" KnowledgeSnapshotMetadata
  ProjectSpecification "1" --> "*" SpecificationVersion
  ProjectSpecification "1" --> "*" ChangeProposal
  SpecificationVersion "1" --> "*" EntityVersion
  EntityVersion ..> Requirement : contenu versionné
  Requirement "0..1" --> "*" Scenario
  Requirement "0..1" --> "*" AcceptanceCriterion
  ChangeProposal "0..1" --> "*" AcceptanceCriterion
  ChangeProposal "1" --> "*" RequirementDelta
  RequirementDelta --> Requirement
  ChangeProposal "1" --> "*" ImplementationTask
  ChangeProposal "1" --> "*" DesignDecision
  ChangeProposal "1" --> "*" Constraint
  TraceabilityLink ..> Requirement : source ou cible
  TraceabilityLink ..> ChangeProposal : source ou cible
```

Chaque entité garde sa **provenance** : le provider, l'emplacement de la source et la preuve lue. L'état temporel
(`CURRENT`, `PROPOSED`, `HISTORICAL`) dit de quand date une donnée ; l'état du cycle de vie dit où en est un changement.
Ce sont deux axes distincts. Les types sont dans le
[modèle de domaine courant](../../developer/reference/domain/CURRENT_MODEL.md), les ports qui les lisent et les conservent
dans les [ports courants](../../developer/reference/contracts/CURRENT_PORTS.md), et les définitions dans le
[glossaire](12-glossaire.md).

Quatre notions d'identification ne se confondent pas :

- `DomainIdentity` : l'identité logique, opaque et stable ;
- `EntityVersionId` : une occurrence de l'entité dans une version ;
- `SourceLocator` : l'endroit où la source a été lue ;
- `ExternalReference` : une ressource d'un autre système.

Un chemin, une version ou un identifiant externe ne devient jamais l'identité métier.

---

## 8.2 Authentification et autorisation

### Local

Les surfaces locales restent local-first. Le serveur HTTP local est contraint
par sa politique de host/loopback ; le MCP natif utilise STDIO et n'ouvre pas de
port réseau.

### Remote opt-in

Le mode serveur d'équipe ajoute une frontière réseau contrôlée :

- HTTPS/TLS ;
- authentification Bearer ;
- rôles `READ`, `WRITE`, `ADMIN` ;
- authentification et autorisation séparées : être reconnu ne donne aucun droit ;
- concurrence bornée ;
- racines de workspace autorisées.

Le mode remote ne fournit pas un IAM d'entreprise complet.

---

## 8.3 Sécurité des entrées et du filesystem

Le hardening D2 renforce les frontières qui traitent des données non fiables :

| Frontière | Mécanisme |
|-----------|-----------|
| Workspaces HTTP/remote | `AllowedWorkspaceRoots`, politique de host et résolveurs sûrs |
| Fichiers workspace | `SafeWorkspaceFileResolver` (providers) et `ScanWorkspaceBoundary` (scan) : aucun lien ni évasion avant lecture ([ADR-0157](../adr/SEC-0157-aucun-contenu-n-est-lu-a-travers-un-lien-ni-hors-de-l-espace-de-travail.md)) |
| Ingestion provider | budgets explicites (`ProviderIngestionBudget`) et erreurs bornées ; valeurs et mesures dans [`provider-ingestion-budget`](../../developer/specifications/provider-ingestion-budget.md) |
| JSON | baseline Jackson 3.3.1 + tests de régression de profondeur / parsing |
| Plugins externes | intégrité JAR et activation explicite |
| SQLite | accès transactionnels, checksums de migrations, sécurité du fichier |

Aucune règle de sécurité ne doit dépendre d'une simple convention documentaire
lorsqu'elle peut être testée ou imposée par le code.

---

## 8.4 Données et snapshots

Règles structurantes :

- Une version de spécification et un snapshot sont deux objets distincts.
- Une donnée PROPOSED n'apparaît jamais dans une lecture CURRENT.
- Un candidat n'est visible qu'une fois publié, et l'activation est atomique.
- Un conflit est signalé ; la dernière écriture ne l'emporte jamais en silence.
- L'identité d'un projet dans un portfolio ne dépend pas de son chemin.

SQLite est le backend persistant initial. Les migrations sont versionnées et
vérifiées ; leur numéro courant est une propriété d'implémentation et n'est pas
figé dans cette documentation d'architecture.

---

## 8.5 Interfaces et versionnement

| Surface | Contrat stable |
|---------|---------------|
| HTTP | URI versionnée `/api/v1` |
| MCP | serveur natif STDIO basé sur le SDK Java MCP 2.2.1 |
| CLI | surface locale versionnée par le produit et ses contrats |
| Provider SDK | contrats d'extension derrière `morpheus-provider-sdk` |
| SQLite | migrations forward-only contrôlées par le schema manager |

La valeur **2.2.1** est la version du SDK MCP utilisé par le build ; elle ne
doit pas être présentée comme un numéro de version du protocole MORPHEUS.

---

## 8.6 Gestion des erreurs

| Situation | Comportement attendu |
|-----------|----------------------|
| Provider partiellement lisible | Résultat partiel / diagnostic explicite selon contrat |
| MINOS ou NEXUS indisponible | Dégradation explicite sans perte des faits locaux |
| Transition lifecycle invalide | Aucun changement d'état ; décision/erreur explicite |
| Révision obsolète lors d'une mutation | Pas d'écrasement silencieux |
| Migration SQLite incohérente | Échec explicite plutôt que réparation silencieuse |
| Input externe hors budget | Refus borné et déterministe |
| Workspace hors racines autorisées | Refus avant accès au contenu |

---

## 8.7 Résilience et concurrence

- SQLite tient son journal en mode `PERSIST`. Un fichier `-wal` ou `-shm` à côté de la base est refusé
  (`SqliteDatabaseSecurity`).
- Les opérations applicatives conservent des frontières transactionnelles
  explicites.
- L'écriture d'un journal ne retient pas le serveur distant : `RotatingOperationalLogFile` attend sur un
  `ReentrantLock`, qui libère le thread porteur d'un thread virtuel en attente.
- Le mode remote borne la concurrence et peut retourner une saturation
  explicite plutôt que dégrader silencieusement.
- Les intégrations externes sont optionnelles et fault-isolated.
- Les backups et le restore offline sont des opérations distinctes du runtime
  normal.

---

## 8.8 Configuration

Les paramètres sensibles ou structurants doivent être explicites : arguments,
variables d'environnement, options de lancement ou fichiers d'état possédés par
MORPHEUS selon la fonctionnalité. Cette documentation ne présuppose pas un
unique mécanisme universel de configuration.

Pour le câblage MCP client, l'ownership est enregistré et l'écrasement d'une
entrée étrangère est interdit.

---

## 8.9 Observabilité et preuves

MORPHEUS privilégie des sorties structurées et des preuves reproductibles :

- endpoints d'opérabilité définis par le contrat HTTP ;
- résultats et warnings structurés sur les surfaces publiques ;
- rapports de tests et JaCoCo ;
- SBOM CycloneDX ;
- provenance de build / release ;
- checksums et manifests d'artefacts ;
- preuves exact-head Windows + Linux selon le gate concerné.

Le journal opérationnel s'écrit dans un fichier quand `MORPHEUS_OPERATIONAL_LOGS=file` : une ligne JSON par événement,
valeurs sensibles expurgées, taille et nombre de fichiers bornés
([ADR-0146](../adr/BE-0146-journal-operationnel-slf4j-et-fichier-borne.md)). Le journal d'accès du serveur distant est
distinct ([ADR-0188](../adr/SEC-0188-tracer-les-identites-et-les-acces-distants.md)). Aucun journal n'écrit sur la sortie
standard, que le mode MCP STDIO réserve au protocole.

---

## 8.10 Supply chain

Versions du build :

```text
Java                  21
Maven Wrapper         3.10.3
sqlite-jdbc           3.55.0.0
Jackson BOM           3.3.1
MCP SDK Java          2.2.1
JUnit                 6.1.3
ArchUnit              1.5.1
JaCoCo                0.8.16
CycloneDX plugin      2.9.3
Dependency-Check      13.1.0
```

Le build applique également une analyse Maven bloquante des dépendances
déclarées. Les versions autoritatives restent celles de `pom.xml`.

---

## 8.11 Déploiement, upgrade et rollback

Quatre opérations sont distinctes : mettre à jour le programme, migrer le schéma, revenir à un snapshot antérieur, restaurer
une sauvegarde. Mettre à jour le programme ne vide pas la base. Revenir à un snapshot antérieur ne change pas le schéma.
Une sauvegarde ne modifie pas la base en service.

Une restauration de base est une opération offline explicite. Les migrations de
schéma sont forward-only ; revenir à un ancien binaire nécessite donc de tenir
compte de la compatibilité de la base et des backups disponibles.

---

## 8.12 Qualification

Chaque pull request est qualifiée sur Ubuntu et Windows par le job `exact-head` de `ci.yml` :

- Ubuntu exécute le gate M21, d'intégrité et de convergence des surfaces ;
- Windows exécute le gate M28, qui construit et installe aussi les installeurs. Une pull request qui ne change que de la
  documentation n'y exécute que `mvnw clean verify`.

Les preuves de chaque jalon et de chaque release sont conservées dans
[`docs/project/validation/`](../../project/validation/README.md).
