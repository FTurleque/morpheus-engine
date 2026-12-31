# maven-artifact-integrity Specification

## Purpose

Garantir que tout artefact que Maven résout pour construire MORPHEUS est vérifié par sa somme de contrôle, et que le
build qui produit une release ne réutilise pas un cache rempli par d'autres exécutions. Page durable à créer :
`docs/developer/specifications/maven-artifact-integrity.md`.

Documentation durable (vue consolidée, diagrammes, traçabilité) : [docs/developer/specifications/maven-artifact-integrity.md](../../../docs/developer/specifications/maven-artifact-integrity.md).

## Requirements

### Requirement: Toute résolution Maven du dépôt DOIT échouer sur une somme de contrôle absente ou fausse

`.mvn/maven.config` DOIT (MUST) porter `--strict-checksums`, pour que toute exécution du wrapper du dépôt refuse un
artefact dont la somme de contrôle manque ou ne correspond pas, et le build DOIT échouer quand ce réglage est absent, en
nommant le fichier et l'option.

#### Scenario: Un artefact altéré sur le dépôt distant est refusé au téléchargement

- **GIVEN** un dépôt distant ou un miroir qui sert un artefact dont le contenu ne correspond pas à sa somme publiée
- **WHEN** `./mvnw` télécharge cet artefact
- **THEN** la résolution échoue sur une erreur de somme de contrôle qui nomme l'artefact
- **AND** le build s'arrête sans produire de livrable

#### Scenario: Le réglage retiré fait échouer le build

- **GIVEN** `.mvn/maven.config` qui porte `--strict-checksums` sur une ligne
- **WHEN** `--strict-checksums` est retiré de `.mvn/maven.config`, ou le fichier supprimé
- **THEN** la suite d'architecture échoue et nomme `.mvn/maven.config` et l'option
- **AND** aucun fichier n'est réécrit par le test

#### Scenario: Le reactor se construit à cache vide sous le réglage

- **GIVEN** un dépôt Maven local vide
- **WHEN** `./mvnw clean verify` s'exécute
- **THEN** toutes les dépendances et tous les plugins sont résolus avec leur somme vérifiée et le build passe

### Requirement: Le build de release NE DOIT PAS restaurer un cache Maven rempli par une autre exécution

Les jobs de `.github/workflows/release.yml` qui exécutent Maven NE DOIVENT PAS (MUST NOT) restaurer de cache du dépôt
Maven local (`cache: maven` d'`actions/setup-java`, ou `actions/cache` sur `~/.m2`), et le build DOIT échouer sinon en
nommant le job.

#### Scenario: Les jobs de release résolvent depuis le dépôt distant

- **GIVEN** le workflow de release après ce changement
- **WHEN** le test de contrat lit ses jobs
- **THEN** aucun job qui lance `./mvnw` ou un script de construction ne restaure de cache Maven
- **AND** le test passe

#### Scenario: Un cache réintroduit fait échouer le build

- **GIVEN** un job de `release.yml` qui lance `./mvnw` ou un script de construction sans cache Maven
- **WHEN** `cache: maven` est ajouté à l'étape `actions/setup-java` d'un job de release
- **THEN** la suite d'architecture échoue et nomme le job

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
