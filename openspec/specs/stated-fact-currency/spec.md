# stated-fact-currency Specification

## Purpose
Garantir qu'un document vivant qui recopie un fait dont la source est lisible par un test (valeur de cliquet, nom de
paquet) est comparé à cette source par le build, pour les agents et les contributeurs qui le lisent avant d'agir. Page
durable : [stated-fact-currency](/docs/developer/specifications/stated-fact-currency.md).

## Requirements

### Requirement: Une valeur de cliquet qu'une page de règles recopie sous le nom de sa clé DOIT égaler cette clé

Quand une page de `.claude/rules/` écrit, dans une même ligne de table, une clé de `config/m21-quality-ratchets.properties`
en span de code suivie d'une valeur, le build DOIT (MUST) comparer cette valeur à celle de la clé et échouer en nommant
la page, la clé et les deux valeurs ; une clé écrite que le fichier ne déclare pas DOIT aussi faire échouer le build.

#### Scenario: Un cliquet relevé sans la page de règles

- **GIVEN** la table de `.claude/rules/coverage.md` qui recopie `testsMinimum`
- **WHEN** la clé est relevée dans `config/m21-quality-ratchets.properties` et la page n'est pas modifiée
- **THEN** la suite d'architecture échoue et nomme `.claude/rules/coverage.md`, `testsMinimum` et les deux valeurs
- **AND** le fichier de cliquets reste la seule source que lisent les validateurs

#### Scenario: Une clé retirée du fichier

- **GIVEN** une table de `.claude/rules/` qui recopie une clé et sa valeur
- **WHEN** une page de règles recopie une clé que `config/m21-quality-ratchets.properties` ne déclare plus
- **THEN** la suite d'architecture échoue et nomme la page et la clé

#### Scenario: Une mesure datée n'est pas comparée

- **GIVEN** un paragraphe daté de `.claude/rules/coverage.md` qui rapporte une requalification passée, sans clé en span
  de code dans une ligne de table
- **WHEN** la suite d'architecture s'exécute
- **THEN** ce paragraphe n'est pas comparé et n'est pas réécrit

#### Scenario: Le contrôle a trouvé des valeurs à comparer

- **WHEN** le contrôle ne trouve aucune clé recopiée dans les pages de `.claude/rules/`
- **THEN** il échoue au lieu de passer

### Requirement: Un nom de paquet `com.morpheus` cité dans un changement OpenSpec actif DOIT exister dans les sources du réacteur

Tout nom de paquet commençant par `com.morpheus.` qu'un fichier Markdown de `openspec/changes/` hors `archive/` cite
DOIT (MUST) être un paquet, ou le préfixe d'un paquet, déclaré par une source principale ou de test d'un module du POM
racine ; le build DOIT échouer en nommant le fichier, la ligne et le paquet sinon. Un nom de classe qualifié est jugé
sur son paquet.

#### Scenario: Le paquet supprimé par un renommage

- **GIVEN** le `design.md` de `resolve-both-mcp-peers-through-one-settings-resolver` dont la ligne 13 cite, sans
  marque, le paquet que le renommage `681794cb` a supprimé
- **WHEN** la suite d'architecture s'exécute
- **THEN** elle échoue et nomme le fichier, la ligne 13 et le paquet
- **AND** aucun fichier du changement n'est réécrit par le test

#### Scenario: Un paquet existant cité sous plusieurs formes

- **GIVEN** les sources du réacteur, qui déclarent les paquets `com.morpheus.api`, `com.morpheus.application.security`
  et `com.morpheus.transport.mcp`
- **WHEN** un changement actif cite `com.morpheus.api..`, `com.morpheus.application.security.PeerLaunchSettingsResolver`
  ou `com.morpheus.transport.mcp`
- **THEN** aucune de ces mentions n'est refusée

#### Scenario: Une archive cite un ancien nom

- **WHEN** un fichier de `openspec/changes/archive/` cite un paquet qui n'existe plus
- **THEN** le contrôle ne le lit pas

#### Scenario: Aucun changement actif

- **WHEN** `openspec/changes/` ne contient aucun changement hors `archive/`
- **THEN** le contrôle passe sans rien lire, et son test sur corpus prouve qu'il refuse un paquet inexistant

### Requirement: Seule une mention marquée « (ancien nom) » ou « (à créer) » DOIT être admise pour un paquet absent des sources

Un paquet absent des sources DOIT (MUST) être admis quand son span de code est suivi, dans la même ligne, de la marque
« (ancien nom) » ou « (à créer) », et seulement alors ; aucune liste d'exceptions tenue dans le test NE DOIT (MUST NOT)
admettre une mention.

#### Scenario: Un renommage raconté

- **WHEN** un changement actif écrit `` `com.morpheus.integration.mcp` (ancien nom) `` pour dire d'où vient un paquet
- **THEN** la mention est admise

#### Scenario: Un paquet qu'un changement propose de créer

- **GIVEN** un paquet qu'aucune source du réacteur ne déclare
- **WHEN** un changement actif écrit le nom d'un paquet qui n'existe pas encore suivi de « (à créer) »
- **THEN** la mention est admise tant que le paquet n'existe pas

#### Scenario: Une marque restée après la création

- **GIVEN** un changement actif qui cite un paquet suivi de « (à créer) »
- **WHEN** un paquet marqué « (à créer) » existe désormais dans les sources
- **THEN** la suite d'architecture échoue et demande de retirer la marque

#### Scenario: Une autre formulation n'est pas une marque

- **GIVEN** un changement actif qui cite un paquet absent des sources
- **WHEN** la ligne dit « renommé depuis » ou « formerly » sans la marque
- **THEN** la mention est refusée comme un paquet inexistant

### Requirement: Une version produit courante qu'une page de gouvernance IA énonce DOIT égaler la version du POM racine

Quand une page de gouvernance IA énonce la version produit courante, le build DOIT (MUST) la comparer à la version du
POM racine, celle que `ProductMetadata.version()` rapporte, et échouer en nommant la page et les deux valeurs. Une
version qui n'a pas la forme d'un énoncé courant est un relevé daté et NE DOIT PAS (MUST NOT) être comparée.

#### Scenario: La forme d'un énoncé courant

- **WHEN** une page écrit une version `X.Y.Z` en gras ou en span de code juste après `:morpheus-engine`, « baseline »,
  « actuellement », « version courante » ou « version produit »
- **THEN** cette version est comparée à celle du POM racine

#### Scenario: Un passage de version qui ne touche que le POM

- **GIVEN** `AGENTS.md` qui écrit « la baseline **1.2.2** »
- **WHEN** la version du POM racine change et la page n'est pas modifiée
- **THEN** la suite d'architecture échoue et nomme `AGENTS.md` et les deux versions

#### Scenario: Une release datée n'est pas comparée

- **WHEN** une page écrit « livré dans 1.2.0 » ou « la 1.2.1 publiée »
- **THEN** ces mentions ne sont pas lues

#### Scenario: Le contrôle a trouvé une version courante à comparer

- **WHEN** le contrôle ne trouve aucune version courante dans les pages parcourues
- **THEN** il échoue au lieu de passer

### Requirement: Un nom d'installeur cité par un guide utilisateur actif DOIT porter la version du POM racine

Tout nom de fichier d'installeur ou d'archive de distribution de MORPHEUS cité par une page active de `docs/user/` DOIT
(MUST) porter la version que déclare le POM racine. Une page qui en cite un d'une autre version DOIT faire échouer le
build, qui nomme la page, la ligne et la version lue. Les guides de mise à niveau et les notes de version, exemptés par leur
nom, NE DOIVENT PAS (MUST NOT) être lus par ce contrôle.

#### Scenario: Guide à la version courante
- **GIVEN** un guide actif qui cite l'installeur Windows et l'archive Linux à la version du POM
- **WHEN** la suite de build s'exécute
- **THEN** elle passe

#### Scenario: Guide resté à une version passée
- **GIVEN** un guide actif qui cite `MORPHEUS-1.0.0-windows-x64-setup.exe` alors que le POM déclare une autre version
- **WHEN** la suite de build s'exécute
- **THEN** elle échoue et nomme la page, la ligne et `1.0.0`

#### Scenario: Guide de mise à niveau
- **GIVEN** un guide de mise à niveau qui cite l'installeur de la version qu'il décrit
- **WHEN** la suite de build s'exécute
- **THEN** ce guide n'est pas lu, et le contrôle passe

#### Scenario: Aucun nom d'installeur trouvé
- **GIVEN** des pages actives dont aucune ne cite de nom d'installeur
- **WHEN** la suite de build s'exécute
- **THEN** elle échoue : le contrôle ne passe pas sur un ensemble vide

### Requirement: Un exemple de requête d'un guide utilisateur actif DOIT être accepté par l'analyseur du DSL

Le build DOIT (MUST) lire chaque exemple de requête d'une page active de `docs/user/` (entité, filtre, tri, champs) et le
refuser quand l'analyseur du produit le refuse, en nommant la page, la ligne et le diagnostic. Un filtre, un tri ou une
liste de champs écrit sans entité DOIT aussi être refusé. Les guides de mise à niveau et les notes de version ne sont pas
lus. Un contrôle qui ne lit aucun exemple DOIT échouer.

#### Scenario: Les exemples de la révision courante sont acceptés

- **GIVEN** des pages actives dont chaque exemple de requête emploie des champs de son entité
- **WHEN** le contrôle est exécuté
- **THEN** il réussit et a lu au moins un exemple

#### Scenario: Un exemple filtre un champ que son entité ne porte pas

- **GIVEN** une page active dont une commande interroge `requirement` avec le filtre `status eq CURRENT`
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page, la ligne et le diagnostic `QUERY_FIELD_UNKNOWN`

#### Scenario: Un exemple projette un champ que son entité ne porte pas

- **GIVEN** une page active dont une commande interroge `requirement` avec les champs `id,title,status`
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page, la ligne et le champ `status`

#### Scenario: Un filtre est donné en exemple sans son entité

- **GIVEN** une page active dont un exemple écrit une option de filtre sans option d'entité
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page et la ligne, et demande l'entité de l'exemple

#### Scenario: Un relevé daté garde ses exemples d'époque

- **GIVEN** une note de version dont un exemple emploie un champ retiré depuis
- **WHEN** le contrôle est exécuté
- **THEN** cet exemple n'est pas lu et ne fait pas échouer le contrôle

#### Scenario: Aucun exemple n'est lu

- **GIVEN** des pages actives sans aucun exemple de requête
- **WHEN** le contrôle est exécuté
- **THEN** il échoue parce qu'il n'a rien jugé

### Requirement: Un numéro d'ADR cité par une page de gouvernance IA DOIT désigner un ADR du registre en vigueur

Chaque numéro d'ADR qu'une page de gouvernance IA écrit sous la forme `ADR-NNNN` ou `PRÉFIXE-NNNN`, ou dans une colonne de
table intitulée « ADR », DOIT (MUST) être celui d'un ADR de `docs/architecture/adr/`. Un écart DOIT faire échouer le build en
nommant la page, la ligne et le numéro, et en disant si l'ADR est archivé. Un contrôle qui ne lit aucun numéro DOIT échouer.

#### Scenario: Les pages de la révision courante citent des ADR en vigueur

- **GIVEN** des pages de gouvernance IA dont chaque numéro cité est au registre
- **WHEN** le contrôle est exécuté
- **THEN** il réussit et a lu au moins un numéro

#### Scenario: Une règle cite un ADR archivé

- **GIVEN** une page de règles dont une table, colonne « ADR », porte le numéro d'un ADR rangé sous `docs/project/history/adr/`
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page, la ligne et le numéro, et dit que l'ADR est archivé

#### Scenario: Une page cite un numéro jamais attribué

- **GIVEN** une page de gouvernance IA qui cite un numéro absent du registre et de l'archive
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page, la ligne et le numéro

#### Scenario: Un nombre de quatre chiffres n'est pas un ADR

- **GIVEN** une page de règles dont une table sans colonne « ADR » porte un minimum de tests à quatre chiffres
- **WHEN** le contrôle est exécuté
- **THEN** ce nombre n'est pas lu et ne fait pas échouer le contrôle

#### Scenario: Aucun numéro n'est lu

- **GIVEN** des pages de gouvernance IA sans aucun numéro d'ADR
- **WHEN** le contrôle est exécuté
- **THEN** il échoue parce qu'il n'a rien jugé

### Requirement: Une chaîne que l'audit de sécurité attend d'un fichier DOIT se lire dans ce fichier

La commande d'audit de sécurité DOIT (MUST) écrire chaque chaîne attendue ou interdite dans une table qui nomme son fichier.
Le build DOIT échouer quand le fichier nommé n'existe pas ou n'est pas unique, quand une chaîne attendue n'y est pas, ou
quand une chaîne interdite y est, en nommant la ligne, le fichier et la chaîne. Une table absente ou vide DOIT le faire échouer.

#### Scenario: Les attentes de la révision courante sont vraies

- **GIVEN** la commande d'audit et le code de la révision courante
- **WHEN** le contrôle est exécuté
- **THEN** il réussit et a lu au moins une chaîne attendue et une chaîne interdite

#### Scenario: Une chaîne a suivi une extraction

- **GIVEN** une ligne qui attend `TOKEN_BYTES = 32` dans un fichier dont cette constante a été déplacée
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la ligne, le fichier et la chaîne absente

#### Scenario: Une chaîne interdite apparaît

- **GIVEN** une ligne qui interdit `Access-Control-Allow-Origin` dans un fichier qui la contient
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la ligne, le fichier et la chaîne

#### Scenario: Le fichier nommé a disparu

- **GIVEN** une ligne qui nomme un fichier que le dépôt ne contient plus
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la ligne et le fichier, y compris pour une chaîne interdite

#### Scenario: La table a été retirée

- **GIVEN** une commande d'audit sans table de chaînes
- **WHEN** le contrôle est exécuté
- **THEN** il échoue parce qu'il n'a rien jugé

### Requirement: Un test cité par une page de spécification DOIT exister avec la méthode nommée

Une page de `docs/developer/specifications/` qui cite en code une classe de test DOIT (MUST) citer une classe du dépôt, et la
méthode accolée à cette classe DOIT y être déclarée. Une méthode citée seule (`#méthode`) DOIT être déclarée par au moins un
test. Un écart DOIT faire échouer le build en nommant la page, la ligne et la citation. Un nom qui ne désigne pas un test
DOIT figurer dans une liste, avec sa raison. Un contrôle qui ne lit rien DOIT échouer.

#### Scenario: Les pages de la révision courante citent des tests qui existent

- **GIVEN** des pages dont chaque classe et chaque méthode citées sont déclarées
- **WHEN** le contrôle est exécuté
- **THEN** il réussit et a lu au moins une classe, une méthode accolée et une méthode seule

#### Scenario: Une méthode accolée à sa classe a été renommée

- **GIVEN** une page qui cite `KeptTest#renamed`, ou un lien vers `KeptTest` suivi de `#renamed`, et une classe `KeptTest` sans cette méthode
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page, la ligne, la classe et la méthode

#### Scenario: Une méthode est écrite après un alias

- **GIVEN** une page qui écrit `` `K` = `KeptTest` `` puis `K#renamed`, et une classe `KeptTest` sans cette méthode
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page, la ligne et la citation
- **AND** un alias que la page ne déclare pas fait échouer le contrôle

#### Scenario: Une méthode citée seule n'existe nulle part

- **GIVEN** une page qui cite `#gone` et aucun test Java ni Python qui déclare `gone`
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page, la ligne et la méthode

#### Scenario: Une classe de test citée a disparu

- **GIVEN** une page qui cite `RemovedTest`, absente du dépôt et de la liste des mentions
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page, la ligne et la classe

#### Scenario: Une page raconte un test supprimé

- **GIVEN** une page qui cite un test supprimé et une mention de cette citation avec sa raison
- **WHEN** le contrôle est exécuté
- **THEN** la citation est admise pour cette page seulement
- **AND** une mention sans raison, ou que plus aucune page ne porte, fait échouer le contrôle

#### Scenario: Un bloc de code n'est pas une citation

- **GIVEN** une page dont un bloc de code clôturé contient `RemovedTest#holds`
- **WHEN** le contrôle est exécuté
- **THEN** ce texte n'est pas lu et ne fait pas échouer le contrôle

#### Scenario: Rien n'est lu

- **GIVEN** un dossier de spécifications sans aucune citation de test
- **WHEN** le contrôle est exécuté
- **THEN** il échoue parce qu'il n'a rien jugé

### Requirement: Une page de spécification DOIT nommer un changement qui existe

Une cellule de la colonne du changement, dans une table de traçabilité de `docs/developer/specifications/`, qui annonce un
changement actif DOIT (MUST) écrire son nom en code, et ce nom DOIT être celui d'un changement actif. Un nom daté cité dans une
page DOIT être celui d'un dossier de `openspec/changes/archive/`. Un écart DOIT faire échouer le build en nommant la page, la
ligne et la mention.

#### Scenario: Aucune colonne du changement n'est lue

- **GIVEN** un dossier de spécifications sans table qui ait une colonne du changement
- **WHEN** le contrôle est exécuté
- **THEN** il échoue parce qu'il n'a jugé aucune colonne

#### Scenario: Un changement actif est nommé

- **GIVEN** une table qui écrit « changement actif » suivi du nom en code d'un dossier de `openspec/changes/`
- **WHEN** le contrôle est exécuté
- **THEN** la mention est admise

#### Scenario: Un changement actif est anonyme

- **GIVEN** une table de traçabilité dont une cellule dit seulement « changement actif »
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page et la ligne

#### Scenario: Le changement a été archivé depuis

- **GIVEN** une table qui dit actif un changement dont le dossier est passé sous `openspec/changes/archive/`
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page, la ligne et le nom du dossier d'archive

#### Scenario: Un changement archivé n'existe pas

- **GIVEN** une page qui cite un nom daté absent de `openspec/changes/archive/`
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page, la ligne et le nom
