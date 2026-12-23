# Audit MORPHEUS du 17 novembre 2026 — ordre de correction

> **État au 23 décembre 2026** : les sprints 1 à 10 sont livrés et soldés (PR #670 à #690, puis l'acceptation des ADR le 22/12 et la PR #703 pour les reliquats des sprints 3, 7 et 8). Le **sprint 11** rassemble les six constats nés des revérifications ([`reverification-2026-12-19.md`](reverification-2026-12-19.md), [`reverification-2026-12-22.md`](reverification-2026-12-22.md)) ; au 23/12, trois sont fermés et trois Faibles restent ([`reverification-2026-12-23.md`](reverification-2026-12-23.md)). Le texte de cadrage ci-dessous, chemin critique compris, est celui du 17 novembre.

Les 60 constats actionnables, en 11 sprints. Un sprint est un lot pour lequel un prompt d'implémentation unique a du sens.
Le plan en trois temps de [`plan-action.md`](plan-action.md) classe par urgence ; ce document classe par **ordre d'exécution**, et c'est lui qui s'applique quand les deux divergent.

## Vue d'ensemble

| Sprint | Titre | Constats | Élevée | Moyenne | Faible | Charge (j) | État au 23/12 |
|---|---|---|---|---|---|---|---|
| 1 | Les mesures disent vrai | 8 | 0 | 2 | 6 | 2,75 à 10 | soldé |
| 2 | Signaler avant de corriger | 5 | 0 | 3 | 2 | 2,75 à 9 | soldé |
| 3 | Les Élevées : remote, frontière locale, lecture OpenSpec | 8 | 4 | 3 | 1 | 5 à 16 | soldé |
| 4 | Chaîne d'approvisionnement | 6 | 0 | 2 | 4 | 3 à 10 | soldé |
| 5 | Le coût des lectures | 5 | 0 | 4 | 1 | 3,5 à 11 | soldé |
| 6 | Store SQLite : schéma et portfolio | 5 | 0 | 1 | 4 | 2 à 7 | soldé |
| 7 | Plugins et carte : la décision écrite d'abord | 6 | 0 | 2 | 4 | 2,25 à 8 | soldé |
| 8 | Code mort et lecteurs OpenSpec | 4 | 0 | 2 | 2 | 3,25 à 10 | soldé |
| 9 | Le socle des transports | 5 | 0 | 1 | 4 | 2,75 à 9 | soldé |
| 10 | Chantiers de fond | 2 | 0 | 2 | 0 | 4 à 11 | soldé |
| 11 | Reliquats de décembre | 6 | 1 | 2 | 3 | 2,25 à 8 | reste AUD-QUA-41, AUD-ARC-34, AUD-DEP-43 |

Charge totale : **33,5 à 109 jours**. C'est une enveloppe, pas une estimation : S compte 0,25 à 1 j, M 1 à 3 j, L 3 à 8 j,
et elle ne couvre ni la revue, ni les allers-retours de CI, ni les arbitrages écrits (ADR) que demandent les sprints 3, 7 et 10.

## Comment l'ordre a été fixé

Le graphe des dépendances réelles est **clairsemé** : 9 arêtes pour 54 constats, et la relecture indépendante en a retiré cinq qui n'étaient
que du confort (« ça irait mieux dans cet ordre »). L'ordre repose donc surtout sur trois principes, appliqués dans cet ordre :

1. **Le dispositif avant ce qu'il mesure** — sprint 1 : validateurs et gates de présence, sans toucher au produit.
2. **Les signaux avant les corrections de fond** — sprint 2 : la couverture propre du module le plus faible, les budgets M19 manquants et une CLI qui compte ses défauts internes, avant les sprints qui produiront des régressions possibles.
3. **Les mêmes fichiers dans des sprints successifs, jamais parallèles** — sprints 5 puis 6 sur `store-sqlite`, sprint 3 puis 9 sur `morpheus-api`, sprint 3 puis 8 sur les lecteurs OpenSpec.

L'ordre est vérifié par script, sur `findings.json` et `sprints-meta.json` : chaque constat actionnable est dans exactement un sprint, aucun `Info` n'y est,
chaque arête est réciproque (`depends_on` / `bloque`), et aucun prérequis ne se trouve dans un sprint postérieur à celui qui en dépend. Le contrôle a été éprouvé par une arête inversée plantée, qu'il a refusée.

## Chemin critique

Peu de constats en débloquent d'autres ; ceux-là sont à prendre en tête de leur sprint :

- **AUD-QUA-27** (M, sprint 8) — décider le sort des dix classes mortes débloque AUD-QUA-28 (le trou de la règle) et AUD-QUA-38.
- **AUD-SEC-20** et **AUD-QUA-29** (S, sprint 3) — réécrire une fois les motifs et `requirementEnd` des lecteurs OpenSpec débloque la factorisation AUD-QUA-34.
- **AUD-ARC-26** (S, sprint 7) — réécrire la décision d'ADR-0129 débloque la séparation SPI / hôte (AUD-ARC-30). C'est un constat S qui conditionne un chantier M.
- **AUD-DEP-30** (M, sprint 4) — la décision sur la ligne Reactor conditionne le gate AUD-DEP-31.

## Sprint 1 — Les mesures disent vrai

**Pourquoi ici.** Les validateurs et les gates de présence sont la première preuve de tout ce qui suit. On les remet d'aplomb avant de toucher au produit : un comptage recopié dix-huit fois et un parcours d'arbre qui lit les copies de travail (les mêmes fichiers, donc le même lot, le défaut en premier), un skip d'OS qui passe le gate, un crédit emprunté sans preuve conservée, des assertions qui passent à vide, une CI qui peut laisser un merge de main sans verdict.

**Critère de sortie.** Chaque compte de présence est produit par une seule implémentation par plateforme et ignore .claude/worktrees/, un test désactivé à la fois sur Linux et Windows fait échouer le build, et tout commit fusionné sur main porte un verdict CI.

**Charge.** 2,75 à 10 j.

**Ordre interne.** aucune contrainte : l'ordre du tableau, par sévérité, suffit.

**Prérequis des sprints antérieurs.** aucun.

| Constat | Sévérité | Effort | Statut au 23/12 | Titre |
|---|---|---|---|---|
| AUD-QUA-32 | Moyenne | M | Fermé avec réserve | Le comptage déclaré/généré des ratchets de présence (ADR-0089) est recopié 18 fois dans les validateurs, à côté d'un répertoire scripts/lib qui existe |
| AUD-TST-29 | Moyenne | S | Fermé avec réserve | Les validateurs parcourent tout l'arbre depuis la racine sans écarter .claude/worktrees/ : validate-d2 échoue au compte des POM et les comptes Surefire de m19 à m27 et de d2 lisent les copies de travail |
| AUD-DEP-34 | Faible | S | Fermé | ci.yml annule le run en cours sur main à chaque nouveau merge : un commit fusionné peut n'avoir ni verdict CI ni analyse Sonar, contrairement à ce que dit le workflow |
| AUD-DEP-35 | Faible | S | Fermé | Le job verify de ci.yml, le plus long et le seul requis sur Windows, n'a pas de timeout-minutes, alors que les 15 autres jobs des 5 workflows en ont un |
| AUD-TST-30 | Faible | S | Fermé | Un test désactivé sur les deux plateformes de CI par une condition d'OS passe le gate des tests sautés et reste compté dans testsMinimum |
| AUD-TST-33 | Faible | S | Fermé avec réserve | Le crédit emprunté n'a aucune preuve conservée : sa mesure qualifiée (801/380 au 30/10) est sous celle qu'impliquent les preuves du 07/11 (802/383), et son maximum reste au sommet de sa fenêtre (873/413) |
| AUD-TST-34 | Faible | S | Fermé | Trois assertions d'ordre textuel passent à vide si leur ancre de gauche disparaît (indexOf = -1) |
| AUD-TST-35 | Faible | S | Fermé avec réserve | Six assertions tautologiques `assertTrue(x != null)` et un test sans assertion, dont un test nommé « le catalogue contient les outils portfolio » qui n'en vérifie aucun |

## Sprint 2 — Signaler avant de corriger

**Pourquoi ici.** Les sprints 3 à 6 changent le serveur remote, les lecteurs OpenSpec et la couche SQLite. Avant eux : la couverture propre de store-sqlite, la plus basse des modules produit, des budgets M19 sur les chemins coûteux, les budgets de traversée testés dans leur module, et une CLI qui compte ses défauts internes au lieu de les déguiser en erreur d'état. Aucune dépendance stricte ne l'impose — chaque correction de performance porte son propre test de coût — mais ces signaux sont ceux qui verront les régressions des sprints suivants.

**Critère de sortie.** store-sqlite tient un seuil propre relevé au-dessus de sa mesure du 17/11, les budgets M19 couvrent orchestration, évaluation de politiques, rapport qualité et portfolio, et un défaut interne de la CLI sort en 10 et est compté.

**Charge.** 2,75 à 9 j.

**Ordre interne.** aucune contrainte : l'ordre du tableau, par sévérité, suffit.

**Prérequis des sprints antérieurs.** aucun.

| Constat | Sévérité | Effort | Statut au 23/12 | Titre |
|---|---|---|---|---|
| AUD-QUA-31 | Moyenne | S | Fermé avec réserve | Treize sous-commandes CLI rendent un défaut interne avec le code 4 (STATE_ERROR) quand le socle commun et `server` rendent 10 (INTERNAL_ERROR), sans le compter |
| AUD-TST-31 | Moyenne | M | Fermé avec réserve | morpheus-store-sqlite a la couverture propre la plus basse des modules produit (81,15 % / 70,58 %) et porte 421 des 802 lignes de crédit emprunté |
| AUD-TST-32 | Moyenne | S | Fermé | Les budgets de nœuds et de liens de TraceabilityTraversalService ne sont testés que dans morpheus-architecture-tests ; le module application ne teste que la troncature en profondeur |
| AUD-PRF-30 | Faible | M | Fermé | Les budgets M19 ne mesurent ni les rapports qualité, ni l'orchestration, ni l'évaluation de politiques, ni le portfolio |
| AUD-QUA-37 | Faible | S | Fermé | Les échecs de nettoyage après commit de SqliteTransactionRunner ne sont écrits que dans System.Logger, hors de l'OperationalRecorder qui compte tous les autres échecs supprimés |

## Sprint 3 — Les Élevées : remote, frontière locale, lecture OpenSpec

**Pourquoi ici.** Les quatre Élevées et les dénis de service voisins. Une connexion TLS suspendue sans compte, des regex quadratiques et un bug silencieux dans la même méthode des lecteurs OpenSpec (requirementEnd, à ne toucher qu'une fois), et une API locale qui ouvre l'écriture aux autres comptes de la machine alors que la base est durcie contre eux.

**Critère de sortie.** Une connexion remote qui n'a pas fini sa poignée TLS ou ses en-têtes est fermée en temps borné, aucune expression des lecteurs OpenSpec n'a de coût super-linéaire et le delta rend le même énoncé que la spécification courante, la frontière de confiance de l'API locale est décidée par écrit et tenue, et la rotation du journal d'accès par un principal authentifié est bornée ou écrite dans SECURITY.md.

**Charge.** 5 à 16 j.

**Ordre interne.** aucune contrainte : l'ordre du tableau, par sévérité, suffit.

**Prérequis des sprints antérieurs.** aucun.

| Constat | Sévérité | Effort | Statut au 23/12 | Titre |
|---|---|---|---|---|
| AUD-QUA-29 | Élevée | S | Fermé avec réserve | Le lecteur de deltas OpenSpec ignore les blocs de code à l'intérieur d'une exigence, contrairement au lecteur de spécifications courantes : même texte, contenu différent |
| AUD-SEC-19 | Élevée | M | Fermé avec réserve | Le serveur HTTPS remote garde ouverte sans limite de temps ni de nombre une connexion non authentifiée bloquée au milieu de la poignée TLS ou des en-têtes |
| AUD-SEC-20 | Élevée | S | Fermé | Neuf expressions régulières du provider OpenSpec ont un coût quadratique : une ligne de 80 000 caractères coûte 19 s, et une ligne piégée bloque une synchronisation et un worker de base sans réagir à l'interruption |
| AUD-SEC-22 | Élevée | M | Fermé | L'API locale n'authentifie aucun appelant : tout autre compte de la machine peut enregistrer un répertoire arbitraire, le synchroniser et modifier la base de l'opérateur |
| AUD-SEC-21 | Moyenne | S | Fermé | Le fichier d'identités remote est chargé sans vérifier ses propres permissions ni son propriétaire, alors qu'ADR-0105 fonde le modèle de menace sur un fichier rw------- |
| AUD-SEC-23 | Moyenne | S | Fermé | Un lecteur remote fait évaluer jusqu'à environ 1 000 appels de fonction Java par ligne de requirement, et une erreur SQL au-delà : le nombre de termes de recherche n'est pas borné |
| AUD-SEC-24 | Moyenne | M | Fermé avec réserve | Un lecteur remote lance un JVM pair MINOS/NEXUS par requête et peut tenir les 8 workers de base 20 s chacun, sans voie de concurrence dédiée |
| AUD-DEP-32 | Faible | M | Fermé | Un principal de rôle READ peut faire tourner le journal d'accès distant (5 fichiers de 4 Mio) jusqu'à en chasser les traces des écritures et des actions d'administration |

## Sprint 4 — Chaîne d'approvisionnement

**Pourquoi ici.** La ligne Reactor touchée par deux CVE (opérateurs non appelés), le couplage SDK MCP / Reactor que rien ne surveille, et l'hygiène des workflows. Aucun fichier en commun avec les sprints voisins : ce lot peut glisser sans rien bloquer.

**Critère de sortie.** Aucune dépendance livrée n'est sur une version touchée par une CVE connue sans décision écrite qui la nomme, et un bump du SDK MCP qui change de ligne Reactor fait échouer le build.

**Charge.** 3 à 10 j.

**Ordre interne.** AUD-DEP-30 avant AUD-DEP-31.

**Prérequis des sprints antérieurs.** aucun.

| Constat | Sévérité | Effort | Statut au 23/12 | Titre |
|---|---|---|---|---|
| AUD-DEP-30 | Moyenne | M | Fermé avec réserve | Reactor est tenu sur reactor-core 3.7.19, version touchée par CVE-2026-47863 et CVE-2026-47857 (opérateurs non appelés par MORPHEUS), sur une ligne 3.7 qui ne reçoit plus de correctif open source |
| AUD-DEP-31 | Moyenne | S | Fermé avec réserve | Aucun gate ne relie la version du SDK MCP à la ligne Reactor importée : un bump vers mcp 2.2.0 (bâti sur reactor-core 3.9.0-RC1) tournerait sans alerte sur reactor-core 3.7.19 |
| AUD-DEP-33 | Faible | S | Fermé | Les jobs de release exécutent Maven, jpackage et, sous Windows, toute la chaîne M28 avec id-token: write et attestations: write dans leur portée |
| AUD-DEP-36 | Faible | S | Fermé avec réserve | sonar-maven-plugin 5.5.0.6356 est épinglé en ligne de commande, hors pluginManagement et hors de portée de Dependabot : quatre versions de retard (5.9.0.7382 publiée le 16/11/2026) |
| AUD-DEP-37 | Faible | S | Fermé | classify-sonar-quality-gate.sh envoie SONAR_TOKEN à l'URL lue dans le premier report-task.txt trouvé sous le workspace, sans vérifier l'hôte |
| AUD-DEP-38 | Faible | M | Fermé avec réserve | Aucune configuration Maven ne renforce l'intégrité des artefacts téléchargés : ni .mvn/maven.config, ni --strict-checksums, ni sommes de contrôle de confiance |

## Sprint 5 — Le coût des lectures

**Pourquoi ici.** Rapports recalculés par transition et par règle, lectures de liens en N+1. Chaque correction arrive avec son test de coût en nombre de requêtes, sur le patron de SqliteTraceabilityBatchWriteCostTest.

**Critère de sortie.** L'état d'orchestration et l'évaluation de politiques calculent chacun un rapport par appel, et une lecture de liens de traçabilité coûte un nombre de requêtes indépendant du nombre de liens, chacun tenu par un test de coût.

**Charge.** 3,5 à 11 j.

**Ordre interne.** AUD-PRF-21 avant AUD-PRF-22.

**Prérequis des sprints antérieurs.** aucun.

| Constat | Sévérité | Effort | Statut au 23/12 | Titre |
|---|---|---|---|---|
| AUD-PRF-21 | Moyenne | M | Fermé avec réserve | L'état d'orchestration d'un changement recalcule 10 fois le rapport de complétude de tout le snapshot et recharge 20 fois son contenu métier |
| AUD-PRF-22 | Moyenne | M | Fermé avec réserve | L'évaluation de gouvernance recalcule un rapport complet par règle, sans mémoïsation, jusqu'à 4 096 règles, et lit les overrides une requête par règle |
| AUD-PRF-23 | Moyenne | M | Fermé | Le contrôle des requirements orphelins fait deux lectures complètes de liens (avec preuves) par requirement CURRENT pour tester une absence |
| AUD-PRF-24 | Moyenne | S | Fermé | Chaque lecture de liens de traçabilité exécute une requête de preuves par lien et revérifie le snapshot à chaque appel |
| AUD-PRF-26 | Faible | S | Fermé | N+1 résiduels à la lecture : historique et attributs par référence externe, candidats par conflit de composition |

## Sprint 6 — Store SQLite : schéma et portfolio

**Pourquoi ici.** Les mêmes fichiers que le sprint 5 (store-sqlite), donc après lui et pas en parallèle : pagination portfolio, vérification de schéma, index mort, relecture d'historique au lancement, cycle de paquets.

**Critère de sortie.** Le portfolio pagine en SQL, la vérification de schéma ne relit aucun script par opération, et le cycle adapter / runtime de store-sqlite est borné par une règle qui nomme ses seules arêtes.

**Charge.** 2 à 7 j.

**Ordre interne.** aucune contrainte : l'ordre du tableau, par sévérité, suffit.

**Prérequis des sprints antérieurs.** aucun.

| Constat | Sévérité | Effort | Statut au 23/12 | Titre |
|---|---|---|---|---|
| AUD-PRF-25 | Moyenne | M | Fermé avec réserve | Les références inter-projets d'un portfolio sont chargées en entier puis paginées en mémoire, et chaque ajout relit toute la table du portfolio |
| AUD-ARC-28 | Faible | S | Fermé avec réserve | Les deux paquets de morpheus-store-sqlite forment un cycle adapter <-> runtime qu'aucune règle anti-cycle ne couvre |
| AUD-PRF-27 | Faible | S | Fermé | La vérification de schéma de chaque opération recharge 24 scripts de migration deux fois depuis le classpath et les rehache |
| AUD-PRF-28 | Faible | S | Fermé | L'index idx_policy_audit_pack (pack_id, at, id) n'est plus lu depuis V021 mais reste maintenu à chaque écriture d'audit |
| AUD-PRF-29 | Faible | S | Fermé avec réserve | 21 commandes CLI relisent à chaque lancement tout l'historique des snapshots de chaque projet pour trouver les publications interrompues |

## Sprint 7 — Plugins et carte : la décision écrite d'abord

**Pourquoi ici.** ADR-0129 dit le contraire du code sur la dépendance du lanceur au SDK, et la vue en blocs arc42 dessine des arêtes qu'un test interdit. On réécrit ce qui est écrit, puis on aligne le code : outil MCP mort, frontière du serveur MCP, séparation SPI / hôte, classpath de test lu en production.

**Critère de sortie.** Ce qu'ADR-0129 dit des dépendances du SDK est vrai du code et tenu par une règle, la vue en blocs arc42 égale les arêtes compile, et aucune source principale ne lit une propriété Surefire.

**Charge.** 2,25 à 8 j.

**Ordre interne.** AUD-ARC-27 avant AUD-ARC-29; AUD-ARC-26 avant AUD-ARC-30.

**Prérequis des sprints antérieurs.** aucun.

| Constat | Sévérité | Effort | Statut au 23/12 | Titre |
|---|---|---|---|---|
| AUD-ARC-24 | Moyenne | S | Fermé | La vue en blocs arc42 dessine trois arêtes provider -> SDK qu'un test interdit et omet 13 arêtes compile entre adaptateurs |
| AUD-ARC-26 | Moyenne | S | Fermé | ADR-0129 affirme que le launcher ne dépend pas du SDK provider, alors que morpheus-cli le compile et que le probe l'exige sur son classpath |
| AUD-ARC-27 | Faible | S | Fermé | L'outil MCP de découverte des plugins est mort en production et porte seul l'arête POM morpheus-mcp -> morpheus-provider-sdk |
| AUD-ARC-29 | Faible | S | Fermé | Le serveur MCP est le seul transport dont aucune règle n'interdit d'atteindre une intégration MINOS/NEXUS ou l'hôte de plugins |
| AUD-ARC-30 | Faible | M | Fermé avec réserve | Le SDK publié aux auteurs de plugins mêle le SPI (3 types utilisés par un plugin) et l'hôte (6 types utilisés par les transports) dans un seul paquet public |
| AUD-TRV-09 | Faible | S | Fermé | Le code de production du probe lit la propriété de test surefire.test.class.path avant java.class.path |

## Sprint 8 — Code mort et lecteurs OpenSpec

**Pourquoi ici.** Dix classes et vingt-neuf méthodes sans appelant de production, une règle qui compte les tests comme appelants, et les lecteurs OpenSpec à factoriser une fois leurs motifs réécrits (sprint 3).

**Critère de sortie.** Toute classe et toute méthode publique de production a un appelant de production, hors des exceptions listées avec leur raison dans la règle, et les trois lecteurs OpenSpec partagent une seule analyse de provenance et d'étapes.

**Charge.** 3,25 à 10 j.

**Ordre interne.** AUD-QUA-27 avant AUD-QUA-28; AUD-QUA-27 avant AUD-QUA-38.

**Prérequis des sprints antérieurs.** AUD-QUA-34 dépend de AUD-QUA-29 (sprint 3); AUD-QUA-34 dépend de AUD-SEC-20 (sprint 3).

| Constat | Sévérité | Effort | Statut au 23/12 | Titre |
|---|---|---|---|---|
| AUD-QUA-27 | Moyenne | M | Fermé avec réserve | Dix classes de morpheus-application (1 212 lignes) ne sont référencées par aucune source de production, dont LocalSourceWatcher que la documentation présente comme appliqué |
| AUD-QUA-28 | Moyenne | M | Fermé avec réserve | 21 méthodes publiques et 8 fabriques de records n'ont d'appelant que dans les tests, trou de la règle qui compte les tests comme références |
| AUD-QUA-34 | Faible | M | Fermé | Le refus de budget et le refus de source illisible sont recopiés entre les lecteurs synthetic et Markdown, et les trois lecteurs OpenSpec recopient provenance, preuve et analyse des étapes de scénario |
| AUD-QUA-38 | Faible | S | Fermé | Le refus d'un plan d'application de delta imprime deux HashSet et choisit l'identifiant réutilisé signalé selon l'ordre de hachage |

## Sprint 9 — Le socle des transports

**Pourquoi ici.** Le socle commun des transports HTTP et CLI : table d'erreurs recopiée, services qui rendent Object, aide hors des classes de capacité. Après le sprint 3, qui touche déjà l'API locale.

**Critère de sortie.** La correspondance échec / statut HTTP existe une fois et chacune de ses branches est exercée, et l'aide de la CLI vit dans les classes de capacité.

**Charge.** 2,75 à 9 j.

**Ordre interne.** AUD-ARC-31 avant AUD-QUA-35.

**Prérequis des sprints antérieurs.** aucun.

| Constat | Sévérité | Effort | Statut au 23/12 | Titre |
|---|---|---|---|---|
| AUD-QUA-30 | Moyenne | S | Fermé avec réserve | La table « échec → statut HTTP » est recopiée dans cinq gestionnaires, déjà divergents, et ses branches 409 et 500 ne sont exercées dans aucun des quatre routeurs |
| AUD-ARC-31 | Faible | S | Fermé | L'aide de la CLI est répartie entre MorpheusCli et 113 appels println de MorpheusMain, hors des classes de capacité |
| AUD-QUA-35 | Faible | M | Fermé avec réserve | 51 méthodes de production dépassent 60 lignes ; MorpheusMain.run en compte 191 dont 113 println d'aide, et scanRoot 183 avec un bloc de refus recopié quatre fois |
| AUD-QUA-36 | Faible | M | Fermé avec réserve | Les 19 services de l'adaptateur HTTP exposent 91 méthodes publiques qui rendent Object |
| AUD-QUA-39 | Faible | S | Fermé avec réserve | Deux Javadoc de production citent des identifiants de constat (MCP-2, MCP-3) |

## Sprint 10 — Chantiers de fond

**Pourquoi ici.** Deux chantiers longs, qui touchent tous les transports ou les deux stores. Volontairement petit : ces lots demandent des arbitrages écrits que la charge ne compte pas.

**Critère de sortie.** Un projet publié porte son provider et aucune classe de transport ne construit un lecteur OpenSpec, et chaque invariant de persistance est écrit une seule fois.

**Charge.** 4 à 11 j.

**Ordre interne.** aucune contrainte : l'ordre du tableau, par sévérité, suffit.

**Prérequis des sprints antérieurs.** aucun.

| Constat | Sévérité | Effort | Statut au 23/12 | Titre |
|---|---|---|---|---|
| AUD-ARC-25 | Moyenne | M | Fermé avec réserve | La publication d'un projet est câblée sur OpenSpec en dur dans 5 classes de transport, et un projet ne porte aucun provider |
| AUD-QUA-33 | Moyenne | L | Fermé avec réserve | Les invariants de persistance sont écrits deux fois, dans store-memory et store-sqlite : 66 messages d'erreur métier identiques |

## Sprint 11 — Reliquats de décembre

**Pourquoi ici.** Les constats nés des revérifications du 19 et du 22 décembre : un mode d'échec propre au correctif d'AUD-SEC-22, trois avis Jackson parus après l'audit, des ADR acceptés restés en arrière du code, et une suppression de CVE devenue inutile au passage à SQLite 3.55. Aucun ne dépend d'un autre ; AUD-SEC-26 et AUD-DEP-42 sont des corrections S à prendre en tête.

**Critère de sortie.** Le fichier de capacité locale n'existe jamais avec d'autres droits que rw-------, aucune dépendance livrée n'est visée par un avis connu sans décision écrite, aucune suppression de CVE ne vise une version qui n'est plus livrée, et aucun ADR accepté ne nomme une classe ou un test absent de l'arbre.

**Charge.** 2,25 à 8 j.

**Ordre interne.** aucune contrainte : l'ordre du tableau, par sévérité, suffit.

**Prérequis des sprints antérieurs.** aucun.

| Constat | Sévérité | Effort | Statut au 23/12 | Titre |
|---|---|---|---|---|
| AUD-SEC-26 | Élevée | S | Fermé | Le fichier de capacité de l'API locale est créé lisible avant d'être durci : un autre compte qui l'ouvre dans cette fenêtre lit ensuite le jeton par son descripteur |
| AUD-ARC-33 | Moyenne | M | Fermé avec réserve | Quatre ADR acceptées décrivent un état disparu : trois nomment des classes supprimées et citent des tests qui n'existent plus, une quatrième une racine de composition retirée |
| AUD-DEP-42 | Moyenne | S | Fermé | Jackson 3.3.0 est visé par trois avis publiés le 15/12/2026 (CVE-2026-142546, CVE-2026-142547, CVE-2026-150521) corrigés en 3.3.1, et quatre outils du build ont une GA plus récente |
| AUD-ARC-34 | Faible | S | Ouvert | La porte des types publics sans appelant exempte tout le module SDK, hôte de plugins compris, que l'ADR qui le sépare déclare « jugé comme tout code du produit » |
| AUD-DEP-43 | Faible | S | Ouvert | La suppression de CVE-2026-119586 survit au passage à SQLite 3.55, hors de la plage que vise l'avis, et base="true" empêche le scan de le signaler |
| AUD-QUA-41 | Faible | S | Ouvert | Un « ### Requirement: » écrit en exemple dans un bloc de code hors d'une section de delta rend la lecture des deltas PARTIAL |

## Constats Info, hors sprint

Ils documentent ce qui tient et ne demandent aucune action. Ceux qui bornent un risque sont à **ne pas corriger** par erreur :

- **AUD-ARC-32** (tient au 23/12) — Info : les racines de composition, les cycles nommés et l'isolement du transport MCP tiennent exactement ce qu'annoncent ADR-0162 et ADR-0165
- **AUD-DEP-39** (ne tient plus au 23/12) — Info : hors Reactor et du scanner Sonar, toutes les dépendances et tous les outils de build vérifiés sont à la dernière version GA publiée au 17/11/2026
- **AUD-DEP-40** (tient au 23/12) — Info : les 3 suppressions Dependency-Check tiennent : bornées à un purl ou à un fichier, justifiées, et CVE-2026-119586 vise bien le shell sqlite3 que MORPHEUS ne livre pas
- **AUD-DEP-41** (tient au 23/12) — Info : la release Windows 1.2.2 sortirait non signée Authenticode ; release.yml ne passe aucun -SigningState et la déclaration de signature est vide
- **AUD-PRF-31** (tient au 23/12) — Info : lecture du contenu métier en 16 requêtes, écriture de traçabilité à coût constant, journaux paginés par index et scan d'inventaire borné tiennent — à ne pas « corriger »
- **AUD-QUA-40** (tient au 23/12) — Info : ce qui tient — aucun marqueur de dette, aucun catch silencieux non expliqué, HashMap/HashSet cantonnés aux index et aux contrôles d'unicité, aucun UNKNOWN converti
- **AUD-SEC-25** (tient au 23/12) — Info : la façade remote ne laisse aucune contrebande de paramètres ni de chemin vers le saut interne, et l'authentification reste à temps constant
- **AUD-TST-36** (tient au 23/12) — Info : ce qui tient — aucun @Disabled, skips d'hypothèse refusés au build, aucun port fixe lié, aucune date future proche, ratchets et plafonds égaux à leurs preuves
