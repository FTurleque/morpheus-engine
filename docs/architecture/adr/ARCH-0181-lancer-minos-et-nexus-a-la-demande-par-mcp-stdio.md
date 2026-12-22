---
id: ARCH-0181
title: "Lancer MINOS et NEXUS à la demande par MCP STDIO, sur une ressource désignée explicitement"
domain: architecture
rules: true
files: ["distribution/build-portable.ps1", "distribution/build-portable.sh"]
---

# Lancer MINOS et NEXUS à la demande par MCP STDIO, sur une ressource désignée explicitement

## Context

MINOS résout des références de code, NEXUS construit un contexte technique ; chacun expose un serveur MCP STDIO
(ADR-0180). Trois questions se posent quand MORPHEUS les joint.

- **Couplage** : une dépendance binaire lierait les dépôts, leurs versions de Java et leurs livraisons, et ferait d'un
  moteur facultatif une condition de démarrage.
- **Sécurité** : une commande nue (`java`) est cherchée dans le `PATH`, où un autre exécutable peut être placé en tête.
- **Désignation** : la recherche de MINOS est lexicale et son index évolue ; un projet NEXUS et un projet MORPHEUS n'ont
  pas la même identité, et rien ne permet de déduire l'un de l'autre.

### Critères de décision

1. Un pair absent, invalide ou lent n'empêche pas MORPHEUS de fonctionner. Ce critère prime.
2. Seul un exécutable choisi par l'opérateur est lancé.
3. Une ressource résolue est celle que l'appelant a nommée, ou le doute est rendu.

### Alternatives

- **Dépendre des bibliothèques MINOS et NEXUS** — couple les dépôts, les versions de Java et les livraisons. Étudiée à
  l'époque (ADR-0128).
- **Lancer `java` depuis le `PATH`** — un exécutable placé en tête serait lancé comme pair. Étudiée à l'époque
  (ADR-0128).
- **Garder les pairs démarrés avec MORPHEUS** — évite le coût d'un processus par opération, mais lie son démarrage au
  leur. Analyse du 2026-12-22.
- **Rapprocher un symbole par nom simple, `qualifiedName`, fichier ou score** — aucun ne désigne un symbole sans
  ambiguïté. Étudiée à l'époque (ADR-0145).
- **Déduire ou indexer le projet NEXUS** — collisions de noms, et index coûteux au cycle de vie propre à NEXUS. Étudiée
  à l'époque (ADR-0145).

### Lancement et réglages

```text
MINOS : <lanceur Java> [-Dminos.home=<home>] -cp <copie vérifiée du JAR> com.minos.mcp.MinosMcpServer
NEXUS : <lanceur Java> [-Dnexus.home=<home>] -jar <copie vérifiée du JAR>
```

`<pair>` vaut `minos` ou `nexus`. La propriété est lue avant la variable, la variable avant le défaut.

| Propriété | Variable |
|---|---|
| `morpheus.<pair>.jar` | `MORPHEUS_<PAIR>_JAR` |
| `morpheus.<pair>.jar.sha256` | `MORPHEUS_<PAIR>_JAR_SHA256` |
| `morpheus.<pair>.java` | `MORPHEUS_<PAIR>_JAVA` |
| `morpheus.<pair>.home` | `MORPHEUS_<PAIR>_HOME` |
| `morpheus.<pair>.timeoutSeconds` | `MORPHEUS_<PAIR>_TIMEOUT_SECONDS` |

`MinosIntegrationSettings` et `NexusIntegrationSettings` nomment ces réglages ; `PeerLaunchSettingsResolver`
(`morpheus-application`, ADR-0150) les résout seul. Le délai va de 1 à `MAX_TIMEOUT_SECONDS`, `DEFAULT_TIMEOUT_SECONDS`
par défaut ; hors bornes, il est invalide. Le lanceur configuré est un chemin absolu d'exécutable (`.exe` facultatif) ;
un lien symbolique est résolu, et le fichier réel est celui qui est lancé et affiché par le statut local. L'absence de
`<java.home>/bin/java` ne rend invalide qu'une intégration configurée.

### Statuts et outils requis

| Statut | Cause |
|---|---|
| `DISABLED` | aucun JAR configuré ; aucun resolver MINOS |
| `INVALID` | configuration refusée |
| `UNAVAILABLE` | pair qui ne démarre pas, tarde ou est incompatible |
| `AVAILABLE` | pair joint |

Outils requis de MINOS (`MinosMcpCodeGateway`) : `minos_index_status`, `minos_find_symbols`. De NEXUS
(`NexusMcpContextGateway`) : `list_projects`, `build_context`, `explain_context`.

### Résolution d'un symbole MINOS

```text
system = MINOS, resourceType = SYMBOL, project = identifiant ou nom unique MINOS
externalId = symbolKey exact, revision = activeSnapshotId attendu (facultatif)

0 exact -> NOT_FOUND, ou UNAVAILABLE si la recherche a pu être tronquée
1 exact -> FOUND        >1 exact -> AMBIGUOUS
```

MINOS ne rend ni total, ni drapeau, ni curseur. `MinosCodeGateway.findSymbols` rend donc un
`SymbolSearch(symbols, possiblyTruncated)`, vrai dès que la page atteint la limite demandée.

## Decision

**Statut : acceptée (2026-12-22).** Responsable : mainteneur du dépôt.

MINOS et NEXUS sont des processus facultatifs, lancés à la demande sur une ressource nommée : MORPHEUS s'en passe.

1. **Frontière** : MCP STDIO seul (`morpheus-mcp-transport`), sans import de `com.minos..` ni `com.nexus..`. La
   distribution embarque `morpheus-integration-minos` et `morpheus-integration-nexus`, indépendants, jamais les moteurs.
2. **Cycle** : lancé pour une opération bornée par `PeerOperationDeadline` (ADR-0106), puis fermé ; jamais au démarrage
   de MORPHEUS.
3. **Exécutable** : seule la copie vérifiée d'un JAR épinglé par SHA-256 est lancée (ADR-0173), par
   `<java.home>/bin/java` ou un chemin absolu configuré ; nom nu ou relatif invalide (`PeerLaunchSettings`).
4. **Environnement** : `BoundedStdioClientTransport` transmet une allowlist (dont `PATH`) et les variables configurées
   pour ce pair, jamais `MORPHEUS_SERVER_TLS_PASSWORD` ni autre variable sensible.
5. **Statut** : `DISABLED`, `INVALID`, `UNAVAILABLE` ou `AVAILABLE` ; aucun n'arrête MORPHEUS. Un outil requis absent
   après `initialize` rend le pair incompatible.
6. **Lecture** : `external-reference.*`, `integration.*.status` et `augmented-context.*` délèguent au même use case,
   sans muter le pair. Pour NEXUS, aucun outil hors des requis.
7. **Symbole MINOS** : `project` et `externalId` obligatoires. `FOUND` exige un seul
   `result.symbolKey.equals(target.externalId)` ; plusieurs : `AMBIGUOUS` ; aucun : `NOT_FOUND`, ou `UNAVAILABLE` si la
   page a pu être tronquée.
8. **Révision** : `target.revision` est comparée à `minos_index_status.activeSnapshotId` avant la recherche ; écart :
   `REVISION_MISMATCH`. La cible persistée reste telle quelle.
9. **Projet NEXUS** : `nexusProject` (UUID ou nom unique), obligatoire, transmis tel quel, jamais déduit ; projet absent
   ou non indexé : échec externe explicite.

Périmètre : intégrations MINOS et NEXUS. Hors périmètre : partage des rôles (ADR-0180).

## Do's and Don'ts

### Do

- Vérifier les outils requis avant le premier appel.
- Rendre un statut plutôt que faire échouer le démarrage ou une autre surface.
- Résoudre les réglages des deux pairs par `PeerLaunchSettingsResolver`.
- Rendre `UNAVAILABLE`, et non `NOT_FOUND`, après une recherche qui a pu être tronquée.
- Mettre l'identité et la révision observées (`activeSnapshotId`, `symbolKey`, projet) dans les attributs du résultat.

### Don't

- Ne pas embarquer une classe de MINOS ou de NEXUS dans la distribution.
- Ne pas faire dépendre `morpheus-integration-minos` de `morpheus-integration-nexus`, ni l'inverse.
- Ne pas transmettre implicitement au pair tout l'environnement de MORPHEUS.
- Ne pas promouvoir un résultat sur un nom simple, un `qualifiedName`, un fichier, un module ou un score.
- Ne pas présenter une troncature comme un symbole supprimé, ni réécrire la cible avec l'identité observée.
- Ne pas déduire le projet NEXUS du chemin du workspace, du nom du projet MORPHEUS ou d'une heuristique.
- Ne pas appeler une mutation de NEXUS (`project add`, `index`, `rebuild`, `remove`) : son registre et son index restent
  administrés par lui ou par un orchestrateur externe.

## Consequences

### Positive

- MORPHEUS démarre, se livre et passe ses smokes sans pair configuré ; chaque moteur garde sa version de Java.
- Un exécutable placé en tête du `PATH` ne peut pas être lancé comme pair.
- Une référence résolue désigne un seul symbole, dans une révision connue, et un changement d'index se voit.
- Un même projet MORPHEUS peut viser plusieurs projets NEXUS, sans indexation déclenchée par une lecture.

### Negative

- Chaque opération paie le démarrage d'un processus Java.
- Le runtime embarqué n'exécute pas un pair compilé pour un Java plus récent : l'opérateur doit nommer un JDK.
- Un symbole renommé devient `NOT_FOUND`. Une page exactement pleine est déclarée tronquée, donc `UNAVAILABLE`, même
  quand le symbole n'existe pas.
- L'appelant fournit le projet NEXUS à chaque appel.

### Risks

- Un pair configuré reste du code de confiance exécuté sous le compte MORPHEUS (ADR-0173) ; la terminaison de ses
  descendants est best-effort.
- `PATH` reste transmis au pair, qui peut en avoir besoin.
- Un changement du format de `symbolKey` par MINOS casserait toutes les références persistées.
- Un exact unique dans une page tronquée est `FOUND` : un second au-delà de la page ne serait pas vu.

### Réversibilité

Les deux intégrations sont des adaptateurs derrière des ports : en remplacer une laisse l'application intacte. Les
références persistées portent des `symbolKey` MINOS, à convertir si la désignation change.

## Compliance and Enforcement

### Automated Enforcement

- Règle Archgate `ARCH-0181-lancer-minos-et-nexus-a-la-demande-par-mcp-stdio.rules.ts` :
  `portable-image-refuses-peer-engines`.
- `distribution/build-portable.ps1` et `distribution/build-portable.sh` : refus de toute classe `com/minos/*` ou
  `com/nexus/*` dans l'image, présence des adaptateurs, smoke sans pair configuré.
- `morpheus-architecture-tests` :
  - `LayerDependencyTest` (`minosIntegrationMustNotDependOnOuterMorpheusAdaptersOrMinosImplementation`,
    `nexusIntegrationMustNotDependOnOuterMorpheusAdaptersOrNexusImplementation`) et `AdapterSiblingArchitectureTest` :
    aucune dépendance aux moteurs ni entre les deux adaptateurs ;
  - `PeerLauncherArchitectureTest` : aucun lanceur que le `PATH` résoudrait ;
  - `McpPeerSettingsResolutionArchitectureTest` : une seule résolution, identique pour les deux pairs ;
  - `ExternalCodeTrustBoundaryArchitectureTest#noMcpLaunchPathTakesThePeerEnvironmentFromTheSdkParameters`.
- `PeerLaunchSettingsResolverTest` (`morpheus-application`) : chaque refus, pour les deux pairs.
- `BoundedStdioClientTransportTest#aPeerLaunchedWithoutExplicitEnvironmentReceivesOnlyTheLaunchAllowlist`
  (`morpheus-mcp-transport`) : environnement mesuré sur un vrai processus.
- `morpheus-integration-minos` : `MinosMcpTransportIntegrationTest`, `MinosIntegrationSettingsTest`,
  `MinosPeerLauncherResolutionTest`, `MinosMcpOperationDeadlineTest`, et leurs équivalents `Nexus*` dans
  `morpheus-integration-nexus`.
- `MinosMcpExternalReferenceResolverTest` et `MinosBoundedSearchResolutionTest` (`morpheus-integration-minos`) :
  promotion exacte, ambiguïté, troncature, révision.
- `TechnicalContextOptionsTest` (`morpheus-application`) : projet NEXUS implicite refusé ;
  `NexusMcpTechnicalContextProviderTest` (`morpheus-integration-nexus`) : options transmises inchangées ;
  `MorpheusAugmentedContextApiContractTest` (`morpheus-api`) : contrat HTTP.

### Manual Enforcement

- La revue vérifie le lancement à la demande et l'absence de mutation du pair.
- La revue vérifie que `NexusMcpContextGateway` ne nomme aucun outil hors de ses trois constantes `TOOL_*` : aucune
  règle ne le tient.

## References

- Changement OpenSpec : `openspec/changes/archive/2026-10-29-give-the-shared-mcp-transport-its-own-package/`,
  `openspec/changes/archive/2026-11-10-resolve-both-mcp-peers-through-one-settings-resolver/`,
  `openspec/changes/archive/2026-11-10-share-one-lifecycle-between-the-two-mcp-gateways/`.
- Vues arc42 : [section 9, décisions](../arc42/09-decisions.md).
- Étude ou PR : [intégrations](../../developer/INTEGRATIONS.md),
  [VALIDATION_M12](../../project/validation/VALIDATION_M12.md), [VALIDATION_M13](../../project/validation/VALIDATION_M13.md).
- Remplace : [ADR-0128](../../project/history/adr/ARCH-0128-pairs-minos-et-nexus-par-mcp-stdio.md),
  [ADR-0145](../../project/history/adr/BE-0145-ressource-de-pair-mcp-designee-explicitement.md) · Remplacé par : —
- [ADR-0106](BE-0106-inbound-bound-is-defensive-outbound-bound-is-a-defect.md) (bornes),
  [ADR-0124](ARCH-0124-qualite-findings-et-faits-tri-etat.md) (ce qui n'est pas observé est dit),
  [ADR-0142](DATA-0142-references-externes.md) (références externes),
  [ADR-0150](ARCH-0150-ce-que-le-coeur-applicatif-peut-toucher.md) (résolveur des réglages),
  [ADR-0168](DATA-0168-identite-de-domaine-generee-dans-l-ordre.md) (identités distinctes),
  [ADR-0173](SEC-0173-plugin-provider-code-de-confiance-launcher-porte-le-sdk.md) (code de confiance, pin SHA-256),
  [ADR-0179](ARCH-0179-servir-mcp-par-le-sdk-java-officiel-en-stdio.md) (SDK MCP).
