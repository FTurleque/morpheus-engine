# Conception : créer le fichier de capacité locale privé dès sa création

## Contexte

- [EXISTANT VÉRIFIÉ] `LocalApiCapabilityFile.publish` enchaîne `hardenDirectory(parent)`, `Files.deleteIfExists`,
  `Files.createFile`, `hardenFile`, `requireWriteProtectedFile`, puis `Files.writeString`.
- [EXISTANT VÉRIFIÉ] `MorpheusLocalApiCapabilityIntegrationTest#theCapabilityFileIsPrivateAndRenewedAtEveryStart` lit
  l'état final du fichier : il passe malgré le défaut.
- [EXISTANT VÉRIFIÉ] `LocalWritePermissionHardener` possède déjà les droits propriétaire POSIX et ACL, et un point
  d'observation de création pour les répertoires (`DirectoryCreationObserver`), interne au paquet.
- Motivation : voir proposal.md, section Why.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `local-api-trust-boundary` | The capability file is never open to another account, not even while it is created | D1, D2, Traitements |

## Composants et frontières

- `com.morpheus.application.files.LocalWritePermissionHardener` crée le fichier privé. La classe est déjà nommée pour
  l'accès fichier dans `ApplicationTechnologyBoundaryArchitectureTest` : aucune liste ne s'allonge.
- `com.morpheus.api.local.LocalApiCapabilityFile` lui demande cette création et ne crée plus rien elle-même. Elle garde
  l'écriture et le retrait, donc sa place dans `ApiTechnologyBoundaryArchitectureTest`.

## Traitements et interactions

Question : à quel moment un autre compte peut-il ouvrir le fichier, aujourd'hui et dans la cible ?

```mermaid
sequenceDiagram
    participant S as LocalApiCapabilityFile
    participant F as Fichier local-api-capability
    participant A as Autre compte
    rect rgb(255, 235, 235)
        Note over S,A: Existant
        S->>F: création avec les droits de l'umask
        A->>F: ouverture acceptée, descripteur gardé
        S->>F: restriction au propriétaire
        S->>F: écriture du jeton
        A->>F: lecture du jeton par le descripteur
    end
    rect rgb(235, 255, 235)
        Note over S,A: Cible
        alt création privée possible
            S->>F: création avec les droits définitifs
            A--xF: ouverture refusée
            S->>F: vérification, puis écriture du jeton
        else création privée impossible
            S--xS: refus de démarrer, aucun fichier laissé
        end
    end
```

La cible supprime l'intervalle : aucun état du fichier n'admet l'ouverture par un autre compte.

## Sécurité et isolation

Le modèle de menace reste celui de SEC-0171 et de SEC-0105 : les autres comptes de l'hôte. Le compte de l'opérateur et
un administrateur en restent exclus.

## Gestion des erreurs et reprise

Le refus existant (`LocalApiCapabilityFile.REFUSAL`) couvre l'échec de création. Aucun repli vers une création
ordinaire suivie d'une restriction.

## Compatibilité, migration et retour arrière

Aucune donnée persistée ne change et le fichier est remplacé à chaque démarrage. Un retour arrière rouvre la fenêtre.

Domaine, états, contrats d'interface, persistance, transactions, observabilité et performance : sans objet, seule la
création d'un fichier local change.

## Décisions

### D1 : donner les droits à la création, depuis `LocalWritePermissionHardener`
- **Nature** : [DÉCISION]
- **Exigences servies** : `local-api-trust-boundary` › The capability file is never open to another account, not even while it is created
- **Choix** : une méthode du hardener crée le fichier en passant les droits à `Files.createFile` : `rw-------` sous
  POSIX, une ACL réservée au compte d'exécution sous Windows. `hardenFile` et `requireWriteProtectedFile` restent
  appelées ensuite. Les droits obtenus sont relus juste après la création, et des droits plus larges sont un refus : un
  système de fichiers peut accepter des droits sans les appliquer. Un compte d'exécution impossible à résoudre sous Windows est un refus.
- **Alternatives écartées** : un fichier temporaire privé puis un déplacement atomique, plus long pour la même
  garantie, le fichier étant créé vide et sans lecteur attendu ; une copie des droits dans `morpheus-api`, qui
  dupliquerait ce que le hardener possède déjà.
- **Compromis** : une méthode publique de plus dans `morpheus-application` ; sous Windows, un compte d'exécution que
  le système ne résout pas fait refuser le démarrage, même quand le propriétaire du fichier serait de confiance.
- **ADR** : SEC-0171

### D2 : ne pas refuser un répertoire de données lisible par d'autres
- **Nature** : [DÉCISION]
- **Exigences servies** : la même
- **Choix** : le contrôle du répertoire reste limité à l'écriture.
- **Alternatives écartées** : refuser ou durcir le répertoire, comme l'audit le suggère en complément. Un fichier créé
  privé ne s'ouvre pas, que son répertoire soit traversable ou non ; le refus casserait des installations valides.
- **Compromis** : un autre compte peut encore constater que le fichier existe, pas le lire.
- **ADR** : SEC-0171

### D3 : clarifier SEC-0171 au lieu de la remplacer
- **Nature** : [DÉCISION] du mainteneur, 22/12/2026
- **Exigences servies** : la même
- **Choix** : le point 3 de sa section `Decision` décrit la création privée. La décision, un fichier que seul le
  propriétaire lit, ne change pas.
- **Alternatives écartées** : un ADR de remplacement, pour une décision identique ; un texte laissé tel quel, que le
  code contredirait.
- **ADR** : SEC-0171

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| La page durable dit l'ADR « proposée » et le changement d'origine « non archivé » | `docs/developer/specifications/local-api-trust-boundary.md` | SEC-0171 acceptée, changement archivé le 15/12/2026 | corrigé par la tâche 3.2 |
| Le compte d'exécution est résolu par son nom sans domaine : un processus élevé d'un compte de domaine peut désigner un compte local de même nom (déduit du code, non reproduit) | `LocalWritePermissionHardener.resolveCurrentRuntimePrincipal` | exigence ajoutée | hors de ce changement : la résolution sert aussi à la confiance envers le propriétaire de la base |
| Deux serveurs qui partagent un répertoire de données : l'arrêt du premier retire le fichier du second | `LocalApiCapabilityFile.retire` | SEC-0171, point 3 | hors de ce changement, disponibilité seulement |
| La Javadoc dit que le jeton n'est jamais écrit dans un fichier lisible par un autre compte | `LocalApiCapabilityFile` | fenêtre de création | réécrite par la tâche 2.2 |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| The capability file is never open… | Un répertoire de données existant que les autres comptes peuvent traverser | `LocalWritePermissionHardenerTest`, droits lus par un observateur appelé juste après la création | existant, POSIX seulement |
| The capability file is never open… | Un répertoire de données Windows dont les droits hérités ouvrent la lecture | même classe, ACL lue au même point | existant, Windows seulement |
| The capability file is never open… | Le fichier ne peut pas être créé privé | `LocalWritePermissionHardenerTest#refusesAPrivateFileThatComesOutReadableByOtherAccounts`, `MorpheusLocalApiCapabilityIntegrationTest#aServerRefusedForItsDataDirectoryLeavesNoCapabilityFileBehind` | existant, POSIX seulement |
| toutes | la création passe par le hardener | règle de `LocalApiTrustBoundaryArchitectureTest` | existant |

Chaque test de droits ne s'exécute que sur son système : la preuve complète demande la CI Linux **et** Windows.

## Documentation durable et diagrammes à mettre à jour

SEC-0171 (point 3), `SECURITY.md` (« Local API »), `docs/developer/specifications/local-api-trust-boundary.md`.

## Questions ouvertes

Aucune.
