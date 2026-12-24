# Tâches : refuser un budget de politique dépassé par son seul propriétaire

## 1. Service

- [x] 1.1 S'assurer que `PolicyPackServiceTest` fige le refus d'une activation et d'une surcharge de trop, texte compris, et l'admission d'un remplacement à la borne ; écrire les cas absents — vérification : verts avant 1.2 — fait le 24/12/2026 : cas ajoutés (remplacement d'une activation à la borne, révision périmée refusée avant le budget, liste de la portée lue pour une nouvelle entrée seulement) ; `PolicyPackServiceTest` 16 verts sur l'ancien code
- [x] 1.2 Appeler `PolicyBudgets.requireRoomForActivation` et `PolicyBudgets.requireRoomForOverride` dans `PolicyPackService` à la place des deux copies (D1) — vérification : 1.1 vert sans modification, et le texte « budget: » n'est plus écrit dans `PolicyPackService` — fait le 24/12/2026 : 16 verts sans modification des tests ; aucune occurrence de « budget: » dans `PolicyPackService`

## 2. Vérification d'ensemble

- [x] 2.1 Lancer les tests de `morpheus-application` et `PersistenceInvariantOwnershipTest` — vérification : verts — fait le 24/12/2026 : `morpheus-application` 892 tests, 0 échec, 13 ignorés ; `PersistenceInvariantOwnershipTest` 7 et `UnreferencedPublicMethodArchitectureTest` 12, verts
- [x] 2.2 Lancer `openspec validate refuse-an-exceeded-policy-budget-through-its-owner --strict` — vérification : aucun avertissement — fait le 24/12/2026 : valide, sans avertissement

## Workflow follow-up

- Archiver le changement après la revue : l'accord sur la campagne FURY le couvre.
