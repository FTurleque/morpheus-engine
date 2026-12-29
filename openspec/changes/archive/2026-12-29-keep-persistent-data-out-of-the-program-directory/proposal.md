# Proposition : garder les données persistantes hors du répertoire du programme

## Why

En mode Avancé, l'installeur Windows accepte un répertoire de données situé sous le répertoire du programme. La mise à jour
suivante met de côté tout ce qu'elle y trouve, puis supprime cette mise de côté ; la désinstallation efface le répertoire
entier. La base est alors perdue sans refus ni avertissement. Un nouvel état se resynchronise, mais les politiques, les
portefeuilles, les vues enregistrées et les audits n'existent que là (AUD-DEP-44, sévérité élevée).

## What Changes

- L'installeur refuse une racine de données ou de configuration égale au répertoire du programme ou située dessous, en
  mode interactif comme en mode silencieux.
- **BREAKING** : le moteur de mise à jour refuse, avant tout déplacement, une installation dont le répertoire porte un état
  MORPHEUS. Il nomme cet état et dit de le déplacer. La mise à jour passait et détruisait l'état.
- **BREAKING** : la désinstallation ne retire que les fichiers du programme. Ce qu'elle ne reconnaît pas reste en place, et
  le répertoire avec.

## Type et parties touchées

Type : correction. Parties : Distribution et CI ; Gates et preuves.

## Capabilities

### New Capabilities
- `installer-program-data-separation` : ce que l'installeur Windows refuse, conserve et retire quand un état persistant se
  trouve sous le répertoire du programme.

### Modified Capabilities

Aucune. `installer-held-program-recovery` traite des programmes ouverts et garde ses exigences.

## Périmètre et exclusions

**Inclus :** l'assistant (`MORPHEUS.iss`), le moteur (`update-installation.ps1`), la section de désinstallation, leurs
scénarios et les pages qui les décrivent.

**Exclus :**
- Déplacer l'état à la place de l'utilisateur : une base ouverte par un client et des clés de configuration à réécrire
  demandent son accord ; le refus dit quoi déplacer.
- Mémoriser les racines d'une version à l'autre : change `remember-the-chosen-roots-across-installer-updates`.
- L'archive portable et Linux : ils n'ont ni moteur de mise à jour ni désinstalleur.
- Les installeurs déjà publiés : leur désinstalleur garde son comportement.

## Acteurs et surfaces concernés

Utilisateur Windows de l'installeur ; déploiement silencieux. CLI, MCP, HTTP local et serveur distant : inchangés.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Aucun contrôle ne compare les racines au répertoire du programme | existant vérifié | `MORPHEUS.iss`, `GetDataRoot`, `GetConfigRoot` ; aucune fonction `NextButtonClick` |
| Le moteur met de côté toute entrée non réservée, puis supprime la mise de côté | existant vérifié | `update-installation.ps1`, `Get-LiveEntries`, `Complete-CommittedTransaction` |
| La désinstallation efface le répertoire entier | existant vérifié | `MORPHEUS.iss`, section `[UninstallDelete]` |
| La perte se produit sur un poste réel | hypothèse | établie par lecture ; la tâche 1.1 la reproduit |
| Refus, message et conservation | proposition | option recommandée du lot, à confirmer à la revue |

## Impact

`distribution/windows/`, `distribution/build-installer.ps1`, `scripts/verify-windows-transactional-upgrade.ps1`,
`scripts/verify-windows-setup-mcp-smoke.ps1`, `scripts/validate-m28.sh`,
`ProductReleaseContractTest`, `McpClientIntegrationArchitectureTest`, `docs/user/INSTALLATION.md`. Effet à partir de la
version qui le portera. ADR : aucun nouveau, GEN-0185 point 5 décide déjà que les données vivent hors du programme et que
la désinstallation ne touche qu'aux fichiers programme ; ce change le fait respecter.

Retour arrière : sans migration. Le choix coûteux à inverser est la liste des entrées du programme, que chaque version
future doit tenir à jour ; un contrôle la compare à la charge utile.

## Questions ouvertes

Aucune.
