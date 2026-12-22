---
id: DATA-0142
title: "Références externes : persistées par snapshot, résolues sur demande, observées sans mutation"
domain: data
rules: true
files: ["morpheus-application/src/main/java/com/morpheus/application/reference/*ResolutionService.java"]
---

# Références externes : persistées par snapshot, résolues sur demande, observées sans mutation

## Context

MORPHEUS relie ses entités à des objets d'autres systèmes : un symbole MINOS, une issue GitHub ou Jira. Ces systèmes
sont facultatifs. Une référence doit donc rester lisible, avec son historique, quand sa cible est absente,
indisponible ou supprimée. Et comme un snapshot publié est immuable, observer l'état présent d'une cible ne doit pas
réécrire ce qui a été publié.

```text
resolver indisponible != panne MORPHEUS
cible supprimée       != suppression de la référence
NO_RESOLVER, TARGET_NOT_FOUND, TARGET_UNAVAILABLE, STALE != suppression du lien
référence persistée dans le snapshot != observation live de sa cible
```

### Résolution d'une référence

Le domaine (`com.morpheus.domain.reference`) porte `ExternalReference`, sa cible `ExternalReferenceTarget` (`system`,
`project`, `resourceType`, `externalId`, `revision`), son état et son historique. L'application
(`com.morpheus.application.reference`) trouve le resolver d'un système par `ExternalReferenceResolverRegistry`.

```text
UNVALIDATED -- sans resolver ----> UNRESOLVED / NO_RESOLVER
UNVALIDATED, UNRESOLVED, STALE -- trouvée --> RESOLVED
RESOLVED    -- cible disparue ---> STALE / TARGET_REMOVED
```

Les raisons d'échec sont `TARGET_REMOVED`, `TARGET_UNAVAILABLE` (temporaire), `TARGET_NOT_FOUND`, `TARGET_AMBIGUOUS`,
`TARGET_REVISION_MISMATCH` et `TARGET_TYPE_UNSUPPORTED`.

### Deux axes de résolution

`ExternalReferenceResolutionState` décrit la cible ; `TraceabilityResolutionState` décrit l'arête au moment de son
observation. Le premier se projette ainsi sur le second : `UNVALIDATED` et `UNRESOLVED` → `UNRESOLVED`, `RESOLVED` →
`RESOLVED`, `STALE` → `PARTIALLY_RESOLVED`. `HEURISTIC` qualifie un lien et ne vient jamais d'une indisponibilité.

`ExternalTraceabilityAvailability` vaut `REFERENCE_UNVALIDATED`, `REFERENCE_UNRESOLVED`, `REFERENCE_RESOLVED`,
`REFERENCE_STALE` ou `BROKEN_REFERENCE`, ce dernier quand l'arête existe sans sa référence dans le snapshot.

### Persistance

`ExternalReferenceStore` offre `putReference`, `findReference` et `findByOwner`, tous par snapshot. La migration V006
crée `snapshot_external_references`, `snapshot_external_reference_attributes` (attributs clé/valeur de
`ResolvedExternalTarget`) et `snapshot_external_reference_history`.

### Critères de décision

1. L'absence d'un système externe n'efface ni ne bloque rien dans MORPHEUS. Ce critère prime.
2. Un snapshot publié reste immuable.
3. Le domaine ignore les systèmes cibles.

### Alternatives

- **Persister la seule identité d'un nœud `EXTERNAL_REFERENCE`** — perd les coordonnées de la cible après réouverture.
  Écartée à l'époque (ADR-0041).
- **Écrire l'état observé dans le snapshot actif** — casse son immutabilité. Écartée à l'époque (ADR-0071).
- **Supprimer une référence dont la cible disparaît** — perd la preuve de traçabilité. Écartée à l'époque (ADR-0026).

## Decision

**Statut : acceptée (2026-10-24).** Responsable : mainteneur du dépôt.

Une référence externe vit dans le snapshot et se résout sur demande, sans écriture : l'absence d'une cible n'efface
alors rien.

1. **Couches** : le domaine porte la référence sans connaître de système cible ; l'application, une résolution
   optionnelle, par un resolver (`system()`, `resolve(target)`) par système. Aucune dépendance de compilation à MINOS ;
   `DomainIdentity` n'est pas une `ExternalReference`.
2. **États** : `UNVALIDATED`, `UNRESOLVED`, `RESOLVED`, `STALE`. Sans resolver : `UNRESOLVED` / `NO_RESOLVER`, pas une
   panne. Un échec garde sa raison : `STALE` si la référence était résolue, sinon `UNRESOLVED`. Historique
   (`ExternalReferenceResolutionEvent`) et provenance sont conservés.
3. **Persistance** : `ExternalReferenceStore` par snapshot, même sémantique en mémoire et en SQLite. Sous un même
   `ExternalReferenceId`, valeur identique : idempotent ; différente : collision. Schéma normalisé sans JSON générique,
   historique ordonné par `event_index`.
4. **Lien** : `ExternalTraceabilityLinkFactory` reçoit tout, ne génère ni ne hashe d'identifiant ; seules
   `LINKS_TO_CODE`, `LINKS_TO_TEST`, `VERIFIED_BY`, `SATISFIES` ; `ownerId` = `source.identity`. L'état projeté n'est
   jamais `HEURISTIC`. Un `TraceabilityLink` observé n'est jamais muté.
5. **Vue** : `ExternalTraceabilityQueryService` garde le lien et expose `ExternalTraceabilityAvailability`. Ni lien ni
   référence n'est supprimé faute de resolver ou de cible.
6. **Live** : `ExternalReferenceResolutionService.resolve` rend une copie, sans store ni `putReference` ; seule une
   publication persiste un état. Lire une référence publiée ne dépend pas de sa cible.
7. **Hors décision** : resolver MINOS (ADR-0181), liens (ADR-0118), réseau obligatoire, retry, surveillance.

Périmètre : domaine, application, stores. Hors périmètre : point 7.

## Do's and Don'ts

### Do

- Créer une `ExternalReference` en `UNVALIDATED` sans exiger la présence du système cible.
- Rendre `TARGET_UNAVAILABLE` comme un résultat, jamais comme une panne.
- Fournir à la fabrique identifiant de lien, origine, confiance, preuves et instant d'observation.
- Garder visible sous `BROKEN_REFERENCE` une arête sans référence.
- Persister un nouvel état par une nouvelle publication.

### Don't

- Ne pas faire dépendre `com.morpheus.domain` de MINOS, de NEXUS, d'un SDK GitHub ou d'un client Jira.
- Ne pas enregistrer deux resolvers pour un système.
- Ne pas stocker une référence en JSON générique.
- Ne pas synthétiser `HEURISTIC` depuis une indisponibilité externe.
- Ne pas appeler `putReference` ni muter un `TraceabilityResolutionState` lors d'une résolution live.

## Consequences

### Positive

- Une référence et son historique survivent à la disparition du système cible.
- Un système se branche par un resolver, sans toucher au domaine.
- Une cible peut évoluer sans réécrire ce que MORPHEUS a publié.

### Negative

- Une référence peut rester `UNRESOLVED` tant qu'aucun resolver n'est configuré.
- L'état live et l'état publié peuvent diverger : le lecteur doit savoir lequel il consulte.
- Chaque système exige son adaptateur, et une référence occupe trois tables.

### Risks

- Lire la seule arête ignore ce que la référence est devenue depuis l'observation : la disponibilité de la vue le dit.
- Un appelant qui écrirait l'observation live dans le snapshot actif casserait l'immutabilité : le service de
  résolution ne détient aucun store.

### Réversibilité

Ajouter ou retirer un resolver ne touche ni le domaine ni les données. Rendre la résolution persistante changerait la
garantie d'immutabilité des snapshots (ADR-0143) et demanderait un ADR de remplacement.

## Compliance and Enforcement

### Automated Enforcement

- Règle Archgate `DATA-0142-references-externes.rules.ts` : `live-resolution-writes-no-reference`.
- `ExternalReferenceResolutionServiceTest` (`morpheus-application`) : transitions, raisons d'échec, resolver dupliqué
  refusé.
- `ExternalTraceabilityLinkFactoryTest` (`morpheus-application`) : relations permises, propriétaire, projection sans
  `HEURISTIC`.
- `ExternalTraceabilityContractTest` (`morpheus-architecture-tests`) : aller-retour et réouverture sur les deux stores,
  `BROKEN_REFERENCE`.
- `LiveExternalReferenceResolutionContractTest` (`morpheus-architecture-tests`) : la référence active reste intacte.
- `LayerDependencyTest` (`morpheus-architecture-tests`) : ni `domain` ni `application` ne dépendent d'un adaptateur, de
  `com.minos..` ou de `com.nexus..`.

### Manual Enforcement

- La revue vérifie que le domaine ne dépend d'aucun SDK GitHub ni client Jira, qu'aucune règle ne nomme.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 6.2, défaillance d'une intégration externe](../arc42/06-vue-execution.md),
  [section 5.7, intégrations](../arc42/05-vue-blocs.md).
- Étude ou PR : [VALIDATION_M2](../../project/validation/VALIDATION_M2.md),
  [VALIDATION_M4](../../project/validation/VALIDATION_M4.md),
  [VALIDATION_M12](../../project/validation/VALIDATION_M12.md).
- Remplace : [ADR-0026](../../project/history/adr/0026-optional-external-reference-resolution.md),
  [ADR-0041](../../project/history/adr/0041-snapshot-external-reference-traceability.md),
  [ADR-0071](../../project/history/adr/0071-live-external-resolution-without-snapshot-mutation.md) · Remplacé par : —
- Voir aussi : [ADR-0118](ARCH-0118-tracabilite-typee-et-taxonomie-controlee.md) (traçabilité typée),
  [ADR-0143](DATA-0143-snapshots-versionnes-et-concurrence-bornee.md) (snapshots),
  [ADR-0180](ARCH-0180-garder-chaque-moteur-autonome-derriere-un-contrat-explicite.md) (autonomie des moteurs),
  [ADR-0181](ARCH-0181-lancer-minos-et-nexus-a-la-demande-par-mcp-stdio.md) (pairs MCP).
