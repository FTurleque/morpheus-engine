# Conception : nommer les providers embarqués quand celui du projet ne l'est pas

**Profil :** complet — le texte d'un refus relayé par trois transports change.

## Contexte

- [EXISTANT VÉRIFIÉ] `PublishableProviderCatalog#providerOf` lève `ProviderNotPackagedException`, dont le message porte le seul
  identifiant enregistré.
- [EXISTANT VÉRIFIÉ] `PublishableProviderCatalog#providers` rend les providers dans l'ordre de leurs identifiants.
- [EXISTANT VÉRIFIÉ] `ProjectRegistration#packagedProviders` met cette liste en texte, avec `none` pour un catalogue vide.
- [EXISTANT VÉRIFIÉ] `RegisteredProjectWriteCapabilityResolver` recopie le message sans la liste.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `project-provider-binding` | A refusal of a provider the launcher does not package SHALL name the packaged providers | §Composants, §Gestion des erreurs, D1 |

## Composants et frontières

- **Socle applicatif** : `PublishableProviderCatalog` gagne `packagedNames()` (à créer), reprise de la méthode privée de
  `ProjectRegistration`, qui l'appelle désormais. `ProviderNotPackagedException` reçoit cette liste.
- **Gouvernance et portefeuille** : `RegisteredProjectWriteCapabilityResolver` compose sa raison à partir du message de l'exception
  du catalogue, sans recopier le texte.
- Aucun transport ne change : chacun relaie déjà le message. Un refus levé en exception est filtré par
  `ServerLocationDisclosure` sur HTTP et MCP ; la CLI, locale, l'écrit tel quel. La raison de `WRITE_CHANGE` sort dans un
  résultat, sans ce filtre : pour cette cause, elle ne contient que des identifiants de providers.

## Modèle de domaine et invariants

Sans objet : aucun type nouveau.

## Traitements et interactions

Message cible : `the provider of this project is not packaged by this launcher: <id>; packaged providers: <liste ou none>`.

## États et transitions

Sans objet.

## Contrats d'interface

Codes et statuts inchangés. Le message commence comme aujourd'hui ; la liste s'ajoute à la fin.

## Persistance et intégrité

Sans objet : aucune écriture.

## Transactions, concurrence et idempotence

Sans objet : le catalogue est immuable.

## Sécurité et isolation

Les identifiants des providers embarqués sont publics : l'enregistrement les donne déjà. Le message ne contient ni racine de projet
ni emplacement.

## Gestion des erreurs et reprise

L'opérateur relance avec un lanceur qui embarque le provider nommé. La reprise ne demande aucune écriture.

## Observabilité

Sans objet.

## Performance et stratégie de mesure

Sans objet : la liste est composée au seul moment du refus.

## Compatibilité, migration et retour arrière

Un outil qui compare le message entier verrait une différence ; le type et le statut restent la voie de décision. Aucun retour
arrière particulier.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui met la liste en texte, et qui la relaie ? | Socle applicatif ; Gouvernance et portefeuille ; transports | `project-provider-binding` › A refusal of a provider the launcher does not package SHALL name the packaged providers | `docs/developer/specifications/project-provider-binding.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Que reçoit l'appelant d'une synchronisation refusée ? | Transports ; Socle applicatif | `project-provider-binding` › A refusal of a provider the launcher does not package SHALL name the packaged providers | `docs/developer/specifications/project-provider-binding.md` |
| Activité ou décision | flowchart (activité) | Non applicable : un seul test, le provider est embarqué ou non, montré par la séquence | | | |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type ni port ne change de forme | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun état | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucune table | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : `lifecycle.mutation` dépend déjà de `provider` | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune surface ajoutée | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Qui met la liste en texte, et qui la relaie ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : `project-provider-binding` › A refusal of a provider the launcher does not package SHALL name the packaged providers

```mermaid
flowchart LR
    subgraph transports["CLI, Serveur MCP, API HTTP"]
        relais["relais du message"]
    end
    subgraph socle["Socle applicatif"]
        inscription["ProjectRegistration"]
        catalogue["PublishableProviderCatalog"]
        refus["ProviderNotPackagedException"]
    end
    subgraph gouvernance["Gouvernance et portefeuille"]
        ecriture["RegisteredProjectWriteCapabilityResolver"]
    end
    relais --> catalogue
    catalogue --> refus
    inscription -.->|"packagedNames"| catalogue
    ecriture -.->|"même texte"| catalogue
    catalogue -.->|"liste"| refus
```

Le catalogue est le seul propriétaire de la liste et de sa forme.

### Que reçoit l'appelant d'une synchronisation refusée ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `project-provider-binding` › A refusal of a provider the launcher does not package SHALL name the packaged providers

```mermaid
sequenceDiagram
    autonumber
    actor A as CLI, MCP ou HTTP
    participant K as PublishableProviderCatalog
    participant P as PublishableProvider
    A->>K: providerOf(projet)
    alt provider embarqué
        K-->>A: le provider enregistré
        A->>P: lecture du workspace
    else provider non embarqué
        K-->>A: refus, provider enregistré puis providers embarqués ou none
        Note over A,P: aucun autre provider ne lit le workspace
    end
```

Le refus précède toute lecture : aucun provider de repli n'est choisi.

## Décisions

### D1 : compléter le message, pas les pages

- Nature : [PROPOSITION]
- Exigences servies : A refusal of a provider the launcher does not package SHALL name the packaged providers
- Choix : le refus donne la liste, avec la forme de l'enregistrement, et couvre aussi la capacité d'écriture.
- Alternatives écartées : corriger les deux pages, ce qui laisse l'opérateur sans l'information ; un champ machine par transport,
  qu'aucun client ne demande.
- Compromis : un message plus long de quelques identifiants.
- ADR : aucun.

## Écarts constatés

| Source | Dit | Fait constaté | Traitement |
|---|---|---|---|
| `docs/developer/specifications/mcp-project-bootstrap.md`, `mcp-quality-and-analysis.md` | le refus nomme aussi les providers disponibles | il ne nomme que l'enregistré | les pages deviennent exactes |
| `RegisteredProjectWriteCapabilityResolver` | copie du même message, absente du constat | même manque | inclus |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| A refusal of a provider the launcher does not package SHALL name the packaged providers | A synchronization names what the launcher packages | `PublishableProviderCatalogTest`, assertion à compléter | à écrire |
| A refusal of a provider the launcher does not package SHALL name the packaged providers | A launcher that packages no provider | `PublishableProviderCatalogTest`, cas à ajouter | à écrire |
| A refusal of a provider the launcher does not package SHALL name the packaged providers | The write capability is denied for the same cause | `RegisteredProjectWriteCapabilityResolverTest` | à adapter |
| A refusal of a provider the launcher does not package SHALL name the packaged providers | The refusal is relayed without a location | `MorpheusProjectSyncDisclosureTest`, cas à ajouter ; tests de l'outil `sync_project` | à écrire |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/project-provider-binding.md` : exigence, matrice, deux vues. Les deux autres pages sont relues sans changement attendu.

## Questions ouvertes

Aucune.
