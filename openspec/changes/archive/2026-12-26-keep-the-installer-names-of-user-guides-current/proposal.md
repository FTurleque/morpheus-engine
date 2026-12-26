# Proposition : tenir à jour les noms d'installeur des guides utilisateur

## Why

Le premier guide qu'ouvre un nouvel utilisateur décrit une version que personne ne peut plus installer.
`docs/user/QUICKSTART.md` s'intitule « Démarrage rapide MORPHEUS 1.0 » et nomme `MORPHEUS-1.0.0-windows-x64-setup.exe`,
`morpheus-1.0.0-windows-x64.zip` et `morpheus-1.0.0-linux-x64.tar.gz`, alors que `docs/user/INSTALLATION.md` et le README
nomment la version courante. Un fait recopié sans source lisible par un test vieillit : c'est l'objet de la capacité
`stated-fact-currency`, qui compare déjà à leur source les valeurs de cliquet, les noms de paquets et la version énoncée par
les pages de gouvernance IA. Les guides utilisateur n'y sont pas.

## What Changes

- `docs/user/QUICKSTART.md` : titre et noms d'installeur portés à la version courante.
- Le build compare à la version du POM racine tout nom d'installeur ou d'archive de distribution cité par une page active
  de `docs/user/`.
- Les guides de mise à niveau et les notes de version, relevés datés, en sont exemptés par leur nom.

## Type et parties touchées

Type : documentaire, avec un gate. Parties : Gates et preuves.

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities
- `stated-fact-currency` : ajout d'une exigence sur les noms d'installeur cités par les guides utilisateur.

## Périmètre et exclusions

**Inclus :** pages actives de `docs/user/`, le gate.

**Exclus :**
- Les mentions de version en prose (« jusqu'à 1.2.0, l'absence valait `false` ») : ce sont des faits historiques, pas des
  noms de fichier à télécharger.
- `docs/project/governance/DOCUMENTATION_STATUS.md` et `ROADMAP.md`, dont plusieurs blocs nomment encore 1.2.0 comme
  release stable : relevés à trier entre archive datée et état courant, par un changement documentaire distinct.
- Le parcours du guide (premier usage sans identifiant de projet) : il suit
  `answer-help-for-one-command-and-resolve-the-project-from-the-directory`.

## Acteurs et surfaces concernés

Nouvel utilisateur ; mainteneur à chaque montée de version.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Le guide de démarrage nomme l'installeur 1.0.0 | existant vérifié | `docs/user/QUICKSTART.md`, §1 |
| `INSTALLATION.md` nomme la version courante | existant vérifié | relevé du 25/12/2026 sur les pages de `docs/user/` |
| La version produit a une source unique | existant vérifié | `ProductMetadata` ; POM racine |
| Une page de gouvernance IA est déjà comparée au POM | exigence | `stated-fact-currency` › Une version produit courante qu'une page de gouvernance IA énonce DOIT égaler la version du POM racine |
| Les guides UPGRADE et les notes de version sont des relevés datés | exigence | `.claude/rules/documentation.md` ; `UserDocumentationSpeaksOfTheInstalledProductTest` (exemptions par nom) |

## Impact

`docs/user/QUICKSTART.md`, un test sous `morpheus-architecture-tests`, la page durable de `stated-fact-currency`. Chaque
montée de version touchera désormais toute page de `docs/user/` qui nomme un installeur : à inscrire dans la procédure de
version (`docs/developer/PRODUCT_VERSION.md`). ADR : non concerné.

## Questions ouvertes

Aucune.
