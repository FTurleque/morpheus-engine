## MODIFIED Requirements

### Requirement: Un changement de racine est annoncé avant d'atteindre un client

L'installeur interactif NE DOIT PAS (MUST NOT) cocher d'office une réparation qui change une racine d'un client IA. Il DOIT
afficher l'ancienne et la nouvelle racine sur la page des clients et dans le résumé. Une réparation qui ne change que
l'emplacement du programme reste cochée. Il NE DOIT PAS proposer de réparer une entrée que le gestionnaire ne sait pas mettre
à jour : il DOIT dire que le client la garde.

#### Scenario: Racine changée par l'utilisateur
- **GIVEN** un client géré sur `D:\donnees`, dont le gestionnaire sait mettre l'entrée à jour
- **WHEN** l'utilisateur choisit `E:\donnees` et arrive sur la page des clients
- **THEN** la case du client est active et décochée, et son texte nomme les deux répertoires

#### Scenario: Programme déplacé seulement
- **GIVEN** un client géré dont seule la commande est périmée et dont le gestionnaire sait mettre l'entrée à jour
- **WHEN** l'utilisateur arrive sur la page des clients
- **THEN** la case est cochée et le texte dit que l'emplacement du programme a changé

#### Scenario: Entrée que le gestionnaire ne sait pas mettre à jour
- **GIVEN** Codex géré sur `D:\donnees`, dont le gestionnaire ne sait pas mettre l'entrée à jour
- **WHEN** l'utilisateur choisit `E:\donnees`, passe la page des clients et installe
- **THEN** la case est inactive et décochée, et la page comme le résumé disent que le client garde son entrée sur `D:\donnees`
- **AND** l'entrée est inchangée, et `install.log` nomme `codex`
