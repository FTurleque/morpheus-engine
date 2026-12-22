---
id: ARCH-0066
title: "Contrat HTTP `/api/v1` et erreurs JSON stables"
domain: architecture
rules: false
---

# Contrat HTTP `/api/v1` et erreurs JSON stables

## Context

La surface HTTP réutilise les contrats de l'application (requêtes, historique publié, qualité, synchronisation), à côté
de la CLI et de MCP. Ses consommateurs ont besoin d'une forme de réponse, d'une grammaire d'erreur et d'une règle
d'évolution stables. Traçabilité, historique et qualité restent ceux de l'application, et un cycle de vie hors snapshot
n'est pas déduit par le mapping HTTP.

Laisser chaque route choisir sa forme de réponse et sa lecture du chemin éviterait l'enveloppe et les lecteurs communs,
mais un client traiterait chaque route à part, et l'autorisation distante pourrait lire un chemin autrement que le
routage local. Analyse du 2026-12-22.

### Forme des enveloppes

```json
{"apiVersion":"v1","data":{}}
{"apiVersion":"v1","error":{"code":"NOT_FOUND","message":"...","details":{}}}
```

La liste des statuts et des codes n'est pas fermée : chaque opération a les siens.

### Lecteurs communs du chemin et de la query

Le serveur local, les routeurs à contexte propre et la politique de rôles distante tirent leurs segments de
`MorpheusHttpPathParser`. `HttpQueryBudget` borne le nombre de paramètres et la longueur des noms, des valeurs et de la
query. Le résolveur de cible du proxy distant a son propre parseur de query, parce qu'il lève une erreur d'enveloppe
distante.

## Decision

**Statut : acceptée (2026-07-24).** Responsable : mainteneur du dépôt.

La surface est versionnée, à enveloppe unique, et chaque élément d'une requête a un seul lecteur : un client et une
règle d'accès lisent ainsi toutes les routes de la même façon.

1. Surface sous `/api/v1` (`MorpheusHttpRouteTable.API_PREFIX`) ; JSON UTF-8 en enveloppe `apiVersion`
   (`ProductMetadata.API_VERSION`) plus `data` ou `error` (`code`, `message`, `details`).
2. Statut HTTP et code d'erreur stable déclarés par opération dans l'OpenAPI (`docs/developer/reference/openapi/`), qui
   fait foi ; pas de stacktrace.
3. Aucun concept redéfini (`ACTIVE` / `CURRENT`, `Scenario` ≠ `AcceptanceCriterion`). Un fait absent du modèle publié a
   un statut explicite, jamais inféré (`UNAVAILABLE_REQUIRES_EXPLICIT_LIFECYCLE_INPUT`).
4. Bornes : `offset >= 0` ; `limit` de 1 au maximum de la route (`MorpheusApiService.MAX_LIMIT` en pagination commune) ;
   `depth` de 1 à `MorpheusApiService.MAX_DEPTH`, `maxAgeMinutes` de 1 à `MorpheusApiService.MAX_MAX_AGE_MINUTES` ;
   paramètre inconnu rejeté si le contrat est fermé.
5. Un `POST` JSON rejette champ inconnu, requis absent, JSON malformé, type autre qu'`application/json`, corps au-delà
   de `MorpheusHttpServer.MAX_REQUEST_BODY_BYTES`.
6. `MorpheusHttpPathParser` lit seul le chemin : brut, segments décodés une fois, `+` intact. Seuls les routeurs à
   contexte propre demandent leurs segments à `MorpheusHttpRequestDecoder.pathSegments*` ; les autres les reçoivent.
7. `MorpheusHttpQuery` lit la query sous `HttpQueryBudget` ; le proxy distant a son parseur, au même budget. Segment
   vide sans clé ; nom vide et doublon refusés.
8. Un `enum:` d'OpenAPI égale l'énuméré Java publié, dans les deux sens, sauf exemption motivée.
9. Un changement incompatible exige une nouvelle version de surface ou une décision explicite compatible.

Périmètre : `morpheus-api`, OpenAPI. Hors périmètre : pagination (ADR-0151), accès distant (ADR-0094).

## Do's and Don'ts

### Do

- Encapsuler toute réponse dans l'enveloppe, erreurs comprises.
- Déclarer dans l'OpenAPI les statuts et les codes d'une opération dans le même changement.
- Ajouter à `PublishedEnumsMatchJavaEnumsTest` tout `enum:` nouveau, ou l'exempter avec sa raison.

### Don't

- Ne pas lire un chemin par `getRequestURI().getPath()`, ni le décoder par `URLDecoder`, ni le comparer par `equals`,
  `startsWith` ou `endsWith`.
- Ne pas découper une query par `split("&")` ni la décoder hors de `MorpheusHttpQuery`.
- Ne pas inventer dans le mapping HTTP un fait que le modèle publié ne porte pas.
- Ne pas remplacer en silence une route, un schéma ou une sémantique sous `/api/v1`.

## Consequences

### Positive

- Un client traite toutes les routes avec une seule enveloppe et une seule grammaire d'erreur.
- L'autorisation distante et le routage local lisent un chemin de la même façon.

### Negative

- Toute évolution incompatible coûte une nouvelle version de surface ou une décision.

### Risks

- L'OpenAPI et le code peuvent diverger sur les codes d'erreur d'une opération : seule la convergence des routes est
  contrôlée.
- Les clients dépendent de `/api/v1` : un retour arrière sur l'enveloppe passe par une nouvelle version de surface.

## Compliance and Enforcement

### Automated Enforcement

Dans `morpheus-api` :

- `MorpheusApiContractTest` : enveloppes, type de contenu, méthodes, JSON strict, erreurs et pagination, par un vrai
  serveur et un vrai client.
- `JacksonSecurityRegressionTest` (désérialisation stricte), `ExtensionRoutesRequestBoundaryParityTest` (budget de query
  des routes à contexte propre), `BoundaryFailureMessageTest` (message d'une erreur relayée).

Dans `morpheus-architecture-tests` :

- `HttpRoutesTransportBoundaryArchitectureTest` :
  `everyApiJsonMapperIsStrictAboutUnknownPropertiesAndTrailingTokens` et
  `onlyARouterThatRegistersItsOwnContextAsksTheDecoderForThePath`.
- `HttpPathReadingArchitectureTest` : lecteur unique du chemin.
- `BoundaryResilienceContractTest` : tout lecteur de query passe par `MorpheusHttpQuery` ou `HttpQueryBudget`.
- `PublishedEnumsMatchJavaEnumsTest` : énumérés publiés.
- `PublicHttpRouteConvergenceTest` : routes servies, manifeste et OpenAPI.

### Manual Enforcement

- La revue applique la règle de version à une évolution incompatible et compare les codes d'erreur à l'OpenAPI.

## References

- Changement OpenSpec : [decode-http-path-segments-once](../../../openspec/changes/archive/2026-10-30-decode-http-path-segments-once/proposal.md)
  (point 6).
- Vues arc42 : [section 9, décisions](../arc42/09-decisions.md).
- Étude ou PR : [preuve du jalon M11](../../project/validation/VALIDATION_M11.md),
  [API HTTP](../../developer/API.md) ; ADR-0065 (serveur), ADR-0081 (critères d'acceptation), ADR-0179 (outils MCP),
  ADR-0186 (CLI).
- Remplace : aucun · Remplacé par : —
