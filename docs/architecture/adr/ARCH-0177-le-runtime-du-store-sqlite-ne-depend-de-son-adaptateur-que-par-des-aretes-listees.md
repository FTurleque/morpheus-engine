---
id: ARCH-0177
title: "Le runtime du store SQLite est public pour son adaptateur seulement, sa surface ne fait que rétrécir, et il ne dépend de l'adaptateur que par des arêtes listées"
domain: architecture
rules: false
---

# Le runtime du store SQLite est public pour son adaptateur seulement, sa surface ne fait que rétrécir, et il ne dépend de l'adaptateur que par des arêtes listées

- Statut : **Proposée**
- Date : 2026-12-18
- Remplace : ADR-0177

## Context

`morpheus-store-sqlite` porte deux rôles : les implémentations des ports de l'application, et la machinerie sur
laquelle elles tournent (connexion, portée, bail, schéma, transactions, maintenance hors ligne). Ils vivent dans deux
paquets, `com.morpheus.store.sqlite.adapter` et `com.morpheus.store.sqlite.runtime`, pour qu'une règle puisse nommer
chaque rôle par son paquet, comme ADR-0155 le fait pour `morpheus-api`.

Les stores appellent le runtime d'un paquet à l'autre : ce que la visibilité paquet cachait est devenu public. Le constat
AUD-ARC-16 de l'audit du 09/10/2026 mesure l'élargissement : trois types et onze membres, et aucune classe de production
d'un autre module qui les emploie. La frontière avec les autres modules n'est plus tenue que par une règle.

Les transports tiennent deux classes du runtime : `SqliteOperationRuntime`, qui construit les stores d'une opération
(ADR-0162, décision 2), et `SqliteServerMaintenance`, qui sauvegarde, restaure et prend le bail exclusif de la base.

Le constat AUD-ARC-28 de l'audit du 17/11/2026 mesure la direction que la décision précédente ne bornait pas : les deux
paquets forment un cycle, parce que ces deux classes du runtime dépendent en retour de l'adaptateur. Mesuré le
18/12/2026, par le bytecode et par le texte des sources : douze stores depuis `SqliteOperationRuntime`, un
(`SqliteSpecificationKnowledgeStore`) depuis `SqliteServerMaintenance`, soit treize arêtes. Aucune règle ne refusait une
quatorzième : une nouvelle classe du runtime pouvait dépendre de n'importe quel store.

Options considérées pour la direction runtime vers adaptateur :

- **Réemployer `RUNTIME_ENTRY_POINTS` comme exception.** Une même liste porterait deux faits distincts (qui, hors du
  store, atteint le runtime ; qui, dans le runtime, atteint l'adaptateur), et l'exception ne serait pas exacte : une
  entrée qui cesserait de dépendre de l'adaptateur resterait listée pour l'autre raison. Rejeté.
- **Un troisième paquet** pour la fabrique des stores et la maintenance, sans cycle entre paquets. Il déplace les deux
  points d'entrée que `morpheus-api`, `morpheus-cli` et `morpheus-mcp` importent et revoit trois listes ; un constat de
  sévérité faible ne le justifie pas, et la liste ci-dessous le laisse possible plus tard sans changer de règle. Rejeté
  pour l'instant.
- **Une liste d'arêtes exacte, compteur de dette.** Retenu : elle borne le cycle sans déplacer de code, et chaque arête
  nouvelle est refusée sous son nom. C'est la forme que suit la paire `query.dsl` / `query.saved` (ADR-0162).

Une liste de classes de production qui est un compteur de dette est nommée par un ADR accepté (ADR-0155) : cette
décision remplace ADR-0177 pour réunir en un seul texte actif les quatre décisions de celui-ci et la cinquième.

## Decision

1. **Deux paquets.** `com.morpheus.store.sqlite.adapter` ne contient que des implémentations de ports de l'application,
   plus les deux collaborateurs nommés du store de contenu de snapshot ; `com.morpheus.store.sqlite.runtime` contient
   tout le reste. Aucune classe ne réside dans `com.morpheus.store.sqlite`.
2. **Le runtime est public pour l'adaptateur, pas pour les autres modules.** Hors du store, une classe de production ne
   dépend que des classes du runtime de `SqliteStorePackagesArchitectureTest.RUNTIME_ENTRY_POINTS` :
   <!-- liste SqliteStorePackagesArchitectureTest.RUNTIME_ENTRY_POINTS -->
   `SqliteOperationRuntime`, `SqliteServerMaintenance`
   <!-- fin de liste -->
   C'est un compteur de dette : exact, il ne fait que rétrécir.
3. **La surface publique du runtime ne fait que rétrécir.** Ses types publics, imbriqués compris, sont exactement
   `SqliteStorePackagesArchitectureTest.RUNTIME_PUBLIC_TYPES`.
4. **Le runtime dépend de l'adaptateur par des arêtes listées.** Une classe du runtime ne dépend d'une classe de
   l'adaptateur que si l'arête, par type de premier rang, figure dans
   `SqliteStorePackagesArchitectureTest.RUNTIME_TO_ADAPTER_EDGES`. C'est un compteur de dette : exact, mesuré sur le
   bytecode et sur le texte des sources du runtime, il ne fait que rétrécir.
5. **Aucun module nommé.** La frontière est tenue par les règles de la section de conformité, pas par le compilateur.

Un type qui devient public, ou une entrée ajoutée à l'une des trois listes, exige un ADR consolidé qui remplace celui-ci.

## Do's and Don'ts

### Do

- Ranger une nouvelle implémentation de port dans `adapter`, toute autre classe du store dans `runtime`.
- Garder package-private ce que l'adaptateur n'appelle pas.
- Construire un store de plus par `SqliteOperationRuntime`, ou nommer l'arête dans un ADR consolidé avant de l'écrire.
- Retirer de sa liste un type ou une arête qui disparaît, et baisser sa clé dans
  `config/debt-counter-ratchets.properties` dans le même changement.

### Don't

- Ne pas faire dépendre une classe d'un autre module d'une classe du runtime hors des deux points d'entrée, même pour
  une constante.
- Ne pas faire dépendre une autre classe du runtime d'une classe de l'adaptateur, même pour une constante ou un type.
- Ne pas rendre public un type du runtime sans un ADR consolidé qui remplace celui-ci.
- Ne pas ajouter de `module-info.java` à un seul module.

## Consequences

### Positives

- Chaque rôle du store est un paquet : une règle sur l'adaptateur ou sur le runtime voit la classe ajoutée demain.
- Ce qui est public dans le runtime, et ce que le runtime emploie de l'adaptateur, se lit en trois listes ; un
  élargissement fait échouer le build en se nommant.

### Négatives

- Le cycle entre les deux paquets existe encore : il est borné, pas résorbé. Le résorber par un troisième paquet change
  `RUNTIME_ENTRY_POINTS`, que les transports nomment.
- La liste des types publics ne voit pas les membres : un membre devenu public dans un type déjà public lui échappe, et
  seule la règle de dépendance l'empêche d'être employé hors du store.

### Risques

- Une règle peut être affaiblie dans un diff là où un modificateur ne pouvait pas l'être ; chaque règle a sa preuve
  d'échec, et la taille des trois listes est inscrite dans `config/debt-counter-ratchets.properties`.

## Compliance and Enforcement

- `morpheus-architecture-tests/src/test/java/com/morpheus/architecture/SqliteStorePackagesArchitectureTest.java` :
  `onlyTheStoreDependsOnItsRuntimeBesideTheTwoNamedEntryPoints`, `everyNamedEntryPointIsStillReachedFromOutsideTheStore`
  et `noMainSourceOutsideTheStoreNamesARuntimeClassBesideTheTwoNamedEntryPoints` (décision 2) ;
  `theRuntimeDeclaresExactlyTheNamedPublicTypes` (décision 3) ;
  `theRuntimeDependsOnItsAdapterOnlyThroughTheListedEdges` (règle sur le bytecode, vue en échec sur un champ statique
  `SqliteSavedViewStore.class` dans `SqliteTransactionRunner`, puis sur un champ statique `SqliteSyncStateStore.class`
  dans `SqliteServerMaintenance`), `theListedEdgesOfTheRuntimeToTheAdapterAreExactlyTheMeasuredOnes` (liste exacte dans les
  deux sens) et `noSourceOfTheRuntimeNamesAClassOfTheAdapterBesideTheListedEdges` (texte, qui voit une constante
  inlinée) (décision 4) ; `everyTopLevelClassOfTheAdapterPackageImplementsAnApplicationPortBesideTheTwoNamedCollaborators`
  et `noClassOfTheStoreResidesDirectlyInItsParentPackage` (décision 1).
- `ProductionClassListsArchitectureTest` : les trois listes sont des compteurs de dette déclarés sous cet ADR ; il exige
  que cet ADR les nomme et que leur taille égale leur clé de `config/debt-counter-ratchets.properties`.
- Revue : une hausse d'une clé de `config/debt-counter-ratchets.properties` est justifiée dans la description de la
  pull request.

## References

- [ADR-0177](ARCH-0177-le-runtime-du-store-sqlite-ne-depend-de-son-adaptateur-que-par-des-aretes-listees.md) — décision remplacée.
- [ADR-0155](ARCH-0155-un-role-est-un-paquet-et-une-liste-de-classes-declare-sa-sorte.md) — un rôle est un paquet ;
  sortes des listes de classes.
- [ADR-0162](ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md) —
  `SqliteOperationRuntime` construit les stores d'une opération ; précédent de la paire `query.dsl` / `query.saved`.
- [ADR-0150](ARCH-0150-ce-que-le-coeur-applicatif-peut-toucher.md) — le runtime SQLite reste hors de l'application.
- Audit du 17/11/2026, constat AUD-ARC-28 : `docs/project/audits/2026-11-17/findings.md`.
- Changement OpenSpec `bound-the-runtime-to-adapter-edges-of-the-sqlite-store`.
- `.claude/rules/architecture.md`
