# Tâches : résoudre chaque source que cite un ADR en vigueur

## 1. Contrôle

- [ ] 1.1 Écrire `AdrSourceCitationTest` avec ses cas de forme sur un registre fabriqué : chemin mort, chemin abrégé, relevé daté, classe de test absente, méthode absente, entrée périmée, entrée sans raison — exigences : `decision-record-source-citations`, les trois ; vérification : chaque cas refuse sa violation en nommant l'ADR, la ligne et la citation
- [ ] 1.2 L'appliquer au registre et remplir la table des mentions avec leur raison (D3) — exigence : `decision-record-source-citations` › Un chemin cité par un ADR en vigueur existe dans le dépôt ; vérification : vert, nombre de citations examinées non nul asserté
- [ ] 1.3 Planter dans un ADR réel une citation morte de chaque sorte, constater le refus, la retirer — vérification : messages cités dans le message de commit, registre inchangé
- [ ] 1.4 Poser ou non `@CoherenceCheck` selon la propriété dérivée — vérification : `CoherenceCheckMarkerTest`, `RepositoryTreeOwnershipTest`, `RepositoryRootOwnershipTest` et `ProductionClassListsArchitectureTest` verts

## 2. Documentation

- [ ] 2.1 Créer `docs/developer/specifications/decision-record-source-citations.md` depuis le gabarit et l'ajouter à l'index du dossier, traçabilité comprise — vérification : `RepositoryDocumentationCoherenceTest` vert
- [ ] 2.2 Ajouter le contrôle à la section « Contrôles » de `.claude/rules/adr.md` — vérification : `GovernanceSurfaceCoherenceTest` vert

## 3. Vérification d'ensemble

- [ ] 3.1 Lancer `openspec validate resolve-every-source-an-accepted-decision-record-cites --strict` — vérification : aucun avertissement

## Workflow follow-up

- Archiver le changement après la revue : l'accord sur la campagne FURY du sprint 11 le couvre.
