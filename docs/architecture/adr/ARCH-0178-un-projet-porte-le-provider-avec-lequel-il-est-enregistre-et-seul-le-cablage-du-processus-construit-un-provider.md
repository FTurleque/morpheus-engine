---
id: ARCH-0178
title: "Un projet porte le provider avec lequel il est enregistré, et seul le câblage du processus construit un provider"
domain: architecture
rules: true
files: ["morpheus-domain/src/main/java/**/*.java", "**/pom.xml", "morpheus-api/src/main/java/**/*.java", "morpheus-cli/src/main/java/**/*.java", "morpheus-mcp/src/main/java/**/*.java"]
---

# Un projet porte le provider avec lequel il est enregistré, et seul le câblage du processus construit un provider

- Statut : **Proposée**
- Date : 2026-12-18
- Remplace : ADR-0178

## Context

MORPHEUS comprend des spécifications et des intentions qui viennent de plusieurs sources : OpenSpec, Markdown
structuré, formats futurs ou systèmes externes. OpenSpec est le provider de référence (ADR-0169), ce qui crée un
risque classique : concevoir le domaine en reproduisant la structure du premier format disponible, et perdre
l'indépendance, la stabilité des contrats publics et la capacité d'intégrer d'autres sources.

Le domaine MORPHEUS (`ProjectSpecification`, `Specification`, `Requirement`, `Scenario`, `ChangeProposal`,
`Constraint`, `DesignDecision`, `ImplementationTask`, `Evidence`, `TraceabilityLink`, `ExternalReference`) naît des cas
d'usage, pas d'un format. Le flux de lecture est `format externe -> provider -> ingestion -> domaine`, par les ports
`SpecificationProvider` et `SpecificationContentReader`. Une même clé externe dans deux providers n'est pas la même
identité MORPHEUS : `(openspec, requirement, X) != (synthetic-json, requirement, X)`. Le provider
`morpheus-provider-synthetic` démontre l'architecture extensible ; il n'est pas un provider produit.

Cette neutralité était prouvée au port seulement (`ProviderAntiLockInTest`), pas au transport. Le constat AUD-ARC-25
de l'audit du 17/11/2026 la mesure : six sites des transports construisaient en dur le lecteur ou le provider OpenSpec
(`MorpheusProjectCli`, `MorpheusChangeCli`, `MorpheusControlledLifecycleCli`, `CliProjectWriteCapabilityResolver`,
`MorpheusCompositionCli`, `MorpheusProjectSyncApiService`), et les transports nommaient les répertoires d'OpenSpec. Un
répertoire Structured Markdown s'enregistrait puis se synchronisait par le lecteur OpenSpec, qui n'y trouvait rien. Le
projet enregistré ne portait aucun provider.

Options étudiées :

| Option | Verdict | Raison |
|---|---|---|
| Neutralité au port seulement, OpenSpec seul au transport | Rejetée | La promesse multi-provider reste fausse pour tout autre provider embarqué |
| Le provider sur `ProjectSpecification` (domaine) | Rejetée | Produit par chaque lecteur, dont le plugin de référence et le SDK : l'API publiée aux auteurs de plugins changerait pour une donnée que seul le registre connaît |
| Le provider sur l'entrée persistée du projet, résolu par un catalogue câblé par le processus | Retenue | Une seule inscription, aucun transport ne choisit un provider, aucun type d'API publiée ne change |
| Sélection explicite du provider à l'enregistrement | Écartée | Ajoute une surface publique qu'aucun cas constaté n'exige ; la priorité décide, et la réponse nomme le choix |
| Sonder à la migration le provider des projets existants | Écartée | Une migration SQL ne lit pas le workspace, qui peut avoir disparu : `openspec`, seul provider de leur publication jusque-là |

Le catalogue des providers publiables associe à chaque identifiant son provider, son lecteur, ses répertoires sources
(constante du module du provider) et sa priorité. Les priorités sont celles de `composition sync` (OpenSpec 100,
Structured Markdown 50). L'enregistrement n'emploie pas `ProviderSelectionPolicy`, qui choisit sans le dire à égalité.

## Decision

Les concepts publics du domaine naissent des cas d'usage MORPHEUS, jamais d'un provider. Toute lecture d'un format
externe passe par un adaptateur derrière `SpecificationProvider` et `SpecificationContentReader`, puis par la
normalisation.

1. Aucun type de provider ou de SDK dans le domaine ni dans un contrat de l'application ; l'identité externe est
   scopée par provider et n'est jamais l'identité MORPHEUS.
2. Un consommateur de port ne branche pas sur l'identifiant du provider ; un provider s'ajoute sans modifier le domaine
   ni les cas d'usage publics, et ne déclare que les capacités qu'il normalise.
3. Un projet porte son provider (`ProjectStoreEntry.providerId`, colonne `provider_id`), fixé une fois par
   l'enregistrement unique `ProjectRegistration` de l'application, que la CLI et HTTP appellent. La plus haute priorité
   du catalogue l'emporte ; la réponse nomme le provider retenu et les autres ; un répertoire qu'aucun provider ne
   supporte (`NO_PROVIDER_FOUND`) ou deux providers de même plus haute priorité (`MULTIPLE_PROVIDER_MATCHES`) sont
   refusés, sans rien persister. Les projets antérieurs à la colonne reçoivent `openspec`.
4. La publication, l'analyse d'un changement et la résolution de `WRITE_CHANGE` lisent le provider du projet dans le
   catalogue ; un provider que le launcher n'embarque pas est refusé par son nom avant toute lecture.
5. Seul le câblage du processus (`PackagedProviders`) construit un provider : aucune autre classe de `api`, `cli` ou
   `mcp` n'appelle le constructeur d'un type de `com.morpheus.provider`.

`morpheus-provider-synthetic` est verification-only, de portée `test`.

## Do's and Don'ts

### Do

- Définir un concept public à partir d'un cas d'usage, dans `morpheus-domain`.
- Passer toute lecture d'un format externe par `SpecificationProvider` et `SpecificationContentReader`.
- Écrire un consommateur de port qui fonctionne avec chaque provider, sans tester son identifiant.
- Enregistrer un projet par `ProjectRegistration` seulement, et lire son provider sur `ProjectStoreEntry`.
- Recevoir le catalogue des providers publiables du câblage du processus.
- Garder `morpheus-provider-synthetic` en portée `test`.

### Don't

- Ne pas exposer un type, un état ou un chemin de provider dans le domaine ou un contrat de l'application.
- Ne pas faire dépendre `com.morpheus.domain..` ni `com.morpheus.application..` d'un paquet `provider..`.
- Ne pas utiliser un identifiant externe comme identité MORPHEUS.
- Ne pas construire un provider ni un lecteur dans une classe de `api`, `cli` ou `mcp` hors de `PackagedProviders`.
- Ne pas réécrire le provider d'un projet enregistré à une publication.
- Ne pas choisir un provider à l'enregistrement par l'ordre des identifiants.

## Consequences

### Positives

- Un projet Structured Markdown se publie par son provider, de la CLI comme de HTTP : la neutralité est prouvée au
  transport.
- Une seule inscription, un seul catalogue : un provider embarqué de plus s'ajoute au câblage, sans toucher un transport.
- `MorpheusProjectSyncApiService` sort de `COMPOSITION_ROOTS` et `morpheus-api` ne compile plus aucun provider.

### Négatives

- Une migration de schéma (V028) et un paramètre de plus dans les constructeurs des classes de capacité et des serveurs.
- Un répertoire qu'aucun provider ne supporte est refusé à l'enregistrement, et non plus à la synchronisation.

### Risques

- **Priorité qui masque un provider** : un répertoire à la fois OpenSpec et Markdown s'enregistre avec OpenSpec. Réponse :
  la réponse nomme le choix et les autres candidats.
- **Provider non embarqué** : un projet enregistré par un launcher qui n'embarque pas son provider est refusé par son
  nom, sans état de synchronisation en échec.
- **Fuite indirecte de concepts provider** : sans type technique, des noms ou des états peuvent encore reproduire un
  provider. Réponse : revue et test avec un second provider.

## Compliance and Enforcement

- Règle Archgate `ARCH-0178-un-projet-porte-le-provider-avec-lequel-il-est-enregistre-et-seul-le-cablage-du-processus-construit-un-provider.rules.ts` : `domain-names-no-provider`, `synthetic-provider-is-test-scoped`.
- `morpheus-architecture-tests/src/test/java/com/morpheus/architecture/LayerDependencyTest.java`
  (`domainMustNotDependOnAdapters`, `applicationMustNotDependOnAdapters`).
- `ProviderAntiLockInTest` : les trois providers implémentent le même port de lecture, un consommateur neutre lit les
  trois formats, des clés externes identiques restent scopées par provider.
- `AdapterSiblingArchitectureTest` : les providers intégrés ne dépendent pas du SDK de plugins.
- `TransportsReadAProjectThroughTheProviderPortTest` : `aTransportReachesAProviderOnlyThroughThePort`,
  `onlyTheNamedWiringConstructsAProviderTypeInATransport` (règle sur le bytecode, vue en échec sur un
  `new OpenSpecSpecificationContentReader()` écrit dans `MorpheusProjectCli`, puis retiré),
  `theNamedWiringStillConstructsEveryPackagedProvider` (contrôle que la règle n'est pas vide) et
  `aTransportNamesNoDirectoryAProviderReads` (décisions 4 et 5).
- `ProjectRegistrationPersistenceParityTest`, `ProjectRegistrationTest`, `PublishableProviderCatalogTest`,
  `RegisteredProjectWriteCapabilityResolverTest` et `ReleasedSchemaUpgradeTest` (décisions 3 et 4).
- `AdapterCompositionRootArchitectureTest` : la liste des racines de composition ne contient plus
  `MorpheusProjectSyncApiService`.
- Revue : absence de nom ou d'état provider dans les interfaces du domaine (décision 1), non-modification des cas
  d'usage publics à l'ajout d'un provider (décision 2).

## References

- [ADR-0178](ARCH-0178-un-projet-porte-le-provider-avec-lequel-il-est-enregistre-et-seul-le-cablage-du-processus-construit-un-provider.md) — décision remplacée.
- [ADR-0169](ARCH-0169-openspec-provider-de-reference-et-schemas-qui-derivent-de-spec-driven.md) — OpenSpec premier
  provider, sans verrouillage ; reste le choix du provider de référence.
- [ADR-0162](ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md) —
  racines de composition nommées ; `MorpheusProjectSyncApiService` n'en est plus une.
- [ADR-0182](DATA-0182-isoler-la-persistance-derriere-des-ports-avec-sqlite-pour-backend.md) — persistance derrière `SpecificationKnowledgeStore`.
- [ADR-0168](DATA-0168-identite-de-domaine-generee-dans-l-ordre.md) — identité de domaine scopée par provider.
- [ADR-0011](BE-0011-provider-capability-negotiation.md) — négociation des capacités d'un provider.
- [ADR-0028](BE-0028-unified-provider-read-contract.md) — contrat de lecture unifié des providers.
- [ADR-0187](SEC-0187-separer-la-lecture-de-l-ecriture-controlee.md) — la capacité d'écriture reste distincte.
- Audit du 17/11/2026, constat AUD-ARC-25 : `docs/project/audits/2026-11-17/findings.md`.
- Changement OpenSpec `publish-a-project-through-the-provider-it-was-registered-with`.
