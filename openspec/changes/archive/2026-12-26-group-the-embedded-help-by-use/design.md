# Conception : ranger l'aide embarquée par usage

**Profil :** complet — la sortie d'une commande change et un gate est ajouté.

## Contexte

- [EXISTANT VÉRIFIÉ] Avant ce changement, `MorpheusCli` répartit le texte en quatre constantes : `HEADER` (titre et forme
  générale), `COMMANDS` (commandes de base), `ENVIRONMENT_AND_EXIT_CODES` et `MODES_AND_FAMILIES`. `printHelp` imprime les
  trois premières telles quelles (fin de ligne `\n`), puis la quatrième ligne à ligne (séparateur de la plateforme).
- [EXISTANT VÉRIFIÉ] `help <mots>` filtre les lignes de `COMMANDS` et celles de `MODES_AND_FAMILIES` qui commencent par
  `morpheus` (capacité `cli-command-help`).
- [EXISTANT VÉRIFIÉ] Huit titres portent un identifiant de jalon : les sept de la proposition et « Assisted reasoning (M27,
  read-only) ». Aucune ligne explicative n'en porte.
- [EXISTANT VÉRIFIÉ] `CliCommandTranscriptTest` et `MorpheusCliTest#theHelpBranchWritesTheWholeHelpForEveryFormOfTheHelpRequest`
  tiennent le texte.
- [EXISTANT VÉRIFIÉ] Lecteurs de l'aide dans le dépôt : aucun ne lit par position de ligne. Lisent un **titre** :
  `MorpheusCliTest`, `MorpheusMainTest`, `ProductionIntegrityContractTest` (M21), `ProviderPluginPlatformContractTest`
  (M22) et les validateurs `validate-m23` à `validate-m26` et `validate-r2`, `.ps1` et `.sh`. Lisent des lignes d'usage
  quel que soit leur ordre : `MorpheusHelpInvocationsParseTest`, `CliCommandPathsTest`, `distribution/build-portable.*`.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `cli-help-organization` | L'aide embarquée ne nomme aucun jalon | D2 |
| `cli-help-organization` | Les sections de l'aide suivent l'ordre d'usage déclaré | D1, D3 |

## Composants et frontières

`MorpheusCli` seul écrit le texte. Frontière : la branche de l'aide reste l'unique auteur du texte. Les tests et les
validateurs qui citent un titre suivent le nouveau titre ; `CliCommandRun#printText`, sans appelant, est retiré.

## Modèle de domaine et invariants

Sans objet : aucun type du domaine n'est touché.

## Traitements et interactions

Sans objet : aucun traitement ne change, seul un texte constant est réordonné.

## États et transitions

Sans objet : aucun cycle de vie.

## Contrats d'interface

Sortie de `help`. Aucun chemin de commande ne change ; le manifeste est inchangé.

## Persistance et intégrité

Sans objet : aucune donnée persistée.

## Transactions, concurrence et idempotence

Sans objet : texte constant.

## Sécurité et isolation

Sans objet : aucune frontière de confiance n'est touchée.

## Gestion des erreurs et reprise

Sans objet : aucune voie d'erreur ne change.

## Observabilité

Sans objet.

## Performance et stratégie de mesure

Sans objet : texte constant.

## Compatibilité, migration et retour arrière

Un script qui lit l'aide par position de ligne, ou qui cherche un titre portant un jalon, est rompu ; dans le dépôt, seuls
les lecteurs de titres du contexte le sont, et ils suivent dans le même changement. Sous Windows, les premières lignes de
l'aide se terminent par le séparateur de la plateforme, comme les suivantes (D4). Retour arrière : remettre l'ancien
texte, l'ancienne transcription et les titres cités.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Non applicable : une seule classe est touchée, aucune dépendance ne change | | | |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : pour un gate, la vue d'activité remplace la séquence | | | |
| Activité ou décision | flowchart (activité) | Comment le gate juge-t-il le texte de l'aide ? | Gates et preuves | les deux | page durable |
| Domaine et ports | classDiagram (UML) | Non applicable | | | |
| États | stateDiagram-v2 (UML) | Non applicable | | | |
| Persistance | erDiagram (entité-relation) | Non applicable | | | |
| Paquets et modules | flowchart (paquets) | Non applicable | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune commande nouvelle | | | |
| Déploiement | flowchart (déploiement) | Non applicable | | | |
| Contexte externe | C4Context (C4) | Non applicable | | | |

### Comment le gate juge-t-il le texte de l'aide ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : les deux exigences de `cli-help-organization`

```mermaid
flowchart TD
    d(["Sortie de morpheus help"]) --> vide{"Texte non vide ?"}
    vide -->|"non"| e0["Échec : contrôle à vide"]
    vide -->|"oui"| jalon{"Une ligne porte un identifiant de jalon ?"}
    jalon -->|"oui"| e1["Échec : ligne nommée"]
    jalon -->|"non"| ordre{"Titres dans l'ordre déclaré ?"}
    ordre -->|"non"| e2["Échec : premier titre déplacé nommé"]
    ordre -->|"oui"| lignes{"Mêmes lignes d'usage qu'avant ?"}
    lignes -->|"non"| e3["Échec : ligne ajoutée ou perdue nommée"]
    lignes -->|"oui"| ok(["Passe"])
```

## Décisions

### D1 : ordre d'usage proposé
- **Nature** : [PROPOSITION]
- **Exigences servies** : Les sections de l'aide suivent l'ordre d'usage déclaré
- **Choix** : commandes de base ; composition ; critères et contraintes ; requêtes, vues et exports ; portefeuilles ; packs
  de règles ; mutation de cycle de vie ; orchestration ; MINOS et NEXUS ; plugins de provider ; intégrité du produit ;
  MCP ; API locale ; serveur distant ; variables d'environnement et codes de sortie en fin.
- **Raisonnement assisté** : la section « Assisted reasoning (read-only) », que cette liste ne nomme pas, se place après les
  portefeuilles et avant les packs de règles : elle ne fait qu'analyser, et l'analyse vient entre la lecture et la
  gouvernance dans l'ordre de la proposition.
- **Alternatives écartées** : ordre alphabétique (sépare lecture et écriture d'un même sujet).
- **Compromis** : un ordre est toujours discutable ; il est déclaré une fois dans le test.
- **ADR** : non concerné.

### D2 : le refus des jalons est une assertion sur la sortie
- **Nature** : [DÉCISION]
- **Exigences servies** : L'aide embarquée ne nomme aucun jalon
- **Choix** : assertion sur le texte produit par la commande, dans `morpheus-cli` ; intention : l'aide parle à un
  utilisateur, pas à l'histoire du projet (skill `enforcement-choice`).
- **Alternatives écartées** : assertion sur le texte des sources (verrait aussi les commentaires).
- **Compromis** : le motif doit épargner un mot légitime de même forme ; aucun n'existe dans l'aide actuelle.
- **ADR** : non concerné.

### D3 : la conservation des lignes d'usage se prouve contre l'ancienne transcription
- **Nature** : [DÉCISION]
- **Exigences servies** : Les sections de l'aide suivent l'ordre d'usage déclaré
- **Choix** : comparer les ensembles de lignes d'usage avant de remplacer la transcription, dans la même PR.
- **Alternatives écartées** : relecture seule.
- **Compromis** : preuve ponctuelle, consignée dans la PR.
- **ADR** : non concerné.

### D4 : toute l'aide est imprimée ligne à ligne
- **Nature** : [DÉCISION]
- **Exigences servies** : Les sections de l'aide suivent l'ordre d'usage déclaré
- **Choix** : chaque ligne se termine par le séparateur de la plateforme. Les variables et les codes de sortie, passés en
  fin de texte, gardent leur propre constante, que `help <mots>` ne lit pas.
- **Alternatives écartées** : garder deux façons d'imprimer (les fins de ligne changeraient deux fois dans un même texte
  sous Windows).
- **Compromis** : sous Windows, les octets des premières lignes changent ; leur texte non.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| `docs/user/CLI.md` ne suit pas l'ordre de l'aide : composition avant les exigences et les changements, puis critères, contraintes, analyse, qualité, MINOS, NEXUS, JARVIS, transition de cycle de vie, API et MCP, codes de sortie ; requêtes, portefeuilles, packs de règles, plugins et serveur distant n'y ont pas de section | `docs/user/CLI.md` | `MorpheusCli#printHelp` | ordre de la page gardé : le mainteneur ne l'a pas demandé et ses sections numérotées sont citées par leur numéro ; la page dit l'ordre de l'aide |
| `reason help` a son propre texte, dont le titre portait un jalon | `MorpheusReasoningCli` | exigence sur `morpheus help` | titre sans jalon ; le même test lit les deux aides |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| L'aide embarquée ne nomme aucun jalon | les deux | `MorpheusCliTest#noLineOfTheHelpNamesAMilestoneOfTheProject`, vu en échec sur l'ancien texte puis sur une ligne explicative plantée | vert |
| Les sections … ordre d'usage déclaré | Ordre des sections | `MorpheusCliTest#theSectionsOfTheHelpFollowTheOrderOfUse`, vu en échec de même | vert |
| idem | Lignes d'usage conservées | comparaison chiffrée dans `tasks.md`, 2.2 ; `CliCommandPathsTest#everyDeclaredPathIsInAUsageLineOfTheEmbeddedHelp` | égales ; vert |

## Documentation durable et diagrammes à mettre à jour

Page durable `cli-help-organization.md` ; `docs/user/CLI.md`.

## Questions ouvertes

Tranchées par le mainteneur le 2026-12-25, à la préparation de la campagne PREMIER-CONTACT :

- Ordre des sections : celui de D1.
