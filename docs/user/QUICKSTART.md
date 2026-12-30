# Démarrage rapide MORPHEUS 1.2.6

Ce guide conduit un utilisateur depuis l’installation jusqu’à une première interrogation de spécification, puis présente les principales surfaces de composition, lifecycle, HTTP et MCP.

## 1. Installer ou extraire MORPHEUS

La distribution embarque son runtime Java : aucun JDK, Maven ou Git n’est requis chez l’utilisateur final.

> 1.2.6 est en préparation. La version stable publiée est 1.2.5 : tant que 1.2.6 n'est pas publiée, les fichiers à
> télécharger portent `1.2.5` à la place de `1.2.6`.

Télécharger le fichier de sa plateforme sur la page de la dernière version : <https://github.com/FTurleque/morpheus-engine/releases/latest>.

### Windows — recommandé

Installer :

```text
MORPHEUS-1.2.6-windows-x64-setup.exe
```

Le setup est per-user et installe par défaut dans :

```text
%LOCALAPPDATA%\Programs\MORPHEUS
```

L’option d’ajout au `PATH` utilisateur est explicite et décochée par défaut.

Sans PATH :

```powershell
& "$env:LOCALAPPDATA\Programs\MORPHEUS\morpheus.exe" --version
```

Avec PATH :

```powershell
morpheus --version
morpheus help
```

### Windows — portable

Après extraction de `morpheus-1.2.6-windows-x64.zip` :

```powershell
.\morpheus\morpheus.exe --version
.\morpheus\morpheus.exe help
```

### Linux x64

```bash
sha256sum -c morpheus-1.2.6-linux-x64.tar.gz.sha256
tar -xzf morpheus-1.2.6-linux-x64.tar.gz
./morpheus/bin/morpheus --version
./morpheus/bin/morpheus help
```

Dans la suite, `morpheus` désigne le launcher de la plateforme.

Guide installation/upgrade/uninstall complet : [`INSTALLATION.md`](INSTALLATION.md).

## 2. Vérifier les chemins

```bash
morpheus paths
```

Sous Windows, le state PROD par défaut est séparé du programme :

```text
%LOCALAPPDATA%\MORPHEUS\data
%LOCALAPPDATA%\MORPHEUS\config
%LOCALAPPDATA%\MORPHEUS\logs
%LOCALAPPDATA%\MORPHEUS\backups
```

Base explicite pour un test :

```powershell
morpheus --db "$env:TEMP\demo-morpheus.db" paths
```

Toutes les commandes d’un même scénario doivent utiliser la même base si `--db` est précisé.

## 3. Préparer un workspace compatible

Le workspace est le dossier du projet. MORPHEUS y cherche des spécifications dans l’un des deux formats qu’il sait lire :

| Format | Ce que MORPHEUS cherche |
|---|---|
| OpenSpec | le dossier `openspec/` et son fichier `config.yaml` |
| Structured Markdown | le fichier `morpheus/specification.md` |

Si le dossier ne contient ni l’un ni l’autre, `morpheus projects add` le refuse et n’enregistre rien :

```text
MORPHEUS error [4]: NO_PROVIDER_FOUND: no packaged provider supports this workspace; packaged providers: openspec, structured-markdown
```

MORPHEUS ne déduit pas les exigences du code : un projet sans spécification écrite n’a rien à lui faire lire. Les termes de ce guide sont définis dans le [glossaire](GLOSSAIRE.md).

### Un projet d’exemple à copier

Pour essayer sans projet existant, créer un dossier vide et y placer ces quatre fichiers, enregistrés en UTF-8.

`openspec/config.yaml` :

```yaml
schema: spec-driven
```

`openspec/specs/session/spec.md`, une exigence en vigueur et son scénario :

```markdown
# session

## Purpose

Décrire l'ouverture et la fin d'une session.

## Requirements

### Requirement: Expiration d'une session inactive

Le système SHALL fermer une session restée inactive pendant 30 minutes.

#### Scenario: Session inactive

- **WHEN** aucune requête n'arrive pendant 30 minutes
- **THEN** la session est fermée
```

`openspec/changes/limiter-essais/proposal.md`, un changement proposé :

```markdown
# Proposal: Limiter les essais de connexion

## Why

Un nombre illimité d'essais laisse deviner un mot de passe.

## What Changes

- Bloquer un compte après cinq essais refusés.
```

`openspec/changes/limiter-essais/tasks.md`, la tâche de ce changement :

```markdown
## 1. Connexion

- [ ] 1.1 Compter les essais refusés
```

Après les étapes 4 et 5, `morpheus requirements find --query "session"` rend l’exigence et `morpheus changes list` rend le changement.

### Structured Markdown : le bloc `task`

Structured Markdown lit les blocs de code clôturés `morpheus <type>` de `morpheus/specification.md`. Un bloc `task` déclare **toujours** son achèvement :

````text
```morpheus task
key=TASK-001
change=CHG-001
title=Implement retention policy
completed=false
```
````

`completed` est obligatoire et vaut `true` ou `false`. Un bloc `task` qui l’omet est refusé à la lecture (`missing 'completed' in task block at line N`) et le fichier ne contribue aucun contenu : MORPHEUS ne suppose pas qu’une tâche muette est inachevée. Jusqu’à 1.2.0 l’absence valait `false` ; voir [les notes de 1.2.1](release-notes/RELEASE_NOTES_1.2.1.md).

### OpenSpec : le schéma du projet

OpenSpec lit le schéma que déclare `openspec/config.yaml` (`schema: …`). MORPHEUS lit le schéma officiel `spec-driven`, et un schéma de projet qui déclare en dériver dans sa définition, `openspec/schemas/<nom>/schema.yaml` :

```yaml
name: detailed-uml
version: 1
derives: spec-driven
```

Un tel schéma est lu exactement comme `spec-driven` : mêmes catégories, sous son propre nom ; ses artefacts supplémentaires (diagrammes, matrices) sont ignorés. Un seul niveau est suivi : le parent déclaré doit être `spec-driven` lui-même. Tout autre schéma est refusé, sans aucun contenu lu, avec le diagnostic `UNSUPPORTED_PROVIDER_SCHEMA`, dont le détail `reason` dit pourquoi : nom de schéma invalide (`invalid-schema-name`), définition absente (`schema-definition-missing`), aucun parent déclaré (`no-declared-parent`) ou parent autre que `spec-driven` (`unsupported-parent`). Le message du refus nomme le fichier `openspec/schemas/<schéma>/schema.yaml` attendu et la déclaration `derives: spec-driven` qui rend le schéma lisible ; `morpheus sync` le fait suivre d’une ligne `diagnostic=` qui montre le motif, le schéma lu et le schéma supporté (membre `diagnostics` avec `--json`), l’API HTTP relaie le message seul. Une définition qui n’est pas un fichier ordinaire lisible, un lien symbolique par exemple, rend le workspace invalide (`INVALID_SOURCE`).

```mermaid
flowchart LR
    W[Workspace] --> D[Découverte provider]
    D --> R[Projet enregistré]
    R --> S[Synchronisation]
    S --> A[Snapshot ACTIVE]
    A --> Q[Requêtes]
```

## 4. Enregistrer le projet

```bash
morpheus projects add --workspace /path/to/project
morpheus projects list
```

La sortie donne le `projectId` et nomme le provider retenu pour ce répertoire (`provider=`) : le projet se
publie par lui. L’enregistrement ne publie encore aucun contenu : c’est le rôle de la synchronisation.

## 5. Synchroniser et publier

Se placer dans le dossier du projet, ou dans l’un de ses sous-dossiers :

```bash
cd /path/to/project
morpheus sync
morpheus sync-status
```

Le projet est celui dont la racine contient le dossier courant. Depuis un autre dossier, ou si plusieurs projets enregistrés
contiennent celui-ci, le nommer par `--project <projectId>`.

Révision source optionnelle :

```bash
morpheus sync --revision <revision>
```

La révision est enregistrée avec le snapshot publié. Si aucune source n’a changé, rien n’est publié ; quand le snapshot
`ACTIVE` porte une autre révision, le reçu nomme dans `unattachedRevision` celle qui était demandée. Ajouter `--force` pour publier quand même.

Un snapshot candidat ne remplace l’`ACTIVE` qu’après validation réussie. Si le candidat échoue, l’ancien `ACTIVE` reste publié.

## 6. Composer plusieurs providers

```bash
morpheus composition sync --project <projectId>   # publie : le projet est toujours nommé
morpheus --json composition status
morpheus --json composition conflicts
```

Un projet composé se rafraîchit par `composition sync` : `sync` refuse de le remplacer ([CLI.md, § 6](CLI.md#6-synchronisation-publiée)).

La composition conserve ownership, identité provider-scoped, precedence, provenance, candidats non sélectionnés et conflits explicites.

```text
provider identifier != DomainIdentity
source path != identity
precedence != provenance erasure
conflict != silent last-write-wins
```

## 7. Faire les premières requêtes

Requirements :

```bash
morpheus requirements find --query "session"
```

Changements :

```bash
morpheus changes list
morpheus changes get --change <changeId>
```

Artefacts :

```bash
morpheus constraints list --change <changeId>
morpheus acceptance-criteria list --change <changeId>
morpheus decisions list --change <changeId>
morpheus tasks list --change <changeId>
```

## 8. Traçabilité, analyse et qualité

```bash
morpheus trace-requirement --requirement <requirementId> --depth 2
morpheus change-context --change <changeId> --depth 2
morpheus analyze-change --change <changeId> --depth 2
morpheus quality
```

L’analyse ne promeut ni n’active le contenu proposé.

## 9. Évaluer puis appliquer explicitement un lifecycle

Évaluation read-only :

```bash
morpheus --json change-orchestration transition-check \
  --project <projectId> \
  --change <changeId> \
  --from DRAFT \
  --to PROPOSED
```

Application contrôlée :

```bash
morpheus --json lifecycle apply \
  --project <projectId> \
  --change <changeId> \
  --expected-revision 0 \
  --to PROPOSED \
  --idempotency-key demo-change-1 \
  --actor user \
  --confirm
```

```text
READ_CHANGES != WRITE_CHANGE
ALLOWED != applied
```

## 10. Mode JSON

```bash
morpheus --json requirements find --query "session"
```

Pour automatiser : lire le code de sortie, parser le JSON de `stdout`, utiliser `stderr` pour le diagnostic humain.

| Code | Sens |
|---:|---|
| 0 | succès |
| 2 | usage/argument invalide |
| 3 | ressource absente |
| 4 | état incompatible |
| 5 | erreur I/O classifiée |
| 10 | erreur interne inattendue |

## 11. Démarrer l’API HTTP

```bash
morpheus api --host 127.0.0.1 --port 8765
```

Deux routes répondent sans autre condition et disent si le serveur est vivant et prêt :

```bash
curl http://127.0.0.1:8765/api/v1/health
curl http://127.0.0.1:8765/api/v1/readiness
```

Toutes les autres exigent la capacité que le serveur écrit à son démarrage dans le fichier `local-api-capability` du répertoire de données (`data=` dans la sortie de `morpheus paths`). Sans elle, la réponse est `401 LOCAL_CAPABILITY_REQUIRED`. Sous Windows, avec le répertoire par défaut :

```powershell
$capability = (Get-Content -Raw "$env:LOCALAPPDATA\MORPHEUS\data\local-api-capability").Trim()
Invoke-RestMethod -Headers @{ 'X-Morpheus-Local-Capability' = $capability } http://127.0.0.1:8765/api/v1/version
```

Sous Linux :

```bash
CAPABILITY="$(cat "${XDG_DATA_HOME:-$HOME/.local/share}/morpheus/local-api-capability")"
curl -H "X-Morpheus-Local-Capability: $CAPABILITY" http://127.0.0.1:8765/api/v1/version
```

Détail : [« Qui peut appeler l'API locale »](CLI.md#qui-peut-appeler-lapi-locale).

## 12. Vérifier les intégrations optionnelles

Sans configuration externe :

```bash
morpheus --json minos-status
morpheus --json nexus-status
```

Les deux doivent rester `DISABLED`. Les adapters sont présents, mais MINOS et NEXUS ne sont ni embarqués ni requis par MORPHEUS.
