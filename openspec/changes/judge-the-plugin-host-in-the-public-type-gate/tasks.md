# Tâches : juger l'hôte de plugins dans la porte des types publics

Exigence servie par toutes les tâches : `dead-code-refusal` › A public type of a product module SHALL have a production caller or a written reason.

## 1. Porte

- [x] 1.1 Ajouter à `UnreferencedPublicTypeArchitectureTest` le cas de forme « type de l'hôte sans appelant refusé, type du SPI sans appelant admis » — vérification : rouge avant 1.2, trace dans le message de commit
- [x] 1.2 Retirer `morpheus-provider-sdk` de `NOT_JUDGED`, juger les seules sources du paquet de l'hôte (D1) et mettre la Javadoc à jour — vérification : 1.1 vert, `#everyPublicTypeOfAProductModuleHasAProductionCallerOrSaysWhy` vert sans nouvelle entrée d'exception
- [x] 1.3 Planter un type public sans appelant dans l'hôte, constater le refus qui le nomme, le retirer — vérification : message du refus cité dans le message de commit, `git status` propre

## 2. Documentation

- [ ] 2.1 Mettre à jour `docs/developer/specifications/dead-code-refusal.md` : R4, comportement, écart, traçabilité — vérification : `RepositoryDocumentationCoherenceTest` vert, page relue

## 3. Vérification d'ensemble

- [x] 3.1 Lancer `openspec validate judge-the-plugin-host-in-the-public-type-gate --strict` — vérification : aucun avertissement
- [x] 3.2 Lancer `./mvnw test -pl morpheus-architecture-tests -am` sur les classes touchées et leurs méta-tests (`ProductionClassListsArchitectureTest`, `CoherenceCheckMarkerTest`) — vérification : verts, aucun ratchet baissé

## Workflow follow-up

- Archiver le changement après la revue : l'accord sur la campagne FURY du sprint 11 le couvre.
