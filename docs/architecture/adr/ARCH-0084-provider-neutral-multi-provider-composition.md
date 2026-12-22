---
id: ARCH-0084
title: "Composition multi-provider provider-neutral, déterministe et explicable"
domain: architecture
rules: true
files: ["**/src/main/java/**/*.java"]
---

# Composition multi-provider provider-neutral, déterministe et explicable

## Context

Un même projet peut être lu par plusieurs providers : OpenSpec, Markdown structuré ou Synthetic. Leurs contenus se
recouvrent, et chaque provider donne ses propres identités (ADR-0168) : une exigence lue deux fois porte deux
`DomainIdentity`. Il faut réunir ces lectures sans que l'ordre d'exécution devienne une règle métier, sans perdre la
provenance et sans laisser un type OpenSpec ou Markdown entrer dans le domaine ou l'application.

```text
provider adapter
    -> normalized ProviderContribution
    -> MultiProviderCompositionService
    -> ComposedProjectContent + CompositionConflict*

provider identifier != DomainIdentity
source path         != identity
similar text        != same entity
```

### Critères de décision

1. Aucune valeur observée ne disparaît en silence. Ce critère prime.
2. Un rapprochement s'explique par une clé, pas par une ressemblance.
3. Le résultat ne dépend pas de l'ordre de lecture.

### Alternatives

Toutes ont été étudiées à l'époque (ADR-0084).

- **Fusionner dans l'ordre des providers** — last-write-wins implicite, impossible à expliquer.
- **Prendre le chemin source comme identité** — déplacer un fichier changerait l'identité métier.
- **Faire connaître OpenSpec au provider Markdown** — couple deux adaptateurs frères et ferme la composition à un
  troisième.
- **Rapprocher par similarité textuelle** — heuristique non démontrable, ambiguïtés silencieuses.
- **Ne garder que l'observation du provider prioritaire** — la clé logique le permettrait, mais les scénarios,
  contraintes, critères et liens de l'entité écartée la référencent. Les laisser rend ces références orphelines ; les
  remapper fusionne les identités de deux providers, ce qu'ADR-0168 interdit. Une telle sélection demande d'abord une
  décision sur la corrélation entre providers.

### Ce que publie un conflit

`CompositionEntityType` énumère projet, spécification, exigence, scénario, changement, contrainte, décision de
conception, tâche, critère d'acceptation et identité. Le candidat du champ `rootLocator` est une empreinte, parce qu'un
conflit est servi sur des surfaces distantes où un chemin d'hôte ne doit pas figurer.

Un ratio de politique devient `UNKNOWN` sur des clés dupliquées, parce qu'il ne se calcule pas sur une population que
l'on sait comptée deux fois.

## Decision

**Statut : acceptée (2026-07-26).** Responsable : mainteneur du dépôt.

La composition publie l'union des observations et signale chaque clé partagée : c'est la seule option qui n'efface ni
valeur ni provenance.

1. **Placement** : l'application décide priorité, conflit et optionalité sur des contributions normalisées ; un
   adaptateur provider ne fait que format et parsing ; CLI, MCP et HTTP projettent en JSON-safe.
2. **Contribution** : au moins `ProviderId`, priorité, contenu normalisé, provenance, diagnostics, caractère requis ou
   optionnel.
3. **Union** : chaque observation est une entité distincte ; la priorité est enregistrée, jamais appliquée.
4. **Rapprochement** : par clé logique provider-neutral explicite seulement. Sans `externalId`, une contrainte, décision
   ou critère n'est pas rapproché.
5. **Conflit** : une clé vue par plusieurs providers donne un `CompositionConflict`, même à valeurs égales (type, clé,
   champ, candidats et provenance, priorité) ; vue par un seul, aucun. `CompositionResolution` vaut `IDENTICAL` (accord
   de tous), `PRECEDENCE_RECORDED` (accord des plus prioritaires) ou `UNRESOLVED` (divergence, résolution explicite
   requise). Une valeur absente face à une présente reste une observation.
6. **Couverture** : `CompositionEntityType` couvre tout le publié ; candidat `rootLocator` : empreinte SHA-256.
7. **Ratios** : un fait `QUALITY_THRESHOLD` de ratio (`REQUIREMENT_COVERAGE_PERCENT`, `TASK_COVERAGE_PERCENT`) est
   `UNKNOWN` si le snapshot actif a des clés dupliquées de ce type ; un comptage inclut les doublons.
8. **Optionalité** : provider optionnel absent ou incompatible : diagnostic, s'il reste une contribution requise
   valide ; provider requis absent : échec.
9. **État** : contributions, provenance, priorité et conflits sont scopés par snapshot et persistés à part, en mémoire
   et en SQLite.

Périmètre : composition, politique et stores. Hors périmètre : corrélation d'identités entre providers.

## Do's and Don'ts

### Do

- Émettre un conflit pour toute clé logique observée par plusieurs providers, `IDENTICAL` compris.
- Garder publiée l'observation des autres providers quand une précédence est enregistrée.
- Échouer explicitement quand un provider requis est absent.

### Don't

- N'appliquer aucun last-write-wins, ni par ordre de lecture ni par ordre d'écriture.
- Ne pas tirer une identité ou un rapprochement d'un chemin source, d'un ordre de lecture ou d'un texte similaire.
- Ne pas fusionner les identités de deux providers.
- Ne pas employer un type `openspec.*` ou `markdown.*` dans le domaine ou l'application.
- Ne pas publier le chemin du projet comme valeur candidate.

## Consequences

### Positive

- Un provider s'ajoute sans modifier le domaine.
- Les conflits sont interrogeables, avec leur provenance complète.

### Negative

- Un projet multi-provider publie des entités en double et des conflits `IDENTICAL` sur de simples accords ; les
  comptages incluent ces doublons.
- La composition a son modèle, sa persistance et ses surfaces de diagnostic.

### Risks

- `QualityReportMetrics` affiche ses ratios en `double` même sur une population dupliquée : seule la politique les rend
  `UNKNOWN`. Leur donner le tri-état change un type sur toutes les surfaces et demande sa propre décision.

### Réversibilité

Passer à une sélection par précédence demande une décision sur la corrélation d'identités, une migration des résolutions
persistées et un changement du contenu publié par toutes les surfaces.

## Compliance and Enforcement

### Automated Enforcement

- Règle Archgate `ARCH-0084-provider-neutral-multi-provider-composition.rules.ts` : `no-implicit-precedence-selection`.
- `MultiProviderCompositionDuplicationTest` (`morpheus-application`) : accord, divergence, deux entités publiées, racine
  jamais en clair, aucun conflit avec un seul provider.
- `DuplicatedCompositionPolicyContractTest` (`morpheus-architecture-tests`) : ratio de politique `UNKNOWN` sous
  duplication.
- `SqliteCompositionResolutionMigrationTest` (`morpheus-store-sqlite`) : migration des résolutions persistées
  (`V012__multi_provider_composition.sql`, `V020__composition_precedence_recorded.sql`).
- `LayerDependencyTest` et `ProviderAntiLockInTest` (`morpheus-architecture-tests`) : aucune dépendance du domaine ou de
  l'application vers un provider.

### Manual Enforcement

- La revue vérifie qu'une nouvelle clé de rapprochement est explicite et neutre vis-à-vis des providers.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 9, décisions](../arc42/09-decisions.md).
- Étude ou PR : [VALIDATION_M18](../../project/validation/VALIDATION_M18.md).
- Voir aussi : [ADR-0191](BE-0191-declarer-les-capacites-d-un-provider-a-la-sonde.md) (capacités),
  [ADR-0028](BE-0028-unified-provider-read-contract.md) (contrat de lecture),
  [ADR-0093](ARCH-0093-provider-neutral-policy-packs-governance-automation.md) (faits `UNKNOWN`),
  [ADR-0168](DATA-0168-identite-de-domaine-generee-dans-l-ordre.md) (identités),
  [ADR-0178](ARCH-0178-un-projet-porte-le-provider-avec-lequel-il-est-enregistre-et-seul-le-cablage-du-processus-construit-un-provider.md)
  (anti-verrouillage).
- Remplace : aucun · Remplacé par : —
