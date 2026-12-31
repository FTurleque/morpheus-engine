# Proposition : dire exactement ce que le profil d'outils core ne sert pas

## Why

Les pages qui décrivent `--tools core` résument ses absences chacune à sa façon, et toutes en oublient (AUD-DOC-06). `CLI.md`
et la vue d'exécution d'arc42 parlent de l'« administration » des portefeuilles, des vues et des packs de règles, alors que leur
lecture, les requêtes, les exports et l'évaluation des règles manquent aussi. Les instructions remises au modèle taisent les
requêtes et les exports. Un utilisateur choisit donc `core` sans savoir qu'il perd `execute_query` ou `evaluate_policies`, et un
modèle ne sait pas proposer l'autre profil.

## What Changes

- `docs/user/MCP_CLIENTS.md` porte la liste complète des outils absents de `core`, groupés par famille. Un test la compare au
  catalogue : un outil ajouté sans mise à jour de la page fait échouer le build.
- Les instructions du profil `core` nomment toutes les familles absentes, sans citer d'outil non servi.
- `CLI.md`, `MCP.md`, arc42 et ARCH-0179 renvoient à cette liste au lieu de la résumer.
- Aucun outil ne change de profil.

## Type et parties touchées

Type : fonctionnel (texte servi au modèle) et documentaire.
Parties : Serveur MCP ; Gates et preuves ; CLI et câblage (documentation seule).

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities
- `mcp-tool-profile` : deux exigences ajoutées. Aucune exigence existante ne change.

## Périmètre et exclusions

**Inclus :** la liste, son test, les instructions `core`, les pages qui résument le profil, la Javadoc de `McpToolProfile`.

**Exclus :** la composition des profils ; le profil par défaut ; le retrait de `check_product_update`, porté par
`remove-the-update-stub-from-the-mcp-catalogue`. Ce change s'archive après lui : la liste ne contient alors pas l'outil retiré.

## Acteurs et surfaces concernés

- Utilisateur d'un client MCP : lit la liste avant de choisir.
- Modèle : lit les familles absentes dans les instructions d'initialisation.
- CLI : `morpheus mcp --tools` garde sa syntaxe et ses refus. HTTP : non concerné.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Les instructions `core` citent portefeuilles, vues, packs, raisonnement et transition, pas les requêtes | existant vérifié | `MorpheusMcpServer`, constante `CORE_INSTRUCTIONS` |
| Les instructions ne nomment un outil que si le profil le sert | existant vérifié | `ServedCatalogueDescribesItselfTest` |
| Une seule liste, tenue par un test | proposition | trois résumés divergents aujourd'hui |

## Impact

- `morpheus-mcp` : `MorpheusMcpServer` (texte), `McpToolProfile` (Javadoc).
- `morpheus-architecture-tests` : un test à écrire.
- Contrats : `contracts/public-surfaces.tsv` et OpenAPI inchangés. Aucune rupture, aucune migration.
- ADR : ARCH-0179 reçoit une clarification de son contexte ; sa décision ne change pas. Aucun ADR nouveau.

## Questions ouvertes

Aucune.
