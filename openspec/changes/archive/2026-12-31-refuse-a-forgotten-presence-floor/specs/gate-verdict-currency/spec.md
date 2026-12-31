## ADDED Requirements

### Requirement: Un plancher de présence en retard est signalé par les validateurs qui le comparent

Un validateur qui compare les trois comptes de présence DOIT (MUST) lire dans le fichier vivant l'écart maximal admis entre un
compte et son plancher, et avertir sans échouer quand un écart le dépasse. Chaque avertissement DOIT nommer la clé, le compte,
le plancher et la valeur à écrire. Un écart maximal absent ou invalide DOIT être refusé en nommant sa clé.

#### Scenario: Écart égal au maximum
- **GIVEN** un écart maximal de dix et un compte supérieur de dix à son plancher
- **WHEN** le validateur s'exécute
- **THEN** il réussit sans avertissement

#### Scenario: Écart juste au-delà
- **GIVEN** un écart maximal de dix et un compte d'architecture supérieur de onze à son plancher
- **WHEN** le validateur s'exécute
- **THEN** il réussit et avertit pour `architectureTestsMinimum` seulement, avec le compte, le plancher et la valeur à écrire
- **AND** aucun fichier du dépôt n'est modifié

#### Scenario: Compte sous son plancher
- **GIVEN** un compte inférieur à son plancher
- **WHEN** le validateur s'exécute
- **THEN** il échoue sur la régression, comme sans cette exigence

#### Scenario: Écart maximal absent ou invalide
- **WHEN** la clé de l'écart maximal est retirée, ou vaut `0` ou une valeur qui n'est pas un entier
- **THEN** le validateur refuse en nommant cette clé, sans valeur par défaut

#### Scenario: Même verdict sur les deux systèmes
- **GIVEN** les mêmes rapports et le même fichier de ratchets
- **WHEN** la variante Linux et la variante Windows s'exécutent
- **THEN** elles avertissent pour les mêmes clés et proposent les mêmes valeurs

### Requirement: La répétition de release demandée refuse un plancher de présence en retard

La répétition de release demandée à la main DOIT (MUST) échouer quand l'un des trois écarts dépasse l'écart maximal, avant la
création du tag, en nommant chaque clé en retard et la valeur à écrire. L'exécution planifiée et le gate lancé sur un tag NE
DOIVENT PAS (MUST NOT) échouer pour ce seul motif.

#### Scenario: Plancher en retard avant un tag
- **GIVEN** un commit de `main` dont le compte de tests déclarés dépasse son plancher de plus que l'écart maximal
- **WHEN** la répétition est demandée sur ce commit
- **THEN** elle échoue, nomme `testsMinimum` et la valeur à écrire, et ne crée aucun tag publié

#### Scenario: Plancher en retard pendant la nocturne
- **GIVEN** le même commit
- **WHEN** l'exécution planifiée le valide
- **THEN** elle avertit et n'échoue pas pour ce motif

#### Scenario: Planchers à jour
- **GIVEN** un commit dont les trois écarts sont au plus égaux au maximum
- **WHEN** la répétition est demandée
- **THEN** elle n'échoue pas pour ce motif

#### Scenario: Le refus cesse d'être demandé
- **GIVEN** le workflow de répétition qui ne transmet plus le mode de refus sur une demande manuelle
- **WHEN** la suite de build s'exécute
- **THEN** elle échoue et nomme le workflow et le mode manquant
