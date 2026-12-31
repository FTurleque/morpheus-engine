# Spec delta : requirement-change-history

## Purpose

Définir ce qu'une publication garde des exigences que les changements archivés déclarent avoir écrites, comment ces écritures
rejoignent une exigence courante, et ce qu'une lecture peut en affirmer. Page durable :
`/docs/developer/specifications/requirement-change-history.md`.

## ADDED Requirements

### Requirement: Une publication enregistre ce que chaque changement archivé déclare avoir écrit

La publication d'un projet DOIT (MUST) enregistrer avec le snapshot, pour chaque changement archivé publié, les exigences qu'il
déclare avoir ajoutées, modifiées, retirées ou renommées : nature, titre, fichier relatif au workspace. Elle DOIT enregistrer, par
provider, si cet historique a été lu en entier ou en partie. Elle NE DOIT PAS (MUST NOT) créer d'exigence proposée, d'énoncé ni de
lien de traçabilité à partir d'une archive.

#### Scenario: Un changement archivé ajoute une exigence
- **GIVEN** un changement archivé dont le delta ajoute une exigence encore courante
- **WHEN** le projet est synchronisé
- **THEN** le snapshot porte une écriture `ADDED` de ce changement sur cette exigence, sur le store mémoire et sur SQLite
- **AND** la base fermée puis rouverte rend la même écriture

#### Scenario: Aucune proposition ne naît de l'archive
- **GIVEN** le même workspace, sans changement actif
- **WHEN** le projet est synchronisé
- **THEN** aucune exigence `PROPOSED` ni aucun lien `AFFECTS` n'est publié pour ce changement
- **AND** la trace de l'exigence est la même qu'avant ce change

#### Scenario: L'archive dépasse son budget
- **GIVEN** une archive dont une partie est laissée de côté par le budget de lecture
- **WHEN** le projet est synchronisé
- **THEN** le snapshot est publié, et l'historique du provider est enregistré comme lu en partie

#### Scenario: Un provider sans archive
- **GIVEN** un projet lu par Structured Markdown ou par le provider synthétique
- **WHEN** il est synchronisé
- **THEN** aucune écriture n'est enregistrée et son historique n'est pas déclaré lu

#### Scenario: Une base d'une version antérieure
- **GIVEN** une base écrite par une version publiée antérieure, avec un snapshot `ACTIVE`
- **WHEN** elle est mise à niveau
- **THEN** ses snapshots gardent leur contenu, et leur historique d'exigences n'est pas déclaré lu

### Requirement: Un changement rejoint une exigence par sa clé exacte ou par un renommage déclaré

Une écriture DOIT (MUST) rejoindre l'exigence dont le provider, la capacité et la clé de titre sont exactement ceux du delta. Quand un
changement archivé déclare un renommage, les écritures de l'ancien titre qui le précèdent DOIVENT rejoindre l'exigence renommée.
MORPHEUS NE DOIT PAS (MUST NOT) rapprocher deux titres différents sans renommage déclaré, ni deux providers.

#### Scenario: Renommage déclaré
- **GIVEN** un changement qui ajoute l'exigence A, puis un changement plus récent qui déclare renommer A en B
- **WHEN** l'historique de B est lu
- **THEN** il contient l'ajout de A et le renommage, chacun avec son changement

#### Scenario: Titre réécrit sans renommage déclaré
- **GIVEN** une exigence dont le titre a été changé sans section de renommage
- **WHEN** l'historique du nouveau titre est lu
- **THEN** les écritures de l'ancien titre n'y figurent pas, et l'origine est `UNKNOWN`

#### Scenario: Ancien titre repris après un renommage
- **GIVEN** A renommée en B, puis une exigence nouvelle ajoutée sous le titre A
- **WHEN** l'historique de B est lu
- **THEN** le second ajout de A n'y figure pas

#### Scenario: Deux renommages en boucle
- **GIVEN** des changements qui déclarent A renommée en B puis B renommée en A
- **WHEN** l'historique de A est lu
- **THEN** la lecture se termine et chaque écriture n'y figure qu'une fois

#### Scenario: Même clé chez deux providers
- **GIVEN** un snapshot composé où deux providers portent une exigence de même clé
- **WHEN** l'historique de l'une est lu
- **THEN** il ne contient aucune écriture de l'autre provider

### Requirement: L'origine d'une exigence n'est donnée que lorsqu'elle est prouvée

La lecture DOIT (MUST) nommer un changement d'origine seulement si l'historique du provider a été lu en entier et si une seule
écriture `ADDED` s'y trouve, que les dates placent avant toute écriture d'un autre changement. Sinon l'origine DOIT être `UNKNOWN`, avec
une raison nommée et les écritures connues. Une position que les dates d'archivage ne départagent pas DOIT être dite `UNKNOWN`.

#### Scenario: Origine prouvée
- **GIVEN** une exigence ajoutée par un changement puis modifiée par un changement archivé plus tard
- **WHEN** son historique est lu
- **THEN** l'origine est le premier changement, et les deux écritures sont rendues de la plus ancienne à la plus récente

#### Scenario: Aucune écriture trouvée
- **GIVEN** une exigence courante qu'aucun changement archivé ne nomme
- **WHEN** son historique est lu
- **THEN** la liste est vide et l'origine est `UNKNOWN`, raison `NO_WRITING_FOUND`

#### Scenario: Seules des modifications sont connues
- **GIVEN** une exigence que l'archive modifie sans jamais l'ajouter
- **WHEN** son historique est lu
- **THEN** l'origine est `UNKNOWN`, raison `ADDITION_NOT_FOUND`, et le changement qui la modifie n'est pas présenté comme son origine

#### Scenario: Plusieurs ajouts
- **GIVEN** une exigence ajoutée par deux changements archivés
- **WHEN** son historique est lu
- **THEN** l'origine est `UNKNOWN`, raison `SEVERAL_ADDITIONS`, et les deux écritures sont rendues

#### Scenario: Historique lu en partie
- **GIVEN** un snapshot dont l'historique a été lu en partie, et une exigence dont un ajout est connu
- **WHEN** son historique est lu
- **THEN** l'origine est `UNKNOWN`, raison `HISTORY_PARTIALLY_READ`, et l'ajout connu est rendu

#### Scenario: Historique jamais lu
- **GIVEN** un snapshot d'une version antérieure, ou un provider qui n'a pas d'archive
- **WHEN** l'historique d'une exigence est lu
- **THEN** l'origine est `UNKNOWN`, raison `HISTORY_NOT_READ`, distincte de `NO_WRITING_FOUND`

#### Scenario: Deux changements archivés le même jour
- **GIVEN** deux changements de même date d'archivage qui modifient la même exigence
- **WHEN** son historique est lu
- **THEN** les deux écritures sont rendues dans un ordre stable, et la position de chacune est `UNKNOWN`

### Requirement: L'historique d'une exigence se lit de la même façon sur chaque surface

La CLI, MCP et HTTP DOIVENT (MUST) rendre, pour une exigence du snapshot `ACTIVE`, son origine, la raison d'une origine inconnue et une
page bornée d'écritures, chacune avec l'identité, la clé, le titre et la date de son changement, dans le même ordre. En HTTP distant,
le rôle READ DOIT suffire. La lecture NE DOIT PAS (MUST NOT) lire le workspace, écrire, ni rendre un chemin absolu.

#### Scenario: Même réponse sur les trois surfaces
- **GIVEN** une exigence renommée puis modifiée, dans un snapshot publié
- **WHEN** son historique est demandé par la CLI en JSON, par MCP et par HTTP
- **THEN** les trois réponses portent la même origine, les mêmes écritures et le même ordre

#### Scenario: Page demandée au-delà de la première
- **GIVEN** un historique plus long que la page demandée
- **WHEN** la page suivante est demandée
- **THEN** elle continue sans répéter ni sauter d'écriture, et l'origine reste celle de l'historique entier

#### Scenario: Exigence inconnue
- **GIVEN** un projet synchronisé et un identifiant d'exigence absent du snapshot
- **WHEN** l'historique est demandé
- **THEN** la CLI rend `NOT_FOUND`, HTTP rend `404` et MCP une erreur d'outil qui nomme l'exigence, jamais une page vide

#### Scenario: Projet sans snapshot en vigueur
- **GIVEN** un projet enregistré et jamais synchronisé
- **WHEN** l'historique est demandé
- **THEN** la CLI rend `STATE_ERROR`, HTTP rend `409` et MCP une erreur d'outil qui le dit

#### Scenario: Entrée refusée
- **GIVEN** un identifiant mal formé, ou une taille de page hors de la borne
- **WHEN** l'historique est demandé
- **THEN** la demande est refusée comme une erreur d'usage, `400` en HTTP, avant toute lecture

### Requirement: Lire les écritures archivées ne juge ni les énoncés ni les scénarios

Le lecteur NE DOIT PAS (MUST NOT) refuser un changement pour la forme d'un énoncé ou d'un scénario. Une déclaration non
attribuable DOIT (MUST) être laissée de côté, avec un diagnostic sur son fichier, et rendre l'historique lu en partie ; seule
une citation en code en ligne dans une phrase d'une section `ADDED` ou `MODIFIED` n'en est pas une. Un delta illisible ou non
UTF-8, ou un lien sous `specs/`, DOIT refuser la publication. Un delta hors d'une borne de lecture DOIT écarter son
changement.

#### Scenario: Delta archivé sans scénario complet
- **GIVEN** un delta archivé dont un scénario n'a pas de `WHEN` ou de `THEN`
- **WHEN** le projet est synchronisé
- **THEN** le snapshot est publié et l'écriture de l'exigence est enregistrée

#### Scenario: Exigence hors de toute section
- **GIVEN** un delta archivé où une exigence précède toute section, ou suit un bloc de code jamais fermé
- **WHEN** le projet est synchronisé
- **THEN** elle est laissée de côté, un diagnostic nomme le fichier, et l'historique est enregistré comme lu en partie

#### Scenario: Renommage incomplet
- **GIVEN** une section de renommage où un ancien titre n'a pas de nouveau titre
- **WHEN** le projet est synchronisé
- **THEN** aucun renommage n'est deviné, et l'historique est enregistré comme lu en partie

#### Scenario: Fichier de delta illisible
- **GIVEN** un fichier de delta archivé qui n'est pas du texte UTF-8
- **WHEN** le projet est synchronisé
- **THEN** la publication est refusée en nommant le fichier, et le snapshot `ACTIVE` précédent reste en place

#### Scenario: Mention citée dans un énoncé
- **GIVEN** une section `ADDED` dont un énoncé cite un titre d'exigence en code en ligne
- **WHEN** le projet est synchronisé
- **THEN** aucune écriture n'en naît, et l'historique reste lu en entier

#### Scenario: Mention dans une section de retrait ou de renommage
- **GIVEN** une section `REMOVED` ou `RENAMED` où une ligne non attribuée cite un titre d'exigence en code en ligne
- **WHEN** le projet est synchronisé
- **THEN** la ligne est laissée de côté avec un diagnostic, et l'historique est enregistré comme lu en partie

#### Scenario: Titre de liste suivi d'un texte
- **GIVEN** un retrait ou un renommage en liste dont le titre entre backticks est suivi d'un texte
- **WHEN** le projet est synchronisé
- **THEN** aucune écriture ne porte ce texte, un diagnostic nomme le fichier, et l'historique est lu en partie

#### Scenario: Lien sous les spécifications d'un changement
- **GIVEN** un changement archivé dont le répertoire `specs/` contient un lien
- **WHEN** le projet est synchronisé
- **THEN** la publication est refusée en nommant le lien

#### Scenario: Delta plus grand que la borne d'un document
- **GIVEN** un changement archivé dont un delta dépasse la borne d'un document
- **WHEN** le projet est synchronisé
- **THEN** ce changement est laissé de côté, les autres sont publiés, et l'historique est lu en partie
