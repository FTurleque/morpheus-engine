# Version produit MORPHEUS

La version runtime de MORPHEUS possède une source de vérité unique : `com.morpheus.application.product.ProductMetadata`.

## Baselines

```text
v1.2.0 / 3ad9ebf030b58df97482e21e272c24feae6b9d86  release publiée le 30 juillet 2026
v1.2.1 / 2a8b1ede9cdeb107244b04969726305afc672189  release publiée le 16 octobre 2026
v1.2.2 / 3d805c9ff86056beb717cbf3f84587a407eeba6e  tag posé le 24 décembre 2026, sans release
v1.2.3 / 6d76e041ab5b266264d341bfb27e0185353143d5  tag posé le 24 décembre 2026, sans release
v1.2.4 / 97e5a39abc74b4dda1bb9946c71c62d9beddd5a1  release publiée le 25 décembre 2026
v1.2.5 / 109464f8ccdede3015cc767f18638d20aecc3a33  release publiée le 26 décembre 2026
v1.2.6 / 7855a853f36cd765e49e6de03d8dbed32c6269dd  release publiée le 1er janvier 2027
```

`v1.2.2` et `v1.2.3` ne désignent aucune release : le gate M28 du workflow a refusé leur installeur Windows avant toute publication. Lancé depuis PowerShell 7, l'installeur chargeait les modules de cette édition dans Windows PowerShell. Un tag `v*` ne se déplace ni ne se supprime, donc la correction est livrée sous `1.2.4`.

Un tag publié et ses preuves de release restent historiques et ne sont ni déplacés ni réécrits : un arbre logiciel différent n'est jamais reconstruit ni promu sous une identité déjà publiée.

`1.2.6` est une release publiée par la création du tag `v1.2.6` et la qualification de ses artefacts ([`../project/validation/VALIDATION_RELEASE_1.2.6.md`](../project/validation/VALIDATION_RELEASE_1.2.6.md)). Son schéma s'arrête à la migration V031. Une version de schéma est une version de produit : une migration ajoutée après une release ouvre la version suivante. Une version se déclare par un bump explicite des POMs, jamais par un nouveau tag sur la même version.

## Résolution

`ProductMetadata.version()` applique cet ordre déterministe :

1. `Implementation-Version` du package lorsqu'il existe dans l'artefact packagé ;
2. propriété JVM `morpheus.project.version`, alimentée par Maven pendant les tests et les exécutions de build ;
3. marqueur explicite `development` lorsqu'aucune métadonnée de build n'est disponible.

Aucune surface runtime ne doit définir son propre fallback semantic-version. En particulier, un build 1.2.x ne doit jamais se présenter silencieusement comme une ancienne version telle que `0.1.0-SNAPSHOT`.

## Surfaces

Les surfaces suivantes délèguent à `ProductMetadata` :

- CLI `version` / `--version` ;
- CLI `product-info` ;
- MCP `get_product_info` ;
- HTTP `/version` ;
- HTTP health pour `apiVersion` ;
- vérification de mise à jour via `UpdateDiscoveryService`.

La distribution fournit `Implementation-Version` à partir de `${project.version}`. Le comportement IDE/tests sans manifeste reste volontairement explicite grâce à `morpheus.project.version` ou au marqueur `development`.

## Anti-drift

`ProductVersionSourceOfTruthTest` vérifie que les sources runtime actives ne réintroduisent ni `FALLBACK_VERSION` ni l'ancien fallback `0.1.0-SNAPSHOT`, et que CLI/MCP/HTTP restent raccordés à `ProductMetadata`.

`ProductReleaseContractTest` vérifie en plus que les POMs du reactor actif utilisent `1.2.6` et qu'aucun POM actif ne conserve `1.2.5`, `1.2.4`, `1.2.1` ni `1.2.0` comme version MORPHEUS.

`UpgradeGuideCoherenceTest` relie la version, le schéma et le guide : aucun guide `docs/user/UPGRADE_*.md` ne nomme une version que le reactor n'a pas ouverte, et dès que `SUPPORTED_SCHEMA_VERSION` dépasse le niveau livré par la dernière release, le reactor porte une version supérieure et le guide le plus récent est le sien. `ReleasedSchemaLevelsDeclarationTest` refuse qu'une version soit déclarée publiée au-dessus de la version du reactor, ou, quand c'est la version du reactor, à un autre niveau que celui qu'elle livre.

`UserGuideInstallerNamesTest` compare à la version du POM racine tout nom d'installeur ou d'archive de distribution cité par une page active de `docs/user/`. Chaque montée de version met donc à jour ces pages dans le même changement ; le refus nomme la page, la ligne et la version lue. Les guides `UPGRADE_*.md` et les notes `release-notes/RELEASE_NOTES_*.md`, relevés datés, gardent les noms de leur version. Le contrôle ne lit que les noms de fichier : le titre d'une page et la version qu'elle énonce en prose se relisent à la main.

Les scripts M21, D2 et les builders portables/release actifs utilisent également `1.2.6` par défaut. Les validateurs et documents de preuve historiques conservent volontairement la version réellement qualifiée à leur époque.

Toute évolution de la version produit doit modifier la version Maven canonique et les mécanismes de packaging/release associés ; elle ne doit pas ajouter de version courante codée en dur dans un adaptateur.
