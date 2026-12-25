# Tâches : dire quels programmes tiennent une installation ouverte

## 1. Reproduire

- [x] 1.1 Écrire dans `scripts/verify-windows-transactional-upgrade.ps1` les scénarios : exécutable de l'installation qui tourne, programme qui le relance dès qu'il s'arrête, répertoire voisin au nom proche, fichier tenu par un programme étranger — exigence : `installer-held-program-recovery` › Un serveur relancé pendant le remplacement ne fait pas échouer la mise à jour ; vérification : rouges avant le groupe 2 ; seuls les processus lancés par le scénario sont arrêtés — preuve : scénarios 21 à 25 ; ancien moteur : scénario 10 rouge (fichier tenu sous `sub` non nommé) et `-SurveyPrograms` refusé ; moteur qui met `app` de côté avant `morpheus.exe` : scénario 24 rouge (`app` tenu pendant 30 s par le serveur relancé)

## 2. Moteur

- [x] 2.1 Écrire le mode de relevé de `update-installation.ps1` (nom, nombre, lanceur, jamais de ligne de commande) — exigence : `installer-held-program-recovery` › L'installeur nomme les programmes lancés depuis l'installation avant d'y toucher ; vérification : scénarios de relevé verts, relevé vide compris — preuve : scénario 21 vert, relevé vide et répertoire voisin compris
- [x] 2.2 Écrire le commutateur de fermeture et mettre `morpheus.exe` de côté en premier, l'activer en dernier — exigence : `installer-held-program-recovery` › L'installeur ne ferme un programme qu'après un choix explicite ; vérification : 1.1 passe ; sans le commutateur, aucun processus n'est arrêté — preuve : scénarios 22 à 25 verts ; sans le commutateur, les deux serveurs du scénario 22 tournent encore
- [x] 2.3 Rejouer tous les scénarios existants et ajouter un arrêt brutal du moteur après chaque déplacement — vérification : après chaque arrêt, une nouvelle exécution rend une version entière ; nombre de points balayés consigné — preuve : scénario 26 : arrêt après chaque opération de fichier, 47 points, 131 états (journal gardé, abîmé, perdu), Windows PowerShell 5.1 et PowerShell 7
- [x] 2.4 Nommer le fichier tenu et les programmes dans le refus et dans `install.log` — exigence : `installer-held-program-recovery` › Un refus nomme ce qui tient l'installation ; vérification : scénarios de refus verts — preuve : scénarios 10, 22 et 25 verts

## 3. Installeur

- [x] 3.1 Ajouter à `MORPHEUS.iss` le relevé, le dialogue à trois choix et l'affichage du motif ; refus sans fermeture en mode silencieux — vérification : `McpClientIntegrationArchitectureTest` étendu (le commutateur de fermeture n'est passé qu'après le choix), violation plantée vue en échec puis retirée — preuve : test étendu vert ; commutateur passé aussi en mode silencieux : `the close switch depends on the answer of the user` en échec, puis retiré
- [x] 3.2 Étendre `scripts/verify-windows-setup-mcp-smoke.ps1` : mise à jour silencieuse avec un serveur ouvert, puis sans — exigence : `installer-held-program-recovery` › Un refus nomme ce qui tient l'installation ; vérification : exécuté sur le Setup de fumée construit, dont l'`AppId` n'est pas celui du produit ; l'installation du poste n'est pas touchée — preuve : fumée PASS sur le Setup construit (`open-server-refusal`, `upgrade-once-closed`) ; `install.log` du poste inchangé
- [x] 3.3 Créer la page durable, y reporter les trois vues ; mettre à jour `docs/developer/MCP.md` et `docs/user/INSTALLATION.md` — vérification : `RepositoryDocumentationCoherenceTest` vert — preuve : `RepositoryDocumentationCoherenceTest` vert

## 4. Vérification d'ensemble

- [x] 4.1 Lancer `openspec validate say-which-programs-hold-an-installation-open --strict` — vérification : aucun avertissement — preuve : valide, aucun avertissement
- [x] 4.2 Compléter la matrice de traçabilité — vérification : chaque exigence a sa preuve — preuve : matrice de la page durable ; les clics « Réessayer » et « Fermer » n'ont pas de preuve automatique, et c'est écrit
- [x] 4.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes — preuve : 2026-12-25, arbre propre sur `6d18a9ce0`, lancé par le validateur M28 : BUILD SUCCESS, 6016 tests, 1287 d'architecture ; seuls `scripts/verify-windows-transactional-upgrade.ps1` et ce fichier changent ensuite
- [x] 4.4 Lancer `archgate check` — vérification : verdict consigné — preuve : 2026-12-25, clone LF de `6d18a9ce0` : 4 règles, 4 passées, aucun avertissement
- [ ] 4.5 Lancer `scripts/validate.cmd m28` avec la version courante (Windows) — vérification : relevé lu — partiel, 2026-12-25 : `M28 VALIDATION PASS` avec `-SkipInstaller` (`installer=False`), car l'étape du Setup du produit refuse un poste où MORPHEUS est installé ; Setup de fumée vérifié à part (3.2) ; le reste est prouvé par la CI Windows
- [ ] 4.6 Faire relire le moteur par un relecteur qui n'a pas écrit le changement — vérification : constats consignés et traités

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
