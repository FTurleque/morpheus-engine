# Architecture du code

Cette page oriente dans le code : les couches, le rôle de chaque module, les points d'entrée et le chemin d'une commande jusqu'à SQLite. Le dossier d'architecture complet est dans [`docs/architecture/`](../architecture/README.md) ; le pourquoi de chaque règle est dans le [registre des ADR](../architecture/adr/README.md).

## 1. Couches

```text
adaptateurs  ->  morpheus-application  ->  morpheus-domain
```

- `morpheus-domain` porte le modèle métier et ses règles. Il ne connaît ni base, ni protocole, ni format de fichier.
- `morpheus-application` porte les cas d'usage et déclare les ports, c'est-à-dire les interfaces dont ils ont besoin (`com.morpheus.application.store`, `com.morpheus.application.provider`…). Il ne connaît aucun adaptateur.
- Les adaptateurs implémentent ces ports ou appellent ces cas d'usage. Ils ne s'appellent pas entre eux ; `morpheus-cli` les assemble au démarrage du processus.

`morpheus-api` et `morpheus-mcp` ouvrent eux-mêmes un store SQLite pour chaque requête, par les seules classes que nomme l'[ADR-0162](../architecture/adr/ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md).

Ces règles sont exécutables : `LayerDependencyTest` tient les couches, `AdapterCompositionRootArchitectureTest` tient cette exception. Aucun type de MINOS, de NEXUS ni de JARVIS n'entre dans le code de MORPHEUS.

## 2. Modules

La liste suit le bloc `<modules>` du `pom.xml` racine, qui fait foi.

| Module | Rôle |
|---|---|
| `morpheus-domain` | modèle métier, identités, états et transitions |
| `morpheus-application` | cas d'usage et ports |
| `morpheus-provider-sdk` | contrat et hôte des plugins de provider externes |
| `morpheus-provider-testkit` | assertions réutilisables pour l'auteur d'un plugin |
| `morpheus-provider-reference` | plugin externe d'exemple |
| `morpheus-provider-openspec` | lecture des spécifications OpenSpec |
| `morpheus-provider-markdown` | lecture de Structured Markdown |
| `morpheus-provider-synthetic` | provider réservé aux vérifications |
| `morpheus-store-memory` | ports de persistance en mémoire |
| `morpheus-store-sqlite` | ports de persistance sur SQLite, migrations, sauvegarde |
| `morpheus-mcp-transport` | transport MCP STDIO borné, partagé par le serveur et les deux intégrations |
| `morpheus-integration-minos` | client optionnel de MINOS (références de code) |
| `morpheus-integration-nexus` | client optionnel de NEXUS (contexte technique) |
| `morpheus-mcp` | serveur MCP et ses outils |
| `morpheus-api` | serveur HTTP local et serveur HTTPS distant |
| `morpheus-cli` | exécutable `morpheus` : commandes et câblage du processus |
| `morpheus-architecture-tests` | règles d'architecture, contrats et gates |
| `morpheus-coverage-report` | rapport de couverture agrégé |

Le graphe des dépendances entre modules est dans la [vue des blocs](../architecture/arc42/05-vue-blocs.md).

## 3. Points d'entrée

| Pour lire… | Commencer par |
|---|---|
| le démarrage du processus et le choix du mode | `com.morpheus.cli.MorpheusMain` |
| une commande de la CLI | `com.morpheus.cli.command`, une classe par famille de commandes |
| le serveur MCP | `com.morpheus.mcp.server.MorpheusMcpServer` |
| un outil MCP | `com.morpheus.mcp`, une classe `Morpheus…McpTools` par famille |
| le serveur HTTP local | `com.morpheus.api.local.MorpheusHttpServer` |
| le serveur distant | `com.morpheus.api.remote.MorpheusRemoteHttpServer` |
| une route HTTP | `com.morpheus.api.routes` et `com.morpheus.api.transport.MorpheusHttpRouteTable` |
| la version du produit | `com.morpheus.application.product.ProductMetadata` |
| la correspondance entre commande, outil et route | [`contracts/public-surfaces.tsv`](../../contracts/public-surfaces.tsv) |

## 4. D'une commande jusqu'à SQLite

La recherche d'exigences prend le même chemin par les trois surfaces ; seule la première ligne change.

```mermaid
flowchart TB
    CLI["CLI : requirements find<br/>MorpheusRequirementCli"] --> RCLI[CliRuntime]
    MCP["MCP : find_requirements<br/>MorpheusRequirementMcpTools"] --> RMCP[MorpheusMcpRuntime]
    API["HTTP : GET …/requirements<br/>MorpheusRequirementsHttpRoutes,<br/>MorpheusRequirementQueryApiService"] --> RAPI[ApiRuntime]
    RCLI --> OP[SqliteOperationRuntime]
    RMCP --> OP
    RAPI --> OP
    OP --> SCOPE["SqliteConnectionScope<br/>une connexion par opération"]
    SCOPE --> DB[(morpheus.db)]
    CLI --> UC["RequirementQueryService<br/>morpheus-application"]
    MCP --> UC
    API --> UC
    UC -->|ports de lecture| OP
```

1. La classe de la commande, de l'outil ou de la route lit et vérifie les arguments.
2. Elle ouvre le runtime de sa surface. Tous les stores de l'opération partagent une seule connexion SQLite et une seule vérification de schéma, et le runtime les rend sous leur type de port.
3. Elle appelle le cas d'usage de `morpheus-application` avec ces ports. La logique est là, jamais dans la surface.
4. Elle met le résultat au format de sa surface et ferme le runtime, donc la connexion.

Une synchronisation ajoute la lecture des sources : le provider avec lequel le projet a été enregistré lit le workspace, puis l'application publie un nouveau snapshot. Ce parcours est décrit dans la [vue d'exécution](../architecture/arc42/06-vue-execution.md).

## 5. Socle des arguments de la CLI

Chaque sous-commande partage le même socle, dans `com.morpheus.cli.command` : `GlobalArgs` lit les options globales et le jeton de commande, `CommandOptions` analyse les options à partir de ce que la sous-commande déclare (options à une valeur, options répétées, drapeaux) et refuse de la même façon toute saisie mal formée, et `CliErrorLine` écrit la ligne d'erreur `MORPHEUS error [<code>]: <message>` et le texte d'un échec. Une sous-commande n'en garde pas de copie privée : `CliArgumentBaseArchitectureTest` et `CliOptionParsingRefusesUnknownOptionsTest` la refusent, et `CliOptionRefusalTableTest` exécute chaque saisie mal formée sur chaque sous-commande.

## 6. Coordonnées Maven et namespace Java

| Identité | Valeur |
|---|---|
| Produit | MORPHEUS |
| Dépôt | `morpheus-engine` |
| `groupId` Maven | `io.github.fturleque` |
| Artefact racine et distribution | `morpheus-engine` |
| Préfixe des modules Maven | `morpheus-` |
| Namespace Java racine | `com.morpheus` |

Le `groupId` et le package Java diffèrent parce qu'ils répondent à deux besoins. Le `groupId` dit qui publie : il
désigne le propriétaire GitHub, ne revendique aucun domaine DNS tiers et reste stable si le dépôt change de nom. Le
package dit de quel produit il s'agit, sans exposer GitHub, le dépôt, le backend ni un provider. Ont été écartés
`io.github.fturleque.morpheus` (verbeux, lié à l'hébergement), `com.morpheus.engine` (`engine` n'apporte rien au domaine)
et des packages sans racine commune comme `domain.*` (collisions).

Règles pour un nouveau module ou une nouvelle classe :

- `groupId` `io.github.fturleque`, `artifactId` préfixé par `morpheus-`, classes de production sous `com.morpheus` ;
- le nom du dépôt n'apparaît pas dans un package métier ;
- `com.morpheus.domain` ne contient aucun type SQLite ou JDBC ;
- HTTP et MCP exposent des DTO explicitement versionnés, jamais un nom de classe Java comme type public : le code interne
  se réorganise ainsi sans casser un protocole.

`LayerDependencyTest` tient les frontières de packages et `ModulePackageCorrespondenceTest` le paquet racine de chaque
module ; la revue vérifie le reste.

## 7. Où trouver le reste

| Sujet | Page |
|---|---|
| contexte, vue des blocs, vue d'exécution, déploiement | [dossier arc42](../architecture/README.md) |
| identité, snapshots, erreurs, concurrence | [concepts transverses](../architecture/arc42/08-concepts-transverses.md) |
| entités du modèle et leurs états | [modèle de domaine courant](reference/domain/CURRENT_MODEL.md) · [ADR-0119, cycle de vie d'un changement](../architecture/adr/BE-0119-cycle-de-vie-des-changements-et-transition-tri-etat.md) |
| ports de l'application et leurs implémentations | [ports courants](reference/contracts/CURRENT_PORTS.md) |
| surfaces | [API](API.md) · [MCP](MCP.md) · [référence CLI](../user/CLI.md) |
| MINOS, NEXUS, JARVIS et la composition de providers | [intégrations](INTEGRATIONS.md) |
| écrire un provider | [Provider SDK](PROVIDER_SDK.md) |
| construire et tester | [build et tests](BUILD_AND_TEST.md) |
