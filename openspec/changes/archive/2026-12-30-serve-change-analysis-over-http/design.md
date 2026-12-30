# Conception : servir l'analyse d'un changement en HTTP

**Profil :** complet — une route publique est ajoutée, en local et à distance.

## Contexte

- [EXISTANT VÉRIFIÉ] `WorkspaceChangeAnalysis#analyze` lit le workspace par le provider remis, compare au snapshot `ACTIVE` et résout les
  identités par `ReadOnlyEntityIdentityResolver`. Il rend un résultat vide sans snapshot `ACTIVE`, sans lire le workspace, et lève
  `UnknownChangeException` pour un changement absent ou archivé.
- [EXISTANT VÉRIFIÉ] Une identité que la base ne connaît pas est tirée pour la durée de l'appel. Un changement jamais synchronisé n'a donc aucune
  identité qu'un appelant puisse nommer : il s'analyse après une synchronisation, sur les trois surfaces.
- [EXISTANT VÉRIFIÉ] `UnknownChangeException` étend `ProjectEntityNotFoundException` : la règle commune de l'adaptateur en fait un `404`, sans
  traduction dans le service.
- [EXISTANT VÉRIFIÉ] `PublishableProviderCatalog#providerOf` rend le provider enregistré. `ApiProjectWorkspace#of` vérifie les racines
  autorisées et le répertoire ; c'est la seule classe d'`api` qui a le droit de le demander.
- [EXISTANT VÉRIFIÉ] `MorpheusRemoteRoutePolicy` doit couvrir exactement `MorpheusHttpRouteTable`. `MorpheusRemoteHttpServer#usesPrivilegedConcurrency`
  compte toute requête de rôle WRITE, quelle que soit sa méthode.
- [EXISTANT VÉRIFIÉ] `MorpheusRemoteProxyTransport` donne 60 s au rôle READ et 300 s aux rôles WRITE et ADMIN.
- [DÉCISION] mainteneur, 2026-12-27 : servir l'analyse en HTTP.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `http-change-analysis` | L'analyse d'un changement est servie en HTTP avec la même réponse que la CLI et MCP | §Composants, §Contrats, D1 |
| `http-change-analysis` | La route d'analyse ne publie rien et ne divulgue aucun emplacement | §Sécurité, D3 |
| `http-change-analysis` | L'analyse distante demande le rôle WRITE et reste dans les bornes du mandataire | §Sécurité, §Performance, D2 |
| `http-change-analysis` | Un refus d'analyse a un statut HTTP nommé, distinct d'une analyse vide | §Gestion des erreurs, D4 |

## Composants et frontières

- **API HTTP** : `MorpheusChangeAnalysisApiService` (à créer, `com.morpheus.api`), construit avec le catalogue de providers et les racines
  autorisées, comme le service de synchronisation. `MorpheusChangesHttpRoutes` gagne la sous-ressource `analysis`.
- **Socle applicatif** : la résolution du workspace enregistré est celle de `RegisteredWorkspace`, demandée par `ApiProjectWorkspace`, qui lui remet la
  politique `AllowedWorkspaceRoots`. Rien n'est recopié.
- **Requêtes et analyse** : `WorkspaceChangeAnalysis` et `CompactChangeAnalysisViewService`, inchangés.
- Le runtime vient d'`ApiRuntime` : aucune racine de composition nouvelle (ADR-0162). La liste des appelants de
  `WorkspaceChangeAnalysis`, dans `QualityAndAnalysisHaveOneAssemblerArchitectureTest`, reçoit le service.

## Modèle de domaine et invariants

Sans objet : aucun type du domaine ne change.

## Traitements et interactions

1. Lire et valider les deux identités et `depth` ; refuser tout autre paramètre.
2. Trouver le projet, son provider enregistré, son snapshot `ACTIVE`, puis son workspace autorisé. Cet ordre est celui de la CLI et de MCP.
3. Analyser, puis rendre la vue compacte dans l'enveloppe commune.

Le travail tourne sur `DatabaseCallWorkers`, comme toute route qui touche la base : une analyse occupe un exécutant pendant la lecture du
workspace, comme une synchronisation.

## États et transitions

Sans objet.

## Contrats d'interface

| Élément | Valeur |
|---|---|
| Route | `GET /api/v1/projects/{projectId}/changes/{changeId}/analysis` |
| Paramètre | `depth`, entier, défaut `MorpheusApiService.DEFAULT_DEPTH`, de 1 à `MorpheusApiService.MAX_DEPTH` |
| Succès | `200`, vue compacte d'`analyze_change` (version de schéma comprise) dans `data` |
| Refus | voir Gestion des erreurs |
| Manifeste | `change.analysis`, intention `READ`, colonne `http` renseignée, note sur le rôle distant |
| OpenAPI | `morpheus-v1.yaml` : opération `analyzeChange`, schéma de réponse fermé, `400`, `401`, `404`, `409`, `429` ; `morpheus-v1-remote-m26.yaml` : `401`, `403`, `429`, `502`, `503`, `504` de la façade |

## Persistance et intégrité

Aucune table ni colonne. Aucune transaction d'écriture n'est ouverte.

## Transactions, concurrence et idempotence

Lecture répétable tant que ni le workspace ni le snapshot ne changent. Une synchronisation simultanée peut publier un autre snapshot : la réponse
nomme celui qui a servi. Un fichier modifié pendant la lecture produit une analyse de ce qui a été lu, comme en CLI.

## Sécurité et isolation

- **Autorité** : aucune entrée ne désigne un chemin. Le workspace vient du projet enregistré ; l'enregistrement distant est déjà soumis aux racines
  autorisées, et la vérification est refaite ici, liens résolus, car un projet peut avoir été enregistré localement.
- **Rôle** : WRITE, voir D2.
- **Divulgation** : les messages passent par le filtre de frontière de l'adaptateur (`http-failure-disclosure`) ; les sources sont relatives.
- **Contenu** : l'analyse montre des titres et des clés d'un changement non publié. C'est l'autre raison du rôle WRITE.

## Gestion des erreurs et reprise

| Situation | Statut | Texte |
|---|---|---|
| identité ou `depth` invalide, paramètre inconnu | `400` | l'entrée fautive |
| capability absente ou rôle insuffisant | `401`, `403` | texte commun |
| projet inconnu | `404` | l'identifiant |
| changement inconnu ou archivé | `404` | l'identifiant |
| aucun snapshot `ACTIVE` | `409` | le projet |
| provider non embarqué | `409` | les noms de providers |
| workspace disparu | `409` | le projet, sans le répertoire |
| lecture incomplète | `409` | catégories et fichiers relatifs |
| workspace hors des racines autorisées | celui de `sync` pour ce refus | sans chemin |
| exigence écrite sous deux sections | `409` | le changement, l'exigence et ses deltas |
| serveur occupé, plafond privilégié, plafond de la façade | `429` | codes existants ; seul le plafond privilégié épargne les lectures, tant qu'un exécutant de base est libre |
| échéance du mandataire, réponse ou créneau de réponse | celui du rôle WRITE | codes existants |
| réponse au-delà de la borne du mandataire | `502` | code existant, réponse refusée entière |
| journal d'accès indisponible | `503` | `ACCESS_JOURNAL_UNAVAILABLE` |

Un refus se répète sans risque : rien n'a été écrit.

## Observabilité

Le journal d'accès distant classe une requête de rôle WRITE parmi celles qui changent quelque chose. L'analyse y laisse donc les mêmes traces qu'une
écriture : c'est un excès de trace, pas un manque.

## Performance et stratégie de mesure

Coût attendu : celui de la lecture d'un workspace, sans l'écriture. La synchronisation de ce dépôt a été relevée à environ 7 s à chaud le
2026-12-26. À mesurer sur la route : durée à chaud et taille de réponse, sur ce dépôt et sur un workspace OpenSpec généré au profil M19, à comparer à l'échéance de
300 s et à la borne de réponse du mandataire. Aucun budget nouveau n'est fixé.

## Compatibilité, migration et retour arrière

Ajout seul. Un client qui validait le manifeste voit une sentinelle devenir une route. Retour arrière : retirer la route.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Que réutilise la route, et qu'ajoute-t-elle ? | API HTTP locale et distante ; Requêtes et analyse ; Socle applicatif | `http-change-analysis` › L'analyse d'un changement est servie en HTTP avec la même réponse que la CLI et MCP, La route d'analyse ne publie rien et ne divulgue aucun emplacement | `docs/developer/specifications/http-change-analysis.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Que traverse une analyse demandée à distance ? | API HTTP locale et distante ; Requêtes et analyse ; Providers et plugins | `http-change-analysis` › La route d'analyse ne publie rien et ne divulgue aucun emplacement, L'analyse distante demande le rôle WRITE et reste dans les bornes du mandataire | `docs/developer/specifications/http-change-analysis.md` |
| Activité ou décision | flowchart (activité) | Quel statut pour quel refus ? | API HTTP locale et distante | `http-change-analysis` › Un refus d'analyse a un statut HTTP nommé, distinct d'une analyse vide | `docs/developer/specifications/http-change-analysis.md` |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type du domaine, port ni record public ne change | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun état persisté | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucune table, aucune écriture | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : `morpheus-api` dépend déjà de l'application ; aucune arête nouvelle | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Qui peut demander une analyse, et par où ? | API HTTP locale et distante ; CLI et câblage ; Serveur MCP | `http-change-analysis` › L'analyse distante demande le rôle WRITE et reste dans les bornes du mandataire | `docs/developer/specifications/http-change-analysis.md` |
| Déploiement | flowchart (déploiement) | Non applicable : la façade distante et le serveur local ne changent pas de disposition | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Que réutilise la route, et qu'ajoute-t-elle ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : `http-change-analysis` › L'analyse d'un changement est servie en HTTP avec la même réponse que la CLI et MCP, La route d'analyse ne publie rien et ne divulgue aucun emplacement

```mermaid
flowchart LR
    subgraph http["API HTTP locale et distante"]
        facade["MorpheusRemoteHttpServer"]
        routes["MorpheusChangesHttpRoutes"]
        service["MorpheusChangeAnalysisApiService (cible)"]
        workspace["ApiProjectWorkspace"]
        racines["AllowedWorkspaceRoots"]
    end
    subgraph socle["Socle applicatif"]
        resolution["RegisteredWorkspace"]
        catalogue["PublishableProviderCatalog"]
    end
    subgraph analyse["Requêtes et analyse"]
        assembleur["WorkspaceChangeAnalysis"]
        vue["CompactChangeAnalysisViewService"]
    end
    autres["CLI et MCP"]
    facade -->|"rôle WRITE"| routes
    routes -.-> service
    service -.-> workspace
    workspace --> resolution
    workspace --> racines
    service -.-> catalogue
    service -.-> assembleur
    service -.-> vue
    autres --> assembleur
    autres --> vue
```

La route n'ajoute qu'un service d'adaptateur ; l'analyse et sa forme publique ne se dédoublent pas.

### Que traverse une analyse demandée à distance ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `http-change-analysis` › La route d'analyse ne publie rien et ne divulgue aucun emplacement, L'analyse distante demande le rôle WRITE et reste dans les bornes du mandataire

```mermaid
sequenceDiagram
    autonumber
    actor C as Client distant
    participant F as MorpheusRemoteHttpServer
    participant L as MorpheusHttpServer
    participant S as MorpheusChangeAnalysisApiService
    participant W as WorkspaceChangeAnalysis
    participant P as Provider enregistré
    C->>F: GET …/changes/ID/analysis
    alt rôle READ
        F-->>C: 403
    else ligne d'accès non écrite
        F-->>C: 503
    else plafond privilégié atteint
        F-->>C: 429
    else rôle WRITE ou ADMIN
        F->>L: requête relayée, échéance de 300 s
        L->>S: identités et profondeur validées
        S->>S: provider, snapshot ACTIVE, répertoire autorisé
        S->>W: analyze(projet, provider, workspace, changement, profondeur)
        W->>P: lecture du workspace, identités en lecture seule
        P-->>W: contenu normalisé
        W-->>S: analyse, rien d'écrit
        S-->>L: vue compacte
        L-->>F: 200
        F-->>C: 200
    end
```

Tous les refus d'autorité précèdent la première lecture du workspace.

### Quel statut pour quel refus ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `http-change-analysis` › Un refus d'analyse a un statut HTTP nommé, distinct d'une analyse vide

```mermaid
flowchart TD
    debut(["Demande autorisée"]) --> forme{"Identités et depth valides ?"}
    forme -->|"non"| e400["400"]
    forme -->|"oui"| projet{"Projet connu ?"}
    projet -->|"non"| e404a["404, projet"]
    projet -->|"oui"| provider{"Provider embarqué ?"}
    provider -->|"non"| e409a["409, provider"]
    provider -->|"oui"| actif{"Snapshot ACTIVE ?"}
    actif -->|"non"| e409c["409, jamais synchronisé"]
    actif -->|"oui"| lieu{"Workspace autorisé et présent ?"}
    lieu -->|"hors racines"| eRacine["Refus de sync, sans chemin"]
    lieu -->|"disparu"| e409b["409, workspace"]
    lieu -->|"oui"| lecture{"Lecture complète ?"}
    lecture -->|"non"| e409d["409, catégories non lues"]
    lecture -->|"oui"| change{"Changement en cours connu ?"}
    change -->|"non"| e404b["404, changement"]
    change -->|"oui"| delta{"Un seul delta par exigence ?"}
    delta -->|"non"| e409e["409, exigence sous deux sections"]
    delta -->|"oui"| ok(["200, analyse"])
```

Une analyse n'est rendue qu'au bout du chemin : aucune branche ne rend un contenu partiel.

### Qui peut demander une analyse, et par où ?

Type : flowchart (cas d'utilisation, adaptation UML) · Portée : existant et cible · Exigences : `http-change-analysis` › L'analyse distante demande le rôle WRITE et reste dans les bornes du mandataire

```mermaid
flowchart LR
    operateur(["Opérateur local"])
    modele(["Client MCP"])
    ecrivain(["Client distant WRITE ou ADMIN"])
    lecteur(["Client distant READ"])
    subgraph morpheus["MORPHEUS"]
        analyser(["Analyser un changement en cours"])
        lire(["Lire un changement publié"])
    end
    operateur -->|"analyze-change"| analyser
    modele -->|"analyze_change"| analyser
    operateur -.->|"HTTP local"| analyser
    ecrivain -.->|"HTTP distant"| analyser
    lecteur -->|"HTTP distant"| lire
```

Le client READ garde toutes les lectures du snapshot publié.

## Décisions

### D1 : un `GET` sur le changement

- Nature : [PROPOSITION]
- Exigences servies : L'analyse d'un changement est servie en HTTP avec la même réponse que la CLI et MCP
- Choix : sous-ressource `analysis`, à côté de `context` et `status`.
- Alternatives écartées : un `POST` avec corps, qu'aucune entrée ne justifie ; ajouter l'analyse à `context`, qui décrit le snapshot publié.
- Compromis : un `GET` plus coûteux que ses voisins.
- ADR : aucun ; le manifeste porte le contrat.

### D2 : rôle WRITE à distance

- Nature : [DÉCISION] mainteneur, 2026-12-27
- Exigences servies : L'analyse distante demande le rôle WRITE et reste dans les bornes du mandataire
- Choix : WRITE, comme `sync` et `portfolio.traverse`, pour trois faits : la route lit des fichiers non publiés, elle coûte une lecture de workspace,
  et seul ce rôle a le plafond privilégié et une échéance de 300 s.
- Alternatives écartées : READ, qui laisserait chaque lecteur saturer les exécutants et couperait à 60 s ; un rôle nouveau, hors de proportion.
- Compromis : un lecteur doit demander l'analyse à un pair WRITE ; le message d'échéance invite à vérifier un effet qui n'existe pas. WRITE permet
  aussi de saturer les exécutants de base : le plafond privilégié, 16 par défaut, dépasse leur nombre, 8, et les lectures sont alors refusées. Passer à READ
  plus tard ne casse aucun client, l'inverse si.
- ADR : aucun.

### D3 : employer la résolution partagée du workspace

- Nature : [PROPOSITION]
- Exigences servies : La route d'analyse ne publie rien et ne divulgue aucun emplacement
- Choix : `ApiProjectWorkspace#of`, livré par `resolve-the-registered-workspace-once-in-the-application`.
- Alternatives écartées : une résolution propre au service d'analyse, que `RegisteredWorkspaceHasOneResolverArchitectureTest` refuse.
- Compromis : aucun.
- ADR : aucun.

### D4 : laisser la règle commune répondre au changement inconnu

- Nature : [PROPOSITION]
- Exigences servies : Un refus d'analyse a un statut HTTP nommé, distinct d'une analyse vide
- Choix : aucune traduction dans le service ; la règle commune rend `404` pour toute `ProjectEntityNotFoundException`.
- Alternatives écartées : un `catch` dans le service, second propriétaire du même statut.
- Compromis : aucun.
- ADR : aucun.

## Écarts constatés

| Source | Dit | Fait constaté | Traitement |
|---|---|---|---|
| `contracts/public-surfaces.tsv`, `change.analysis` | non servie en HTTP | exact, sans raison donnée | la ligne change |
| `docs/developer/CHANGE_ANALYSIS.md`, `mcp-quality-and-analysis.md` | l'analyse n'a pas de route HTTP | exact aujourd'hui | tâche 4.1 |
| Refus d'un workspace hors racines autorisées | `400` par la règle commune | c'est un fait du serveur, pas une faute de l'entrée | hors périmètre : la route suit `sync`, quel que soit son statut |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| L'analyse d'un changement est servie en HTTP avec la même réponse que la CLI et MCP | Même analyse sur les trois surfaces | `QualityAndAnalysisAreAnsweredAlikeByTheCliAndMcpTest`, à étendre à HTTP | à compléter |
| L'analyse d'un changement est servie en HTTP avec la même réponse que la CLI et MCP | Changement modifié, profondeur, paramètre inconnu | `MorpheusChangeAnalysisHttpRouteTest` | à écrire |
| La route d'analyse ne publie rien et ne divulgue aucun emplacement | Aucune écriture ; Workspace hors des racines autorisées ; Sources rendues relatives | `MorpheusChangeAnalysisDisclosureTest`, lien symbolique compris | à écrire |
| L'analyse distante demande le rôle WRITE et reste dans les bornes du mandataire | Rôles | `MorpheusRemoteRoutePolicyTest` et test de la façade distante | à compléter |
| L'analyse distante demande le rôle WRITE et reste dans les bornes du mandataire | Plafond ; Échéance | tests de la façade distante avec un amont ralenti | à écrire |
| Un refus d'analyse a un statut HTTP nommé, distinct d'une analyse vide | Les sept scénarios | `MorpheusChangeAnalysisHttpRouteTest` | à écrire |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/http-change-analysis.md` (à créer), avec les quatre vues.
- `docs/developer/CHANGE_ANALYSIS.md`, `docs/developer/API.md`, `docs/developer/specifications/mcp-quality-and-analysis.md` (exclusion et renvoi),
  `docs/user/TEAM_REMOTE_SERVER.md` (rôles), `docs/project/governance/ROADMAP.md`, notes de la
  version qui le portera.

## Questions ouvertes

- Faut-il réserver des exécutants de base aux lectures ? Huit analyses ou synchronisations en cours les prennent tous. Les réserver modifierait
  BE-0159 : décision du mainteneur, hors de ce change, qui ne l'attend pas.
