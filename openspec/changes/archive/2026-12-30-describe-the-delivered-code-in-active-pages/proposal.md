# Proposition : décrire le code livré dans les pages actives

## Why

Plusieurs pages actives contredisent le code ou un document plus sûr (AUD-DOC-02, 03, 04, 05 et 10). Le guide du provider
OpenSpec annonce des écarts de lecture que le lecteur n'a plus. Deux guides de contribution décrivent une intégration
continue qui n'existe pas sous Windows. La page des surfaces publiques nie une garde en service. Le guide du serveur distant
indique un repli que l'ADR-0105 interdit pour le mot de passe TLS. Un contributeur ou un agent qui les suit cherche un défaut
corrigé, attend une preuve que la CI ne produit pas, ou configure un secret au mauvais endroit.

## What Changes

- `docs/developer/OPENSPEC_PROVIDER.md` : retrait du faux positif « Phantom » et des trois écarts disparus ; les écarts
  encore vrais restent.
- `docs/developer/BUILD_AND_TEST.md`, `CONTRIBUTING.md`, `docs/developer/README.md`,
  `docs/developer/REMOTE_SERVER_PLATFORM.md` : ce que chaque plateforme exécute réellement.
- `docs/developer/reference/PUBLIC_SURFACES.md` : la garde de la colonne `cli` et la capacité omise de la liste M26.
- `docs/developer/REMOTE_SERVER_PLATFORM.md` : variable d'environnement seule pour le mot de passe TLS ; renvoi au schéma
  OpenAPI pour les champs du statut.
- `docs/developer/COLD_START_RECOVERY.md`, `docs/user/TEAM_REMOTE_SERVER.md`, `docs/developer/PRODUCTION_INTEGRITY.md`,
  `docs/developer/QUERY_PLATFORM.md` et les pages qui citent une rubrique renommée du README : mentions périmées corrigées.

## Type et parties touchées

Type : documentaire. Parties : Providers et plugins ; API HTTP locale et distante ; Requêtes et analyse ; Gates et preuves ; Distribution et CI.

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities

Aucune : aucune exigence ne change. Le changement pose `skip_specs: true`.

## Périmètre et exclusions

**Inclus :** les pages nommées ci-dessus.

**Exclus :**

- Le suivi RT-13 de `docs/project/governance/DOCUMENTATION_STATUS.md` (constat AUD-DOC-10), porté par
  `settle-the-vulnerability-feed-sources`.
- La section sur la recherche de mise à jour de `PUBLIC_SURFACES.md`, portée par
  `remove-the-update-stub-from-the-mcp-catalogue`.
- Les exemples du guide des requêtes, portés par `keep-query-guide-examples-executable`.
- Tout changement du code, du manifeste, de l'OpenAPI ou des workflows : ils sont justes, les pages ne le sont pas.

## Acteurs et surfaces concernés

Contributeur, agent IA, administrateur d'un serveur distant. Aucune surface (CLI, MCP, HTTP local, HTTP distant) ne change ; seule leur description est corrigée.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Le lecteur OpenSpec ignore les titres placés dans un bloc de code | existant vérifié | `OpenSpecRequirementDeltaReaderTest#aRequirementHeadingInsideACodeFenceOfADeltaSectionIsNotADelta`, `#aScenarioHeadingInsideACodeFenceIsNotAScenarioOfADelta` |
| `MORPHEUS CI` lance le validateur M21 sous Linux seulement | existant vérifié | `.github/workflows/ci.yml` ; arc42 §11.3 |
| La colonne `cli` est comparée dans les deux sens | existant vérifié | `PublicSurfaceManifestCoversEveryServedCliCommandTest` |
| Le mot de passe TLS vient de l'environnement seul | décision | ADR-0105 ; `TlsKeystorePassword` |
| La borne se nomme `MAX_PREDICATES` | existant vérifié | `QueryBudgets` |
| La clé NVD est posée et activée | existant vérifié | `docs/architecture/risks/register.md` |

## Impact

Neuf à onze pages Markdown, et l'assertion de `RemoteServerArchitectureTest` qui épingle l'une de leurs phrases. Aucun code de production, aucun contrat, aucune migration, aucun ADR.

## Questions ouvertes

Aucune.
