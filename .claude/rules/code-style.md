---
paths:
  - "**/*.java"
---

# Règles — Style de Code

Aucun linter n'est configuré. La cohérence vient du code existant et des tests d'architecture.

## TOUJOURS

- Utiliser des **records Java** ou des classes `final` à champs `final` dans `morpheus-domain`
- Passer par les types du domaine comme langage commun entre couches (`DomainIdentity`, `ProjectSpecificationId`, `ProviderId`…)
- Déléguer la version à `ProductMetadata.version()` / `ProductMetadata.current()` — jamais de littéral
- Valider aux **frontières système** (entrée CLI, endpoint HTTP, outil MCP) et faire confiance au code interne
- Rendre les échecs **explicites** : exception nommée (`SyncBaselineInconsistentException`) plutôt que retour silencieux
- Construire une carte de réponse publique par `PayloadMap` (`com.morpheus.application.foundation`) : `of` refuse une
  valeur absente, `admittingAbsentValues` la garde, et les deux refusent par leur nom un nombre impair d'arguments, une
  clé qui n'est pas une `String` et une clé répétée. Une autre méthode `Object...` qui rend une `Map` est refusée
  (`PayloadMapConstructionArchitectureTest`)
- Nommer les états de rejet explicitement (`SCAN_INCOMPLETE`, `PLUGIN_SHA256_REQUIRED`, `existing-unmanaged-morpheus-entry`)
- Préférer des **fabriques nommées** (`generate()`, `parse()`) à plusieurs constructeurs publics surchargés.
  Pour un **record** ce n'est pas une préférence : il n'a qu'un constructeur public, le canonique
  (`RecordSingleConstructorArchitectureTest`). Une valeur par défaut s'obtient par une fabrique statique dont le
  nom dit ce qu'elle suppose — `Constraint.withUnknownSemantics(...)`,
  `NormalizedProjectContent.withoutAcceptanceCriteria(...)` — et une fabrique qu'aucune classe de production
  n'appelle n'existe pas : un test passe par le constructeur canonique

## Anatomie d'un type domaine (exemple réel)

`DomainIdentity` illustre plusieurs règles à la fois : record immuable, validation dans le
constructeur compact, échec explicite nommé, jamais de littéral magique caché :

```java
public record DomainIdentity(UUID value) implements Comparable<DomainIdentity> {
    public DomainIdentity {
        Objects.requireNonNull(value, "value");
        if (value.version() != 7 || value.variant() != 2) {
            throw new IllegalArgumentException("DomainIdentity must be an RFC 9562 UUIDv7");
        }
    }

    public static DomainIdentity generate() {
        long timestampAndCounter = SEQUENCE.next(System.currentTimeMillis());
        long unixMillis = timestampAndCounter >>> MonotonicTimestampSequence.COUNTER_BITS;
        long counter = timestampAndCounter & ((1L << MonotonicTimestampSequence.COUNTER_BITS) - 1);
        long mostSignificantBits = (unixMillis << 16) | (0x7L << 12) | counter;

        long randomB = RANDOM.nextLong() & 0x3FFFFFFFFFFFFFFFL;
        long leastSignificantBits = 0x8000000000000000L | randomB;

        return new DomainIdentity(new UUID(mostSignificantBits, leastSignificantBits));
    }

    public static DomainIdentity parse(String value) {
        Objects.requireNonNull(value, "value");
        return new DomainIdentity(UUID.fromString(value.trim()));
    }
}
```

À retenir de cet exemple :
- La validation d'invariant (`version() != 7`) est dans le **constructeur compact**, pas
  dans une méthode `validate()` séparée qu'on pourrait oublier d'appeler
- L'exception a un message qui nomme précisément l'invariant violé — pas
  `"invalid value"`, mais `"DomainIdentity must be an RFC 9562 UUIDv7"`
- Aucun champ mutable, aucun setter — les deux fabriques (`generate`, `parse`) sont les
  seuls points d'entrée pour construire un `DomainIdentity` valide

## JAMAIS

- Jamais de commentaire qui explique **quoi** fait le code — le nom s'en charge
- Jamais de commentaire référençant la tâche courante, un ticket, ou un appelant ("ajouté pour X", "utilisé par Y")
- Jamais d'abstraction prématurée — trois lignes similaires ne justifient pas un helper
- Jamais de gestion d'erreur pour un cas impossible
- Jamais de feature flag ni de shim de compatibilité rétroactive — modifier le code directement. Un second
  constructeur public sur un record en est un, et le build le refuse (`RecordSingleConstructorArchitectureTest`,
  dont la liste d'exceptions ne fait que rétrécir). Deux choses n'en sont pas : une méthode `default` qui donne
  à un port un repli correct (`VersionedRequirementStore.listCurrentRequirementVersions`), et un nom public
  conservé par une décision inscrite dans `contracts/public-surfaces.tsv` (l'outil MCP `check_product_update`,
  ligne `product.update-discovery`) — c'est un contrat
- Jamais de code mort (variables inutilisées, re-exports vides, blocs commentés)
- Jamais de `last-write-wins` silencieux — un conflit se signale
- Jamais de dégradation silencieuse — préférer l'échec explicite au fallback implicite

## Déterminisme

Le projet vend du déterminisme (ADR-0123, ADR-0192, ADR-0175, ADR-0183). Concrètement :

- Ordonner explicitement toute collection retournée par une requête
- Sérialiser en **JSON canonique** (`CanonicalJsonSerializer`) pour toute sortie comparable
- Calculer le SHA-256 d'un texte par `TextDigest.sha256` et la clé stable d'un titre par `StableKey.fromTitle`
  (`com.morpheus.application.foundation`), jamais par une copie privée : les empreintes de provenance en sont faites.
  La clé d'un scénario synthétique garde sa dérivation ASCII (`persistedScenarioKey`) : ses identités sont persistées et
  un repli des accents leur en donnerait de nouvelles.
  Les classes qui demandent elles-mêmes un `MessageDigest` (fichier, flux, jeton) sont nommées avec leur raison dans
  `TextDigestOwnershipArchitectureTest`, liste qui ne fait que rétrécir
- Ne jamais laisser un `HashMap`/`HashSet` déterminer un ordre observable
- Borner toute traversée (profondeur, nœuds, liens) et exposer une **raison de troncature**

## Sémantique tri-state

`UNKNOWN` n'est jamais silencieusement converti en `BLOCKED` ou en `PASS`.
Si une information manque, la réponse le dit. Cf. ADR-0119, ADR-0093.
