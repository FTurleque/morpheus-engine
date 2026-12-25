# Tâches : dire quels programmes tiennent une installation ouverte

## 1. Reproduire

- [ ] 1.1 Écrire dans `scripts/verify-windows-transactional-upgrade.ps1` les scénarios : exécutable de l'installation qui tourne, programme qui le relance dès qu'il s'arrête, répertoire voisin au nom proche, fichier tenu par un programme étranger — exigence : `installer-held-program-recovery` › Un serveur relancé pendant le remplacement ne fait pas échouer la mise à jour ; vérification : rouges avant le groupe 2 ; seuls les processus lancés par le scénario sont arrêtés

## 2. Moteur

- [ ] 2.1 Écrire le mode de relevé de `update-installation.ps1` (nom, nombre, lanceur, jamais de ligne de commande) — exigence : `installer-held-program-recovery` › L'installeur nomme les programmes lancés depuis l'installation avant d'y toucher ; vérification : scénarios de relevé verts, relevé vide compris
- [ ] 2.2 Écrire le commutateur de fermeture et mettre `morpheus.exe` de côté en premier, l'activer en dernier — exigence : `installer-held-program-recovery` › L'installeur ne ferme un programme qu'après un choix explicite ; vérification : 1.1 passe ; sans le commutateur, aucun processus n'est arrêté
- [ ] 2.3 Rejouer tous les scénarios existants et ajouter un arrêt brutal du moteur après chaque déplacement — vérification : après chaque arrêt, une nouvelle exécution rend une version entière ; nombre de points balayés consigné
- [ ] 2.4 Nommer le fichier tenu et les programmes dans le refus et dans `install.log` — exigence : `installer-held-program-recovery` › Un refus nomme ce qui tient l'installation ; vérification : scénarios de refus verts

## 3. Installeur

- [ ] 3.1 Ajouter à `MORPHEUS.iss` le relevé, le dialogue à trois choix et l'affichage du motif ; refus sans fermeture en mode silencieux — vérification : `McpClientIntegrationArchitectureTest` étendu (le commutateur de fermeture n'est passé qu'après le choix), violation plantée vue en échec puis retirée
- [ ] 3.2 Étendre `scripts/verify-windows-setup-mcp-smoke.ps1` : mise à jour silencieuse avec un serveur ouvert, puis sans — exigence : `installer-held-program-recovery` › Un refus nomme ce qui tient l'installation ; vérification : exécuté sur le Setup de fumée construit, dont l'`AppId` n'est pas celui du produit ; l'installation du poste n'est pas touchée
- [ ] 3.3 Créer la page durable, y reporter les trois vues ; mettre à jour `docs/developer/MCP.md` et `docs/user/INSTALLATION.md` — vérification : `RepositoryDocumentationCoherenceTest` vert

## 4. Vérification d'ensemble

- [ ] 4.1 Lancer `openspec validate say-which-programs-hold-an-installation-open --strict` — vérification : aucun avertissement
- [ ] 4.2 Compléter la matrice de traçabilité — vérification : chaque exigence a sa preuve
- [ ] 4.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes
- [ ] 4.4 Lancer `archgate check` — vérification : verdict consigné
- [ ] 4.5 Lancer `scripts/validate.cmd m28` avec la version courante (Windows) — vérification : relevé lu
- [ ] 4.6 Faire relire le moteur par un relecteur qui n'a pas écrit le changement — vérification : constats consignés et traités

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
