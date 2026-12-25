# Tâches : lire les changements OpenSpec archivés comme historique

## 1. Cadrage, avant tout code

- [ ] 1.1 Relire `openspec-provider-reading` et `provider-ingestion-budget` et relever toute exigence qui dit que l'archive n'est pas lue — vérification : liste écrite dans `design.md` ; un MODIFIED ajouté aux specs de ce changement si nécessaire
- [ ] 1.2 Trancher avec le mainteneur les trois questions ouvertes (modèle, budget, date) — vérification : décisions écrites dans `design.md` ; vues « Domaine et ports » et « Persistance » dessinées
- [ ] 1.3 Proposer l'ADR sur l'état temporel d'un changement, sans le déclarer accepté — vérification : fichier au gabarit ; acceptation par le mainteneur
- [ ] 1.4 Mesurer la synchronisation de ce dépôt et le nombre de fichiers de son archive face au budget d'ingestion — vérification : chiffres datés dans `design.md`

## 2. Provider

- [ ] 2.1 Écrire la fixture OpenSpec avec archive et les tests du provider (archive lue, deltas archivés non publiés, archive illisible) — exigence : `historical-change-reading` › Un changement archivé est publié comme historique ; vérification : tests à écrire dans `morpheus-provider-openspec`, rouges avant 2.2
- [ ] 2.2 Faire lister et lire les racines archivées, rapporter `ARCHIVES` lue, retirer le message de report — vérification : 2.1 passe ; `ProviderAntiLockInTest` vert
- [ ] 2.3 Reporter la vue « Activité ou décision » dans `docs/developer/OPENSPEC_PROVIDER.md` — vérification : diagramme rendu

## 3. Modèle et stores

- [ ] 3.1 Écrire le test de parité des stores sur un snapshot avec changements historiques — vérification : test à écrire, rouge avant 3.2
- [ ] 3.2 Porter l'état temporel et la date d'archivage selon 1.2, dans le domaine, `store-memory` et `store-sqlite` (migration nouvelle) — vérification : 3.1 passe ; gates de `sqlite-schema-history` et `released-schema-upgrade` verts ; lister par une recherche les constructeurs du record touché
- [ ] 3.3 Écrire le guide UPGRADE et monter la version produit selon `.claude/rules/governance.md` — vérification : gates de `schema-upgrade-guidance` verts

## 4. Surfaces et qualité

- [ ] 4.1 Écrire les tests du filtre par surface et de la forme publique — exigence : `historical-change-reading` › Une lecture de changements ne rend l'historique que sur demande ; vérification : tests à écrire, rouges avant 4.2
- [ ] 4.2 Ajouter le filtre à la CLI, à `list_changes` et à la route HTTP ; mettre à jour manifeste et OpenAPI — vérification : 4.1 passe ; gates de convergence verts
- [ ] 4.3 Écrire puis faire passer les tests « rapport qualité » et « transition sur un historique » — exigence : `historical-change-reading` › Un changement historique ne compte pas comme travail en cours ; vérification : tests à écrire dans `morpheus-application`
- [ ] 4.4 Créer la page durable, y reporter les vues dessinées, mettre à jour arc42 §5.4 et `docs/user/CLI.md` — vérification : `RepositoryDocumentationCoherenceTest` vert

## 5. Vérification d'ensemble

- [ ] 5.1 Lancer `openspec validate read-archived-openspec-changes-as-history --strict` — vérification : aucun avertissement
- [ ] 5.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque exigence a sa preuve
- [ ] 5.3 Lancer `./mvnw clean verify` — vérification : état de l'arbre, date, décomptes
- [ ] 5.4 Lancer `archgate check` — vérification : verdict consigné
- [ ] 5.5 Lancer `scripts/validate.cmd m21` avec la version courante (Windows) — vérification : relevé lu
- [ ] 5.6 Lancer `bash scripts/validate-m21.sh` avec la version courante (Linux) — vérification : relevé lu
- [ ] 5.7 Rejouer sur ce dépôt `changes list` avec le filtre historique — vérification : décompte consigné par le mainteneur

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
