# Installer MORPHEUS 1.2.6

MORPHEUS 1.2.6 est distribué avec son propre runtime Java. **L’utilisateur final n’a besoin ni de Git, ni de Maven, ni d’un JDK.**

> 1.2.6 est en préparation. La version stable publiée est 1.2.5 : tant que 1.2.6 n'est pas publiée, les fichiers à
> télécharger portent `1.2.5` à la place de `1.2.6`.

Tous les fichiers cités ici se téléchargent sur la page de la dernière version : <https://github.com/FTurleque/morpheus-engine/releases/latest>.

## Windows — installation recommandée

Artefacts :

```text
MORPHEUS-1.2.6-windows-x64-setup.exe
MORPHEUS-1.2.6-windows-x64-setup.exe.sha256
```

Le setup est **per-user** et ne demande pas d’élévation administrative.

Installation par défaut :

```text
%LOCALAPPDATA%\Programs\MORPHEUS
```

Le setup peut ajouter MORPHEUS au `PATH` utilisateur et connecter explicitement le MCP natif à certains clients. Toutes ces options sont opt-in.

Clients MCP proposés :

```text
GitHub Copilot — JetBrains / IntelliJ
GitHub Copilot CLI
Claude Code
Claude Desktop
OpenAI Codex
```

Après installation :

```powershell
& "$env:LOCALAPPDATA\Programs\MORPHEUS\morpheus.exe" --version
& "$env:LOCALAPPDATA\Programs\MORPHEUS\morpheus.exe" --json product-info
& "$env:LOCALAPPDATA\Programs\MORPHEUS\morpheus.exe" paths
```

Version attendue : `1.2.6`.

Windows remet son environnement à un processus quand il démarre. Avec l'option « Ajouter MORPHEUS au PATH
utilisateur », la commande `morpheus` est donc reconnue dans les terminaux ouverts après l'installation ; un terminal
déjà ouvert, ou un terminal ouvert depuis une application déjà lancée (éditeur, client IA), garde l'ancien `PATH`.
Ouvrir un terminal depuis le menu Démarrer, ou fermer puis relancer l'application qui l'héberge. Pour la session
courante :

```powershell
$env:Path = [Environment]::GetEnvironmentVariable('Path','Machine') + ';' + [Environment]::GetEnvironmentVariable('Path','User')
```

Les clients IA configurés lisent leur configuration MCP au démarrage : les fermer complètement, puis les relancer.

## Données persistantes Windows

```text
Programme
%LOCALAPPDATA%\Programs\MORPHEUS

État persistant
%LOCALAPPDATA%\MORPHEUS\data
%LOCALAPPDATA%\MORPHEUS\config
%LOCALAPPDATA%\MORPHEUS\logs
%LOCALAPPDATA%\MORPHEUS\backups
```

Base SQLite par défaut :

```text
%LOCALAPPDATA%\MORPHEUS\data\morpheus.db
```

Mettre à jour ou désinstaller MORPHEUS ne supprime pas le knowledge store par défaut.

Le répertoire du programme ne peut contenir ni les données ni la configuration : chaque mise à jour le remplace. À partir de
1.2.6, le setup refuse un tel choix, dans l'assistant comme en mode silencieux, et nomme les deux répertoires.

### Choisir les répertoires de données et de configuration

L'installation **Avancée** permet de choisir ces deux répertoires. À partir de 1.2.6 :

- le setup suivant propose les mêmes répertoires, et une mise à jour silencieuse les garde ;
- les commandes `morpheus` des terminaux ouverts ensuite utilisent les répertoires choisis. Le setup écrit pour cela
  `MORPHEUS_DATA_DIR` et `MORPHEUS_CONFIG_DIR` dans les variables d'environnement de l'utilisateur. Les journaux et les
  sauvegardes vont alors dans `logs` et `backups`, sous le répertoire de données ;
- une de ces variables que vous avez posée vous-même n'est jamais remplacée. Le résumé du setup la nomme, et dit que le
  terminal n'utilise pas les répertoires choisis ;
- le setup retire les variables qu'il a écrites au retour aux répertoires par défaut et à la désinstallation, sauf si vous les
  avez modifiées.

Changer de répertoire ne déplace pas les données : l'ancienne base reste où elle est. Pour la garder, la déplacer avec tous les
fichiers voisins qui commencent par son nom, MORPHEUS fermé, avant de lancer le setup.

En installation silencieuse, deux paramètres nomment les répertoires ; un répertoire qui n'est pas nommé garde sa valeur
précédente :

```text
MORPHEUS-<version>-windows-x64-setup.exe /VERYSILENT /MORPHEUSDATADIR="D:\donnees" /MORPHEUSCONFIGDIR="D:\config"
```

Le setup échoue sans rien remplacer si une valeur est vide, n'est pas un chemin absolu, est sur un lecteur absent ou sous le
répertoire du programme. `%LOCALAPPDATA%\MORPHEUS\install.log` nomme alors le paramètre. Il dit aussi, après chaque
installation, d'où vient chaque répertoire et lesquels le terminal utilise. Donner les répertoires par défaut y ramène.

## Mise à jour Windows

**Avant de mettre à jour depuis 1.2.5, lire [UPGRADE_1_2_6.md](UPGRADE_1_2_6.md)** : une sauvegarde prise avec 1.2.5, avant l'installation, reste obligatoire.

**Avant de mettre à jour depuis 1.2.4, lire [UPGRADE_1_2_5.md](UPGRADE_1_2_5.md)** : 1.2.5 fait avancer le schéma SQLite à sa première ouverture de la base, et le seul retour possible passe par une sauvegarde prise avant.

**Avant de mettre à jour depuis 1.2.1, lire [UPGRADE_1_2_4.md](UPGRADE_1_2_4.md)** (depuis 1.2.0 ou 1.1.0, lire aussi [UPGRADE_1_2_1.md](UPGRADE_1_2_1.md)) : 1.2.4 fait avancer le schéma SQLite à sa première ouverture de la base, et le seul retour possible passe par une sauvegarde prise avant.

Lancer ensuite le setup avec le même utilisateur Windows. Le setup conserve le même AppId et remplace les fichiers programme sans supprimer `data`, `config`, `logs` ou `backups`.

### MORPHEUS est en cours d'utilisation

Un client IA garde ouvert le serveur MORPHEUS qu'il a lancé, et Windows ne remplace pas les fichiers d'un programme ouvert.
À partir de 1.2.5, le setup nomme les programmes lancés depuis MORPHEUS et celui qui les a ouverts,
puis propose :

- **Réessayer**, après avoir fermé vous-même le client IA, le terminal ou le serveur ;
- **Fermer ces programmes** : le setup ferme les seuls programmes nommés. Une réponse que MORPHEUS était en train de donner
  est interrompue. Le client IA reste ouvert ; s'il ne retrouve pas MORPHEUS, le relancer ;
- **Annuler** : rien n'est fermé, rien n'est modifié.

Une installation silencieuse (`/VERYSILENT`) ne modifie que les clients IA nommés par `/MORPHEUSMCPCLIENTS`
([MCP_CLIENTS.md](MCP_CLIENTS.md)). Elle ne ferme aucun programme : elle échoue si l'un d'eux reste ouvert. Le motif, le
fichier tenu et les programmes sont dans `%LOCALAPPDATA%\MORPHEUS\install.log`. La version précédente est conservée. Si
aucun programme n'est en cause (droits d'accès, disque plein), le setup affiche le motif donné par Windows.

Le setup 1.2.4 ne nomme pas ces programmes : fermer complètement les clients IA et les terminaux qui utilisent MORPHEUS
avant de le lancer.

### Des données MORPHEUS sont dans le répertoire du programme

À partir de 1.2.6, le setup cherche dans le répertoire du programme une base MORPHEUS ou ses fichiers voisins (`-journal`,
`-wal`, `-shm`), un fichier d'identités du serveur distant, un journal d'accès, un registre de clients, un répertoire
`provider-plugins`, ou ce que nomment un client configuré ou les variables `MORPHEUS_DATA_DIR`, `MORPHEUS_CONFIG_DIR` et
`MORPHEUS_DB`. S'il en trouve un, il refuse la mise à jour et nomme l'emplacement ; la version installée et les données
restent en place. Si une installation précédente avait été interrompue, il rétablit d'abord la version d'avant. Il refuse
aussi quand il ne peut pas lire un dossier, ou quand il y trouve un lien.

**Ne pas désinstaller à ce moment** : le désinstalleur de 1.2.5 et des versions antérieures efface tout le répertoire du
programme, ces données comprises. Pour les garder :

1. fermer les clients IA, les terminaux et les serveurs qui utilisent MORPHEUS ;
2. déplacer ce qui est nommé hors du répertoire du programme, par exemple dans `%LOCALAPPDATA%\MORPHEUS`. Une base se déplace
   **avec tous les fichiers voisins qui commencent par son nom**, comme `morpheus.db-journal` : sans eux, une écriture
   interrompue ne peut plus être annulée et la base peut être abîmée. Le plus sûr est de déplacer le répertoire entier ;
3. relancer le setup et choisir ce nouvel emplacement dans l'installation Avancée, ou garder les emplacements par défaut si
   les données y sont maintenant ;
4. corriger `MORPHEUS_DATA_DIR`, `MORPHEUS_CONFIG_DIR` ou `MORPHEUS_DB` si l'une de ces variables nomme l'ancien emplacement.

Un fichier personnel rangé dans le répertoire du programme n'est pas reconnu : une mise à jour le retire. C'est aussi le cas
d'un fichier de configuration à un nom que MORPHEUS n'impose pas, si le répertoire de configuration est celui du programme
lui-même : le déplacer avant de lancer le setup.

Si le setup dit que le registre des clients (`%LOCALAPPDATA%\MORPHEUS\mcp-client-integrations.json`) ne peut pas être lu,
le réparer ou le déplacer, puis relancer le setup. Sans ce fichier, MORPHEUS ne sait plus quels clients il a configurés : la
désinstallation laisse en place les entrées `morpheus` de ces clients, à retirer alors à la main.

## Désinstallation Windows

Utiliser **Applications installées** ou le désinstalleur du répertoire programme.

L’uninstall retire les fichiers programme et les intégrations qu’il gère encore. Pour les clients MCP :

- une entrée étrangère `morpheus` n’est jamais supprimée ;
- une entrée modifiée manuellement après installation est conservée ;
- la suppression est pilotée par le registre de propriété MORPHEUS.

L’état persistant sous `%LOCALAPPDATA%\MORPHEUS`, ou dans les répertoires choisis, est conservé par défaut. Une réinstallation
ne se souvient pas des répertoires choisis avant la désinstallation : les nommer de nouveau.

À partir de 1.2.6, le désinstalleur ne retire du répertoire du programme que ce que MORPHEUS y a installé. Un autre fichier
reste, et le répertoire avec lui. Le désinstalleur de 1.2.5 et des versions antérieures efface encore tout ce répertoire.

## Windows — archive portable

Artefacts :

```text
morpheus-1.2.6-windows-x64.zip
morpheus-1.2.6-windows-x64.zip.sha256
morpheus-1.2.6-windows-x64-release-manifest.json
```

Extraire puis lancer :

```powershell
.\morpheus\morpheus.exe --version
```

Le gestionnaire MCP est inclus sous `integration\configure-mcp-clients.ps1`.

## Linux x64

Artefacts :

```text
morpheus-1.2.6-linux-x64.tar.gz
morpheus-1.2.6-linux-x64.tar.gz.sha256
morpheus-1.2.6-linux-x64-release-manifest.json
```

Vérifier puis extraire :

```bash
sha256sum -c morpheus-1.2.6-linux-x64.tar.gz.sha256
tar -xzf morpheus-1.2.6-linux-x64.tar.gz
./morpheus/bin/morpheus --version
```

Layout par défaut :

```text
${XDG_DATA_HOME:-$HOME/.local/share}/morpheus
${XDG_CONFIG_HOME:-$HOME/.config}/morpheus
${XDG_STATE_HOME:-$HOME/.local/state}/morpheus/logs
${XDG_STATE_HOME:-$HOME/.local/state}/morpheus/backups
```

## Overrides de chemins

CLI :

```text
--data-dir PATH
--config-dir PATH
--db PATH
```

Environnement :

```text
MORPHEUS_DATA_DIR
MORPHEUS_CONFIG_DIR
MORPHEUS_LOGS_DIR
MORPHEUS_BACKUPS_DIR
MORPHEUS_DB
```

## Journal opérationnel

Par défaut MORPHEUS n'écrit aucun journal opérationnel. La variable d'environnement `MORPHEUS_OPERATIONAL_LOGS`
l'active :

```text
(absente, vide)            aucun journal
off, none                  aucun journal
json, jsonl, structured    un événement JSON par ligne, sur la sortie d'erreur
file                       un événement JSON par ligne, dans le répertoire de logs
```

Avec `file`, MORPHEUS écrit dans `morpheus-operational.jsonl`, sous le répertoire de logs que la commande
`morpheus paths` affiche et que `MORPHEUS_LOGS_DIR` déplace. Le fichier ne dépasse pas 4 Mio : au-delà, il est renommé
en `morpheus-operational.jsonl.1` et un nouveau commence ; quatre anciens fichiers sont gardés, le plus vieux est
supprimé. Le répertoire et les fichiers ne sont lisibles que par le compte qui lance MORPHEUS. Plusieurs processus
MORPHEUS du même compte peuvent écrire dans le même journal.

Si le répertoire de logs ne peut pas être créé, n'est pas réservé à ce compte ou n'accepte pas l'écriture, MORPHEUS ne
démarre pas : il affiche une ligne qui commence par `MORPHEUS error [5]: OPERATIONAL_LOG_FILE_UNUSABLE` et sort avec le
code 5. Il n'écrit jamais le journal ailleurs à la place. Désigner un autre répertoire avec `MORPHEUS_LOGS_DIR`, ou
choisir un autre mode.

Quelques messages techniques du transport MCP et de la base restent écrits sur la sortie d'erreur dans tous les
modes ; ils ne figurent pas dans le fichier.

La casse et les espaces autour de la valeur ne comptent pas. Toute autre valeur — `true`, `1`, une faute de frappe —
est refusée : MORPHEUS ne démarre pas, affiche sur la sortie d'erreur une ligne qui commence par
`MORPHEUS error [2]: OPERATIONAL_LOG_MODE_UNKNOWN` avec les valeurs acceptées, et sort avec le code 2. Une valeur
inconnue n'est jamais remplacée par « aucun journal ».

Quand le journal est actif, il contient aussi les avertissements et les erreurs des bibliothèques que MORPHEUS
embarque, sous le code `THIRD_PARTY_LOG` : une liaison avec MINOS ou NEXUS qui échoue y laisse ce que la bibliothèque
de protocole en a dit. Quand il ne l'est pas, ces bibliothèques n'écrivent rien.

## MCP natif

Le serveur local est :

```text
morpheus mcp --stdio
```

Docker n’est pas requis. Guide détaillé : [MCP_CLIENTS.md](MCP_CLIENTS.md).

## Intégrations MINOS / NEXUS

MINOS et NEXUS ne sont pas embarqués. Les adapters clients sont présents mais restent optionnels. Sans configuration, les commandes de statut retournent `DISABLED`.

Voir [INTEGRATIONS.md](INTEGRATIONS.md).

## Vérification SHA-256

Windows :

```powershell
Get-FileHash .\MORPHEUS-1.2.6-windows-x64-setup.exe -Algorithm SHA256
Get-Content .\MORPHEUS-1.2.6-windows-x64-setup.exe.sha256
```

Linux :

```bash
sha256sum -c morpheus-1.2.6-linux-x64.tar.gz.sha256
```

## Signature de l'éditeur (Windows)

L'installeur et le lanceur de MORPHEUS 1.2.6 **ne sont pas signés** par un certificat d'éditeur. Au lancement de
l'installeur, Windows le présente comme provenant d'un **éditeur inconnu**, et SmartScreen peut demander une
confirmation supplémentaire (« Informations complémentaires », puis « Exécuter quand même »). Ce n'est pas le signe d'un
fichier altéré : c'est ce que Windows affiche pour tout exécutable non signé.

Pour une release non signée, l'origine d'un fichier se vérifie **avant de le lancer**, en deux temps :

1. la somme SHA-256 (section « Vérification SHA-256 » ci-dessus) dit que le fichier téléchargé est celui qui a été
   publié ;
2. l'attestation de provenance dit que ce fichier a été construit par le workflow de release de MORPHEUS, depuis le
   commit tagué de la version. Elle se vérifie avec la [GitHub CLI](https://cli.github.com/) :

```powershell
gh attestation verify .\MORPHEUS-<version>-windows-x64-setup.exe --repo FTurleque/morpheus-engine --signer-workflow FTurleque/morpheus-engine/.github/workflows/release.yml --source-ref refs/tags/v<version>
```

La commande refuse un fichier dont le contenu n'a pas été attesté, même s'il porte le bon nom, un fichier attesté par un
autre workflow du dépôt que celui de release, et un fichier construit depuis une branche ou depuis le tag d'une autre
version. Sans `--signer-workflow` ni `--source-ref`, les deux derniers seraient acceptés. Le fichier
`morpheus-<version>-windows-x64.attestation.jsonl` publié avec la release porte la même attestation, pour une vérification
qui ne la redemande pas à GitHub (`--bundle`). La portée de cette preuve est décrite dans
[PRODUCT_INTEGRITY.md](PRODUCT_INTEGRITY.md).

Aucune signature d'éditeur n'est prévue pour les releases de MORPHEUS. Si une release venait à être signée, ses
notes de version le diraient, et les versions antérieures resteraient telles qu'elles ont été publiées. L'état d'un
fichier se lit dans l'onglet « Signatures numériques » de ses propriétés (clic droit, Propriétés), qui n'existe que pour
un fichier signé, ou avec PowerShell :

```powershell
Get-AuthenticodeSignature .\MORPHEUS-<version>-windows-x64-setup.exe | Format-List Status, SignerCertificate
```

Même signé, un installeur nouvellement publié peut encore déclencher l'avertissement de réputation de SmartScreen : la
réputation d'un éditeur s'acquiert dans la durée, quel que soit le type de certificat.

La preuve de publication des douze assets de 1.2.5 (provenance, sommes de contrôle, inventaire) est conservée dans [`../project/validation/VALIDATION_RELEASE_1.2.5.md`](../project/validation/VALIDATION_RELEASE_1.2.5.md).
