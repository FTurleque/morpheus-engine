# Tâches : garder les données persistantes hors du répertoire du programme

## Précisions de réalisation

- `scripts/validate-m28.sh` (ligne 53) exige le jeton `Type: filesandordirs; Name: "{app}"` : le remplacer par la nouvelle liste dans le même commit.
- `NextButtonClick` n'est pas appelé en silencieux : `PrepareToInstall` porte seul le refus dans ce mode.
- Vérifier que `dirifempty` s'exécute après le retrait de `unins000.exe` ; sinon employer `[Dirs]` avec `uninsalwaysuninstall`.
- Notes de version : une mise à jour et une installation refusées là où elles passaient.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Reproduire

- [ ] 1.1 Écrire dans `scripts/verify-windows-transactional-upgrade.ps1` les scénarios d'état sous le programme : base `data\morpheus.db`, base d'un autre nom, configuration seule, mise de côté `committed` qui porte une base, répertoire illisible, fichier obsolète sans état — exigence : `installer-program-data-separation` › La mise à jour refuse de remplacer un répertoire qui porte un état MORPHEUS ; vérification : sous Windows, les scénarios d'état sont rouges sur le moteur actuel (la base a disparu), celui du fichier obsolète est vert
- [ ] 1.2 Écrire dans `scripts/verify-windows-setup-mcp-smoke.ps1` une désinstallation du Setup de fumée avec une base sous le programme — exigence : `installer-program-data-separation` › La désinstallation ne retire que les fichiers du programme ; vérification : rouge sur le Setup de fumée construit avant 3.2, vert après

## 2. Moteur

- [ ] 2.1 Écrire dans `update-installation.ps1` la recherche d'état, bornée au répertoire et sans suivre un lien, et le refus avant toute mise de côté — exigence : `installer-program-data-separation` › La mise à jour refuse de remplacer un répertoire qui porte un état MORPHEUS ; vérification : scénarios de 1.1 verts sous Windows PowerShell 5.1 ; durée de la recherche consignée
- [ ] 2.2 Contrôler la mise de côté avant chaque suppression faite par une reprise ou sans journal — exigence : même titre ; vérification : scénario `committed` vert, et balayage des arrêts brutaux existant (scénario 26) toujours vert
- [ ] 2.3 Recevoir `-DataRoot` et `-ConfigRoot` et refuser une racine sous le programme sur les chemins longs — exigence : `installer-program-data-separation` › L'installeur refuse une racine persistante placée sous le répertoire du programme ; vérification : scénarios de casse, de nom court, de racine égale et de voisin au nom proche

## 3. Installeur

- [ ] 3.1 Ajouter le contrôle à `NextButtonClick` et à `PrepareToInstall`, et passer les racines effectives au moteur — exigence : `installer-program-data-separation` › L'installeur refuse une racine persistante placée sous le répertoire du programme ; vérification : refus silencieux constaté par `scripts/verify-windows-setup-mcp-smoke.ps1`, code non nul et répertoire inchangé
- [ ] 3.2 Remplacer la ligne qui efface `{app}` par la liste des entrées du programme et `dirifempty`, et corriger son commentaire — exigence : `installer-program-data-separation` › La désinstallation ne retire que les fichiers du programme ; vérification : 1.2 vert, et le répertoire disparaît toujours quand il ne porte que le programme
- [ ] 3.3 Comparer dans `distribution/build-installer.ps1` la charge utile à cette liste, et refuser une charge utile qui contient un état — exigence : même titre ; vérification : entrée plantée dans la charge utile, construction en échec qui la nomme, puis violation retirée
- [ ] 3.4 Tenir le refus sur la page « Emplacements avancés » par une assertion textuelle — exigence : `installer-program-data-separation` › L'installeur refuse une racine persistante placée sous le répertoire du programme ; vérification : `McpClientIntegrationArchitectureTest` lit le contrôle et son texte dans le `.iss` ; la page durable dit que le rendu à l'écran n'est pas prouvé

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
- [ ] 5.8 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris
- [ ] 5.9 Construire le Setup de fumée (`distribution\build-installer.ps1 -Version <version courante> -OutputDirectory validation-output\m28\dist -SkipPortable -SmokeMode`), lancer `scripts/verify-windows-setup-mcp-smoke.ps1` dessus, puis `scripts/validate-m28.ps1 -Version <version courante> -BaseRef origin/main -SkipInstaller` — vérification : les deux verdicts et leur relevé ; l'installation MORPHEUS du poste et les configurations réelles des clients sont inchangées

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
