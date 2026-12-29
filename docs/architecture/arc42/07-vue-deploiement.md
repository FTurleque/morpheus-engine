# §7 — Vue de déploiement

> **Sources actives** : `distribution/`, `docs/user/INSTALLATION.md`,
> `docs/developer/BUILD_AND_TEST.md`, `.github/workflows/ci.yml`, ADR-0185,
> ADR-0094 et `docs/project/validation/`.

---

## 7.1 Environnements

| Environnement | Description | Baseline |
|---------------|-------------|----------|
| Développement | Poste Windows ou Linux | JDK 21 + Maven Wrapper |
| Qualification publique | GitHub Actions exact-head | Ubuntu + Windows, Java 21 Temurin |
| Distribution Windows | Archive portable + installateur per-user | Runtime Java embarqué |
| Distribution Linux | Archive portable | Runtime Java embarqué |
| Serveur d'équipe opt-in | Exécution du mode remote | HTTPS, Bearer auth, RBAC, concurrence bornée |

Docker n'est requis ni pour l'exécution locale, ni pour le serveur MCP, ni pour la
distribution.

---

## 7.2 Déploiement local

```mermaid
flowchart TB
  subgraph HOST[Poste utilisateur Windows / Linux]
    subgraph APP[MORPHEUS + runtime Java embarqué]
      CLI[CLI]
      MCP[MCP STDIO]
      API[HTTP local /api/v1]
      CORE[Application + Domain]
      SQLITE[SQLite adapters]
      PROVIDERS[OpenSpec / Structured Markdown / plugins]
    end

    DB[(État SQLite local)]
    WS[Workspace projet]
    CLIENT[Client MCP]

    CLI --> CORE
    MCP --> CORE
    API --> CORE
    PROVIDERS --> CORE
    SQLITE --> CORE
    SQLITE --> DB
    PROVIDERS --> WS
    CLIENT --> MCP
  end
```

Les workspaces peuvent contenir des sources **OpenSpec**, Structured Markdown
ou d'autres formats pris en charge par un provider. OpenSpec ne désigne pas
OpenAPI.

---

## 7.3 État persistant

Le programme et l'état utilisateur sont séparés : une mise à niveau de
l'application ne doit pas réinitialiser implicitement la connaissance locale.

Sur Windows, la distribution per-user utilise notamment :

```text
%LOCALAPPDATA%\Programs\MORPHEUS   # programme
%LOCALAPPDATA%\MORPHEUS\data       # données
%LOCALAPPDATA%\MORPHEUS\config     # configuration
%LOCALAPPDATA%\MORPHEUS\backups    # sauvegardes
%LOCALAPPDATA%\MORPHEUS\logs       # journaux
```

L'installeur refuse une racine persistante placée sous le répertoire du programme, et la mise à jour refuse de remplacer un
répertoire qui porte un état
([`installer-program-data-separation`](../../developer/specifications/installer-program-data-separation.md)). Il retient les
racines choisies d'une version à l'autre et les donne au terminal par deux variables de l'utilisateur
([`installer-chosen-roots`](../../developer/specifications/installer-chosen-roots.md)).

Sous Linux, l'état suit les conventions XDG définies par la distribution.

---

## 7.4 Mode serveur d'équipe

```mermaid
flowchart LR
  USER[Client autorisé]
  subgraph PROC[Processus MORPHEUS en mode remote]
    FACADE[Façade HTTPS<br/>TLS, Bearer, RBAC, bornes]
    LOCAL[Serveur HTTP interne<br/>loopback]
    APP[Services de l'application]
  end
  IDS[(Fichier d'identités)]
  JOURNAL[(Journal d'accès)]
  DB[(SQLite)]

  USER -->|HTTPS| FACADE
  FACADE -->|HTTP loopback| LOCAL
  LOCAL --> APP
  APP --> DB
  FACADE --> IDS
  FACADE --> JOURNAL
```

Le mode remote est explicitement activé. La façade authentifie le client, vérifie son rôle et borne la concurrence, puis
relaie la requête au serveur HTTP local, qui n'écoute que sur la boucle locale du même processus. Elle consigne les accès
autorisés et les refus de rôle dans un journal borné
([`remote-access-journal`](../../developer/specifications/remote-access-journal.md)). MINOS et NEXUS y restent
optionnels.

---

## 7.5 Clients MCP

Le serveur MCP est lancé nativement en STDIO. Les intégrations clients
restent **opt-in** : MORPHEUS peut préparer ou modifier une entrée qu'il
possède, mais ne doit pas écraser une configuration `morpheus` étrangère.

Clients pris en charge :

- GitHub Copilot dans JetBrains ;
- GitHub Copilot CLI ;
- Claude Code ;
- Claude Desktop ;
- OpenAI Codex.

---

## 7.6 Distribution et release

Une release est un tag `v*` posé sur `main`. Les versions publiées et leurs changements sont dans les
[notes de version](../../user/release-notes/) ; la preuve de chaque release (artefacts, sommes de contrôle, attestations) est dans les
[validations](../../project/validation/README.md). Les binaires Windows ne sont pas signés : c'est le risque RT-14
([§11](11-risques-dette.md)).

### Mise à jour sous Windows

Un client IA garde ouvert le serveur MCP qu'il a lancé, et Windows refuse de remplacer un programme ouvert. L'installeur
nomme donc les programmes lancés depuis l'installation et propose trois choix : réessayer, les fermer, ou annuler. Il ne
ferme rien sans ce choix, et jamais en mode silencieux. La mise à jour aboutit entière ou laisse la version précédente
([`installer-held-program-recovery`](../../developer/specifications/installer-held-program-recovery.md)). La désinstallation
ne retire que les entrées du programme : tout autre fichier reste en place.

---

## 7.7 Contraintes de déploiement

- La distribution embarque son runtime Java.
- Le programme et les données sont séparés : une mise à jour ne vide pas la base de connaissances.
- Le serveur MCP local n'ouvre aucun port réseau.
- Le mode remote ne démarre que sur demande explicite.
- Une configuration MCP qui n'appartient pas à MORPHEUS n'est jamais écrasée.
- Un tag de release ne change plus une fois publié.
