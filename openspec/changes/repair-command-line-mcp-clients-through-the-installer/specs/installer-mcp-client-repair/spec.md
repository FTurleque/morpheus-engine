## Purpose

Garantir qu'une réparation annoncée par l'installeur Windows pour un client MCP en ligne de commande est faite, ou que son
échec est dit. Page durable : `/docs/developer/specifications/installer-mcp-client-repair.md`.

## ADDED Requirements

### Requirement: Une entrée périmée écrite par MORPHEUS est réparée

Quand un client en ligne de commande choisi porte une entrée `morpheus` gérée, conforme au registre et différente des
valeurs demandées, le gestionnaire DOIT (MUST) la remplacer par les commandes officielles du client, relire l'entrée, puis
mettre à jour le registre. Il DOIT journaliser la réparation. Un client dont le comportement réel n'a pas été relevé NE DOIT PAS
(MUST NOT) être réparé : son entrée est conservée et signalée, avec la commande qui la mettrait à jour.

#### Scenario: Programme déplacé
- **GIVEN** Claude Code géré, dont l'entrée nomme un ancien répertoire du programme
- **WHEN** l'utilisateur choisit Claude Code et installe
- **THEN** `claude mcp get morpheus` nomme le nouveau programme
- **AND** le registre porte la nouvelle commande et `mcp-clients.log` porte la réparation

#### Scenario: Racines changées
- **GIVEN** Claude Code géré sur `D:\donnees`
- **WHEN** l'utilisateur choisit `D:\donnees-2` et Claude Code
- **THEN** l'entrée et le registre portent `D:\donnees-2`

#### Scenario: Client non relevé
- **GIVEN** Codex géré, dont l'entrée nomme un ancien répertoire du programme
- **WHEN** l'utilisateur choisit Codex et installe
- **THEN** l'entrée est inchangée, ni retrait ni ajout n'est lancé, et le client est signalé avec la commande à lancer

#### Scenario: Entrée à jour
- **GIVEN** une entrée gérée qui porte les valeurs demandées
- **WHEN** l'installeur est relancé
- **THEN** ni retrait ni ajout n'est lancé

### Requirement: Une réparation qui échoue rétablit l'entrée précédente

Si l'ajout échoue après le retrait, ou si l'entrée relue ne porte pas les valeurs demandées, le gestionnaire DOIT (MUST)
rétablir l'entrée précédente avec les valeurs du registre et signaler l'échec. S'il ne peut pas la rétablir, il DOIT le
dire et donner la commande à lancer. Le registre DOIT décrire l'entrée réellement en place.

#### Scenario: Ajout refusé
- **GIVEN** un client dont la commande d'ajout échoue une fois
- **WHEN** la réparation est tentée
- **THEN** l'entrée précédente est en place, le registre est inchangé et l'échec est signalé

#### Scenario: Rétablissement refusé
- **GIVEN** un client dont la commande d'ajout échoue toujours
- **WHEN** la réparation est tentée
- **THEN** le message dit que le client n'a plus d'entrée `morpheus` et donne la commande d'ajout
- **AND** le registre ne déclare plus ce client configuré

#### Scenario: Retrait refusé
- **GIVEN** un client dont la commande de retrait échoue
- **WHEN** la réparation est tentée
- **THEN** aucun ajout n'est lancé, l'entrée est inchangée et l'échec est signalé

### Requirement: Une entrée complétée par l'utilisateur est conservée

Le gestionnaire NE DOIT PAS (MUST NOT) réparer une entrée dont la commande, les arguments, une racine ou une variable
diffère de ce qu'il a écrit, ou dont il ne sait pas lire la forme. Il DOIT la signaler, avec la commande qui la mettrait à
jour. Un chemin qui commence seulement comme la valeur attendue est différent.

#### Scenario: Option ajoutée
- **GIVEN** une entrée gérée de Claude Code à laquelle l'utilisateur a ajouté `--tools core`, et un programme déplacé
- **WHEN** l'utilisateur ouvre la page des clients puis installe
- **THEN** l'entrée est inchangée, et le client est signalé comme modifié avec la commande à lancer

#### Scenario: Racine au nom proche
- **GIVEN** un registre qui porte `D:\donnees` et une entrée modifiée à la main vers `D:\donnees-2`
- **WHEN** la détection s'exécute
- **THEN** l'entrée est signalée comme modifiée, pas comme conforme

#### Scenario: Sortie inconnue
- **GIVEN** un client dont `mcp get` rend une forme que le gestionnaire ne connaît pas
- **WHEN** la réparation est demandée
- **THEN** rien n'est retiré, et le message dit que l'entrée n'a pas pu être lue

### Requirement: Un client n'est annoncé configuré que s'il porte les valeurs demandées

Après la configuration, l'installeur DOIT (MUST) comparer, pour chaque client choisi, la commande et les racines du registre
à celles demandées. Un écart DOIT être annoncé sur la page de fin et dans le journal, avec le nom du client ; il n'annule
pas l'installation du programme.

#### Scenario: Client resté périmé
- **GIVEN** deux clients choisis, dont un dont la réparation a échoué
- **WHEN** l'installation se termine
- **THEN** la page de fin nomme le client resté périmé et ne le dit pas configuré
- **AND** l'autre client porte les valeurs demandées
