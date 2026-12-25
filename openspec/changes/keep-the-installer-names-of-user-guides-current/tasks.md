# Tâches : tenir à jour les noms d'installeur des guides utilisateur

## 1. Gate puis correction

- [ ] 1.1 Écrire le test : noms d'installeur des pages actives de `docs/user/` à la version du POM, exemptions par nom existantes, refus d'un ensemble vide, cas plantés (version passée, guide de mise à niveau) — exigence : `stated-fact-currency` › Un nom d'installeur cité par un guide utilisateur actif DOIT porter la version du POM racine ; vérification : test à écrire dans `morpheus-architecture-tests` (même nature que `UserDocumentationSpeaksOfTheInstalledProductTest`), rouge sur le dépôt avant 1.2
- [ ] 1.2 Porter le titre et les trois noms de fichier de `docs/user/QUICKSTART.md` à la version courante, relue par `bash .claude/skills/live-numbers/numbers.sh` — vérification : 1.1 passe ; `UserDocumentationSpeaksOfTheInstalledProductTest` vert
- [ ] 1.3 Inscrire dans `docs/developer/PRODUCT_VERSION.md` que la montée de version met à jour ces pages ; reporter la vue d'activité et l'exigence dans la page durable `stated-fact-currency.md` — vérification : `RepositoryDocumentationCoherenceTest` vert

## 2. Vérification d'ensemble

- [ ] 2.1 Lancer `openspec validate keep-the-installer-names-of-user-guides-current --strict` — vérification : aucun avertissement
- [ ] 2.2 Compléter la matrice de traçabilité de la page durable — vérification : l'exigence a sa preuve
- [ ] 2.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes
- [ ] 2.4 Lancer `archgate check` — vérification : verdict consigné

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
