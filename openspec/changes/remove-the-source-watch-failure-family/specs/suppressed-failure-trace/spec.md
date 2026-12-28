# Spec delta : suppressed-failure-trace

## ADDED Requirements

### Requirement: Toute famille déclarée a un émetteur et une ligne d'exploitation

Chaque famille d'échecs écartés que le produit déclare DOIT (MUST) être employée par au moins une classe de production autre que sa
déclaration, et décrite par une ligne et une seule de la table des familles de `docs/developer/OPERABILITY.md`. Cette table NE DOIT PAS
(MUST NOT) décrire une famille que le produit ne déclare pas. Le build DOIT échouer et nommer la famille sinon.

#### Scenario: Une famille sans émetteur
- **GIVEN** une famille déclarée qu'aucune classe de production n'emploie
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme la famille

#### Scenario: Une ligne de la page sans famille
- **GIVEN** une ligne `source-watch` dans la table d'exploitation et aucune famille de ce nom
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme `source-watch`

#### Scenario: Une famille absente de la page
- **GIVEN** une famille déclarée et émise, sans ligne dans la table d'exploitation
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme la famille

#### Scenario: Les familles livrées
- **GIVEN** le produit et sa page d'exploitation après ce changement
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle passe, sur un ensemble non vide, et `source-watch` n'est ni déclarée ni décrite
