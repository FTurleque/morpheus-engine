# Tâches : essayer l'installeur publié sur une machine neuve

## 1. Script d'essai

- [ ] 1.1 Écrire dans `scripts/tests` les tests des refus, avec un faux `gh` et un profil d'essai : tag mal formé, release absente, somme différente, attestation refusée, machine équipée, interpréteur inattendu, version différente — exigence : `published-installer-trial` › L'essai porte sur l'installeur publié, vérifié avant d'être exécuté ; vérification : rouges avant 1.2 ; chaque refus de vérification constate qu'aucun installeur n'a été lancé, apparié à un cas accepté qui le lance ; exécutés sous Windows
- [ ] 1.2 Écrire `scripts/verify-published-windows-installer.ps1`, contrôles et téléchargement, en ASCII — exigence : même titre ; vérification : 1.1 vert sous Windows PowerShell 5.1 et PowerShell 7
- [ ] 1.3 Refuser une machine équipée et retirer Java et le jeton de l'environnement des programmes lancés — exigence : `published-installer-trial` › L'essai se fait sur une machine sans MORPHEUS ; vérification : tests de 1.1 ; l'installeur factice relève son environnement, sans `JAVA_HOME`, sans JDK au `PATH` et sans jeton
- [ ] 1.4 Appeler `verify-windows-setup-lifecycle.ps1`, puis écrire le parcours réel : version, projet d'exemple, synchronisation, échange MCP, désinstallation, somme de la base — exigence : `published-installer-trial` › L'essai exerce un usage réel ; vérification : test de version différente vert ; parcours constaté par 2.2
- [ ] 1.5 Accorder `scripts/tests/test_script_inventory.py` et `scripts/README.md` — vérification : inventaire vert, script lancé par un workflow et exécuté par un test

## 2. Workflow

- [ ] 2.1 Écrire `.github/workflows/published-installer-trial.yml` : lancement à la demande, deux jobs, lecture seule, relevé téléversé échec compris, limite de durée — exigence : `published-installer-trial` › L'essai couvre les deux PowerShell ; vérification : contrats de workflow existants verts (épinglage, durée), aucun `secrets.`, aucune entrée développée dans un bloc `run:`
- [ ] 2.2 Lancer le workflow sur `v1.2.5` après la fusion, sous PowerShell 7 — exigence : `published-installer-trial` › L'essai exerce un usage réel ; vérification : manuelle, identifiant de l'exécution et relevé consignés ; un échec est un constat sur 1.2.5, pas une raison d'alléger l'essai
- [ ] 2.3 Lire la même exécution pour Windows PowerShell 5.1 — exigence : `published-installer-trial` › L'essai couvre les deux PowerShell ; vérification : manuelle, version de l'interpréteur lue dans le relevé
- [ ] 2.4 Remplacer la limite de durée par une valeur tirée de cette mesure — vérification : mesure écrite au-dessus de la clé

## 3. Contrat et procédure

- [ ] 3.1 Exiger la ligne `essai installeur` dans `ReleaseGateRehearsalContractTest`, à partir de la version qui suit 1.2.5 — exigence : `published-installer-trial` › Le relevé de qualification nomme l'essai ; vérification : assertion textuelle (cible `.md`) ; relevé planté sans la ligne refusé et nommé, relevé de 1.2.5 accepté, relevé complet accepté
- [ ] 3.2 Refuser par un contrat textuel un workflow d'essai qui construit un installeur, perd un interpréteur ou masque un échec par `continue-on-error` — exigence : `published-installer-trial` › L'essai couvre les deux PowerShell ; vérification : chaque violation plantée vue en échec
- [ ] 3.3 Ajouter l'essai, sa commande et la conduite en cas d'échec à `docs/project/validation/RELEASE_QUALIFICATION.md` — exigence : `published-installer-trial` › Le relevé de qualification nomme l'essai ; vérification : le contrat de 3.1 lit la ligne dans la procédure

## 4. Documentation

- [ ] 4.1 Créer `docs/developer/specifications/published-installer-trial.md` et sa ligne d'index, limites comprises : runner hébergé, compte administrateur, aucun clic — vérification : `RepositoryDocumentationCoherenceTest` vert
- [ ] 4.2 Reporter la vue de composants dans la page durable — vérification : rendu relu
- [ ] 4.3 Reporter la vue d'activité dans la page durable — vérification : rendu relu
- [ ] 4.4 Reporter la vue de déploiement dans la page durable — vérification : rendu relu
- [ ] 4.5 Reporter la vue de contexte dans la page durable — vérification : rendu relu
- [ ] 4.6 Accorder `docs/developer/specifications/release-gate-rehearsal.md` et retirer la ligne de `docs/project/governance/ROADMAP.md` une fois 2.2 et 2.3 verts — vérification : `RepositoryDocumentationCoherenceTest` vert

## 5. Vérification d'ensemble

- [ ] 5.1 Lancer `openspec validate try-the-published-installer-on-a-clean-machine --strict` — vérification : aucun avertissement
- [ ] 5.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque scénario a sa preuve ou la mention « manuel »
- [ ] 5.3 Comparer les vues dessinées au workflow livré — vérification : noms de jobs et de scripts égaux
- [ ] 5.4 Lancer `./mvnw clean verify` — vérification : commit, date et décomptes consignés
- [ ] 5.5 Lancer `archgate check` — vérification : verdict consigné, sur un arbre extrait en LF
- [ ] 5.6 Lancer `python -m unittest discover -s scripts/tests` sous Windows — vérification : décompte consigné
- [ ] 5.7 Lancer la même commande sous Linux — vérification : décompte consigné, tests propres à Windows dits sautés

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
