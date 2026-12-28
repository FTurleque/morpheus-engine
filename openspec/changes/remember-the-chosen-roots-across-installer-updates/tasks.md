# Tâches : retenir les racines choisies d'une version de l'installeur à l'autre

## 1. Reproduire

- [ ] 1.1 Écrire dans `scripts/verify-windows-setup-mcp-smoke.ps1` une mise à jour silencieuse, sans `/MORPHEUSMCPCLIENTS`, sur un client géré avec d'autres racines — exigence : `installer-chosen-roots` › Une installation silencieuse ne touche que les clients nommés ; vérification : rouge sous Windows sur l'installeur actuel (la configuration du client change), avec le Setup de fumée
- [ ] 1.2 Ajouter au Setup de fumée une surcharge de la clé d'environnement, compilée avec `SmokeMode` seulement — vérification : `McpClientIntegrationArchitectureTest#smokeModeLetsTheRealWizardSelectASandboxedClientWithoutTouchingProduction` étendu ; l'environnement réel de la machine est identique avant et après la fumée
- [ ] 1.3 Identifier le test qui prouve que la CLI suit `MORPHEUS_DATA_DIR` et `MORPHEUS_CONFIG_DIR`, ou l'écrire — exigence : `installer-chosen-roots` › Les racines personnalisées valent aussi pour le terminal ; vérification : test nommé dans la page durable, vert sous Windows et Linux

## 2. Mémoire et choix des racines

- [ ] 2.1 Mémoriser les racines par `RegisterPreviousData` et les relire dans `InitializeWizard` — exigence : `installer-chosen-roots` › L'installeur reprend les racines de l'installation précédente ; vérification : deux Setup de fumée successifs, racines identiques ; refus du moteur, mémoire inchangée
- [ ] 2.2 Ajouter l'action `Roots` à `configure-mcp-clients.ps1` et l'ordre des sources — exigence : même titre ; vérification : un scénario par source dans `scripts/verify-m28-mcp-client-integration.ps1` et la fumée ; source nommée dans `install.log`
- [ ] 2.3 Lire `/MORPHEUSDATADIR` et `/MORPHEUSCONFIGDIR` et refuser une valeur vide, relative ou sous le programme — exigence : `installer-chosen-roots` › Une installation silencieuse accepte des racines nommées ; vérification : fumée, code non nul et répertoire inchangé pour chaque refus, valeur acceptée appariée

## 3. Clients

- [ ] 3.1 Écrire `RepairCause`, `CurrentDataRoot` et `CurrentConfigRoot` dans le rapport de détection — exigence : `installer-chosen-roots` › Un changement de racine est annoncé avant d'atteindre un client ; vérification : scénarios commande seule, racine seule, les deux
- [ ] 3.2 Décocher une réparation de cause `roots`, afficher les deux racines sur la page et dans le résumé — exigence : même titre ; vérification : assertion textuelle de `McpClientIntegrationArchitectureTest`, violation plantée vue en échec
- [ ] 3.3 Relire à la main la page des clients et le résumé, racine changée puis programme déplacé — exigence : même titre ; vérification : manuelle, sous Windows avec le Setup de fumée, textes consignés
- [ ] 3.4 En silencieux, décocher tout client avant d'appliquer `/MORPHEUSMCPCLIENTS`, journaliser ceux laissés à réparer, corriger le commentaire faux — exigence : `installer-chosen-roots` › Une installation silencieuse ne touche que les clients nommés ; vérification : 1.1 vert, et le client nommé est réparé

## 4. Environnement utilisateur

- [ ] 4.1 Écrire les deux variables après le succès, garder une valeur étrangère, mémoriser ce qui est écrit — exigence : `installer-chosen-roots` › Les racines personnalisées valent aussi pour le terminal ; vérification : fumée sur la clé d'essai : personnalisée, Standard, valeur étrangère, racine du seul registre
- [ ] 4.2 Retirer à la désinstallation et au retour aux valeurs par défaut les seules valeurs écrites par l'installeur — exigence : même titre ; vérification : fumée avec une variable intacte et une modifiée ; répertoires de données toujours présents
- [ ] 4.3 Annoncer dans le résumé la base du terminal et le déplacement des journaux et des sauvegardes — exigence : même titre ; vérification : relecture manuelle consignée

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
- [ ] 6.4 Lancer `./mvnw clean verify` — vérification : commit, date et décomptes consignés
- [ ] 6.5 Lancer `archgate check` — vérification : verdict consigné, sur un arbre extrait en LF
- [ ] 6.6 Lancer sous Windows `scripts/validate.cmd m28` avec la version courante et `-BaseRef origin/main`, installeurs compris — vérification : relevé `validation-output/m28/validation-summary.txt` lu

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
