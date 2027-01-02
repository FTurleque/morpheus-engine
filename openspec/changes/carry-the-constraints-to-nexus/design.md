# Conception : garantir que les contraintes d'un changement parviennent à NEXUS

**Profil :** complet. La requête envoyée à un pair change, donc un comportement exécutable.

## Contexte

[EXISTANT VÉRIFIÉ] `AugmentedContextService` compose la requête ligne par ligne (`Change`, `Intent`, `Scope`,
`Affected requirement`, `Constraint`, `Design decision`, `Implementation task`), puis `boundedQuery` la coupe à
`MAX_INTENT_QUERY_CHARS` par la fin. `NexusMcpContextGateway#buildContext` envoie `query`, et `constraints` seulement quand
`TechnicalContextOptions` en porte, c'est-à-dire celles de l'appelant. NEXUS : voir proposal.md, « Why ».

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques |
|---|---|---|
| `technical-context-request` | La requête d'intention d'un changement porte ses contraintes | D1 |
| `technical-context-request` | La coupe de la requête retire les autres sections avant les contraintes | D2, Traitements |
| `technical-context-request` | La requête d'intention tient dans les bornes du moteur | D3, Traitements |
| `technical-context-request` | Les contraintes données par l'appelant sont relayées sans interprétation | D4, Séquence |

## Composants et frontières

Tout le code de production est dans `com.morpheus.application.context`. Le port `TechnicalContextProvider` et les records
`TechnicalContextRequest` et `TechnicalContextOptions` ne changent pas. La passerelle NEXUS ne change pas. Aucune arête nouvelle :
`LayerDependencyTest` et `ApplicationTechnologyBoundaryArchitectureTest` restent tels quels (`StandardCharsets` n'est pas une
famille technologique confinée ; à confirmer par le gate).

## Modèle de domaine et invariants

Sans changement. `Constraint` est rattachée à un `ChangeId`, jamais à une exigence ; elles sont lues triées par identifiant
(`ChangeContextQueryService`).

## Traitements et interactions

Composition : lignes dans l'ordre de D2, jointes, puis élaguées. Si la chaîne dépasse 16 000 caractères ou 16 384 octets, garder le
plus long préfixe de points de code qui, suivi de `\n[context trimmed]`, respecte les deux bornes.

## États et transitions

Sans objet : aucun cycle de vie.

## Contrats d'interface

Aucun champ, route, outil ni option nouveau. Seule la description de l'argument `constraints` de
`MorpheusAugmentedContextMcpTools` change. Arguments NEXUS : `recorded/nexus/tools-list.json`.

## Persistance et intégrité

Sans objet : `persisted=false`, aucune table.

## Transactions, concurrence et idempotence

Sans objet : lecture seule sur un snapshot publié.

## Sécurité et isolation

Les énoncés de contraintes viennent d'un workspace non fiable ; ils partaient déjà dans `query`. Aucune donnée nouvelle ne sort.
La projection distante du statut d'intégration (`IntegrationStatusDisclosure`) ne change pas.

## Gestion des erreurs et reprise

Le refus de NEXUS remonte par `McpPeerSession` (`isError`) en `NexusIntegrationException`, puis en `UNAVAILABLE`. Aucun repli :
renvoyer la demande sans les contraintes les perdrait en silence.

## Observabilité

Sans changement. La coupe se voit à la marque dans `intentContext.query`.

## Performance et stratégie de mesure

Sans objet : un encodage UTF-8 d'une chaîne bornée.

## Compatibilité, migration et retour arrière

Aucune donnée. `intentContext.query` change d'ordre pour un changement porteur de contraintes : un client qui l'analyserait ligne à
ligne le verrait. Retour arrière : annuler le commit.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Par quelles voies une contrainte part-elle ? | Surfaces, application, intégration NEXUS | D1, D4 | page durable |
| Séquence nominale et refus | sequenceDiagram (UML) | Que devient la demande, refus compris ? | idem, pair NEXUS | relais et porte ses contraintes | page durable |
| Activité ou décision | flowchart (activité) | Quand la requête est-elle coupée ? | application | bornes et ordre | page durable |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type ni port ne change | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun cycle de vie | | | |
| Persistance | erDiagram | Non applicable : aucune table | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune arête | | | |
| Cas d'utilisation | flowchart | Non applicable : aucune commande, route ni outil nouveau | | | |
| Déploiement | flowchart | Non applicable : aucun processus ni port réseau nouveau | | | |
| Contexte externe | C4Context | Non applicable : aucun système nouveau | | | |

### Par quelles voies une contrainte part-elle vers NEXUS ?

Type : flowchart (composants, adaptation UML) · Existant et cible · Exigences : porte ses contraintes, relayées.

```mermaid
flowchart LR
    surfaces["CLI, MCP, HTTP"]
    subgraph application["Application"]
        service["AugmentedContextService"]
        port{{"port TechnicalContextProvider"}}
    end
    subgraph integration["morpheus-integration-nexus"]
        passerelle["NexusMcpContextGateway"]
    end
    nexus["NEXUS (optionnel)"]
    surfaces -->|"constraints de l'appelant"| service
    service -->|"query avec lignes Constraint, options"| port
    passerelle -->|"implémente"| port
    passerelle -->|"MCP STDIO : query, constraints de l'appelant"| nexus
```

Deux voies distinctes : les contraintes du domaine voyagent dans le texte, celles de l'appelant dans l'argument.

### Que devient la demande, refus de NEXUS compris ?

Type : sequenceDiagram (UML) · Existant, ordre de la requête cible · Exigences : porte ses contraintes, relayées.

```mermaid
sequenceDiagram
    autonumber
    actor A as Appelant
    participant S as CLI, MCP ou HTTP
    participant C as AugmentedContextService
    participant G as NexusMcpContextGateway
    participant N as NEXUS
    A->>S: contexte augmenté d'un changement
    S->>C: change(projet, changement, options)
    C->>C: lire le snapshot ACTIVE, composer et borner la requête
    C->>G: build(query, options)
    G->>N: build_context ou explain_context
    alt constraints vide
        N-->>G: ContextBundle
        G-->>C: AVAILABLE
    else constraints non vide, refusée
        N-->>G: erreur de l'outil
        G-->>C: UNAVAILABLE avec la raison
    end
    C-->>S: intention et observation technique
    S-->>A: réponse, persisted=false
```

L'intention est rendue dans les deux branches.

### Quand la requête est-elle coupée ?

Type : flowchart (activité, adaptation UML) · Cible · Exigences : coupe, bornes.

```mermaid
flowchart TD
    debut(["Lignes : titre, intention, périmètre, contraintes, exigences, décisions, tâches"]) --> borne{"Au plus 16 000 caractères et 16 384 octets ?"}
    borne -->|"oui"| entiere(["Requête entière"])
    borne -->|"non"| coupe["Préfixe de points de code plus marque de coupe, dans les deux bornes"]
    coupe --> coupee(["Requête coupée"])
```

La coupe reste par la fin : l'ordre des lignes dit ce qui est sacrifié en premier.

## Décisions

### D1 : les contraintes du domaine voyagent dans `query`
- **Nature** : [DÉCISION] (existant gardé)
- **Exigences servies** : `technical-context-request` › La requête d'intention d'un changement porte ses contraintes
- **Choix** : lignes `Constraint:`, jamais l'argument `constraints`.
- **Alternatives écartées** : remplir `constraints` (NEXUS refuse, le contexte serait perdu) ; remplir puis réessayer sans en cas de
  refus (double appel, repli silencieux) ; remplir selon la version du pair (NEXUS n'annonce aucune capacité de contraintes).
- **Compromis** : NEXUS traite la contrainte comme un terme de recherche, sans garantie.
- **ADR** : ARCH-0180 (Context, « Intention transmise »).

### D2 : contraintes avant les exigences touchées
- **Nature** : [PROPOSITION]
- **Exigences servies** : › La coupe de la requête retire les autres sections avant les contraintes
- **Choix** : déplacer une section.
- **Alternatives écartées** : réserver un quota aux contraintes (un chiffre sans source) ; garder l'ordre (une contrainte part la
  première après les exigences).
- **Compromis** : des exigences touchées peuvent être coupées à la place ; le classement de NEXUS peut varier.
- **ADR** : non concerné.

### D3 : borner aussi en octets, dans l'application
- **Nature** : [PROPOSITION]
- **Exigences servies** : › La requête d'intention tient dans les bornes du moteur
- **Choix** : `boundedQuery` applique les deux bornes ; `intentContext.query` reste exactement ce qui est envoyé.
- **Alternatives écartées** : couper dans la passerelle (la réponse montrerait une requête qui n'a pas été envoyée) ; abaisser la
  borne en caractères à 4 096 (pire cas UTF-8, perte inutile). Cherché dans le JDK : `CharsetEncoder` sur un `ByteBuffer` borné
  s'arrête sur une frontière de caractère et convient ; `com.morpheus.application.foundation` ne porte aucun utilitaire de
  coupe (recherche de `truncat`, `codePointAt`, `CharsetEncoder`, `isHighSurrogate`).
- **Compromis** : une borne tirée d'un moteur vit dans un service neutre ; elle est généreuse pour tout autre moteur.
- **ADR** : non concerné.

### D4 : relayer les contraintes de l'appelant
- **Nature** : [DÉCISION] (existant, ARCH-0180 « Do »)
- **Exigences servies** : › Les contraintes données par l'appelant sont relayées sans interprétation
- **Choix** : aucun filtrage ; le texte des surfaces dit que NEXUS les refuse aux versions relevées.
- **Alternatives écartées** : voir proposal.md, Q3.
- **Compromis** : une option existante mène aujourd'hui toujours à `UNAVAILABLE` avec NEXUS.
- **ADR** : ARCH-0180.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| MORPHEUS offre des contraintes que NEXUS refuse toutes | `--constraint`, description MCP « NEXUS defines the names it accepts » | `ContextRequest` de NEXUS | corriger le texte, Q1 |
| Borne en caractères contre borne en octets | `MAX_INTENT_QUERY_CHARS` | `QueryPolicy` de NEXUS | D3 |
| « sous contraintes et budget » | `docs/developer/INTEGRATIONS.md` §3 | NEXUS n'applique aucune contrainte | corriger la page |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| porte ses contraintes | avec des contraintes, sans contrainte | `AugmentedContextServiceTest` | à écrire (ordre existant partiellement couvert) |
| coupe | exigences au-delà, intention au-delà | `AugmentedContextServiceTest` | à écrire |
| bornes | exacte, un octet au-delà, paire de substitution | `AugmentedContextServiceTest` | à écrire |
| relais | acceptées | `NexusMcpTechnicalContextProviderTest#configuredProviderPassesProjectBudgetSourcesConstraintsAndExplainUnchanged` | existant |
| relais | refusées | `NexusMcpTransportIntegrationTest` avec `FixtureNexusMcpServer` | à écrire |

Le refus réel de NEXUS est établi par lecture de son code, pas par un enregistrement : `PeerResponseRecorder` n'enregistre que des
réponses réussies.

## Documentation durable et diagrammes à mettre à jour

Nouvelle page `docs/developer/specifications/technical-context-request.md` (les trois vues) et son index ;
`docs/developer/INTEGRATIONS.md` §3 ; `docs/user/INTEGRATIONS.md` et `docs/user/CLI.md` §15. arc42 §6.2 : à relire, sans
changement attendu.

## Questions ouvertes

Q1 à Q3 de proposal.md. Aucune ne change les tâches telles qu'écrites, à condition que D2 soit validée avant l'implémentation.
