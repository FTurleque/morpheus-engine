---
id: BE-0151
title: "Une page parle un seul vocabulaire, et un journal est conservé et lu par pages"
domain: backend
rules: false
---

# Une page parle un seul vocabulaire, et un journal est conservé et lu par pages

## Context

Plusieurs réponses de `morpheus-mcp` et de `morpheus-api` sont des pages. Construites à la main, elles dérivent : une
même collection nomme différemment le même total selon le transport, ou omet `offset` et `limit` d'un côté. Une page
posée à plat parmi les compteurs d'une réponse rend `items` ambigu.

D'autres collections ne décroissent jamais : la lignée des versions d'un projet, l'audit des policies, les versions d'un
pack, les révisions d'une vue enregistrée, l'audit des mutations de cycle de vie, les archives de synchronisation.
Rendue entière, une telle collection finit par dépasser le cadre MCP (`MCP_RESPONSE_TOO_LARGE`, ADR-0106) ou la réponse
amont admise par le serveur remote (`MorpheusRemoteHttpServer.MAX_PROXY_RESPONSE_BYTES`,
`502 UPSTREAM_RESPONSE_TOO_LARGE`), sans recours.

### Critères de décision

1. Une collection croissante reste lisible en entier, quelle que soit sa taille. Ce critère prime.
2. Un client lit le même vocabulaire sur tous les transports.
3. Le produit ne perd aucune preuve qu'il a consignée.

### Alternatives

Étudiées à l'époque de la décision :

- **Renommer à plat `specificationCount` en `totalMatches`** — illisible au milieu des compteurs voisins.
- **Fabrique de page dans `morpheus-application`** — ferait entrer de la mise en forme de réponse dans les cas d'usage,
  et changerait la forme des réponses à plat.
- **Règle ArchUnit** — le bytecode ne montre pas le nom d'une clé de map.
- **Curseur (`?after=…`)** — plus fidèle à un ajout seul, mais une troisième forme de page.
- **Second vocabulaire, ou clé `count`** — la copie qui dérive.
- **Borner la lignée côté domaine** — la rétention `KEEP_ALL_PUBLISHED` est une décision ; seule la restitution est en
  cause.
- **Trier l'audit par `ORDER BY at, id`** — l'ordre du texte de `at` n'est pas chronologique quand le nombre de
  décimales varie.
- **Barrer les journaux sans lecteur au lieu de les paginer** — la lecture entière resterait sur le port, en attente de
  son prochain appelant.
- **Purger un journal** — c'est une décision sur ce que le produit garde comme preuve, pas un correctif.

### Pages servies

- `get_current_specification` rend `specifications: { offset, limit, totalMatches, hasMore, items }` ; ses compteurs non
  paginés (`requirementCount`, `scenarioCount`, `changeCount`, `acceptanceCriterionCount`) restent à côté.
- Les orthographes concurrentes du total sont `specificationCount`, `totalCount`, `totalItems`, `totalResults`, `total`
  et `count`.
- Une page lue pendant qu'un élément s'ajoute peut glisser ; `totalMatches`, rendu à chaque page, le montre. Sur
  `GET /api/v1/projects/{projectId}/versions`, une publication s'ajoute en fin et ne décale aucune page lue.
- `list_policy_pack_versions` et `list_saved_view_versions` découpent par `PagedEnvelope.slice` une liste lue en
  entier : la borne limite la réponse, pas la lecture. Paginer aussi `GET /api/v1/policy-packs/{id}/versions`,
  `GET /api/v1/saved-views/{id}/versions`, `policy pack versions` et `views versions` change un contrat public et reste
  à décider.

### Journaux au store

| Journal | Port | Page et ordre |
|---|---|---|
| `policy_audit` | `PolicyPackStore.listAudit` | `PolicyAuditPage`, par `at_key` (instant en texte de largeur fixe) puis identifiant |
| `change_lifecycle_mutation_audit` | `ChangeLifecycleMutationStore.listAudit` | `ChangeLifecycleMutationAuditPage`, par révision puis identité de mutation |
| `sync_source_archives` | `SyncStateStore.listArchives` | `SourceArchivePage`, par `archived_key` (même format), chemin, raison et empreinte |

L'audit des policies est servi par `get_policy_audit`, `GET /api/v1/policy-packs/{id}/audit` et `policy audit`. Aucune
surface publique ne lit les deux autres. Les archives restent écrites : elles prouvent qu'une source a disparu.

### Exemption d'un outil MCP

Un outil servi par le câblage par défaut déclare `offset` et `limit`, ou figure dans une liste d'exemptions avec sa
raison : `ONE_RESULT`, `BOUNDED_IN_COUNT` ou `UNBOUNDED_ACKNOWLEDGED`. Une borne en nombre d'éléments ne promet rien de
la taille d'une réponse. `PageArguments` lit ses bornes dans `MorpheusMcpToolCatalog`.

## Decision

**Statut : acceptée (2026-10-28).** Responsable : mainteneur du dépôt.

Toute page porte les mêmes clés, et toute collection en ajout seul se lit par pages : sa taille ne peut plus la rendre
illisible.

1. **Vocabulaire** : exactement cinq clés, dans cet ordre : `offset`, `limit`, `totalMatches`, `hasMore`, `items`, sur
   tous les transports. Les identifiants précèdent la page sans réutiliser ses clés ; aucune orthographe concurrente du
   total.
2. **Page embarquée** : l'objet porté par la clé qui nomme sa collection, sans répéter les identifiants de l'objet
   englobant.
3. **Fabrique** : `PagedEnvelope` existe une fois dans `morpheus-mcp` et une fois dans `morpheus-api`, de même code au
   nom de package près, jamais dans `morpheus-application`. Aucune autre source de production de ces modules n'écrit
   `"totalMatches"` ou `"hasMore"`.
4. **Collection en ajout seul** : lue par page, dans un ordre total et stable, sans curseur, arguments validés avant la
   lecture.
   - La lignée d'un projet va du plus ancien au plus récent.
   - Les trois journaux sont paginés au store, dans un ordre qu'un index suit ; aucun port n'en offre de lecture
     entière.
   - Un outil MCP sur une collection croissante prend une page, et son schéma publie les bornes exactes de son handler
     (`PageArguments.MAX_LIMIT` = `PageRequest.MAX_LIMIT`) ; sinon il est exempté avec sa raison.
5. **Découpées en mémoire** : les versions d'un pack et les révisions d'une vue sont paginées sur MCP seulement ; HTTP
   et la CLI les rendent entières.
6. **Conservation** : un journal vit autant que la base. Aucune instruction du produit ne supprime de `policy_audit`,
   `change_lifecycle_mutation_audit` ni `sync_source_archives`.

Périmètre : `morpheus-mcp`, `morpheus-api`, CLI, ports et stores des journaux. Hors périmètre : le journal d'accès
distant (ADR-0188).

## Do's and Don'ts

### Do

- Construire toute page par `PagedEnvelope`.
- Garder les deux copies de `PagedEnvelope` identiques au nom de package près.
- Donner `offset` et `limit` à tout outil MCP sur une collection croissante, ou l'exempter avec sa raison.
- Paginer au store un journal qu'une surface lit, dans un ordre que la base peut suivre.

### Don't

- Ne pas écrire `"totalMatches"` ou `"hasMore"` à la main hors des fabriques.
- Ne pas trier l'audit des policies sur le texte de `at`.
- Ne pas déclarer sur un port de journal, ni sur un store qui l'implémente, une méthode qui rend une collection
  d'enregistrements du journal.
- Ne pas introduire de purge sans une taille mesurée qui pose un problème réel, ou une obligation écrite, et une
  décision qui remplace celle-ci.

## Consequences

### Positive

- Un client lit le même vocabulaire sur MCP et HTTP, et l'audit des policies sur les trois transports.
- La lecture d'un journal ne matérialise que la page demandée.

### Negative

- Une page profonde coûte plus : `OFFSET` parcourt l'index jusqu'au décalage, et la lignée d'un projet est parcourue en
  entier pour son total.
- Les valeurs par défaut et les maxima de `limit` diffèrent selon les familles d'outils ; seul le maximum partagé avec
  `PageRequest` est tenu.

### Risks

- La taille à laquelle les versions d'un pack ou les révisions d'une vue atteindraient la borne du proxy remote n'est
  pas mesurée.
- Un outil exempté sous `UNBOUNDED_ACKNOWLEDGED` peut dépasser le cadre MCP.
- La garde de vocabulaire ne voit ni une collection non paginée, ni une page sérialisée depuis un record d'application.

### Réversibilité

Les cinq clés et les paramètres de page sont un contrat public : les changer casse les clients MCP et HTTP. Un journal
purgé ne se restaure que depuis une sauvegarde.

## Compliance and Enforcement

### Automated Enforcement

- `PagedResponseVocabularyArchitectureTest` (`morpheus-architecture-tests`) : cinq clés dans l'ordre, deux copies
  identiques, aucune page à la main, aucune orthographe concurrente du total.
- `AppendOnlyJournalReadsArchitectureTest` (`morpheus-architecture-tests`) : aucun journal rendu entier, aucune
  instruction qui en supprime.
- `SourceArchiveOrderParityTest` et `ControlledLifecycleMutationContractTest` (`morpheus-architecture-tests`) : mêmes
  pages sur les deux stores ; `LocalVersionsHttpRoutesArchitectureTest` : lignée d'un projet.
- `GrowingCollectionToolsArePageableTest`, `GrowingCollectionToolsPagingTest` et `PageBoundsAgreementTest`
  (`morpheus-mcp`) : outils paginés ou exemptés, bornes du schéma égales à celles du handler, maxima égaux.
- `MorpheusApiHistoryContractTest` et `MorpheusPolicyAuditPagingHttpTest` (`morpheus-api`) ; `SqlitePolicyAuditPageTest`
  (`morpheus-store-sqlite`) : requête de page sans tri.

### Manual Enforcement

- La revue vérifie la raison d'une exemption ajoutée.

## References

- Changement OpenSpec : [page-the-two-remaining-journals](../../../openspec/changes/archive/2026-10-30-page-the-two-remaining-journals),
  spécification [append-only-journal-reads](../../../openspec/specs/append-only-journal-reads/spec.md).
- Vues arc42 : [section 8, interfaces et données](../arc42/08-concepts-transverses.md).
- Étude ou PR : [ADR-0106](BE-0106-inbound-bound-is-defensive-outbound-bound-is-a-defect.md), borne d'une trame ;
  [ADR-0123](ARCH-0123-vues-compactes-et-json-canonique.md), JSON canonique ;
  [ADR-0124](ARCH-0124-qualite-findings-et-faits-tri-etat.md), ce qui n'est pas observé ;
  [ADR-0192](ARCH-0192-lectures-et-recherche-ordonnee-sur-le-snapshot-publie.md), lectures du snapshot publié ; ADR-0184, copie
  de la base ; `contracts/public-surfaces.tsv`.
- Remplace : [ADR-0131](../../project/history/adr/0131-pagination-des-collections-et-journaux.md) · Remplacé par : —
