# Tâches : tenir exécutables les exemples du guide des requêtes

## Précisions de réalisation

- La portée d'un exemple se lit dans ses options `--project` et `--portfolio` ; n'essayer que des commandes complètes.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Reproduction et gate

- [ ] 1.1 Écrire `UserGuideQueryExamplesTest` (à écrire) dans `morpheus-architecture-tests` : lecture des blocs de code des pages actives, jonction des lignes continuées, appel de `QueryDslParser#parse` — exigence : `stated-fact-currency` › Un exemple de requête d'un guide utilisateur actif DOIT être accepté par l'analyseur du DSL ; constat AUD-DOC-01 ; vérification : rouge sur le dépôt avant 2.1, en nommant les cinq commandes en `status` ; le module porte déjà un test de même nature, `UserGuideInstallerNamesTest`
- [ ] 1.2 Ajouter les cas plantés sur des arbres temporaires : filtre inconnu, champ projeté inconnu, filtre sans entité, note de version ignorée, page sans exemple — exigence : `stated-fact-currency` › Un exemple de requête d'un guide utilisateur actif DOIT être accepté par l'analyseur du DSL ; constat AUD-DOC-01 ; vérification : chaque refus nomme la page et la ligne ; un exemple valide voisin est accepté dans le même arbre

## 2. Guide

- [ ] 2.1 Corriger les cinq commandes de `docs/user/QUERY_VIEWS_REPORTING.md` et réécrire les expressions conceptuelles avec leur entité (D2) — exigence : `stated-fact-currency` › Un exemple de requête d'un guide utilisateur actif DOIT être accepté par l'analyseur du DSL ; constat AUD-DOC-01 ; vérification : 1.1 passe ; `UserDocumentationSpeaksOfTheInstalledProductTest` reste vert
- [ ] 2.2 Remettre `status` dans une commande `requirement`, voir le contrôle échouer, puis retirer la violation — exigence : `stated-fact-currency` › Un exemple de requête d'un guide utilisateur actif DOIT être accepté par l'analyseur du DSL ; constat AUD-DOC-01 ; vérification : sortie de l'échec consignée, arbre rendu à l'identique

## 3. Page durable

- [ ] 3.1 Reporter l'exigence, les deux vues et la traçabilité dans `docs/developer/specifications/stated-fact-currency.md` — exigence : `stated-fact-currency` › Un exemple de requête d'un guide utilisateur actif DOIT être accepté par l'analyseur du DSL ; constat AUD-DOC-01 ; vérification : `RepositoryDocumentationCoherenceTest` vert

## 4. Vérification d'ensemble

- [ ] 4.1 Lancer `openspec validate keep-query-guide-examples-executable --strict` — vérification : valide, aucun avertissement
- [ ] 4.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque scénario a sa ligne et sa preuve, chaque vue dessinée a atteint la page
- [ ] 4.7 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, recalculer les liens relatifs du changement et relire la spec principale consolidée et la page durable.
