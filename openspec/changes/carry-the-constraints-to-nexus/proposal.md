# Proposition : garantir que les contraintes d'un changement parviennent à NEXUS

## Why

Le porteur demande que le contexte envoyé à NEXUS transporte aussi les contraintes (ARCH-0180 ; travail reporté après la campagne
`AUDIT-1227`). NEXUS n'a pas de contrat pour les recevoir en tant que telles : ses outils `build_context` et `explain_context`
déclarent un argument `constraints`, mais refusent toute map non vide (`ContextRequest`, NEXUS, commit enregistré
`3ddccc5b`, message `UNSUPPORTED_CONSTRAINTS_MESSAGE`). La seule voie acceptée est le texte de la requête `query`. Les
contraintes d'un changement y figurent déjà, mais elles suivent les exigences touchées : la coupe à la borne de la requête peut les
retirer. La borne de MORPHEUS compte des caractères, celle de NEXUS des octets UTF-8 : une requête accentuée à la borne est
refusée par NEXUS.

## What Changes

- La requête d'intention d'un changement place les contraintes juste après le périmètre, avant les exigences touchées.
- La requête d'intention tient dans les deux bornes : 16 000 caractères (`AugmentedContextService.MAX_INTENT_QUERY_CHARS`) et
  16 384 octets UTF-8 (`QueryPolicy.MAX_QUERY_UTF8_BYTES` de NEXUS). La coupe ne sépare jamais un caractère.
- Le comportement existant est spécifié : les contraintes d'un changement ne sont jamais placées dans l'argument `constraints` ;
  celles que l'appelant donne y passent telles quelles, et le refus de NEXUS rend le contexte technique indisponible.
- La documentation utilisateur et la description de l'argument MCP disent que NEXUS, aux versions relevées, n'accepte aucune
  contrainte structurée.

## Type et parties touchées

Type : fonctionnel et documentaire. Parties : Requêtes et analyse (`morpheus-application`, paquet `context`) ; Intégrations MINOS
et NEXUS (tests) ; Serveur MCP (texte d'une description) ; CLI et câblage (documentation).

## Capabilities

### New Capabilities

- `technical-context-request` : ce que MORPHEUS envoie au moteur de contexte technique, contraintes et bornes comprises.

### Modified Capabilities

Aucune.

## Périmètre et exclusions

**Inclus :** l'ordre et les bornes de la requête d'intention ; les contraintes d'un changement ; le texte des surfaces.

**Exclus :**

- remplir l'argument `constraints` depuis le domaine : NEXUS le refuse, et chaque contexte de changement porteur d'une contrainte
  deviendrait indisponible ;
- toute modification de NEXUS (autre dépôt) ;
- les contraintes pour une demande portant sur une exigence (question Q2) ;
- l'évaluation du blocage d'une contrainte (`Constraint.evaluateFor`), inchangée.

## Acteurs et surfaces concernés

Utilisateur de la CLI (`augmented-context`), client MCP (`get_augmented_requirement_context`, `get_augmented_change_context`),
client HTTP local et distant (routes de contexte augmenté), pair NEXUS. Les quatre surfaces passent par
`AugmentedContextService` : la règle vaut sur toutes, sans code propre à une surface. Aucun changement de schéma d'entrée, de
route, d'OpenAPI ni de `contracts/public-surfaces.tsv`.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| NEXUS déclare `constraints` (map texte vers texte) | existant vérifié | `morpheus-integration-nexus/src/test/resources/recorded/nexus/tools-list.json` |
| NEXUS refuse toute map non vide | existant vérifié | dépôt `nexus-context-engine`, `core/src/main/java/com/nexus/context/ContextRequest.java`, au commit `3ddccc5b` (0.3.1) et à `59260cd9` ; `docs/developer/specifications/mcp-peer-response-contract.md`, « Écarts » |
| Aucune réponse enregistrée ne porte de contrainte | existant vérifié | `recorded/nexus/build_context.request.json`, `PeerResponseRecorder` |
| MORPHEUS transmet telles quelles les contraintes de l'appelant | existant vérifié | `NexusMcpContextGateway#buildContext`, `NexusMcpTechnicalContextProviderTest#configuredProviderPassesProjectBudgetSourcesConstraintsAndExplainUnchanged` |
| Les contraintes d'un changement sont déjà dans `query` | existant vérifié | `AugmentedContextService#changeIntent`, `AugmentedContextServiceTest#aChangeIntentGathersItsAffectedRequirementsConstraintsDecisionsAndTasks` |
| NEXUS borne la requête à 16 384 octets UTF-8 | existant vérifié | `nexus-context-engine`, `QueryPolicy`, appliquée par `NexusApplication#requireQuery` |
| Le contexte envoyé à NEXUS doit transporter les contraintes | exigence | demande du porteur ; ARCH-0180 |
| Les contraintes passent avant les exigences touchées | proposition à valider | design.md, D2 |

## Impact

`morpheus-application` (`AugmentedContextService`, ses tests) ; `morpheus-integration-nexus` (tests) ; `morpheus-mcp`
(`MorpheusAugmentedContextMcpTools`, description) ; `docs/user/CLI.md`, `docs/user/INTEGRATIONS.md`,
`docs/developer/INTEGRATIONS.md`, nouvelle page `docs/developer/specifications/technical-context-request.md`. Aucun ADR modifié.
Aucun effet coûteux à inverser : ni schéma, ni contrat public, ni format persisté. Le champ `intentContext.query` rendu aux
appelants change d'ordre pour un changement porteur de contraintes.

## Questions ouvertes

- **Q1 (mainteneur)** : faut-il demander à NEXUS de définir une sémantique de contraintes ? Sans elle, une contrainte n'influence que
  la recherche, comme tout texte : NEXUS ne la garantit pas. Avec elle, il faudra un changement séparé qui dise quelles clés
  MORPHEUS remplit depuis le domaine ; ARCH-0180 ne parle que des contraintes « demandées » par l'appelant, donc un ADR consolidé
  serait sans doute à écrire. Recommandation : le demander côté NEXUS, ne rien remplir d'ici là.
- **Q2 (mainteneur)** : une demande sur une exigence doit-elle joindre les contraintes des changements actifs qui la touchent ?
  Les contraintes sont rattachées à un changement, pas à une exigence, et le tableau « Intention transmise » d'ARCH-0180 ne les
  cite pas pour une exigence. Recommandation : non dans ce changement ; si oui, ADR consolidé qui remplace ARCH-0180.
- **Q3 (mainteneur)** : MORPHEUS doit-il refuser lui-même une contrainte d'appelant tant que NEXUS les refuse ? Recommandation :
  non ; il relaie (ARCH-0180), et n'aurait pas à suivre les versions de NEXUS.
