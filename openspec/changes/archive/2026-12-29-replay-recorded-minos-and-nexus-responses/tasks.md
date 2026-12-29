# Tâches : rejouer des réponses réelles de MINOS et de NEXUS

## Précisions de réalisation

- L'agent enregistre lui-même, dans des répertoires jetables sous WSL, `MINOS_HOME` et `NEXUS_HOME` pointant dessus ; il ne lit ni ne modifie les répertoires habituels des deux moteurs.
- Commencer par l'essai d'enregistrement. S'il échoue avec le projet Java, essayer un projet neutre TypeScript ; s'il échoue encore, s'arrêter et le dire : le change est écarté.
- Appliquer `ServerLocationDisclosure` aux valeurs JSON décodées, et relever l'empreinte de l'arbre du projet neutre à la place d'un commit.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Prérequis d'environnement

- [x] 1.1 Préparer un MINOS jetable : version choisie, répertoire de données et base dédiés, ou conteneur jetable — exigence : Un enregistrement ne provient que d'un projet neutre et ne divulgue rien ;
  vérification : `minos index` réussit sur le projet neutre et le projet est le seul connu
  - Preuve : le 2026-12-29, sous WSL, `minos index` rend `SUCCEEDED` et `minos project list` un seul projet ; aucune base n'a été nécessaire.
- [x] 1.2 Préparer un NEXUS jetable avec un répertoire de données distinct du répertoire habituel — exigence : Un enregistrement ne provient que d'un projet neutre et ne divulgue rien ; vérification :
  `list_projects` ne rend que le projet neutre, et le répertoire habituel n'a pas changé de date
  - Preuve : le 2026-12-29, `nexus project list` rend un seul projet ; les répertoires habituels des deux pairs gardent leurs dates, sous Windows et sous WSL.
- [x] 1.3 Relever version, commit et SHA-256 de chaque JAR — exigence : Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée ; vérification : valeurs reportées dans `peer.properties`
  - Preuve : versions lues dans les manifestes, SHA-256 calculés ; les manifestes ne portent pas de commit, il est déduit des dates (page durable).

## 2. Outil d'enregistrement

- [x] 2.1 Écrire le projet neutre dans les ressources de test du module MINOS — exigence : Un enregistrement ne provient que d'un projet neutre et ne divulgue rien ; vérification : il se compile seul et ne
  nomme aucun projet réel
  - Preuve : `mvn clean verify` réussit sur le projet copié seul ; il n'a aucune dépendance.
- [x] 2.2 Écrire les tests de refus de `PeerResponseRecorder` face au serveur factice : répertoire absent, répertoire par défaut, projet
  en trop, emplacement étranger — exigence : Un enregistrement ne provient que d'un projet neutre et ne divulgue rien ; vérification : chaque cas échoue d'abord, et aucun fichier n'est créé
  - Preuve : chaque refus retiré de l'outil fait échouer son test, dans les deux modules (six échecs sur neuf tests par module), puis 9 tests verts par module.
- [x] 2.3 Écrire `PeerResponseRecorder` dans les deux modules — exigence : Un enregistrement ne provient que d'un projet neutre et ne divulgue rien ; vérification : 2.2 passe, racine remplacée et déclarée

## 3. Enregistrement réel

- [x] 3.1 Enregistrer MINOS, relire les fichiers, puis les versionner — exigence : Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée, Un enregistrement ne provient que d'un projet neutre et ne divulgue rien ; vérification : enregistrement réel,
  contrôle automatique des emplacements, relecture par un second agent ; au moins un symbole rendu
  - Preuve : le 2026-12-29, 7 symboles rendus par le vrai pair ; `RecordedPeerShapeTest#theVersionedRecordingIsFit` vert ; la relecture par un second agent ne trouve aucune divulgation. La description de la pull request porte la relecture du mainteneur.
- [x] 3.2 Enregistrer NEXUS, de même — exigence : Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée, Un enregistrement ne provient que d'un projet neutre et ne divulgue rien ; vérification : la même qu'en 3.1 ; au moins un élément par contexte
  - Preuve : le 2026-12-29, un élément par contexte et une exclusion expliquée ; mêmes contrôle et relecture qu'en 3.1.

## 4. Rejeu et contrôles

- [x] 4.1 Écrire `RecordedPeerServer` et `RecordedPeerResponsesTest` pour MINOS — exigence : Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée ; vérification : valeurs exactes
- [x] 4.2 De même pour NEXUS — exigence : Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée ; vérification : valeurs exactes, `explain` vrai et faux
- [x] 4.3 Écrire `RecordedPeerShapeTest` dans les deux modules : fiche complète, champs lus présents, aucun emplacement — exigence : Un écart de forme entre l'enregistrement et la passerelle fait échouer le build,
  Un enregistrement ne provient que d'un projet neutre et ne divulgue rien ; vérification : passe sur les fichiers versionnés
- [x] 4.4 Planter un champ renommé, un type changé, un outil retiré, un champ ajouté et un chemin par système — exigence : Un écart de forme entre l'enregistrement et la passerelle fait échouer le build, Un enregistrement ne provient que d'un projet neutre et ne divulgue rien ;
  vérification : les quatre premiers défauts échouent en se nommant, le champ ajouté passe

## 5. Documentation

- [x] 5.1 Créer la page durable `mcp-peer-response-contract.md`, avec exigences, matrice et vues, et l'inscrire à l'index — exigence : Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée ;
  vérification : diagrammes rendus
  - Preuve : le 2026-12-29, page inscrite à l'index ; les cinq vues, celle de `design.md` comprise, sont rendues sans erreur par la campagne.
- [x] 5.2 Écrire la procédure de réenregistrement dans `INTEGRATIONS.md` (développeur) et mettre `ROADMAP.md` à jour — exigence : Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée ;
  vérification : relecture

## 6. Vérification finale

- [x] 6.1 `openspec validate replay-recorded-minos-and-nexus-responses --strict`
- [x] 6.4 `./mvnw dependency:analyze`
  - Preuve : le 2026-12-29, « No dependency problems found » pour les 17 modules analysés.
- [x] 6.6 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris
  - Preuve : le 2026-12-29, arbre de ce changement sur `5dd7431a6`, Windows, `BUILD SUCCESS`, 6 315 exécutions, 0 échec, 23 sautées, dont 1 350 dans `morpheus-architecture-tests`, aucune sautée. Commande : celle de `docs/project/fury.md` pour tous les modules, qui écarte `CoverageQualityGateTest` et `ProviderPluginPlatformContractTest`.

## Workflow follow-up

- Le mainteneur clôt l'issue #419 après la fusion
