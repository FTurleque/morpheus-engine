# Tâches : garantir que les contraintes d'un changement parviennent à NEXUS

## 1. Requête d'intention

- [ ] 1.1 Écrire dans `AugmentedContextServiceTest` les tests d'ordre et de coupe (à écrire) : contrainte gardée quand les exigences
  dépassent la borne, intention seule au-delà, changement sans contrainte, ordre stable de deux contraintes, argument
  `constraints` vide — exigences : `technical-context-request` › La requête d'intention d'un changement porte ses contraintes ;
  › La coupe de la requête retire les autres sections avant les contraintes ; vérification : le test de coupe échoue avant 1.3
- [ ] 1.2 Écrire les tests des bornes (à écrire) : 16 384 octets exactement, un octet au-delà, paire de substitution à la borne,
  exigence comme changement — exigence : › La requête d'intention tient dans les bornes du moteur ; vérification : « un octet
  au-delà » échoue avant 1.3
- [ ] 1.3 Dans `AugmentedContextService`, placer les contraintes après le périmètre et borner en caractères et en octets
  (`morpheus-application`) — exigences des tâches 1.1 et 1.2 ; vérification : `./mvnw test -pl morpheus-application -am
  -Dtest=AugmentedContextServiceTest -Dsurefire.failIfNoSpecifiedTests=false`
- [ ] 1.4 Créer `docs/developer/specifications/technical-context-request.md` avec les trois vues de design.md et l'indexer dans le
  README du dossier — vérification : `RepositoryDocumentationCoherenceTest`, diagrammes rendus

## 2. Contraintes de l'appelant et texte des surfaces

- [ ] 2.1 Écrire le test du refus (à écrire) dans `morpheus-integration-nexus` avec `FixtureNexusMcpServer` : contraintes non vides
  refusées, `UNAVAILABLE`, un seul appel d'outil, appariée au cas sans contrainte `AVAILABLE` — exigence : › Les contraintes
  données par l'appelant sont relayées sans interprétation ; vérification : `./mvnw test -pl morpheus-integration-nexus -am`
- [ ] 2.2 Corriger la description de l'argument `constraints` dans `MorpheusAugmentedContextMcpTools` — même exigence ;
  vérification : `./mvnw test -pl morpheus-mcp -am`, et les tests d'architecture qui lisent les descriptions d'outils
- [ ] 2.3 Mettre à jour `docs/developer/INTEGRATIONS.md` §3, `docs/user/INTEGRATIONS.md` et `docs/user/CLI.md` §15 (NEXUS refuse
  les contraintes structurées ; celles d'un changement partent dans la requête) — vérification :
  `UserDocumentationSpeaksOfTheInstalledProductTest`, `RepositoryDocumentationCoherenceTest`

## 3. Vérification d'ensemble

- [ ] 3.1 `openspec validate carry-the-constraints-to-nexus --strict` — vérification : aucun avertissement
- [ ] 3.2 Matrice de traçabilité dans la page durable — vérification : chaque exigence a une preuve ou « preuve manquante »
- [ ] 3.3 Vérifier que les trois vues ont atteint la page durable — vérification : page relue, Mermaid rendu
- [ ] 3.4 `./mvnw clean verify` — vérification : commit, date, décomptes, sautés compris
- [ ] 3.5 `archgate check` — vérification : verdict avec un total non nul

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
