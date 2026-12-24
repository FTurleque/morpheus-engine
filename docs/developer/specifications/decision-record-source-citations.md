# Sources citées par un ADR en vigueur (`decision-record-source-citations`)

Spec de référence : [`openspec/specs/decision-record-source-citations/spec.md`](../../../openspec/specs/decision-record-source-citations/spec.md)
· Relevé du 2026-12-23 sur `51c547a2`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Un ADR dit à son lecteur où sa règle est tenue, et `archgate review-context` remet ce texte aux agents. Le build
vérifie que chaque fichier et chaque test qu'un ADR en vigueur cite en span de code existe dans le dépôt.

- **Acteurs** : auteur d'un ADR ; auteur d'un changement qui renomme ou supprime un fichier ou un test cité.
- **Inclus** : les ADR de `docs/architecture/adr/` (`{PRÉFIXE}-{NNNN}-{slug}.md`), leurs spans de code qui ont la forme
  d'un chemin ou d'un nom de test.
- **Exclus** : l'archive `docs/project/history/adr/` ; les chemins sous `docs/project/`, relevés datés ; les blocs de
  code clôturés ; les classes de production nommées sans chemin ; les liens Markdown, que résout
  `RepositoryDocumentationCoherenceTest`.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Un chemin cité par un ADR en vigueur existe dans le dépôt | fichier ou dossier existant, chemin abrégé admis ; `docs/project/` non jugé | `[EXIGENCE]` |
| R2 | Un test cité par un ADR en vigueur existe avec la méthode nommée | classe des sources de test, et membre déclaré dans cette classe | `[EXIGENCE]` |
| R3 | Une mention qui ne désigne pas une source est listée avec sa raison | liste exacte, entrée périmée ou sans raison refusée | `[EXIGENCE]` |

## Comportement détaillé

- **R1** `[EXISTANT VÉRIFIÉ]` ([`AdrSourceCitationTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/AdrSourceCitationTest.java)`#everySourceARecordInForceCitesExistsOrIsAMentionWithItsReason`) :
  un span est un chemin quand il compte au moins deux segments de nom séparés par `/` et qu'il finit par une extension ou
  s'ouvre par un dossier de la racine. Il se résout quand ses segments, entiers et dans cet ordre, terminent le chemin
  d'un fichier ou d'un dossier du dépôt. La casse compte, y compris sous Windows. Un motif (`*`), un gabarit
  (`<nom>`, `{id}`), une route HTTP et une ligne de commande ne sont pas des chemins.
- **R2** `[EXISTANT VÉRIFIÉ]` (même méthode) : un nom de classe qui finit par `Test`, `Gate` ou `IT` est cherché dans les
  sources de test de tous les modules, avec les dossiers écrits devant lui (`m27/…`). Le membre écrit après `#` ou `.`
  est une méthode, un champ ou un type imbriqué que la source déclare ; un appel ou un commentaire ne suffit pas.
- **R3** `[EXISTANT VÉRIFIÉ]` : `AdrSourceCitationTest.MENTIONS` associe un ADR et une citation à une raison. L'entrée ne
  vaut que pour son ADR. Elle est refusée quand l'ADR ne porte plus la citation, quand celle-ci se résout, ou quand sa
  raison est vide.

Le refus nomme en une fois chaque ADR, la ligne et la citation. Il échoue aussi quand aucun chemin ou aucun test n'est
lu : un parcours vide ne passe pas pour un registre juste. Le remède est de citer la source qui tient la règle
aujourd'hui ; corriger une citation ne change pas la décision de l'ADR.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Jugement d'une citation | activité (`flowchart`, adaptation UML) | Comment un span d'un ADR est-il jugé ? | Gates et preuves | R1, R2, R3 | ci-dessous |
| Contrôle de la liste | activité (`flowchart`, adaptation UML) | Quand la liste des mentions elle-même est-elle refusée ? | Gates et preuves | R3 | ci-dessous |

Non applicables : séquence (un test lit des fichiers) ; composants et paquets (une seule classe de test, aucune frontière de module) ; classes (aucun type du produit ne porte la règle) ; états (une citation est jugée à chaque build, sans mémoire) ; persistance (aucune table) ; cas d'utilisation, déploiement et contexte (aucun acteur hors de l'auteur d'un ADR).

### Comment un span d'un ADR est-il jugé ?

Type : activité (`flowchart`, adaptation UML) · Existant vérifié, lu dans `AdrSourceCitationTest` · Exigences R1, R2, R3.

```mermaid
flowchart TD
    S[Span de code d'un ADR en vigueur] --> T{Nom de test ?}
    T -->|oui| C{Classe de test et membre déclarés ?}
    T -->|non| P{Forme d'un chemin ?}
    P -->|non, ou sous docs/project/| I[Non jugé]
    P -->|oui| F{Fichier ou dossier du dépôt ?}
    C -->|oui| A[Admis]
    F -->|oui| A
    C -->|non| M{Mention listée avec sa raison ?}
    F -->|non| M
    M -->|oui| A
    M -->|non| R["Échec : ADR, ligne, citation"]
```

Un nom de test est reconnu avant un chemin : `m27/UnTest` est jugé comme une classe, pas comme un dossier. Une citation
non résolue n'est admise que par une entrée de `MENTIONS` écrite pour cet ADR, et le refus donne la ligne à corriger.

### Quand la liste des mentions elle-même est-elle refusée ?

Type : activité (`flowchart`, adaptation UML) · Existant vérifié, lu dans `AdrSourceCitationTest` · Exigence R3.

```mermaid
flowchart TD
    G["registre lu, citations relevées"]
    P{"au moins un chemin<br/>et un test lus ?"}
    E["chaque entrée de MENTIONS :<br/>ADR, citation, raison"]
    R{"raison non vide ?"}
    C{"l'ADR porte encore<br/>la citation ?"}
    N{"la citation reste<br/>non résolue ?"}
    X0["échec : le parcours n'a rien lu"]
    X["échec : l'entrée est nommée"]
    OK["entrée admise"]
    G --> P
    P -- "non" --> X0
    P -- "oui" --> E --> R
    R -- "non" --> X
    R -- "oui" --> C
    C -- "non" --> X
    C -- "oui" --> N
    N -- "non" --> X
    N -- "oui" --> OK
```

La liste est exacte dans les deux sens : elle ne garde ni une entrée dont l'ADR a changé, ni une entrée dont la source
existe de nouveau. Elle suit donc le registre et ne masque pas une citation périmée. Le contrôle du parcours vide et celui
des entrées sont joués ensemble (`assertAll`) : un échec les rapporte tous.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **Un nom de fichier sans dossier n'est pas jugé** (`module-info.java`, `pom.xml`) : la prose écrit
  de la même façon un fichier du dépôt et un fichier dont elle interdit l'existence. Citer le chemin, même abrégé, le
  place sous le contrôle.
- `[EXISTANT VÉRIFIÉ]` **Un membre hérité est refusé** : la déclaration est cherchée dans la seule source de la classe
  citée. Citer la classe qui le déclare.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Le registre de la révision courante est admis | activité « Jugement d'une citation » | archive `2026-12-23-resolve-every-source-an-accepted-decision-record-cites` | `AdrSourceCitationTest#everySourceARecordInForceCitesExistsOrIsAMentionWithItsReason` |
| R1 | Un fichier renommé sans l'ADR | idem | idem | `AdrSourceCitationTest#aPathThatNamesNothingIsRefusedWithItsRecordItsLineAndItsText`, `#theLineIsTheSameWhateverTheLineEndings` |
| R1 | Un chemin de relevé daté n'est pas jugé | idem | idem | `AdrSourceCitationTest#aDatedRecordAFencedBlockAndASpanOfAnotherShapeAreNotJudged` |
| R2 | Une classe de test supprimée | idem | idem | `AdrSourceCitationTest#aTestThatIsGoneOrDoesNotDeclareTheCitedMemberIsRefused` |
| R2 | Une méthode de test renommée | idem | idem | idem |
| R3 | Une entrée périmée | activité « Contrôle de la liste » | idem | `AdrSourceCitationTest#aMentionIsAdmittedForItsOwnRecordAndRefusedWhenItIsStaleOrHasNoReason` |
| R3 | Une entrée sans raison | idem | idem | idem |

Les autres formes non jugées (route, gabarit, motif, bloc clôturé) sont tenues par `AdrSourceCitationTest#aDatedRecordAFencedBlockAndASpanOfAnotherShapeAreNotJudged`.

## Sources

- Règles de dépôt : `.claude/rules/adr.md` (contrôles).
- [ADR-0190](../../architecture/adr/GEN-0190-tenir-le-registre-d-adr-avec-trois-gabarits.md) : tenue du registre.
- Page voisine : [`adr-briefing-budget.md`](adr-briefing-budget.md).
