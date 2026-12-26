# Tâches : décrire le catalogue MCP à son client

## 1. Figer l'existant

- [x] 1.1 Enregistrer en ressource de test les schémas d'entrée servis aujourd'hui (nom, propriétés, types, bornes, obligatoires) et écrire le test de comparaison — exigence : `mcp-catalogue-self-description` › Décrire le catalogue ne change ni un outil ni une réponse ; preuve : `ServedToolSchemasTest` (4 tests) vert sur le code non modifié, relevé `transcripts/tool-schemas.txt` de 58 outils écrit par ce test
- [x] 1.2 Relire les réponses du mainteneur (borne des instructions, langue) — preuve : `design.md`, Questions ouvertes (2 000 caractères, anglais)

## 2. Le propriétaire des définitions

- [x] 2.1 Écrire `McpToolDefinition`, `McpToolProperty`, `McpToolIntent` et leurs tests (description vide refusée, obligatoire inconnu refusé) — exigence : `mcp-catalogue-self-description` › Chaque paramètre d'un outil servi est décrit ; preuve : `McpToolDefinitionTest` (6 tests) vert
- [x] 2.2 Faire déclarer les quatorze outils de `MorpheusMcpToolCatalog` par `McpToolDefinition`, descriptions de paramètres et intention comprises — preuve : `ServedToolSchemasTest` et `MorpheusMcpToolCatalogTest` verts
- [x] 2.3 Convertir les onze classes de capacité hors catalogue, une famille par commit, en supprimant leur `schema(...)` privé — preuve : `ServedToolSchemasTest` vert après chaque famille ; `McpSchema.Tool.builder` n'a plus qu'un site en production, `McpToolDefinition#toTool`
- [x] 2.4 Reporter les vues « Composants » et « Domaine et ports » dans la page durable `mcp-catalogue-self-description.md`, créée et indexée — preuve : `RepositoryDocumentationCoherenceTest` vert ; les trois diagrammes de la page rendus sans erreur par `mermaid-cli`, images relues (2026-12-26)

## 3. Instructions et gate

- [x] 3.1 Écrire le test d'`initialize` (champ `instructions` non vide, outils cités servis), puis ajouter la constante et l'appel `instructions(...)` dans `MorpheusMcpServer` — exigence : `mcp-catalogue-self-description` › Le serveur MCP donne son mode d'emploi à l'initialisation ; preuve : `MorpheusMcpServerSelfDescriptionTest#initializeTellsWhereAProjectIdentifierComesFromWhatIsReadAndThatSomeToolsWrite`, rouge (`null`) puis vert
- [x] 3.2 Écrire le gate de description dans `morpheus-architecture-tests` : ensemble non vide, chaque propriété décrite, `readOnlyHint` conforme à l'intention du manifeste, borne des instructions — exigences : Chaque paramètre d'un outil servi est décrit ; Chaque outil servi déclare s'il se borne à lire ; preuve : `ServedCatalogueDescribesItselfTest` (11 tests) vert ; plantées dans le code de production, vues en échec puis retirées : `idempotencyKey` publié sans description, `apply_change_lifecycle_transition` déclaré `READ`, `list_projects` cité par les instructions
- [x] 3.3 Tester que la réponse à `tools/list` tient dans `DEFAULT_MAX_FRAME_BYTES` et consigner sa taille avant et après dans la page durable — preuve : `MorpheusMcpServerSelfDescriptionTest#theDescribedCatalogueFitsInOneFrame` ; 34 402 caractères le 2026-12-25, 65 912 le 2026-12-26
- [x] 3.4 Reporter la vue « Activité ou décision » dans la page durable et mettre à jour `docs/developer/MCP.md` — preuve : pages relues, `RepositoryDocumentationCoherenceTest` vert

## 4. Vérification d'ensemble

- [x] 4.1 Lancer `openspec validate describe-the-mcp-catalogue-to-its-client --strict` — preuve : « is valid », sans avertissement (2026-12-26)
- [x] 4.2 Compléter la matrice de traçabilité de la page durable — preuve : les quatre exigences et leurs dix scénarios y ont leur test
- [x] 4.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes de tests — preuve : 2026-12-26, arbre propre sur `e06088f73`, lancé par le validateur M28 : 6230 tests sous Windows et 6230 sous Linux, 0 échec, 22 sautés sous Windows, 1344 d'architecture
- [x] 4.4 Lancer `archgate check` — preuve : clone LF de `3fb9738e4`, `pass: true`, 14 règles sur 14, aucun avertissement (2026-12-26)
- [x] 4.5 Lancer `scripts/validate.cmd m28` (Windows) — vérification : relevé lu — preuve : 2026-12-26 sur `e06088f73` : `M28 VALIDATION PASS`, `installer=False`
- [x] 4.6 Lancer `bash scripts/validate-m28.sh` avec la version courante (Linux) — vérification : exécuté dans un clone LF placé dans WSL, retiré ensuite ; relevé lu — preuve : 2026-12-26 sur `e06088f73` : `M28 VALIDATION PASS`, clone LF dans WSL, retiré ensuite
- [x] 4.7 Initialiser une session STDIO par le client du SDK contre le jar construit, relire `instructions`, puis la définition d'un outil `WRITE` — preuve : session du 2026-12-26 contre les classes compilées (pas le jar), base jetable, consignée dans la page durable

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
