# Conception : dire exactement ce que le profil d'outils core ne sert pas

**Profil :** complet — le texte des instructions servies change et un gate est ajouté.

## Contexte

- [EXISTANT VÉRIFIÉ] `McpToolProfile` déclare `CORE` et `ALL` ; chaque outil du câblage porte son profil, et
  `EveryServedToolBelongsToAProfileTest` fige la liste de `core`.
- [EXISTANT VÉRIFIÉ] `MorpheusMcpServer` compose les instructions d'une partie commune et d'une partie propre au profil, sous la borne
  `MAX_INSTRUCTIONS_CHARS`.
- [EXISTANT VÉRIFIÉ] Hors de `core` se trouvent : portefeuilles ; requêtes, vues et exports ; packs de règles, activations, overrides,
  audit et évaluation ; raisonnement ; application d'une transition ; et `check_product_update` jusqu'à son retrait.
- [EXISTANT VÉRIFIÉ] Trois pages résument ces absences différemment (voir Écarts constatés).

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `mcp-tool-profile` | Le guide des clients liste exactement ce que le profil core ne sert pas | §Composants, D1, D2 |
| `mcp-tool-profile` | Les instructions du profil core nomment chaque famille absente | §Contrats, D3 |

## Composants et frontières

- **Serveur MCP** : la constante `CORE_INSTRUCTIONS` de `MorpheusMcpServer` et la Javadoc de `McpToolProfile`.
- **Gates et preuves** : `CoreProfileAbsencesAreDocumentedTest` (à écrire, paquet de test `com.morpheus.mcp`), assertion textuelle :
  elle lit une page Markdown, ce qu'ArchUnit ne fait pas.
- **Documentation** : `MCP_CLIENTS.md` est la source ; les autres pages renvoient.

## Modèle de domaine et invariants

Sans objet : aucun type ne change. Invariant tenu par le gate : liste du guide = outils de `all` moins outils de `core`.

## Traitements et interactions

Le test lit la section « Servir un catalogue d'outils plus court » du guide, en extrait les noms entre accents graves de la seule
liste des absences, et les compare au catalogue construit. Voir l'activité.

## États et transitions

Sans objet : aucun cycle de vie.

## Contrats d'interface

Le champ `instructions` de la réponse d'initialisation change de texte sous `core`. Les noms d'outils, leurs schémas et l'option
`--tools` ne changent pas. Texte cible du paragraphe de profil : « Profile: this server serves the short catalogue, core. Portfolios,
structured queries and exports, saved views, policy packs and their evaluation, reasoning and applying a transition are not in it: the
user gets them by launching it with `--tools all`. »

## Persistance et intégrité

Sans objet : aucune donnée.

## Transactions, concurrence et idempotence

Sans objet : aucune écriture.

## Sécurité et isolation

Sans objet : aucun droit ne dépend du profil ; un outil absent reste refusé par le nom.

## Gestion des erreurs et reprise

Sans objet : la réponse d'un outil hors profil ne change pas.

## Observabilité

Sans objet.

## Performance et stratégie de mesure

La borne des instructions est inchangée ; le test qui la vérifie existe.

## Compatibilité, migration et retour arrière

Aucune rupture. Retour arrière : revenir au texte précédent.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | D'où vient la liste, et qui la lit ? | Serveur MCP ; Gates et preuves ; documentation | `mcp-tool-profile` › Le guide des clients liste exactement ce que le profil core ne sert pas | `docs/developer/specifications/mcp-tool-profile.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Comment un modèle apprend-il ce qui manque ? | Serveur MCP ; CLI et câblage | `mcp-tool-profile` › Les instructions du profil core nomment chaque famille absente | `docs/developer/specifications/mcp-tool-profile.md` |
| Activité ou décision | flowchart (activité) | Quand le gate de la liste échoue-t-il ? | Gates et preuves | `mcp-tool-profile` › Le guide des clients liste exactement ce que le profil core ne sert pas | `docs/developer/specifications/mcp-tool-profile.md` |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type ne change, seul un texte change | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun état | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucune table | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune arête ne change | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucun outil ajouté ni déplacé | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### D'où vient la liste, et qui la lit ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : `mcp-tool-profile` › Le guide des clients liste exactement ce que le profil core ne sert pas

```mermaid
flowchart LR
    subgraph serveur["Serveur MCP"]
        profil["McpToolProfile"]
        texte["MorpheusMcpServer, instructions core"]
    end
    subgraph pages["Documentation"]
        guide["MCP_CLIENTS.md, liste des absences (cible)"]
        autres["CLI.md, MCP.md, arc42, ARCH-0179"]
    end
    gate["CoreProfileAbsencesAreDocumentedTest (cible)"]
    profil --> texte
    gate -.->|"all moins core"| profil
    gate -.->|"liste exacte"| guide
    autres -.->|"renvoient"| guide
```

Le catalogue reste la source ; la page en est une copie vérifiée, les autres pages n'en portent plus.

### Comment un modèle apprend-il ce qui manque ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `mcp-tool-profile` › Les instructions du profil core nomment chaque famille absente

```mermaid
sequenceDiagram
    autonumber
    actor U as Utilisateur
    participant C as Client MCP
    participant S as MorpheusMcpServer
    U->>C: configure mcp --stdio --tools core
    C->>S: initialize
    S-->>C: instructions, familles absentes et --tools all
    U->>C: demande une requête structurée
    alt le modèle suit les instructions
        C-->>U: absent de ce profil, relancer avec --tools all
    else le modèle devine un nom
        C->>S: tools/call execute_query
        S-->>C: outil inconnu, nommé
    end
```

La première branche est ce que le texte permet ; la seconde est le comportement existant, inchangé.

### Quand le gate de la liste échoue-t-il ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `mcp-tool-profile` › Le guide des clients liste exactement ce que le profil core ne sert pas

```mermaid
flowchart TD
    debut(["Lire le guide"]) --> section{"Liste trouvée et non vide ?"}
    section -->|"non"| e1["Échec : liste introuvable"]
    section -->|"oui"| double{"Nom répété ?"}
    double -->|"oui"| e2["Échec : nom en double"]
    double -->|"non"| manque{"Outil hors core absent de la liste ?"}
    manque -->|"oui"| e3["Échec : outil oublié, nommé"]
    manque -->|"non"| trop{"Nom listé servi par core ou inconnu ?"}
    trop -->|"oui"| e4["Échec : nom en trop"]
    trop -->|"non"| fin(["Conforme"])
```

Chaque échec nomme l'outil : le contributeur corrige la page sans chercher.

## Décisions

### D1 : une seule liste, dans le guide des clients

- Nature : [PROPOSITION]
- Exigences servies : Le guide des clients liste exactement ce que le profil core ne sert pas
- Choix : la liste vit où l'utilisateur choisit le profil ; les autres pages renvoient.
- Alternatives écartées : corriger chaque résumé (ils divergeraient encore) ; générer la page (aucun générateur de documentation dans
  le dépôt).
- Compromis : un renvoi à suivre depuis `CLI.md`.
- ADR : aucun.

### D2 : tenir la liste par égalité d'ensembles

- Nature : [PROPOSITION]
- Exigences servies : Le guide des clients liste exactement ce que le profil core ne sert pas
- Choix : égalité dans les deux sens, avec refus de l'ensemble vide.
- Alternatives écartées : vérifier la seule présence de quelques noms.
- Compromis : ajouter un outil hors `core` demande une ligne de documentation.
- ADR : aucun.

### D3 : des familles dans les instructions, pas des noms

- Nature : [PROPOSITION]
- Exigences servies : Les instructions du profil core nomment chaque famille absente
- Choix : nommer les familles en clair.
- Alternatives écartées : citer les outils, ce qu'interdit l'exigence existante sur les outils nommés et ce que la borne ne
  permet pas.
- Compromis : le modèle ne connaît pas le nom exact de l'outil absent.
- ADR : aucun.

## Écarts constatés

| Source | Dit | Fait constaté | Traitement |
|---|---|---|---|
| `docs/user/CLI.md` | `core` retire l'administration des portefeuilles, vues et packs | lecture, requêtes, exports et évaluation manquent aussi | tâche 3.1 |
| `docs/architecture/arc42/06-vue-execution.md` | même résumé | même écart | tâche 3.2 |
| ARCH-0179, contexte | même résumé | même écart ; la décision reste vraie | tâche 3.2, clarification sans changer la décision |
| Javadoc de `McpToolProfile` | `ALL` ajoute l'administration | même écart | tâche 2.2 |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Le guide des clients liste exactement ce que le profil core ne sert pas | La liste correspond au catalogue | `CoreProfileAbsencesAreDocumentedTest` | à écrire |
| Le guide des clients liste exactement ce que le profil core ne sert pas | Un outil ajouté hors de core sans mise à jour du guide | même test, liste plantée | à écrire |
| Le guide des clients liste exactement ce que le profil core ne sert pas | Un outil entré dans core reste dans la liste | même test, liste plantée | à écrire |
| Le guide des clients liste exactement ce que le profil core ne sert pas | La liste est introuvable | même test, page plantée | à écrire |
| Les instructions du profil core nomment chaque famille absente | Un modèle lit les absences du profil réduit | `MorpheusMcpServerToolProfileTest`, cas à ajouter | à écrire |
| Les instructions du profil core nomment chaque famille absente | Aucun outil absent n'est nommé | `ServedCatalogueDescribesItselfTest` | existant |
| Les instructions du profil core nomment chaque famille absente | Les instructions restent dans leur borne | `ServedCatalogueDescribesItselfTest` | existant, à relire |
| Les instructions du profil core nomment chaque famille absente | Le profil complet n'annonce aucune absence | `MorpheusMcpServerToolProfileTest` | à compléter |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/mcp-tool-profile.md` : deux exigences, matrice, composition, trois vues.
- `docs/user/MCP_CLIENTS.md`, `docs/user/CLI.md`, `docs/developer/MCP.md`, `docs/architecture/arc42/06-vue-execution.md`, ARCH-0179.

## Questions ouvertes

Aucune.
