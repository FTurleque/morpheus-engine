# Tâches : refuser un budget de politique dépassé par son seul propriétaire

## 1. Service

- [ ] 1.1 S'assurer que `PolicyPackServiceTest` fige le refus d'une activation et d'une surcharge de trop, texte compris, et l'admission d'un remplacement à la borne ; écrire les cas absents — vérification : verts avant 1.2
- [ ] 1.2 Appeler `PolicyBudgets.requireRoomForActivation` et `PolicyBudgets.requireRoomForOverride` dans `PolicyPackService` à la place des deux copies (D1) — vérification : 1.1 vert sans modification, et le texte « budget: » n'est plus écrit dans `PolicyPackService`

## 2. Vérification d'ensemble

- [ ] 2.1 Lancer les tests de `morpheus-application` et `PersistenceInvariantOwnershipTest` — vérification : verts
- [ ] 2.2 Lancer `openspec validate refuse-an-exceeded-policy-budget-through-its-owner --strict` — vérification : aucun avertissement

## Workflow follow-up

- Archiver le changement après la revue : l'accord sur la campagne FURY le couvre.
