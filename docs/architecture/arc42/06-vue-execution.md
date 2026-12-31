# §6 — Vue d'exécution (scénarios runtime)

> Cette section décrit les interactions architecturales stables. Les noms de
> commandes, endpoints, classes et tools détaillés restent autoritatifs dans les
> contrats et le code ; ils ne sont pas dupliqués ici lorsqu'ils sont volatils.

---

## 6.1 Synchronisation d'un projet

```mermaid
sequenceDiagram
  autonumber
  actor U as Utilisateur
  participant S as CLI / MCP / HTTP
  participant A as Application (un seul cas d'usage)
  participant P as Provider
  participant W as Workspace
  participant K as Snapshot services
  participant DB as Store

  U->>S: demande de synchronisation
  S->>A: use case sync
  A->>W: scan des sources
  A->>DB: tentative enregistrée
  A->>P: lecture via contrat provider
  P->>W: lecture bornée des sources
  W-->>P: contenu source
  P-->>A: contenu normalisé + diagnostics
  A->>K: construire / valider le candidat
  K->>DB: persister le candidat
  K->>DB: activation atomique si valide
  DB-->>K: snapshot actif
  K-->>A: résultat de sync
  A->>DB: clôture de la tentative
  A-->>S: reçu
  S-->>U: succès / diagnostics
```

La séquence est écrite une fois, dans l'application : une surface choisit le déclencheur et met en forme le reçu. Un scan
incomplet ou une lecture refusée clôt la tentative en échec sur toute surface ; sans source changée et sans demande
forcée, rien n'est publié et le reçu décrit le snapshot actif. La CLI force par `--force`, MCP ne peut pas forcer, et HTTP
force toujours, donc publie toujours
([`project-synchronization`](../../developer/specifications/project-synchronization.md)).

La même séquence publie le contenu réuni de plusieurs providers, par `composition sync` seulement : le scan couvre leurs sources à tous,
chacun est lu, et l'état de composition est persisté avec le candidat, avant l'activation. Une demande ordinaire est refusée quand un
autre provider que celui du projet a contribué au snapshot actif ; seule la CLI le remplace, par `sync --replace-composition`
([`composed-snapshot-publication`](../../developer/specifications/composed-snapshot-publication.md)).

Garanties :

- Une source lue ne devient un fait publié qu'après validation.
- Un candidat qui échoue n'est jamais visible, même en partie : le snapshot actif reste en place.
- Une donnée PROPOSED n'apparaît jamais dans une lecture CURRENT.
- L'activation d'un snapshot est atomique.

---

## 6.2 Défaillance d'une intégration externe

```mermaid
sequenceDiagram
  autonumber
  actor C as Client
  participant S as Surface MORPHEUS
  participant A as Application
  participant I as Adaptateur MINOS/NEXUS
  participant E as Moteur externe
  participant L as Faits locaux

  C->>S: requête nécessitant un enrichissement optionnel
  S->>A: use case
  A->>I: demande d'enrichissement
  I->>E: MCP STDIO
  E--xI: indisponible / timeout / réponse invalide
  I-->>A: échec explicite de l'adaptateur
  A->>L: lire les faits MORPHEUS disponibles
  L-->>A: faits + provenance
  A-->>S: résultat local + warning explicite
  S-->>C: réponse structurée
```

Garanties :

- La panne d'une intégration ne fait perdre aucun fait local.
- Un enrichissement externe n'est jamais enregistré comme un fait publié.
- MORPHEUS démarre sans MINOS ni NEXUS.

---

## 6.3 Démarrage MCP natif

Le serveur MCP est lancé en STDIO :

```text
morpheus mcp --stdio
```

```mermaid
sequenceDiagram
  autonumber
  participant Client as Client MCP
  participant Launcher as MORPHEUS launcher
  participant Runtime as MCP runtime
  participant App as Application services

  Client->>Launcher: spawn morpheus mcp --stdio
  Launcher->>Runtime: initialiser le serveur STDIO
  Runtime->>App: câbler les use cases exposés
  Runtime-->>Client: handshake MCP

  loop appels tools
    Client->>Runtime: requête MCP
    Runtime->>App: exécuter le use case
    App-->>Runtime: résultat structuré
    Runtime-->>Client: réponse MCP
  end

  Client->>Launcher: fermeture STDIO / arrêt processus
  Launcher->>Runtime: shutdown
```

Ce qu'un assistant fait seul par ce serveur, et ce qui lui est refusé :

```mermaid
flowchart LR
    agent["Assistant de code"]
    humain["Utilisateur"]
    subgraph morpheus["MORPHEUS"]
        lister(["Lister les projets"])
        rafraichir(["Synchroniser un projet"])
        lire(["Lire exigences et changements"])
        juger(["Lire le rapport qualité"])
        analyser(["Analyser l'impact d'un changement"])
        enregistrer(["Enregistrer un workspace"])
    end
    agent -->|"MCP, lecture"| lister
    agent -->|"MCP, écriture"| rafraichir
    agent -->|"MCP, lecture"| lire
    agent -->|"MCP, lecture"| juger
    agent -->|"MCP, lecture"| analyser
    humain -->|"CLI ou HTTP"| enregistrer
    agent -.-x|"refusé"| enregistrer
    lire -.->|"include"| lister
    juger -.->|"include"| lister
    analyser -.->|"include"| lister
```

Quel répertoire du poste est lu reste le choix d'une personne : aucun outil n'enregistre un projet, et `sync_project` ne
prend pas de chemin ([`mcp-project-bootstrap`](../../developer/specifications/mcp-project-bootstrap.md)). Analyser un
changement relit le workspace sans rien écrire
([`mcp-quality-and-analysis`](../../developer/specifications/mcp-quality-and-analysis.md)).

Au lancement, `--tools` choisit le profil d'outils servi. `all`, la valeur par défaut, sert tous les outils. `core` sert
ceux qui lisent et synchronisent un projet ; le
[guide des clients](../../user/MCP_CLIENTS.md#outils-absents-de-core) liste ceux qu'il ne sert pas. Un outil hors du
profil servi n'est pas appelable. Un profil réduit ce qui est proposé au modèle ; ce n'est pas un
contrôle d'accès, et un outil qui écrit vérifie sa propre autorisation dans tous les profils
([`mcp-tool-profile`](../../developer/specifications/mcp-tool-profile.md)).

La version **2.2.1** mentionnée dans le build est la version du **SDK Java MCP**,
pas un numéro de version du protocole à afficher comme contrat produit.

---

## 6.4 Évaluation de gouvernance en lecture

```mermaid
sequenceDiagram
  autonumber
  actor U as Utilisateur
  participant S as CLI / MCP / HTTP
  participant G as Policy service
  participant Q as Query services
  participant DB as Store

  U->>S: demande d'évaluation / dry-run
  S->>G: évaluer une policy
  G->>Q: lire les faits du snapshot ciblé
  Q->>DB: lecture
  DB-->>Q: faits versionnés
  Q-->>G: faits + provenance
  G->>G: évaluer règles et overrides
  G-->>S: findings / décisions / explications
  S-->>U: résultat
```

Garanties :

- Une évaluation ou un dry-run ne modifie rien.
- Une recommandation de policy n'est pas un fait du domaine.
- Un avertissement ne bloque que si la policy le dit.

---

## 6.5 Mutation lifecycle contrôlée

```mermaid
sequenceDiagram
  autonumber
  actor U as Utilisateur autorisé
  participant S as Surface d'écriture
  participant A as Lifecycle service
  participant DB as Mutation store

  U->>S: demande de transition + révision attendue
  S->>A: validation de capacité / confirmation
  A->>A: évaluer la transition
  alt transition autorisée
    A->>DB: mutation CAS + idempotency + audit
    DB-->>A: nouvel état / nouvelle révision
    A-->>S: mutation appliquée
  else bloquée / inconnue / entrée requise
    A-->>S: décision explicite sans mutation
  end
  S-->>U: résultat
```

Garanties :

- Évaluer une transition ne l'applique pas, même quand la réponse est `ALLOWED`.
- Une révision périmée est refusée ; elle n'écrase jamais l'état courant.
- Rejouer la même demande n'applique pas la mutation deux fois.

---

## 6.6 Scénarios détaillés par capacité

Les séquences et diagrammes d'états propres à une capacité spécifiée (par exemple l'authentification, l'autorisation
et le journal d'accès de la façade distante) sont maintenus avec leur traçabilité dans
[`docs/developer/specifications/`](../../developer/specifications/README.md), à côté de la spec OpenSpec qu'ils
illustrent. Cette section garde les scénarios transverses.
