# Borne du briefing des ADR remis aux agents (`adr-briefing-budget`)

Spec de référence : [`openspec/specs/adr-briefing-budget/spec.md`](../../../openspec/specs/adr-briefing-budget/spec.md)
· Relevé du 2026-11-17 sur `de021878`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

`archgate review-context` remet aux agents les sections `Decision` et `Do's and Don'ts` de chaque ADR applicable, et
coupe chacune à 2 000 caractères. Le build vérifie que ces deux sections tiennent dans cette borne pour tout ADR en
vigueur, quelle que soit la plateforme.

- **Acteurs** : agent qui reçoit le briefing ; auteur d'un ADR.
- **Inclus** : les ADR en vigueur de `docs/architecture/adr/` (`{PRÉFIXE}-{NNNN}-{slug}.md`).
- **Exclus** : `docs/project/history/adr/`, qu'Archgate ne lit pas ; le gabarit ; les autres sections d'un ADR.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Chaque section d'un ADR que le briefing remet aux agents DOIT tenir dans la borne de ce briefing | `Decision` et `Do's and Don'ts`, 2 000 caractères chacune, de la ligne `## ` à la suivante, sous-sections comprises | `[EXIGENCE]` |
| R2 | La mesure d'une section DOIT être indépendante des fins de ligne de la copie de travail | même longueur en LF et en CRLF ; section absente ou vide refusée ; registre vide refusé | `[EXIGENCE]` |

## Comportement détaillé

- **R1** `[EXISTANT VÉRIFIÉ]` ([`AdrBriefingBudgetTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/AdrBriefingBudgetTest.java)`#everyRecordInForceKeepsEachBriefedSectionWithinTheBudget`) :
  le test liste les fichiers du registre (pas `docs/project/history/adr/`), découpe chaque ADR sur les lignes `## `,
  retire les blancs de bord de chaque section remise et compare sa longueur en unités UTF-16 à 2 000, comme
  Archgate. Le refus liste en une fois chaque ADR, chaque section et sa longueur, avec le remède : les raisons, les
  options, les diagrammes et les exemples vont dans `Context`, les règles restent dans la section.
- **R2** `[EXISTANT VÉRIFIÉ]` (même classe, `#aSectionRunsToTheNextLevelTwoHeadingAndMeasuresTheSameWhateverTheLineEndings`) :
  les fins de ligne sont normalisées avant la découpe. Archgate, lui, ne reconnaît un titre que sur une ligne terminée
  par un saut de ligne seul : sur une copie de travail Windows en CRLF, `archgate check` ne voit aucune section et ne
  signale aucun dépassement. Une section vide est refusée pour qu'une découpe qui ne trouve rien ne passe pas tout le
  registre.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Mesures de la borne | composants (`flowchart`, adaptation UML) | Quelle mesure tient la borne, sur quelle plateforme ? | Gates et preuves | R1, R2 | ci-dessous |
| Contrôle du registre | activité (`flowchart`, adaptation UML) | Comment le test arrive-t-il à un refus ? | Gates et preuves | R1, R2 | ci-dessous |

Non applicables : séquence (une lecture de fichiers dans un seul test) ; classes (aucun type du produit ne porte la règle) ; états (un ADR n'a pas de cycle de vie ici) ; persistance (aucune table) ; paquets (aucune frontière de module) ; cas d'utilisation et contexte (un seul lecteur, Archgate, montré dans la première vue) ; déploiement (aucun processus).

### Quelle mesure tient la borne, sur quelle plateforme ?

Type : composants (`flowchart`, adaptation UML) · Existant vérifié · Exigences R1, R2.

```mermaid
flowchart LR
    A["ADR du registre"] -->|LF| G["archgate check / review-context"]
    A -->|CRLF, copie Windows| G2["archgate check : aucun titre reconnu"]
    A -->|fins de ligne normalisées| T[AdrBriefingBudgetTest, dans le build]
    G --> W[briefingWarnings, sans échec]
    G2 --> Z[0 avertissement]
    T --> F[échec qui nomme ADR, section, longueur]
```

Archgate et le test appliquent la même borne, mais seul le test fait échouer le build. Sur une copie Windows en CRLF,
Archgate ne reconnaît aucun titre de section et reste muet : la preuve est le test, qui normalise les fins de ligne
avant de découper.

### Comment le test arrive-t-il à un refus ?

Type : activité (`flowchart`, adaptation UML) · Existant vérifié, lu dans `AdrBriefingBudgetTest` · Exigences R1, R2.

```mermaid
flowchart TD
    L["recordsInForce : fichiers du registre<br/>au motif PRÉFIXE-NNNN-slug.md"]
    V{"au moins un ADR lu ?"}
    N["CRLF ramené à LF,<br/>découpe sur les titres de niveau 2"]
    S["sections Decision et Do's and Don'ts,<br/>sans blancs de bord"]
    A{"section absente ou vide ?"}
    B{"plus de 2 000 caractères ?"}
    C["dépassement ajouté à la liste :<br/>ADR, section, longueur"]
    E{"liste vide ?"}
    X1["échec : le balayage n'a rien lu"]
    X2["échec unique : toute la liste et le remède"]
    OK["registre admis"]
    L --> V
    V -- "non" --> X1
    V -- "oui" --> N --> S --> A
    A -- "oui" --> C
    A -- "non" --> B
    B -- "oui" --> C
    B -- "non" --> E
    C --> E
    E -- "non" --> X2
    E -- "oui" --> OK
```

Le test parcourt tous les ADR avant de conclure : un seul échec donne la liste complète. Une section absente et une
section vide suivent le même chemin (`absent or empty`), pour qu'une découpe qui ne trouve rien ne passe pas pour un
registre conforme.

## Écarts et questions ouvertes

- `[ÉCART]` **Section vide sans scénario** : R2 refuse une section « absente ou vide » ; le scénario et le test ne jouent que
  l'absence. Scénario de refus non écrit pour une section présente et vide, preuve manquante.
- `[EXISTANT VÉRIFIÉ]` **Deux implémentations de la mesure** : Archgate et le test comptent de la même façon
  aujourd'hui (CLI 0.61.0) ; une montée de version d'Archgate qui changerait sa découpe ou son plafond se répercute
  dans le test, la règle de `.claude/rules/adr.md` et `docs/developer/ARCHGATE.md`.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Une section Decision qui dépasse la borne | activité « Comment le test arrive-t-il à un refus ? » | archive `2026-11-17-hold-the-adr-briefing-budget` | `AdrBriefingBudgetTest#anOverrunNamesTheRecordTheSectionAndItsLengthWhileASectionAtTheBudgetPasses` |
| R1 | Une section à la borne exacte | idem | idem | idem |
| R1 | Les sous-sections comptent | idem | idem | `AdrBriefingBudgetTest#aSectionRunsToTheNextLevelTwoHeadingAndMeasuresTheSameWhateverTheLineEndings` |
| R1 | Les sections Do's and Don'ts sont bornées aussi | idem | idem | `AdrBriefingBudgetTest#everyRecordInForceKeepsEachBriefedSectionWithinTheBudget` |
| R1 | Les ADR archivés ne sont pas lus | idem | idem | idem (seul le registre est listé) |
| R2 | Un registre extrait en CRLF | composants « Quelle mesure tient la borne ? » et activité | idem | `AdrBriefingBudgetTest#aSectionRunsToTheNextLevelTwoHeadingAndMeasuresTheSameWhateverTheLineEndings` |
| R2 | Une section remise absente | activité « Comment le test arrive-t-il à un refus ? » | idem | `AdrBriefingBudgetTest#anOverrunNamesTheRecordTheSectionAndItsLengthWhileASectionAtTheBudgetPasses` |
| R2 | Un registre sans ADR lu | idem | idem | `AdrBriefingBudgetTest#everyRecordInForceKeepsEachBriefedSectionWithinTheBudget` |

## Sources

- Règles de dépôt : `.claude/rules/adr.md` (forme d'un ADR actif, contrôles).
- Page Archgate : [`../ARCHGATE.md`](../ARCHGATE.md).
- Gabarit : [`gabarit/template.md`](../../architecture/adr/gabarit/template.md).
