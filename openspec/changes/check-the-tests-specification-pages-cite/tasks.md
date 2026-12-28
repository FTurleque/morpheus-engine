# Tâches : contrôler les tests que citent les pages de spécification

## Précisions de réalisation

- Une citation `Classe#méthode` désigne cette méthode et aucune autre.
- À l'archivage d'un change, sa page durable passe au nom daté dans le même commit ; rejouer `SpecificationPageCitationTest` après.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Lecteur partagé

- [ ] 1.1 Extraire d'`AdrSourceCitationTest` (`morpheus-architecture-tests`) la lecture des spans et la recherche d'une déclaration dans une classe de support du module — exigence : `stated-fact-currency` › Un test cité par une page de spécification DOIT exister avec la méthode nommée ; constat AUD-DOC-11 ; vérification : les cas d'`AdrSourceCitationTest` passent sans être modifiés

## 2. Tests cités

- [ ] 2.1 Écrire `SpecificationPageCitationTest` (à écrire) : classes, méthodes accolées à une classe ou à un lien, méthodes seules, tests Python — exigence : `stated-fact-currency` › Un test cité par une page de spécification DOIT exister avec la méthode nommée ; constat AUD-DOC-11 ; vérification : rouge sur le dépôt avant 2.3, avec les quatre méthodes du constat et aucune autre
- [ ] 2.2 Ajouter les cas plantés (méthode renommée sous ses deux formes, méthode seule absente, classe disparue, mention admise, périmée ou sans raison, bloc clôturé, dossier vide) — exigence : `stated-fact-currency` › Un test cité par une page de spécification DOIT exister avec la méthode nommée ; constat AUD-DOC-11 ; vérification : chaque refus nomme la page et la ligne ; une citation juste est admise dans le même arbre
- [ ] 2.3 Corriger les quatre citations selon les Écarts constatés, et relire la phrase voisine de `requirement-scenario-coverage.md` — exigence : `stated-fact-currency` › Un test cité par une page de spécification DOIT exister avec la méthode nommée ; constat AUD-DOC-11 ; vérification : 2.1 passe ; les quatre méthodes retenues sont lues et prouvent leur scénario
- [ ] 2.4 Déclarer les mentions restantes avec leur raison (tests supprimés que les pages racontent, exemples de nom, classe de production en `Gate`, exception Python) et corriger la Javadoc de `PublicSurfaceManifestCoversEveryServedCliCommandTest` — exigence : `stated-fact-currency` › Un test cité par une page de spécification DOIT exister avec la méthode nommée ; constat AUD-DOC-11 ; vérification : la liste ne contient aucune citation présentée comme une preuve

## 3. Changements cités

- [ ] 3.1 Ajouter au même test le jugement de la colonne du changement et des noms datés, avec les cas plantés : actif nommé, actif anonyme, archivé depuis, nom daté absent — exigence : `stated-fact-currency` › Une page de spécification DOIT nommer un changement qui existe ; constat AUD-DOC-11 ; vérification : rouge sur les quatre tables avant 3.2 ; au moins un nom daté lu
- [ ] 3.2 Nommer le changement archivé dans les quatre tables — exigence : `stated-fact-currency` › Une page de spécification DOIT nommer un changement qui existe ; constat AUD-DOC-11 ; vérification : 3.1 passe, y compris avec les changements actifs du moment

## 4. Page durable

- [ ] 4.1 Reporter les deux exigences, les deux vues et la traçabilité dans `docs/developer/specifications/stated-fact-currency.md`, et le contrôle dans les conventions du README du dossier — exigence : `stated-fact-currency` › Un test cité par une page de spécification DOIT exister avec la méthode nommée ; constat AUD-DOC-11 ; vérification : `RepositoryDocumentationCoherenceTest` vert

## 5. Vérification d'ensemble

- [ ] 5.1 Lancer `openspec validate check-the-tests-specification-pages-cite --strict` — vérification : valide, aucun avertissement
- [ ] 5.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque scénario a sa ligne et sa preuve, chaque vue dessinée a atteint la page
- [ ] 5.7 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, recalculer les liens relatifs du changement et relire la spec principale consolidée et la page durable.
