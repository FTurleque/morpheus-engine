## ADDED Requirements

### Requirement: Seul un job qui résout tout le réacteur écrit l'archive Maven partagée

Un job de workflow qui restaure l'archive Maven partagée NE DOIT PAS (MUST NOT) l'enregistrer, sauf s'il construit et vérifie le
réacteur entier et s'il est nommé comme écrivain de son système. Chaque système DOIT avoir au plus un écrivain. Le build DOIT
échouer, en nommant le workflow et le job, quand un autre job peut écrire l'archive.

#### Scenario: Le scan de sécurité finit le premier
- **GIVEN** une fusion qui change la clé de l'archive, et le job de scan qui finit avant le build du réacteur
- **WHEN** les deux jobs se terminent
- **THEN** seule l'archive du build du réacteur est enregistrée
- **AND** la nocturne suivante résout les plugins du réacteur sans les télécharger

#### Scenario: Un job partiel devient écrivain
- **GIVEN** un job absent de la liste des écrivains
- **WHEN** son étape Java restaure l'archive sans être limitée à la lecture
- **THEN** la suite d'architecture échoue et nomme le workflow et le job

#### Scenario: Deux écrivains pour un système
- **WHEN** deux jobs du même système sont nommés écrivains
- **THEN** la suite d'architecture échoue et nomme les deux

#### Scenario: Aucune archive disponible
- **GIVEN** un build du réacteur en échec, donc aucune archive enregistrée pour la clé
- **WHEN** un job en lecture seule s'exécute
- **THEN** il télécharge ce qui lui manque et n'enregistre rien
