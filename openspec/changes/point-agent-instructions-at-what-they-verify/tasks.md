# Tâches : faire pointer les consignes d'agent sur ce qu'elles vérifient

## 1. Numéros d'ADR

- [ ] 1.1 Ajouter à `GovernanceSurfaceCoherenceTest` (`morpheus-architecture-tests`) la lecture des numéros d'ADR et leur comparaison au registre, avec le cas archivé distingué du cas inconnu — exigence : `stated-fact-currency` › Un numéro d'ADR cité par une page de gouvernance IA DOIT désigner un ADR du registre en vigueur ; constat AUD-DOC-08 ; vérification : rouge sur le dépôt avant 1.3, en nommant les lignes de `.claude/rules/build.md` et l'exemple de `.claude/rules/documentation.md`
- [ ] 1.2 Ajouter les cas plantés : ADR archivé en table, numéro inconnu, minimum de tests à quatre chiffres, pages sans numéro — exigence : `stated-fact-currency` › Un numéro d'ADR cité par une page de gouvernance IA DOIT désigner un ADR du registre en vigueur ; constat AUD-DOC-08 ; vérification : un ADR en vigueur est accepté dans le même arbre
- [ ] 1.3 Citer dans `.claude/rules/build.md` les ADR en vigueur sous la forme `ADR-NNNN`, et réécrire l'exemple de `.claude/rules/documentation.md` sans numéro réel — exigence : `stated-fact-currency` › Un numéro d'ADR cité par une page de gouvernance IA DOIT désigner un ADR du registre en vigueur ; constat AUD-DOC-08 ; vérification : 1.1 passe ; chaque ADR cité est ouvert et porte bien le choix de sa ligne

## 2. Audit de sécurité

- [ ] 2.1 Écrire `SecurityAuditCommandAnchorsTest` (à écrire) dans `morpheus-architecture-tests`, avec les cas plantés : chaîne déplacée, chaîne interdite présente, fichier disparu, table retirée — exigence : `stated-fact-currency` › Une chaîne que l'audit de sécurité attend d'un fichier DOIT se lire dans ce fichier ; constat AUD-DOC-08 ; vérification : chaque refus nomme la ligne et le fichier ; le contrôle est rouge tant que la commande n'a pas de table
- [ ] 2.2 Mettre les chaînes des sections 1 à 5 de `.claude/commands/security-audit.md` en table, chacune avec le fichier relevé dans `design.md`, et corriger l'en-tête — exigence : `stated-fact-currency` › Une chaîne que l'audit de sécurité attend d'un fichier DOIT se lire dans ce fichier ; constat AUD-DOC-08 ; vérification : 2.1 passe ; aucune chaîne de l'ancienne page n'est perdue ; `GovernanceSurfaceCoherenceTest` et `D2RepositoryHardeningArchitectureTest` restent verts
- [ ] 2.3 Remettre une ligne sur son ancien fichier, voir l'échec, puis la rétablir — exigence : `stated-fact-currency` › Une chaîne que l'audit de sécurité attend d'un fichier DOIT se lire dans ce fichier ; constat AUD-DOC-08 ; vérification : sortie de l'échec consignée, arbre rendu à l'identique

## 3. Commandes sans effet

- [ ] 3.1 Remplacer dans `.claude/commands/governance.md` et `.claude/skills/coverage-ratchet/SKILL.md` la commande sur `morpheus-coverage-report` par `./mvnw clean verify` suivi de la lecture du relevé agrégé — exigence : aucune modifiée ; constat AUD-DOC-08 ; vérification : une recherche de `test -pl morpheus-coverage-report` dans `.claude/` ne rend rien ; le relevé nommé existe après 4.3
- [ ] 3.2 Dire dans `.claude/commands/validate.md` que seuls `m19` et `m20` écrivent `failure-summary.txt`, et où lire l'échec des autres validateurs — exigence : aucune modifiée ; constat AUD-DOC-08 ; vérification : relecture contre `scripts/`
- [ ] 3.3 Reporter les deux exigences, les deux vues et la traçabilité dans `docs/developer/specifications/stated-fact-currency.md` — exigence : `stated-fact-currency` › Un numéro d'ADR cité par une page de gouvernance IA DOIT désigner un ADR du registre en vigueur ; constat AUD-DOC-08 ; vérification : `RepositoryDocumentationCoherenceTest` vert

## 4. Vérification d'ensemble

- [ ] 4.1 Lancer `openspec validate point-agent-instructions-at-what-they-verify --strict` — vérification : valide, aucun avertissement
- [ ] 4.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque scénario a sa ligne et sa preuve, chaque vue dessinée a atteint la page
- [ ] 4.3 Lancer `./mvnw clean verify` — vérification : succès, avec la date, l'état de l'arbre et les décomptes de tests, sautés compris
- [ ] 4.4 Lancer `archgate check` — vérification : verdict consigné, aucune violation
- [ ] 4.5 Lancer le validateur du dernier jalon livré sous Windows (`scripts/validate-m28.ps1`), version courante en argument — vérification : `validation-output/m28/validation-summary.txt` en succès
- [ ] 4.6 Lancer le même validateur sous Linux (`scripts/validate-m28.sh`) — vérification : même relevé, en succès

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, recalculer les liens relatifs du changement et relire la spec principale consolidée et la page durable.
