# Tâches : tenir à jour les noms d'installeur des guides utilisateur

## 1. Gate puis correction

- [x] 1.1 Écrire le test : noms d'installeur des pages actives de `docs/user/` à la version du POM, exemptions par nom existantes, refus d'un ensemble vide, cas plantés (version passée, guide de mise à niveau) — exigence : `stated-fact-currency` › Un nom d'installeur cité par un guide utilisateur actif DOIT porter la version du POM racine ; vérification : test à écrire dans `morpheus-architecture-tests` (même nature que `UserDocumentationSpeaksOfTheInstalledProductTest`), rouge sur le dépôt avant 1.2
  - Preuve : `UserGuideInstallerNamesTest`, rouge avant 1.2 sur `QUICKSTART.md:14, 40, 50, 51` (1.0.0) et `PRODUCT_INTEGRITY.md:42` (1.2.1) ; cas plantés sur des arbres temporaires.
- [x] 1.2 Porter le titre et les trois noms de fichier de `docs/user/QUICKSTART.md` à la version courante, relue par `bash .claude/skills/live-numbers/numbers.sh` — vérification : 1.1 passe ; `UserDocumentationSpeaksOfTheInstalledProductTest` vert
  - Preuve : 6 tests sur 6 et 4 sur 4 le 2026-12-25 ; `PRODUCT_INTEGRITY.md` (manifeste d’exemple) est porté à 1.2.4 aussi, le gate le lit.
- [x] 1.3 Inscrire dans `docs/developer/PRODUCT_VERSION.md` que la montée de version met à jour ces pages ; reporter la vue d'activité et l'exigence dans la page durable `stated-fact-currency.md` — vérification : `RepositoryDocumentationCoherenceTest` vert
  - Preuve : `RepositoryDocumentationCoherenceTest`, 16 sur 16 le 2026-12-25.

## 2. Vérification d'ensemble

- [x] 2.1 Lancer `openspec validate keep-the-installer-names-of-user-guides-current --strict` — vérification : aucun avertissement
  - Preuve : « is valid », le 2026-12-25.
- [x] 2.2 Compléter la matrice de traçabilité de la page durable — vérification : l'exigence a sa preuve
  - Preuve : quatre lignes R5, une par scénario, dans `stated-fact-currency.md`.
- [x] 2.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes
  - Preuve : BUILD SUCCESS sous Windows le 2026-12-25, arbre de `4624f8f60` plus les coches de ce fichier et le suivi du sprint : 6021 tests (4139 déclarés, 1882 générés), 0 échec, 22 ignorés ; 1292 tests d’architecture.
- [x] 2.4 Lancer `archgate check` — vérification : verdict consigné
  - Preuve : 40 contrôles sur 40 sur `4624f8f60`, clone LF, le 2026-12-25.

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
