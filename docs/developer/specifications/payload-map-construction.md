# Construction des cartes de réponse (`payload-map-construction`)

Spec de référence : [`openspec/specs/payload-map-construction/spec.md`](../../../openspec/specs/payload-map-construction/spec.md)
· Relevé du 2026-11-03 sur `ef006fb7`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Comment le produit construit une carte à clés textuelles à partir de clés et de valeurs alternées, ce que répond une
construction mal formée, et ce qui refuse un second constructeur.

- **Acteurs** : développeur d'un adaptateur HTTP ou MCP ; client qui lit une réponse publique.
- **Inclus** : `PayloadMap` (`com.morpheus.application.foundation`), ses deux fabriques, ses refus, l'interdit d'un
  second constructeur.
- **Exclus** : la forme des types partagés du domaine (`PublicPayloads`, voir
  [`public-payload-convergence`](public-payload-convergence.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A malformed payload map construction SHALL be refused by name | nombre impair, clé non textuelle, clé répétée : refus nommé | `[EXIGENCE]` |
| R2 | The caller SHALL state whether an absent value is admitted | l'appel dit s'il admet une valeur absente (écrite `null`) ou la refuse | `[EXIGENCE]` |
| R3 | A built payload map SHALL be unmodifiable and keep the order given | carte non modifiable, ordre d'insertion | `[EXIGENCE]` |
| R4 | The public answers SHALL NOT change | aucune réponse HTTP ni MCP ne change pour une construction bien formée | `[EXIGENCE]` — libellé de migration |
| R5 | A second payload map builder SHALL be refused | le build refuse toute autre méthode qui fait d'un tableau d'arguments une carte | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` (`morpheus-application/src/main/java/com/morpheus/application/foundation/PayloadMap.java`) :

| Fabrique | Valeur absente | Refus (tous `IllegalArgumentException`) |
|---|---|---|
| `PayloadMap.of(Object...)` | refusée : `payload map value of key K must be present` | `payload map entries must be key/value pairs; received N arguments` ; `payload map key at position I must be a String; received <type ou null>` ; `payload map key given twice: K` |
| `PayloadMap.admittingAbsentValues(Object...)` | gardée sous sa clé | mêmes refus, sauf la valeur absente |

`I` est l'indice de l'argument (à partir de 0) : la clé de la deuxième paire est à la position 2. La carte rendue est
une copie non modifiable d'une `LinkedHashMap` ; elle ne suit pas le tableau d'origine.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Activité | flowchart (activité, adaptation UML) | Dans quel ordre une construction est-elle vérifiée ? | Socle applicatif | R1, R2, R3 | [ci-dessous](#dans-quel-ordre-une-construction-est-elle-vérifiée-) |
| Paquets | flowchart (paquets, adaptation UML) | Qui construit une carte, et de quoi dépend le constructeur ? | Socle applicatif, API HTTP locale et distante, Serveur MCP | R4, R5 | [ci-dessous](#qui-construit-une-carte-et-de-quoi-dépend-le-constructeur-) |

Non applicables : composants (la vue des paquets montre les appelants) ; séquence (deux méthodes statiques, un seul appel : l'activité
suffit) ; classes (une classe utilitaire sans état) ; états et persistance (rien n'est gardé) ; cas d'utilisation, déploiement et contexte (aucun acteur ni
nœud nouveau).

### Dans quel ordre une construction est-elle vérifiée ?

Type : activité (organigramme, adaptation UML) · Existant vérifié (`PayloadMap`) · Exigences R1, R2, R3.

```mermaid
flowchart TD
    A["arguments alternés"] --> B{"nombre pair ?"}
    B -- non --> X1["refus : entries must be key/value pairs"]
    B -- oui --> C["pour chaque paire, dans l'ordre"]
    C --> D{"clé de type String ?"}
    D -- non --> X2["refus : key at position I must be a String"]
    D -- oui --> E{"valeur absente ?"}
    E -- "oui, fabrique of" --> X3["refus : value of key K must be present"]
    E -- "oui, admittingAbsentValues" --> F
    E -- non --> F{"clé déjà vue ?"}
    F -- oui --> X4["refus : key given twice"]
    F -- non --> G["ajout à la LinkedHashMap"]
    G --> H["copie non modifiable, ordre conservé"]
```

Conséquence de l'ordre : dans `of`, une clé répétée dont la seconde valeur est absente est refusée pour la valeur
absente, pas pour la répétition.

### Qui construit une carte, et de quoi dépend le constructeur ?

Type : paquets (organigramme, adaptation UML) · Existant vérifié · Exigences R4, R5.

```mermaid
flowchart LR
    API["morpheus-api<br/>services et réponses"]
    MCP["morpheus-mcp<br/>résultats et schémas d'outils"]
    subgraph APP["morpheus-application"]
        PP["payload.PublicPayloads"]
        PM["foundation.PayloadMap"]
    end
    JDK["JDK seul"]
    GATE["PayloadMapConstructionArchitectureTest"]
    API --> PP
    MCP --> PP
    API --> PM
    MCP --> PM
    PP --> PM
    PM --> JDK
    GATE -.->|"refuse un second constructeur"| API
    GATE -.->|"refuse un second constructeur"| MCP
    GATE -.->|"refuse une dépendance MORPHEUS"| PM
```

Les deux adaptateurs partagent le même constructeur : une construction mal formée est refusée avec le même texte des deux
côtés. Le contrôle vise tout le produit, pas seulement ces deux modules.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` Le scénario « An answer that carries an absent side » (réponse d'historique HTTP sans source,
  écrite `null`) n'a pas de test de bout en bout : `MorpheusHistoryApiServiceContractTest` ne vérifie que le cas
  `UNCHANGED`. La sérialisation en `null` n'est testée nulle part ; seule la conservation de la clé l'est.
- `[EXISTANT VÉRIFIÉ]` R4 et deux scénarios décrivent la migration des constructeurs privés (« Replacing the private
  builders », « after the replacement », « as it does today ») ; la règle permanente serait « une construction bien
  formée ne change aucune réponse ». Elle est tenue par les suites des adaptateurs et les transcriptions MCP, sans
  test dédié.
- `[EXISTANT VÉRIFIÉ]` La règle d'architecture vise une méthode à un seul paramètre `Object[]` qui rend une `Map` ; une
  méthode `(Map, Object...)` est admise (`theTextualTwinRecognisesARenamedCopyAndNoOtherSignature`). La spec dit « from
  an argument array, whatever the method is called », un peu plus large.
- `[EXISTANT VÉRIFIÉ]` « On every adapter » et « two separate runs » sont prouvés structurellement (un seul
  constructeur, `LinkedHashMap`), pas par un test par adaptateur ni entre deux exécutions.

## Traçabilité

Abréviations : `T` = `PayloadMapTest`, `AR` = `PayloadMapConstructionArchitectureTest`.

| Exigence | Scénario | Diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A key of the wrong type | organigramme | archive `2026-10-30-build-payload-maps-through-one-checked-builder` | [`T`](../../../morpheus-application/src/test/java/com/morpheus/application/foundation/PayloadMapTest.java)`#aKeyThatIsNotAStringIsRefusedWithItsPositionAndTypeRatherThanAClassCast`, `#anAbsentKeyIsRefusedWithItsPosition` |
| R1 | An odd number of arguments | organigramme | idem | `T#anOddNumberOfArgumentsIsRefusedByName`, `#anOddNumberOfArgumentsIsRefusedByNameWhenAbsentValuesAreAdmitted` ; « on every adapter » : `AR` |
| R1 | A key given twice | organigramme | idem | `T#aKeyGivenTwiceIsRefusedWithTheKeyAndNeitherValueIsKept` |
| R2 | An answer that carries an absent side | — | idem | **preuve manquante** de bout en bout ; partielle : `T#thePermissiveConstructionKeepsAnAbsentValueUnderItsKey` |
| R2 | A value that must be present | organigramme | idem | `T#theStrictConstructionRefusesAnAbsentValueWithItsKey` |
| R3 | Two runs of the product | organigramme | idem | `T#entriesIterateInTheOrderGiven`, `#theBuiltMapDoesNotFollowTheArgumentArray` |
| R3 | A built map is modified | organigramme | idem | `T#theBuiltMapRefusesModification` |
| R4 | The adapter suites | — | idem | suites des adaptateurs et `McpToolTranscriptTest` ; pas de test dédié |
| R5 | A pasted builder under a new name | paquets | idem | [`AR`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/PayloadMapConstructionArchitectureTest.java)`#noTypeOtherThanTheOwnerDeclaresAMethodThatTurnsAnArgumentArrayIntoAMap`, `#noMainSourceOtherThanTheOwnerDeclaresAMethodThatTurnsAnArgumentArrayIntoAMap`, `#theTextualTwinRecognisesARenamedCopyAndNoOtherSignature` |
| R5 | The owner grows a dependency | paquets | idem | `AR#theOwnerOfThePayloadMapDependsOnNoOtherMorpheusPackage` (tout le paquet `foundation`) |

## Sources

- Règle du dépôt : `.claude/rules/code-style.md` (`PayloadMap`).
