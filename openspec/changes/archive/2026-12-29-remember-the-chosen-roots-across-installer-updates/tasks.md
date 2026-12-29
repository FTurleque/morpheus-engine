# Tâches : retenir les racines choisies d'une version de l'installeur à l'autre

## Précisions de réalisation

- Les surcharges de fumée couvrent la clé d'environnement et les racines par défaut ; ne pas employer `MORPHEUS_SMOKE_DATA_ROOT` pour les racines retenues, il masquerait la mémoire.
- Vérifier que `RegisterPreviousData` s'exécute avant `ssPostInstall` et que `GetPreviousData` répond dans le désinstalleur.
- Le test de 1.3 n'existe pas : l'écrire.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Reproduire

- [x] 1.1 Écrire dans `scripts/verify-windows-setup-mcp-smoke.ps1` une mise à jour silencieuse, sans `/MORPHEUSMCPCLIENTS`, sur un client géré avec d'autres racines — exigence : `installer-chosen-roots` › Une installation silencieuse ne touche que les clients nommés ; vérification : le script s'analyse sans erreur sous Windows PowerShell 5.1 et sous pwsh ; rouge sur l'installeur précédent : non constaté, aucun Setup ne se lance sur un poste où MORPHEUS est installé ; exécution : « À constater en CI »
- [x] 1.2 Ajouter au Setup de fumée une surcharge de la clé d'environnement et une des racines par défaut, compilées avec `SmokeMode` seulement — vérification : `McpClientIntegrationArchitectureTest#smokeModeLetsTheRealWizardSelectASandboxedClientWithoutTouchingProduction` étendu, vraie clé d'environnement replantée et vue en échec ; le script compare lui-même le poste avant et après ; exécution : « À constater en CI »
- [x] 1.3 Identifier le test qui prouve que la CLI suit `MORPHEUS_DATA_DIR` et `MORPHEUS_CONFIG_DIR`, ou l'écrire — exigence : `installer-chosen-roots` › Les racines personnalisées valent aussi pour le terminal ; vérification : `CliLayoutTest`, vert sous Windows ; Linux : « À constater en CI »

## 2. Mémoire et choix des racines

- [x] 2.1 Mémoriser les racines par `RegisterPreviousData` et les relire dans `InitializeWizard` — exigence : `installer-chosen-roots` › L'installeur reprend les racines de l'installation précédente ; vérification : `McpClientIntegrationArchitectureTest` lit la mémoire, l'ordre des sources et le lieu unique des écritures ; mémoire oubliée replantée et vue en échec ; le `.iss` compile ; deux Setup successifs et refus du moteur : « À constater en CI »
- [x] 2.2 Ajouter l'action `Roots` à `configure-mcp-clients.ps1` et l'ordre des sources — exigence : même titre ; vérification : scénario 16 de `scripts/verify-m28-mcp-client-integration.ps1` vert sous Windows PowerShell 5.1 et sous pwsh ; ordre des sources lu par `McpClientIntegrationArchitectureTest` ; une source par étape de fumée : « À constater en CI »
- [x] 2.3 Lire `/MORPHEUSDATADIR` et `/MORPHEUSCONFIGDIR` et refuser une valeur vide, relative ou sous le programme — exigence : `installer-chosen-roots` › Une installation silencieuse accepte des racines nommées ; vérification : `McpClientIntegrationArchitectureTest` lit les deux paramètres et le contrôle commun ; le `.iss` compile ; refus et valeur acceptée par le Setup : « À constater en CI »

## 3. Clients

- [x] 3.1 Écrire `RepairCause`, `CurrentDataRoot` et `CurrentConfigRoot` dans le rapport de détection — exigence : `installer-chosen-roots` › Un changement de racine est annoncé avant d'atteindre un client ; vérification : scénario 15 de `scripts/verify-m28-mcp-client-integration.ps1`, commande seule, chaque racine seule, les deux, rien ; vert sous Windows PowerShell 5.1 et sous pwsh, rouge sur le gestionnaire précédent ; scénario 17, client en ligne de commande laissé périmé : entrée intacte, journal et avertissement
- [x] 3.2 Décocher une réparation de cause `roots`, afficher les deux racines sur la page et dans le résumé — exigence : même titre ; vérification : assertion textuelle de `McpClientIntegrationArchitectureTest`, violation plantée vue en échec
- [x] 3.3 Tenir par une assertion textuelle les textes de la page des clients et du résumé, racine changée puis programme déplacé — exigence : même titre ; vérification : `McpClientIntegrationArchitectureTest` ; la page durable dit que le rendu à l'écran n'est pas prouvé
- [x] 3.4 En silencieux, décocher tout client avant d'appliquer `/MORPHEUSMCPCLIENTS`, journaliser ceux laissés à réparer, corriger le commentaire faux — exigence : `installer-chosen-roots` › Une installation silencieuse ne touche que les clients nommés ; vérification : `McpClientIntegrationArchitectureTest` lit la sélection exhaustive ; ancienne sélection replantée et vue en échec ; client non nommé puis nommé : « À constater en CI »

## 4. Environnement utilisateur

- [x] 4.1 Écrire les deux variables après le succès, garder une valeur étrangère, mémoriser ce qui est écrit — exigence : `installer-chosen-roots` › Les racines personnalisées valent aussi pour le terminal ; vérification : `McpClientIntegrationArchitectureTest` lit la comparaison et le lieu unique de l'écriture ; valeur étrangère remplacée, replantée et vue en échec ; le `.iss` compile ; les quatre cas sur la clé d'essai : « À constater en CI »
- [x] 4.2 Retirer à la désinstallation et au retour aux valeurs par défaut les seules valeurs écrites par l'installeur — exigence : même titre ; vérification : `McpClientIntegrationArchitectureTest` lit la comparaison avant chaque retrait ; retrait réel, variable intacte et variable modifiée : « À constater en CI »
- [x] 4.3 Annoncer dans le résumé la base du terminal et le déplacement des journaux et des sauvegardes — exigence : même titre ; vérification : assertion textuelle sur le `.iss`

## 5. Contrat et documentation

- [x] 5.1 Étendre `McpClientIntegrationArchitectureTest` : mémoire, paramètres, comparaison avant retrait d'une variable — vérification : assertion textuelle (cible `.iss`) ; retrait sans comparaison planté et vu en échec
- [x] 5.2 Créer `docs/developer/specifications/installer-chosen-roots.md` et sa ligne d'index — vérification : `RepositoryDocumentationCoherenceTest` vert
- [x] 5.3 Reporter la vue de séquence dans la page durable — vérification : rendu relu
- [x] 5.4 Reporter la vue d'activité dans la page durable — vérification : rendu relu
- [x] 5.5 Reporter la vue de persistance dans la page durable — vérification : rendu relu
- [x] 5.6 Reporter la vue de déploiement dans la page durable — vérification : rendu relu
- [x] 5.7 Accorder `docs/user/INSTALLATION.md`, `docs/user/MCP_CLIENTS.md`, `docs/developer/MCP.md` et `distribution/README.md` — vérification : `UserDocumentationSpeaksOfTheInstalledProductTest` et `RepositoryDocumentationCoherenceTest` verts
- [x] 5.8 Écrire dans les notes de la version qui le portera les deux ruptures : clients à nommer en silencieux, terminal sur les racines choisies — vérification : relecture

## 6. Vérification d'ensemble

- [x] 6.1 Lancer `openspec validate remember-the-chosen-roots-across-installer-updates --strict` — vérification : aucun avertissement
- [x] 6.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque scénario a sa preuve ou la mention « manuel »
- [x] 6.3 Comparer les vues dessinées au code livré — vérification : noms de clés, de paramètres et de variables égaux
- [x] 6.7 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris. Relevé du 2026-12-29, 15 h 50 à 16 h 05 UTC, sur `112a75201`, arbre propre, Windows 10, JDK 21 : la commande « tous les modules » de `docs/project/fury.md` rend `BUILD SUCCESS`, 6 310 tests, 0 échec, 0 erreur, 28 sautés. Un premier passage, à 13 h 07 UTC, s'arrête sur `ProviderPluginProcessIsolationTest.descendantSpawnedJustBeforeWorkerExitIsTerminatedWithoutHavingBeenObserved` (délai de 20 s, module `morpheus-provider-sdk` que ce change ne modifie pas) ; relancée seule, la classe passe, 8 sur 8
- [x] 6.8 Compiler le `.iss` en mode fumée et en mode production, sans lancer aucun Setup — vérification : ISCC 7.0.2 rend 0 dans les deux modes le 2026-12-29 ; `scripts/validate-m28.ps1 -SkipInstaller` est lancé par la campagne, après intégration, et son relevé n'est pas une preuve de cette tâche

## À constater en CI

La CI de la pull request lance `scripts/validate-m28.ps1` en entier sur une machine jetable (`.github/workflows/ci.yml`), avant la fusion. `scripts/verify-windows-setup-mcp-smoke.ps1` y prouve ce que ce poste ne lance pas :

- le Setup de fumée refuse de démarrer sans un de ses emplacements ; l'environnement utilisateur, l'installation, son raccourci et les configurations des cinq clients réels sont identiques avant et après ;
- mémoire : une mise à jour silencieuse garde les deux racines ; un refus de l'installeur ou du moteur laisse mémoire, variables et clients inchangés ; une racine mémorisée passe les mêmes contrôles ;
- paramètres : valeur acceptée ; valeur vide, relative, sur un lecteur absent ou sous le programme (préfixe et jonction compris) refusée, avec le paramètre dans `install.log` ;
- sources : variable de l'utilisateur, puis registre des seuls clients, sans variable écrite à cette installation ni à la suivante ; une seule variable posée par l'utilisateur, l'autre jamais écrite ;
- clients : un client à réparer non nommé est identique octet pour octet et nommé dans `install.log` ; nommé, il reçoit les racines effectives ;
- registre des clients : après la désinstallation qui laisse une entrée modifiée, il garde les racines effectives ;
- variables : écrites, gardées, retirées au retour aux valeurs par défaut et à la désinstallation ; les répertoires de données restent ; `morpheus paths` nomme la base choisie.

`CliLayoutTest` y passe aussi sous Linux. Le rendu à l'écran de l'assistant n'est prouvé ni ici ni en CI.

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
