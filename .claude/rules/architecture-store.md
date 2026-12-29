---
paths:
  - "morpheus-store-memory/**"
  - "morpheus-store-sqlite/**"
---

# Règles — Stores

Complète `architecture.md`, dont la section sur les racines de composition nommées (ADR-0162) porte `SqliteOperationRuntime`.

## Les contrôles de persistance ont un propriétaire : le type, pas le store
Une règle qu'on peut décider sans le stockage (pas de révision, budget, monotonie, bornes de temps, identité d'un
remplacement, appartenance à un projet) est une méthode du type qui porte la donnée, appelée par `store-memory` **et**
`store-sqlite` ; un store ne garde que la ligne absente, la révision périmée ou l'état concurrent, la collision d'identité
ou d'unicité et la séquence épuisée. `PersistenceInvariantOwnershipTest` (textuel : un message n'a pas de prise sur le
bytecode) refuse un message de 25 caractères ou plus écrit dans les deux stores qui n'est ni dans `STORAGE_OWNED` ni
dans `AWAITING_A_MOVE` ; cette liste de dette ne fait que rétrécir et son plafond est une constante du test.
> `PersistenceInvariantOwnershipTest`, `SyncStatePersistenceParityTest`

## `store-sqlite` : `adapter` et `runtime`, et le runtime reste interne (ADR-0177)
`com.morpheus.store.sqlite.adapter` ne contient que des implémentations de ports de l'application, plus les deux
collaborateurs nommés du store de contenu de snapshot. `com.morpheus.store.sqlite.runtime` porte la connexion, la
portée, le bail, le schéma et les transactions. Aucune classe de production hors du module ne dépend du runtime,
sauf `SqliteOperationRuntime` et `SqliteServerMaintenance` (`RUNTIME_ENTRY_POINTS`). Une source principale qui nomme une
autre classe du runtime est refusée par le texte, qui voit aussi une constante inlinée. Les classes publiques du
runtime le sont pour les stores : ce n'est pas une autorisation pour les autres modules. Les types publics du
runtime sont exactement `RUNTIME_PUBLIC_TYPES`, et un type de plus rendu public
est refusé. Dans l'autre sens, le runtime ne dépend de l'adaptateur que par les arêtes de `RUNTIME_TO_ADAPTER_EDGES`
(`SqliteOperationRuntime` vers les stores qu'il construit, `SqliteServerMaintenance` vers le store des snapshots) : une
classe du runtime qui emploie un store de plus est refusée, bytecode et texte des sources du runtime, et la liste est
exacte. Les trois listes sont des compteurs de dette : elles ne font que rétrécir, et aucun `module-info.java` ne
remplace la règle.
> `SqliteStorePackagesArchitectureTest`, `theRuntimeDeclaresExactlyTheNamedPublicTypes`, `theRuntimeDependsOnItsAdapterOnlyThroughTheListedEdges`, `theListedEdgesOfTheRuntimeToTheAdapterAreExactlyTheMeasuredOnes`

Une classe de `com.morpheus.store.sqlite.adapter` ne prend **aucun** moniteur, ni méthode `synchronized` ni bloc : un
store est confiné au fil de son opération (la `SqliteConnectionScope` refuse sa connexion à tout autre fil), donc son
moniteur ne protège rien. Un état que plusieurs fils atteignent vit dans `runtime`, avec la raison sur son verrou, et
`runtime` ne prend **que** les moniteurs que nomme `RUNTIME_MONITORS` (table de faits, une raison par site) : un
moniteur pris ailleurs dans le paquet est refusé, un site nommé qui ne prend plus son moniteur aussi. Un champ qui
tient une collection enveloppée par `Collections.synchronized*` est un moniteur de la table. La règle sur le bytecode
voit le modificateur et l'appel qui enveloppe ; un bloc ne laisse que des `monitorenter` qu'ArchUnit n'expose pas, et le
texte le voit.
> `SqliteStoreAdapterHoldsNoMonitorArchitectureTest`

## Un fichier du store naît privé
`runtime` crée une base, une copie, une sauvegarde ou une copie de travail par `LocalWritePermissionHardener`, avant que SQLite
y écrive : `VACUUM INTO` et une première connexion acceptent un fichier vide et gardent ses droits. Le détail est dans
`security.md`, section « Fichiers d'état et de journal ».
> `StateFileCreationArchitectureTest`
