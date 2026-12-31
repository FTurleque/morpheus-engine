# Proposition : ouvrir la version 1.2.6

## Why

La 1.2.5 est publiée au niveau de schéma 29. Deux changements ajoutent une migration (V030, V031) et onze changent une réponse
publique ou un comportement de l'installeur : chacun écrit une note dans « la version qui portera le changement ».
`.claude/rules/governance.md` demande d'ouvrir cette version dès qu'une migration entre après une release.

## What Changes

- La version produit passe à 1.2.6 dans le réacteur, les validateurs, `ci.yml` et les textes que les tests de cohérence comparent.
- Le guide `docs/user/UPGRADE_1_2_6.md` est créé ; chaque changement y ajoute ses ruptures.
- Le niveau de la 1.2.5 est déclaré (`1.2.5=29`), avec la base que la CLI du tag `v1.2.5` a écrite.

## Type et parties touchées

Type : technique.
Parties : Distribution et CI ; Persistance, pour les ressources de test ; documentation utilisateur.

## Capabilities

### New Capabilities

### Modified Capabilities

Aucune : `released-schema-upgrade` et `schema-upgrade-guidance` exigent déjà ce que fait ce changement. Il pose `skip_specs: true`.

## Périmètre et exclusions

**Inclus :** le passage de version, la déclaration du niveau 29, sa base publiée, le guide de mise à niveau.

**Exclus :** toute migration ; les notes de publication `RELEASE_NOTES_1.2.6.md`, écrites à la release ; tag et release.

## Acteurs et surfaces concernés

Le contributeur ; l'utilisateur qui met à niveau depuis la 1.2.5.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| La 1.2.5 livre le niveau 29 | existant vérifié | tag `v1.2.5`, dernière migration V029 |
| Son niveau n'est pas déclaré | existant vérifié | `released-schema-levels.properties` |
| Numéro 1.2.6 | [DÉCISION] mainteneur | réponse consignée au manifeste de la campagne `AUDIT-1227` |

## Impact

- POM du réacteur, `ci.yml`, validateurs M21 et D2, trois tests qui nomment la version, pages épinglées, ressources de test du store.
- Aucun ADR : la règle existe.

## Questions ouvertes

Aucune.
