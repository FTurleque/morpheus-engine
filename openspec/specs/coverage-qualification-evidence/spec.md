# coverage-qualification-evidence Specification

## Purpose
Guarantee that a qualified coverage cap is backed by evidence kept with the code — measured on both platforms at one
commit — and that the cap equals what that evidence shows.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/coverage-qualification-evidence.md](../../../docs/developer/specifications/coverage-qualification-evidence.md).

## Requirements

### Requirement: The evidence of a qualified cap SHALL be kept in the repository while the cap is in force

For each coverage scale, the repository MUST hold the coverage summaries on which the caps in force were qualified:
the summary of that scale from each qualifying run, each stored with its platform, the run it came from and the commit
it measured.

#### Scenario: The evidence outlives the workflow artifact

- **WHEN** the workflow artifacts of the qualifying runs have expired
- **THEN** the summaries the caps were read from are still in the repository at the commit that holds the caps

#### Scenario: A requalification replaces the evidence in the same change

- **WHEN** a cap is raised
- **THEN** the same change replaces the kept evidence of that scale by the summaries of the new qualification

#### Scenario: A summary of the other scale is refused

- **WHEN** a file kept as evidence of the aggregate scale begins with `coverageScope=per-module`
- **THEN** the build fails and names the file

### Requirement: A qualified cap SHALL equal the lowest measurement of its scale in the kept evidence

The line cap and the branch cap of each scale MUST equal, to the precision the summaries carry, the lowest line ratio
and the lowest branch ratio among the kept summaries of that scale, and the build MUST fail when a cap and its evidence
differ.

#### Scenario: A cap typed above the measurement

- **WHEN** a cap constant is higher than the lowest ratio of its evidence
- **THEN** the build fails and names the constant, its value and the measured value

#### Scenario: A cap qualified on the best platform

- **GIVEN** kept summaries whose ratios differ from one platform to the other
- **WHEN** a cap equals the highest ratio of its evidence instead of the lowest
- **THEN** the build fails in the same way

#### Scenario: Evidence replaced without the cap

- **WHEN** the kept summaries are replaced by those of another qualification and the constant is unchanged
- **THEN** the build fails and names the constant that no longer matches

#### Scenario: The caps in force pass

- **WHEN** the comparison runs on the evidence of the qualification in force
- **THEN** it passes for the four caps without any of them changing value

### Requirement: A qualification SHALL be complete before it backs a cap

The kept evidence of a scale MUST hold at least two runs on Linux and two on Windows, all measured at the same commit,
and — where the summary names its population — on the same population; evidence that lacks a platform, mixes commits
or mixes populations MUST fail the build.

#### Scenario: A qualification from one platform

- **WHEN** the evidence of a scale holds no summary from one of the two platforms
- **THEN** the build fails and names the missing platform

#### Scenario: Summaries of two commits

- **WHEN** two kept summaries of one scale were measured at different commits
- **THEN** the build fails and names both commits

#### Scenario: Two populations

- **WHEN** two kept summaries of the aggregate scale name different populations
- **THEN** the build fails and names the difference

#### Scenario: A platform measured only once

- **GIVEN** kept evidence of a scale with one run of a platform and two of the other
- **WHEN** the architecture suite reads the evidence
- **THEN** the build fails, names the scale and the platform, and states how many runs a qualification needs

### Requirement: The developer guide SHALL distinguish a raise by decision from a requalification without stating a margin

The developer guide to the build MUST state that a ratchet may be raised by decision only while it stays under the cap
of its own scale at the distance the rule requires, that a cap is raised only by a qualification on both platforms
whose evidence is kept, and where the measurement, the cap and the ratchet are read side by side; it MUST NOT state
the remaining distance as a number.

#### Scenario: A developer wants to raise a ratchet

- **WHEN** the guide is read before raising a ratchet
- **THEN** it says which file shows the current measurement, the cap and the ratchet of each scale, and which of the
  two procedures applies in each case

#### Scenario: The guide holds no headroom figure

- **WHEN** the guide is read
- **THEN** it states no number of lines, of branches or of points remaining under a cap

### Requirement: Every scale of a qualification SHALL be measured at the same head

The kept evidence of the aggregate scale and of the per-module scale MUST name one and the same commit. Two scales
qualified at different heads MUST be refused, because the gap between them would add a drift between two commits to
the difference between two ways of crediting a line.

#### Scenario: The scales were qualified at two heads

- **WHEN** the kept per-module evidence names one commit and the kept aggregate evidence another
- **THEN** the build fails and names the head of each scale

#### Scenario: A requalification of one scale only

- **WHEN** the per-module cap is requalified at a new head and the aggregate evidence is left at the previous one
- **THEN** the build fails until the aggregate scale is requalified at the same head

### Requirement: La preuve de l'échelle par module porte les compteurs de chaque module

La preuve écrite par le gate de l'échelle par module et chaque résumé conservé de cette échelle DOIVENT (MUST) porter,
pour chaque module de la population, ses lignes et ses branches couvertes et manquées, dont les sommes égalent les
totaux du résumé. Le build DOIT refuser un résumé conservé qui omet un module, en nomme un en trop ou dont les sommes
diffèrent des totaux.

#### Scenario: Un résumé conservé sans les compteurs d'un module

- **GIVEN** la preuve conservée de l'échelle par module
- **WHEN** un de ses résumés ne porte pas les compteurs d'un module de la population qu'il déclare
- **THEN** le build échoue et nomme le fichier et le module manquant

#### Scenario: Des compteurs par module qui ne font pas le total

- **WHEN** la somme des lignes couvertes par module d'un résumé conservé diffère de son `lineCovered`
- **THEN** le build échoue, nomme le fichier et les deux valeurs

#### Scenario: Deux résumés d'une qualification nomment des modules différents

- **WHEN** deux résumés conservés de l'échelle par module ne portent pas le même ensemble de modules
- **THEN** le build échoue et nomme la différence, comme pour deux populations

#### Scenario: La preuve écrite par le gate porte ses lignes par module

- **WHEN** le gate de l'échelle par module conclut sur un réacteur complet
- **THEN** sa preuve, qui commence toujours par `coverageScope=per-module`, porte une ligne de compteurs par module de
  la population en plus des totaux

### Requirement: La dispersion d'un module se lit dans la preuve conservée

La dispersion retenue pour une grandeur d'un module DOIT (MUST) être la plus grande de deux valeurs : l'écart, en
lignes ou en branches couvertes, entre les résumés conservés pour ce module, et la dispersion de référence de
l'échelle multipliée par la part du module dans la population de cette grandeur, arrondie à l'unité supérieure. Elle
NE DOIT PAS (MUST NOT) être saisie à la main pour un module.

#### Scenario: Un module plus instable que la référence

- **GIVEN** un module dont les lignes couvertes diffèrent, entre les résumés conservés, de plus que sa dispersion de
  référence proportionnelle de lignes
- **WHEN** la fenêtre de son seuil de lignes est calculée
- **THEN** la marge exigée est trois fois cet écart observé

#### Scenario: Un module stable

- **GIVEN** un module dont les lignes couvertes sont identiques dans tous les résumés conservés
- **WHEN** la fenêtre de son seuil de lignes est calculée
- **THEN** la marge exigée est trois fois sa dispersion de référence proportionnelle de lignes, jamais zéro

#### Scenario: Un petit module stable

- **GIVEN** un module si petit que la dispersion de référence de lignes, rapportée à sa part de la population, est
  inférieure à une ligne, et dont les compteurs sont identiques dans tous les résumés conservés
- **WHEN** la fenêtre de son seuil de lignes est calculée
- **THEN** sa dispersion retenue est d'une ligne et la marge exigée de trois lignes
- **AND** le gate nomme, dans un refus, la dispersion de référence proportionnelle et la part du module

#### Scenario: Les plafonds et les ratchets ne changent pas de marge

- **WHEN** la marge d'un ratchet ou d'un plafond qualifié d'une échelle est calculée
- **THEN** elle reste trois fois la plus grande de la dispersion observée et de la dispersion de référence entière de
  l'échelle
