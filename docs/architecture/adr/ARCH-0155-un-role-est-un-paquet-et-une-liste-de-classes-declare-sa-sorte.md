---
id: ARCH-0155
title: "Un rôle de l'adaptateur HTTP est un paquet, et toute liste de classes de production d'un test d'architecture déclare sa sorte"
domain: architecture
rules: false
---

# Un rôle de l'adaptateur HTTP est un paquet, et toute liste de classes de production d'un test d'architecture déclare sa sorte

## Context

`morpheus-api` porte des rôles distincts : deux serveurs, la plomberie de transport qu'ils partagent, trois groupes de
routeurs qui ne lisent pas leur requête de la même façon, et les services de l'application. Si un rôle n'est pas un
paquet, un test d'architecture ne le désigne que par une liste de noms, un préfixe (`MorpheusRemote`) ou un suffixe
(`HttpRoutes`), qui laissent passer la classe ajoutée demain, et aucune règle de cycle ne porte sur l'adaptateur.

Les listes de noms de classes existent dans les tests d'architecture de tous les modules. Une liste qui nomme un rôle a
le même défaut, quel que soit le module qu'elle vise ; une autre peut être une dette ou un fait, et rien ne le dit au
lecteur tant qu'elle ne le déclare pas.

### Critères de décision

1. Une règle voit d'elle-même la classe ajoutée demain. Ce critère prime.
2. Les paquets de l'adaptateur ne forment aucun cycle.
3. La surface que les autres modules emploient est lisible et bornée.

### Alternatives

- **Un paquet d'entrée pour les types que `morpheus-cli` utilise** — il réunirait des types de trois rôles (serveur
  remote, serveur local, services), dépendrait des services par le serveur remote et serait utilisé par eux : un cycle.
  Étudiée à l'époque (ADR-0155).
- **Deux paquets d'entrée** — même cycle. Étudiée à l'époque (ADR-0155).
- **Un sous-paquet pour les services** — le parent garderait `ApiRuntime`, `AllowedWorkspaceRoots` et trois records,
  sans rôle commun. Le parent est déjà un rôle : il suffit qu'une règle le sépare des routeurs et des serveurs.
  Étudiée à l'époque (ADR-0155).

### Ce que l'absence de cycle impose

- Les enveloppes de réponse, les records de requête et `API_PREFIX`, dont les routeurs dépendent, ne sont pas portés par
  `MorpheusHttpServer`.
- Un serveur et les services ne partagent pas un paquet : le serveur dépend des routeurs, et les routeurs des services.
- Un type employé d'un paquet à l'autre est public : le compilateur ne tient plus la frontière avec les autres modules.

## Decision

**Statut : acceptée (2026-10-30).** Responsable : mainteneur du dépôt.

Un rôle est un paquet, car une règle par paquet voit la classe ajoutée demain ; une liste de noms qui reste dit ce
qu'elle est.

### 1. Un rôle de l'adaptateur HTTP est un paquet

| Paquet | Rôle |
|---|---|
| `com.morpheus.api.remote` | serveur remote, bootstrap, modèle d'identité |
| `com.morpheus.api.local` | serveur local, bootstrap, protections |
| `com.morpheus.api.routes.bodiless`, `.shareddecoder`, `.owncontext` | les trois groupes de routeurs |
| `com.morpheus.api` | services (`*ApiService`), `ApiRuntime`, leurs records de requête |
| `com.morpheus.api.transport` | plomberie partagée |

Une règle sur un rôle sélectionne ses classes par paquet.

### 2. Les paquets de l'adaptateur sont sans cycle et ordonnés

`remote` > `local` > routeurs > services > `transport`. Une dépendance qui remonte cet ordre est refusée, sans exception
et sans attendre qu'un cycle se ferme pour la plomberie, les services et les routeurs.

### 3. Les autres modules n'utilisent que six types de l'adaptateur

<!-- liste ApiEntryTypesArchitectureTest.ENTRY_TYPES -->
`AllowedWorkspaceRoots`, `LoopbackHostPolicy`, `MorpheusHttpServer`, `MorpheusRemoteHttpServer`,
`MorpheusRemoteIdentityFile` et `MorpheusRemoteRole`, avec leurs types imbriqués. Un type ne s'ajoute que par un ADR.
<!-- fin de liste -->

### 4. Toute liste de classes de production déclare sa sorte

Une liste d'un test d'architecture qui nomme une classe de production, de n'importe quel module, est :

- un **compteur de dette** : exact, qui ne fait que rétrécir, sous l'ADR qui le dit ;
- ou une **table de faits** : exactement les classes dont un fait énoncé est vrai, avec sa raison.

Une liste qui serait un rôle n'existe pas : ses classes vont dans un paquet.

Périmètre : `morpheus-api` (points 1 à 3), `morpheus-architecture-tests` (point 4). Hors périmètre : le contenu des
listes que d'autres ADR décident.

## Do's and Don'ts

### Do

- Placer une nouvelle classe de `morpheus-api` dans le paquet de son rôle, un nouveau service `*ApiService` dans
  `com.morpheus.api`, un nouveau routeur dans le paquet de son groupe.
- Déclarer dans `ProductionClassListsArchitectureTest.KINDS` toute nouvelle liste qui nomme une classe de production,
  comme compteur de dette ou table de faits.
- Faire passer un module voisin par l'un des six types d'entrée.

### Don't

- Ne pas sélectionner un rôle par une liste de noms, un préfixe ou un suffixe.
- Ne pas faire dépendre un paquet de l'adaptateur d'un paquet situé au-dessus de lui dans l'ordre du point 2.
- Ne pas laisser un module voisin nommer un type de l'adaptateur hors des six, même pour une constante.
- Ne pas ajouter un type d'entrée sans ADR.

## Consequences

### Positive

- Un interdit qui vaut pour un groupe de routeurs, les services, la plomberie ou le serveur remote s'écrit une fois, sur
  le paquet.
- Une liste nouvelle est refusée tant que personne ne dit si c'est une dette ou un fait.

### Negative

- La frontière avec les autres modules est tenue par une règle et non par le compilateur : des types et membres de
  l'adaptateur sont publics pour être utilisés d'un paquet à l'autre.
- Reclasser un routeur est un déplacement de fichier.
- La détection d'une liste est textuelle : une liste construite autrement qu'en `Set`, `List` ou `Map` `static final`
  initialisé par `of`, `copyOf` ou `ofEntries` lui échappe.

### Risks

- Une règle peut être affaiblie dans un diff là où un modificateur ne pouvait pas l'être. Les règles qui visent un type
  à constante inlinable gardent donc leur moitié textuelle, et chaque règle a été vue en échec.

### Réversibilité

Regrouper des rôles est un déplacement de fichiers sans effet sur une surface publique ni un format persisté ; il
coûterait la réécriture des règles qui sélectionnent par paquet.

## Compliance and Enforcement

### Automated Enforcement

Dans `morpheus-architecture-tests`, chaque règle vue en échec sur une violation plantée :

- `ApiPackageCyclesArchitectureTest` : tranches par paquet de `com.morpheus.api` (point 2).
- `ApiServicesAndTransportPackagesArchitectureTest`, règle et texte : `transport` ne dépend d'aucun autre paquet de
  l'adaptateur ; les services ne dépendent ni des routeurs, ni des serveurs, ni de `com.sun.net.httpserver`, ni du
  writer de réponse ; toute classe `*ApiService` réside dans `com.morpheus.api` (points 1 et 2).
- `HttpRoutesTransportBoundaryArchitectureTest` : groupes sélectionnés par paquet ; aucun routeur ne dépend d'un routeur
  d'un autre groupe.
- `HttpRoutesFamilyArchitectureTest` : règles de famille sur `com.morpheus.api.routes..`, interdits remote et serveur
  local par paquet, avec le scan qui voit une constante inlinée.
- `ApiEntryTypesArchitectureTest`, règle et texte des sources des autres modules : point 3. Sa liste, table de faits
  déclarée sous cet ADR, est comparée nom pour nom à l'énumération du point 3
  (`everyListADecisionRecordEnumeratesEqualsItsEnumeration`).
- `ProductionClassListsArchitectureTest` : toute liste est déclarée avec sa sorte, et aucune déclaration ne survit à sa
  liste (point 4). L'ADR qu'un compteur de dette déclare est au registre, accepté, et nomme la liste par
  `TestClass.CHAMP` ; la taille de la liste égale sa clé de `config/debt-counter-ratchets.properties`, qui ne fait que
  baisser.

### Manual Enforcement

- La revue vérifie la raison de chaque entrée d'une table de faits, et qu'une liste nouvelle ne nomme pas un rôle.

## References

- Changement OpenSpec : `2026-10-30-express-adapter-internal-roles-as-packages` et
  `2026-11-06-hold-every-class-list-of-a-decision-record-to-its-gate` (archivés) ; spécification
  `openspec/specs/adapter-internal-boundaries/spec.md`.
- Vues arc42 : [section 5, vue en blocs](../arc42/05-vue-blocs.md).
- Étude ou PR : aucun.
- [ADR-0162](ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md) — racines de composition nommées.
- [ADR-0149](ARCH-0149-une-commande-et-un-outil-sont-servis-par-une-classe-de-capacite.md) — classes de capacité de `morpheus-cli` et `morpheus-mcp`.
- [ADR-0065](ARCH-0065-jdk-httpserver-local-api.md) — API HTTP sur `jdk.httpserver`.
- Remplace : [ADR-0147](../../project/history/adr/0147-un-role-d-adaptateur-est-un-paquet.md) · Remplacé par : —
