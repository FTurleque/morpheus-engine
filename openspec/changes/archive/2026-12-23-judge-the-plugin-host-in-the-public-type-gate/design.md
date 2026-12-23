# Conception : juger l'hôte de plugins dans la porte des types publics

Conception allégée : le changement ne touche qu'un test d'architecture et sa page.

## Contexte

- [EXISTANT VÉRIFIÉ] `UnreferencedPublicTypeArchitectureTest.isJudgedModule` ne regarde que le premier segment du chemin.
- [EXISTANT VÉRIFIÉ] `UnreferencedPublicMethodArchitectureTest.isJudged` compare le chemin à `SDK_HOST_SOURCES` quand le
  module est `morpheus-provider-sdk`.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `dead-code-refusal` | A public type of a product module SHALL have a production caller or a written reason | D1, D2 |

## Décisions

### D1 : la frontière de la porte des méthodes, reprise telle quelle
- **Nature** : [DÉCISION]
- **Exigences servies** : `dead-code-refusal` › A public type of a product module SHALL have a production caller or a written reason
- **Choix** : retirer `morpheus-provider-sdk` de `NOT_JUDGED` et juger, dans ce module, les seules sources du paquet de l'hôte.
- **Alternatives écartées** : lister les trois types du SPI dans la table des exceptions (une exception par type du SPI, que
  `ProviderPluginSpiArchitectureTest` énumère déjà) ; partager la méthode entre les deux portes (deux lignes, et chaque
  porte garde sa propre table de modules).
- **Compromis** : la constante du chemin existe dans les deux portes.
- **ADR** : SEC-0173 la couvre ; aucun nouvel ADR.

### D2 : un fichier de service du SDK ne vaut toujours pas appelant
- **Nature** : [DÉCISION]
- **Exigences servies** : la même
- **Choix** : le module SDK n'a que son paquet hôte de jugé ; un `META-INF/services` qu'il porterait n'excuse aucun type.
- **Alternatives écartées** : le compter, ce qui ouvrirait une excuse que rien n'emploie.
- **Compromis** : aucun aujourd'hui, le module n'enregistre aucun service.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| La porte dispense l'hôte que l'ADR dit jugé | `NOT_JUDGED` | SEC-0173 | corrigé par ce changement |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| A public type of a product module… | An uncalled public type of the plugin host fails the build | cas de forme sur des sources plantées, puis type planté dans l'hôte et retiré | à écrire |
| idem | Verification tooling and the plugin SDK are not judged | `#verificationToolingAndThePluginSdkAreNotJudgedButTheirSourcesStillCallJudgedTypes`, adapté au SPI | à adapter |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/specifications/dead-code-refusal.md` : R4, comportement détaillé, écart « Modules exclus », traçabilité.

## Questions ouvertes

Aucune.
