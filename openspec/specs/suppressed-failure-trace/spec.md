# suppressed-failure-trace Specification

## Purpose
Define what the product leaves behind when it deliberately does not propagate a failure.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/suppressed-failure-trace.md](../../../docs/developer/specifications/suppressed-failure-trace.md).

## Requirements

### Requirement: A deliberately swallowed failure SHALL be counted under a named family

Every `catch` of the product that does not rethrow MUST either record the failure - increment the counter of its family
and emit an event when a sink is active - or appear in a closed list with the reason it is not a failure.

#### Scenario: A broken optional adapter is visible

- **WHEN** a reasoning adapter present on the class path fails to load
- **THEN** the adapter is absent from the list as today, and the counter of the adapter-discovery family has moved by
  one

#### Scenario: The counter moves with logs off

- **WHEN** a failure is swallowed while the operational log mode is off
- **THEN** the counter of its family is incremented all the same

#### Scenario: A new silent catch fails the build

- **GIVEN** a closed list that names each `catch` allowed to stay silent, with its reason
- **WHEN** a `catch` that neither rethrows nor records is added outside the closed list
- **THEN** the architecture suite fails and names the file and the line

### Requirement: The trace SHALL name the family and the type and SHALL NOT carry the message

The event of a suppressed failure MUST carry its family and the simple name of the failure type, and MUST NOT carry the
failure's message.

#### Scenario: A message that names a location stays out

- **GIVEN** an operational log whose sink is active
- **WHEN** a swallowed failure has a message naming a server path
- **THEN** the emitted event contains the family and the type, and the path appears nowhere in it

### Requirement: The counters SHALL be served with the metrics the product already exposes

The counters of suppressed failures MUST be part of the metrics the local and the remote servers already serve, without
a new route.

#### Scenario: An operator reads them

- **GIVEN** a local or remote server whose process has swallowed a failure of a named family
- **WHEN** the metrics are requested after a swallowed failure
- **THEN** the response contains the counter of that family with its value

### Requirement: Un échec imprévu d'une commande CLI est compté sous une famille nommée

Quand une commande de la CLI répond à un échec par le code de sortie `10` (`INTERNAL_ERROR`), elle DOIT (MUST)
compter cet échec sur le recorder du processus sous la famille `cli-internal-error` avant la fin du processus, et
émettre son événement `FAILURE_SUPPRESSED` quand un journal opérationnel est actif. Un refus rendu avec un autre code
NE DOIT PAS (MUST NOT) être compté sous cette famille.

#### Scenario: Un défaut interne avec le journal JSON sur la sortie d'erreur

- **GIVEN** un processus CLI lancé avec le journal opérationnel en lignes JSON sur la sortie d'erreur
- **WHEN** une commande `portfolio` échoue sur un `NullPointerException` imprévu
- **THEN** la sortie d'erreur porte un événement `FAILURE_SUPPRESSED` dont `family` vaut `cli-internal-error` et
  `failureType` vaut `NullPointerException`, puis la ligne d'erreur de code `10`
- **AND** le message de l'échec n'apparaît pas dans l'événement

#### Scenario: Le compteur bouge journal éteint

- **GIVEN** un recorder dont le journal opérationnel est éteint
- **WHEN** une commande échoue sur un échec imprévu
- **THEN** le compteur `failure.suppressed.cli-internal-error` de ce recorder a avancé de un

#### Scenario: Un refus d'état n'est pas compté

- **GIVEN** un projet sans snapshot `ACTIVE`
- **WHEN** une commande de lecture est refusée avec le code `4`
- **THEN** le compteur `failure.suppressed.cli-internal-error` n'a pas bougé
- **AND** aucun événement de cette famille n'est émis

### Requirement: L'échec de nettoyage après commit d'une transaction SQLite est compté

Quand la remise en auto-commit d'une connexion échoue après le commit d'une transaction, le store DOIT (MUST) compter
cet échec une fois, sur le recorder avec lequel la connexion a été ouverte, sous la famille
`sqlite-post-commit-cleanup`, que la reprise réussisse, que la portée remplace sa connexion ou que la connexion soit
mise en quarantaine. La mutation validée DOIT rester rapportée comme réussie.

#### Scenario: Une connexion mise en quarantaine est visible

- **GIVEN** une connexion ouverte avec un recorder, dont la remise en auto-commit échoue après le commit, à la reprise
  comme à la première tentative, hors de toute portée
- **WHEN** une transaction est exécutée sur elle
- **THEN** la transaction rend son résultat, et le compteur `failure.suppressed.sqlite-post-commit-cleanup` du recorder
  a avancé de un
- **AND** la mutation est persistée, et la transaction suivante sur cette connexion est refusée par le message qui
  nomme la quarantaine

#### Scenario: Une reprise réussie est comptée aussi

- **GIVEN** une connexion dont la remise en auto-commit échoue une fois puis réussit à la reprise
- **WHEN** une transaction est exécutée sur elle
- **THEN** le compteur de la famille a avancé de un et la connexion reste utilisable
- **AND** la mutation est persistée

#### Scenario: Le compteur est servi par la route existante

- **GIVEN** un serveur local dont une opération a connu un échec de nettoyage après commit
- **WHEN** les métriques sont demandées
- **THEN** la réponse porte `failure.suppressed.sqlite-post-commit-cleanup` avec sa valeur, sans route nouvelle

#### Scenario: Une transaction dont le nettoyage réussit n'est pas comptée

- **GIVEN** une connexion ouverte avec un recorder
- **WHEN** une transaction est validée et la remise en auto-commit réussit du premier coup
- **THEN** le compteur de la famille n'a pas bougé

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
