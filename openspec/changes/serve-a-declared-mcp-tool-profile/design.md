# Conception : servir un profil d'outils MCP déclaré

**Profil :** complet — une option de lancement et le contenu de `tools/list` changent.

## Contexte

- [EXISTANT VÉRIFIÉ] `MorpheusMcpServer#toolSpecifications` assemble quatorze outils de catalogue et ceux de onze classes de
  capacité, sans condition.
- [EXISTANT VÉRIFIÉ] `McpLaunchOptions#parse` reconnaît `mcp`, `--stdio`, `--data-dir`, `--config-dir`, `--db`, refuse
  `--json` et collecte le reste comme inconnu.
- [EXISTANT VÉRIFIÉ] `integration/configure-mcp-clients.ps1` et `configure-mcp-clients-setup.ps1` écrivent la commande de
  lancement dans la configuration des clients.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `mcp-tool-profile` | Le serveur MCP sert le profil d'outils demandé au lancement | D1, D3 |
| `mcp-tool-profile` | Un outil hors du profil servi n'est pas appelable | D4 |
| `mcp-tool-profile` | Chaque outil servi appartient à un profil déclaré | D2 |

## Composants et frontières

`McpLaunchOptions` (lecture de `--tools`) ; `MorpheusMcpServer` (filtre à l'assemblage) ; le propriétaire des définitions
d'outils du changement `describe-the-mcp-catalogue-to-its-client`, qui porte le profil à côté de l'intention.
Frontière : `mcp-peer-launch-command` ne concerne que les pairs MINOS et NEXUS, pas ce lancement.

## Modèle de domaine et invariants

Sans objet pour le domaine. Invariant : `core` est inclus dans `all`.

## Traitements et interactions

Voir la vue d'activité.

## États et transitions

Sans objet : le profil est fixé pour la durée du processus.

## Contrats d'interface

`morpheus [layout] mcp --stdio [--tools core|all]` ; ligne d'usage de l'aide embarquée mise à jour (transcription `help`).
`contracts/public-surfaces.tsv` : inchangé, il décrit le câblage complet.

## Persistance et intégrité

Sans objet.

## Transactions, concurrence et idempotence

Sans objet.

## Sécurité et isolation

Le profil n'est pas un contrôle d'accès : il réduit ce qui est proposé au modèle. L'autorisation d'écrire reste tenue par
le serveur. Le dire dans `docs/user/MCP_CLIENTS.md`.

## Gestion des erreurs et reprise

Profil inconnu : refus au lancement par la voie d'erreur de `McpLaunchOptions`, sans rien écrire sur la sortie du
protocole.

## Observabilité

Sans objet.

## Performance et stratégie de mesure

Consigner la taille de `tools/list` par profil dans la page durable, datée. Aucun seuil.

## Compatibilité, migration et retour arrière

Avec `all` par défaut : aucun changement pour un client existant. Avec `core` par défaut : les scripts de configuration
doivent écrire `--tools all` pour une installation existante, ou la rupture est assumée et notée.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Où le profil est-il lu, déclaré et appliqué ? | CLI et câblage, Serveur MCP | les trois | page durable ; `docs/developer/MCP.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : la décision tient en une vue d'activité, sans échange entre composants au-delà du lancement | | | |
| Activité ou décision | flowchart (activité) | Que devient un appel d'outil selon le profil servi ? | Serveur MCP | Un outil hors du profil servi n'est pas appelable | page durable |
| Domaine et ports | classDiagram (UML) | Non applicable : une énumération à deux valeurs | | | |
| États | stateDiagram-v2 (UML) | Non applicable | | | |
| Persistance | erDiagram (entité-relation) | Non applicable | | | |
| Paquets et modules | flowchart (paquets) | Non applicable | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucun outil nouveau | | | |
| Déploiement | flowchart (déploiement) | Non applicable : même processus ; seule la ligne de commande écrite par l'installeur change | | | |
| Contexte externe | C4Context (C4) | Non applicable | | | |

### Où le profil est-il lu, déclaré et appliqué ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : les trois exigences de `mcp-tool-profile`

```mermaid
flowchart LR
    subgraph cli["CLI et câblage"]
        opts["McpLaunchOptions"]
        main["MorpheusMain"]
    end
    subgraph mcp["Serveur MCP"]
        server["MorpheusMcpServer : toolSpecifications"]
        caps["Classes de capacité"]
    end
    opts -.->|"--tools (cible)"| main
    main --> server
    caps -->|"outils"| server
    caps -.->|"profil de chaque outil (cible)"| server
    server -.->|"filtre selon le profil (cible)"| server
```

### Que devient un appel d'outil selon le profil servi ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `mcp-tool-profile` › Un outil hors du profil servi n'est pas appelable

```mermaid
flowchart TD
    a(["tools/call nom"]) --> servi{"Outil du profil servi ?"}
    servi -->|"oui"| run["Exécuter l'outil"]
    servi -->|"non"| connu{"Outil d'un autre profil ?"}
    connu -->|"oui"| autre["Échec nommé : profil qui le sert, option de lancement"]
    connu -->|"non"| inconnu["Échec : outil inconnu"]
```

## Décisions

### D1 : une option de lancement, deux profils nommés
- **Nature** : [DÉCISION]
- **Exigences servies** : Le serveur MCP sert le profil d'outils demandé au lancement
- **Choix** : `--tools core|all`.
- **Alternatives écartées** : variable d'environnement (invisible dans la configuration du client) ; liste d'outils libre
  (autant de combinaisons à tester que de clients).
- **Compromis** : pas de profil intermédiaire.
- **ADR** : non concerné tant que le défaut est `all`.

### D2 : composition proposée de `core`
- **Nature** : [PROPOSITION]
- **Exigences servies** : Chaque outil servi appartient à un profil déclaré
- **Choix** : les quatorze outils de `MorpheusMcpToolCatalog`, `get_product_info`, les outils de composition en lecture,
  ceux d'orchestration en lecture, ceux de références externes et de contexte augmenté, et les outils de projet du
  changement `let-an-mcp-client-list-projects-and-synchronize-one`. Hors `core` : portefeuille, requêtes et vues, packs
  de règles, raisonnement assisté, mutation de cycle de vie, `check_product_update`.
- **Alternatives écartées** : lectures seules contre écritures (laisserait toutes les lectures d'administration).
- **Compromis** : liste à tenir à la main, gardée par le gate.
- **ADR** : non concerné.

### D3 : le défaut est laissé au mainteneur
- **Nature** : [QUESTION]
- **Exigences servies** : Le serveur MCP sert le profil d'outils demandé au lancement
- **Choix** : aucune valeur n'est écrite dans les tâches avant décision.
- **Alternatives écartées** : —
- **Compromis** : —
- **ADR** : à proposer si `core`.

### D4 : l'échec d'un outil hors profil est servi par le serveur
- **Nature** : [PROPOSITION]
- **Exigences servies** : Un outil hors du profil servi n'est pas appelable
- **Choix** : les outils hors profil ne sont pas enregistrés auprès du SDK ; [QUESTION] le SDK 2.2.1 permet-il de
  personnaliser la réponse à un outil inconnu ? Sinon, l'exigence se réduit au message d'outil inconnu du SDK, et la
  distinction passe par les instructions. À vérifier avant 2.3.
- **Alternatives écartées** : enregistrer tous les outils et refuser à l'appel (ils resteraient listés).
- **Compromis** : dépend du SDK.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| `check_product_update` est servi comme bouchon d'erreur | `contracts/public-surfaces.tsv`, `product.update-discovery` | `tools/list` | hors `core` ; retrait à décider à part |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| … sert le profil demandé | les trois | tests de `McpLaunchOptions` et de `morpheus-mcp` | à écrire |
| Un outil hors du profil … | les deux | tests de `morpheus-mcp` | à écrire |
| Chaque outil … profil déclaré | les deux | gate dans `morpheus-architecture-tests`, violation plantée | à écrire |

## Documentation durable et diagrammes à mettre à jour

Page durable `mcp-tool-profile.md` ; `docs/developer/MCP.md` ; `docs/user/MCP_CLIENTS.md` ; `integration/README.md`.

## Questions ouvertes

Aucune au-delà de celles de la proposition et de D4.
