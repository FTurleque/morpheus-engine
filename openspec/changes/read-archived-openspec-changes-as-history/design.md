# Conception : lire les changements OpenSpec archivés comme historique

**Profil :** complet — un comportement exécutable, un format persisté et trois surfaces changent.

## Contexte

- [EXISTANT VÉRIFIÉ] `OpenSpecWorkspaceListing#changeRoots` filtre `archive` ; son Javadoc dit « archive is history, not a
  change ».
- [EXISTANT VÉRIFIÉ] `OpenSpecSpecificationProvider` déclare déjà les capacités `READ_HISTORY` et `READ_ARCHIVES` quand le
  répertoire d'archive existe, alors que le lecteur rapporte la catégorie non supportée.
- [EXISTANT VÉRIFIÉ] Les exigences portent leur état temporel dans le store (`requirement_versions.temporal_state`) ;
  `snapshot_changes` n'a pas de colonne équivalente.
- [EXISTANT VÉRIFIÉ] Sur ce dépôt, 150 des 169 répertoires d'archive portent proposition, conception, specs et tâches.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `historical-change-reading` | Un changement archivé est publié comme historique | D1, D2, §Persistance |
| `historical-change-reading` | Une lecture de changements ne rend l'historique que sur demande | D3, §Contrats |
| `historical-change-reading` | Un changement historique ne compte pas comme travail en cours | D4 |

## Composants et frontières

- `morpheus-provider-openspec` : `OpenSpecWorkspaceListing` gagne la liste des racines archivées ;
  `OpenSpecChangeMetadataReader` les lit comme les actives ; `OpenSpecRequirementDeltaReader` ne les lit pas.
- `morpheus-domain` et `morpheus-application` : état temporel d'un changement (voir question de modèle).
- Stores : parité `store-memory` et `store-sqlite`.
- Surfaces : `MorpheusChangeCli`, `MorpheusChangeMcpTools`, routes des changements de `morpheus-api`.
- Frontières : neutralité provider (un consommateur de port ne sait pas que l'historique vient d'un répertoire) ;
  `provider-ingestion-budget`.

## Modèle de domaine et invariants

[QUESTION] voir la proposition. Invariant commun aux deux options : un changement `HISTORICAL` n'a aucun delta publié et
n'est jamais la cible d'une transition.

## Traitements et interactions

Voir la séquence.

## États et transitions

Un changement est lu `PROPOSED` (actif) ou `HISTORICAL` (archivé) à chaque publication, d'après son emplacement. Il n'y a
pas de transition persistée entre les deux : le snapshot suivant le relit.

## Contrats d'interface

Filtre d'état temporel sur `changes list` (CLI), `list_changes` (MCP) et la route de liste des changements (HTTP) ;
champ d'état et date d'archivage dans la forme publique d'un changement, par `PublicPayloads`. Manifeste et OpenAPI
bougent ensemble (skill `public-capability`).

## Persistance et intégrité

[PROPOSITION] Une migration nouvelle ajoute à `snapshot_changes` l'état temporel et la date d'archivage. Aucune migration
publiée n'est modifiée (DATA-0184). Les snapshots existants se lisent comme entièrement non historiques.

## Transactions, concurrence et idempotence

Inchangé : publication complète et atomique (DATA-0143, DATA-0144).

## Sécurité et isolation

L'archive est un contenu de workspace, non fiable (SEC-0157) : mêmes bornes de traversée et mêmes refus
que pour les changements actifs.

## Gestion des erreurs et reprise

Un changement archivé illisible suit la règle des changements actifs (`project-ingestion-port` › An incomplete read SHALL
NOT be published). [QUESTION] faut-il au contraire tolérer une archive ancienne mal formée par un diagnostic ? À trancher
avec la question de date.

## Observabilité

Le reçu de synchronisation compte les sources de l'archive dans `sources`.

## Performance et stratégie de mesure

L'archive multiplie les fichiers lus. Stratégie : mesurer la synchronisation de ce dépôt avant et après (13 s et
973 sources le 25/12/2026), et confronter le nombre de fichiers au budget d'ingestion. Aucun seuil n'est proposé.

## Compatibilité, migration et retour arrière

Les lectures par défaut rendent ce qu'elles rendaient. Retour arrière après migration : la colonne reste, inutilisée.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Quelles parties voient passer l'historique ? | Providers et plugins, Ingestion et publication, Persistance, surfaces | les trois | page durable ; arc42 §5.4 |
| Séquence nominale et refus | sequenceDiagram (UML) | Comment une liste demande-t-elle l'historique ? | surfaces, Requêtes et analyse, Persistance | Une lecture de changements ne rend l'historique que sur demande | page durable |
| Activité ou décision | flowchart (activité) | Comment un répertoire de changement est-il classé à la lecture ? | Providers et plugins | Un changement archivé est publié comme historique | `docs/developer/OPENSPEC_PROVIDER.md` |
| Domaine et ports | classDiagram (UML) | Non applicable à ce stade : dépend de la question de modèle ; à dessiner une fois tranchée | | | |
| États | stateDiagram-v2 (UML) | Non applicable : deux états sans transition persistée | | | |
| Persistance | erDiagram (entité-relation) | Non applicable à ce stade : une colonne ajoutée, à dessiner avec la migration | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune arête nouvelle | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune commande ni outil nouveau, un filtre | | | |
| Déploiement | flowchart (déploiement) | Non applicable | | | |
| Contexte externe | C4Context (C4) | Non applicable | | | |

### Quelles parties voient passer l'historique ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : les trois exigences de `historical-change-reading`

```mermaid
flowchart LR
    subgraph ws["Workspace OpenSpec"]
        actifs["openspec/changes/*"]
        archive["openspec/changes/archive/*"]
    end
    subgraph provider["Providers et plugins"]
        listing["OpenSpecWorkspaceListing"]
        meta["OpenSpecChangeMetadataReader"]
        delta["OpenSpecRequirementDeltaReader"]
    end
    subgraph app["Ingestion et publication"]
        ingestion["ProjectContentIngestion"]
    end
    subgraph store["Persistance"]
        changes[("snapshot_changes")]
    end
    actifs --> listing
    archive -.->|"cible"| listing
    listing --> meta
    listing --> delta
    meta --> ingestion
    delta --> ingestion
    ingestion --> changes
```

Le lecteur de deltas ne reçoit que les racines actives : c'est ce qui tient l'exclusion des deltas archivés.

### Comment une liste demande-t-elle l'historique ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `historical-change-reading` › Une lecture de changements ne rend l'historique que sur demande

```mermaid
sequenceDiagram
    autonumber
    actor A as CLI, MCP ou HTTP
    participant S as Surface des changements
    participant Q as BusinessContentQueryService
    participant St as Store de contenu
    A->>S: liste des changements, filtre facultatif
    alt filtre invalide
        S-->>A: entrée invalide, aucune lecture
    else sans filtre
        S->>Q: page des changements non historiques
        Q->>St: lire
        St-->>A: changements actifs seulement
    else filtre historique
        S->>Q: page des changements historiques
        Q->>St: lire
        St-->>A: changements historiques, état et date
    end
```

### Comment un répertoire de changement est-il classé à la lecture ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `historical-change-reading` › Un changement archivé est publié comme historique

```mermaid
flowchart TD
    d(["Répertoire sous openspec/changes"]) --> a{"Sous archive ?"}
    a -->|"non"| actif["Changement actif : métadonnées et deltas lus"]
    a -->|"oui"| date{"Préfixe de date lisible ?"}
    date -->|"oui"| hist["Changement HISTORICAL daté : métadonnées seules"]
    date -->|"non"| q["Question ouverte : refus ou date inconnue"]
```

## Décisions

### D1 : l'archive se lit par les lecteurs existants
- **Nature** : [DÉCISION]
- **Exigences servies** : Un changement archivé est publié comme historique
- **Choix** : mêmes lecteurs de métadonnées, racines différentes.
- **Alternatives écartées** : un lecteur d'archive distinct (deux lecteurs du même format ont déjà divergé, constat AUD-QUA-29).
- **Compromis** : une archive écrite sous un ancien schéma est lue par les règles actuelles.
- **ADR** : non concerné.

### D2 : les deltas archivés ne sont pas publiés
- **Nature** : [DÉCISION]
- **Exigences servies** : Un changement archivé est publié comme historique
- **Choix** : le lecteur de deltas ne reçoit pas les racines archivées.
- **Alternatives écartées** : les publier `HISTORICAL` (volume, et rapprochement avec les exigences courantes non défini).
- **Compromis** : le lien exigence → changement d'origine reste à faire.
- **ADR** : non concerné.

### D3 : l'historique est un filtre, pas une liste à part
- **Nature** : [PROPOSITION]
- **Exigences servies** : Une lecture de changements ne rend l'historique que sur demande
- **Choix** : un paramètre sur les lectures existantes.
- **Alternatives écartées** : commande et outil dédiés (une ligne de manifeste et un outil MCP de plus).
- **Compromis** : un paramètre de plus sur trois surfaces.
- **ADR** : non concerné.

### D4 : l'état temporel est persisté
- **Nature** : [PROPOSITION], suspendue à la question de modèle
- **Exigences servies** : les trois
- **Choix** : colonne par migration nouvelle.
- **Alternatives écartées** : déduire l'état du chemin source à chaque lecture (un consommateur de port dépendrait du format OpenSpec).
- **Compromis** : migration, version produit, guide UPGRADE.
- **ADR** : ADR à proposer.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Le provider déclare `READ_ARCHIVES` et le lecteur rapporte `ARCHIVES` non supportée | `OpenSpecSpecificationProvider` | `OpenSpecSpecificationContentReader#report` | résolu par ce changement |
| Le message de report cite le jalon M3, livré depuis longtemps | `OpenSpecSpecificationContentReader#report` | `docs/project/governance/ROADMAP.md` | message retiré avec le support |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Un changement archivé est publié comme historique | les trois | tests du provider sur une fixture avec archive ; `ProviderAntiLockInTest` | à écrire |
| Une lecture … que sur demande | les trois | tests par surface ; `PublicPayloadConvergenceTest` ; parité des stores | à écrire |
| Un changement historique ne compte pas … | les deux | tests de `morpheus-application` (qualité, cycle de vie) | à écrire |

## Documentation durable et diagrammes à mettre à jour

Page durable `historical-change-reading.md` ; `docs/developer/OPENSPEC_PROVIDER.md` ; arc42 §5.4 ; `docs/user/CLI.md` ;
guide UPGRADE de la version qui porte la migration.

## Questions ouvertes

Aucune au-delà de celles de la proposition ; les trois se tranchent avant le groupe 2 des tâches.
