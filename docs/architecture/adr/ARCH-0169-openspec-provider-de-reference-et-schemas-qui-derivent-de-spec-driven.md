---
id: ARCH-0169
title: "OpenSpec comme premier provider de référence, lu sous spec-driven ou sous un schéma qui déclare en dériver, sans verrouillage du domaine"
domain: architecture
rules: true
files: ["morpheus-provider-openspec/src/main/java/**/*.java"]
---

# OpenSpec comme premier provider de référence, lu sous spec-driven ou sous un schéma qui déclare en dériver, sans verrouillage du domaine

## Context

MORPHEUS a besoin d'une source de spécifications réelle pour valider ses providers, son ingestion, sa distinction entre
état courant et changement proposé, et sa traçabilité. OpenSpec s'y prête : spécifications dans le dépôt, organisées par
capacités, changements séparés des spécifications courantes (proposition, design, tâches, deltas), workflow compatible
avec plusieurs agents, historique porté par Git.

Ces propriétés ne justifient pas une dépendance structurelle : le format évolue, d'autres sources doivent être
intégrées, certaines notions MORPHEUS n'existent pas dans OpenSpec, et le moteur doit des contrats stables à NEXUS,
JARVIS, la CLI et MCP.

OpenSpec laisse en outre un projet déclarer son propre schéma (`openspec/config.yaml`, clé `schema:`) et le définir sous
`openspec/schemas/<nom>/`. Les trois projets du mainteneur (`morpheus-engine`, `nexus-context-engine`,
`minos-code-intelligence`) déclarent `detailed-uml`, dérivé du schéma officiel, qui ajoute diagrammes et matrices sans
changer la structure lue : `## Why`, `## What Changes`, deltas `## ADDED|MODIFIED|REMOVED|RENAMED Requirements`,
`### Requirement:`, `#### Scenario:`, tâches `- [ ] X.Y`. Une copie de `nexus-context-engine/openspec` dont la seule
ligne `schema:` passe à `spec-driven` est publiée en entier, sans diagnostic (constat AUD-ARC-22,
`docs/project/audits/2026-10-09/findings.md`, revérification du 15/11/2026). La CLI OpenSpec 1.14.3 tolère une clé
`derives:` inconnue dans `schema.yaml` : `openspec schema validate detailed-uml` reste valide.

### Critères de décision

1. Aucune notion d'OpenSpec n'entre dans le domaine. Ce critère prime.
2. MORPHEUS ne se prononce que sur ce qu'il lit, et refuse le reste par son nom.
3. Un projet dont la structure est celle de `spec-driven` se lit sans réécrire sa configuration.

### Alternatives

Pour le provider de référence, étudiées à l'époque (ADR-0169) :

- **Un format MORPHEUS propriétaire** — un moteur et un standard à créer en même temps, sans retour d'expérience.
- **Du Markdown libre seul** — trop peu de structure pour la traçabilité.
- **Un tracker de tickets** — différé : pas une source complète de spécifications vivantes.

Pour admettre un schéma dérivé, étudiées à l'époque (ADR-0169) :

- **`derives:` dans `openspec/config.yaml`** — la déclaration se détache du schéma qu'elle qualifie. Dans `schema.yaml`,
  elle voyage avec lui, et un projet ne peut pas se dire compatible sans porter la définition.
- **Une liste de schémas admis dans MORPHEUS** — chaque schéma dérivé exigerait une version du produit, qui se
  prononcerait sur des schémas qu'il ne voit pas.
- **Déclarer `spec-driven` dans les projets et porter `detailed-uml` ailleurs** — le schéma pilote les gabarits et le
  workflow de rédaction amont.
- **Suivre une chaîne de dérivation** — boucles et profondeur à borner pour aucun besoin constaté.

### Capacités

Le provider déclare les capacités qu'il détecte dans l'arborescence
(`OpenSpecSpecificationProvider#detectCapabilities`) : découverte du projet, spécifications courantes, exigences,
scénarios, changements, décisions de design, tâches, historique et archives. Il ne déclare ni la surveillance
(`WATCH_CHANGES`), ni l'écriture (`WRITE_CHANGE`, `WRITE_TASK_STATE`), ni l'archivage (`ARCHIVE_CHANGE`), ni la lecture
de critères d'acceptation (`READ_ACCEPTANCE_CRITERIA`). La correspondance entre artefacts OpenSpec et concepts MORPHEUS
est tenue dans
l'[étude du provider OpenSpec](../../project/research/openspec-provider-study.md) (§5).

## Decision

**Statut : acceptée (2026-11-16).** Responsable : mainteneur du dépôt.

OpenSpec est le **premier provider de référence** : *OpenSpec-first, not OpenSpec-locked*.
`OpenSpecSpecificationProvider`, adaptateur du port `SpecificationProvider`, l'intègre ; sa connaissance du format
s'arrête à la frontière d'ingestion.

1. **Aucun type OpenSpec dans le domaine ni dans l'application** ; un second provider le prouve (ADR-0178).
2. **Schéma supporté explicite.** Le provider lit `SUPPORTED_SCHEMA` (`spec-driven`) et un schéma de projet qui
   **déclare** en dériver : `derives: spec-driven` dans `openspec/schemas/<schema>/schema.yaml` du même workspace.
3. **Dériver engage les catégories de `spec-driven`, et rien de plus** : mêmes capacités, schéma rapporté sous son nom
   déclaré ; les artefacts propres au schéma dérivé ne créent aucune catégorie.
4. **Un seul niveau, un seul parent.** Tout autre schéma est refusé à la sonde : `UNSUPPORTED`,
   `UNSUPPORTED_PROVIDER_SCHEMA`, aucune capacité, motif nommé dans `reason`. Une définition illisible, symbolique ou
   non régulière est `INVALID`, `INVALID_SOURCE`, source relative au workspace.
5. **Lecture d'abord** ; une mutation relève d'une capacité distincte (ADR-0187).
6. **Courant et proposé restent deux dimensions séparées** (ADR-0136).
7. **Provenance** : tout élément ingéré renvoie à son fichier source.

Périmètre : `morpheus-provider-openspec`. Hors périmètre : un parent autre que `spec-driven`, une chaîne de dérivation,
la lecture des artefacts propres à un schéma dérivé, une dérivation déclarée hors de la définition du schéma.

## Do's and Don'ts

### Do

- Garder toute connaissance du format OpenSpec dans `morpheus-provider-openspec`.
- Nommer le motif d'un schéma refusé : `invalid-schema-name`, `schema-definition-missing`, `no-declared-parent` ou
  `unsupported-parent`.
- Valider le nom de schéma comme un segment de chemin unique avant de construire `openspec/schemas/<schema>/`.
- Lire la définition du schéma par `SafeWorkspaceFileResolver` ou la session du budget d'ingestion, et n'en extraire que
  la valeur scalaire de `derives`.
- Ne déclarer une capacité que si le provider la détecte dans la source.

### Don't

- Ne pas tenir dans MORPHEUS une liste de schémas dérivés admis.
- Ne pas suivre un parent déclaré au-delà d'un niveau, ni introduire un parseur YAML général dans le provider.
- Ne pas confondre un delta de changement et l'état courant d'une spécification.
- Ne pas faire écrire le provider de lecture.

## Consequences

### Positive

- Les projets qui écrivent sous un schéma dérivé de `spec-driven` sont ingérés sans réécrire leur configuration.
- La déclaration est portée par le schéma, pas par une version de MORPHEUS.
- La séparation entre état courant et changement proposé se teste sur les fixtures `experiments/m0/fixtures/openspec-*`.

### Negative

- La sonde lit un fichier de plus pour un schéma autre que `spec-driven`.
- La déclaration est une affirmation du projet : un contenu qui ne suit pas la structure n'est refusé qu'à la lecture
  (catégorie `FAILED`, diagnostic attribué), pas à la sonde.
- MORPHEUS ne tire rien des diagrammes ni des matrices propres à `detailed-uml`.

### Risks

- Biais du domaine vers OpenSpec : tenu par l'interdit de dépendance et la preuve du second provider.
- Évolution incompatible du format : contenue par le schéma supporté explicite, les fixtures et le refus nommé.
- Schéma dérivé qui diverge de `spec-driven` sans retirer sa déclaration : visible aux diagnostics de lecture.

### Réversibilité

Le provider de référence peut changer sans toucher à la stratégie provider ni au domaine. OpenSpec est réévalué si
apparaissent une instabilité de format incompatible avec une intégration fiable, une impossibilité de reconstruire les
informations nécessaires, des contraintes de licence incompatibles, un coût d'adaptation disproportionné ou une
dépendance technique qui fuit dans le domaine.

## Compliance and Enforcement

### Automated Enforcement

- Règle Archgate `ARCH-0169-openspec-provider-de-reference-et-schemas-qui-derivent-de-spec-driven.rules.ts` :
  `openspec-provider-declares-no-write-capability`.
- `LayerDependencyTest` (`domainMustNotDependOnAdapters`, `applicationMustNotDependOnAdapters`) et
  `ProviderAntiLockInTest` (`morpheus-architecture-tests`) : ni le domaine ni l'application ne dépendent d'un provider,
  et un consommateur neutre lit les trois formats.
- `OpenSpecSpecificationProviderTest` (`morpheus-provider-openspec`) : refus d'un schéma inconnu sur la fixture
  `openspec-unsupported-schema`, schéma dérivé lu comme `spec-driven`
  (`aSchemaThatDeclaresItDerivesFromSpecDrivenIsReadAsSpecDriven`), un refus nommé par motif, une définition illisible
  ou symbolique `INVALID`.

### Manual Enforcement

- La revue vérifie la provenance jusqu'au fichier source, l'absence d'écriture dans le provider de lecture et l'absence
  de parseur YAML général.

## References

- Changement OpenSpec : `openspec/changes/archive/2026-11-16-accept-a-declared-derived-openspec-schema/` ; spécification
  [`openspec-provider-reading`](../../developer/specifications/openspec-provider-reading.md).
- Vues arc42 : [section 4, stratégie de solution](../arc42/04-strategie-solution.md).
- Étude ou PR : [étude du provider OpenSpec](../../project/research/openspec-provider-study.md) ;
  [VALIDATION_M0](../../project/validation/VALIDATION_M0.md).
- [ADR-0178](ARCH-0178-un-projet-porte-le-provider-avec-lequel-il-est-enregistre-et-seul-le-cablage-du-processus-construit-un-provider.md) — domaine propre à MORPHEUS, second provider.
- [ADR-0136](ARCH-0136-etat-temporel-et-occurrences-versionnees.md) — état courant et état proposé.
- [ADR-0028](BE-0028-unified-provider-read-contract.md) — contrat de lecture provider unifié.
- [ADR-0187](SEC-0187-separer-la-lecture-de-l-ecriture-controlee.md) — écritures contrôlées.
- Remplace : [ADR-0002](../../project/history/adr/0002-openspec-reference-provider.md) · Remplacé par : —
