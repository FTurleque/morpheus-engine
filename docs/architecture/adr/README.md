# ADR — MORPHEUS

Ce répertoire est le registre unique des **Architecture Decision Records** de MORPHEUS, à l'emplacement que prévoit
arc42 (section 9, [`../arc42/09-decisions.md`](../arc42/09-decisions.md)). Archgate le lit directement
(`.archgate/config.json`, `paths.adrs`) ; la fiche d'usage est [`../../developer/ARCHGATE.md`](../../developer/ARCHGATE.md).

Une ADR dépendante d'une hypothèse technique n'est acceptée qu'après preuve. Une ADR acceptée n'est jamais supprimée :
elle est clarifiée sans changer de sens, ou remplacée par une ADR consolidée qui porte toute la décision en vigueur ;
l'ancienne rejoint l'[archive](../../project/history/adr/README.md), que ni cet index ni Archgate ne lisent.

## Statuts

- **Proposée** : décision candidate ;
- **Acceptée** : décision validée ;
- **Acceptée avec contraintes** : décision validée sous conditions ;
- **Remplacée** : supersédée ;
- **Rejetée** : option étudiée puis non retenue.

## Format

Chaque ADR suit le format Archgate ([ADR-0132](../../project/history/adr/GEN-0132-tenir-le-registre-d-adr-au-format-archgate.md)) :

- fichier `{PRÉFIXE}-{NNNN}-{slug}.md`, préfixe du domaine (`architecture` → `ARCH`, `backend` → `BE`, `data` →
  `DATA`, `general` → `GEN`, `security` → `SEC`), numéro à quatre chiffres unique dans le registre et l'archive, pris
  à la suite du plus haut numéro attribué, jamais renuméroté ;
- en-tête YAML en ligne 1 (`id`, `title`, `domain`, `rules`, `files` facultatif), titre `#` égal au `title`, repris
  tel quel dans la ligne d'index ;
- statut et date dans le corps (`- Statut : **…**`) ;
- sections `Context`, `Decision`, `Do's and Don'ts`, `Consequences`, `Compliance and Enforcement`, `References`, en
  français, au présent ;
- une règle Archgate éventuelle à côté de son ADR (`{même nom}.rules.ts`), pour une contrainte qu'aucun test
  d'architecture ne tient.

Le texte cite une décision sous la forme `ADR-NNNN`. Gabarit : [`gabarit/template.md`](gabarit/template.md).

## Quand écrire un ADR

Un ADR mémorise une décision d'architecture **durable, en vigueur et coûteuse à inverser**. Avant d'en écrire un,
répondre « oui » aux trois questions — un seul « non » suffit, ce n'est pas un ADR :

1. **Décision** : fixe-t-il un choix entre plusieurs options réelles ?
2. **Portée et durée** : contraint-il durablement plusieurs modules, une surface publique (CLI, MCP, HTTP), un format
   persisté, un modèle de confiance ou de sécurité, la toolchain ou la livraison ?
3. **Coût du retour arrière** : l'inverser casserait-il des données, des contrats, des garanties de sécurité ou une
   part importante du code ?

| Ce n'est pas un ADR | Où l'écrire |
|---|---|
| état d'un jalon, preuve de qualification, SHA, mesure datée | `docs/project/validation/`, `docs/project/audits/` |
| plan, backlog, ordre de travail | `docs/project/roadmap/`, changement OpenSpec |
| exigence et scénarios d'un comportement | spécifications OpenSpec |
| étude, comparaison, option sans décision | `docs/project/research/` |
| description d'un mécanisme, mode d'emploi | `docs/developer/` ou `docs/user/` |
| convention locale, nommage, style | `.claude/rules/` ou un test d'architecture |
| correctif, fonctionnalité, classe | le commit et la PR |

Un ADR existant qui couvre le sujet se cite ou se clarifie ; une décision modifiée en partie se consolide dans un
nouvel ADR qui remplace les précédents. Le cycle de vie complet est dans `.claude/rules/adr.md`.

# Index

| ADR | Décision | Statut |
|---|---|---|
| [ADR-0003](../../project/history/adr/DATA-0003-specification-knowledge-store.md) | Isoler la persistance derrière `SpecificationKnowledgeStore` | **Acceptée** |
| [ADR-0004](../../project/history/adr/SEC-0004-local-first-no-llm-core.md) | Le cœur MORPHEUS est local-first et ne dépend d'aucun LLM | **Acceptée** |
| [ADR-0007](../../project/history/adr/ARCH-0007-cross-engine-integration.md) | Les intégrations cross-engine utilisent des contrats explicites et découplés | **Acceptée** |
| [ADR-0008](../../project/history/adr/SEC-0008-read-first-write-capability.md) | Le cœur MORPHEUS est read-first ; l'écriture est une capacité séparée | **Acceptée** |
| [ADR-0011](BE-0011-provider-capability-negotiation.md) | Sélectionner les providers par capacités et non par type de source uniquement | **Acceptée** |
| [ADR-0018](../../project/history/adr/DATA-0018-sqlite-initial-persistent-store.md) | Utiliser SQLite comme backend persistant initial derrière `SpecificationKnowledgeStore` | **Acceptée avec contraintes** |
| [ADR-0019](../../project/history/adr/GEN-0019-maven-coordinates-java-namespace.md) | Stabiliser les coordonnées Maven et le namespace Java de MORPHEUS | **Acceptée** |
| [ADR-0020](../../project/history/adr/BE-0020-workspace-root-resolution.md) | Résoudre la racine de workspace sans dépendance Git obligatoire | **Acceptée** |
| [ADR-0021](../../project/history/adr/DATA-0021-sqlite-schema-migrations-foundation.md) | Versionner le schéma SQLite par migrations explicites et minimales | **Acceptée** |
| [ADR-0028](BE-0028-unified-provider-read-contract.md) | Contrat de lecture provider unifié et résultats partiels explicites | **Acceptée** |
| [ADR-0035](../../project/history/adr/BE-0035-explicit-requirement-delta-application-and-promotion.md) | Séparer explicitement application, promotion et activation des RequirementDelta | **Acceptée** |
| [ADR-0036](../../project/history/adr/DATA-0036-published-history-comparison-and-logical-rollback.md) | Historique publié, comparaison de snapshots et rollback logique | **Acceptée** |
| [ADR-0038](../../project/history/adr/DATA-0038-snapshot-scoped-traceability-persistence.md) | Persistance de traçabilité snapshot-scoped | **Acceptée** |
| [ADR-0039](../../project/history/adr/BE-0039-deterministic-traceability-derivation.md) | Dérivation déterministe de la traçabilité depuis le modèle normalisé | **Acceptée** |
| [ADR-0040](../../project/history/adr/BE-0040-bounded-deterministic-traceability-traversal.md) | Traversée bornée et déterministe de la traçabilité | **Acceptée** |
| [ADR-0059](../../project/history/adr/GEN-0059-stable-local-cli-contract.md) | Contrat CLI local stable, scriptable et explicite | **Acceptée** |
| [ADR-0062](../../project/history/adr/ARCH-0062-official-java-mcp-sdk-and-native-stdio.md) | Java MCP SDK officiel et transport STDIO natif | **Acceptée** |
| [ADR-0063](../../project/history/adr/ARCH-0063-read-only-mcp-tool-contract.md) | Catalogue MCP read-only et sémantique explicite | **Acceptée** |
| [ADR-0065](ARCH-0065-jdk-httpserver-local-api.md) | JDK HttpServer pour l'API locale | **Acceptée** |
| [ADR-0066](ARCH-0066-versioned-http-api-contract.md) | Contrat HTTP `/api/v1` et erreurs JSON stables | **Acceptée** |
| [ADR-0075](../../project/history/adr/ARCH-0075-morpheus-intent-vs-nexus-technical-context.md) | Séparer l'intention MORPHEUS du contexte technique NEXUS | **Acceptée** |
| [ADR-0081](DATA-0081-first-class-acceptance-verification-evidence.md) | AcceptanceCriterion et VerificationStatus first-class | **Acceptée** |
| [ADR-0082](DATA-0082-explicit-constraint-semantics-and-blocking-policy.md) | Sémantique explicite des contraintes et politique de blocage | **Acceptée** |
| [ADR-0083](../../project/history/adr/BE-0083-controlled-lifecycle-write-operations.md) | Mutations lifecycle contrôlées, CAS, idempotency et audit | **Acceptée** |
| [ADR-0084](ARCH-0084-provider-neutral-multi-provider-composition.md) | Composition multi-provider provider-neutral, déterministe et explicable | **Acceptée** |
| [ADR-0085](../../project/history/adr/GEN-0085-predeclared-performance-budgets-and-deterministic-large-fixtures.md) | Budgets de performance pré-déclarés et fixtures larges déterministes | **Acceptée** |
| [ADR-0087](../../project/history/adr/SEC-0087-local-first-operability-and-secure-diagnostic-defaults.md) | Opérabilité local-first et diagnostics sûrs par défaut | **Acceptée** |
| [ADR-0088](../../project/history/adr/GEN-0088-product-release-installation-and-persistent-data-separation.md) | Product release, installation and persistent-data separation | **Acceptée** |
| [ADR-0089](GEN-0089-production-integrity-surface-convergence.md) | Production integrity and public-surface convergence | **Acceptée** |
| [ADR-0091](../../project/history/adr/DATA-0091-multi-project-portfolio-intelligence.md) | Multi-project portfolio intelligence | **Acceptée** |
| [ADR-0092](ARCH-0092-provider-neutral-query-dsl-saved-views-reporting.md) | Provider-neutral query DSL, saved views and reporting | **Acceptée** |
| [ADR-0093](ARCH-0093-provider-neutral-policy-packs-governance-automation.md) | Provider-neutral policy packs and governance automation | **Acceptée** |
| [ADR-0094](SEC-0094-optional-team-remote-server-mode.md) | Optional team / remote server mode | **Acceptée** |
| [ADR-0095](ARCH-0095-evidence-backed-assisted-reasoning.md) | Evidence-backed assisted reasoning | **Acceptée** |
| [ADR-0096](GEN-0096-conservative-native-mcp-client-integration.md) | Intégration conservatrice des clients MCP natifs | **Acceptée** |
| [ADR-0100](../../project/history/adr/SEC-0100-identity-audit-is-evidence-not-authority.md) | L'audit d'identités est une preuve, pas une autorité | **Acceptée** |
| [ADR-0102](BE-0102-mcp-failure-contract-is-one-rule.md) | Le contrat d'échec MCP est une règle unique, pas une convention par outil | **Acceptée** |
| [ADR-0105](SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md) | Pas de coffre de secrets : MORPHEUS ne stocke aucun secret réutilisable, et le seul qu'il lit vient de l'environnement | **Acceptée** |
| [ADR-0106](BE-0106-inbound-bound-is-defensive-outbound-bound-is-a-defect.md) | Une borne entrante est défensive, une borne sortante est un défaut interne | **Acceptée** |
| [ADR-0110](../../project/history/adr/DATA-0110-a-copy-is-kept-before-the-schema-advances.md) | Une copie de la base est conservée avant que son schéma n'avance, et sans elle la migration n'a pas lieu | **Acceptée** |
| [ADR-0115](ARCH-0115-the-operational-runtime-is-a-value-the-launcher-hands-on.md) | Le runtime opérationnel est une valeur que le lanceur remet ; le parallélisme JUnit en dépend | **Acceptée** |
| [ADR-0118](ARCH-0118-tracabilite-typee-et-taxonomie-controlee.md) | Tracer par des liens typés selon une taxonomie contrôlée | **Acceptée** |
| [ADR-0119](BE-0119-cycle-de-vie-des-changements-et-transition-tri-etat.md) | Évaluer le cycle de vie d'un changement par une machine d'état canonique et une transition tri-état | **Acceptée** |
| [ADR-0121](ARCH-0121-modele-normalise-neutre-vis-a-vis-des-providers.md) | Normaliser le contenu des providers sans temporalité ni effet appliqué | **Acceptée** |
| [ADR-0123](ARCH-0123-vues-compactes-et-json-canonique.md) | Vues compactes typées et JSON canonique | **Acceptée** |
| [ADR-0124](ARCH-0124-qualite-findings-et-faits-tri-etat.md) | Findings de qualité explicables et faits tri-état | **Acceptée** |
| [ADR-0125](../../project/history/adr/DATA-0125-detection-de-changement-des-sources.md) | Détecter les changements de source par inventaire SHA-256, reconstruire en entier en cas de doute | **Acceptée** |
| [ADR-0127](../../project/history/adr/GEN-0127-un-launcher-natif-unique.md) | Un launcher natif unique pour la CLI, le serveur MCP STDIO et l'API HTTP | **Acceptée** |
| [ADR-0128](../../project/history/adr/ARCH-0128-pairs-minos-et-nexus-par-mcp-stdio.md) | MINOS et NEXUS sont des pairs optionnels, lancés à la demande par MCP STDIO | **Acceptée** |
| [ADR-0129](../../project/history/adr/SEC-0129-plugins-provider-code-de-confiance-hors-processus.md) | Un plugin provider est du code de confiance, sondé hors du processus MORPHEUS | **Acceptée** |
| [ADR-0130](../../project/history/adr/BE-0130-contrat-des-options-de-la-cli.md) | Une invocation de la CLI est validée avant tout effet, et son code de sortie dit ce qui a été observé | **Acceptée** |
| [ADR-0132](../../project/history/adr/GEN-0132-tenir-le-registre-d-adr-au-format-archgate.md) | Tenir le registre d'ADR au format Archgate, à l'emplacement arc42 | **Acceptée** |
| [ADR-0133](GEN-0133-toolchain-java-21-et-maven-wrapper.md) | Toolchain de build : Java 21 et Maven par Wrapper épinglé | **Acceptée** |
| [ADR-0134](../../project/history/adr/GEN-0134-distribution-native-autonome.md) | Distribution native autonome, sans image de conteneur | **Acceptée** |
| [ADR-0135](../../project/history/adr/ARCH-0135-domaine-propre-et-neutralite-multi-provider.md) | Le domaine appartient à MORPHEUS, et sa neutralité se prouve sur plusieurs providers | **Acceptée** |
| [ADR-0136](ARCH-0136-etat-temporel-et-occurrences-versionnees.md) | L'état temporel est une donnée normalisée, portée par des occurrences versionnées | **Acceptée** |
| [ADR-0137](ARCH-0137-lectures-et-recherche-sur-le-snapshot-publie.md) | Lectures métier et recherche sur le snapshot publié | **Acceptée** |
| [ADR-0138](../../project/history/adr/ARCH-0138-analyse-de-changement-derivee-et-bornee.md) | Analyse de changement dérivée, déterministe et bornée | **Acceptée** |
| [ADR-0139](../../project/history/adr/ARCH-0139-frontiere-morpheus-jarvis-en-lecture-seule.md) | Frontière MORPHEUS / JARVIS : un contrat machine en lecture seule | **Acceptée** |
| [ADR-0141](DATA-0141-contenu-metier-par-snapshot.md) | Contenu métier persisté par snapshot en tables typées | **Acceptée** |
| [ADR-0142](DATA-0142-references-externes.md) | Références externes : persistées par snapshot, résolues sur demande, observées sans mutation | **Acceptée** |
| [ADR-0143](DATA-0143-snapshots-versionnes-et-concurrence-bornee.md) | Snapshots versionnés, activation atomique, récupération et concurrence bornées | **Acceptée** |
| [ADR-0144](DATA-0144-publication-complete-cli-et-http.md) | Publication complète d'un snapshot, en CLI comme en HTTP | **Acceptée** |
| [ADR-0145](../../project/history/adr/BE-0145-ressource-de-pair-mcp-designee-explicitement.md) | Une ressource d'un pair MCP se désigne explicitement, sans heuristique ni mutation du pair | **Acceptée** |
| [ADR-0146](BE-0146-journal-operationnel-slf4j-et-fichier-borne.md) | Journal opérationnel : un seul binding SLF4J, un fichier borné à la demande | **Acceptée** |
| [ADR-0149](ARCH-0149-une-commande-et-un-outil-sont-servis-par-une-classe-de-capacite.md) | Une commande CLI et un outil MCP sont servis par une classe de capacité ; un dispatcher ne tient aucun cas d'usage | **Acceptée** |
| [ADR-0150](ARCH-0150-ce-que-le-coeur-applicatif-peut-toucher.md) | Le cœur applicatif touche le disque local par des classes nommées, et jamais le réseau | **Acceptée** |
| [ADR-0151](BE-0151-pagination-des-collections-et-journaux.md) | Une page parle un seul vocabulaire, et un journal est conservé et lu par pages | **Acceptée** |
| [ADR-0162](ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md) | Les transports sont des racines de composition nommées, les paquets sont sans cycle hors une paire bornée, et une décision sur une valeur du domaine est écrite sur son type | **Acceptée** |
| [ADR-0155](ARCH-0155-un-role-est-un-paquet-et-une-liste-de-classes-declare-sa-sorte.md) | Un rôle de l'adaptateur HTTP est un paquet, et toute liste de classes de production d'un test d'architecture déclare sa sorte | **Acceptée** |
| [ADR-0157](SEC-0157-aucun-contenu-n-est-lu-a-travers-un-lien-ni-hors-de-l-espace-de-travail.md) | Aucun contenu de l'espace de travail n'est lu à travers un lien symbolique ni hors de sa frontière | **Acceptée** |
| [ADR-0158](../../project/history/adr/ARCH-0158-le-runtime-du-store-sqlite-est-public-pour-son-adaptateur-seulement.md) | Le runtime du store SQLite est public pour son adaptateur seulement, et sa surface ne fait que rétrécir | **Acceptée** |
| [ADR-0159](BE-0159-database-work-runs-on-a-bounded-pool-of-platform-threads.md) | Le travail sur la base s'exécute sur un pool borné de threads plateforme | **Acceptée** |
| [ADR-0164](../../project/history/adr/SEC-0164-les-releases-windows-restent-non-signees-tant-qu-aucun-certificat-sans-cout-n-est-accessible.md) | Les releases Windows restent non signées tant qu'aucun certificat sans coût n'est accessible, et leur provenance est la somme SHA-256 et l'attestation | **Acceptée** |
| [ADR-0165](ARCH-0165-une-technologie-sortie-du-coeur-entre-dans-un-module-de-transport-qui-tient-sa-propre-table.md) | Une technologie sortie du cœur entre dans un module de transport, qui tient sa propre table des classes qui l'atteignent | **Acceptée** |
| [ADR-0167](../../project/history/adr/GEN-0167-deux-echelles-de-couverture-un-seuil-par-module-tenu-dans-une-bande-et-le-credit-emprunte.md) | Deux échelles de couverture sur une population commune, un seuil propre à chaque module tenu dans une bande sous sa mesure, et le crédit qu'un module emprunte à ses voisins | **Acceptée** |
| [ADR-0168](DATA-0168-identite-de-domaine-generee-dans-l-ordre.md) | Identité de domaine : opaque, UUIDv7 générée dans l'ordre par processus, distincte du locator, persistée par clé scopée par provider | **Acceptée** |
| [ADR-0169](ARCH-0169-openspec-provider-de-reference-et-schemas-qui-derivent-de-spec-driven.md) | OpenSpec comme premier provider de référence, lu sous spec-driven ou sous un schéma qui déclare en dériver, sans verrouillage du domaine | **Acceptée** |
| [ADR-0170](SEC-0170-the-remote-server-bounds-a-connection-before-and-after-its-request.md) | La façade remote borne une connexion avant sa requête et pendant sa réponse | **Acceptée** |
| [ADR-0171](SEC-0171-l-api-locale-ne-sert-que-le-compte-qui-la-lance.md) | L'API locale ne sert que le compte qui la lance : une capacité par processus, publiée dans un fichier privé | **Acceptée** |
| [ADR-0172](../../project/history/adr/SEC-0172-the-remote-access-journal-keeps-writes-in-a-retention-reads-cannot-rotate.md) | Le journal d'accès distant garde les écritures dans une rétention que les lectures ne font pas tourner | **Acceptée** |
| [ADR-0173](SEC-0173-plugin-provider-code-de-confiance-launcher-porte-le-sdk.md) | Un plugin provider est du code de confiance, sondé hors du processus MORPHEUS ; le launcher porte le SDK | **Proposée** |
| [ADR-0174](BE-0174-la-racine-d-un-workspace-est-le-chemin-fourni-par-l-appelant.md) | La racine d'un workspace est le chemin fourni par l'appelant, sans découverte | **Proposée** |
| [ADR-0175](DATA-0175-detection-de-changement-des-sources-sans-watcher.md) | Détecter les changements de source par inventaire SHA-256, reconstruire en entier en cas de doute | **Proposée** |
| [ADR-0176](DATA-0176-historique-publie-lecture-comparaison-et-publication-complete-seule.md) | Historique publié : lecture et comparaison, la baseline ne change que par publication complète et activation | **Proposée** |
| [ADR-0177](ARCH-0177-le-runtime-du-store-sqlite-ne-depend-de-son-adaptateur-que-par-des-aretes-listees.md) | Le runtime du store SQLite est public pour son adaptateur seulement, sa surface ne fait que rétrécir, et il ne dépend de l'adaptateur que par des arêtes listées | **Proposée** |
| [ADR-0178](ARCH-0178-un-projet-porte-le-provider-avec-lequel-il-est-enregistre-et-seul-le-cablage-du-processus-construit-un-provider.md) | Un projet porte le provider avec lequel il est enregistré, et seul le câblage du processus construit un provider | **Proposée** |

Les preuves de qualification de chaque jalon sont dans [`../../project/validation/`](../../project/validation/README.md).

# Contraintes actives principales

```text
domain/application -X-> provider/store/cli/mcp/api/integration
API -X-> CLI/MCP/integration
provider-specific types -X-> domain/application contracts
plugin discovery != plugin activation
DomainIdentity != EntityVersionId != SourceLocator != ExternalReference
SpecificationVersion != KnowledgeSnapshot
PROPOSED never leaks into CURRENT
APPLY != PROMOTE != ACTIVATE
READ_CHANGES != WRITE_CHANGE
ALLOWED != applied
UNKNOWN != BLOCKED
precedence != provenance erasure
conflict != silent last-write-wins
cross-project identity != source path
portfolio membership != source ownership
traversal is bounded and explainable
DSL != SQL passthrough
saved view != materialized truth
export != mutation
constraint text != executable policy
policy recommendation != applied mutation
dry-run != mutation
local mode remains first-class
remote mode is opt-in
remote mode requires TLS + authentication
authentication != authorization
READ != WRITE != ADMIN
backup != live restore
facts != inference
inference != suggestion
heuristic != published fact
confidence is explicit and bounded
assisted output cites evidence
adapter discovery != adapter execution
adapter absence != MORPHEUS failure
adapter failure != fact loss
reasoning execution != lifecycle mutation
reasoning execution != policy override
surface parity != same transport shape
native MCP first
third-party client config mutation is opt-in
ownership is recorded, never guessed
uninstall is state-driven
manual client changes are preserved
```

# Principe de validation

```text
1. documenter l'invariant / ADR
2. implémenter le plus petit vertical slice
3. prouver le comportement par tests reproductibles
4. accepter l'ADR seulement après la preuve
5. exécuter le gate complet
6. mettre à jour roadmap + issue après validation
7. fusionner uniquement après respect des gates
8. réconcilier roadmaps/index après merge
```
