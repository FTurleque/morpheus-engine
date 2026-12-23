# Conception : ignorer un exemple d'exigence clôturé hors d'une section de delta

Conception allégée : une condition change de place dans un lecteur.

## Contexte

- [EXISTANT VÉRIFIÉ] `normalizeDeltaFile` calcule `afterUnclosedFence`, écarte et nomme le titre si aucune section n'est
  ouverte, puis seulement saute une ligne clôturée.
- [EXISTANT VÉRIFIÉ] `requirementEnd` applique déjà la règle voulue :
  `fences.isFenced(index) && !isAfterUnclosedFence(fences, index)`.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `openspec-provider-reading` | A requirement example inside a closed code fence is never reported as a skipped requirement | D1 |

## Décisions

### D1 : sauter la ligne clôturée avant de juger la section
- **Nature** : [DÉCISION]
- **Exigences servies** : `openspec-provider-reading` › A requirement example inside a closed code fence is never reported as a skipped requirement
- **Choix** : placer le saut d'une ligne clôturée, hors bloc jamais refermé, avant le contrôle de la section, et retirer le
  saut devenu redondant.
- **Alternatives écartées** : filtrer le diagnostic après coup, ce qui laisserait `skippedRequirements` faux.
- **Compromis** : aucun ; un titre après un bloc jamais refermé reste nommé.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Le même texte est lu sans diagnostic comme spécification courante, `PARTIAL` comme delta | `OpenSpecCurrentSpecificationReader` | `OpenSpecRequirementDeltaReader` | corrigé par ce changement |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| A requirement example inside a closed code fence… | An example under a notes section | `OpenSpecRequirementDeltaReaderTest`, nouveau cas | à écrire |
| idem | An example before the first delta section | même classe, et statut READ par `OpenSpecSpecificationContentReaderTest` | à écrire |
| idem | A requirement after a fence that never closes | même classe, `#anUnclosedFenceIsNamedAndNoRequirementAfterItInheritsAKind` | existant |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/specifications/openspec-provider-reading.md` : exigence, comportement, traçabilité.

## Questions ouvertes

Aucune.
