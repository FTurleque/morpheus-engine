# Tâches : faire pointer les consignes d'agent sur ce qu'elles vérifient

## Précisions de réalisation

- La table accepte un chemin de dépôt comme cible. Garder les chaînes que d'autres tests lisent, dont `SUPPORTED_SCHEMA_VERSION`.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Numéros d'ADR

- [x] 1.1 Ajouter à `GovernanceSurfaceCoherenceTest` (`morpheus-architecture-tests`) la lecture des numéros d'ADR et leur comparaison au registre, avec le cas archivé distingué du cas inconnu — exigence : `stated-fact-currency` › Un numéro d'ADR cité par une page de gouvernance IA DOIT désigner un ADR du registre en vigueur ; constat AUD-DOC-08 ; vérification : rouge sur le dépôt avant 1.3, en nommant les lignes de `.claude/rules/build.md` et l'exemple de `.claude/rules/documentation.md`
- [x] 1.2 Ajouter les cas plantés : ADR archivé en table, numéro inconnu, minimum de tests à quatre chiffres, pages sans numéro — exigence : `stated-fact-currency` › Un numéro d'ADR cité par une page de gouvernance IA DOIT désigner un ADR du registre en vigueur ; constat AUD-DOC-08 ; vérification : un ADR en vigueur est accepté dans le même arbre
- [x] 1.3 Citer dans `.claude/rules/build.md` les ADR en vigueur sous la forme `ADR-NNNN`, et réécrire l'exemple de `.claude/rules/documentation.md` sans numéro réel — exigence : `stated-fact-currency` › Un numéro d'ADR cité par une page de gouvernance IA DOIT désigner un ADR du registre en vigueur ; constat AUD-DOC-08 ; vérification : 1.1 passe ; chaque ADR cité est ouvert et porte bien le choix de sa ligne

## 2. Audit de sécurité

- [x] 2.1 Écrire `SecurityAuditCommandAnchorsTest` dans `morpheus-architecture-tests`, avec les cas plantés : chaîne déplacée, chaîne interdite présente, fichier disparu, table retirée — exigence : `stated-fact-currency` › Une chaîne que l'audit de sécurité attend d'un fichier DOIT se lire dans ce fichier ; constat AUD-DOC-08 ; vérification : chaque refus nomme la ligne et le fichier ; le contrôle est rouge tant que la commande n'a pas de table
- [x] 2.2 Mettre les chaînes des sections 1 à 5 de `.claude/commands/security-audit.md` en table, chacune avec le fichier relevé dans `design.md`, et corriger l'en-tête — exigence : `stated-fact-currency` › Une chaîne que l'audit de sécurité attend d'un fichier DOIT se lire dans ce fichier ; constat AUD-DOC-08 ; vérification : 2.1 passe ; aucune chaîne de l'ancienne page n'est perdue ; `GovernanceSurfaceCoherenceTest` et `D2RepositoryHardeningArchitectureTest` restent verts
- [x] 2.3 Remettre une ligne sur son ancien fichier, voir l'échec, puis la rétablir — exigence : `stated-fact-currency` › Une chaîne que l'audit de sécurité attend d'un fichier DOIT se lire dans ce fichier ; constat AUD-DOC-08 ; vérification : sortie de l'échec consignée, arbre rendu à l'identique

## 3. Commandes sans effet

- [x] 3.1 Remplacer dans `.claude/commands/governance.md` et `.claude/skills/coverage-ratchet/SKILL.md` la commande sur `morpheus-coverage-report` par `./mvnw clean verify` suivi de la lecture du relevé agrégé — exigence : aucune modifiée ; constat AUD-DOC-08 ; vérification : une recherche de `test -pl morpheus-coverage-report` dans `.claude/` ne rend rien ; le relevé nommé existe après le `clean verify` de la campagne
- [x] 3.2 Dire dans `.claude/commands/validate.md` que seuls `m19` et `m20` écrivent `failure-summary.txt`, et où lire l'échec des autres validateurs — exigence : aucune modifiée ; constat AUD-DOC-08 ; vérification : relecture contre `scripts/`
- [x] 3.3 Reporter les deux exigences, les deux vues et la traçabilité dans `docs/developer/specifications/stated-fact-currency.md` — exigence : `stated-fact-currency` › Un numéro d'ADR cité par une page de gouvernance IA DOIT désigner un ADR du registre en vigueur ; constat AUD-DOC-08 ; vérification : `RepositoryDocumentationCoherenceTest` vert

## 4. Vérification d'ensemble

- [x] 4.1 Lancer `openspec validate point-agent-instructions-at-what-they-verify --strict` — vérification : valide, aucun avertissement
- [x] 4.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque scénario a sa ligne et sa preuve, chaque vue dessinée a atteint la page
- [x] 4.7 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris ; relevé du 2026-12-30 sous Windows, sur `50fcce2d9` et les fichiers de ce changement : `BUILD SUCCESS`, 7133 tests, 0 échec, 30 sautés, sans `CoverageQualityGateTest` ni `ProviderPluginPlatformContractTest`, que seul `verify` alimente

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, recalculer les liens relatifs du changement et relire la spec principale consolidée et la page durable.
