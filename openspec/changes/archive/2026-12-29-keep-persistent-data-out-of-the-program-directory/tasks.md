# Tâches : garder les données persistantes hors du répertoire du programme

## Précisions de réalisation

- `scripts/validate-m28.sh` (ligne 53) exige le jeton `Type: filesandordirs; Name: "{app}"` : le remplacer par la nouvelle liste dans le même commit.
- `NextButtonClick` n'est pas appelé en silencieux : `PrepareToInstall` porte seul le refus dans ce mode.
- Vérifier que `dirifempty` s'exécute après le retrait de `unins000.exe` ; sinon employer `[Dirs]` avec `uninsalwaysuninstall`.
- Notes de version : une mise à jour et une installation refusées là où elles passaient.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Reproduire

- [x] 1.1 Écrire dans `scripts/verify-windows-transactional-upgrade.ps1` les scénarios d'état sous le programme : base `data\morpheus.db`, base d'un autre nom, configuration seule, mise de côté `committed` qui porte une base, répertoire illisible, fichier obsolète sans état — exigence : `installer-program-data-separation` › La mise à jour refuse de remplacer un répertoire qui porte un état MORPHEUS ; vérification : sous Windows, les scénarios d'état sont rouges sur le moteur actuel (la base a disparu), celui du fichier obsolète est vert
- [x] 1.2 Écrire dans `scripts/verify-windows-setup-mcp-smoke.ps1` une désinstallation du Setup de fumée avec une base sous le programme — exigence : `installer-program-data-separation` › La désinstallation ne retire que les fichiers du programme ; vérification : le script s'analyse sans erreur sous Windows PowerShell 5.1 et sous pwsh ; exécution : « À constater en CI »

## 2. Moteur

- [x] 2.1 Écrire dans `update-installation.ps1` la recherche d'état, bornée au répertoire et sans suivre un lien, et le refus avant toute mise de côté — exigence : `installer-program-data-separation` › La mise à jour refuse de remplacer un répertoire qui porte un état MORPHEUS ; vérification : scénarios de 1.1 verts sous Windows PowerShell 5.1 ; durée de la recherche consignée
- [x] 2.2 Contrôler la mise de côté avant chaque suppression faite par une reprise ou sans journal — exigence : même titre ; vérification : scénario `committed` vert, et balayage des arrêts brutaux existant (scénario 26) toujours vert
- [x] 2.3 Recevoir `-DataRoot` et `-ConfigRoot` et refuser une racine sous le programme sur les chemins longs — exigence : `installer-program-data-separation` › L'installeur refuse une racine persistante placée sous le répertoire du programme ; vérification : scénarios de casse, de nom court, de racine égale et de voisin au nom proche

## 3. Installeur

- [x] 3.1 Ajouter le contrôle à `NextButtonClick` et à `PrepareToInstall`, et passer les racines effectives au moteur — exigence : `installer-program-data-separation` › L'installeur refuse une racine persistante placée sous le répertoire du programme ; vérification : `McpClientIntegrationArchitectureTest` lit les deux contrôles, le silence de la page en mode silencieux et les racines passées au moteur ; scénario 37 du moteur vert ; le `.iss` compile ; refus par le Setup : « À constater en CI »
- [x] 3.2 Remplacer la ligne qui efface `{app}` par la liste des entrées du programme et `dirifempty`, et corriger son commentaire — exigence : `installer-program-data-separation` › La désinstallation ne retire que les fichiers du programme ; vérification : `ProductReleaseContractTest` interdit l'effacement de `{app}` et lit la liste entière ; le `.iss` compile ; retrait réel : « À constater en CI »
- [x] 3.3 Comparer dans `distribution/build-installer.ps1` la charge utile à cette liste, et refuser une charge utile qui contient un état — exigence : même titre ; vérification : entrée plantée dans la charge utile, construction en échec qui la nomme, puis violation retirée
- [x] 3.4 Tenir le refus sur la page « Emplacements avancés » par une assertion textuelle — exigence : `installer-program-data-separation` › L'installeur refuse une racine persistante placée sous le répertoire du programme ; vérification : `McpClientIntegrationArchitectureTest` lit le contrôle et son texte dans le `.iss` ; la page durable dit que le rendu à l'écran n'est pas prouvé

## 4. Contrat et documentation

- [x] 4.1 Remplacer dans `ProductReleaseContractTest` l'assertion sur l'effacement de `{app}` par son interdiction et par la présence de la liste ; étendre `McpClientIntegrationArchitectureTest` au double contrôle — vérification : assertion textuelle (cibles `.iss` et `.ps1`) ; ligne `filesandordirs` sur `{app}` replantée et vue en échec ; justification de gouvernance écrite dans la PR
- [x] 4.2 Créer `docs/developer/specifications/installer-program-data-separation.md` et sa ligne d'index — vérification : `RepositoryDocumentationCoherenceTest` vert
- [x] 4.3 Reporter la vue de composants dans la page durable — vérification : rendu relu
- [x] 4.4 Reporter la vue de séquence dans la page durable — vérification : rendu relu
- [x] 4.5 Reporter la vue d'activité dans la page durable — vérification : rendu relu
- [x] 4.6 Reporter la vue de déploiement dans la page durable et accorder `docs/architecture/arc42/07-vue-deploiement.md` — vérification : rendu relu
- [x] 4.7 Dire dans `docs/user/INSTALLATION.md` ce qui est refusé, comment déplacer un état avant une mise à jour, et que le désinstalleur d'une version antérieure l'efface encore ; accorder `docs/developer/MCP.md` — vérification : `UserDocumentationSpeaksOfTheInstalledProductTest` vert

## 5. Vérification d'ensemble

- [x] 5.1 Lancer `openspec validate keep-persistent-data-out-of-the-program-directory --strict` — vérification : aucun avertissement
- [x] 5.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque scénario a sa preuve ou la mention « manuel »
- [x] 5.3 Comparer les vues dessinées au code livré — vérification : chaque nom de composant et de phase existe
- [x] 5.8 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris
  - Relevé du 2026-12-29 sur `79a58ea9f`, arbre propre, Windows, commande « tous les modules et les règles d'architecture » : `BUILD SUCCESS`, 6246 tests, 0 échec, 23 sautés, dont 1336 tests d'architecture sans saut
- [x] 5.9 Construire le Setup de fumée (`distribution\build-installer.ps1 -Version <version courante> -OutputDirectory validation-output\m28\dist -SkipPortable -SmokeMode`) dans une session PowerShell neuve, sans le lancer sur un poste où MORPHEUS est installé, puis `scripts/validate-m28.ps1 -Version <version courante> -BaseRef origin/main -SkipInstaller` — vérification : compilation réussie et charge utile conforme à la liste ; relevé du validateur ; l'installation MORPHEUS du poste est inchangée

## À constater en CI

La CI de la pull request lance `scripts/validate-m28.ps1` en entier sur une machine jetable (`.github/workflows/ci.yml`), avant la fusion. Elle prouve ce que ce poste ne lance pas :

- `scripts/verify-windows-setup-mcp-smoke.ps1`, refus silencieux par le Setup : racine de données sous le programme, racine de configuration égale au programme, première installation dont le répertoire contient les données ; code non nul, motif dans `install.log`, répertoire inchangé ou non créé.
- Même script : un répertoire voisin au nom proche est accepté.
- Même script : une base sous le programme refuse la mise à jour, la version installée répond encore, et la désinstallation laisse la base identique sans aucun autre fichier.
- `scripts/verify-windows-setup-mcp-smoke.ps1` et `scripts/verify-windows-setup-lifecycle.ps1` : le répertoire et la clé de désinstallation disparaissent quand il ne porte que le programme.

Non prouvé par la CI actuelle : une mise à jour réelle de 1.2.5 vers 1.2.6, suivie d'une désinstallation avec un état sous le programme. L'effacement de `{app}` par 1.2.5 est enregistré dans son `unins000.dat`. Le moteur met ce fichier de côté avec le reste avant qu'Inno Setup ne cherche un journal à compléter ; le nouveau `unins000.dat` est donc créé avec la seule liste de 1.2.6 et ne devrait pas reprendre l'ancien effacement.

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
