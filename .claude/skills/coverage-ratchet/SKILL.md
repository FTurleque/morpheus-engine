---
name: coverage-ratchet
description: Relever un ratchet ou un plafond de couverture MORPHEUS sans casser un gate - distinguer la décision (ratchet dans un plafond déjà qualifié) de la requalification (plafond, qui exige une preuve Windows ET Linux), choisir la bonne échelle, calculer la marge en lignes et en branches, et répercuter la hausse partout. À utiliser dès qu'il est question de faire monter la couverture, de modifier config/m21-quality-ratchets.properties, ou quand un gate de couverture échoue.
---

# Relever un ratchet de couverture

Avant tout : lire les valeurs courantes avec [live-numbers](../live-numbers/SKILL.md). Rien de
ce qui suit ne doit être fait sur un chiffre mémorisé.

## Deux choses différentes, souvent confondues

| | Ratchet | Plafond qualifié |
|---|---|---|
| Où | `config/m21-quality-ratchets.properties` | une constante `*_QUALIFIED_*_RATIO` dans le gate de son échelle |
| Ce que c'est | le minimum que le build exige | la mesure reproductible la plus basse observée |
| Pour le monter | une **décision** — aucune mesure nouvelle tant qu'on reste sous le plafond | une **requalification** — preuve Windows **et** Linux, citée dans le commentaire |
| Session mono-plateforme | peut le faire | ne peut pas le faire |

Le gate applique `max(plancher D2, ratchet)` et refuse un ratchet supérieur au plafond **de sa
propre échelle**. Un plafond n'est jamais qualifié sur la meilleure des deux plateformes : les
deux exécutent le même nombre de tests, mais certains no-opent hors de leur OS, donc Linux
couvre légèrement moins de lignes à nombre de tests identique.

## Choisir l'échelle — elles ne mesurent pas la même grandeur

| Échelle | Rapport lu | Clés | Qui la contraint |
|---|---|---|---|
| Par module | somme des `*/target/site/jacoco/jacoco.xml`, module des tests d'architecture exclu | `perModule*` | `CoverageQualityGateTest` |
| Agrégée (canonique) | `jacoco-aggregate`, fusionne l'exécution inter-modules | `aggregate*` | `AggregateCoverageGateTest` |

`CoverageScaleSeparationTest` fait échouer le build si un gate lit une clé, un rapport ou une
preuve de l'autre échelle. **Ne jamais comparer un ratio par module à un seuil agrégé, ni
l'inverse.** Le *pourquoi* est dans
`docs/developer/QUALITY_BUDGETS.md` : lire cette page avant de toucher à une clé, à un plafond ou à la population mesurée.

Conséquence pratique quand on écrit des tests pour faire monter l'échelle par module : un
rapport par module ne crédite que les tests **du module qui porte la ligne**. Un service de
`morpheus-application` exercé uniquement par des tests de `morpheus-api` y lit comme non
couvert, et un test ajouté sous `morpheus-architecture-tests` n'y déplace rien du tout.

## Le seuil d'un module : sous le cliquet total, un par module

L'échelle par module a deux niveaux de seuil, à ne pas confondre :

- le **cliquet total** `perModule*` (`config/m21-quality-ratchets.properties`), borné par son plafond ;
- un **seuil par module**, dans `config/m21-per-module-coverage-floors.properties` (deux clés par
  module : `<artifactId>.lineCoverageMinimum`, `<artifactId>.branchCoverageMinimum`), que le gate
  compare au rapport propre du module. Le fichier est la seule source de ces valeurs.

Un module sous son seuil se corrige par des tests **dans ce module**, jamais en baissant sa clé.
Ajouter un module au réacteur exige ses deux clés au plancher D2 dans le même changement ; le retirer
ou le renommer emporte ses clés.

Relever le seuil d'un module est une décision, comme un ratchet, mais dans la fenêtre de **ce
module** : au-dessus du plancher D2, `CoverageQualificationEvidenceTest#everyModuleFloorStaysInsideItsQualifiedWindow`
exige que la preuve conservée porte les compteurs du module et que le seuil laisse au moins trois
et au plus neuf fois sa dispersion (la plus grande de son écart entre résumés conservés et de sa
référence : celle de l'échelle multipliée par la part du module dans la population, arrondie à
l'unité supérieure) sous sa plus basse mesure conservée, en lignes et en branches séparément. La
borne basse vaut aussi au plancher D2 quand un seuil plus haut tient dans la bande : son refus
nomme le plus petit seuil admis. Lire ces compteurs dans
les lignes `module.<artifactId>.*` des résumés sous `config/coverage-qualification/per-module/`.
Un module absent de cette preuve reste au plancher D2 jusqu'à la prochaine requalification.

## Le maximum du crédit emprunté se baisse, il ne se relève pas

`borrowedLineCreditMaximum` / `borrowedBranchCreditMaximum` bornent le total de ce que les modules
doivent aux tests des autres (`BorrowedCoverageGateTest`). La direction est l'inverse d'un ratchet :

- la mesure qualifiée est la plus **haute** des runs exact-head Windows et Linux, citée dans le
  gate avec son SHA et ses runs ;
- le maximum se place **au-dessus**, d'au plus trois fois la dispersion de référence, en lignes et
  en branches séparément ; le gate refuse un maximum sous la mesure qualifiée (une plateforme ne
  pourrait pas le tenir) et un maximum au-delà de cette marge ;
- le **baisser** dans cette fenêtre est une décision ; baisser la mesure qualifiée exige une
  nouvelle mesure des deux plateformes. Le relever pour faire passer un build est interdit : le
  remède est un test dans le module que la preuve nomme.

Ces deux clés ne se calculent jamais à partir d'un ratchet de couverture, et inversement.

## Calculer la marge en lignes et en branches, jamais en points

Un ratchet collé à la mesure transforme une variation ordinaire de runner en échec de build. La
marge se calcule sur les populations réelles de lignes et de branches, pas en points de
pourcentage : les deux clés ne se resserrent pas au même rythme, et la branche est la plus
serrée des deux. Rien n'oblige à les faire bouger ensemble — docs/developer/QUALITY_BUDGETS.md interdit seulement de les
aligner sur une moyenne.

## Obtenir la moitié Linux d'une preuve

1. **Artefacts CI d'abord.** Chaque run de `ci.yml` téléverse `m21-integrity-<OS>`, qui contient
   la preuve de couverture et les `jacoco.xml` par module. Pour une tête de `main`, le run `push`
   de la fusion et un run `workflow_dispatch` lancé sur `main` construisent le même SHA, ce qui
   donne deux runs exact-head par plateforme sans rien construire localement :
   `gh run list --workflow ci.yml --commit <sha>` puis
   `gh run download <id> -n m21-integrity-Linux`. Déposer les `jacoco.xml` téléchargés dans un
   worktree suffit à faire tourner le gate sur de vrais rapports.
2. **Build WSL en secours.** Plus lent, et il a déjà échoué localement sur un test sensible à
   l'horloge pendant que la CI passait.

Citer la preuve — SHA, plateforme, run — dans le commentaire du plafond. Un plafond sans preuve
citée n'est pas qualifié.

## Déposer la preuve d'une requalification

Les artefacts expirent, donc la citation ne suffit pas : la qualification en vigueur est **gardée**
dans `config/coverage-qualification/`, et `CoverageQualificationEvidenceTest` exige que chaque
plafond soit égal au plus bas ratio de son échelle dans ces fichiers.

1. Télécharger `m21-integrity-<OS>` des runs de la qualification (deux runs au moins par
   plateforme, un seul commit) et garder, tels quels, `m21-per-module-coverage-summary.txt` et
   `m21-aggregate-coverage-summary.txt`.
2. Les ranger sous `per-module/<Plateforme>-<run>.txt` et `aggregate/<Plateforme>-<run>.txt`, et
   remplacer les lignes de l'échelle requalifiée dans `evidence.tsv` (échelle, plateforme, run,
   commit, fichier). Le commit se lit dans `gh run view <run> --json headSha`, pas dans le résumé.
3. Changer les deux constantes du gate dans le même changement, et supprimer les résumés de
   l'ensemble remplacé : Git garde l'ancien.
4. Requalifier les **deux** échelles à la même tête : le test refuse deux échelles conservées à
   deux têtes. Les résumés par module portent les compteurs de chaque module ; le test exige qu'ils
   fassent les totaux et que tous portent le même ensemble de modules.
5. Poser ensuite chaque seuil de module dans sa bande, lignes et branches séparément, valeur lue
   dans la preuve qui vient d'être conservée : un seuil que la nouvelle mesure laisse sous la bande
   est refusé, et le refus nomme le plus petit millième admis. Si un plafond baisse, le dire
   dans la PR : la régression se corrige par des tests, jamais en baissant un cliquet.

Un ensemble incomplet (plateforme absente, un seul run, deux commits, deux populations, résumé d'une
autre échelle) est refusé par le test ; ne pas l'affaiblir pour le faire passer.

## Répercuter la hausse — ne pas se fier à une liste écrite à la main

La valeur vit dans le `.properties`, mais elle est recopiée dans des pages de documentation et
épinglée dans des tests. Une liste manuelle a déjà raté une destination dont la mise en forme
différait de celle des autres.

La méthode qui tient, décrite dans [rules/meta.md](../../rules/meta.md) :

1. changer la valeur dans `config/m21-quality-ratchets.properties` ;
2. lancer `RepositoryDocumentationCoherenceTest` **et** `ProductionIntegrityContractTest` ;
3. laisser les échecs **énumérer** les destinations réelles ;
4. les corriger toutes dans le même changement.

Ne toucher qu'à l'échelle réellement mesurée. Les deux échelles ont des clés, des plafonds, des
fichiers de preuve et des messages distincts : les aligner sur une valeur moyenne referait sous
un autre nom le défaut que leur séparation a corrigé.

Une **mesure datée** ne se réécrit pas. Seule une affirmation courante se met à jour.

## Interdits

- **Jamais baisser un ratchet pour faire passer un build.** Écrire les tests manquants.
- Jamais recoder un ratchet en dur à la valeur du plancher D2 — un gate vérifie explicitement
  que le fichier du gate par module ne contient pas ces littéraux et qu'il lit bien le
  `.properties`.
- Jamais relever un ratchet au-delà du plafond de son échelle sans requalifier ce plafond.
- Jamais relever un plafond depuis une session qui ne dispose que d'une plateforme.

## Vérifier

```bash
./mvnw clean verify
./mvnw test -pl morpheus-architecture-tests -Dtest=CoverageQualityGateTest
./mvnw test -pl morpheus-architecture-tests -Dtest=CoverageQualificationEvidenceTest
./mvnw test -pl morpheus-architecture-tests -Dtest=CoverageScaleSeparationTest
cat morpheus-architecture-tests/target/m21-aggregate-coverage-summary.txt   # relevé agrégé, écrit par le clean verify
```

Le gate agrégé ne tourne que dans `clean verify` : aucune commande `test` ne le lance, son verdict se lit dans le build et
sa mesure dans le relevé. Les deux gates exigent un `clean verify` complet : ils refusent un réacteur à moitié
construit et **nomment** les modules dont le rapport manque, en séparant « jamais construit par
cette invocation » de « construit sans produire de rapport ».
