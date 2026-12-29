# Construction d'un record du produit (`record-construction`)

Spec de référence : [`openspec/specs/record-construction/spec.md`](../../../openspec/specs/record-construction/spec.md)
· Relevé du 2026-11-04 sur `2913fc30`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Un record du produit offre une seule façon publique d'être construit : son constructeur canonique. Un second
constructeur public remplit une composante que l'appelant n'a pas choisie (sémantique `UNKNOWN`, liste vide, borne par
défaut) sans que le site d'appel le dise. Un appelant qui veut une valeur par défaut la demande à une fabrique statique
nommée, dont le nom énonce l'hypothèse.

- **Acteurs** : auteur d'un record sous `src/main/java` d'un module du produit ; auteur de plugin de fournisseur (le
  SDK expose `Constraint` et `NormalizedProjectContent`) ; relecteur.
- **Inclus** : le gabarit d'un record, ses fabriques nommées, la liste d'exceptions du test d'architecture, la page de
  règle qui distingue un shim de compatibilité de ce qui n'en est pas.
- **Exclus** : les classes qui ne sont pas des records ; les constructeurs non publics ; la construction des cartes de
  réponse (voir [`payload-map-construction.md`](payload-map-construction.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A record SHALL offer one public constructor | aucun constructeur public autre que le canonique, sauf record nommé avec sa raison sur une liste du module de tests d'architecture ; une entrée devenue inutile fait échouer le build | `[EXIGENCE]` |
| R2 | A default SHALL be obtained through a factory that names it | une valeur par défaut passe par une fabrique statique nommée, égale au constructeur canonique pour les mêmes défauts | `[EXIGENCE]` |
| R3 | The rule against compatibility shims SHALL state what it covers | la page de règle dit qu'un record a un constructeur public, cite le test, et nomme ce qui n'est pas un shim | `[EXIGENCE]` |

## Comportement détaillé

### Le test de structure (R1)

`[EXISTANT VÉRIFIÉ]` [`RecordSingleConstructorArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/RecordSingleConstructorArchitectureTest.java)
importe les classes de production de `com.morpheus` et compare, pour chaque record, les types des paramètres de
chaque constructeur **public** aux types de ses composantes. Un constructeur public dont la liste de types diffère est
un second constructeur. La mesure porte sur le bytecode : supprimer le commentaire d'un constructeur ne change rien
au verdict.

- La liste d'exceptions (`RECORDS_WITH_A_SECOND_PUBLIC_CONSTRUCTOR`) est vide. Une entrée serait un nom binaire de
  record avec sa raison ; une raison vide ou un record qui ne déclare plus de second constructeur public (ou n'existe
  plus) fait échouer `everyListedRecordStillDeclaresASecondPublicConstructor`.
- Le test se garde de passer sur rien : il exige plus de 200 records examinés.
- Un constructeur non public (`private`) n'est pas signalé ; deux constructeurs de même arité mais de types
  différents le sont (`SameArityOtherTypes`). Le test le prouve sur cinq records locaux.
- L'ensemble jugé est celui que l'importation ArchUnit du module voit ; `ImportedClasspathCompletenessTest` tient cet
  ensemble au réacteur.

### Les fabriques nommées (R2)

`[EXISTANT VÉRIFIÉ]` `Constraint.withUnknownSemantics(id, changeId, statement, provenance)` produit une contrainte dont
l'applicabilité, la gravité et la satisfaction valent `UNKNOWN`, dont la politique de blocage est `unknown()` et sans
preuve de soutien (fabrique dans
[`Constraint.java`](../../../morpheus-domain/src/main/java/com/morpheus/domain/constraint/Constraint.java)).
`NormalizedProjectContent` porte deux fabriques du même ordre, `currentSpecificationsOnly` et
`withoutAcceptanceCriteria`. Chaque fabrique est comparée au constructeur canonique par un test de son module.

### La page de règle (R3)

`[EXISTANT VÉRIFIÉ]` [`.claude/rules/code-style.md`](../../../.claude/rules/code-style.md) énonce qu'un record n'a qu'un
constructeur public (le canonique), cite `RecordSingleConstructorArchitectureTest`, interdit un second constructeur
public comme shim de compatibilité, et nomme les deux choses qui n'en sont pas : une méthode `default` qui donne à un
port un repli correct (`VersionedRequirementStore.listCurrentRequirementVersions`) et un nom public conservé par une
décision du manifeste de convergence ([`contracts/public-surfaces.tsv`](../../../contracts/public-surfaces.tsv)).

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Comment un appelant obtient-il un record avec des valeurs par défaut ? | Providers et plugins, Domaine, Gates et preuves | R1, R2 | [ci-dessous](#comment-un-appelant-obtient-il-un-record-avec-des-valeurs-par-défaut-) |
| Activité | flowchart (activité, adaptation UML) | Que juge le test sur un record ? | Gates et preuves | R1 | [ci-dessous](#que-juge-le-test-sur-un-record-) |
| Classes | classDiagram (UML) | Quelles fabriques nommées disent leur hypothèse ? | Domaine, Ingestion et publication, Providers et plugins | R1, R2 | [ci-dessous](#quelles-fabriques-nommées-disent-leur-hypothèse-) |

Non applicables : séquence (un seul appel de fabrique) ; états (un record est immuable) ; persistance (aucune table) ; paquets (aucune
frontière de module en jeu) ; cas d'utilisation, déploiement et contexte (aucun acteur ni système externe).

### Comment un appelant obtient-il un record avec des valeurs par défaut ?

Type : flowchart (composants, adaptation UML).
Existant vérifié. Il répond à R1 et R2 : le chemin qui reste ouvert est la fabrique nommée.

```mermaid
flowchart LR
    A["Appelant de production"] -->|"valeur par défaut voulue"| F["Fabrique statique nommée<br/>ex. Constraint.withUnknownSemantics"]
    A -->|"toutes les composantes choisies"| C["Constructeur canonique"]
    F --> C
    X["Second constructeur public"] -.->|"refusé par le build (R1)"| T["RecordSingleConstructorArchitectureTest"]
    L["Liste d'exceptions<br/>(vide)"] -.->|"entrée inutile refusée (R1)"| T
```

### Que juge le test sur un record ?

Type : flowchart (activité, adaptation UML).
Existant vérifié, organigramme de la décision du test.

```mermaid
flowchart TD
    S["Record du produit importé"] --> Q{"Constructeur public dont<br/>les types diffèrent des composantes ?"}
    Q -->|"non"| OK["conforme"]
    Q -->|"oui"| N{"Record nommé sur la liste<br/>avec une raison ?"}
    N -->|"non"| KO["échec : nom du record et signature"]
    N -->|"oui"| OK2["toléré, et vérifié à chaque build"]
```

### Quelles fabriques nommées disent leur hypothèse ?

Type : classDiagram (UML) · Existant vérifié · Exigences R1, R2.

```mermaid
classDiagram
    direction LR
    class Constraint {
        <<record>>
        +Constraint(neuf composantes)
        +withUnknownSemantics(ConstraintId, ChangeId, String, Provenance)$ Constraint
    }
    class NormalizedProjectContent {
        <<record>>
        +NormalizedProjectContent(treize composantes)
        +currentSpecificationsOnly()$ NormalizedProjectContent
        +withoutAcceptanceCriteria()$ NormalizedProjectContent
    }
    class OpenSpecChangeMetadataReader
    class OpenSpecCurrentSpecificationReader
    class OpenSpecSpecificationContentReader
    class StructuredMarkdownSpecificationContentReader
    OpenSpecChangeMetadataReader ..> Constraint : withUnknownSemantics
    OpenSpecChangeMetadataReader ..> NormalizedProjectContent : withoutAcceptanceCriteria
    OpenSpecCurrentSpecificationReader ..> NormalizedProjectContent : currentSpecificationsOnly
    StructuredMarkdownSpecificationContentReader ..> Constraint : withUnknownSemantics
    OpenSpecSpecificationContentReader ..> NormalizedProjectContent : withoutAcceptanceCriteria
```

Chaque fabrique appelle le constructeur canonique et remplit les composantes que l'appelant ne connaît pas :
`withUnknownSemantics` pose `UNKNOWN` et aucune preuve. Le nom de l'hypothèse se lit donc au point d'appel. Les paramètres
des deux fabriques de `NormalizedProjectContent` sont omis du dessin.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **« No entry exists for tests alone » (R2) : une fabrique est tenue, un constructeur ne l'est pas.**
  La porte
  [`UnreferencedPublicMethodArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/UnreferencedPublicMethodArchitectureTest.java)
  ne compte que les sources de production : une fabrique statique de record que seuls des tests appellent est refusée
  (`#aRecordFactoryCalledOnlyByATestIsReported`). Elle ne lit que des méthodes (un constructeur n'a pas de type de retour
  dans son motif) : un second constructeur public que seuls les tests appellent reste refusé par
  `RecordSingleConstructorArchitectureTest`, pas par elle.
- `[EXISTANT VÉRIFIÉ]` **Preuve manquante pour « No source claims compatibility… » (R3).** Aucun test ne parcourt les
  Javadoc de `src/main/java`. La recherche manuelle du 2026-11-04 relevait deux correspondances : la Javadoc de classe de
  `MorpheusApiService` (« compatibility delegation only »), qui décrit une façade et ne justifie aucun élément (la même
  observation figure dans les tâches du changement archivé), et le texte « Compatibility stub » de la description d'outil de
  `MorpheusProductMcpTools`, alors stub déclaré au manifeste. Seule la première existe encore : l'outil de la seconde est
  retiré, et le manifeste ne déclare plus aucun stub. La lettre du scénario (« each match is either gone or is the declared
  stub ») n'est donc pas tenue pour la Javadoc de `MorpheusApiService`. `[QUESTION]` Faut-il reformuler cette Javadoc, ou
  assouplir le scénario, qui cite encore un stub déclaré ?
- `[EXISTANT VÉRIFIÉ]` Le test ne voit pas `morpheus-provider-testkit` (hors de l'ensemble importé,
  `ImportedClasspathCompletenessTest`) : son unique record a été lu à la main lors du changement archivé. La spec
  vise « un module du produit » sans nommer cette limite.
- `[EXISTANT VÉRIFIÉ]` Aucun test ne lit la page de règle (R3, première phrase) : le texte de
  `.claude/rules/code-style.md` n'est pas comparé à l'exigence.
- `[DÉCISION]` Le retrait des constructeurs de `Constraint` et `NormalizedProjectContent` est une rupture pour les auteurs de
  plugins, déclarée dans les notes de version de 1.2.1, sans nouvelle version d'API (réponse du mainteneur consignée à la
  tâche 0.1 du changement archivé). `ProviderSdk.API_VERSION` vaut 2 depuis 1.2.6, où `NormalizedProjectContent` gagne un
  composant : toute rupture binaire d'un type exposé la fait monter. Voir [`../PROVIDER_SDK.md`](../PROVIDER_SDK.md).

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A second public constructor fails the build | organigramme du test | archive `2026-10-29-construct-a-record-through-one-constructor` | [`RecordSingleConstructorArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/RecordSingleConstructorArchitectureTest.java)`#everyRecordOfTheProductDeclaresNoPublicConstructorBesideItsCanonicalOne` et `#aSecondPublicConstructorIsReportedWithItsSignatureAndANonPublicOneIsNot` |
| R1 | Removing a comment changes nothing | idem (mesure sur le bytecode) | idem | même test : le verdict ne lit aucun commentaire ; aucun test ne retire un commentaire pour le montrer |
| R1 | A listed record is cleaned up | idem | idem | `RecordSingleConstructorArchitectureTest#everyListedRecordStillDeclaresASecondPublicConstructor` (liste vide : preuve par construction, cassée une fois à la main selon la tâche 3.3 archivée) |
| R2 | A constraint whose semantics are not known | organigramme des appelants | idem | [`ConstraintSemanticsTest`](../../../morpheus-domain/src/test/java/com/morpheus/domain/constraint/ConstraintSemanticsTest.java)`#aConstraintWithUnknownSemanticsIsUnknownOnEveryAxisAndCarriesWhatItWasGiven` ; [`NormalizedProjectContentTest`](../../../morpheus-application/src/test/java/com/morpheus/application/read/NormalizedProjectContentTest.java)`#contentOfCurrentSpecificationsOnlyCarriesNoChangeArtefactAndNoAcceptanceCriterion` et `#contentWithoutAcceptanceCriteriaKeepsEveryOtherListItWasGiven` |
| R2 | No entry exists for tests alone | classes | `count-only-production-sources-as-callers-of-a-public-method` | `UnreferencedPublicMethodArchitectureTest#aRecordFactoryCalledOnlyByATestIsReported` (fabriques ; un constructeur n'est pas lu, voir Écarts) |
| R3 | No source claims compatibility for an element the rule allows | — | idem | **Preuve manquante** (voir Écarts) ; texte de la règle : [`.claude/rules/code-style.md`](../../../.claude/rules/code-style.md) |

## Sources

- Règle du dépôt : [`.claude/rules/code-style.md`](../../../.claude/rules/code-style.md), sections « TOUJOURS » et « JAMAIS ».
- Changement archivé : `2026-10-29-construct-a-record-through-one-constructor` (tâches 0.1, 1.1 à 1.3, 3.1 à 3.3).
- Pages liées : [`payload-map-construction.md`](payload-map-construction.md), [`dead-code-refusal.md`](dead-code-refusal.md).
- Contrat du SDK : [`../PROVIDER_SDK.md`](../PROVIDER_SDK.md).
