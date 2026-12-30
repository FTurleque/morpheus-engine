## ADDED Requirements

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
