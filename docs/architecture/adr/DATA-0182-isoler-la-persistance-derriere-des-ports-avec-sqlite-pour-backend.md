---
id: DATA-0182
title: "Isoler la persistance derrière des ports, avec SQLite pour seul backend persistant"
domain: data
rules: true
files: ["morpheus-application/pom.xml", "morpheus-domain/pom.xml"]
---

# Isoler la persistance derrière des ports, avec SQLite pour seul backend persistant

## Context

MORPHEUS doit garder localement snapshots, spécifications, identités, versions, changements et liens de traçabilité, et
les traverser. Un graphe conviendrait aux relations ; l'usage local, les transactions et la distribution plaident pour
une base embarquée. Exposer au domaine l'API du produit choisi rendrait ce choix difficile à défaire, et les tests ne
doivent dépendre d'aucune infrastructure.

```text
Domaine et services
      │
      ▼
Ports de morpheus-application
      │
   ┌──┴───────────┐
   ▼              ▼
store-memory   store-sqlite
```

SQLite couvre ces besoins : fichier local sans service, transactions, activation atomique, binaires pour Windows, Linux
et macOS. Une traversée de profondeur 3 sur un corpus synthétique de dizaines de milliers d'arêtes y reste très peu
coûteuse avec des index adaptés (ADR-0018, 2026-07-22) : le modèle est un graphe, sans base de graphe.

### Ce que porte le schéma

Au minimum : projets, snapshots, spécifications, exigences, changements, contraintes, scénarios, décisions de
conception, critères d'acceptation, tâches, liens de traçabilité, références externes, provenance et preuves. Les états
de synchronisation, portfolios, vues sauvegardées et policy packs ont aussi leur port.

### Critères de décision

1. MORPHEUS fonctionne en local, sans service à installer. Ce critère prime.
2. Le backend se remplace sans toucher au domaine.
3. Un même contrat se teste sans base réelle.

### Alternatives

Étudiées à l'époque (ADR-0003, ADR-0018) :

- **Accès direct à une base relationnelle** — couple les services à son API.
- **PostgreSQL** — disproportionné en local ; adaptateur possible d'un mode serveur multi-utilisateur.
- **FalkorDB, Neo4j ou autre base de graphe** — un service de plus à installer et à exploiter, sans valeur mesurée ; à
  réévaluer sur limites mesurées.
- **Fichiers JSON seuls, dans Git ou non** — insuffisants pour les transactions, l'indexation, les requêtes et les
  migrations.
- **Store mémoire seul** — ne conserve rien pour l'utilisateur ; reste la référence de test.

## Decision

**Statut : acceptée (2026-12-22).** Responsable : mainteneur du dépôt.

La persistance passe par des ports possédés par MORPHEUS, et SQLite est leur seul backend persistant : l'option locale,
sans service et remplaçable.

1. **Ports** : déclarés dans `morpheus-application`, sous `com.morpheus.application.store` ou dans le paquet de leur
   capacité (ADR-0162), depuis un cas d'usage. `SpecificationKnowledgeStore` porte les projets et le cycle de vie des
   snapshots ; chaque autre contenu a son port.
2. **Contrat neutre** : un port n'impose ni SQL, ni Cypher, ni Gremlin, ni JSONPath, ni index, transaction, type de
   driver ou identifiant physique d'un produit. Une capacité avancée est une opération explicite, jamais
   `query(String)`.
3. **SQLite** : backend de production, par `morpheus-store-sqlite` et `org.xerial:sqlite-jdbc`, version verrouillée dans
   le POM racine (`sqlite-jdbc.version`). Il n'apparaît ni dans le domaine, ni dans les services, ni dans les DTO
   publics, ni dans les contrats MCP et API.
4. **Mémoire** : `morpheus-store-memory` tient la même sémantique, sans exigence de performance. C'est un store de
   contrat et de test, pas un backend à promouvoir.
5. **Un seul backend persistant** tant qu'aucun critère de réouverture n'est rempli : volume ou latence hors objectifs,
   concurrence multi-utilisateur prioritaire, traversées complexes dominantes, distribution du driver problématique,
   serveur central devenu le déploiement principal.
6. **Construction** : `morpheus-cli` (`CliRuntime` et son câblage) et les racines nommées d'ADR-0162 construisent les
   stores ; ceux d'une opération viennent de `SqliteOperationRuntime`.
7. **Invariants** : pas de payload JSON monolithique ; `DomainIdentity` conservée exactement ; liens rattachés à leur
   snapshot ; références non résolues conservées ; aucun réseau ; store reconstructible depuis les sources.

Périmètre : ports et stores. Hors périmètre : migrations (ADR-0184), activation (ADR-0143).

## Do's and Don'ts

### Do

- Ajouter une capacité de persistance comme port défini par son cas d'usage.
- Implémenter chaque port dans les deux stores, avec la même sémantique.
- Garder les optimisations propres à SQLite dans son adaptateur.

### Don't

- Ne pas faire dépendre `morpheus-domain` ni `morpheus-application` de `com.morpheus.store..`, ni du pilote SQLite.
- Ne pas construire de store concret dans `morpheus-api` ou `morpheus-mcp` hors des racines nommées.
- Ne pas imposer de base de graphe ni de serveur de base.
- Ne pas promettre un usage serveur à plusieurs écrivains.
- Ne pas engager un second backend persistant sans critère rempli et sans ADR dédié.

## Consequences

### Positive

- Installation minimale : un fichier local, sauvegardable, sans service externe.
- Le backend se remplace, et les services se testent en mémoire.
- L'absence d'un second backend est un choix, pas une dette.

### Negative

- Une couche et un mapping de plus, et un schéma relationnel à migrer.
- SQLite convient mal à une forte concurrence d'écriture ; certaines traversées seraient plus naturelles en graphe.
- Le driver embarque du code natif.

### Risks

- Des ports réduits au plus petit dénominateur commun : les concevoir depuis les cas d'usage, avec des capacités
  explicites.
- Un fichier local corrompu : transactions, sauvegarde, contrôle d'intégrité, reconstruction depuis les sources.
- Le driver natif : tests Windows et Linux, version verrouillée.

### Réversibilité

Ajouter un backend demande d'implémenter tous les ports et de passer la suite de contrat ; domaine et services ne
changent pas. Déplacer les données reste coûteux : elles se reconstruisent depuis les sources, sauf l'historique publié
et les données locales absentes des sources.

## Compliance and Enforcement

### Automated Enforcement

- Règle Archgate `DATA-0182-isoler-la-persistance-derriere-des-ports-avec-sqlite-pour-backend.rules.ts` :
  `inner-layers-do-not-declare-sqlite`.
- `LayerDependencyTest` (`morpheus-architecture-tests`) : ni `domain` ni `application` ne dépendent d'un store.
- `AdapterCompositionRootArchitectureTest` et `SqliteConnectionScopeUseArchitectureTest`
  (`morpheus-architecture-tests`) : racines nommées et construction des stores d'une opération.
- `SpecificationKnowledgeStoreContractTest`, `BusinessContentQueryBackendParityTest`,
  `TraceabilityRelationFilterParityTest`, `PortfolioPersistenceParityTest`, `SavedViewPersistenceParityTest` et
  `PolicyPersistenceParityTest` (`morpheus-architecture-tests`) : même comportement des deux stores.
- `D2RepositoryHardeningArchitectureTest` (`morpheus-architecture-tests`) : version de `sqlite-jdbc` épinglée.

### Manual Enforcement

- La revue vérifie la signature des ports (ni langage de requête, ni type de driver) et l'absence d'un second backend.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 5.5, stores](../arc42/05-vue-blocs.md),
  [section 11, risques et dette](../arc42/11-risques-dette.md).
- Étude ou PR : [VALIDATION_M0](../../project/validation/VALIDATION_M0.md),
  [registre des risques](../risks/register.md).
- Remplace : [ADR-0003](../../project/history/adr/DATA-0003-specification-knowledge-store.md),
  [ADR-0018](../../project/history/adr/DATA-0018-sqlite-initial-persistent-store.md) · Remplacé par : —
- Voir aussi : [ADR-0184](DATA-0184-versionner-le-schema-sqlite-apres-copie-de-la-base.md) (migrations),
  [ADR-0162](ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md) (racines de composition),
  [ADR-0159](BE-0159-database-work-runs-on-a-bounded-pool-of-platform-threads.md) (travail en base).
