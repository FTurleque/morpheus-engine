# Proposition : rejouer des réponses réelles de MINOS et de NEXUS

## Why

Les tests des passerelles MINOS et NEXUS parlent à des serveurs factices écrits dans ce dépôt (issue #419, constat INT-AUD-1 de
l'audit outillé du 2026-10-08). Le serveur factice et la passerelle sont écrits d'après la même idée de la réponse : si le vrai pair
rend autre chose, les deux restent d'accord et le test passe. La lecture aggrave le risque, car les passerelles ignorent les champs
inconnus et lisent un champ absent comme `null`. Aucune preuve de CI ne montre qu'une version réelle des pairs est encore comprise.

## What Changes

- Des réponses réelles de `tools/list` et des outils requis, prises sur une version épinglée de chaque pair, sont versionnées dans les
  ressources de test des deux modules d'intégration.
- Un test rejoue ces réponses à la vraie passerelle et compare les valeurs lues aux valeurs attendues.
- Un test refuse un enregistrement sans version, avec un chemin de poste, ou qui a perdu un champ que la passerelle lit.
- Un outil d'enregistrement, lancé à la main par le mainteneur, produit ces fichiers depuis un projet neutre.
- Aucun code de production ne change.

## Type et parties touchées

Type : gouvernance (preuve de compatibilité).
Parties : Intégrations MINOS et NEXUS ; Gates et preuves.

## Capabilities

### New Capabilities
- `mcp-peer-response-contract` : ce que les passerelles prouvent face à des réponses réelles et ce qu'un enregistrement peut contenir. La capacité
  `mcp-peer-gateway-lifecycle` exclut la lecture des charges ; aucune autre ne la porte.

### Modified Capabilities

Aucune.

## Périmètre et exclusions

**Inclus :** `minos_index_status`, `minos_find_symbols`, `list_projects`, `build_context`, `explain_context`, et `tools/list` des deux
pairs.

**Exclus :**
- le lancement des vrais pairs en CI : leurs JAR et leurs index n'y sont pas ;
- la compatibilité sur l'image construite, vérifiée par `distribution/test-minos-compatibility.ps1` et ses équivalents ;
- toute modification de MINOS ou de NEXUS ;
- le rejet par les passerelles d'un champ devenu absent en production : ce serait un autre comportement.

## Acteurs et surfaces concernés

- Mainteneur : prépare des pairs isolés, enregistre, relit et versionne.
- Contributeur et CI : rejouent, sans pair ni réseau.
- CLI, MCP et HTTP : inchangés.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Les tests actuels emploient des serveurs factices | existant vérifié | `FixtureMinosMcpServer`, `FixtureNexusMcpServer` |
| Un champ inconnu est ignoré à la lecture | existant vérifié | `MinosMcpCodeGateway`, `NexusMcpContextGateway` (`FAIL_ON_UNKNOWN_PROPERTIES` désactivé) |
| Enregistrer sur un projet neutre dédié | décision | mainteneur, 2026-10-08, consignée dans l'issue #419 |
| MINOS 1.2.0 isolé n'indexe pas sans base dédiée | existant vérifié | relevé du 2026-10-08, tâche 3.3 du change archivé `2026-10-09-strengthen-test-evidence` |
| Emplacement et format des enregistrements | proposition | design, D1 et D2 |

## Impact

- `morpheus-integration-minos` et `morpheus-integration-nexus` : sources et ressources de test seulement.
- Aucun contrat public, aucune migration, aucune dépendance de production, aucun ADR : ARCH-0181 est appliqué.
- Effet durable : adopter une nouvelle version d'un pair demande un nouvel enregistrement.
- **Prérequis hors du dépôt, à la charge de la personne qui enregistre** : un MINOS et un NEXUS, chacun avec un répertoire de données
  distinct du sien. Sans eux, le change ne peut pas être livré ; aucun fichier écrit à la main ne les remplace.

## Questions ouvertes

Aucune ne bloque la spécification. Les versions épinglées sont celles que le mainteneur installe au moment d'enregistrer ; elles
s'écrivent à côté des fichiers.
