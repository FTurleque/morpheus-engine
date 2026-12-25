# ADR — MORPHEUS

Ce répertoire est le registre unique des **Architecture Decision Records** de MORPHEUS, à l'emplacement que prévoit
arc42 (section 9, [`../arc42/09-decisions.md`](../arc42/09-decisions.md)). Archgate le lit directement
(`.archgate/config.json`, `paths.adrs`) ; la fiche d'usage est [`../../developer/ARCHGATE.md`](../../developer/ARCHGATE.md).

Ce registre ne contient que des décisions en vigueur ou en attente d'arbitrage. Un ADR accepté n'est jamais supprimé :
son texte se clarifie sans changer de sens, ou un ADR consolidé le remplace, qui porte toute la décision en vigueur. Les
textes retirés sont dans l'[historique du projet](../../project/history/adr/README.md), que ni cet index ni Archgate ne
lisent.

## Statuts

- **Proposée** : décision candidate, qu'une personne doit encore accepter ;
- **Acceptée** : décision en vigueur ;
- **Remplacée** : un ADR plus récent porte la décision ; le texte est dans l'historique ;
- **Rejetée** : option étudiée puis non retenue ; le texte est dans l'historique ;
- **Reclassée** : le texte n'était pas une décision d'architecture ; son contenu vit dans `docs/developer/`.

Une décision qui dépend d'une hypothèse technique n'est acceptée qu'après preuve.

## Format

Chaque ADR suit la convention d'[ADR-0190](GEN-0190-tenir-le-registre-d-adr-avec-trois-gabarits.md) : fichier
`{PRÉFIXE}-{NNNN}-{slug}.md`, en-tête YAML, six sections dans un ordre fixe, statut et date en tête de `Decision`. Le
préfixe est celui du domaine : `ARCH` (architecture), `BE` (backend), `DATA` (données), `GEN` (général), `SEC`
(sécurité). Le texte cite une décision sous la forme `ADR-NNNN`.

Partir du gabarit le plus court qui suffit :

| Gabarit | Quand |
|---|---|
| [Light](gabarit/adr-light.md) | impact circonscrit, alternative simple |
| [Standard](gabarit/template.md) | plusieurs modules concernés ou plusieurs options sérieuses |
| [Extended](gabarit/adr-extended.md) | migration difficile à inverser ou risque majeur |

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
| [ADR-0028](BE-0028-unified-provider-read-contract.md) | Contrat de lecture provider unifié et résultats partiels explicites | **Acceptée** |
| [ADR-0065](ARCH-0065-jdk-httpserver-local-api.md) | JDK HttpServer pour l'API locale | **Acceptée** |
| [ADR-0066](ARCH-0066-versioned-http-api-contract.md) | Contrat HTTP `/api/v1` et erreurs JSON stables | **Acceptée** |
| [ADR-0081](DATA-0081-first-class-acceptance-verification-evidence.md) | Faire du critère d'acceptation et de son état de vérification des entités de première classe | **Acceptée** |
| [ADR-0082](DATA-0082-explicit-constraint-semantics-and-blocking-policy.md) | Sémantique explicite des contraintes et politique de blocage | **Acceptée** |
| [ADR-0084](ARCH-0084-provider-neutral-multi-provider-composition.md) | Composition multi-provider provider-neutral, déterministe et explicable | **Acceptée** |
| [ADR-0089](GEN-0089-production-integrity-surface-convergence.md) | Garder l'intégrité du produit et faire converger ses surfaces publiques | **Acceptée** |
| [ADR-0092](ARCH-0092-provider-neutral-query-dsl-saved-views-reporting.md) | Interroger, sauvegarder et exporter par un langage de requête neutre et borné | **Acceptée** |
| [ADR-0093](ARCH-0093-provider-neutral-policy-packs-governance-automation.md) | Automatiser la gouvernance par des policy packs déclaratifs, versionnés et neutres | **Acceptée** |
| [ADR-0094](SEC-0094-optional-team-remote-server-mode.md) | Le serveur d'équipe est un mode distant optionnel, en TLS, authentifié et à rôles | **Acceptée** |
| [ADR-0095](ARCH-0095-evidence-backed-assisted-reasoning.md) | Raisonner avec assistance sans jamais confondre un fait et une inférence | **Acceptée** |
| [ADR-0096](GEN-0096-conservative-native-mcp-client-integration.md) | Intégration conservatrice des clients MCP natifs | **Acceptée** |
| [ADR-0102](BE-0102-mcp-failure-contract-is-one-rule.md) | Le contrat d'échec MCP est une règle unique, pas une convention par outil | **Acceptée** |
| [ADR-0105](SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md) | Pas de coffre de secrets : MORPHEUS ne stocke aucun secret réutilisable, et le seul qu'il lit vient de l'environnement | **Acceptée** |
| [ADR-0106](BE-0106-inbound-bound-is-defensive-outbound-bound-is-a-defect.md) | Une borne entrante est défensive, une borne sortante est un défaut interne | **Acceptée** |
| [ADR-0115](ARCH-0115-the-operational-runtime-is-a-value-the-launcher-hands-on.md) | Le runtime opérationnel est une valeur que le lanceur remet ; le parallélisme JUnit en dépend | **Acceptée** |
| [ADR-0118](ARCH-0118-tracabilite-typee-et-taxonomie-controlee.md) | Tracer par des liens typés selon une taxonomie contrôlée | **Acceptée** |
| [ADR-0119](BE-0119-cycle-de-vie-des-changements-et-transition-tri-etat.md) | Évaluer le cycle de vie d'un changement par une machine d'état canonique et une transition tri-état | **Acceptée** |
| [ADR-0121](ARCH-0121-modele-normalise-neutre-vis-a-vis-des-providers.md) | Normaliser le contenu des providers sans temporalité ni effet appliqué | **Acceptée** |
| [ADR-0123](ARCH-0123-vues-compactes-et-json-canonique.md) | Vues compactes typées et JSON canonique | **Acceptée** |
| [ADR-0124](ARCH-0124-qualite-findings-et-faits-tri-etat.md) | Findings de qualité explicables et faits tri-état | **Acceptée** |
| [ADR-0133](GEN-0133-toolchain-java-21-et-maven-wrapper.md) | Toolchain de build : Java 21 et Maven par Wrapper épinglé | **Acceptée** |
| [ADR-0136](ARCH-0136-etat-temporel-et-occurrences-versionnees.md) | L'état temporel est une donnée normalisée, portée par des occurrences versionnées | **Acceptée** |
| [ADR-0141](DATA-0141-contenu-metier-par-snapshot.md) | Contenu métier persisté par snapshot en tables typées | **Acceptée** |
| [ADR-0142](DATA-0142-references-externes.md) | Références externes : persistées par snapshot, résolues sur demande, observées sans mutation | **Acceptée** |
| [ADR-0143](DATA-0143-snapshots-versionnes-et-concurrence-bornee.md) | Snapshots versionnés, activation atomique, récupération et concurrence bornées | **Acceptée** |
| [ADR-0146](BE-0146-journal-operationnel-slf4j-et-fichier-borne.md) | Journal opérationnel : un seul binding SLF4J, un fichier borné à la demande | **Acceptée** |
| [ADR-0149](ARCH-0149-une-commande-et-un-outil-sont-servis-par-une-classe-de-capacite.md) | Une commande CLI et un outil MCP sont servis par une classe de capacité ; un dispatcher ne tient aucun cas d'usage | **Acceptée** |
| [ADR-0150](ARCH-0150-ce-que-le-coeur-applicatif-peut-toucher.md) | Le cœur applicatif touche le disque local par des classes nommées, et jamais le réseau | **Acceptée** |
| [ADR-0151](BE-0151-pagination-des-collections-et-journaux.md) | Une page parle un seul vocabulaire, et un journal est conservé et lu par pages | **Acceptée** |
| [ADR-0155](ARCH-0155-un-role-est-un-paquet-et-une-liste-de-classes-declare-sa-sorte.md) | Un rôle de l'adaptateur HTTP est un paquet, et toute liste de classes de production d'un test d'architecture déclare sa sorte | **Acceptée** |
| [ADR-0157](SEC-0157-aucun-contenu-n-est-lu-a-travers-un-lien-ni-hors-de-l-espace-de-travail.md) | Aucun contenu de l'espace de travail n'est lu à travers un lien symbolique ni hors de sa frontière | **Acceptée** |
| [ADR-0159](BE-0159-database-work-runs-on-a-bounded-pool-of-platform-threads.md) | Le travail sur la base s'exécute sur un pool borné de threads plateforme | **Acceptée** |
| [ADR-0162](ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md) | Les transports sont des racines de composition nommées, les paquets sont sans cycle hors une paire bornée, et une décision sur une valeur du domaine est écrite sur son type | **Acceptée** |
| [ADR-0165](ARCH-0165-une-technologie-sortie-du-coeur-entre-dans-un-module-de-transport-qui-tient-sa-propre-table.md) | Une technologie sortie du cœur entre dans un module de transport, qui tient sa propre table des classes qui l'atteignent | **Acceptée** |
| [ADR-0168](DATA-0168-identite-de-domaine-generee-dans-l-ordre.md) | Identité de domaine : opaque, UUIDv7 générée dans l'ordre par processus, distincte du locator, persistée par clé scopée par provider | **Acceptée** |
| [ADR-0169](ARCH-0169-openspec-provider-de-reference-et-schemas-qui-derivent-de-spec-driven.md) | OpenSpec comme premier provider de référence, lu sous spec-driven ou sous un schéma qui déclare en dériver, sans verrouillage du domaine | **Acceptée** |
| [ADR-0170](SEC-0170-the-remote-server-bounds-a-connection-before-and-after-its-request.md) | La façade remote borne une connexion avant sa requête et pendant sa réponse | **Acceptée** |
| [ADR-0171](SEC-0171-l-api-locale-ne-sert-que-le-compte-qui-la-lance.md) | L'API locale ne sert que le compte qui la lance : une capacité par processus, publiée dans un fichier privé | **Acceptée** |
| [ADR-0173](SEC-0173-plugin-provider-code-de-confiance-launcher-porte-le-sdk.md) | Un plugin provider est du code de confiance, sondé hors du processus MORPHEUS ; le launcher porte le SDK | **Acceptée** |
| [ADR-0174](BE-0174-la-racine-d-un-workspace-est-le-chemin-fourni-par-l-appelant.md) | La racine d'un workspace est le chemin fourni par l'appelant, sans découverte | **Acceptée** |
| [ADR-0175](DATA-0175-detection-de-changement-des-sources-sans-watcher.md) | Détecter les changements de source par inventaire SHA-256, reconstruire en entier en cas de doute | **Acceptée** |
| [ADR-0176](DATA-0176-historique-publie-lecture-comparaison-et-publication-complete-seule.md) | Historique publié : lecture et comparaison, la baseline ne change que par publication complète et activation | **Acceptée** |
| [ADR-0177](ARCH-0177-le-runtime-du-store-sqlite-ne-depend-de-son-adaptateur-que-par-des-aretes-listees.md) | Le runtime du store SQLite est public pour son adaptateur seulement, sa surface ne fait que rétrécir, et il ne dépend de l'adaptateur que par des arêtes listées | **Acceptée** |
| [ADR-0178](ARCH-0178-un-projet-porte-le-provider-avec-lequel-il-est-enregistre-et-seul-le-cablage-du-processus-construit-un-provider.md) | Un projet porte le provider avec lequel il est enregistré, et seul le câblage du processus construit un provider | **Acceptée** |
| [ADR-0179](ARCH-0179-servir-mcp-par-le-sdk-java-officiel-en-stdio.md) | Servir MCP par le SDK Java officiel en STDIO, avec des outils de lecture qui disent l'absence | **Acceptée** |
| [ADR-0180](ARCH-0180-garder-chaque-moteur-autonome-derriere-un-contrat-explicite.md) | Garder MORPHEUS, MINOS, NEXUS et JARVIS autonomes derrière des contrats explicites | **Acceptée** |
| [ADR-0181](ARCH-0181-lancer-minos-et-nexus-a-la-demande-par-mcp-stdio.md) | Lancer MINOS et NEXUS à la demande par MCP STDIO, sur une ressource désignée explicitement | **Acceptée** |
| [ADR-0182](DATA-0182-isoler-la-persistance-derriere-des-ports-avec-sqlite-pour-backend.md) | Isoler la persistance derrière des ports, avec SQLite pour seul backend persistant | **Acceptée** |
| [ADR-0183](ARCH-0183-deriver-persister-et-parcourir-la-tracabilite-par-snapshot.md) | Dériver, persister et parcourir la traçabilité par snapshot, sans inférence et sous budget | **Acceptée** |
| [ADR-0184](DATA-0184-versionner-le-schema-sqlite-apres-copie-de-la-base.md) | Versionner le schéma SQLite par migrations immuables, après copie de la base | **Acceptée** |
| [ADR-0185](GEN-0185-livrer-une-distribution-native-autonome-a-launcher-unique.md) | Livrer une distribution native autonome, à launcher unique, séparée des données | **Acceptée** |
| [ADR-0186](GEN-0186-tenir-un-contrat-cli-scriptable-valide-avant-tout-effet.md) | Tenir un contrat CLI scriptable, dont chaque invocation est validée avant tout effet | **Acceptée** |
| [ADR-0187](SEC-0187-separer-la-lecture-de-l-ecriture-controlee.md) | Séparer la lecture de l'écriture, et n'écrire que par une mutation contrôlée et auditée | **Acceptée** |
| [ADR-0188](SEC-0188-tracer-les-identites-et-les-acces-distants.md) | Tracer les identités et les accès distants sans bloquer la révocation | **Acceptée** |
| [ADR-0189](SEC-0189-rester-local-first-sans-llm-avec-des-diagnostics-expurges.md) | Rester local-first et sans LLM obligatoire, avec des diagnostics locaux et expurgés | **Acceptée** |
| [ADR-0190](GEN-0190-tenir-le-registre-d-adr-avec-trois-gabarits.md) | Tenir le registre d'ADR au format Archgate, avec trois gabarits et l'archive dans l'historique du projet | **Acceptée** |
| [ADR-0191](BE-0191-declarer-les-capacites-d-un-provider-a-la-sonde.md) | Déclarer les capacités d'un provider à la sonde, sans en faire un critère de choix | **Acceptée** |
| [ADR-0192](ARCH-0192-lectures-et-recherche-ordonnee-sur-le-snapshot-publie.md) | Lectures métier et recherche ordonnée sur le snapshot publié | **Acceptée** |
| [ADR-0193](DATA-0193-publication-complete-par-un-seul-cas-d-usage.md) | Publication complète d'un snapshot, par un seul cas d'usage en CLI, HTTP et MCP | **Acceptée** |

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
