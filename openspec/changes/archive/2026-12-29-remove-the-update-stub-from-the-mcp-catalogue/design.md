# Conception : retirer du catalogue MCP l'outil de mise à jour qui ne fait que refuser

**Profil :** complet — le catalogue servi par MCP perd un outil et un gate est ajouté.

## Contexte

- [EXISTANT VÉRIFIÉ] `MorpheusProductMcpTools` déclare deux outils : `get_product_info` (profil `core`) et
  `check_product_update` (profil `all`), dont le gestionnaire rend un refus fixe.
- [EXISTANT VÉRIFIÉ] `product.update-discovery` nomme l'outil en colonne `mcp`, et
  `ProductionIntegrityContractTest#publicSurfaceManifestIsCompleteExplicitAndBackedByAdapters` asserte cette ligne.
- [EXISTANT VÉRIFIÉ] Un outil inconnu reçoit déjà du SDK une réponse qui le nomme (exigence « Un outil hors du profil servi n'est
  pas appelable » de `mcp-tool-profile`).
- [DÉCISION] mainteneur, 2026-12-27 : retirer l'outil.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `public-surface-convergence` | Le module MCP NE DOIT déclarer aucun outil de recherche de mise à jour | §Composants, §Contrats, D1, D2 |

## Composants et frontières

- **Serveur MCP** : `MorpheusProductMcpTools` ne garde que `get_product_info`.
- **Gates et preuves** : `McpDeclaresNoUpdateDiscoveryToolTest` (à écrire, à côté de `McpDeclaresNoProviderPluginToolTest`) lit les
  sources de production du module. La contrainte est textuelle : un nom d'outil est une constante que `javac` recopie, donc une
  règle ArchUnit ne la verrait pas.
- **CLI et câblage** : inchangé.

## Modèle de domaine et invariants

Sans objet : aucun type ne change.

## Traitements et interactions

Le parcours des sources existe déjà dans `ProviderPluginToolDeclarations` (paquet de test `com.morpheus.mcp`). Son parcours est
réutilisé, avec la liste des noms refusés en paramètre.

## États et transitions

Sans objet : aucun cycle de vie.

## Contrats d'interface

`product.update-discovery` : `READ`, CLI `update-check --manifest`, `EXPLICITLY_NOT_EXPOSED` en MCP et en HTTP, avec la raison en
note : la commande lit un manifeste par URI, qu'un serveur n'ouvre pas à la demande d'un modèle ou d'un appelant distant.

## Persistance et intégrité

Sans objet : aucune donnée.

## Transactions, concurrence et idempotence

Sans objet : aucune écriture.

## Sécurité et isolation

Le retrait ne relâche rien : aucun outil MCP ne lisait d'URI, et le gate garde cette absence.

## Gestion des erreurs et reprise

Un appel à l'ancien nom reçoit l'erreur d'outil inconnu du protocole ; la session continue.

## Observabilité

Sans objet : aucun compteur ne porte sur cet outil.

## Performance et stratégie de mesure

Le catalogue `all` perd un schéma. Aucun budget n'est touché.

## Compatibilité, migration et retour arrière

Rupture annoncée dans les notes de la version qui le portera : retirer le nom des listes d'autorisation d'un client. Une liste qui
garde le nom a un effet qui dépend du client. Retour arrière : réajouter l'outil et sa ligne.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Que perd le catalogue, et qui garde la capacité ? | Serveur MCP ; CLI et câblage ; Gates et preuves | `public-surface-convergence` › Le module MCP NE DOIT déclarer aucun outil de recherche de mise à jour | `docs/developer/specifications/public-surface-convergence.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Que reçoit un client qui appelle encore l'ancien nom ? | Serveur MCP | `public-surface-convergence` › Le module MCP NE DOIT déclarer aucun outil de recherche de mise à jour | `docs/developer/specifications/public-surface-convergence.md` |
| Activité ou décision | flowchart (activité) | Non applicable : le gate compare des noms, sans branche à arbitrer | | | |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type public ni port ne change | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun état | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucune table | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune arête ne change | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune capacité ajoutée ; le retrait est montré par la vue de composants | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Que perd le catalogue, et qui garde la capacité ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : `public-surface-convergence` › Le module MCP NE DOIT déclarer aucun outil de recherche de mise à jour

```mermaid
flowchart LR
    subgraph mcp["Serveur MCP"]
        outils["MorpheusProductMcpTools"]
        info["get_product_info"]
        stub["check_product_update (retiré)"]
    end
    subgraph cli["CLI et câblage"]
        commande["update-check --manifest"]
    end
    subgraph gates["Gates et preuves"]
        manifeste["public-surfaces.tsv"]
        gate["McpDeclaresNoUpdateDiscoveryToolTest (cible)"]
    end
    outils --> info
    outils -.->|"retiré"| stub
    manifeste -->|"product.update-discovery"| commande
    gate -.->|"refuse le nom dans les sources"| outils
```

La capacité garde un seul point d'entrée, la commande.

### Que reçoit un client qui appelle encore l'ancien nom ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `public-surface-convergence` › Le module MCP NE DOIT déclarer aucun outil de recherche de mise à jour

```mermaid
sequenceDiagram
    autonumber
    actor C as Client MCP
    participant S as MorpheusMcpServer
    C->>S: tools/list
    S-->>C: catalogue du profil, sans check_product_update
    alt outil servi
        C->>S: tools/call get_product_info
        S-->>C: identité du produit
    else ancien nom
        C->>S: tools/call check_product_update
        S-->>C: outil inconnu, nommé
        Note over C,S: la session reste ouverte
    end
```

Le refus vient du SDK : aucun code de MORPHEUS ne garde l'ancien nom.

## Décisions

### D1 : retirer l'outil au lieu de le finir

- Nature : [DÉCISION] mainteneur, 2026-12-27
- Exigences servies : Le module MCP NE DOIT déclarer aucun outil de recherche de mise à jour
- Choix : suppression sans alias ni période de transition.
- Alternatives écartées : servir la recherche en MCP (le serveur ouvrirait une URI fournie par un modèle) ; garder le refus
  (coût permanent pour chaque client).
- Compromis : un client qui nomme l'outil voit une erreur de protocole au lieu d'un refus expliqué.
- ADR : aucun ; le contrat vit dans le manifeste.

### D2 : tenir l'absence par un gate textuel propre

- Nature : [PROPOSITION]
- Exigences servies : Le module MCP NE DOIT déclarer aucun outil de recherche de mise à jour
- Choix : un test par famille d'outils interdits, sur un parcours partagé.
- Alternatives écartées : s'en remettre au seul gate de convergence, qui ne voit pas un outil déclaré derrière un constructeur que
  le câblage par défaut n'appelle pas.
- Compromis : un test de plus dans le reactor.
- ADR : aucun.

## Écarts constatés

| Source | Dit | Fait constaté | Traitement |
|---|---|---|---|
| `.claude/rules/code-style.md` | cite l'outil comme exemple de nom public conservé par contrat | l'exemple disparaît avec l'outil | tâche 3.3 : la règle générale reste, l'exemple est retiré |
| `docs/developer/specifications/mcp-tool-profile.md` | compte l'outil dans le profil `all` | faux après retrait | tâche 3.2 |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Le module MCP NE DOIT déclarer aucun outil de recherche de mise à jour | Le catalogue ne propose plus la recherche de mise à jour | `MorpheusProductMcpToolsTest`, transcription `catalogue.txt` | à adapter |
| Le module MCP NE DOIT déclarer aucun outil de recherche de mise à jour | Un client appelle encore l'ancien nom | `MorpheusMcpToolProfileStdioIntegrationTest`, cas à ajouter | à écrire |
| Le module MCP NE DOIT déclarer aucun outil de recherche de mise à jour | La commande de la CLI reste servie | tests existants de la commande `update-check` | existant |
| Le module MCP NE DOIT déclarer aucun outil de recherche de mise à jour | Un outil redéclaré fait échouer le build | `McpDeclaresNoUpdateDiscoveryToolTest`, violation plantée | à écrire |
| Le module MCP NE DOIT déclarer aucun outil de recherche de mise à jour | Le contrôle prouve qu'il a lu des sources | `McpDeclaresNoUpdateDiscoveryToolTest` | à écrire |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/public-surface-convergence.md` : exigence, matrice, deux vues.
- `docs/developer/specifications/mcp-tool-profile.md`, `docs/developer/specifications/record-construction.md`,
  `docs/developer/reference/PUBLIC_SURFACES.md`, `docs/user/PRODUCT_INTEGRITY.md`, `docs/project/governance/ROADMAP.md`.

## Questions ouvertes

Aucune.
