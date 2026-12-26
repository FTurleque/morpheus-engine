# Tâches : ranger l'aide embarquée par usage

## 1. Relevés et décision

- [x] 1.1 Chercher dans le dépôt un lecteur de l'aide par position de ligne, et relever l'ordre de `docs/user/CLI.md` — vérification : faits écrits dans `design.md`
- [x] 1.2 Relire la réponse du mainteneur sur l'ordre — vérification : `design.md` D1

## 2. Aide

- [x] 2.1 Écrire le test : aucune ligne de l'aide ne porte un identifiant de jalon, titres dans l'ordre déclaré, texte non vide — exigences : les deux de `cli-help-organization` ; vérification : test à écrire dans `morpheus-cli`, rouge avant 2.2 ; relevé : rouge sur l'ancien texte (huit titres nommés, premier titre déplacé nommé), puis sur une ligne explicative et un titre plantés, retirés ensuite
- [x] 2.2 Réordonner les sections et réécrire leurs titres dans `MorpheusCli` ; comparer les ensembles de lignes d'usage avant et après ; remplacer la transcription `help` — vérification : 2.1 passe ; `CliCommandTranscriptTest` et le gate de `public-surface-convergence` sur l'aide verts ; comparaison et justification dans la PR ; relevé : ensembles triés égaux, 84 lignes d'usage avant et 84 après, 114 lignes en retrait avant et 114 après, aucune différence ; sur les lignes entières de la transcription, seuls les huit titres à jalon diffèrent ; `help-sync`, `help-policy` et `help-unknown` inchangées
- [x] 2.3 Créer la page durable, y reporter la vue d'activité ; aligner `docs/user/CLI.md` selon 1.1 — vérification : `RepositoryDocumentationCoherenceTest` vert ; relevé : `docs/user/CLI.md` garde son ordre et dit celui de l'aide

## 3. Vérification d'ensemble

- [x] 3.1 Lancer `openspec validate group-the-embedded-help-by-use --strict` — vérification : aucun avertissement
- [x] 3.2 Compléter la matrice de traçabilité — vérification : chaque exigence a sa preuve
- [x] 3.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes ; relevé : arbre propre, `b18b7906d`, 2026-12-26, dans le gate M28 `-SkipInstaller` sous Windows : 6071 tests, 0 échec, 0 erreur, 22 sautés, 1304 d'architecture
- [x] 3.4 Lancer `archgate check` — vérification : verdict consigné ; relevé : arbre extrait en LF, `639a9c26f`, 2026-12-26, 40 règles sur 40, 0 avertissement

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
