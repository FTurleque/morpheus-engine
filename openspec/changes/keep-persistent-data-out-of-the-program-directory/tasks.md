# Tâches : garder les données persistantes hors du répertoire du programme

## 1. Reproduire

- [ ] 1.1 Écrire dans `scripts/verify-windows-transactional-upgrade.ps1` les scénarios d'état sous le programme : base `data\morpheus.db`, base d'un autre nom, configuration seule, mise de côté `committed` qui porte une base, répertoire illisible, fichier obsolète sans état — exigence : `installer-program-data-separation` › La mise à jour refuse de remplacer un répertoire qui porte un état MORPHEUS ; vérification : sous Windows, les scénarios d'état sont rouges sur le moteur actuel (la base a disparu), celui du fichier obsolète est vert
- [ ] 1.2 Écrire dans `scripts/verify-windows-setup-lifecycle.ps1` une désinstallation avec une base sous le programme — exigence : `installer-program-data-separation` › La désinstallation ne retire que les fichiers du programme ; vérification : rouge sur l'installeur actuel, sur un runner ou une machine sans MORPHEUS installé

## 2. Moteur

- [ ] 2.1 Écrire dans `update-installation.ps1` la recherche d'état, bornée au répertoire et sans suivre un lien, et le refus avant toute mise de côté — exigence : `installer-program-data-separation` › La mise à jour refuse de remplacer un répertoire qui porte un état MORPHEUS ; vérification : scénarios de 1.1 verts sous Windows PowerShell 5.1 ; durée de la recherche consignée
- [ ] 2.2 Contrôler la mise de côté avant chaque suppression faite par une reprise ou sans journal — exigence : même titre ; vérification : scénario `committed` vert, et balayage des arrêts brutaux existant (scénario 26) toujours vert
- [ ] 2.3 Recevoir `-DataRoot` et `-ConfigRoot` et refuser une racine sous le programme sur les chemins longs — exigence : `installer-program-data-separation` › L'installeur refuse une racine persistante placée sous le répertoire du programme ; vérification : scénarios de casse, de nom court, de racine égale et de voisin au nom proche

## 3. Installeur

- [ ] 3.1 Ajouter le contrôle à `NextButtonClick` et à `PrepareToInstall`, et passer les racines effectives au moteur — exigence : `installer-program-data-separation` › L'installeur refuse une racine persistante placée sous le répertoire du programme ; vérification : refus silencieux constaté par `scripts/verify-windows-setup-mcp-smoke.ps1`, code non nul et répertoire inchangé
- [ ] 3.2 Remplacer la ligne qui efface `{app}` par la liste des entrées du programme et `dirifempty`, et corriger son commentaire — exigence : `installer-program-data-separation` › La désinstallation ne retire que les fichiers du programme ; vérification : 1.2 vert, et le répertoire disparaît toujours quand il ne porte que le programme
- [ ] 3.3 Comparer dans `distribution/build-installer.ps1` la charge utile à cette liste, et refuser une charge utile qui contient un état — exigence : même titre ; vérification : entrée plantée dans la charge utile, construction en échec qui la nomme, puis violation retirée
- [ ] 3.4 Relire à la main le refus sur la page « Emplacements avancés » — exigence : `installer-program-data-separation` › L'installeur refuse une racine persistante placée sous le répertoire du programme ; vérification : manuelle, sous Windows avec le Setup de fumée, texte du refus consigné

## 4. Contrat et documentation

- [ ] 4.1 Remplacer dans `ProductReleaseContractTest` l'assertion sur l'effacement de `{app}` par son interdiction et par la présence de la liste ; étendre `McpClientIntegrationArchitectureTest` au double contrôle — vérification : assertion textuelle (cibles `.iss` et `.ps1`) ; ligne `filesandordirs` sur `{app}` replantée et vue en échec ; justification de gouvernance écrite dans la PR
- [ ] 4.2 Créer `docs/developer/specifications/installer-program-data-separation.md` et sa ligne d'index — vérification : `RepositoryDocumentationCoherenceTest` vert
- [ ] 4.3 Reporter la vue de composants dans la page durable — vérification : rendu relu
- [ ] 4.4 Reporter la vue de séquence dans la page durable — vérification : rendu relu
- [ ] 4.5 Reporter la vue d'activité dans la page durable — vérification : rendu relu
- [ ] 4.6 Reporter la vue de déploiement dans la page durable et accorder `docs/architecture/arc42/07-vue-deploiement.md` — vérification : rendu relu
- [ ] 4.7 Dire dans `docs/user/INSTALLATION.md` ce qui est refusé, comment déplacer un état avant une mise à jour, et que le désinstalleur d'une version antérieure l'efface encore ; accorder `docs/developer/MCP.md` — vérification : `UserDocumentationSpeaksOfTheInstalledProductTest` vert

## 5. Vérification d'ensemble

- [ ] 5.1 Lancer `openspec validate keep-persistent-data-out-of-the-program-directory --strict` — vérification : aucun avertissement
- [ ] 5.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque scénario a sa preuve ou la mention « manuel »
- [ ] 5.3 Comparer les vues dessinées au code livré — vérification : chaque nom de composant et de phase existe
- [ ] 5.4 Lancer `./mvnw clean verify` — vérification : commit, date et décomptes consignés
- [ ] 5.5 Lancer `archgate check` — vérification : verdict consigné, sur un arbre extrait en LF
- [ ] 5.6 Lancer sous Windows `scripts/validate.cmd m28` avec la version courante et `-BaseRef origin/main`, installeurs compris — vérification : relevé `validation-output/m28/validation-summary.txt` lu
- [ ] 5.7 Lancer sous Windows `scripts/validate.cmd m20` avec la version courante — vérification : relevé lu, le contrôle du script sur `UninstallDelete` compris

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
