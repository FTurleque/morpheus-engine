# §9 — Décisions architecturales

Les décisions de MORPHEUS vivent dans le registre [`../adr/`](../adr/README.md), seul registre du dépôt, lu par
Archgate. Chaque ADR est la source de sa décision et de son statut ; cette section les range par thème. L'index
du registre, que `AdrIndexCoherenceTest` confronte aux fichiers, donne le statut de chacun ; les décisions
retirées sont dans l'[historique du projet](../../project/history/adr/README.md).

---

## 9.1 Fondations du modèle

Domaine, identité, états, persistance et socle technique.

| Décision | ADR |
|---|---|
| Identité de domaine : opaque, UUIDv7 générée dans l'ordre par processus, distincte du locator, persistée par clé scopée par provider | [ADR-0168](../adr/DATA-0168-identite-de-domaine-generee-dans-l-ordre.md) |
| Toolchain de build : Java 21 et Maven par Wrapper épinglé | [ADR-0133](../adr/GEN-0133-toolchain-java-21-et-maven-wrapper.md) |
| Isoler la persistance derrière des ports, avec SQLite pour seul backend persistant | [ADR-0182](../adr/DATA-0182-isoler-la-persistance-derriere-des-ports-avec-sqlite-pour-backend.md) |
| Versionner le schéma SQLite par migrations immuables, après copie de la base | [ADR-0184](../adr/DATA-0184-versionner-le-schema-sqlite-apres-copie-de-la-base.md) |
| Contenu métier persisté par snapshot en tables typées | [ADR-0141](../adr/DATA-0141-contenu-metier-par-snapshot.md) |
| Snapshots versionnés, activation atomique, récupération et concurrence bornées | [ADR-0143](../adr/DATA-0143-snapshots-versionnes-et-concurrence-bornee.md) |
| Faire du critère d'acceptation et de son état de vérification des entités de première classe | [ADR-0081](../adr/DATA-0081-first-class-acceptance-verification-evidence.md) |
| Sémantique explicite des contraintes et politique de blocage | [ADR-0082](../adr/DATA-0082-explicit-constraint-semantics-and-blocking-policy.md) |
| L'état temporel est une donnée normalisée, portée par des occurrences versionnées | [ADR-0136](../adr/ARCH-0136-etat-temporel-et-occurrences-versionnees.md) |
| Les transports sont des racines de composition nommées, les paquets sont sans cycle hors une paire bornée, et une décision sur une valeur du domaine est écrite sur son type | [ADR-0162](../adr/ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md) |
| Le cœur applicatif touche le disque local par des classes nommées, et jamais le réseau | [ADR-0150](../adr/ARCH-0150-ce-que-le-coeur-applicatif-peut-toucher.md) |
| Un rôle de l'adaptateur HTTP est un paquet, et toute liste de classes de production d'un test d'architecture déclare sa sorte | [ADR-0155](../adr/ARCH-0155-un-role-est-un-paquet-et-une-liste-de-classes-declare-sa-sorte.md) |
| Le runtime du store SQLite est public pour son adaptateur seulement, sa surface ne fait que rétrécir, et il ne dépend de l'adaptateur que par des arêtes listées | [ADR-0177](../adr/ARCH-0177-le-runtime-du-store-sqlite-ne-depend-de-son-adaptateur-que-par-des-aretes-listees.md) |
| Une technologie sortie du cœur entre dans un module de transport, qui tient sa propre table des classes qui l'atteignent | [ADR-0165](../adr/ARCH-0165-une-technologie-sortie-du-coeur-entre-dans-un-module-de-transport-qui-tient-sa-propre-table.md) |

---

## 9.2 Surfaces, distribution et intégrations

Ce que MORPHEUS expose, comment il se livre, à qui il parle.

| Décision | ADR |
|---|---|
| JDK HttpServer pour l'API locale | [ADR-0065](../adr/ARCH-0065-jdk-httpserver-local-api.md) |
| Contrat HTTP `/api/v1` et erreurs JSON stables | [ADR-0066](../adr/ARCH-0066-versioned-http-api-contract.md) |
| Le contrat d'échec MCP est une règle unique, pas une convention par outil | [ADR-0102](../adr/BE-0102-mcp-failure-contract-is-one-rule.md) |
| Une commande CLI et un outil MCP sont servis par une classe de capacité ; un dispatcher ne tient aucun cas d'usage | [ADR-0149](../adr/ARCH-0149-une-commande-et-un-outil-sont-servis-par-une-classe-de-capacite.md) |
| Servir MCP par le SDK Java officiel en STDIO, avec des outils de lecture qui disent l'absence | [ADR-0179](../adr/ARCH-0179-servir-mcp-par-le-sdk-java-officiel-en-stdio.md) |
| Garder MORPHEUS, MINOS, NEXUS et JARVIS autonomes derrière des contrats explicites | [ADR-0180](../adr/ARCH-0180-garder-chaque-moteur-autonome-derriere-un-contrat-explicite.md) |
| Lancer MINOS et NEXUS à la demande par MCP STDIO, sur une ressource désignée explicitement | [ADR-0181](../adr/ARCH-0181-lancer-minos-et-nexus-a-la-demande-par-mcp-stdio.md) |
| Livrer une distribution native autonome, à launcher unique, séparée des données | [ADR-0185](../adr/GEN-0185-livrer-une-distribution-native-autonome-a-launcher-unique.md) |
| Tenir un contrat CLI scriptable, dont chaque invocation est validée avant tout effet | [ADR-0186](../adr/GEN-0186-tenir-un-contrat-cli-scriptable-valide-avant-tout-effet.md) |
| Intégration conservatrice des clients MCP natifs | [ADR-0096](../adr/GEN-0096-conservative-native-mcp-client-integration.md) |
| Tracer par des liens typés selon une taxonomie contrôlée | [ADR-0118](../adr/ARCH-0118-tracabilite-typee-et-taxonomie-controlee.md) |
| Évaluer le cycle de vie d'un changement par une machine d'état canonique et une transition tri-état | [ADR-0119](../adr/BE-0119-cycle-de-vie-des-changements-et-transition-tri-etat.md) |
| Normaliser le contenu des providers sans temporalité ni effet appliqué | [ADR-0121](../adr/ARCH-0121-modele-normalise-neutre-vis-a-vis-des-providers.md) |
| Une page parle un seul vocabulaire, et un journal est conservé et lu par pages | [ADR-0151](../adr/BE-0151-pagination-des-collections-et-journaux.md) |
| Vues compactes typées et JSON canonique | [ADR-0123](../adr/ARCH-0123-vues-compactes-et-json-canonique.md) |

---

## 9.3 Plateformes fonctionnelles

Lecture, analyse, qualité, synchronisation et plateformes métier.

| Décision | ADR |
|---|---|
| Déclarer les capacités d'un provider à la sonde, sans en faire un critère de choix | [ADR-0191](../adr/BE-0191-declarer-les-capacites-d-un-provider-a-la-sonde.md) |
| La racine d'un workspace est le chemin fourni par l'appelant, sans découverte | [ADR-0174](../adr/BE-0174-la-racine-d-un-workspace-est-le-chemin-fourni-par-l-appelant.md) |
| Références externes : persistées par snapshot, résolues sur demande, observées sans mutation | [ADR-0142](../adr/DATA-0142-references-externes.md) |
| Contrat de lecture provider unifié et résultats partiels explicites | [ADR-0028](../adr/BE-0028-unified-provider-read-contract.md) |
| OpenSpec comme premier provider de référence, lu sous spec-driven ou sous un schéma qui déclare en dériver, sans verrouillage du domaine | [ADR-0169](../adr/ARCH-0169-openspec-provider-de-reference-et-schemas-qui-derivent-de-spec-driven.md) |
| Un projet porte le provider avec lequel il est enregistré, et seul le câblage du processus construit un provider | [ADR-0178](../adr/ARCH-0178-un-projet-porte-le-provider-avec-lequel-il-est-enregistre-et-seul-le-cablage-du-processus-construit-un-provider.md) |
| Historique publié : lecture et comparaison, la baseline ne change que par publication complète et activation | [ADR-0176](../adr/DATA-0176-historique-publie-lecture-comparaison-et-publication-complete-seule.md) |
| Dériver, persister et parcourir la traçabilité par snapshot, sans inférence et sous budget | [ADR-0183](../adr/ARCH-0183-deriver-persister-et-parcourir-la-tracabilite-par-snapshot.md) |
| Lire dans l'archive les écritures déclarées d'une exigence, sans en déduire d'effet | [ADR-0195](../adr/ARCH-0195-lire-dans-l-archive-les-ecritures-declarees-d-une-exigence.md) |
| Lectures métier et recherche ordonnée sur le snapshot publié | [ADR-0192](../adr/ARCH-0192-lectures-et-recherche-ordonnee-sur-le-snapshot-publie.md) |
| Publication complète d'un snapshot, simple ou composée, par les cas d'usage de l'application | [ADR-0194](../adr/DATA-0194-publication-complete-simple-ou-composee-par-les-cas-d-usage-de-l-application.md) |
| Composition multi-provider provider-neutral, déterministe et explicable | [ADR-0084](../adr/ARCH-0084-provider-neutral-multi-provider-composition.md) |
| Interroger, sauvegarder et exporter par un langage de requête neutre et borné | [ADR-0092](../adr/ARCH-0092-provider-neutral-query-dsl-saved-views-reporting.md) |
| Automatiser la gouvernance par des policy packs déclaratifs, versionnés et neutres | [ADR-0093](../adr/ARCH-0093-provider-neutral-policy-packs-governance-automation.md) |
| Raisonner avec assistance sans jamais confondre un fait et une inférence | [ADR-0095](../adr/ARCH-0095-evidence-backed-assisted-reasoning.md) |
| Findings de qualité explicables et faits tri-état | [ADR-0124](../adr/ARCH-0124-qualite-findings-et-faits-tri-etat.md) |
| Détecter les changements de source par inventaire SHA-256, reconstruire en entier en cas de doute | [ADR-0175](../adr/DATA-0175-detection-de-changement-des-sources-sans-watcher.md) |

---

## 9.4 Exploitation, sécurité et qualité

Serveur distant, données, journaux, budgets et gouvernance.

| Décision | ADR |
|---|---|
| Séparer la lecture de l'écriture, et n'écrire que par une mutation contrôlée et auditée | [ADR-0187](../adr/SEC-0187-separer-la-lecture-de-l-ecriture-controlee.md) |
| Garder l'intégrité du produit et faire converger ses surfaces publiques | [ADR-0089](../adr/GEN-0089-production-integrity-surface-convergence.md) |
| Le serveur d'équipe est un mode distant optionnel, en TLS, authentifié et à rôles | [ADR-0094](../adr/SEC-0094-optional-team-remote-server-mode.md) |
| La façade remote borne une connexion avant sa requête et pendant sa réponse | [ADR-0170](../adr/SEC-0170-the-remote-server-bounds-a-connection-before-and-after-its-request.md) |
| L'API locale ne sert que le compte qui la lance : une capacité par processus, publiée dans un fichier privé | [ADR-0171](../adr/SEC-0171-l-api-locale-ne-sert-que-le-compte-qui-la-lance.md) |
| Tracer les identités et les accès distants sans bloquer la révocation | [ADR-0188](../adr/SEC-0188-tracer-les-identites-et-les-acces-distants.md) |
| Pas de coffre de secrets : MORPHEUS ne stocke aucun secret réutilisable, et le seul qu'il lit vient de l'environnement | [ADR-0105](../adr/SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md) |
| Une borne entrante est défensive, une borne sortante est un défaut interne | [ADR-0106](../adr/BE-0106-inbound-bound-is-defensive-outbound-bound-is-a-defect.md) |
| Rester local-first et sans LLM obligatoire, avec des diagnostics locaux et expurgés | [ADR-0189](../adr/SEC-0189-rester-local-first-sans-llm-avec-des-diagnostics-expurges.md) |
| Journal opérationnel : un seul binding SLF4J, un fichier borné à la demande | [ADR-0146](../adr/BE-0146-journal-operationnel-slf4j-et-fichier-borne.md) |
| Le travail sur la base s'exécute sur un pool borné de threads plateforme | [ADR-0159](../adr/BE-0159-database-work-runs-on-a-bounded-pool-of-platform-threads.md) |
| Le runtime opérationnel est une valeur que le lanceur remet ; le parallélisme JUnit en dépend | [ADR-0115](../adr/ARCH-0115-the-operational-runtime-is-a-value-the-launcher-hands-on.md) |
| Un plugin provider est du code de confiance, sondé hors du processus MORPHEUS ; le launcher porte le SDK | [ADR-0173](../adr/SEC-0173-plugin-provider-code-de-confiance-launcher-porte-le-sdk.md) |
| Aucun contenu de l'espace de travail n'est lu à travers un lien symbolique ni hors de sa frontière | [ADR-0157](../adr/SEC-0157-aucun-contenu-n-est-lu-a-travers-un-lien-ni-hors-de-l-espace-de-travail.md) |
| Tenir le registre d'ADR au format Archgate, avec trois gabarits et l'archive dans l'historique du projet | [ADR-0190](../adr/GEN-0190-tenir-le-registre-d-adr-avec-trois-gabarits.md) |

---

## 9.5 Prochaine décision

Aucune décision n'est présupposée au-delà du registre. Un sujet futur (stockage alternatif, IAM d'entreprise,
nouvelle API majeure, changement de système de build) devient une décision après besoin démontré, filtre de
`.claude/rules/adr.md` et ADR dédié.
