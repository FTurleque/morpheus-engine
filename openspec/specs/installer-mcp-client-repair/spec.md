# installer-mcp-client-repair Specification

## Purpose

Garantir qu'une réparation annoncée par l'installeur Windows pour un client MCP en ligne de commande est faite, ou que son
échec est dit. Page durable : `/docs/developer/specifications/installer-mcp-client-repair.md`.

## Requirements

### Requirement: Une entrée périmée écrite par MORPHEUS est réparée

Quand un client en ligne de commande choisi porte une entrée `morpheus` gérée, conforme au registre et différente des
valeurs demandées, le gestionnaire DOIT (MUST) la remplacer par les commandes officielles du client, relire l'entrée, puis
mettre à jour le registre. Il DOIT journaliser la réparation. Un client dont le comportement réel n'a pas été relevé NE DOIT PAS
(MUST NOT) être réparé : son entrée est conservée et signalée, avec la commande, quand il en existe une.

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
dire et donner la marche à suivre. Le registre DOIT décrire l'entrée réellement en place. Si l'entrée relue est illisible, ou
si le client ne répond pas, il DOIT la laisser, garder le registre inchangé et le dire.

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

#### Scenario: Entrée illisible après l'ajout
- **GIVEN** un client qui, après l'ajout, répond d'une façon inconnue ou ne répond pas
- **WHEN** la réparation est tentée
- **THEN** l'entrée est laissée, le registre est inchangé, et le message dit que l'entrée n'a pas pu être vérifiée

### Requirement: Une entrée complétée par l'utilisateur est conservée

Le gestionnaire NE DOIT PAS (MUST NOT) réparer une entrée dont la commande, les arguments, une racine ou une variable
diffère de ce qu'il a écrit, ou dont il ne sait pas lire la forme. Il DOIT la signaler, avec la commande qui la mettrait à
jour quand il en existe une. Un chemin qui commence seulement comme la valeur attendue est différent.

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

#### Scenario: Valeurs masquées par le client
- **GIVEN** Codex géré, dont `mcp get` masque la valeur des variables, et un registre à jour
- **WHEN** l'installeur est relancé, puis MORPHEUS est désinstallé
- **THEN** l'entrée est inchangée, et elle est dite non relisible, pas modifiée
- **AND** la désinstallation donne `codex mcp remove morpheus`

### Requirement: Un client n'est annoncé configuré que s'il porte les valeurs demandées

Après la configuration, l'installeur DOIT (MUST) comparer aux valeurs demandées, pour chaque client choisi, ce que cette
exécution a trouvé dans le client, puis la commande et les racines du registre. Un écart DOIT être annoncé sur la page de fin et dans le journal, avec le nom du client ; il n'annule
pas l'installation du programme. Une entrée acceptée, mais non relisible, DOIT être annoncée comme telle, sans échec.

#### Scenario: Client resté périmé
- **GIVEN** deux clients choisis, dont un dont la réparation a échoué
- **WHEN** l'installation se termine
- **THEN** la page de fin nomme le client resté périmé et ne le dit pas configuré
- **AND** l'autre client porte les valeurs demandées

#### Scenario: Entrée retirée par l'utilisateur
- **GIVEN** un registre qui porte les valeurs demandées, et un client dont l'utilisateur a retiré l'entrée et qui refuse l'ajout
- **WHEN** l'installation se termine
- **THEN** le client n'est pas dit configuré, et le registre ne le déclare plus

#### Scenario: Entrée acceptée, non relisible
- **GIVEN** Codex, qui accepte l'ajout et masque la valeur des variables
- **WHEN** l'installation se termine
- **THEN** la page de fin et `install.log` disent que l'entrée est acceptée et n'a pas pu être relue
- **AND** Codex n'est pas dit configuré, et la configuration n'échoue pas
