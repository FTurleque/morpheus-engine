# Proposition : juger l'hôte de plugins dans la porte des types publics (AUD-ARC-34)

## Why

`UnreferencedPublicTypeArchitectureTest` refuse un type public qu'aucune source de production ne nomme. Sa table
`NOT_JUDGED` en dispense tout le module `morpheus-provider-sdk`, alors que ce module porte aussi l'hôte de plugins
(`com.morpheus.sdk.provider.host`), que seul MORPHEUS appelle. SEC-0173 dit de cet hôte qu'il est « jugé par le contrôle
de code mort comme tout code du produit, dont le SPI est dispensé ».

La porte voisine, `UnreferencedPublicMethodArchitectureTest`, applique déjà cette frontière (`isJudged`,
`SDK_HOST_SOURCES`). Un type mort de l'hôte passerait donc la seule porte faite pour le voir. Aucun n'est mort
aujourd'hui, selon le constat `AUD-ARC-34` (Faible) du 23/12/2026.

## What Changes

- La porte des types ne dispense du module SDK que ce qui est hors du paquet de l'hôte.
- Un test de forme prouve la frontière dans les deux sens : type hôte sans appelant refusé, type du SPI admis.
- La page durable de la capacité cesse de décrire l'écart.

Aucune classe de production, commande, route ni ligne de `contracts/public-surfaces.tsv` ne change.

## Capabilities

### New Capabilities

### Modified Capabilities
- `dead-code-refusal` : l'exigence sur les types publics ne dispense plus que le SPI du SDK, plus le SDK entier.

## Périmètre et exclusions

**Inclus :** la porte des types publics, sa preuve et sa page.

**Exclus :**
- la limite du nom simple, où deux types homonymes se couvrent (réserve d'AUD-QUA-27) ;
- la séparation du SPI et de l'hôte en deux modules (SEC-0173 la tranche).

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| La porte des types dispense tout le module SDK | existant vérifié | `UnreferencedPublicTypeArchitectureTest.NOT_JUDGED` |
| La porte des méthodes juge l'hôte | existant vérifié | `UnreferencedPublicMethodArchitectureTest.isJudged` |
| L'hôte est jugé comme tout code du produit | décision | SEC-0173 |
| Aucun type de l'hôte n'est sans appelant | constat d'audit, à rejouer | AUD-ARC-34 |

## Impact

- `morpheus-architecture-tests` : un test modifié, à justifier dans la PR (gouvernance).
- Documentation : `docs/developer/specifications/dead-code-refusal.md`.
- Dépend de `give-every-public-type-of-the-product-a-production-caller`, dont l'archivage pose l'exigence modifiée ici.

## Questions ouvertes

Aucune.
