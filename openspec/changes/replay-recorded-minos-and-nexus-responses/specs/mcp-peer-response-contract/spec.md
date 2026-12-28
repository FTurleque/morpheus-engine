# Spec delta : mcp-peer-response-contract

## Purpose

Définir comment les passerelles MINOS et NEXUS prouvent qu'elles lisent les réponses réelles d'une version épinglée de leur
pair, et ce qu'un enregistrement versionné peut contenir. Page durable :
`/docs/developer/specifications/mcp-peer-response-contract.md`.

## ADDED Requirements

### Requirement: Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée

Pour MINOS et pour NEXUS, les tests DOIVENT (MUST) remettre à la passerelle de production la réponse `tools/list` et une réponse de
chaque outil requis, enregistrées sur une version réelle du pair, et comparer les valeurs lues à des valeurs attendues écrites. Chaque
enregistrement DOIT nommer la version, le commit et l'empreinte SHA-256 du JAR du pair. Le rejeu NE DOIT PAS (MUST NOT) demander le
pair ni le réseau.

#### Scenario: Les réponses de MINOS sont relues
- **GIVEN** les réponses enregistrées de `minos_index_status` et de `minos_find_symbols`
- **WHEN** la passerelle MINOS interroge le serveur qui les rejoue
- **THEN** elle accepte la liste d'outils et rend l'état d'index et les symboles attendus, origine et version du provider comprises

#### Scenario: Les réponses de NEXUS sont relues
- **GIVEN** les réponses enregistrées de `list_projects`, `build_context` et `explain_context`
- **WHEN** la passerelle NEXUS interroge le serveur qui les rejoue
- **THEN** elle rend le projet et les deux contextes attendus, éléments, scores et jetons compris

#### Scenario: Un outil requis n'est pas enregistré
- **GIVEN** un outil requis par une passerelle, sans réponse enregistrée
- **WHEN** les tests s'exécutent
- **THEN** ils échouent en nommant le pair et l'outil ; aucun test n'est rapporté ignoré

#### Scenario: Un enregistrement sans version
- **GIVEN** un enregistrement dont la version, le commit ou l'empreinte manque
- **WHEN** les tests s'exécutent
- **THEN** ils échouent en nommant le fichier et la donnée absente

### Requirement: Un écart de forme entre l'enregistrement et la passerelle fait échouer le build

Chaque champ qu'une passerelle rend à MORPHEUS DOIT (MUST) être présent dans l'enregistrement de l'outil qui le porte. Le build DOIT
échouer en nommant l'outil et le champ quand un champ lu y est renommé, retiré ou change de type, et quand un outil requis manque à
`tools/list`. Un champ ajouté par le pair et que la passerelle ne lit pas NE DOIT PAS (MUST NOT) faire échouer le build.

#### Scenario: Un champ lu est renommé
- **GIVEN** une copie de l'enregistrement de `minos_find_symbols` où `symbolKey` porte un autre nom
- **WHEN** le contrôle de forme lit cette copie
- **THEN** il échoue et nomme l'outil et `symbolKey`, au lieu de lire `null`

#### Scenario: Un champ change de type
- **GIVEN** une copie de l'enregistrement de `build_context` où `items` est un objet au lieu d'une liste
- **WHEN** la passerelle lit la copie
- **THEN** elle la refuse par son exception d'intégration, et le contrôle nomme l'outil

#### Scenario: Le pair ajoute un champ
- **GIVEN** une copie d'un enregistrement avec un champ de plus
- **WHEN** les tests s'exécutent
- **THEN** ils passent

#### Scenario: Un outil requis disparaît du pair
- **GIVEN** une copie de `tools/list` sans `explain_context`
- **WHEN** la passerelle NEXUS s'ouvre
- **THEN** elle refuse le pair comme incompatible et nomme l'outil manquant

### Requirement: Un enregistrement ne provient que d'un projet neutre et ne divulgue rien

Un enregistrement versionné DOIT (MUST) provenir du seul projet neutre versionné avec lui. Il NE DOIT PAS (MUST NOT) contenir un
chemin absolu de poste, un nom de compte ni le nom d'un autre projet. L'outil d'enregistrement DOIT refuser de lancer un pair sur son
répertoire de données par défaut, et n'écrire aucun fichier quand une réponse nomme un emplacement qu'il n'a pas remplacé.

#### Scenario: Le répertoire de données du mainteneur est protégé
- **GIVEN** un lancement de l'outil sans répertoire de données dédié, ou avec celui que le pair emploie par défaut
- **WHEN** le mainteneur lance l'enregistrement
- **THEN** l'outil refuse avant de lancer le pair et nomme le réglage à donner

#### Scenario: Une racine de projet est remplacée
- **GIVEN** une réponse qui contient la racine absolue du projet neutre
- **WHEN** l'outil écrit l'enregistrement
- **THEN** la racine est remplacée par un marqueur fixe, et la fiche de l'enregistrement déclare ce remplacement

#### Scenario: Un autre emplacement apparaît
- **GIVEN** une réponse qui contient un chemin absolu étranger au projet neutre
- **WHEN** l'outil prépare l'enregistrement
- **THEN** il échoue, nomme l'outil interrogé sans recopier le chemin, et n'écrit aucun fichier

#### Scenario: Un enregistrement modifié à la main divulgue un chemin
- **GIVEN** un fichier versionné qui contient un chemin absolu de Windows, de Linux ou de macOS
- **WHEN** la suite de tests s'exécute
- **THEN** elle échoue et nomme le fichier

#### Scenario: Le pair connaît d'autres projets
- **GIVEN** une réponse `list_projects` qui contient un projet autre que le projet neutre
- **WHEN** l'outil prépare l'enregistrement
- **THEN** il refuse sans écrire, et ne donne que le nombre de projets en trop
