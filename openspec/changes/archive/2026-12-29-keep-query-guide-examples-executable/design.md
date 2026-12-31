# Conception : tenir exécutables les exemples du guide des requêtes

**Profil :** complet, un gate de build est ajouté.

## Contexte

- [EXISTANT VÉRIFIÉ] `docs/user/QUERY_VIEWS_REPORTING.md` : `query execute` (projet : `--fields id,title,status` ;
  portfolio : `--filter 'status eq CURRENT'`), `views create`, `views update` et `export query` emploient `status` avec
  `--entity requirement`. Le bloc des expressions conceptuelles cite `status`, `priority` et `description` sans entité.
- [EXISTANT VÉRIFIÉ] `QuerySchemaRegistry#fields` rend les champs d'une entité. `QueryDslParser#parse` reçoit un scope, une
  entité, un filtre, un tri, une projection et une page, et refuse un champ inconnu sans toucher au store.
- [EXISTANT VÉRIFIÉ] `UserGuideInstallerNamesTest` lit déjà les pages actives de `docs/user/` et exempte par leur nom les
  guides de mise à niveau et les notes de version.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `stated-fact-currency` | Un exemple de requête d'un guide utilisateur actif DOIT être accepté par l'analyseur du DSL | D1, D2, D3 |

## Composants et frontières

Un test de `morpheus-architecture-tests` et une page de `docs/user/`. Aucun module de production ne change. Voir la vue de composants.

## Modèle de domaine et invariants

Sans objet : aucun type de production ne change.

## Traitements et interactions

Le test repère les blocs de code des pages actives, joint les lignes continuées par `\`, découpe en arguments chaque commande qui porte une option de requête en respectant les guillemets, puis passe `--entity`, `--filter`, `--sort` et `--fields` à `QueryDslParser#parse` avec un scope factice. Un bloc
`powershell` est découpé selon les guillemets et la continuation de PowerShell. Un objet JSON d'un bloc de code (arguments
d'un appel MCP, `query` d'un corps HTTP) qui porte l'un de ces membres est jugé de la même façon. `--offset` et `--limit`
sont jugés quand ils sont écrits. Voir la vue d'activité.

## États et transitions

Sans objet : aucun cycle de vie.

## Contrats d'interface

Sans objet : aucune surface publique ne change.

## Persistance et intégrité

Sans objet : aucune donnée persistée.

## Transactions, concurrence et idempotence

Sans objet : aucun traitement concurrent.

## Sécurité et isolation

Sans objet : lecture de fichiers suivis du dépôt, sans donnée externe.

## Gestion des erreurs et reprise

Le message d'échec porte la page, la ligne de la commande et le diagnostic de l'analyseur. Toutes les erreurs sont rendues en une fois.

## Observabilité

Sans objet : aucun journal ni compteur du produit.

## Performance et stratégie de mesure

Sans objet : lecture de quelques pages et analyse en mémoire, sans store.

## Compatibilité, migration et retour arrière

Sans effet sur le produit. Le retour arrière retire le test et rend les anciens exemples.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Quels éléments jugent un exemple du guide ? | Gates et preuves ; Requêtes et analyse | `stated-fact-currency` › Un exemple de requête d'un guide utilisateur actif DOIT être accepté par l'analyseur du DSL | `docs/developer/specifications/stated-fact-currency.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : pour un gate, la vue d'activité remplace la séquence | — | — | — |
| Activité ou décision | flowchart (activité, adaptation UML) | Quand un exemple est-il refusé ? | Gates et preuves | `stated-fact-currency` › Un exemple de requête d'un guide utilisateur actif DOIT être accepté par l'analyseur du DSL | `docs/developer/specifications/stated-fact-currency.md` |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type de production ne change | — | — | — |
| États | stateDiagram-v2 (UML) | Non applicable : aucun cycle de vie | — | — | — |
| Persistance | erDiagram (entité-relation) | Non applicable : aucune donnée persistée | — | — | — |
| Paquets et modules | flowchart (paquets, adaptation UML) | Non applicable : aucune dépendance entre modules ni paquets ne change | — | — | — |
| Cas d'utilisation | flowchart (cas d'utilisation, adaptation UML) | Non applicable : aucune commande, aucun outil, aucune route n'est ajouté | — | — | — |
| Déploiement | flowchart (déploiement, adaptation UML) | Non applicable : aucun processus ni installeur ne change | — | — | — |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | — | — | — |

### Quels éléments jugent un exemple du guide ?

Type : flowchart (composants, adaptation UML) · Portée : cible · Exigences : `stated-fact-currency` › Un exemple de requête d'un guide utilisateur actif DOIT être accepté par l'analyseur du DSL

```mermaid
flowchart LR
    subgraph docs["docs/user"]
        guide["Pages actives"]
    end
    subgraph gates["Gates et preuves"]
        t["UserGuideQueryExamplesTest"]
    end
    subgraph req["Requêtes et analyse"]
        p["QueryDslParser"]
        v["QueryValidator"]
        r["QuerySchemaRegistry"]
    end
    t -->|"lit les exemples"| guide
    t -->|"parse"| p
    p --> v
    v --> r
```

Le test ne tient aucune liste de champs. Il appelle l'analyseur que la CLI, MCP et HTTP appellent, si bien qu'un exemple est
jugé comme le produit le jugerait.

### Quand un exemple est-il refusé ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `stated-fact-currency` › Un exemple de requête d'un guide utilisateur actif DOIT être accepté par l'analyseur du DSL

```mermaid
flowchart TD
    a(["Page de docs/user"]) --> b{"Relevé daté ?"}
    b -->|"oui"| c["Non lue"]
    b -->|"non"| d["Lire les commandes des blocs de code"]
    d --> e{"Filtre, tri ou champs présents ?"}
    e -->|"non"| f["Commande non jugée"]
    e -->|"oui"| g{"Entité écrite ?"}
    g -->|"non"| h["Échec : page, ligne, entité absente"]
    g -->|"oui"| i{"QueryDslParser accepte ?"}
    i -->|"non"| j["Échec : page, ligne, diagnostic"]
    i -->|"oui"| k["Exemple conforme"]
    k --> l{"Au moins un exemple lu ?"}
    l -->|"non"| m["Échec : contrôle à vide"]
    l -->|"oui"| n(["Passe"])
```

Une commande qui ne porte que `--entity` est aussi passée à l'analyseur : une entité inconnue est refusée de la même façon.

## Décisions

### D1 : juger par l'analyseur du produit

- **Nature** : [PROPOSITION]
- **Exigences servies** : Un exemple de requête d'un guide utilisateur actif DOIT être accepté par l'analyseur du DSL
- **Choix** : appeler `QueryDslParser#parse`. Cherché dans le dépôt : `QueryDslParser` et `QuerySchemaRegistry` sont publics, et `morpheus-architecture-tests` dépend déjà de `morpheus-application`. Le contrôle est une assertion textuelle sur du Markdown, qu'ArchUnit ne lit pas ; intention : un exemple recopié doit s'exécuter.
- **Alternatives écartées** : recopier la table des champs dans le test (seconde source qui vieillirait) ; lancer la CLI entière sur chaque exemple (identifiants fictifs refusés, store à préparer).
- **Compromis** : une option de commande mal écrite hors du DSL n'est pas vue ici ; l'aide embarquée est tenue par `cli-command-help`.
- **ADR** : non concerné.

### D2 : écrire chaque expression avec son entité

- **Nature** : [PROPOSITION]
- **Exigences servies** : Un exemple de requête d'un guide utilisateur actif DOIT être accepté par l'analyseur du DSL
- **Choix** : les expressions conceptuelles deviennent des options `--entity … --filter '…'` dans un bloc de commande. Les champs retenus existent : `title` et `providerId` sur `requirement`, `description` sur `specification`, `completed` sur `task`, `status` sur `portfolio_membership`.
- **Alternatives écartées** : déduire l'entité du texte voisin (fragile) ; accepter une expression si une entité quelconque l'admet (laisserait passer `status` sous un titre d'exigence).
- **Compromis** : une expression écrite dans la prose ou dans un bloc sans option reste hors du contrôle ; la page n'en garde aucune.
- **ADR** : non concerné.

### D3 : lire toutes les pages actives, sans liste

- **Nature** : [PROPOSITION]
- **Exigences servies** : Un exemple de requête d'un guide utilisateur actif DOIT être accepté par l'analyseur du DSL
- **Choix** : même périmètre et mêmes exemptions par nom que `UserGuideInstallerNamesTest`.
- **Alternatives écartées** : ne lire que `QUERY_VIEWS_REPORTING.md` (un exemple ajouté ailleurs échapperait au contrôle).
- **Compromis** : une page qui citerait volontairement un exemple refusé devrait le dire en prose.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Cinq commandes emploient `status` sur `requirement` | `docs/user/QUERY_VIEWS_REPORTING.md` | `QuerySchemaRegistry` | corrigé ici |
| `priority` n'existe sur aucune entité | même page, expressions conceptuelles | `QuerySchemaRegistry` | corrigé ici ; absent du constat d'audit |
| La vue d'exemple s'appelle « Requirements courants » et filtre `status eq CURRENT` | même page | une lecture ne voit que le snapshot publié (`ARCH-0192`) | exemple réécrit sur un filtre réel, nom de vue ajusté |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Un exemple de requête d'un guide utilisateur actif DOIT être accepté par l'analyseur du DSL | Les exemples de la révision courante sont acceptés | `UserGuideQueryExamplesTest`, sur le dépôt | écrite |
| Un exemple de requête d'un guide utilisateur actif DOIT être accepté par l'analyseur du DSL | les deux champs inconnus, le filtre sans entité, le relevé daté, aucun exemple | `UserGuideQueryExamplesTest`, sur des arbres plantés | écrite |

## Documentation durable et diagrammes à mettre à jour

`docs/user/QUERY_VIEWS_REPORTING.md` ; `docs/developer/specifications/stated-fact-currency.md` (objet, exigence, deux vues, traçabilité).

## Questions ouvertes

Aucune.
