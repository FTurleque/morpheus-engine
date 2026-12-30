# Proposition : servir l'analyse d'un changement en HTTP

## Why

L'analyse d'impact d'un changement existe en CLI (`analyze-change`) et en MCP (`analyze_change`), pas en HTTP. Un outil d'équipe
branché sur le serveur distant lit donc les changements publiés, mais ne peut pas demander ce qu'un changement en cours touche.
Le manifeste déclare cette absence sans raison de sécurité ; la feuille de route propose de la combler, et le mainteneur l'a
retenue.

## What Changes

- Ajout de `GET /api/v1/projects/{projectId}/changes/{changeId}/analysis?depth=`, en local et à distance.
- La réponse est celle de `analyze_change`, produite par le même assembleur et la même vue compacte.
- À distance, la route demande le rôle **WRITE**, bien qu'elle n'écrive rien : elle fait lire au serveur les fichiers non publiés d'un
  workspace, ce qui coûte une lecture complète du travail en cours.
- La ligne `change.analysis` du manifeste nomme la route ; l'OpenAPI la décrit.
- Aucune rupture : aucune réponse existante ne change.

## Type et parties touchées

Type : fonctionnel.
Parties : API HTTP locale et distante ; Requêtes et analyse ; Gates et preuves.

## Capabilities

### New Capabilities
- `http-change-analysis` : ce que la route rend, qui peut l'appeler à distance, ce qu'elle refuse et ce qu'elle ne divulgue pas. La capacité
  `mcp-quality-and-analysis` porte l'outil MCP et exclut la route HTTP.

### Modified Capabilities

Aucune. `mcp-quality-and-analysis` › « Le rapport qualité et l'analyse ont chacun un seul assembleur » reste vraie : la route emploie
`WorkspaceChangeAnalysis`.

## Périmètre et exclusions

**Inclus :** la route, son rôle, ses refus, son contrat, ses tests local et distant.

**Exclus :**
- une analyse asynchrone, mise en cache ou persistée ;
- la réponse détaillée d'`analyze-change` en texte ;
- l'analyse d'un changement jamais synchronisé, qu'aucune surface ne sait désigner ;
- un workspace, un provider ou une révision donnés par l'appelant : ils viennent du projet enregistré ;
- l'analyse d'un changement archivé, refusée comme aujourd'hui en CLI et en MCP ;
- l'ouverture au rôle READ, qui reste possible plus tard sans rupture.

## Acteurs et surfaces concernés

| Acteur | Accès |
|---|---|
| Client HTTP local | capability locale, comme toute route |
| Client distant READ | `403` |
| Client distant WRITE ou ADMIN | analyse |
| CLI et MCP | inchangés |

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| L'analyse lit le workspace et n'écrit rien, identités comprises | existant vérifié | `WorkspaceChangeAnalysis`, résolveur `ReadOnlyEntityIdentityResolver` |
| La CLI et MCP emploient la même vue compacte | existant vérifié | `CompactChangeAnalysisViewService` |
| Une route lisant le workspace vérifie les racines autorisées | existant vérifié | `ApiProjectWorkspace#of` |
| Un `GET` n'hérite pas du rôle READ | existant vérifié | `metrics` demande ADMIN dans `MorpheusRemoteRoutePolicy` |
| Servir l'analyse en HTTP | décision | mainteneur, 2026-12-27 |
| Rôle WRITE à distance | décision | mainteneur, 2026-12-27 ; design, D2 |

## Impact

- `morpheus-api` : un service, une branche de `MorpheusChangesHttpRoutes`, une ligne dans `MorpheusHttpRouteTable` et dans
  `MorpheusRemoteRoutePolicy`.
- Contrats : `contracts/public-surfaces.tsv`, `docs/developer/reference/openapi/morpheus-v1.yaml` et `morpheus-v1-remote-m26.yaml`.
- Aucune migration, aucune dépendance, aucun ADR : ARCH-0192, ADR-0162 et le modèle de rôles sont appliqués.
- **Dépendance** : `resolve-the-registered-workspace-once-in-the-application`, appliqué et archivé, fournit la résolution du workspace
  enregistré : ce change n'en crée aucune copie.
- **Ordre** : `answer-an-absent-project-or-change-the-same-way-everywhere`, appliqué et archivé, fixe les statuts repris ici.

## Questions ouvertes

- Faut-il réserver des exécutants de base aux lectures ? Huit analyses ou synchronisations en cours les prennent tous. Les réserver modifierait
  BE-0159 : décision du mainteneur, hors de ce change, qui ne l'attend pas.
