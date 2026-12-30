# Spec delta : mcp-tool-profile

## ADDED Requirements

### Requirement: Le guide des clients liste exactement ce que le profil core ne sert pas

Le guide utilisateur des clients MCP DOIT (MUST) lister par leur nom tous les outils que le profil `all` sert et que le profil
`core` ne sert pas, et aucun autre. Le build DOIT échouer en nommant l'outil quand la liste en oublie un, en garde un de trop ou
en répète un. Une autre page qui décrit le profil `core` DOIT renvoyer à cette liste.

#### Scenario: La liste correspond au catalogue
- **GIVEN** le guide et les deux profils déclarés
- **WHEN** la suite d'architecture compare la liste à la différence entre `all` et `core`
- **THEN** les deux ensembles sont égaux
- **AND** la liste contient `execute_query`, `export_query` et `evaluate_policies`

#### Scenario: Un outil ajouté hors de core sans mise à jour du guide
- **GIVEN** un outil nouveau déclaré dans le seul profil `all`
- **WHEN** la suite d'architecture s'exécute sans que le guide change
- **THEN** elle échoue et nomme l'outil absent de la liste

#### Scenario: Un outil entré dans core reste dans la liste
- **GIVEN** un outil que le profil `core` sert et que le guide liste encore comme absent
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme l'outil en trop

#### Scenario: La liste est introuvable
- **GIVEN** un guide dont la section qui porte la liste a été renommée ou vidée
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue au lieu de comparer un ensemble vide

### Requirement: Les instructions du profil core nomment chaque famille absente

Les instructions que le serveur remet sous le profil `core` DOIVENT (MUST) nommer chaque famille d'outils absente de ce profil,
requêtes et exports compris, et dire par quelle option l'utilisateur obtient l'autre profil. Elles NE DOIVENT PAS (MUST NOT)
nommer un outil que le profil ne sert pas, ni dépasser la borne déclarée des instructions.

#### Scenario: Un modèle lit les absences du profil réduit
- **GIVEN** un serveur lancé avec `--tools core`
- **WHEN** un client l'initialise
- **THEN** les instructions citent les portefeuilles, les requêtes et leurs exports, les vues enregistrées, les packs de règles et
  leur évaluation, le raisonnement et l'application d'une transition
- **AND** elles citent `--tools all`

#### Scenario: Aucun outil absent n'est nommé
- **GIVEN** les mêmes instructions
- **WHEN** elles sont comparées au catalogue
- **THEN** aucun nom d'outil hors du profil `core` n'y figure

#### Scenario: Les instructions restent dans leur borne
- **GIVEN** les instructions de chaque profil
- **WHEN** leur longueur est mesurée
- **THEN** elle ne dépasse pas la borne que le serveur déclare, et une construction au-delà échoue dans les tests

#### Scenario: Le profil complet n'annonce aucune absence
- **GIVEN** un serveur lancé avec `--tools all`
- **WHEN** un client l'initialise
- **THEN** les instructions disent que tous les outils sont servis
