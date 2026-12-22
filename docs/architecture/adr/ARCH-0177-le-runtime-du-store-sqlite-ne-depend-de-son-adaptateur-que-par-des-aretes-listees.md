---
id: ARCH-0177
title: "Le runtime du store SQLite est public pour son adaptateur seulement, sa surface ne fait que rétrécir, et il ne dépend de l'adaptateur que par des arêtes listées"
domain: architecture
rules: false
---

# Le runtime du store SQLite est public pour son adaptateur seulement, sa surface ne fait que rétrécir, et il ne dépend de l'adaptateur que par des arêtes listées

## Context

`morpheus-store-sqlite` porte deux rôles : les implémentations des ports de l'application, et la machinerie sur laquelle
elles tournent (connexion, portée, bail, schéma, transactions, maintenance hors ligne). Ils vivent dans deux paquets,
`com.morpheus.store.sqlite.adapter` et `com.morpheus.store.sqlite.runtime`, pour qu'une règle nomme chaque rôle par son
paquet, comme ADR-0155 le fait pour `morpheus-api`. Deux questions en découlent.

- **Qui emploie le runtime ?** Les stores l'appellent d'un paquet à l'autre : ce que la visibilité paquet cacherait est
  public (constat AUD-ARC-16 de l'audit du 09/10/2026 : trois types et onze membres, employés par aucune classe de
  production d'un autre module). Le compilateur ne tient plus la frontière. Les transports ont besoin de deux classes :
  `SqliteOperationRuntime`, qui construit les stores d'une opération (ADR-0162, décision 2), et
  `SqliteServerMaintenance`, qui sauvegarde, restaure et prend le bail exclusif de la base.
- **Qu'emploie le runtime de l'adaptateur ?** Ces deux classes dépendent en retour de l'adaptateur, et les deux paquets
  forment un cycle (constat AUD-ARC-28 de l'audit du 17/11/2026). Mesuré le 18/12/2026, par le bytecode et par le texte
  des sources : douze stores depuis la première, un (`SqliteSpecificationKnowledgeStore`) depuis la seconde, soit treize
  arêtes. Sans règle, une nouvelle classe du runtime peut dépendre de n'importe quel store.

### Critères de décision

1. Un élargissement de l'une des deux frontières échoue en se nommant. Ce critère prime.
2. Aucun code ne se déplace pour un constat de sévérité faible.

### Alternatives

- **Réemployer la liste des points d'entrée comme exception** — une même liste porterait deux faits distincts, et une
  entrée qui cesserait de dépendre de l'adaptateur y resterait pour l'autre raison. Étudiée à l'époque (ADR-0177).
- **Un troisième paquet pour la fabrique des stores et la maintenance** — supprime le cycle, mais déplace les deux
  points d'entrée que `morpheus-api`, `morpheus-cli` et `morpheus-mcp` importent et revoit trois listes ; il reste
  possible plus tard sans changer de règle. Étudiée à l'époque (ADR-0177).

## Decision

**Statut : acceptée (2026-12-22).** Responsable : mainteneur du dépôt.

Des listes exactes, qui ne font que rétrécir, bornent les deux frontières : chaque écart échoue en se nommant, sans
déplacer de code.

1. **Deux paquets.** `com.morpheus.store.sqlite.adapter` ne contient que des implémentations de ports de l'application,
   plus les deux collaborateurs nommés du store de contenu de snapshot ; `com.morpheus.store.sqlite.runtime` contient
   tout le reste. Aucune classe ne réside dans `com.morpheus.store.sqlite`.
2. **Le runtime est public pour l'adaptateur, pas pour les autres modules.** Hors du store, une classe de production ne
   dépend que des classes du runtime de `SqliteStorePackagesArchitectureTest.RUNTIME_ENTRY_POINTS` :
   <!-- liste SqliteStorePackagesArchitectureTest.RUNTIME_ENTRY_POINTS -->
   `SqliteOperationRuntime`, `SqliteServerMaintenance`
   <!-- fin de liste -->
3. **La surface publique du runtime ne fait que rétrécir.** Ses types publics, imbriqués compris, sont exactement
   `SqliteStorePackagesArchitectureTest.RUNTIME_PUBLIC_TYPES`.
4. **Le runtime dépend de l'adaptateur par des arêtes listées.** Une classe du runtime ne dépend d'une classe de
   l'adaptateur que si l'arête, par type de premier rang, figure dans
   `SqliteStorePackagesArchitectureTest.RUNTIME_TO_ADAPTER_EDGES`, liste mesurée sur le bytecode et sur le texte des
   sources du runtime.
5. **Aucun module nommé.** La frontière est tenue par les règles de la section de conformité, pas par le compilateur.

Les trois listes sont des compteurs de dette. Un type qui devient public, ou une entrée ajoutée à l'une d'elles, exige
un ADR consolidé qui remplace celui-ci.

Périmètre : `morpheus-store-sqlite` et les modules qui l'emploient. Hors périmètre : qui construit un store dans un
transport (ADR-0162).

## Do's and Don'ts

### Do

- Ranger une nouvelle implémentation de port dans `adapter`, toute autre classe du store dans `runtime`.
- Garder package-private ce que l'adaptateur n'appelle pas.
- Construire un store de plus par `SqliteOperationRuntime`, et nommer l'arête dans un ADR consolidé avant de l'écrire.
- Retirer de sa liste un type ou une arête qui disparaît, et baisser sa clé dans
  `config/debt-counter-ratchets.properties` dans le même changement.

### Don't

- Ne pas faire dépendre une classe d'un autre module d'une classe du runtime hors des deux points d'entrée, même pour
  une constante.
- Ne pas faire dépendre une autre classe du runtime d'une classe de l'adaptateur, même pour une constante ou un type.
- Ne pas ajouter de `module-info.java` à un seul module.

## Consequences

### Positive

- Une règle sur l'adaptateur ou sur le runtime voit la classe ajoutée demain.
- Ce qui est public dans le runtime, et ce qu'il emploie de l'adaptateur, se lit en trois listes.

### Negative

- Le cycle entre les deux paquets est borné, pas résorbé.
- La liste des types publics ne voit pas les membres : un membre devenu public dans un type déjà public lui échappe, et
  seule la règle de dépendance l'empêche d'être employé hors du store.

### Risks

- Une règle peut être affaiblie dans un diff là où un modificateur ne pouvait pas l'être : chaque règle a sa preuve
  d'échec, et la taille des trois listes est inscrite dans `config/debt-counter-ratchets.properties`.

### Réversibilité

Aucun format persisté ni aucune surface publique ne nomme ces paquets : les réunir ou en créer un troisième est un
déplacement de classes, au prix des imports des transports et des trois listes.

## Compliance and Enforcement

### Automated Enforcement

- `SqliteStorePackagesArchitectureTest` (`morpheus-architecture-tests`) :
  - décision 1 : `everyTopLevelClassOfTheAdapterPackageImplementsAnApplicationPortBesideTheTwoNamedCollaborators` et
    `noClassOfTheStoreResidesDirectlyInItsParentPackage` ;
  - décision 2 : `onlyTheStoreDependsOnItsRuntimeBesideTheTwoNamedEntryPoints`,
    `everyNamedEntryPointIsStillReachedFromOutsideTheStore` et
    `noMainSourceOutsideTheStoreNamesARuntimeClassBesideTheTwoNamedEntryPoints` ;
  - décision 3 : `theRuntimeDeclaresExactlyTheNamedPublicTypes` ;
  - décision 4 : `theRuntimeDependsOnItsAdapterOnlyThroughTheListedEdges` (bytecode, vue en échec),
    `theListedEdgesOfTheRuntimeToTheAdapterAreExactlyTheMeasuredOnes` (les deux sens) et
    `noSourceOfTheRuntimeNamesAClassOfTheAdapterBesideTheListedEdges` (texte, qui voit une constante inlinée).
- `ProductionClassListsArchitectureTest` : les trois listes sont déclarées sous cet ADR, qui les nomme, et leur taille
  égale leur clé de `config/debt-counter-ratchets.properties`.

### Manual Enforcement

- La revue vérifie qu'une hausse d'une clé de `config/debt-counter-ratchets.properties` est justifiée dans la
  description de la pull request.

## References

- Changement OpenSpec : `bound-the-runtime-to-adapter-edges-of-the-sqlite-store`.
- Vues arc42 : [section 5, vue en blocs](../arc42/05-vue-blocs.md).
- Étude ou PR : audit du 17/11/2026, constat AUD-ARC-28 (`docs/project/audits/2026-11-17/findings.md`).
- [ADR-0155](ARCH-0155-un-role-est-un-paquet-et-une-liste-de-classes-declare-sa-sorte.md) — un rôle est un paquet ; sortes de listes.
- [ADR-0162](ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md) — stores d'une opération ; précédent d'une paire bornée.
- [ADR-0150](ARCH-0150-ce-que-le-coeur-applicatif-peut-toucher.md) — le runtime SQLite reste hors de l'application.
- Remplace : [ADR-0158](../../project/history/adr/ARCH-0158-le-runtime-du-store-sqlite-est-public-pour-son-adaptateur-seulement.md) · Remplacé par : —
