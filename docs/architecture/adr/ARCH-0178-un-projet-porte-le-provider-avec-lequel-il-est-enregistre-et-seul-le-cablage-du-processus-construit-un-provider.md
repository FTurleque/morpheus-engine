---
id: ARCH-0178
title: "Un projet porte le provider avec lequel il est enregistré, et seul le câblage du processus construit un provider"
domain: architecture
rules: true
files: ["morpheus-domain/src/main/java/**/*.java", "**/pom.xml", "morpheus-api/src/main/java/**/*.java", "morpheus-cli/src/main/java/**/*.java", "morpheus-mcp/src/main/java/**/*.java"]
---

# Un projet porte le provider avec lequel il est enregistré, et seul le câblage du processus construit un provider

## Context

MORPHEUS lit des spécifications de plusieurs sources : OpenSpec, Markdown structuré, formats futurs ou systèmes
externes. OpenSpec est le provider de référence (ADR-0169), d'où un risque classique : concevoir le domaine à l'image du
premier format disponible, et perdre l'indépendance, la stabilité des contrats publics et la capacité d'intégrer
d'autres sources.

La neutralité se joue à deux endroits. **Au port**, un second provider la prouve (`ProviderAntiLockInTest`). **Au
transport**, elle est fausse dès qu'une commande ou une route construit en dur le lecteur d'un format : un répertoire
Structured Markdown s'enregistre, puis se synchronise par le lecteur OpenSpec, qui n'y trouve rien (constat AUD-ARC-25
de l'audit du 17/11/2026, six sites mesurés). Le projet enregistré doit donc dire quel provider le lit.

### Critères de décision

1. Un provider embarqué de plus ne modifie ni le domaine, ni un cas d'usage public, ni un transport. Ce critère prime.
2. L'API publiée aux auteurs de plugins ne change pas pour une donnée que seul le registre connaît.
3. Un choix de provider n'est jamais silencieux.

### Alternatives

Sur le modèle du domaine, étudiées à l'époque (ADR-0135) :

- **Exposer le modèle du premier provider** — couplage irréversible et contrats instables.
- **Des documents Markdown bruts** — le texte peut rester preuve ou contenu source, mais ne permet pas de requêtes
  fiables de traçabilité.
- **L'union de tous les formats connus** — un domaine guidé par les fournisseurs au lieu des cas d'usage.

Sur le provider d'un projet, étudiées à l'époque (ADR-0178) :

- **La neutralité au port seulement** — la promesse reste fausse pour tout provider embarqué autre qu'OpenSpec.
- **Le provider sur `ProjectSpecification`** — ce type du domaine est produit par chaque lecteur, plugin de référence et
  SDK compris : l'API publiée changerait.
- **Un choix explicite à l'enregistrement** — une surface publique qu'aucun cas constaté n'exige ; la priorité décide,
  et la réponse nomme le choix.
- **Sonder à la migration le provider des projets existants** — une migration SQL ne lit pas le workspace, qui peut
  avoir disparu ; `openspec` est le seul provider de leur publication.

### Du format externe au domaine

Le flux de lecture est `format externe -> provider -> ingestion -> domaine`. Les concepts du domaine
(`ProjectSpecification`, `Specification`, `Requirement`, `Scenario`, `ChangeProposal`, `Constraint`, `DesignDecision`,
`AcceptanceCriterion`, `ImplementationTask`, `SpecificationVersion`, `Evidence`, `TraceabilityLink`,
`ExternalReference`) sont les mêmes pour tous. Une même clé externe dans deux providers n'est pas la même identité
MORPHEUS : `(openspec, requirement, X) != (synthetic-json, requirement, X)`.

Le catalogue des providers publiables associe à chaque identifiant son provider, son lecteur, ses répertoires sources
(constante du module du provider) et sa priorité, celle de `composition sync` (OpenSpec 100, Structured Markdown 50).
L'enregistrement n'emploie pas `ProviderSelectionPolicy`, qui choisit sans le dire à égalité.

### Le provider de vérification

`morpheus-provider-synthetic` prouve l'architecture, il n'est pas un produit. Il implémente les mêmes ports qu'OpenSpec,
lit `morpheus-spec.json` (oracle : `experiments/m0/fixtures/synthetic-basic/morpheus-spec.json`) sans inventer ni titre
de spécification ni action de scénario, déclare les capacités de `SyntheticSpecificationProvider` et garde son parseur
JSON dans `com.morpheus.provider.synthetic`, sans dépendance externe. Son schéma n'a aucune garantie de compatibilité.

## Decision

**Statut : acceptée (2026-12-22).** Responsable : mainteneur du dépôt.

Les concepts publics du domaine naissent des cas d'usage MORPHEUS, jamais d'un provider, et le projet enregistré dit qui
le lit : un provider s'ajoute ainsi sans toucher un transport. Toute lecture d'un format externe passe par un adaptateur
derrière `SpecificationProvider` et `SpecificationContentReader`, puis par la normalisation.

1. Aucun type de provider ou de SDK dans le domaine ni dans un contrat de l'application ; l'identité externe est
   scopée par provider et n'est jamais l'identité MORPHEUS.
2. Un consommateur de port ne branche pas sur l'identifiant du provider ; un provider s'ajoute sans modifier le domaine
   ni les cas d'usage publics, et ne déclare que les capacités qu'il normalise.
3. Un projet porte son provider (`ProjectStoreEntry.providerId`, colonne `provider_id`), fixé une fois par
   `ProjectRegistration`, que la CLI et HTTP appellent. La plus haute priorité du catalogue l'emporte ; la réponse nomme
   le provider retenu et les autres. Aucun provider (`NO_PROVIDER_FOUND`) ou deux de même plus haute priorité
   (`MULTIPLE_PROVIDER_MATCHES`) : refus, sans rien persister. Les projets antérieurs à la colonne reçoivent `openspec`.
4. La publication, l'analyse d'un changement et la résolution de `WRITE_CHANGE` lisent le provider du projet dans le
   catalogue ; un provider que le launcher n'embarque pas est refusé par son nom avant toute lecture.
5. Seul le câblage du processus (`PackagedProviders`) construit un provider : aucune autre classe de `api`, `cli` ou
   `mcp` n'appelle le constructeur d'un type de `com.morpheus.provider`.
6. `morpheus-provider-synthetic` est verification-only, de portée `test`.

Périmètre : domaine, application, providers, transports. Hors périmètre : le choix du provider de référence (ADR-0169).

## Do's and Don'ts

### Do

- Définir un concept public à partir d'un cas d'usage, dans `morpheus-domain`.
- Faire passer une écriture vers un format externe par un adaptateur explicite.
- Mapper un statut provider vers un concept MORPHEUS, ou le garder en métadonnée externe ; conserver `Evidence` et
  `ExternalReference` pour ne pas perdre d'information.
- Employer le même vocabulaire `ReadCategory` pour tous les providers.
- Tester le domaine sans OpenSpec ni autre provider installé.
- Enregistrer un projet par `ProjectRegistration` seulement, et lire son provider sur `ProjectStoreEntry`.
- Recevoir le catalogue des providers publiables du câblage du processus.

### Don't

- Ne pas exposer un type, un nom d'état ou un chemin de fichier de provider dans le domaine ou un contrat de
  l'application (`NormalizedProjectContent`, `ProviderReadResult`).
- Ne pas faire d'un chemin de fichier d'un provider une identité métier universelle sans justification.
- Ne pas faire dépendre `com.morpheus.domain..` ni `com.morpheus.application..` d'un paquet `provider..`.
- Ne pas modifier un cas d'usage public pour accueillir un provider, hors extension légitime du domaine.
- Ne pas réécrire le provider d'un projet enregistré à une publication.
- Ne pas choisir un provider à l'enregistrement par l'ordre des identifiants.
- Ne pas exposer le provider synthétique comme fonctionnalité utilisateur, ni donner une dépendance externe à son
  parseur JSON.
- Ne pas contourner cette frontière sans un ADR explicite.

## Consequences

### Positive

- Un projet Structured Markdown se publie par son provider, de la CLI comme de HTTP.
- Une seule inscription, un seul catalogue : un provider embarqué de plus s'ajoute au câblage.
- `morpheus-api` ne compile aucun provider.
- Le domaine se teste sans provider réel, et le provider synthétique sert de fixture déterministe aux autres modules.

### Negative

- Chaque provider coûte un mapping, des règles de normalisation et des tests de conformité ; certaines structures
  paraissent dupliquées.
- Le schéma porte une colonne de plus (V028), et les constructeurs des classes de capacité et des serveurs un paramètre.
- Un répertoire qu'aucun provider ne supporte est refusé dès l'enregistrement.

### Risks

- **Priorité qui masque un provider** : un répertoire à la fois OpenSpec et Markdown s'enregistre avec OpenSpec. La
  réponse nomme le choix et les autres candidats.
- **Provider non embarqué** : un projet enregistré par un autre launcher est refusé par le nom de son provider, sans
  état de synchronisation en échec.
- **Fuite indirecte** : sans type technique, des noms ou des états peuvent reproduire un provider. Revue et test avec un
  second provider.
- **Abstraction trop générique** ou modèle théorique : valider chaque concept avec au moins un cas réel.

### Réversibilité

La colonne `provider_id` est additive et a une valeur par défaut. Revenir à un provider choisi par les transports
rendrait impubliables par leur lecteur les projets enregistrés avec un autre provider qu'OpenSpec.

## Compliance and Enforcement

### Automated Enforcement

- Règle Archgate `ARCH-0178-un-projet-porte-le-provider-avec-lequel-il-est-enregistre-et-seul-le-cablage-du-processus-construit-un-provider.rules.ts` ([source](ARCH-0178-un-projet-porte-le-provider-avec-lequel-il-est-enregistre-et-seul-le-cablage-du-processus-construit-un-provider.rules.ts)) :
  `domain-names-no-provider`, et `synthetic-provider-is-test-scoped`, qui dispense `morpheus-coverage-report`,
  agrégateur de couverture non livré.
- `LayerDependencyTest` (`morpheus-architecture-tests`) : `domainMustNotDependOnAdapters`,
  `applicationMustNotDependOnAdapters`.
- `ProviderAntiLockInTest` : les trois providers implémentent le même port de lecture, un consommateur neutre lit les
  trois formats, des clés externes identiques restent scopées par provider.
- `AdapterSiblingArchitectureTest` : les providers intégrés ne dépendent pas du SDK de plugins.
- `TransportsReadAProjectThroughTheProviderPortTest` : `aTransportReachesAProviderOnlyThroughThePort`,
  `onlyTheNamedWiringConstructsAProviderTypeInATransport` (bytecode, vue en échec),
  `theNamedWiringStillConstructsEveryPackagedProvider` et `aTransportNamesNoDirectoryAProviderReads` (décisions 4 et 5).
- `ProjectRegistrationPersistenceParityTest`, `ProjectRegistrationTest`, `PublishableProviderCatalogTest`,
  `RegisteredProjectWriteCapabilityResolverTest` et `ReleasedSchemaUpgradeTest` (décisions 3 et 4).
- `SyntheticSpecificationProviderTest` et `SyntheticSpecificationContentReaderTest` (`morpheus-provider-synthetic`).

### Manual Enforcement

- La revue vérifie l'absence de nom, d'état ou de chemin provider dans les interfaces du domaine (décision 1), et que
  l'ajout d'un provider ne modifie pas les cas d'usage publics (décision 2).

## References

- Changement OpenSpec : `publish-a-project-through-the-provider-it-was-registered-with`.
- Vues arc42 : [section 4, stratégie de solution](../arc42/04-strategie-solution.md).
- Étude ou PR : audit du 17/11/2026, constat AUD-ARC-25 (`docs/project/audits/2026-11-17/findings.md`) ;
  [VALIDATION_M2](../../project/validation/VALIDATION_M2.md).
- [ADR-0169](ARCH-0169-openspec-provider-de-reference-et-schemas-qui-derivent-de-spec-driven.md) — OpenSpec provider de référence.
- [ADR-0162](ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md) — racines de composition nommées.
- [ADR-0182](DATA-0182-isoler-la-persistance-derriere-des-ports-avec-sqlite-pour-backend.md) — persistance derrière `SpecificationKnowledgeStore`.
- [ADR-0168](DATA-0168-identite-de-domaine-generee-dans-l-ordre.md) — identité de domaine scopée par provider.
- [ADR-0011](BE-0011-provider-capability-negotiation.md) — négociation des capacités.
- [ADR-0028](BE-0028-unified-provider-read-contract.md) — contrat de lecture unifié.
- [ADR-0187](SEC-0187-separer-la-lecture-de-l-ecriture-controlee.md) — capacité d'écriture distincte.
- Remplace : [ADR-0135](../../project/history/adr/ARCH-0135-domaine-propre-et-neutralite-multi-provider.md) · Remplacé par : —
