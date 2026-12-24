# Conception : refuser un budget de politique dépassé par son seul propriétaire

Conception allégée : aucun comportement spécifié ne change.

## Contexte

- [EXISTANT VÉRIFIÉ] Le service ne compte que pour une activation ou une surcharge nouvelle ; un remplacement ne consomme
  aucune place. Cette condition reste au service.
- [EXISTANT VÉRIFIÉ] Les stores comptent de nouveau, de façon atomique, par `PolicyBudgets`.

## Exigences couvertes

Sans objet : `skip_specs`.

## Décisions

### D1 : garder le contrôle du service, en l'écrivant une fois
- **Nature** : [DÉCISION]
- **Exigences servies** : aucune modifiée
- **Choix** : le service garde sa condition « nouvelle entrée » et délègue la comparaison et le refus à `PolicyBudgets`.
- **Alternatives écartées** : retirer le contrôle du service et laisser le store refuser, ce qui changerait l'ordre des
  refus rendus.
- **Compromis** : aucun.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| La même borne est comparée et refusée à deux endroits | `PolicyPackService` | `PolicyBudgets` | corrigé par ce changement |

## Stratégie de vérification

| Objet | Preuve | État |
|---|---|---|
| Refus au dépassement, texte compris, et remplacement admis à la borne | `PolicyPackServiceTest` | à compléter si un cas manque |

## Documentation durable et diagrammes à mettre à jour

Aucune : `docs/developer/specifications/persistence-invariant-ownership.md` nomme déjà `PolicyBudgets` comme propriétaire.

## Questions ouvertes

Aucune.
