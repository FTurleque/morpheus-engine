# Tâches : ranger l'aide embarquée par usage

## 1. Relevés et décision

- [ ] 1.1 Chercher dans le dépôt un lecteur de l'aide par position de ligne, et relever l'ordre de `docs/user/CLI.md` — vérification : faits écrits dans `design.md`
- [ ] 1.2 Faire valider l'ordre de D1 par le mainteneur — vérification : ordre écrit dans `design.md`

## 2. Aide

- [ ] 2.1 Écrire le test : aucune ligne de l'aide ne porte un identifiant de jalon, titres dans l'ordre déclaré, texte non vide — exigences : les deux de `cli-help-organization` ; vérification : test à écrire dans `morpheus-cli`, rouge avant 2.2
- [ ] 2.2 Réordonner les sections et réécrire leurs titres dans `MorpheusCli` ; comparer les ensembles de lignes d'usage avant et après ; remplacer la transcription `help` — vérification : 2.1 passe ; `CliCommandTranscriptTest` et le gate de `public-surface-convergence` sur l'aide verts ; comparaison et justification dans la PR
- [ ] 2.3 Créer la page durable, y reporter la vue d'activité ; aligner `docs/user/CLI.md` selon 1.1 — vérification : `RepositoryDocumentationCoherenceTest` vert

## 3. Vérification d'ensemble

- [ ] 3.1 Lancer `openspec validate group-the-embedded-help-by-use --strict` — vérification : aucun avertissement
- [ ] 3.2 Compléter la matrice de traçabilité — vérification : chaque exigence a sa preuve
- [ ] 3.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes
- [ ] 3.4 Lancer `archgate check` — vérification : verdict consigné

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
