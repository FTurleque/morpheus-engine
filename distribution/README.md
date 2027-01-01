# MORPHEUS — Distribution et release

Deux états doivent rester distincts :

```text
release publiée     1.2.6 / tag v1.2.6 / commit 7855a853f36cd765e49e6de03d8dbed32c6269dd
release précédente  1.2.5 / tag v1.2.5 / commit 109464f8ccdede3015cc767f18638d20aecc3a33
```

Les tags publiés et leurs artefacts sont historiques et immuables. Le code qui avance après `v1.2.6` ne doit pas être distribué sous cette identité : la version suivante se déclare par un bump explicite.

## Artefacts publiés 1.2.6

```text
Windows setup
  MORPHEUS-1.2.6-windows-x64-setup.exe
  MORPHEUS-1.2.6-windows-x64-setup.exe.sha256

Windows portable
  morpheus-1.2.6-windows-x64.zip
  morpheus-1.2.6-windows-x64.zip.sha256
  morpheus-1.2.6-windows-x64-release-manifest.json
  morpheus-1.2.6-windows-x64.attestation.jsonl

Linux portable
  morpheus-1.2.6-linux-x64.tar.gz
  morpheus-1.2.6-linux-x64.tar.gz.sha256
  morpheus-1.2.6-linux-x64-release-manifest.json
  morpheus-1.2.6-linux-x64.attestation.jsonl

Inventaire
  morpheus-1.2.6-sbom.cdx.json
  morpheus-1.2.6-sbom.cdx.json.sha256
```

La qualification publique de `v1.2.6` rend **PASS** sur les douze assets ([`../docs/project/validation/VALIDATION_RELEASE_1.2.6.md`](../docs/project/validation/VALIDATION_RELEASE_1.2.6.md)). Pour 1.2.0, la preuve R3 confirme la parité publiée **8/8 PASS**.

## Contenu packagé

Les distributions embarquent :

```text
CLI MORPHEUS
serveur MCP STDIO
API HTTP locale
façade remote HTTPS opt-in
services application/domain
Provider SDK + providers
store SQLite + toutes ses migrations
Jackson
runtime Java minimal, avec son bin/java (probe isolé de plugin, ADR-0173)
integration/configure-mcp-clients.ps1
integration/configure-mcp-clients-setup.ps1
integration/README.md
LICENSE                 licence du produit
THIRD-PARTY-NOTICES     attribution de chaque composant tiers embarqué, avec ses textes de licence
```

`THIRD-PARTY-NOTICES` est écrit par le packaging (`scripts/write-third-party-notices.py`) à partir des dépendances
que Maven a résolues pour le launcher dans ce build. Un composant embarqué sans déclaration dans
`distribution/third-party/components.tsv`, ou sans texte de licence, fait échouer le packaging
(`THIRD_PARTY_NOTICE_MISSING`) ; une déclaration que plus rien n'utilise aussi (`THIRD_PARTY_NOTICE_UNUSED`). Le
runtime Java garde son répertoire `legal`, et les notices nomment le JDK dont il est tiré. Python 3 est requis pour
packager.

La release publie en plus l'inventaire du commit tagué : `morpheus-<version>-sbom.cdx.json` (CycloneDX) et son
`.sha256`, produits par le build Linux et couverts par l'attestation de provenance.

Elles n’embarquent ni l’implémentation MINOS, ni l’implémentation NEXUS, ni JARVIS.

## Windows setup

Le setup est défini par :

```text
distribution/windows/MORPHEUS.iss
```

Contrat :

```text
per-user
PrivilegesRequired=lowest
%LOCALAPPDATA%\Programs\MORPHEUS
AppId stable
PATH utilisateur opt-in
cinq intégrations MCP opt-in
uninstall conservateur
état persistant conservé par défaut
```

## Signature Authenticode Windows

Un build Windows signe seulement quand son appelant le demande, par `-SigningState` (`build-portable.ps1`,
`build-installer.ps1`, `build-release.ps1`) :

```text
none     rien n'est signé ; c'est la valeur par défaut, et le build l'imprime
test     identité créée pour une exécution (répétition : validate-m20.ps1 -TestSigning), jamais approuvée
release  identité de l'éditeur déclaré, horodatée par l'autorité déclarée
```

Un build ne signe pas parce qu'une clé est présente et ne saute pas la signature parce qu'elle manque. Un build à qui
l'on demande de signer et qui ne peut pas signer un fichier attendu échoue (`WINDOWS_SIGNING_FAILED`, ou
`WINDOWS_SIGNING_TIMESTAMP_FAILED`) ; il ne produit jamais un artefact non signé à la place.

Ordre de signature :

1. `build-portable.ps1` signe chaque exécutable de l'image hors du runtime embarqué (le lanceur `morpheus.exe`) juste
   après `jpackage`, avant l'archive portable, puis relit la signature dans l'archive produite ;
2. `build-installer.ps1` construit la charge utile depuis cette image signée et le vérifie, puis le compilateur
   Inno Setup signe l'installeur et le désinstalleur (`#ifdef SignBuild` dans `MORPHEUS.iss`, `SignedUninstaller=yes`) ;
3. `build-release.ps1` écrit dans le manifeste Windows la signature lue sur chaque binaire produit.

Les binaires du runtime embarqué restent tels que le JDK les livre. L'installeur de smoke n'est jamais signé avec
l'identité de release (`WINDOWS_SIGNING_REFUSED`).

`distribution/windows/sign-windows-binary.ps1` est le seul appelant d'un outil de signature. Il reçoit un chemin de
fichier et rien d'autre ; l'état et l'identité lui arrivent par l'environnement du processus, jamais par un argument :
le compilateur journalise en entier la commande de l'outil, qui ne contient qu'un chemin de script et un fichier.

`distribution/windows/authenticode-signing.properties` déclare l'éditeur attendu (sujet exact du certificat), la
première version signée et l'autorité d'horodatage. Les trois champs sont vides tant que le certificat n'existe pas :
les releases sont alors construites non signées, le manifeste le déclare (`"status": "unsigned"`) et la qualification
le dit. À partir de la version de base déclarée, `build-release.ps1` refuse un état autre que `release`
(`WINDOWS_SIGNING_REQUIRED`). L'état `release` échoue tant que le fournisseur de signature n'est pas configuré.

## Build actif 1.2.6

Portable Windows :

```powershell
.\distribution\build-portable.ps1 -Version 1.2.6
```

Setup Windows :

```powershell
.\distribution\build-installer.ps1 -Version 1.2.6
```

Portable Linux :

```bash
bash distribution/build-portable.sh 1.2.6
```

Les builders portables/installateur utilisent `1.2.6` par défaut.

## Construire une release

Les builders de release actifs utilisent `1.2.6` par défaut mais sont fail-closed :

```powershell
.\distribution\build-release.ps1 -Version 1.2.6 -ExpectedTag v1.2.6
```

```bash
bash distribution/build-release.sh 1.2.6 v1.2.6
```

Ils refusent l'exécution si :

- le workspace Git n'est pas propre ;
- le tag attendu n'existe pas ;
- le tag ne pointe pas exactement sur HEAD.

Le workflow `.github/workflows/release.yml` ajoute la chaîne de confiance GitHub pour les tags `vX.Y.Z` :

- le SHA du tag doit être atteignable depuis `main` ;
- le build passe par `distribution/build-release.sh` ;
- l'archive Linux reçoit une attestation de provenance GitHub via OIDC avec `actions/attest` pinné par SHA ;
- le bundle d'attestation est conservé comme asset ;
- la GitHub Release est créée sans `--clobber` ;
- une release existante n'est jamais écrasée silencieusement.

Le fichier `.sha256` reste la preuve d'intégrité locale ; l'attestation GitHub ajoute la preuve d'origine liée au commit et au workflow de publication.

Par conséquent, un bump de version ne crée pas une release et ne peut pas écraser une release publiée.

## Reproduction historique 1.2.0

Pour reproduire exactement la release 1.2.0, checkout le tag immuable `v1.2.0` puis utilisez les commandes/version présentes sur ce tag. Ne tentez pas de reconstruire le HEAD `1.2.6` avec `-Version 1.2.0`.

Preuve autoritative :

```text
docs/user/release-notes/RELEASE_NOTES_1.2.0.md
docs/project/validation/VALIDATION_R3.md
```

## Gates de développement

Le gate durable M21 qualifie la baseline active :

```powershell
.\scripts\validate.cmd m21 -Version 1.2.6
```

```bash
bash ./scripts/validate-m21.sh 1.2.6
```

Ratchets :

```text
Surefire written     >= 5079
Surefire generated   >= 2417
architecture         >= 1539
aggregate line coverage    >= 92.9%
aggregate branch coverage  >= 81.4%
per-module line coverage   >= 91.4%
per-module branch coverage >= 78.3%
changed-line         >= 80%
changed-branch       >= 70%
```

Le gate D2 spécialisé peut toujours être lancé en `1.2.6` sur un périmètre ne modifiant pas `.github/workflows/**`.

Le workflow `MORPHEUS Security` exécute OWASP Dependency-Check sur `main`, avec refresh trusted quotidien et cache PR limité à 72 h. `.github/dependabot.yml` maintient les dépendances Maven/GitHub Actions via PR vers `main`.

## Runtime layout

Overrides MORPHEUS :

```text
--data-dir PATH
--config-dir PATH
--db PATH
MORPHEUS_DATA_DIR
MORPHEUS_CONFIG_DIR
MORPHEUS_LOGS_DIR
MORPHEUS_BACKUPS_DIR
MORPHEUS_DB
```

Linux respecte aussi `XDG_DATA_HOME`, `XDG_CONFIG_HOME` et `XDG_STATE_HOME`.

Paramètres du setup Windows, en plus de ceux d'Inno Setup :

```text
/MORPHEUSDATADIR="D:\donnees"       répertoire de données
/MORPHEUSCONFIGDIR="D:\config"      répertoire de configuration
/MORPHEUSMCPCLIENTS="id1,id2"       en silencieux, les seuls clients IA à configurer
```

Le setup retient les deux répertoires d'une version à l'autre et écrit `MORPHEUS_DATA_DIR` et `MORPHEUS_CONFIG_DIR` pour
l'utilisateur quand l'un d'eux n'est pas celui par défaut :
[racines retenues par l'installeur](../docs/developer/specifications/installer-chosen-roots.md).

## Documentation

- [Installation](../docs/user/INSTALLATION.md)
- [Upgrade 1.2.6](../docs/user/UPGRADE_1_2_6.md)
- [Upgrade 1.2.5](../docs/user/UPGRADE_1_2_5.md)
- [Upgrade 1.2.4](../docs/user/UPGRADE_1_2_4.md)
- [Upgrade 1.2.1](../docs/user/UPGRADE_1_2_1.md)
- [Upgrade 1.2](../docs/user/UPGRADE_1_2.md)
- [Clients MCP](../docs/user/MCP_CLIENTS.md)
- [Version produit active](../docs/developer/PRODUCT_VERSION.md)
- [Build et tests](../docs/developer/BUILD_AND_TEST.md)
- [Validation de la release 1.2.6](../docs/project/validation/VALIDATION_RELEASE_1.2.6.md)
- [Validation de la release 1.2.5](../docs/project/validation/VALIDATION_RELEASE_1.2.5.md)
- [Validation de la release 1.2.4](../docs/project/validation/VALIDATION_RELEASE_1.2.4.md)
- [Validation de la release 1.2.1](../docs/project/validation/VALIDATION_RELEASE_1.2.1.md)
- [Validation R3 / 1.2.0 publiée](../docs/project/validation/VALIDATION_R3.md)
- [Registre des risques](../docs/architecture/risks/register.md)
