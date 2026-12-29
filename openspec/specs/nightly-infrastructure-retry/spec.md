# nightly-infrastructure-retry Specification

## Purpose

Définir quels échecs de la lane nocturne sont relancés automatiquement, combien de fois, et ce qui n'est jamais relancé, pour qu'une
panne passagère ne passe pas pour un défaut et qu'un défaut ne soit jamais effacé. Page durable :
`/docs/developer/specifications/nightly-infrastructure-retry.md`.

## Requirements

### Requirement: Une nocturne tombée sur la seule infrastructure est relancée une fois

Quand la première tentative d'une exécution de la lane nocturne échoue et que chacun de ses jobs en échec est reconnu comme une
panne d'infrastructure, la CI DOIT (MUST) relancer les jobs en échec, sur le même commit. Elle NE DOIT PAS (MUST NOT) relancer
une exécution qui a déjà été relancée, par elle ou par une personne.

#### Scenario: Tous les échecs sont des pannes
- **GIVEN** une première tentative dont les deux jobs en échec ont reçu un refus 429 avant tout test
- **WHEN** elle se termine
- **THEN** ces deux jobs sont relancés sur le même commit, et les jobs déjà verts gardent leur résultat

#### Scenario: La tête de la branche a avancé
- **GIVEN** une branche dont la tête a avancé depuis la première tentative
- **WHEN** les jobs en échec sont relancés
- **THEN** ils extraient le commit de l'exécution, pas la nouvelle tête, et la suite d'architecture refuse un checkout de la lane qui
  suivrait une branche

#### Scenario: La reprise échoue aussi
- **GIVEN** une exécution dont la deuxième tentative échoue, quelle que soit la cause
- **WHEN** elle se termine
- **THEN** rien n'est relancé et l'exécution reste en échec

#### Scenario: Exécution verte ou annulée
- **WHEN** une exécution se termine verte, ou annulée par une personne
- **THEN** rien n'est relancé

#### Scenario: Répétition demandée
- **GIVEN** une répétition de release demandée à la main, tombée sur un runner perdu
- **WHEN** elle se termine
- **THEN** elle est relancée une fois, comme une exécution planifiée

### Requirement: Un verdict ou une cause inconnue n'est jamais relancé

La CI NE DOIT PAS (MUST NOT) relancer une exécution dont un job a échoué sur un verdict (test, budget de performance, gate), sur une
limite de temps ou sur une cause non reconnue, même si d'autres jobs sont tombés sur l'infrastructure. Un job dont le journal
porte un résultat de test NE DOIT PAS être classé en panne de dépôt.

#### Scenario: Budget M19 manqué
- **GIVEN** une exécution dont le seul échec est un budget M19 dépassé
- **WHEN** elle se termine
- **THEN** rien n'est relancé et la raison nomme ce job

#### Scenario: Échecs mêlés
- **GIVEN** une exécution avec un runner perdu et un test en échec
- **WHEN** elle se termine
- **THEN** rien n'est relancé, et le résumé donne la cause de chacun des deux jobs

#### Scenario: Un test qui reçoit un 429
- **GIVEN** un job dont un test échoue parce que le produit a répondu 429
- **WHEN** son journal est classé
- **THEN** il est un verdict, pas une panne de dépôt

#### Scenario: Journal ou annotations illisibles
- **GIVEN** un job en échec dont ni le journal ni les annotations ne peuvent être lus
- **WHEN** il est classé
- **THEN** sa cause est inconnue, rien n'est relancé, et le résumé le dit

#### Scenario: Runner perdu après un test en échec
- **GIVEN** un job dont le runner a perdu la communication et dont le journal montre un test en échec
- **WHEN** il est classé
- **THEN** il est un verdict et rien n'est relancé

### Requirement: Une panne d'infrastructure est reconnue à une signature observée

Le classement DOIT (MUST) reconnaître une panne par une liste fermée de signatures, chacune nommant une exécution réelle où elle a
été vue : la perte de communication avec le runner, et le refus 429 du dépôt Maven pendant la résolution d'un artefact, avant
tout test. Toute autre cause DOIT être rapportée inconnue.

#### Scenario: Runner perdu
- **GIVEN** un job en échec, sans étape en échec, dont l'annotation dit que le runner hébergé a perdu la communication
- **WHEN** il est classé
- **THEN** il est reconnu comme une panne d'infrastructure

#### Scenario: Dépôt Maven qui refuse
- **GIVEN** un journal où un artefact n'a pas pu être résolu à cause d'un statut 429, sans aucun résultat de test
- **WHEN** il est classé
- **THEN** il est reconnu comme une panne d'infrastructure

#### Scenario: Panne jamais observée
- **GIVEN** un journal qui porte une erreur réseau absente de la liste
- **WHEN** il est classé
- **THEN** sa cause est inconnue et l'exécution n'est pas relancée

#### Scenario: Signature sans exécution
- **WHEN** une signature est ajoutée à la liste sans l'exécution qui la prouve
- **THEN** les tests du script échouent et la nomment

### Requirement: La décision de reprise est publiée et ne peut rien publier d'autre

Chaque décision DOIT (MUST) être écrite dans le résumé de l'exécution qui la prend, avec l'exécution jugée, chaque job en échec, sa
cause et la suite donnée. Le job de reprise DOIT n'avoir que le droit de relancer une exécution et de lire ses résultats, et NE
DOIT PAS (MUST NOT) exécuter du code venu de l'exécution jugée.

#### Scenario: Reprise lancée
- **WHEN** une exécution est relancée
- **THEN** le résumé nomme l'exécution, les jobs relancés et leur signature, et la première tentative reste consultable

#### Scenario: Reprise refusée par GitHub
- **GIVEN** une exécution à relancer
- **WHEN** GitHub refuse la demande
- **THEN** le job de reprise échoue, donne le motif, et l'exécution jugée reste en échec

#### Scenario: Description inexploitable
- **GIVEN** une description de l'exécution ou de ses jobs incomplète ou illisible
- **WHEN** le script la reçoit
- **THEN** le job échoue, et le résumé dit qu'aucune décision n'est prise, avec le motif

#### Scenario: Droit de trop
- **WHEN** le workflow de reprise reçoit une permission d'écriture autre que celle de relancer, ou un secret du dépôt
- **THEN** la suite d'architecture échoue et nomme cette permission ou ce secret

#### Scenario: Journal hostile
- **GIVEN** un journal qui contient du texte ayant la forme d'une commande
- **WHEN** il est classé
- **THEN** il est lu comme du texte : rien n'en est exécuté ni recopié tel quel dans le résumé
