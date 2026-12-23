# Audit MORPHEUS du 17 novembre 2026 — plan d'action

> **État au 23 décembre 2026.** Les trois temps de ce plan sont livrés et soldés. Restent trois constats Faibles du sprint 11
> de [`sprints.md`](sprints.md) (AUD-QUA-41, AUD-ARC-34, AUD-DEP-43), chacun de taille S. Voir
> [`reverification-2026-12-23.md`](reverification-2026-12-23.md).

Classement **par urgence**, en trois temps. Il vit à côté de l'ordre d'exécution de [`sprints.md`](sprints.md) et ne le remplace pas :
quand les deux divergent, **c'est l'ordre des sprints qui s'applique**, parce qu'une action urgente dont le prérequis n'est pas livré ne peut pas être vérifiée.
Ici, ils divergent peu : les quatre Élevées sont toutes au sprint 3, que précèdent seulement deux sprints courts de remise d'aplomb des mesures et des signaux.

## Immédiat — les Élevées et la sécurité rapide (6)

À engager dès que les sprints 1 et 2 ont rendu fiables les validateurs et les signaux de régression. Si une exposition remote existe déjà, AUD-SEC-19 et AUD-SEC-20 n'attendent pas : ce sont les deux seuls défauts atteignables sans compte MORPHEUS.

| Constat | Sévérité | Effort | Sprint | Dépend de | Titre |
|---|---|---|---|---|---|
| AUD-QUA-29 | Élevée | S | 3 | — | Le lecteur de deltas OpenSpec ignore les blocs de code à l'intérieur d'une exigence, contrairement au lecteur de spécifications courantes : même texte, contenu différent |
| AUD-SEC-19 | Élevée | M | 3 | — | Le serveur HTTPS remote garde ouverte sans limite de temps ni de nombre une connexion non authentifiée bloquée au milieu de la poignée TLS ou des en-têtes |
| AUD-SEC-20 | Élevée | S | 3 | — | Neuf expressions régulières du provider OpenSpec ont un coût quadratique : une ligne de 80 000 caractères coûte 19 s, et une ligne piégée bloque une synchronisation et un worker de base sans réagir à l'interruption |
| AUD-SEC-21 | Moyenne | S | 3 | — | Le fichier d'identités remote est chargé sans vérifier ses propres permissions ni son propriétaire, alors qu'ADR-0105 fonde le modèle de menace sur un fichier rw------- |
| AUD-SEC-22 | Élevée | M | 3 | — | L'API locale n'authentifie aucun appelant : tout autre compte de la machine peut enregistrer un répertoire arbitraire, le synchroniser et modifier la base de l'opérateur |
| AUD-SEC-23 | Moyenne | S | 3 | — | Un lecteur remote fait évaluer jusqu'à environ 1 000 appels de fonction Java par ligne de requirement, et une erreur SQL au-delà : le nombre de termes de recherche n'est pas borné |

## Court terme — un mois (44)

Les Moyennes et Faibles qui ne demandent pas d'arbitrage d'architecture.

| Constat | Sévérité | Effort | Sprint | Dépend de | Titre |
|---|---|---|---|---|---|
| AUD-QUA-32 | Moyenne | M | 1 | — | Le comptage déclaré/généré des ratchets de présence (ADR-0089) est recopié 18 fois dans les validateurs, à côté d'un répertoire scripts/lib qui existe |
| AUD-TST-29 | Moyenne | S | 1 | — | Les validateurs parcourent tout l'arbre depuis la racine sans écarter .claude/worktrees/ : validate-d2 échoue au compte des POM et les comptes Surefire de m19 à m27 et de d2 lisent les copies de travail |
| AUD-DEP-34 | Faible | S | 1 | — | ci.yml annule le run en cours sur main à chaque nouveau merge : un commit fusionné peut n'avoir ni verdict CI ni analyse Sonar, contrairement à ce que dit le workflow |
| AUD-DEP-35 | Faible | S | 1 | — | Le job verify de ci.yml, le plus long et le seul requis sur Windows, n'a pas de timeout-minutes, alors que les 15 autres jobs des 5 workflows en ont un |
| AUD-TST-30 | Faible | S | 1 | — | Un test désactivé sur les deux plateformes de CI par une condition d'OS passe le gate des tests sautés et reste compté dans testsMinimum |
| AUD-TST-33 | Faible | S | 1 | — | Le crédit emprunté n'a aucune preuve conservée : sa mesure qualifiée (801/380 au 30/10) est sous celle qu'impliquent les preuves du 07/11 (802/383), et son maximum reste au sommet de sa fenêtre (873/413) |
| AUD-TST-34 | Faible | S | 1 | — | Trois assertions d'ordre textuel passent à vide si leur ancre de gauche disparaît (indexOf = -1) |
| AUD-TST-35 | Faible | S | 1 | — | Six assertions tautologiques `assertTrue(x != null)` et un test sans assertion, dont un test nommé « le catalogue contient les outils portfolio » qui n'en vérifie aucun |
| AUD-QUA-31 | Moyenne | S | 2 | — | Treize sous-commandes CLI rendent un défaut interne avec le code 4 (STATE_ERROR) quand le socle commun et `server` rendent 10 (INTERNAL_ERROR), sans le compter |
| AUD-TST-31 | Moyenne | M | 2 | — | morpheus-store-sqlite a la couverture propre la plus basse des modules produit (81,15 % / 70,58 %) et porte 421 des 802 lignes de crédit emprunté |
| AUD-TST-32 | Moyenne | S | 2 | — | Les budgets de nœuds et de liens de TraceabilityTraversalService ne sont testés que dans morpheus-architecture-tests ; le module application ne teste que la troncature en profondeur |
| AUD-PRF-30 | Faible | M | 2 | — | Les budgets M19 ne mesurent ni les rapports qualité, ni l'orchestration, ni l'évaluation de politiques, ni le portfolio |
| AUD-QUA-37 | Faible | S | 2 | — | Les échecs de nettoyage après commit de SqliteTransactionRunner ne sont écrits que dans System.Logger, hors de l'OperationalRecorder qui compte tous les autres échecs supprimés |
| AUD-SEC-24 | Moyenne | M | 3 | — | Un lecteur remote lance un JVM pair MINOS/NEXUS par requête et peut tenir les 8 workers de base 20 s chacun, sans voie de concurrence dédiée |
| AUD-DEP-32 | Faible | M | 3 | — | Un principal de rôle READ peut faire tourner le journal d'accès distant (5 fichiers de 4 Mio) jusqu'à en chasser les traces des écritures et des actions d'administration |
| AUD-DEP-30 | Moyenne | M | 4 | — | Reactor est tenu sur reactor-core 3.7.19, version touchée par CVE-2026-47863 et CVE-2026-47857 (opérateurs non appelés par MORPHEUS), sur une ligne 3.7 qui ne reçoit plus de correctif open source |
| AUD-DEP-31 | Moyenne | S | 4 | AUD-DEP-30 | Aucun gate ne relie la version du SDK MCP à la ligne Reactor importée : un bump vers mcp 2.2.0 (bâti sur reactor-core 3.9.0-RC1) tournerait sans alerte sur reactor-core 3.7.19 |
| AUD-DEP-33 | Faible | S | 4 | — | Les jobs de release exécutent Maven, jpackage et, sous Windows, toute la chaîne M28 avec id-token: write et attestations: write dans leur portée |
| AUD-DEP-36 | Faible | S | 4 | — | sonar-maven-plugin 5.5.0.6356 est épinglé en ligne de commande, hors pluginManagement et hors de portée de Dependabot : quatre versions de retard (5.9.0.7382 publiée le 16/11/2026) |
| AUD-DEP-37 | Faible | S | 4 | — | classify-sonar-quality-gate.sh envoie SONAR_TOKEN à l'URL lue dans le premier report-task.txt trouvé sous le workspace, sans vérifier l'hôte |
| AUD-DEP-38 | Faible | M | 4 | — | Aucune configuration Maven ne renforce l'intégrité des artefacts téléchargés : ni .mvn/maven.config, ni --strict-checksums, ni sommes de contrôle de confiance |
| AUD-PRF-21 | Moyenne | M | 5 | — | L'état d'orchestration d'un changement recalcule 10 fois le rapport de complétude de tout le snapshot et recharge 20 fois son contenu métier |
| AUD-PRF-22 | Moyenne | M | 5 | AUD-PRF-21 | L'évaluation de gouvernance recalcule un rapport complet par règle, sans mémoïsation, jusqu'à 4 096 règles, et lit les overrides une requête par règle |
| AUD-PRF-23 | Moyenne | M | 5 | — | Le contrôle des requirements orphelins fait deux lectures complètes de liens (avec preuves) par requirement CURRENT pour tester une absence |
| AUD-PRF-24 | Moyenne | S | 5 | — | Chaque lecture de liens de traçabilité exécute une requête de preuves par lien et revérifie le snapshot à chaque appel |
| AUD-PRF-26 | Faible | S | 5 | — | N+1 résiduels à la lecture : historique et attributs par référence externe, candidats par conflit de composition |
| AUD-PRF-25 | Moyenne | M | 6 | — | Les références inter-projets d'un portfolio sont chargées en entier puis paginées en mémoire, et chaque ajout relit toute la table du portfolio |
| AUD-ARC-28 | Faible | S | 6 | — | Les deux paquets de morpheus-store-sqlite forment un cycle adapter <-> runtime qu'aucune règle anti-cycle ne couvre |
| AUD-PRF-27 | Faible | S | 6 | — | La vérification de schéma de chaque opération recharge 24 scripts de migration deux fois depuis le classpath et les rehache |
| AUD-PRF-28 | Faible | S | 6 | — | L'index idx_policy_audit_pack (pack_id, at, id) n'est plus lu depuis V021 mais reste maintenu à chaque écriture d'audit |
| AUD-PRF-29 | Faible | S | 6 | — | 21 commandes CLI relisent à chaque lancement tout l'historique des snapshots de chaque projet pour trouver les publications interrompues |
| AUD-ARC-24 | Moyenne | S | 7 | — | La vue en blocs arc42 dessine trois arêtes provider -> SDK qu'un test interdit et omet 13 arêtes compile entre adaptateurs |
| AUD-ARC-26 | Moyenne | S | 7 | — | ADR-0129 affirme que le launcher ne dépend pas du SDK provider, alors que morpheus-cli le compile et que le probe l'exige sur son classpath |
| AUD-ARC-27 | Faible | S | 7 | — | L'outil MCP de découverte des plugins est mort en production et porte seul l'arête POM morpheus-mcp -> morpheus-provider-sdk |
| AUD-ARC-29 | Faible | S | 7 | AUD-ARC-27 | Le serveur MCP est le seul transport dont aucune règle n'interdit d'atteindre une intégration MINOS/NEXUS ou l'hôte de plugins |
| AUD-TRV-09 | Faible | S | 7 | — | Le code de production du probe lit la propriété de test surefire.test.class.path avant java.class.path |
| AUD-QUA-28 | Moyenne | M | 8 | AUD-QUA-27 | 21 méthodes publiques et 8 fabriques de records n'ont d'appelant que dans les tests, trou de la règle qui compte les tests comme références |
| AUD-QUA-34 | Faible | M | 8 | AUD-QUA-29, AUD-SEC-20 | Le refus de budget et le refus de source illisible sont recopiés entre les lecteurs synthetic et Markdown, et les trois lecteurs OpenSpec recopient provenance, preuve et analyse des étapes de scénario |
| AUD-QUA-38 | Faible | S | 8 | AUD-QUA-27 | Le refus d'un plan d'application de delta imprime deux HashSet et choisit l'identifiant réutilisé signalé selon l'ordre de hachage |
| AUD-QUA-30 | Moyenne | S | 9 | — | La table « échec → statut HTTP » est recopiée dans cinq gestionnaires, déjà divergents, et ses branches 409 et 500 ne sont exercées dans aucun des quatre routeurs |
| AUD-ARC-31 | Faible | S | 9 | — | L'aide de la CLI est répartie entre MorpheusCli et 113 appels println de MorpheusMain, hors des classes de capacité |
| AUD-QUA-35 | Faible | M | 9 | AUD-ARC-31 | 51 méthodes de production dépassent 60 lignes ; MorpheusMain.run en compte 191 dont 113 println d'aide, et scanRoot 183 avec un bloc de refus recopié quatre fois |
| AUD-QUA-36 | Faible | M | 9 | — | Les 19 services de l'adaptateur HTTP exposent 91 méthodes publiques qui rendent Object |
| AUD-QUA-39 | Faible | S | 9 | — | Deux Javadoc de production citent des identifiants de constat (MCP-2, MCP-3) |

## Fond — chantiers structurels (4)

Chacun demande une décision écrite avant l'implémentation : remplacer ou clarifier un ADR (ADR-0129, ADR-0169, ADR-0150, DATA-0125), ou décider le sort d'une capacité.

| Constat | Sévérité | Effort | Sprint | Dépend de | Titre |
|---|---|---|---|---|---|
| AUD-ARC-30 | Faible | M | 7 | AUD-ARC-26 | Le SDK publié aux auteurs de plugins mêle le SPI (3 types utilisés par un plugin) et l'hôte (6 types utilisés par les transports) dans un seul paquet public |
| AUD-QUA-27 | Moyenne | M | 8 | — | Dix classes de morpheus-application (1 212 lignes) ne sont référencées par aucune source de production, dont LocalSourceWatcher que la documentation présente comme appliqué |
| AUD-ARC-25 | Moyenne | M | 10 | — | La publication d'un projet est câblée sur OpenSpec en dur dans 5 classes de transport, et un projet ne porte aucun provider |
| AUD-QUA-33 | Moyenne | L | 10 | — | Les invariants de persistance sont écrits deux fois, dans store-memory et store-sqlite : 66 messages d'erreur métier identiques |

## Dépendances entre tâches

Les neuf dépendances réelles, toutes respectées par l'ordre des sprints :

- **AUD-DEP-31** dépend de **AUD-DEP-30** — Le gate qui lie le SDK MCP à la ligne Reactor encode la ligne choisie : la décision sur Reactor doit être prise avant.
- **AUD-PRF-22** dépend de **AUD-PRF-21** — La mémoïsation du rapport par évaluation réutilise la variante d'évaluation qui accepte un rapport déjà calculé, introduite par la correction de l'orchestration.
- **AUD-ARC-29** dépend de **AUD-ARC-27** — Interdire com.morpheus.sdk.. depuis le serveur MCP casse le build tant que l'outil mort porte l'arête mcp -> sdk.
- **AUD-ARC-30** dépend de **AUD-ARC-26** — Séparer SPI et hôte dans le SDK suppose que la décision d'architecture dise d'abord qui dépend de quoi : l'ADR doit être réécrit avant l'implémentation.
- **AUD-QUA-28** dépend de **AUD-QUA-27** — Une partie des méthodes sans appelant de production vit dans les classes mortes : les retirer d'abord évite de resserrer la règle deux fois.
- **AUD-QUA-34** dépend de **AUD-QUA-29** — Factoriser l'analyse partagée des lecteurs OpenSpec suppose d'abord d'aligner leur traitement des blocs de code, sinon la factorisation fige l'écart.
- **AUD-QUA-34** dépend de **AUD-SEC-20** — QUA-09 factorise les lecteurs OpenSpec dont SEC-02 réécrit les neuf motifs (OpenSpecCurrentSpecificationReader.java:46-50, OpenSpecRequirementDeltaReader.java:45-49, OpenSpecChangeMetadataReader.java:42-44) : factoriser avant figerait des motifs quadratiques dans le code partagé. L'ordre des sprints (3 puis 8) le respecte déjà ; l'arête le rend explicite.
- **AUD-QUA-38** dépend de **AUD-QUA-27** — Le refus imprimé par HashSet vit dans une classe du lot mort ; la corriger avant de savoir si elle survit serait du travail perdu.
- **AUD-QUA-35** dépend de **AUD-ARC-31** — La méthode la plus longue, MorpheusMain.run, l'est surtout par l'aide en println : la déplacer d'abord vide la moitié du constat.
