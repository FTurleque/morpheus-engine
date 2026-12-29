# installer-chosen-roots Specification

## Purpose

Garantir que les racines de données et de configuration choisies par l'utilisateur restent les mêmes d'une version à
l'autre et pour tous les points d'entrée de MORPHEUS. Page durable : `/docs/developer/specifications/installer-chosen-roots.md`.

## Requirements

### Requirement: L'installeur reprend les racines de l'installation précédente

Après une installation réussie, l'installeur DOIT (MUST) mémoriser les deux racines effectives. À l'installation suivante,
interactive ou silencieuse, il DOIT proposer dans cet ordre : une racine nommée sur la ligne de commande, la racine
mémorisée, la valeur utilisateur de la variable MORPHEUS, la racine du registre des clients IA, puis la valeur par défaut.
Le type Avancé DOIT être présélectionné quand une racine diffère de la valeur par défaut.

#### Scenario: Mise à jour d'une installation Avancée
- **GIVEN** une installation Avancée dont les données sont dans `D:\donnees`
- **WHEN** l'utilisateur lance l'installeur suivant sans rien changer
- **THEN** le type Avancé et `D:\donnees` sont présélectionnés et appliqués
- **AND** aucun client IA géré n'est signalé à réparer pour ses racines

#### Scenario: Mise à jour silencieuse
- **GIVEN** la même installation
- **WHEN** l'installeur suivant est lancé en silencieux sans nommer de racine
- **THEN** les racines effectives restent celles mémorisées, et `install.log` les nomme

#### Scenario: Version antérieure qui ne mémorisait rien
- **GIVEN** une installation Avancée sans racine mémorisée ni variable, dont le registre des clients porte `D:\donnees`
- **WHEN** l'utilisateur lance l'installeur
- **THEN** `D:\donnees` est proposé en type Avancé

#### Scenario: Installation refusée
- **GIVEN** des racines mémorisées et un remplacement que le moteur refuse
- **WHEN** l'installeur se termine
- **THEN** les racines mémorisées et les variables utilisateur sont inchangées

### Requirement: Une installation silencieuse accepte des racines nommées

L'installeur DOIT (MUST) accepter `/MORPHEUSDATADIR` et `/MORPHEUSCONFIGDIR`. Une valeur vide, relative ou située sous le
répertoire du programme DOIT faire échouer l'installation avant tout remplacement, avec un motif qui nomme le paramètre.

#### Scenario: Racine nommée
- **WHEN** l'installeur est lancé en silencieux avec `/MORPHEUSDATADIR="D:\donnees"`
- **THEN** cette racine est effective et mémorisée
- **AND** la configuration garde sa valeur précédente

#### Scenario: Chemin relatif
- **WHEN** l'installeur est lancé avec `/MORPHEUSDATADIR=donnees`
- **THEN** il échoue avec un code non nul, `install.log` nomme `/MORPHEUSDATADIR` et rien n'est remplacé

### Requirement: Une installation silencieuse ne touche que les clients nommés

Une installation silencieuse NE DOIT PAS (MUST NOT) modifier l'entrée d'un client IA que `/MORPHEUSMCPCLIENTS` ne nomme
pas, même si cette entrée est gérée et à réparer. Elle DOIT écrire dans `install.log` les clients laissés à réparer.

#### Scenario: Client à réparer non nommé
- **GIVEN** Claude Desktop géré avec une racine différente de la racine effective
- **WHEN** l'installeur est lancé en silencieux sans `/MORPHEUSMCPCLIENTS`
- **THEN** la configuration de Claude Desktop est identique octet pour octet
- **AND** `install.log` nomme `claude-desktop` et la raison

#### Scenario: Client à réparer nommé
- **GIVEN** la même situation
- **WHEN** l'installeur est lancé avec `/MORPHEUSMCPCLIENTS=claude-desktop`
- **THEN** l'entrée de Claude Desktop porte les racines effectives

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
- **GIVEN** Claude Code géré sur `D:\donnees`, dont le gestionnaire ne sait pas mettre l'entrée à jour
- **WHEN** l'utilisateur choisit `E:\donnees`, passe la page des clients et installe
- **THEN** la case est inactive et décochée, et la page comme le résumé disent que le client garde son entrée sur `D:\donnees`
- **AND** l'entrée est inchangée, et `install.log` nomme `claude-code`

### Requirement: Les racines personnalisées valent aussi pour le terminal

Quand une racine choisie ou mémorisée diffère de la valeur par défaut, l'installeur DOIT (MUST) écrire `MORPHEUS_DATA_DIR`
et `MORPHEUS_CONFIG_DIR` dans l'environnement utilisateur et l'annoncer dans le résumé. Il NE DOIT PAS remplacer une valeur
qu'il n'a pas écrite : il la garde et la nomme. Au retour aux valeurs par défaut et à la désinstallation, il DOIT retirer
chaque variable qui porte encore la valeur qu'il a écrite.

#### Scenario: Racines personnalisées
- **GIVEN** aucune variable MORPHEUS dans l'environnement utilisateur
- **WHEN** une installation Avancée réussit avec `D:\donnees`
- **THEN** `morpheus` lancé dans un nouveau terminal ouvre la base de `D:\donnees`
- **AND** le résumé avait annoncé que les commandes du terminal utiliseraient ce répertoire

#### Scenario: Installation Standard
- **WHEN** une première installation Standard réussit
- **THEN** aucune variable MORPHEUS n'est écrite

#### Scenario: Valeur écrite par l'utilisateur
- **GIVEN** `MORPHEUS_DATA_DIR` posée par l'utilisateur sur `F:\base`
- **WHEN** il choisit `D:\donnees` dans l'installeur
- **THEN** la variable garde `F:\base`, et le résumé et `install.log` disent que le terminal reste sur `F:\base`

#### Scenario: Désinstallation
- **GIVEN** deux variables écrites par l'installeur, dont une modifiée depuis par l'utilisateur
- **WHEN** MORPHEUS est désinstallé
- **THEN** la variable intacte a disparu et la variable modifiée est toujours là
- **AND** les répertoires de données et de configuration sont en place

#### Scenario: Racine reprise du seul registre des clients
- **GIVEN** une racine que seul le registre des clients IA porte
- **WHEN** l'installeur est lancé en silencieux sans nommer de racine
- **THEN** aucune variable n'est écrite, et `install.log` dit que le terminal garde sa base
