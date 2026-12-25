# Conception : ranger l'aide embarquée par usage

**Profil :** complet — la sortie d'une commande change et un gate est ajouté.

## Contexte

- [EXISTANT VÉRIFIÉ] `MorpheusCli#printHelp` écrit un bloc de tête (usage, commandes de base, variables d'environnement,
  codes de sortie) puis `MODES_AND_FAMILIES`, ligne à ligne.
- [EXISTANT VÉRIFIÉ] `CliCommandTranscriptTest` et `MorpheusCliTest#theHelpBranchWritesTheWholeHelpForEveryFormOfTheHelpRequest`
  tiennent le texte.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `cli-help-organization` | L'aide embarquée ne nomme aucun jalon | D2 |
| `cli-help-organization` | Les sections de l'aide suivent l'ordre d'usage déclaré | D1, D3 |

## Composants et frontières

`MorpheusCli` seul. Frontière : la branche de l'aide reste l'unique auteur du texte.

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

Un script qui lit l'aide par position de ligne serait rompu ; aucun n'est connu dans le dépôt (à vérifier par une
recherche, tâche 1.1). Retour arrière : remettre l'ancienne transcription.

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

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| `docs/user/CLI.md` suit-il l'ordre de l'aide ? | `docs/user/CLI.md` | `MorpheusCli#printHelp` | à relever en 1.1 ; aligné en 2.3 si le mainteneur le souhaite |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| L'aide embarquée ne nomme aucun jalon | les deux | test de `morpheus-cli`, violation plantée | à écrire |
| Les sections … ordre d'usage déclaré | Ordre des sections | même test | à écrire |
| idem | Lignes d'usage conservées | comparaison consignée dans la PR ; gate de `public-surface-convergence` | manuel ; existant |

## Documentation durable et diagrammes à mettre à jour

Page durable `cli-help-organization.md` ; `docs/user/CLI.md`.

## Questions ouvertes

Tranchées par le mainteneur le 2026-12-25, à la préparation de la campagne PREMIER-CONTACT :

- Ordre des sections : celui de D1.
