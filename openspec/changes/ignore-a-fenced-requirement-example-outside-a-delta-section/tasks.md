# Tâches : ignorer un exemple d'exigence clôturé hors d'une section de delta

Exigence servie par toutes les tâches : `openspec-provider-reading` › A requirement example inside a closed code fence is never reported as a skipped requirement.

## 1. Reproduction

- [x] 1.1 Écrire dans `OpenSpecRequirementDeltaReaderTest` les cas « exemple clôturé sous `## Notes` » et « en préambule » — vérification : rouges avant 2.1, trace dans le message de commit
- [x] 1.2 Écrire dans `OpenSpecSpecificationContentReaderTest` le statut des deltas pour l'exemple en préambule — vérification : `PARTIAL` avant 2.1, `READ` après

## 2. Correctif

- [x] 2.1 Placer le saut des lignes clôturées avant le contrôle de la section dans `OpenSpecRequirementDeltaReader` (D1) — vérification : 1.1 et 1.2 verts, toute la suite de `morpheus-provider-openspec` verte ; seul le test qui épinglait l'ancien faux positif change (`aDeltaSectionInAClosedExampleUnderAForeignSectionIsNeitherPublishedNorSkipped`)

## 3. Documentation

- [ ] 3.1 Mettre à jour `docs/developer/specifications/openspec-provider-reading.md` : exigence, comportement, traçabilité — vérification : `RepositoryDocumentationCoherenceTest` vert, page relue

## 4. Vérification d'ensemble

- [x] 4.1 Lancer `openspec validate ignore-a-fenced-requirement-example-outside-a-delta-section --strict` — vérification : aucun avertissement

## Workflow follow-up

- Archiver le changement après la revue : l'accord sur la campagne FURY du sprint 11 le couvre.
