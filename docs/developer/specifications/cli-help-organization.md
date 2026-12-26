# Ordre et titres de l'aide de la CLI (`cli-help-organization`)

Spec de référence : [`openspec/specs/cli-help-organization/spec.md`](../../../openspec/specs/cli-help-organization/spec.md)
· Changement archivé `2026-12-26-group-the-embedded-help-by-use`
· Relevé du 2026-12-26.

## Objet et périmètre

Où un utilisateur trouve une commande dans la sortie de `morpheus help`.

- **Acteurs** : utilisateur de la CLI `morpheus`.
- **Déclencheurs** : `morpheus`, `morpheus help`, `morpheus --help`, `morpheus -h`.
- **Inclus** : ordre des sections, texte de leurs titres, place des variables d'environnement et des codes de sortie.
- **Exclus** : l'aide d'une commande (voir [`cli-command-help`](cli-command-help.md)) ; l'existence d'une ligne d'usage par
  commande (voir [`public-surface-convergence`](public-surface-convergence.md)) ; le texte propre à `reason help`.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | L'aide embarquée ne nomme aucun jalon | aucune ligne, titre ou explication, ne porte un identifiant tel que `M26` | `[EXIGENCE]` |
| R2 | Les sections de l'aide suivent l'ordre d'usage déclaré | des premiers pas aux serveurs ; ranger ne change aucune ligne d'usage | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` (`MorpheusCli`) :

- **Titre** : une ligne sans retrait qui finit par `:`. Les lignes d'usage et les lignes explicatives sont en retrait.
- **Ordre** : déclaré une fois, dans `MorpheusCliTest` (`HELP_SECTIONS`).

  | Usage | Sections |
  |---|---|
  | premiers pas | `Usage`, `Commands` |
  | lecture | composition, critères d'acceptation, contraintes, requêtes et vues, portefeuilles |
  | analyse | raisonnement assisté |
  | gouvernance | packs de règles, mutation de cycle de vie, orchestration |
  | intégrations | MINOS, NEXUS, plugins de provider, intégrité du produit |
  | serveurs | MCP, API locale, serveur distant |
  | contrat du processus | variables d'environnement, codes de sortie |

- **Fin de texte** : les variables et les codes de sortie ne documentent aucune invocation. `help <mots>` ne les lit pas.
- **Fins de ligne** : chaque ligne se termine par le séparateur de la plateforme.
- **Ajouter une section** : sa place suit l'usage, et son titre entre dans `HELP_SECTIONS` au même endroit.
- **Lecteurs d'un titre** : les validateurs `validate-m23` à `validate-m26` et `validate-r2` cherchent un titre dans l'aide
  du paquet construit, `ProductionIntegrityContractTest` et `ProviderPluginPlatformContractTest` dans la source. Un titre
  réécrit change avec eux.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Activité | flowchart (activité, adaptation UML) | Comment le build juge-t-il le texte de l'aide ? | CLI et câblage, Gates et preuves | R1, R2 | [ci-dessous](#comment-le-build-juge-t-il-le-texte-de-laide-) |

Non applicables : composants et séquence (une classe imprime un texte constant) ; classes et persistance (aucun type ni
schéma) ; états (une invocation ne garde rien) ; cas d'utilisation, déploiement et contexte (un seul acteur, un seul
processus).

### Comment le build juge-t-il le texte de l'aide ?

Type : activité (organigramme, adaptation UML) · Existant vérifié · Exigences R1, R2.

```mermaid
flowchart TD
    d(["Sortie de morpheus help"]) --> vide{"Assez de lignes ?"}
    vide -->|"non"| e0["Échec : contrôle à vide"]
    vide -->|"oui"| jalon{"Une ligne porte un identifiant de jalon ?"}
    jalon -->|"oui"| e1["Échec : ligne nommée"]
    jalon -->|"non"| ordre{"Titres dans l'ordre déclaré ?"}
    ordre -->|"non"| e2["Échec : premier titre déplacé nommé"]
    ordre -->|"oui"| texte{"Texte égal à la transcription help ?"}
    texte -->|"non"| e3["Échec : sortie écrite à côté"]
    texte -->|"oui"| ok(["Passe"])
```

Les trois contrôles sont des tests séparés : chacun échoue sous son propre nom. La transcription garde chaque ligne
d'usage ; `CliCommandPathsTest` refuse en plus une commande déclarée sans ligne.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` `reason help`, texte propre de `MorpheusReasoningCli`, porte un identifiant de jalon dans son titre.
  R1 porte sur `morpheus help`.
- `[EXISTANT VÉRIFIÉ]` [`docs/user/CLI.md`](../../user/CLI.md) garde son propre ordre de sections.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | Aide générale ; Un titre reprend un jalon | activité | `2026-12-26-group-the-embedded-help-by-use`, 2.1 | [`MorpheusCliTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/MorpheusCliTest.java)`#noLineOfTheHelpNamesAMilestoneOfTheProject` |
| R2 | Ordre des sections | activité | idem, 2.1 et 2.2 | `MorpheusCliTest#theSectionsOfTheHelpFollowTheOrderOfUse`, `#theHelpOfACommandTakesNothingFromTheSectionsThatDocumentNoInvocation`, `#everyLineOfTheHelpEndsWithTheSeparatorOfThePlatform` |
| R2 | Lignes d'usage conservées | activité | idem, 2.2 (comparaison chiffrée) | [`CliCommandTranscriptTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/CliCommandTranscriptTest.java) (transcription `help`) ; [`CliCommandPathsTest`](../../../morpheus-cli/src/test/java/com/morpheus/cli/CliCommandPathsTest.java)`#everyDeclaredPathIsInAUsageLineOfTheEmbeddedHelp` |

## Sources

- Décisions : [ARCH-0149](../../architecture/adr/ARCH-0149-une-commande-et-un-outil-sont-servis-par-une-classe-de-capacite.md).
- Aide d'une commande : [`cli-command-help`](cli-command-help.md).
