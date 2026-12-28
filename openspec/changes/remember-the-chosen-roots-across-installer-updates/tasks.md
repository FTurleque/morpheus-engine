# Tâches : retenir les racines choisies d'une version de l'installeur à l'autre

## Précisions de réalisation

- Les surcharges de fumée couvrent la clé d'environnement et les racines par défaut ; ne pas employer `MORPHEUS_SMOKE_DATA_ROOT` pour les racines retenues, il masquerait la mémoire.
- Vérifier que `RegisterPreviousData` s'exécute avant `ssPostInstall` et que `GetPreviousData` répond dans le désinstalleur.
- Le test de 1.3 n'existe pas : l'écrire.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Reproduire

- [ ] 1.1 Écrire dans `scripts/verify-windows-setup-mcp-smoke.ps1` une mise à jour silencieuse, sans `/MORPHEUSMCPCLIENTS`, sur un client géré avec d'autres racines — exigence : `installer-chosen-roots` › Une installation silencieuse ne touche que les clients nommés ; vérification : rouge sous Windows sur l'installeur actuel (la configuration du client change), avec le Setup de fumée
- [ ] 1.2 Ajouter au Setup de fumée une surcharge de la clé d'environnement et une des racines par défaut, compilées avec `SmokeMode` seulement — vérification : `McpClientIntegrationArchitectureTest#smokeModeLetsTheRealWizardSelectASandboxedClientWithoutTouchingProduction` étendu ; l'environnement réel de la machine est identique avant et après la fumée
- [ ] 1.3 Identifier le test qui prouve que la CLI suit `MORPHEUS_DATA_DIR` et `MORPHEUS_CONFIG_DIR`, ou l'écrire — exigence : `installer-chosen-roots` › Les racines personnalisées valent aussi pour le terminal ; vérification : test nommé dans la page durable, vert sous Windows et Linux

## 2. Mémoire et choix des racines

- [ ] 2.1 Mémoriser les racines par `RegisterPreviousData` et les relire dans `InitializeWizard` — exigence : `installer-chosen-roots` › L'installeur reprend les racines de l'installation précédente ; vérification : deux Setup de fumée successifs, racines identiques ; refus du moteur, mémoire inchangée
- [ ] 2.2 Ajouter l'action `Roots` à `configure-mcp-clients.ps1` et l'ordre des sources — exigence : même titre ; vérification : un scénario par source dans `scripts/verify-m28-mcp-client-integration.ps1` et la fumée ; source nommée dans `install.log`
- [ ] 2.3 Lire `/MORPHEUSDATADIR` et `/MORPHEUSCONFIGDIR` et refuser une valeur vide, relative ou sous le programme — exigence : `installer-chosen-roots` › Une installation silencieuse accepte des racines nommées ; vérification : fumée, code non nul et répertoire inchangé pour chaque refus, valeur acceptée appariée

## 3. Clients

- [ ] 3.1 Écrire `RepairCause`, `CurrentDataRoot` et `CurrentConfigRoot` dans le rapport de détection — exigence : `installer-chosen-roots` › Un changement de racine est annoncé avant d'atteindre un client ; vérification : scénarios commande seule, racine seule, les deux
- [ ] 3.2 Décocher une réparation de cause `roots`, afficher les deux racines sur la page et dans le résumé — exigence : même titre ; vérification : assertion textuelle de `McpClientIntegrationArchitectureTest`, violation plantée vue en échec
- [ ] 3.3 Tenir par une assertion textuelle les textes de la page des clients et du résumé, racine changée puis programme déplacé — exigence : même titre ; vérification : `McpClientIntegrationArchitectureTest` ; la page durable dit que le rendu à l'écran n'est pas prouvé
- [ ] 3.4 En silencieux, décocher tout client avant d'appliquer `/MORPHEUSMCPCLIENTS`, journaliser ceux laissés à réparer, corriger le commentaire faux — exigence : `installer-chosen-roots` › Une installation silencieuse ne touche que les clients nommés ; vérification : 1.1 vert, et le client nommé est réparé

## 4. Environnement utilisateur

- [ ] 4.1 Écrire les deux variables après le succès, garder une valeur étrangère, mémoriser ce qui est écrit — exigence : `installer-chosen-roots` › Les racines personnalisées valent aussi pour le terminal ; vérification : fumée sur la clé d'essai : personnalisée, Standard, valeur étrangère, racine du seul registre
- [ ] 4.2 Retirer à la désinstallation et au retour aux valeurs par défaut les seules valeurs écrites par l'installeur — exigence : même titre ; vérification : fumée avec une variable intacte et une modifiée ; répertoires de données toujours présents
- [ ] 4.3 Annoncer dans le résumé la base du terminal et le déplacement des journaux et des sauvegardes — exigence : même titre ; vérification : assertion textuelle sur le `.iss`

## 5. Contrat et documentation

- [ ] 5.1 Étendre `McpClientIntegrationArchitectureTest` : mémoire, paramètres, comparaison avant retrait d'une variable — vérification : assertion textuelle (cible `.iss`) ; retrait sans comparaison planté et vu en échec
- [ ] 5.2 Créer `docs/developer/specifications/installer-chosen-roots.md` et sa ligne d'index — vérification : `RepositoryDocumentationCoherenceTest` vert
- [ ] 5.3 Reporter la vue de séquence dans la page durable — vérification : rendu relu
- [ ] 5.4 Reporter la vue d'activité dans la page durable — vérification : rendu relu
- [ ] 5.5 Reporter la vue de persistance dans la page durable — vérification : rendu relu
- [ ] 5.6 Reporter la vue de déploiement dans la page durable — vérification : rendu relu
- [ ] 5.7 Accorder `docs/user/INSTALLATION.md`, `docs/user/MCP_CLIENTS.md`, `docs/developer/MCP.md` et `distribution/README.md` — vérification : `UserDocumentationSpeaksOfTheInstalledProductTest` et `RepositoryDocumentationCoherenceTest` verts
- [ ] 5.8 Écrire dans les notes de la version qui le portera les deux ruptures : clients à nommer en silencieux, terminal sur les racines choisies — vérification : relecture

## 6. Vérification d'ensemble

- [ ] 6.1 Lancer `openspec validate remember-the-chosen-roots-across-installer-updates --strict` — vérification : aucun avertissement
- [ ] 6.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque scénario a sa preuve ou la mention « manuel »
- [ ] 6.3 Comparer les vues dessinées au code livré — vérification : noms de clés, de paramètres et de variables égaux
- [ ] 6.7 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris
- [ ] 6.8 Construire le Setup de fumée (`distribution\build-installer.ps1 -Version <version courante> -OutputDirectory validation-output\m28\dist -SkipPortable -SmokeMode`), lancer `scripts/verify-windows-setup-mcp-smoke.ps1` dessus, puis `scripts/validate-m28.ps1 -Version <version courante> -BaseRef origin/main -SkipInstaller` — vérification : les deux verdicts et leur relevé ; l'installation MORPHEUS du poste et les configurations réelles des clients sont inchangées

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
