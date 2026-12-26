# Tâches : décrire le catalogue MCP à son client

## 1. Figer l'existant

- [x] 1.1 Enregistrer en ressource de test les schémas d'entrée servis aujourd'hui (nom, propriétés, types, bornes, obligatoires) et écrire le test de comparaison — exigence : `mcp-catalogue-self-description` › Décrire le catalogue ne change ni un outil ni une réponse ; preuve : `ServedToolSchemasTest` (4 tests) vert sur le code non modifié, relevé `transcripts/tool-schemas.txt` de 58 outils écrit par ce test
- [x] 1.2 Relire les réponses du mainteneur (borne des instructions, langue) — preuve : `design.md`, Questions ouvertes (2 000 caractères, anglais)

## 2. Le propriétaire des définitions

- [ ] 2.1 Écrire `McpToolDefinition`, `McpToolProperty`, `McpToolIntent` et leurs tests (description vide refusée, obligatoire inconnu refusé) — exigence : `mcp-catalogue-self-description` › Chaque paramètre d'un outil servi est décrit ; vérification : tests à écrire dans `morpheus-mcp`
- [ ] 2.2 Faire déclarer les quatorze outils de `MorpheusMcpToolCatalog` par `McpToolDefinition`, descriptions de paramètres et intention comprises — vérification : 1.1 vert ; `MorpheusMcpToolCatalogTest` vert
- [ ] 2.3 Convertir les onze classes de capacité hors catalogue, une famille par commit, en supprimant leur `schema(...)` privé — vérification : 1.1 vert après chaque famille ; recherche de `McpSchema.Tool.builder` : un seul site restant
- [ ] 2.4 Reporter les vues « Composants » et « Domaine et ports » dans la page durable `mcp-catalogue-self-description.md`, créée et indexée — vérification : diagrammes rendus, `RepositoryDocumentationCoherenceTest` vert

## 3. Instructions et gate

- [ ] 3.1 Écrire le test d'`initialize` (champ `instructions` non vide, outils cités servis), puis ajouter la constante et l'appel `instructions(...)` dans `MorpheusMcpServer` — exigence : `mcp-catalogue-self-description` › Le serveur MCP donne son mode d'emploi à l'initialisation ; vérification : test à écrire, rouge puis vert
- [ ] 3.2 Écrire le gate de description dans `morpheus-architecture-tests` : ensemble non vide, chaque propriété décrite, `readOnlyHint` conforme à l'intention du manifeste, borne des instructions — exigences : Chaque paramètre d'un outil servi est décrit ; Chaque outil servi déclare s'il se borne à lire ; vérification : trois violations plantées vues en échec puis retirées (paramètre sans description, annotation contraire, outil cité absent)
- [ ] 3.3 Tester que la réponse à `tools/list` tient dans `DEFAULT_MAX_FRAME_BYTES` et consigner sa taille avant et après dans la page durable — vérification : test à écrire dans `morpheus-mcp` ; chiffres datés
- [ ] 3.4 Reporter la vue « Activité ou décision » dans la page durable et mettre à jour `docs/developer/MCP.md` — vérification : pages relues

## 4. Vérification d'ensemble

- [ ] 4.1 Lancer `openspec validate describe-the-mcp-catalogue-to-its-client --strict` — vérification : aucun avertissement
- [ ] 4.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque exigence a sa preuve
- [ ] 4.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes de tests
- [ ] 4.4 Lancer `archgate check` — vérification : verdict consigné
- [ ] 4.5 Lancer `scripts/validate.cmd m28` (Windows) — vérification : relevé lu
- [ ] 4.6 Lancer `bash scripts/validate-m28.sh` avec la version courante (Linux) — vérification : exécuté dans un clone LF placé dans WSL, retiré ensuite ; relevé lu
- [ ] 4.7 Initialiser une session STDIO par le client du SDK contre le jar construit, relire `instructions`, puis la définition d'un outil `WRITE` — vérification : réponse consignée dans la page durable

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
