# Spec delta : suppressed-failure-trace

## ADDED Requirements

### Requirement: Toute famille déclarée a un émetteur et une ligne d'exploitation

Chaque famille d'échecs écartés que le produit déclare DOIT (MUST) être enregistrée par au moins une classe de production autre que sa
déclaration : la méthode qui nomme la famille appelle aussi l'enregistreur. Chaque famille DOIT (MUST) être décrite par une ligne et une
seule de la table des familles de `docs/developer/OPERABILITY.md`, qui donne son compteur. Cette table NE DOIT PAS (MUST NOT) décrire une
famille que le produit ne déclare pas. Le build DOIT échouer et nommer la famille sinon.

#### Scenario: Une famille sans émetteur
- **GIVEN** une famille déclarée qu'aucune classe de production ne nomme
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme la famille

#### Scenario: Une famille seulement citée
- **GIVEN** une famille déclarée que le code de production compare ou nomme dans un `switch`, sans jamais l'enregistrer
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

#### Scenario: Un compteur faux dans la page
- **GIVEN** une famille déclarée dont la ligne porte le compteur d'une autre
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme la famille et le compteur écrit

#### Scenario: Les familles livrées
- **GIVEN** le produit et sa page d'exploitation après ce changement
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle passe, sur un ensemble non vide, et `source-watch` n'est ni déclarée ni décrite
