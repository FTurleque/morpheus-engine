# Tâches : servir un profil d'outils MCP déclaré

## 1. Décisions

- [x] 1.1 Vérifier que `describe-the-mcp-catalogue-to-its-client` est livré — vérification : le propriétaire des définitions d'outils existe
- [x] 1.2 Relire les réponses du mainteneur (défaut, composition de `core`) — vérification : `design.md` D2, D3 et Questions ouvertes
- [x] 1.3 Écrire le test qui constate la réponse du SDK à un outil non enregistré — exigence : `mcp-tool-profile` › Un outil hors du profil servi n'est pas appelable ; vérification : test à écrire dans `morpheus-mcp`, réponse écrite dans `design.md` D4

## 2. Profil

- [x] 2.1 Écrire les tests de `McpLaunchOptions` (`--tools core`, `all`, valeur inconnue, absence) — exigence : `mcp-tool-profile` › Le serveur MCP sert le profil d'outils demandé au lancement ; vérification : tests à écrire dans `morpheus-cli`, rouges avant 2.2
- [x] 2.2 Lire `--tools`, déclarer le profil de chaque outil, filtrer à l'assemblage — vérification : 2.1 passe ; tests de `tools/list` par profil à écrire dans `morpheus-mcp`
- [x] 2.3 Écrire puis faire passer les tests d'appel hors profil et d'outil inexistant — exigence : `mcp-tool-profile` › Un outil hors du profil servi n'est pas appelable ; vérification : tests à écrire dans `morpheus-mcp`
- [x] 2.4 Écrire le gate « chaque outil a un profil, `core` inclus dans `all` », avec sa violation plantée — exigence : `mcp-tool-profile` › Chaque outil servi appartient à un profil déclaré ; vérification : test à écrire dans `morpheus-architecture-tests`
- [x] 2.5 Faire dire le profil servi par les instructions MCP ; mettre à jour la ligne d'usage `mcp` de l'aide embarquée et sa transcription — vérification : test d'`initialize` ; `CliCommandTranscriptTest` vert, changement justifié dans la PR

## 3. Clients et documentation

- [x] 3.1 Mettre à jour `integration/configure-mcp-clients.ps1` et `configure-mcp-clients-setup.ps1` selon 1.2 — vérification : `scripts/verify-m28-mcp-client-integration.ps1` vert. Le défaut `all` n'impose aucun changement de ces scripts ; vérificateur vert le 2026-12-26
- [x] 3.2 Créer la page durable, y reporter les deux vues, consigner la taille de `tools/list` par profil ; mettre à jour `docs/developer/MCP.md`, `docs/user/MCP_CLIENTS.md`, `integration/README.md` — vérification : `RepositoryDocumentationCoherenceTest` vert

## 4. Vérification d'ensemble

- [x] 4.1 Lancer `openspec validate serve-a-declared-mcp-tool-profile --strict` — vérification : aucun avertissement
- [x] 4.2 Compléter la matrice de traçabilité — vérification : chaque exigence a sa preuve
- [x] 4.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes — preuve : 2026-12-26, arbre propre sur `e06088f73`, lancé par le validateur M28 : 6230 tests sous Windows et 6230 sous Linux, 0 échec, 22 sautés sous Windows, 1344 d'architecture
- [x] 4.4 Lancer `archgate check` — vérification : verdict consigné : 14 règles sur 14 le 2026-12-26, dans un clone LF
- [x] 4.5 Lancer `scripts/validate.cmd m28` (Windows) — vérification : relevé lu — preuve : 2026-12-26 sur `e06088f73` : `M28 VALIDATION PASS`, `installer=False`
- [x] 4.6 Lancer `bash scripts/validate-m28.sh` avec la version courante (Linux) — vérification : exécuté dans un clone LF placé dans WSL, retiré ensuite ; relevé lu — preuve : 2026-12-26 sur `e06088f73` : `M28 VALIDATION PASS`, clone LF dans WSL, retiré ensuite

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
