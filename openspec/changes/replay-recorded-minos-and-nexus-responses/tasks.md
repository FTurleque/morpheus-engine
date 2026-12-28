# Tâches : rejouer des réponses réelles de MINOS et de NEXUS

## Précisions de réalisation

- L'agent enregistre lui-même, dans des répertoires jetables sous WSL, `MINOS_HOME` et `NEXUS_HOME` pointant dessus ; il ne lit ni ne modifie les répertoires habituels des deux moteurs.
- Commencer par l'essai d'enregistrement. S'il échoue avec le projet Java, essayer un projet neutre TypeScript ; s'il échoue encore, s'arrêter et le dire : le change est écarté.
- Appliquer `ServerLocationDisclosure` aux valeurs JSON décodées, et relever l'empreinte de l'arbre du projet neutre à la place d'un commit.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Prérequis d'environnement

- [ ] 1.1 Préparer un MINOS jetable : version choisie, répertoire de données et base dédiés, ou conteneur jetable — exigence : Un enregistrement ne provient que d'un projet neutre et ne divulgue rien ;
  vérification : `minos index` réussit sur le projet neutre et le projet est le seul connu
- [ ] 1.2 Préparer un NEXUS jetable avec un répertoire de données distinct du répertoire habituel — exigence : Un enregistrement ne provient que d'un projet neutre et ne divulgue rien ; vérification :
  `list_projects` ne rend que le projet neutre, et le répertoire habituel n'a pas changé de date
- [ ] 1.3 Relever version, commit et SHA-256 de chaque JAR — exigence : Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée ; vérification : valeurs reportées dans `peer.properties`

## 2. Outil d'enregistrement

- [ ] 2.1 Écrire le projet neutre dans les ressources de test du module MINOS — exigence : Un enregistrement ne provient que d'un projet neutre et ne divulgue rien ; vérification : il se compile seul et ne
  nomme aucun projet réel
- [ ] 2.2 Écrire les tests de refus de `PeerResponseRecorder` face au serveur factice : répertoire absent, répertoire par défaut, projet
  en trop, emplacement étranger — exigence : Un enregistrement ne provient que d'un projet neutre et ne divulgue rien ; vérification : chaque cas échoue d'abord, et aucun fichier n'est créé
- [ ] 2.3 Écrire `PeerResponseRecorder` dans les deux modules — exigence : Un enregistrement ne provient que d'un projet neutre et ne divulgue rien ; vérification : 2.2 passe, racine remplacée et déclarée

## 3. Enregistrement réel

- [ ] 3.1 Enregistrer MINOS, relire les fichiers, puis les versionner — exigence : Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée, Un enregistrement ne provient que d'un projet neutre et ne divulgue rien ; vérification : relecture par l'agent, puis par le mainteneur dans la pull request ; au moins
  un symbole rendu
- [ ] 3.2 Enregistrer NEXUS, de même — exigence : Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée, Un enregistrement ne provient que d'un projet neutre et ne divulgue rien ; vérification : au moins un élément par contexte

## 4. Rejeu et contrôles

- [ ] 4.1 Écrire `RecordedPeerServer` et `RecordedPeerResponsesTest` pour MINOS — exigence : Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée ; vérification : valeurs exactes
- [ ] 4.2 De même pour NEXUS — exigence : Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée ; vérification : valeurs exactes, `explain` vrai et faux
- [ ] 4.3 Écrire `RecordedPeerShapeTest` dans les deux modules : fiche complète, champs lus présents, aucun emplacement — exigence : Un écart de forme entre l'enregistrement et la passerelle fait échouer le build,
  Un enregistrement ne provient que d'un projet neutre et ne divulgue rien ; vérification : passe sur les fichiers versionnés
- [ ] 4.4 Planter un champ renommé, un type changé, un outil retiré, un champ ajouté et un chemin par système — exigence : Un écart de forme entre l'enregistrement et la passerelle fait échouer le build, Un enregistrement ne provient que d'un projet neutre et ne divulgue rien ;
  vérification : les quatre premiers défauts échouent en se nommant, le champ ajouté passe

## 5. Documentation

- [ ] 5.1 Créer la page durable `mcp-peer-response-contract.md`, avec exigences, matrice et vues, et l'inscrire à l'index — exigence : Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée ;
  vérification : diagrammes rendus
- [ ] 5.2 Écrire la procédure de réenregistrement dans `INTEGRATIONS.md` (développeur) et mettre `ROADMAP.md` à jour — exigence : Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée ;
  vérification : relecture

## 6. Vérification finale

- [ ] 6.1 `openspec validate replay-recorded-minos-and-nexus-responses --strict`
- [ ] 6.4 `./mvnw dependency:analyze`
- [ ] 6.6 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris

## Workflow follow-up

- Le mainteneur clôt l'issue #419 après la fusion
