---
id: DATA-0168
title: "Identité de domaine : opaque, UUIDv7 générée dans l'ordre par processus, distincte du locator, persistée par clé scopée par provider"
domain: data
rules: false
---

# Identité de domaine : opaque, UUIDv7 générée dans l'ordre par processus, distincte du locator, persistée par clé scopée par provider

## Context

Une exigence peut changer de fichier, de titre ou de texte, être archivée puis réintroduite, avoir un identifiant
externe stable ou aucun, et être décrite par plusieurs sources. Confondre identité et emplacement ferait d'un
déplacement une suppression suivie d'une création ; rapprocher sur une ressemblance fusionnerait deux exigences
distinctes. Quatre valeurs répondent donc à quatre questions :

| Question | Valeur |
|---|---|
| Qui est cet élément ? | `DomainIdentity`, opaque, possédée par MORPHEUS |
| Dans quelle version est-il observé ? | `EntityVersion` |
| Où est-il décrit ? | `SourceLocator` : fichier, section, ligne, JSON pointer |
| Comment la source le nomme-t-elle ? | `ExternalReference` : identifiant ou clé du système source |

L'identité doit se générer hors ligne et sans coordinateur, tenir sur 128 bits dans un standard connu des bases et des
pilotes, et rester la même d'une exécution à l'autre. Le corpus `experiments/m0/fixtures/identity-scenarios.json` en
fixe les cas : déplacement, renommage, modification, suppression puis restauration, collision entre providers,
changement de clé externe, identifiants en conflit.

### Générer dans l'ordre

L'application trie par identité des listes visibles (deltas, tâches, pages SQLite). Avec un `rand_a` aléatoire, deux
identités d'une même milliseconde se comparent au hasard, et deux ingestions d'une même source rendent deux ordres.
`MonotonicTimestampSequence` applique donc la méthode 1 de RFC 9562, section 6.2 : compteur réensemencé à chaque
milliseconde avec son bit de gauche à 0, incrémenté dans la même milliseconde ou quand l'horloge recule, horodatage
avancé d'une unité s'il déborde.

```text
xxxxxxxx-xxxx-7xxx-yxxx-xxxxxxxxxxxx
48 bits horodatage ms | version 7 | rand_a 12 bits (compteur) | variante | rand_b 62 bits (aléa)
```

### Résoudre une identité externe

Quatre niveaux : A, identifiant stable déjà associé ; B, règle documentée sans ambiguïté (clé de spécification et clé
d'exigence, par exemple) ; C, ressemblance de titre ou de contenu, qui suggère sans prouver ; D, aucune correspondance.
La table `entity_identity_bindings` (`V003__entity_identity_bindings.sql`) a pour clé
`PRIMARY KEY(provider_id, entity_type, external_id)` et un index non unique sur `domain_identity`, qui permet les alias.
`openspec + requirement + R-1` et `synthetic + requirement + R-1` donnent deux identités.

### Refuser un caractère de contrôle dans un `ProviderId`

Un ensemble de providers se range en texte joint par `"\n"` : un caractère de contrôle rendrait la relecture ambiguë.
Le refus (U+0000–U+001F et U+007F–U+009F) lève une `IllegalArgumentException` :
`provider id must not contain control characters: "openspec[U+000A]markdown"`. La notation évite la barre oblique
inverse, que les frontières HTTP liraient comme un chemin Windows (`ServerLocationDisclosure`).

### Critères de décision

1. Une identité reste stable quand la continuité est démontrée, et deux éléments distincts ne fusionnent jamais en
   silence. Ce critère prime.
2. L'ordre d'une liste triée par identité se reproduit dans un processus.
3. Le format est standard et indépendant du provider.

### Alternatives

Modèle d'identité, étudiées à l'époque (ADR-0140) :

- **Chemin et section, ou clé sémantique composée** — changent au moindre déplacement ou renommage.
- **Identifiant externe seul** — tous les providers n'en ont pas, et il peut changer de sens.
- **Hash du contenu ou du locator** — chaque modification créerait une identité.
- **UUID recalculé à chaque ingestion, ou fusion par similarité** — références instables, ou fusion non prouvée.

Format, étudiées à l'époque (ADR-0140) :

- **UUIDv4** — aucune localité temporelle ; reste un repli valide si UUIDv7 devenait disproportionné.
- **ULID** — mêmes propriétés, hors du standard UUID.
- **Identifiant numérique local ou format propriétaire** — lié au store, ou sans besoin qui le justifie.

Ordre et `ProviderId`, étudiées à l'époque (texte initial d'ADR-0168, 2026-11-14) :

- **Trier chaque liste par une clé métier** — `Constraint` et `DesignDecision` n'en ont pas.
- **Horloge plus précise, ou `rand_b` incrémenté** — la JVM ne donne que la milliseconde ; `rand_b` deviendrait
  prévisible.
- **Contrôler le `ProviderId` aux seuls points d'entrée du portefeuille, ou encoder l'ensemble en JSON** — laisse passer
  un appel direct au store, ou coûte une migration.

## Decision

**Statut : acceptée (2026-11-14).** Responsable : mainteneur du dépôt.

L'identité est un UUIDv7 opaque, lié par une clé scopée au provider : elle survit aux déplacements sans fusion
silencieuse.

1. **Valeurs** : `DomainIdentity`, `EntityVersion`, `SourceLocator`, `ExternalReference` distinctes, comme `key` et
   `id`. Chemin, ligne, titre, énoncé, hash, similarité et position ne font pas l'identité, ni d'office un identifiant
   externe.
2. **UUIDv7** (RFC 9562) en minuscules ; `DomainIdentity` refuse une autre version ou variante. `generate()` : compteur
   de 12 bits dans `rand_a` (`MonotonicTimestampSequence`, un par processus), `rand_b` par `SecureRandom` ; ordre
   garanti dans un processus seul. `parse()` relit ; sans bibliothèque tierce.
3. **Opacité** : on n'y lit ni `createdAt`, ni version, ni état métier, rien n'y est encodé ; un backend rend le même
   UUID ; ni secret ni droit.
4. **Résolution** : `RESOLVED` si explicite (A) ou structurelle documentée (B, ou `PARTIALLY_RESOLVED`) ; `HEURISTIC`
   (C), sans fusion hors politique explicite ; sinon nouvelle identité (D).
5. **Clé scopée** : `(providerId, entityType, externalId)` -> `DomainIdentity` (`PersistentEntityIdentityResolver`,
   `EntityIdentityStore`). Un lot par publication, en une transaction ; la contrainte persistante arbitre, le perdant relit.
   Seul `continueIdentity` relie deux external IDs. Un triplet lié ailleurs lève `IdentityCollisionException`
   (`IDENTITY_COLLISION`).
6. **`ProviderId`** refuse en constructeur compact tout `Character.isISOControl` après retrait des blancs, en nommant
   l'identifiant (`[U+XXXX]`), et à la relecture une ligne fautive ou à segment vide.
7. **Mouvements** : déplacement et titre gardent l'identité ; une clé externe renommée, seulement par relation de la
   source ou règle. Une identité disparue n'est jamais réutilisée ; deux providers ne fusionnent jamais d'office.

Périmètre : domaine, application, stores. Hors périmètre : format des ID externes.

## Do's and Don'ts

### Do

- Créer une identité par `DomainIdentity.generate()`, la relire par `DomainIdentity.parse()`.
- Dater et versionner par `createdAt`, `EntityVersion`, `SpecificationVersion`.
- Inclure le `providerId` dans toute clé d'identité externe.
- Déclarer par `continueIdentity` toute continuité entre deux external IDs, en alias d'un ID déjà lié.
- Signaler une collision par un diagnostic, jamais par un succès.
- Rapprocher deux providers par un `TraceabilityLink` ou une `ExternalReference`, et exposer une `key` lisible.

### Don't

- Ne pas exposer une identité avec un type de provider.
- Ne pas construire un UUIDv7 de production hors de `generate()`, ni remplir `rand_a` au hasard.
- Ne pas lire l'horodatage d'une identité comme un fait métier.
- Ne pas supposer d'ordre entre les identités de deux processus.
- Ne pas recalculer une identité à chaque ingestion.
- Ne pas fusionner sur une ressemblance sans politique explicite.
- Ne pas utiliser une identité comme preuve d'autorisation.

## Consequences

### Positive

- L'historique et les références survivent aux déplacements et aux renommages.
- Une liste triée par identité garde l'ordre de génération.
- Plusieurs sources coexistent, et leurs collisions se voient.

### Negative

- Le binding `externalId -> DomainIdentity` est à stocker et à sauvegarder avec la base.
- Un external ID mal attribué demande une réparation explicite.
- L'identité est peu lisible, et révèle son moment approximatif de génération.
- Au-delà de 2048 identités par milliseconde, ou après un recul d'horloge, l'horodatage encodé devance l'horloge.

### Risks

- Le niveau C admet une fusion sous « politique explicite », alors que le resolver persistant n'en fait aucune : aucune
  telle politique n'existe. L'introduire demande une décision.
- Une base qui contiendrait un `ProviderId` à caractère de contrôle, écrit par un plugin tiers, refuserait ces lignes
  par un message nommé.
- La fuite temporelle est acceptée pour des identifiants non secrets ; à réévaluer si une surface publique l'interdit.

### Réversibilité

Changer de format imposerait de convertir toutes les identités persistées et publiées : c'est le point de non-retour de
la décision. La méthode de génération se change sans toucher aux données. La stratégie de résolution n'est pas encodée
dans les contrats publics et peut évoluer.

## Compliance and Enforcement

### Automated Enforcement

- `DomainIdentityTest` et `MonotonicTimestampSequenceTest` (`morpheus-domain`) : format, refus, ordre, débordement et
  recul d'horloge.
- `ProviderIdTest` (`morpheus-domain`) : caractères de contrôle et message.
- `PersistentEntityIdentityResolverTest` (`morpheus-application`) : stabilité, alias, collision.
- `IdentityBatchArchitectureTest` (`morpheus-architecture-tests`) : le store n'écrit que par lot, et seul le résolveur
  d'une lecture l'appelle en production ; `SqliteEntityIdentityBatchCostTest` compte les transactions.
- `EntityIdentityStoreContractTest` et `ProviderAntiLockInTest` (`morpheus-architecture-tests`) : même contrat sur les
  deux stores, identités distinctes par provider.
- `SqliteEntityIdentityStoreTest` (`morpheus-store-sqlite`) et `PersistentIdentityOpenSpecIntegrationTest`
  (`morpheus-architecture-tests`) : réouverture.
- `PortfolioPersistenceParityTest` (`morpheus-architecture-tests`) : ensemble de providers relu à l'identique.

### Manual Enforcement

- La revue vérifie qu'aucun code ne lit l'horodatage comme un fait métier, ne fusionne par heuristique ni ne réutilise
  une identité disparue.

## References

- Changement OpenSpec : `generate-domain-identities-in-order` (archivé).
- Vues arc42 : [section 8.1, identité](../arc42/08-concepts-transverses.md).
- Étude ou PR : [format d'identité](../../project/research/domain-identity-format.md),
  [VALIDATION_M0](../../project/validation/VALIDATION_M0.md),
  [VALIDATION_M2](../../project/validation/VALIDATION_M2.md) ; RFC 9562, section 6.2.
- Remplace : [ADR-0140](../../project/history/adr/0140-identite-de-domaine.md) · Remplacé par : —
- Voir aussi : [ADR-0121](ARCH-0121-modele-normalise-neutre-vis-a-vis-des-providers.md) (modèle normalisé),
  [ADR-0136](ARCH-0136-etat-temporel-et-occurrences-versionnees.md) (versions).
