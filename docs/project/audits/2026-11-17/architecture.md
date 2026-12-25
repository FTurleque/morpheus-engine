# Audit MORPHEUS du 17 novembre 2026 — architecture observée

> **État au 19 décembre 2026.** Le dessin ci-dessous est celui du 17 novembre. Depuis : `morpheus-mcp` ne dépend plus du SDK des
> plugins (l'outil mort est retiré, AUD-ARC-27) ; `COMPOSITION_ROOTS` ne compte plus que 4 racines, `MorpheusProjectSyncApiService`
> en est sorti avec la publication par le provider d'inscription (AUD-ARC-25) ; la vue en blocs arc42 égale les arêtes compile des
> POM (AUD-ARC-24) ; le cycle `adapter` ↔ `runtime` de `store-sqlite` est borné par une liste de 13 arêtes (AUD-ARC-28).
> Voir [`reverification-2026-12-19.md`](reverification-2026-12-19.md). Inchangé au 24 décembre (`3d805c9f`) : les PR #694 à #715
> ne changent aucune dépendance entre modules ; les ADR qui décrivent ce découpage sont tous acceptés, et
> `AdrSourceCitationTest` garde leurs citations justes.

Découpage **réellement observé** à `a04f32bd`, reconstruit à la main depuis les `<dependency>` de scope compile des POM
et les `import` en tête de fichier — pas celui qu'annonce la documentation. Comptes produits par script (classes et lignes
sous `src/main/java`, imports inter-modules) ; le nombre d'imports est un minorant (noms qualifiés écrits dans le code et
constantes inlinées non comptés).

## Ce qui tient

L'intention hexagonale tient au niveau des modules, et elle est exécutable :

- le graphe des modules est acyclique ; `domain` et `application` n'importent aucun adaptateur ;
- les 44 arêtes compile entre modules MORPHEUS qui ne partent pas de `morpheus-coverage-report` sont toutes portées par au
  moins un import, et aucun import inter-module n'existe sans arête POM ;
- les racines de composition d'ADR-0162 égalent exactement les classes observées : `ApiRuntime`,
  `MorpheusRemoteHttpServer`, `MorpheusRemoteHttpServerBootstrap` (api → store-sqlite), `MorpheusProjectSyncApiService`
  (api → provider-openspec), `MorpheusMcpRuntime` (mcp → store-sqlite) ;
- `morpheus-mcp-transport` ne dépend d'aucun module MORPHEUS ;
- hors de `store-sqlite`, les seuls cycles de paquets sont ceux que les règles nomment : deux dans le domaine,
  `query.dsl` ↔ `query.saved` dans l'application (AUD-ARC-32).

## Ce qui ne tient pas, et que le dessin montre

- **Le SDK des plugins est atteint par les trois transports** (`api`, `mcp`, `cli`) sans figurer parmi les adaptateurs
  concrets d'ADR-0162 ni être sujet d'une règle côté `mcp` (AUD-ARC-29). L'arête `mcp` → SDK n'est portée que par un outil
  mort en production (AUD-ARC-27) ; l'arête `cli` → SDK contredit la section Decision d'ADR-0129 (AUD-ARC-26) ; et le SDK
  mêle SPI des auteurs de plugins et code de l'hôte dans un seul paquet public (AUD-ARC-30).
- **`cli` et `api` choisissent OpenSpec en dur** pour la publication (cinq classes), et un projet ne porte aucun
  `ProviderId` (AUD-ARC-25). La neutralité provider est prouvée au port, pas dans les transports.
- **`store-sqlite` forme un cycle `adapter` ↔ `runtime`** qu'aucune règle anti-cycle ne couvre (AUD-ARC-28).
- **La vue en blocs arc42** dessine trois arêtes provider → SDK qu'un test interdit, et omet treize arêtes compile entre
  adaptateurs, dont les exceptions d'ADR-0162 (AUD-ARC-24).

## Diagramme

Les flèches vont **du module qui dépend vers le module dont il dépend**. Les modules d'outillage de test
(`store-memory`, `provider-synthetic`, `provider-testkit`, `provider-reference`, `architecture-tests`,
`coverage-report`) sont regroupés et leurs arêtes omises. Les arêtes en pointillé sont les exceptions et les écarts.

```mermaid
flowchart TB
  subgraph E["Adaptateurs entrants"]
    API["morpheus-api<br/>89 classes · 10 253 l.<br/>80 capacités HTTP au manifeste"]
    MCP["morpheus-mcp<br/>26 classes · 3 530 l.<br/>61 capacités MCP"]
  end
  CLI["morpheus-cli — câblage du processus<br/>42 classes · 6 269 l. · 81 capacités CLI<br/>dépend en compile de 11 modules"]
  subgraph N["Noyau"]
    APP["morpheus-application<br/>359 classes · 25 933 l. · 36 paquets"]
    DOM["morpheus-domain<br/>90 types · 3 102 l."]
  end
  subgraph S["Adaptateurs sortants"]
    OS["provider-openspec<br/>11 classes · 2 675 l."]
    MD["provider-markdown<br/>3 classes · 709 l."]
    SQL["store-sqlite<br/>27 classes · 8 374 l. · schéma 24"]
    INT["integration-minos / nexus<br/>14 classes · 1 056 l."]
  end
  SDK["provider-sdk<br/>20 classes · 2 171 l. · SPI + hôte"]
  TR["mcp-transport<br/>13 classes · 1 854 l."]
  OUT["Outillage de test<br/>store-memory · provider-synthetic · testkit · reference"]

  APP --> DOM
  API --> APP
  MCP --> APP
  CLI --> APP
  OS --> APP
  MD --> APP
  SQL --> APP
  INT --> APP
  SDK --> APP
  INT --> TR
  MCP --> TR
  CLI --> API
  CLI --> MCP
  CLI --> INT
  CLI --> OS
  CLI --> MD
  CLI --> SQL
  API -. "ADR-0162 · 3 racines" .-> SQL
  API -. "ADR-0162 · 1 racine" .-> OS
  MCP -. "ADR-0162 · 1 racine" .-> SQL
  CLI -. "AUD-ARC-26 : contredit ADR-0129" .-> SDK
  MCP -. "AUD-ARC-27 : outil mort" .-> SDK
  API -. "AUD-ARC-29 : hors règle" .-> SDK
```

Ce que le dessin ne peut pas montrer, et qui est le vrai sujet de la plupart des constats : **un défaut interne à un
module** ne se voit pas sur un graphe de modules. Les quatre Élevées de la campagne vivent à l'intérieur d'une boîte —
le bootstrap du serveur remote, les motifs d'un lecteur OpenSpec, la frontière de l'API locale, la fin d'exigence du
lecteur de deltas — et aucune arête ne les trahit.
