# Audit MORPHEUS du 27 décembre 2026 : constats

Révision `b808fef3` (`origin/main`). **40 constats restent à traiter**, 41 au total : 2 Élevée, 10 Moyenne, 28 Faible, 1 Info, aucune Critique.
Triés par sévérité puis par axe principal ; les constats Documentation viennent en dernier. L'ordre d'exécution est dans [`sprints.md`](sprints.md), les mêmes données dans [`findings.json`](findings.json).

Les identifiants continuent la numérotation des campagnes précédentes : aucun ne désigne deux constats. AUD-QUA-43, 45, 46 et 47 ne sont pas publiés : fusionnés avec AUD-ARC-35 et AUD-ARC-37, ou reclassés en AUD-DOC-13 et 14.

| Constat | Sévérité | Axes | Effort | Sprint | Dépend de | Titre |
|---|---|---|---|---|---|---|
| AUD-QUA-42 | Élevée | Qualité | S | 1 | — | Une règle CONSTRAINT\_GUARD rend PASS quand son changement est absent du snapshot ou archivé |
| AUD-DEP-44 | Élevée | Dépendances, Qualité, Tests | S | 1 | — | Un répertoire de données choisi sous le répertoire du programme est effacé par la mise à jour Windows, puis par la désinstallation, sans refus ni avertissement |
| AUD-ARC-35 | Moyenne | Architecture, Qualité, Documentation | M | 4 | — | Un projet ou un changement absent reçoit une réponse différente selon la commande ou la route : sept classes CLI rendent 4 au lieu de 3, six commandes rendent 0, cinq routes HTTP rendent 409 au lieu de 404 |
| AUD-ARC-36 | Moyenne | Architecture, Qualité | M | 5 | — | L’unification de la synchronisation laisse composition sync hors du cas d’usage : la commande publie depuis la classe CLI sans toucher l’état de synchronisation, et le sync suivant remplace le snapshot composé sans le dire |
| AUD-SEC-27 | Moyenne | Sécurité | S | 3 | — | La copie avant migration et la sauvegarde SQLite sont lisibles selon l'umask pendant toute leur écriture, et la base neuve l'est entre sa création et son durcissement |
| AUD-SEC-30 | Moyenne | Sécurité | S | 3 | — | Deux règles allow partagées de .claude/settings.json approuvent sans question toute commande PowerShell dont le texte contient un chemin de la forme scripts/….ps1 ou .claude/hooks/….ps1 |
| AUD-TST-37 | Moyenne | Tests, Qualité | S | 2 | — | Les ratchets de présence sont restés à la mesure du 15/12 : 558 tests déclarés, dont 206 d’architecture, peuvent disparaître sans refus, contre une marge annoncée de 10 |
| AUD-PRF-32 | Moyenne | Performance | M | 5 | — | Une première synchronisation valide chaque identité neuve dans sa propre transaction : 10 264 validations sur ce dépôt, 5 à 8 s mesurées contre moins de 0,1 s en une seule transaction |
| AUD-PRF-33 | Moyenne | Performance, Architecture | M | 5 | — | L'archive OpenSpec consomme une borne de 100 000 lignes que rien ne permet de régler : ce dépôt en occupe environ 60 000, et environ 340 changements archivés suffisent à faire refuser toute la synchronisation |
| AUD-DEP-45 | Moyenne | Dépendances, Qualité, Documentation | S | 1 | — | L'installeur oublie les répertoires personnalisés à la mise à jour et rebranche par défaut les clients MCP JSON sur la base par défaut, même en silencieux |
| AUD-DEP-46 | Moyenne | Dépendances, Qualité, Tests | S | 1 | AUD-DEP-45 | La réparation annoncée pour Copilot CLI, Claude Code et Codex ne fait rien : Install-CliClient sort sans agir, sans avertir et sans journaliser |
| AUD-ARC-37 | Faible | Architecture, Qualité | S | 4 | AUD-QUA-42 | Un changement archivé reçoit trois réponses selon la lecture : rendu par get\_change, « change not found » par get\_change\_status et get\_blocking\_conditions, page vide en succès par constraints evaluate |
| AUD-ARC-38 | Faible | Architecture, Qualité | S | 4 | — | Les refus nommés d’une synchronisation sont énumérés par chaque transport, et HTTP en omet trois : il rend 500 là où la CLI rend STATE\_ERROR et MCP un refus lisible |
| AUD-ARC-39 | Faible | Architecture, Qualité | S | 4 | — | L’état de synchronisation, le statut d’un changement et ses conditions bloquantes sont projetés deux fois, en HTTP et en MCP, sans classe partagée ni test de convergence |
| AUD-ARC-40 | Faible | Architecture, Qualité | S | 4 | — | L’accès au répertoire d’un projet enregistré est écrit dans les trois transports, et la CLI rend USAGE (2) quand le répertoire a disparu, au lieu d’un refus d’état |
| AUD-QUA-44 | Faible | Qualité, Documentation | S | 5 | — | sync --revision sans source modifiée change la révision de l'état de synchronisation mais pas celle du snapshot ACTIVE |
| AUD-SEC-28 | Faible | Sécurité, Tests | S | 3 | — | Le journal d'accès distant et le journal opérationnel naissent lisibles à chaque rotation, et un fichier déjà présent en 0644 n'est jamais durci |
| AUD-SEC-29 | Faible | Sécurité | S | 3 | — | Un lien symbolique à la place de openspec/changes/archive fait énumérer un répertoire hors de l'espace de travail, et ses noms de dossiers reviennent dans le refus |
| AUD-SEC-31 | Faible | Sécurité, Dépendances | S | 3 | — | Les deux marketplaces de plugins Claude Code activés par le dépôt suivent une branche mobile, alors que les actions GitHub sont épinglées par SHA |
| AUD-TST-38 | Faible | Tests, Architecture | S | 2 | — | La règle qui réserve la lecture des changements archivés à trois classes, et celle des lectures non bornées d’exigences, ne voient pas un appel écrit en référence de méthode |
| AUD-TST-39 | Faible | Tests | S | 2 | — | Le test des écrivains du journal bloque le build au lieu d’échouer si un enregistrement manque : readLine attend sans borne sur un tube nommé |
| AUD-TST-40 | Faible | Tests | S | 2 | — | Deux des quatre tests des hooks passent au vert sous Linux sans rien vérifier, par un retour anticipé que le gate des tests sautés ne voit pas |
| AUD-PRF-34 | Faible | Performance | S | 5 | — | Les lectures qui écartent les archives les chargent d'abord toutes depuis SQLite : 10 406 lignes lues pour 4 226 utiles sur ce dépôt |
| AUD-PRF-35 | Faible | Performance | S | 5 | — | analyze\_change relit toutes les archives du workspace pour un changement qui ne peut pas être archivé : environ 300 ms contre 65 à 83 ms, et 10 264 lectures d'identité au lieu de 4 084 |
| AUD-DEP-47 | Faible | Dépendances, Qualité | S | 2 | — | Une répétition de release en attente peut être annulée par un autre lancement de la lane nocturne : toutes ses exécutions partagent un seul groupe de concurrence |
| AUD-DEP-48 | Faible | Dépendances, Qualité | S | 1 | — | Les répertoires choisis en mode Avancé ne sont transmis qu'aux clients MCP : la CLI lancée au terminal reste sur la base par défaut |
| AUD-PRF-36 | Info | Performance | S | — | — | Chaque publication ajoute 8,8 Mo à la base sur ce dépôt, dont environ la moitié pour les changements archivés recopiés à l’identique |
| AUD-DOC-01 | Moyenne | Documentation | S | 6 | — | Le guide des requêtes filtre et projette les exigences sur un champ « status » qui n'existe pas : cinq commandes d'exemple sont refusées |
| AUD-DOC-02 | Faible | Documentation | S | 6 | — | La page du provider OpenSpec donne pour connus et non corrigés trois écarts de lecture des blocs de code que le lecteur de deltas ne présente plus |
| AUD-DOC-03 | Faible | Documentation | S | 6 | — | Deux pages disent que la CI exécute le gate M21 sur Windows, alors que la jambe Windows exécute M28 ou un simple clean verify ; deux autres taisent la différence |
| AUD-DOC-04 | Faible | Documentation | S | 6 | — | La page des surfaces publiques affirme qu'aucune garde ne vérifie la colonne cli du manifeste, alors qu'un test la compare dans les deux sens |
| AUD-DOC-05 | Faible | Documentation, Sécurité | S | 6 | — | La page développeur du serveur distant admet le mot de passe TLS par propriété JVM, que le lancement refuse, et oublie six des 23 champs du statut |
| AUD-DOC-06 | Faible | Documentation | S | 6 | — | Trois pages réduisent ce que retire --tools core à l'administration des portefeuilles, vues et packs, alors que le profil retire 35 outils sur 62 |
| AUD-DOC-07 | Faible | Documentation | S | 6 | — | L'aide et deux phrases sur la ligne de commande ne suivent plus le parseur : pagination de policy audit, place des options globales, aide par commande |
| AUD-DOC-08 | Faible | Documentation, Qualité | S | 6 | — | Des consignes d'agent font chercher des chaînes dans des fichiers qui ne les portent plus et concluent sur un gate de couverture qui n'exécute rien |
| AUD-DOC-09 | Faible | Documentation | M | 6 | — | Les index vivants présentent comme référence du modèle et des ports quatre brouillons de cadrage du 22 juillet dont des types n'existent pas |
| AUD-DOC-10 | Faible | Documentation | S | 6 | — | Six énoncés isolés de pages actives décrivent un état dépassé : suivi NVD, clé NVD, section du README, version 1.2.1, découverte par MCP, constante absente |
| AUD-DOC-11 | Faible | Documentation, Tests | S | 6 | — | Des pages de spécification citent comme preuve quatre méthodes de test inexistantes et gardent « changement actif » pour des changements archivés |
| AUD-DOC-12 | Faible | Documentation, Qualité | S | 6 | — | Le compteur source-watch reste documenté pour l’exploitant alors qu’aucun code ne l’incrémente ; l’écart est noté comme question ouverte dans une page de spécification |
| AUD-DOC-13 | Faible | Documentation, Qualité | S | 6 | AUD-PRF-33 | CLI.md conseille d'archiver des changements pour repasser sous la borne de lecture, alors que la 1.2.5 lit et compte les archives |
| AUD-DOC-14 | Faible | Documentation, Qualité | S | 6 | — | Deux pages durables disent que le refus d'un provider non embarqué nomme les providers disponibles, le message ne nomme que le provider enregistré |

## Élevée

### AUD-QUA-42 : Une règle CONSTRAINT\_GUARD rend PASS quand son changement est absent du snapshot ou archivé

**Sévérité** Élevée · **Axes** Qualité · **Effort** S · **Sprint 1 (Ne rien perdre, ne rien laisser passer)** · **Statut** Ouvert

**Preuve.** EXÉCUTÉ (javac/java nus, stores mémoire, vrai lecteur OpenSpec, : un changement actif porte une contrainte ; la garde de sévérité BLOCKER rend UNKNOWN « constraint blocking semantics are unknown ». Le répertoire est déplacé sous openspec/changes/archive/, le projet est resynchronisé : la même règle rend PASS « no explicit blocking constraint observed ». Dans le même essai, la règle LIFECYCLE\_GUARD du même changement lève KnowledgeStoreException « change lifecycle references a change absent from snapshot ». LU : morpheus-application/src/main/java/com/morpheus/application/policy/DefaultPolicyFactResolver.java:64-104 (seul le snapshot ACTIVE manquant donne UNKNOWN ; une page vide tombe sur Fact.pass) ; morpheus-application/src/main/java/com/morpheus/application/query/ConstraintEvaluationQueryService.java:57 (évaluation sur findUnarchivedContent, filtrée par changeId, sans vérifier que le changement existe).

**Impact.** Une garde de gouvernance bloquante s'ouvre en silence : policy evaluate décide PASS (code 0) pour un identifiant erroné, un changement supprimé, ou tout changement qu'on archive, puisque l'archivage lui donne une identité nouvelle. Aucune preuve n'accompagne ce PASS (liste d'évidence vide). C'est la conversion d'une information absente en PASS qu'ADR-0093 et AGENTS.md interdisent. Le code de sortie passe de 4 (UNKNOWN) à 0 (PASS). Seul le cas de l'archivage a été exécuté ; l'identifiant erroné et le changement supprimé sont établis par lecture du même filtre.

**Action.** Dans la garde de contraintes, distinguer « changement absent ou archivé » de « changement sans contrainte » : rendre UNKNOWN avec sa raison dans le premier cas. Écrire d'abord le test qui échoue (changement absent, changement archivé, changement présent sans contrainte = PASS). Rendre UNKNOWN et non lever : une exception fait échouer l'évaluation de toutes les règles, comme le fait aujourd'hui LIFECYCLE\_GUARD.

**Tentative de réfutation.** Cherché une garde en amont : PolicyEvaluationService n'en a aucune et la création d'un pack ne vérifie pas le changement. Tests : ConstraintGuardBudgetTest ne couvre que le budget ; DefaultPolicyFactResolverEvaluationTest tient le refus d'un changement absent pour LIFECYCLE\_GUARD seulement. ADR-0093 dit « Rendre UNKNOWN, avec sa raison, quand l'information manque ». Défaut antérieur au lot 1.2.5 (non introduit par lui) ; le constat Info AUD-QUA-40 (« aucun UNKNOWN converti ») ne l'avait pas vu. SQLite non exécuté : la logique fautive est dans l'application, commune aux deux stores.

**Relecture indépendante.** Tenu, texte corrigé. REJOUÉ sur les sources recompilées à b808fef3 : garde UNKNOWN sur le changement actif ; après archivage et sync, PASS \[APPLICABLE\] « no explicit blocking constraint observed » ; LIFECYCLE\_GUARD lève KnowledgeStoreException. DefaultPolicyFactResolver.java:76-104 : seul un ACTIVE manquant rend UNKNOWN. ADR-0093, décision 4 : « Information absente : UNKNOWN », et Do : rendre UNKNOWN quand l'information manque. MorpheusPolicyCli.java:174 et CLI.md §19 : UNKNOWN sort en 4 et PASS en 0, donc un pipeline passe du refus au succès. Élevée tenue : bug silencieux d'une garde, sans entrée hostile, déclenché par l'archivage normal d'un changement. Pas Critique : la transition de cycle de vie garde son propre contrôle, qui refuse un changement absent.

**Débloque** AUD-ARC-37

### AUD-DEP-44 : Un répertoire de données choisi sous le répertoire du programme est effacé par la mise à jour Windows, puis par la désinstallation, sans refus ni avertissement

**Sévérité** Élevée · **Axes** Dépendances, Qualité, Tests · **Effort** S · **Sprint 1 (Ne rien perdre, ne rien laisser passer)** · **Statut** Ouvert

**Preuve.** Lu, non exécuté (ni PowerShell ni Windows ici). distribution/windows/MORPHEUS.iss:404-411 : la page « Avancé » laisse saisir librement les répertoires de données et de configuration et promet qu'ils « sont conservés lors des mises à jour et de la désinstallation » ; aucun NextButtonClick ni autre contrôle dans le fichier ne les compare au répertoire du programme. distribution/windows/update-installation.ps1:337-339 (Get-LiveEntries) prend toute entrée du répertoire d'installation hors des noms réservés, donc aussi « data ». La transaction la déplace dans .install-rollback (Move-EntriesWhenReleased -Destination $RollbackDir), ne remet que la charge utile, puis Complete-CommittedTransaction supprime ce répertoire (update-installation.ps1:433). La désinstallation supprime {app} en entier (\[UninstallDelete\], Type: filesandordirs ; le commentaire affirme que {app} ne contient que des fichiers programme).

**Impact.** Avec par exemple D:\Outils\MORPHEUS pour le programme et D:\Outils\MORPHEUS\data pour les données, la mise à jour suivante réussit et efface la base, ses copies pre-migration rangées à côté d'elle et la configuration. Contredit ADR GEN-0185, point 5. Condition : mode Avancé et répertoire choisi sous {app} ; l'emplacement par défaut n'est pas touché. La perte est définitive pour ce qui ne se reconstruit pas par une synchronisation : policy packs, portefeuilles, vues enregistrées, audit.

**Action.** Refuser dans l'assistant un répertoire de données ou de configuration égal au répertoire du programme ou situé dessous (chemins résolus) ; un répertoire parent n'est pas touché et reste permis. Dans le moteur, refuser avant tout déplacement une installation dont une entrée vivante porte morpheus.db ou un autre fichier d'état, pour protéger les installations déjà faites ; même contrôle à la désinstallation. Ajouter le scénario à verify-windows-transactional-upgrade.ps1. La garde du moteur est indispensable, car à la mise à jour l'assistant a oublié l'ancienne racine (AUD-DEP-45) : elle peut aussi lire dataRoot et configRoot dans mcp-client-integrations.json. Son refus doit dire où déplacer les données.

**Tentative de réfutation.** Cherché une garde dans MORPHEUS.iss (aucune fonction NextButtonClick), dans configure-mcp-clients\*.ps1 (GetFullPath seulement) et dans le moteur : le marqueur de propriété autorise la mise à jour, il ne protège pas le contenu. Aucun test ne place d'état sous le répertoire d'installation ; le cycle de vie vérifie au contraire qu'un fichier étranger au paquet disparaît (verify-windows-setup-lifecycle.ps1, stale-obsolete-file.txt). Une base tenue ouverte ferait refuser la mise à jour, mais pas une base au repos. L'ADR impose l'inverse. Absent des anciens constats.

**Relecture indépendante.** Tenu, texte corrigé. Relu en entier : MORPHEUS.iss, update-installation.ps1. La suppression a lieu. Mise à jour : Get-LiveEntries (:337-339) ne retire que cinq noms réservés (:529-530) ; tout le reste, « data » compris, part dans .install-rollback ; seules les entrées du payload reviennent ; Complete-CommittedTransaction supprime le rollback (:433). Désinstallation : MORPHEUS.iss:75, filesandordirs sur {app}. Aucune garde ailleurs : pas de NextButtonClick dans le .iss ; Assert-OwnedOrEmptyInstallRoot (:358-365) laisse passer dès que le marqueur existe ; Assert-NoReparsePoint et Assert-NoProgramOpen ne regardent pas le contenu. La page promet le contraire (:406). Copies pre-migration : rangées à côté de la base (SqlitePreMigrationCopy.java:67). Sévérité : Élevée et non Critique, car la perte exige le mode Avancé ET un répertoire sous {app}, hors du défaut et non proposé ; le barème place un défaut sous condition en Élevée. Elle reste irréversible pour ce qui ne se reconstruit pas par sync (policy packs, portefeuilles, vues, audit). Non exécuté : ni PowerShell ni Windows ici.

## Moyenne

### AUD-ARC-35 : Un projet ou un changement absent reçoit une réponse différente selon la commande ou la route : sept classes CLI rendent 4 au lieu de 3, six commandes rendent 0, cinq routes HTTP rendent 409 au lieu de 404

**Sévérité** Moyenne · **Axes** Architecture, Qualité, Documentation · **Effort** M · **Sprint 4 (Une seule réponse par cas sur les trois surfaces)** · **Statut** Ouvert

**Preuve.** Lu à HEAD. Contrat : docs/user/CLI.md:538 (« 3 NOT\_FOUND : projet, snapshot ou entité absente ») et le paragraphe qui suit la table (« 3 quand un identifiant passé en argument ne désigne rien (projet…) ») ; OpenAPI morpheus-v1.yaml, NotFound « Addressed MORPHEUS entity does not exist », StateConflict « Known entity exists but… ». CLI : `new IllegalStateException("project not found: …")`, que CliCommandRun.refuse classe STATE\_ERROR (4), dans MorpheusConstraintSemanticsCli.java:58, MorpheusAcceptanceCriteriaCli.java:58, MorpheusJarvisOrchestrationCli.java:66, MorpheusControlledLifecycleCli.java:75, MorpheusAugmentedContextCli.java:101, MorpheusCompositionCli.java:83, MorpheusExternalIntegrationCli.java:96 ; alors que ProjectWorkspace.java:20 et :31 rendent CliFailure.notFound (3). HTTP : MorpheusJarvisOrchestrationApiService.java:49 et :74, MorpheusControlledLifecycleApiService.java:61 et MorpheusCompositionApiService.java:54 lèvent KnowledgeStoreException, donc 409 par MorpheusHttpFailureResponses (routes orchestration, transition-check, lifecycle-transitions, composition, composition/conflicts), alors que MorpheusProjectSyncApiService.java:104 et les autres services rendent ApiFailure.notFound (404). sync-status : la transcription sync-status-absent-project.txt fixe `exit: 0` et `state: UNKNOWN` pour un projet absent ; get\_sync\_status (MorpheusSyncStatusMcpTools.java:43) ne vérifie pas non plus le projet, HTTP rend 404. Le lot 1.2.5 a créé le point commun, CliProjectSelection.in (:48), mais il rend l’identifiant explicite sans le chercher. Code 0 sur un changement absent : constraints list, decisions list, tasks list (MorpheusChangeCli.java), constraints evaluate et acceptance-criteria list --change (MorpheusAcceptanceCriteriaCli.java:61-70) ; sur un projet jamais enregistré : sync-status. Transcriptions du dépôt : constraints-list-absent-change.txt et sync-status-absent-project.txt (exit 0), contre changes-get-absent-change.txt et sync-absent-project.txt (exit 3). EXÉCUTÉ : SyncFreshnessService sur un projet jamais enregistré rend UNKNOWN.

**Impact.** Un script fondé sur le code de sortie, contrat d’automatisation annoncé au §20 de CLI.md, ne distingue pas un identifiant faux d’un état refusé selon la commande employée ; un client HTTP lit « entité connue » pour un projet qui n’existe pas ; un agent MCP reçoit UNKNOWN pour un projet absent, et l’instruction du serveur l’envoie vers sync\_project, qui refuse. Une faute de frappe dans --change se lit « aucune contrainte », avec un succès.

**Action.** Résoudre le projet une fois par transport : faire vérifier l’existence par CliProjectSelection.in et rendre CliFailure.notFound, faire passer les services HTTP et les outils MCP par un requireProject unique, supprimer les contrôles recopiés. Aligner sync-status et get\_sync\_status. Trancher le code d’un projet sans snapshot ACTIVE (3 dans changes et quality, 4 dans les autres familles). Corriger les tests qui fixent l’écart et l’annoncer dans les notes de version. Contrôler aussi l’existence du changement dans les cinq lectures filtrées par changement, et celle de l’exigence dans acceptance-criteria list --requirement. Tenir la règle par un test de table sur toutes les commandes.

**Tentative de réfutation.** Cherché un ADR ou une page qui réserve ce code 4 ou ce 409 : GEN-0186 point 5 et CLI.md disent le contraire. MorpheusAugmentedContextCliTest.java:175 fixe STATE\_ERROR et la transcription de sync-status fixe 0 : l’écart est testé, pas décidé. AUD-QUA-31 portait sur les défauts internes rendus 4, AUD-QUA-30 sur la table des statuts, pas sur ce refus. Non exécuté.

\[Relevé aussi par l’axe Qualité\] AUD-QUA-31 portait sur les défauts internes (4 contre 10) et sa réserve (3) sur les IllegalStateException non prévues ; ici le refus est prévu et mal classé. ADR-0186 confirme 3 NOT\_FOUND. CliCommandTranscriptTest fige bien le code 0 et se dit « le contrat », mais aucune décision ne justifie l'écart avec CLI.md. CLI non exécutée (dépendances Maven inaccessibles).

**Relecture indépendante.** Tenu, texte corrigé. Relu : les sept classes CLI et leurs lignes sont exactes ; CliCommandRun.java:121-125 rend bien 4 ; ProjectWorkspace.java:20 et :31 rendent 3 ; les cinq routes HTTP (orchestration :49, transition-check :74, lifecycle-transitions :61, composition et composition/conflicts :54) lèvent KnowledgeStoreException, donc 409 (MorpheusHttpFailureResponses.java:82-85). Le compte des commandes à 0 est faux : MorpheusAcceptanceCriteriaCli.java:61-70 rend aussi 0 et une page vide pour un --change absent (BusinessContentQueryService.java:212-221 filtre sans contrôler), alors que MCP (MorpheusAcceptanceCriteriaMcpTools.java:41) et HTTP refusent.

### AUD-ARC-36 : L’unification de la synchronisation laisse composition sync hors du cas d’usage : la commande publie depuis la classe CLI sans toucher l’état de synchronisation, et le sync suivant remplace le snapshot composé sans le dire

**Sévérité** Moyenne · **Axes** Architecture, Qualité · **Effort** M · **Sprint 5 (Synchronisation et archive : la borne et le coût)** · **Statut** Ouvert

**Preuve.** Lu. MorpheusCompositionCli.java:74-116 enchaîne lui-même sonde des providers (:87), lecture multi-provider, publishFull (:109) puis compositions().save (:111), sans SyncStateStore ni inventaire. ADR DATA-0193, décision 5 : « Un cas d’usage de l’application enchaîne scan, plan, lecture, publication, état et reçu ». Déroulé dans le code : après projects add puis composition sync, aucun état n’existe, SyncFreshnessService rend UNKNOWN ; READING\_INSTRUCTIONS (MorpheusMcpServer) demande alors sync\_project ; MorpheusProjectMcpTools.java:121 ne force pas, puisqu’un ACTIVE existe, IncrementalSyncService.decideFullRebuildReason rend NO\_BASELINE et ProjectSynchronization.publish lit le seul provider enregistré. Même issue quand les sources ont changé depuis le dernier sync. Le reçu ne porte aucun champ sur la composition remplacée. SynchronizationHasOneUseCaseArchitectureTest n’interdit que la dépendance à IncrementalSyncService, donc ne voit pas ce second enchaînement. EXÉCUTÉ à la relecture sur les classes du dépôt (stores en mémoire) : après composition sync (2 exigences, fraîcheur UNKNOWN), un sync rend NO\_BASELINE, published=true, 1 exigence, sans diagnostic, et la composition disparaît. Autre effet : après un sync antérieur, une source Markdown modifiée n'est pas vue (FRESH, published=false) alors que l'ACTIVE composé la contient. Relancer composition sync rétablit l'état.

**Impact.** sync-status dit UNKNOWN, ou l’ancienneté du sync précédent, d’un projet qui vient d’être publié. Un agent MCP qui suit l’instruction du serveur retire de l’ACTIVE les entités des autres providers ; composition status répond ensuite qu’il n’y a pas de composition. La publication et l’enregistrement de l’état sont deux écritures : un échec entre les deux laisse un ACTIVE composé sans état, et la règle d’ADR-0084 point 7 (ratio UNKNOWN sur clés dupliquées) n’a plus de quoi s’appliquer.

**Action.** Déplacer l’enchaînement dans un cas d’usage de l’application, frère de ProjectSynchronization, qui scanne les répertoires de tous les providers retenus et clôt le plan. Décider ce que fait sync sur un ACTIVE composé : refuser sans option explicite, ou le dire dans le reçu. Étendre la règle d’architecture à ProjectSnapshotImportService pour les transports.

**Tentative de réfutation.** Le changement synchronize-a-project-through-one-application-use-case l’exclut (« même défaut de forme, traité à part ») et la page project-synchronization le note : c’est un report, pas un choix, et aucun changement ouvert ne le porte (openspec/changes ne contient que archive). La note project.sync du manifeste dit que sync ne lit qu’un provider ; ni l’effet sur sync-status ni le remplacement silencieux ne sont écrits. Déroulé établi par lecture, non exécuté.

**Relecture indépendante.** Tenu, texte corrigé. EXÉCUTÉ, classes du dépôt recompilées, stores mémoire, workspace OpenSpec + Structured Markdown) : projects add puis composition publie 2 exigences, fraîcheur UNKNOWN, composition présente ; le sync suivant rend NO\_BASELINE, published=true, 0 diagnostic, 1 exigence, composition absente. Hors périmètre écrit comme un report (proposal.md archivé du 26/12, « même défaut de forme, traité à part » ; project-synchronization.md:19-20), pas comme un choix. contracts/public-surfaces.tsv:93 dit que project.sync ne lit que le provider enregistré : la portée est documentée, le remplacement silencieux ne l'est pas. Moyenne et non Élevée : relancer composition sync rétablit le snapshot, aucune donnée source n'est perdue.

### AUD-SEC-27 : La copie avant migration et la sauvegarde SQLite sont lisibles selon l'umask pendant toute leur écriture, et la base neuve l'est entre sa création et son durcissement

**Sévérité** Moyenne · **Axes** Sécurité · **Effort** S · **Sprint 3 (Fichiers privés et frontières de confiance)** · **Statut** Ouvert

**Preuve.** Lu : morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/runtime/SqlitePreMigrationCopy.java:70 (VACUUM INTO) puis :75 (hardenFile) ; morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/runtime/SqliteServerMaintenance.java:153 puis :157 pour la sauvegarde ; morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/runtime/SqliteDatabaseSecurity.java:60 (getConnection) puis :61 (hardenFile) pour la base neuve. morpheus-application/src/main/java/com/morpheus/application/files/LocalWritePermissionHardener.java:85-88 : un répertoire déjà présent est conservé (PREEXISTING\_PRESERVED), seule l'écriture par autrui y est refusée, pas la lecture. Mesuré avec le module sqlite3 de Python, umask 022, répertoire 0755 : la base naît vide en 0644 ; une base durcie en 0600 de 20 533 248 octets donne par VACUUM INTO une copie complète en 0644.

**Impact.** Quand le répertoire de données ou de sauvegarde existait déjà et se laisse traverser par d'autres comptes (0755, ou ACL Windows héritée), un autre compte local peut lire la copie pendant toute son écriture, ou garder un descripteur ouvert qui survit au durcissement. La base neuve est durcie encore vide : seul un descripteur ouvert dans l'intervalle y donne accès à la suite. Le passage au schéma 29 déclenche une copie sur chaque base existante. Un répertoire de données créé par l'ouverture directe de la base naît en 0700 et ferme la fenêtre ; le répertoire de sauvegarde, lui, est créé par Files.createDirectories (SqliteServerMaintenance.java:137) avant son durcissement (:139) et reste en 0755 sous umask 022. SECURITY.md:107 promet pourtant que la base et ses sauvegardes sont durcies contre les autres comptes.

**Action.** Créer d'abord la cible vide par LocalWritePermissionHardener.createPrivateFile, puis lancer VACUUM INTO dessus : SQLite accepte une cible vide et garde ses droits (vérifié ici, 0600). Faire de même avant la première ouverture d'une base absente. Ajouter pour les trois chemins un test qui lit les droits dès la création, comme pour le fichier de capacité locale. Retirer les createDirectories qui précèdent hardenDirectory (SqliteServerMaintenance.java:98 et :137).

**Tentative de réfutation.** Même famille qu'AUD-SEC-26, corrigé pour le seul fichier de capacité locale (LocalApiCapabilityFile.java:44, unique appelant de createPrivateFile) ; les fichiers visés ici n'étaient pas couverts. SECURITY.md:29 promet à la copie le même durcissement que la base, sans dire qu'il arrive après l'écriture ; l'extrait lu d'ADR-0184 n'assume pas la fenêtre. Limite : mesuré avec le SQLite de Python, pas avec sqlite-jdbc.

**Relecture indépendante.** Tenu, texte corrigé. La fenêtre existe, et c'est un défaut, pas de la défense en profondeur : SECURITY.md:107 affirme que la base et ses sauvegardes sont durcies contre les autres comptes, et la Javadoc de createPrivateFile (LocalWritePermissionHardener.java:100-104) décrit elle-même le descripteur ouvert avant restriction. Relu : SqlitePreMigrationCopy.java:70 puis :75 ; SqliteServerMaintenance.java:153 puis :157 ; SqliteDatabaseSecurity.java:60 puis :61. Rejoué (SQLite de Python, umask 022) : base neuve 0644, VACUUM INTO 0644, cible vide préparée en 0600 acceptée et restée en 0600. Exécuté avec la vraie classe : Files.createDirectories puis hardenDirectory = PREEXISTING\_PRESERVED, rwxr-xr-x ; hardenDirectory seul = HARDENED, rwx------. Sévérité tenue à Moyenne et non Élevée comme AUD-SEC-26 : pas de secret d'authentification dans ces fichiers, fenêtre brève, répertoires parents souvent privés.

### AUD-SEC-30 : Deux règles allow partagées de .claude/settings.json approuvent sans question toute commande PowerShell dont le texte contient un chemin de la forme scripts/….ps1 ou .claude/hooks/….ps1

**Sévérité** Moyenne · **Axes** Sécurité · **Effort** S · **Sprint 3 (Fichiers privés et frontières de confiance)** · **Statut** Ouvert

**Preuve.** .claude/settings.json:25-26 : « Bash(powershell \* .claude/hooks/\*.ps1\*) » et « Bash(powershell \* scripts/\*.ps1\*) ». Le joker précède ce qui décide de la commande. La documentation de Claude Code (code.claude.com/docs/en/permissions et /errors, consultée via Context7) dit que \* correspond à tout texte, options insérées comprises, et qu'une telle règle les approuve sans invite. Non exécuté dans Claude Code. Il suffit que le texte de la commande contienne un chemin de cette forme, même en commentaire et même si le script n'existe pas. Même forme à la ligne 27 : « Bash(bash scripts/\*.sh \*) ».

**Impact.** Chez tout contributeur qui a approuvé le dossier, un agent trompé par un contenu lu (PR, spécification, sortie d'outil) peut lancer du PowerShell arbitraire par -Command, sans confirmation, dès que la ligne contient un chemin de script attendu. La liste deny ne vise que git push et rm.

**Action.** Écrire le nom exact de chaque script réellement employé, sans joker avant la fin du nom, aux lignes 25 à 27, et ajouter un test qui refuse tout joker placé avant « .ps1 » ou « .sh ». Limite à écrire : « Bash(./mvnw \*) » (l. 23) approuve déjà tout but Maven, y compris un plugin d'exécution ; la correction réduit la surface sans la fermer.

**Tentative de réfutation.** Le hook pre-bash.ps1 ne compense pas : il se déclare fail-open et « not a boundary », et ne bloque que quelques formes. AI\_GOVERNANCE.md:81 décrit ces permissions sans mentionner ce risque. Règles antérieures au lot audité, absentes de anciens.md.

**Relecture indépendante.** Tenu, texte corrigé. .claude/settings.json:25-26 relu. Documentation Claude Code (Context7, code.claude.com/docs/en/permissions et /errors) : le \* tient lieu de tout texte, options insérées comprises ; les mots avant le premier \* limitent seuls la règle ; Claude Code avertit d'une règle dont le \* précède le mot décisif. Les séparateurs shell sont découpés : une commande composée non citée n'est pas couverte, une chaîne passée à -Command l'est. pre-bash.ps1:75 écrit « not a boundary ». Règles posées le 15/08/2026 (6313d0a1).

### AUD-TST-37 : Les ratchets de présence sont restés à la mesure du 15/12 : 558 tests déclarés, dont 206 d’architecture, peuvent disparaître sans refus, contre une marge annoncée de 10

**Sévérité** Moyenne · **Axes** Tests, Qualité · **Effort** S · **Sprint 2 (Les gates disent vrai)** · **Statut** Ouvert

**Preuve.** config/m21-quality-ratchets.properties:8-17 : testsMinimum=3801 et architectureTestsMinimum=1141, posés dix sous 3811 et 1151 exécutions déclarées à e9f6ea9f ; ligne 16 : « A larger gap is a forgotten floor ». Dernier commit sur le fichier : 0fc2d55c (15/12/2026), 58 commits entre e9f6ea9f et HEAD. MESURÉ dans les rapports Surefire du build de cet audit (b808fef3, Windows) : 6 269 exécutions, dont 1 910 générées et 4 359 déclarées, 1 347 d'architecture. Marges : 4 359 − 3 801 = 558 ; 1 347 − 1 141 = 206 ; exécutions générées : 1 910 − 1 872 = 38. Un comptage statique indépendant des @Test donne les mêmes 4 359 et 1 347. Les 32 classes de test créées depuis 3d805c9f portent 184 @Test. Comparaisons : scripts/validate-m21.sh:57 et :67, scripts/validate-m27.ps1:57 et :61. Même défaut qu'AUD-TST-19 (campagne du 09/10), revenu.

**Impact.** Le gate qui répond à « des tests ont-ils été supprimés ? » ne voit plus rien du dernier lot : retirer ses 32 classes neuves laisserait validate-m21 et validate-m27 verts sur ce point. La couverture ne compense pas pour les tests d’architecture, qui portent sur des règles et non sur des lignes.

**Action.** Relever testsMinimum, generatedTestsMinimum et architectureTestsMinimum à dix sous les comptes writtenTests / generatedTests / architectureTests d’un même commit de main, lus sur les deux jambes de CI, et répercuter dans .claude/rules/coverage.md. Pour que l’oubli ne revienne pas : faire échouer ou avertir le validateur quand la marge dépasse un maximum écrit à côté des clés, ou inscrire le relèvement dans la procédure de release. Répercuter aussi dans CONTRIBUTING.md et docs/architecture/risks/register.md, qui recopient les trois valeurs.

**Tentative de réfutation.** Cherché une décision qui assume l’écart : ADR-0089, BUILD\_AND\_TEST.md et coverage.md exigent une mesure Windows et Linux du même SHA pour relever, mais aucun ne dit de laisser l’écart grandir, et le fichier le qualifie lui-même d’oubli. Cherché un test qui compare la clé à la mesure : aucun ; D2RepositoryHardeningArchitectureTest.java:177 n’exige que >= 265. La mesure exacte des exécutions à HEAD reste à lire dans le build complet ; generatedTestsMinimum n’est pas estimable par lecture.

**Relecture indépendante.** Tenu, texte corrigé. Comptage refait par un script indépendant (git archive, chaînes, blocs de texte et commentaires retirés, noms retenus par défaut par Surefire) : 3811 / 1151 à e9f6ea9f, soit EXACTEMENT la mesure CI écrite dans le fichier (l. 7 et 14) ; 4120 / 1273 à 3d805c9f ; 4359 / 1347 à HEAD. Clés lues : 3801 et 1141. 58 commits depuis e9f6ea9f, dernier commit du fichier 0fc2d55c du 15/12. Aucun test ne compare la clé à la mesure (D2RepositoryHardeningArchitectureTest n'exige que >= 860 et >= 265). Précédent AUD-TST-19 classé Moyenne.

### AUD-PRF-32 : Une première synchronisation valide chaque identité neuve dans sa propre transaction : 10 264 validations sur ce dépôt, 5 à 8 s mesurées contre moins de 0,1 s en une seule transaction

**Sévérité** Moyenne · **Axes** Performance · **Effort** M · **Sprint 5 (Synchronisation et archive : la borne et le coût)** · **Statut** Ouvert

**Preuve.** Lu : morpheus-application/src/main/java/com/morpheus/application/identity/PersistentEntityIdentityResolver.java:25-32 (un find puis un put par clé) ; morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/adapter/SqliteEntityIdentityStore.java:47-61 (second SELECT, puis INSERT hors SqliteTransactionRunner, donc en autocommit) ; morpheus-application/src/main/java/com/morpheus/application/sync/ProjectSynchronization.java:124 (la lecture résout toutes les identités avant la publication, sans transaction). Journal PERSIST posé par SqliteDatabaseSecurity.java:150 ; aucune occurrence de « synchronous » dans le module, donc le défaut du pilote s'applique. Mesuré : lecture réelle de ce dépôt par le provider OpenSpec = 10 264 clés distinctes, dont 6 180 d'archives. Rejeu des migrations V001-V029 dans SQLite (Python, PERSIST, synchronous=2, ext4, fsync mesuré à 0,22 ms) : 10 264 séquences SELECT+SELECT+INSERT = 8,14 s puis 5,03 s en autocommit selon le passage, moins de 0,1 s dans une seule transaction ; environ cinq synchronisations disque par identité ; relecture seule des clés = 0,08 s. Le Makefile de sqlite-jdbc 3.55.0.0 ne change pas la valeur par défaut de synchronous. Le surcoût propre à JDBC n'est pas mesuré.

**Impact.** Le coût suit la latence du disque, pas le volume : il croît sur un disque dont le fsync est plus lent que 0,22 ms. La première synchronisation publiée après le passage à 1.2.5 paie les 6 180 identités d'archives même pour un projet déjà synchronisé. Par MCP, sync\_project occupe seul la boucle séquentielle du serveur (ADR-0106) : aucun autre outil ne répond pendant ce temps. Les synchronisations suivantes ne paient que les relectures.

**Action.** Ajouter au port EntityIdentityStore une résolution par lot : relire les liaisons connues, puis écrire les nouvelles dans une transaction unique via SqliteTransactionRunner, en gardant la liaison persistée comme autorité en cas de course. Tenir le nombre de transactions par un test de coût, et faire passer un budget M19 par le résolveur persistant.

**Tentative de réfutation.** Cherché une transaction englobante dans ProjectSynchronization et SqliteOperationRuntime : aucune. Cherché un ADR ou une réserve qui assume l'autocommit (DATA-0168, DATA-0193, anciens.md, docs) : aucun. Les gates de performance M19 ne nomment pas PersistentEntityIdentityResolver ; seul un test de contrat du même paquet l'emploie. Limite : mesure SQLite par Python, pas par sqlite-jdbc.

**Relecture indépendante.** Tenu, texte corrigé. Le mécanisme et l'ordre de grandeur tiennent hors sqlite-jdbc : le Makefile de sqlite-jdbc 3.55.0.0 ne définit pas SQLITE\_DEFAULT\_SYNCHRONOUS et le dépôt ne pose jamais ce PRAGMA, donc FULL s'applique comme dans la mesure. Code relu : SqliteEntityIdentityStore.java:47-61 en autocommit, ProjectSynchronization.java:124 sans transaction. Script de l'axe rejoué à l'identique dans un autre répertoire : 5,03 s contre 0,06 s ; second banc simplifié : 4,35 et 4,80 s contre 0,06 et 0,09 s. strace : 505 fdatasync pour 101 validations, soit 5 par validation. Clés recomptées : 10 264, dont 6 180 d'archives.

### AUD-PRF-33 : L'archive OpenSpec consomme une borne de 100 000 lignes que rien ne permet de régler : ce dépôt en occupe environ 60 000, et environ 340 changements archivés suffisent à faire refuser toute la synchronisation

**Sévérité** Moyenne · **Axes** Performance, Architecture · **Effort** M · **Sprint 5 (Synchronisation et archive : la borne et le coût)** · **Statut** Ouvert

**Preuve.** Lu : morpheus-application/src/main/java/com/morpheus/application/read/ProviderIngestionBudget.java:37 (maxLines = 100 000) et :158 (cumul sur toute la lecture) ; morpheus-provider-openspec/src/main/java/com/morpheus/provider/openspec/OpenSpecSpecificationContentReader.java:185-191 (archives lues à chaque lecture de changements, sur le même budget) ; morpheus-provider-openspec/src/main/java/com/morpheus/provider/openspec/OpenSpecIngestionBudgets.java (toujours DEFAULT). Mesuré : 11 990 lignes de spécifications et 48 147 lignes de proposal/design/tasks archivés pour 185 archives, soit 260 lignes par archive ; décembre en apporte 22 598 à lui seul. Exécuté : copie du workspace portée à 345 archives (160 dupliquées) = IncompleteProjectReadException, « line count for the whole read exceeds the budget: 100190 > 100000 », les huit catégories en FAILED, spécifications courantes comprises. Le design archivé read-archived-openspec-changes-as-history, D8, laisse ce point en \[QUESTION\] et donne minos-code-intelligence à 72 %. Rejoué à la relecture : le refus tombe dès 335 archives (100 027 lignes).

**Impact.** Une archive ne fait que grandir. Les 39 863 lignes restantes de ce dépôt durent de sept semaines (rythme de décembre) à quatre mois (rythme de novembre). Au-delà, plus aucune synchronisation ne publie : la base reste sur le dernier snapshot, et le seul remède est de retirer des archives du workspace. Un contenu consulté sur demande rend alors illisibles les exigences courantes.

**Action.** Trancher la question ouverte de D8 : qualifier la borne de lignes archives comprises, comme celle d'évidence, ou donner à l'archive un budget propre dont le dépassement laisse ARCHIVES en PARTIAL sans refuser le courant. Émettre un avertissement dès la moitié d'une borne.

**Tentative de réfutation.** Cherché un réglage par l'opérateur : la fiche provider-ingestion-budget l'exclut du périmètre. UPGRADE\_1\_2\_5.md prévient qu'une archive très volumineuse peut faire refuser la synchronisation, sans la présenter comme un choix ; aucun ADR trouvé. Le projet connaît la part occupée ; ce constat ajoute le rythme de croissance et le refus reproduit. Les deltas archivés ne sont pas lus et ne sont pas comptés.

**Relecture indépendante.** Tenu, texte corrigé. Recompté : 11 990 lignes de spécifications (120 fichiers) et 48 147 lignes de proposal/design/tasks pour 185 archives, soit 60 137, reste 39 863, 260 lignes par archive. Par mois : octobre 15 459 (71 archives), novembre 10 090 (37), décembre 22 598 (77). Refus rejoué sur les classes du dépôt : 100 027 lignes dès 335 archives (150 dupliquées), 100 126 avec 345. ProviderIngestionBudget.java:37 et :158 relus. Le budget réglable est exclu par la fiche provider-ingestion-budget (l. 21), mais la borne de lignes reste une \[QUESTION\] ouverte du design D8 (l. 321) : ce n'est pas une réserve acceptée. Moyenne tenue : refus explicite et dernière publication conservée, mais échéance proche.

**Débloque** AUD-DOC-13

### AUD-DEP-45 : L'installeur oublie les répertoires personnalisés à la mise à jour et rebranche par défaut les clients MCP JSON sur la base par défaut, même en silencieux

**Sévérité** Moyenne · **Axes** Dépendances, Qualité, Documentation · **Effort** S · **Sprint 1 (Ne rien perdre, ne rien laisser passer)** · **Statut** Ouvert

**Preuve.** Lu, non exécuté. distribution/windows/MORPHEUS.iss : InitializeWizard remet toujours SetupTypePage.Values\[0\] := True (Standard) et les deux racines par défaut (:410-411) ; aucune occurrence de GetPreviousData, SetPreviousData ou RegisterPreviousData (git grep), alors que UsePreviousAppDir=yes. GetDataRoot rend alors {localappdata}\MORPHEUS\data. configure-mcp-clients.ps1, Test-TrackedValuesCurrent, compare cette valeur à celle du registre et classe le client NeedsRepair ; RefreshClientsPage le coche d'office. Install-JsonClient réécrit ensuite l'entrée avec la nouvelle racine (configure-mcp-clients.ps1:432-436). En silencieux, PrepareToInstall (MORPHEUS.iss:577-582) lance la détection et :313-317 coche les clients NeedsRepair, alors que docs/user/MCP\_CLIENTS.md dit qu'une installation silencieuse « ne sélectionne aucun client » sans /MORPHEUSMCPCLIENTS.

**Impact.** Après une mise à jour en Standard d'une installation Avancée, Claude Desktop et Copilot JetBrains interrogent une autre base, vide ou ancienne, sans message d'erreur. Les données restent sur le disque ; la page Résumé montre le répertoire, sans dire qu'il change. Les clients en ligne de commande gardent, eux, l'ancienne base (AUD-DEP-46) : deux bases coexistent.

**Action.** Mémoriser le type d'installation et les deux racines (RegisterPreviousData/GetPreviousData), ou les relire du registre mcp-client-integrations.json, et les préremplir. Ne pas cocher une réparation qui change la racine de données sans l'annoncer. En silencieux, ne toucher que les clients nommés, ou corriger la page. Ajouter un scénario de mise à jour avec racines personnalisées. Ajouter un paramètre de ligne de commande pour les deux racines ; corriger dans la même PR le commentaire MORPHEUS.iss:334-336, MCP\_CLIENTS.md:47 et docs/developer/MCP.md §12.

**Tentative de réfutation.** UsePreviousAppDir et UsePreviousTasks ne couvrent que le répertoire du programme et les tâches, pas une page personnalisée. Le scénario 8 de verify-m28-mcp-client-integration.ps1 prouve la réécriture JSON quand les racines changent, donc le mécanisme est réel. Le Résumé affiche la racine, ce qui limite sans empêcher. Aucun ADR ni ancien constat ne l'assume.

**Relecture indépendante.** Tenu, texte corrigé. Aucune occurrence de Get/Set/RegisterPreviousData ; MORPHEUS.iss:402 et :410-411 remettent Standard et les racines par défaut. Silencieux, tranché de deux façons : (1) source d'Inno Setup, TWizardForm.ClickThroughPages (« called on silent installs ») clique Suivant page par page, SetCurPage appelle CurPageChanged, et ShouldSkipPage ne saute pas une page personnalisée en silencieux ; (2) sans même cela, PrepareToInstall (:577-582) lance RunDetect et RefreshClientsPage. Dans les deux cas :313-317 coche tout client NeedsRepair, et CurStepChanged (:727) configure les cases cochées. Le commentaire :334-336 (« nothing there ever flips Checked ») est donc faux, comme MCP\_CLIENTS.md:47 et MCP.md §12. En silencieux aucun paramètre ne permet de choisir Avancé : l'effet est inévitable. Moyenne tenue : données intactes, retour possible en refaisant Avancé, Résumé affiché en interactif.

**Débloque** AUD-DEP-46

### AUD-DEP-46 : La réparation annoncée pour Copilot CLI, Claude Code et Codex ne fait rien : Install-CliClient sort sans agir, sans avertir et sans journaliser

**Sévérité** Moyenne · **Axes** Dépendances, Qualité, Tests · **Effort** S · **Sprint 1 (Ne rien perdre, ne rien laisser passer)** · **Statut** Ouvert

**Preuve.** Lu, non exécuté. integration/configure-mcp-clients.ps1:651-674 : quand l'entrée existe, diffère de la configuration voulue mais correspond encore au registre, le cas exact que Get-CliClientState nomme NeedsRepair, la fonction atteint le « return » nu de la ligne 673, avant la commande d'ajout (676) et sans Fail-Or-Warn ni Write-IntegrationLog. L'équivalent JSON réécrit l'entrée (432-436). L'installeur coche ces clients et le Résumé écrit « sera configuré ». docs/developer/MCP.md, section 12, affirme que Install-CliClient « réécrit l'entrée ». Le scénario 8 de scripts/verify-m28-mcp-client-integration.ps1 n'éprouve la réparation que pour copilot-jetbrains. configure-mcp-clients-setup.ps1 conclut au succès parce qu'il ne compare que les identifiants des clients.

**Impact.** Après un changement de répertoire d'installation, trois des cinq clients gardent l'ancien chemin de morpheus.exe et l'ancienne racine ; l'installeur finit en succès et la même proposition revient à chaque passage.

**Action.** Dans ce cas, exécuter la commande de retrait, puis l'ajout, et mettre le registre à jour ; en cas d'échec de l'ajout, rétablir l'ancienne entrée ou avertir. Étendre le scénario de réparation aux trois clients en ligne de commande.

**Tentative de réfutation.** Vérifié que Test-DesiredCliProbeMatches échoue bien quand le chemin ou les racines diffèrent, et que rien après le return ni dans configure-mcp-clients-setup.ps1 ne reprend le cas. Le paramètre RemoveArguments est reçu mais n'est utilisé que dans l'enregistrement du registre. Aucun ancien constat ne le cite.

**Relecture indépendante.** Tenu. configure-mcp-clients.ps1, Install-CliClient : entrée présente, différente, gérée et conforme au registre, « return » nu avant l'ajout, sans journal ni avertissement ; Install-JsonClient réécrit dans le même cas. configure-mcp-clients-setup.ps1 ne vérifie que la présence de l'identifiant au registre, que l'ancienne entrée satisfait : succès annoncé. docs/developer/MCP.md:308-312 affirme la réparation. Scénario 8 limité à copilot-jetbrains. Dépendance envers AUD-DEP-45 réelle : corriger 46 seul étendrait le rebranchement sur la base par défaut à trois clients de plus.

**Dépend de** AUD-DEP-45 (réparer ces clients avant de mémoriser les racines étendrait le rebranchement sur la base par défaut)

## Faible

### AUD-ARC-37 : Un changement archivé reçoit trois réponses selon la lecture : rendu par get\_change, « change not found » par get\_change\_status et get\_blocking\_conditions, page vide en succès par constraints evaluate

**Sévérité** Faible · **Axes** Architecture, Qualité · **Effort** S · **Sprint 4 (Une seule réponse par cas sur les trois surfaces)** · **Statut** Ouvert

**Preuve.** Lu. ConstraintEvaluationQueryService.java:57 part de findUnarchivedContent puis filtre par changeId : zéro contrainte, page de succès. BusinessContentQueryService.constraints part de everyContent et les rend. Les outils get\_change\_status et get\_blocking\_conditions et leurs routes répondent « change not found » (MorpheusChangeMcpTools.java:172, MorpheusDiagnosticsApiService.java:104) pour un identifiant que get\_change ouvre. docs/user/CLI.md:258 énumère les commandes qui acceptent un changement archivé et celles qui l’ignorent, sans constraints evaluate.

EXÉCUTÉ (programme d’essai) sur les services : un changement archivé est rendu par la liste filtrée et porte 1 contrainte, mais ChangeCompletenessService ne le connaît pas. LU : morpheus-mcp/src/main/java/com/morpheus/mcp/MorpheusChangeMcpTools.java:172 (completeness, message « change not found: ») et morpheus-api/src/main/java/com/morpheus/api/MorpheusDiagnosticsApiService.java:104 (completeness, 404 de même texte) ; morpheus-application/src/main/java/com/morpheus/application/quality/ChangeCompletenessService.java:111 (findUnarchivedContent). Ni la description des deux outils dans MorpheusMcpToolCatalog ni docs/user/CLI.md:258 ne citent ces lectures.

**Impact.** Un lecteur de l’évaluation conclut qu’aucune contrainte ne pèse sur le changement. C’est une absence présentée comme un fait, alors que le projet distingue partout UNKNOWN et l’absence.

Un agent qui suit un identifiant rendu par list\_changes archived=true reçoit deux réponses contradictoires sur son existence et peut conclure à une base désynchronisée.

**Action.** Garder l’exclusion des archives, mais faire porter au résultat « changement absent ou archivé » (créé par AUD-QUA-42) : la CLI le refuse, get\_change\_status et get\_blocking\_conditions disent que le changement est archivé au lieu de « not found ». Ne pas lever d’exception dans ConstraintEvaluationQueryService : la garde de politique emploie la même méthode. Compléter CLI.md:258, historical-change-reading.md et la description des deux outils.

**Tentative de réfutation.** Le choix de la vue non archivée est écrit (design D5 de read-archived-openspec-changes-as-history) ; la réponse vide en succès ne l’est pas, et la spec demande qu’une transition sur un archivé soit refusée comme introuvable. Un identifiant inconnu recevait déjà une page vide avant le lot ; le lot y ajoute des changements réels. ArchivedChangesReaderArchitectureTest ne regarde que l’appelant du port. Non exécuté.

\[Relevé aussi par l’axe Qualité\] La spec historical-change-reading décide l'exclusion des mesures et le refus « introuvable » des transitions : l'exclusion n'est pas contestée. Elle ne cite pas ces deux lectures désignées, et sa décision D5 veut que les lectures d'un changement nommé répondent.

**Relecture indépendante.** Tenu, texte corrigé. EXÉCUTÉ (programme d’essai) : changement archivé, 1 contrainte par la liste, 0 par constraints evaluate, inconnu de la complétude. Lignes exactes : ConstraintEvaluationQueryService.java:57, MorpheusChangeMcpTools.java:172, MorpheusDiagnosticsApiService.java:104, ChangeCompletenessService.java:111. CLI.md:258 ne cite pas constraints evaluate.

**Dépend de** AUD-QUA-42 (le résultat distinct « changement absent ou archivé » y est créé)

### AUD-ARC-38 : Les refus nommés d’une synchronisation sont énumérés par chaque transport, et HTTP en omet trois : il rend 500 là où la CLI rend STATE\_ERROR et MCP un refus lisible

**Sévérité** Faible · **Axes** Architecture, Qualité · **Effort** S · **Sprint 4 (Une seule réponse par cas sur les trois surfaces)** · **Statut** Ouvert

**Preuve.** Lu. CliCommandRun.java:131-137 et MorpheusProjectMcpTools.java:108-109 nomment IdentityCollisionException, IdentityContinuityException et SnapshotValidationException, toutes filles directes de RuntimeException. MorpheusHttpFailureResponses.java:82-84 ne connaît que KnowledgeStoreException, PublishedHistoryException et IllegalStateException, et MorpheusProjectSyncApiService.sync n’attrape que IncompleteSourceScanException et SyncStateConflictException : les trois autres finissent en 500 INTERNAL\_ERROR. Cas atteignable : SnapshotLifecycleService.java:47-53 enveloppe tout échec de transition, y compris un KnowledgeStoreException du store, dans SnapshotValidationException.

**Impact.** Le même refus est un conflit d’état sur deux surfaces et un défaut interne sur la troisième, compté comme échec imprévu ; un refus nommé ajouté demain devra être recopié à trois endroits. Fréquence faible : les deux exceptions d’identité ne sont pas atteintes par la lecture courante (continueIdentity n’a pas d’appelant de production).

**Action.** Donner aux refus nommés de l’application un supertype commun (ou les rattacher à KnowledgeStoreException) et le faire reconnaître une fois par transport ; tester chaque refus de ProjectSynchronization sur les trois surfaces.

**Tentative de réfutation.** Page http-failure-status-mapping : « tout autre échec » est un 500, règle générale qui ne nomme pas ces types. La table de refus de project-synchronization.md ne liste que trois cas et ne tranche pas ceux-ci. DATA-0193 annonce « les mêmes préconditions et le même reçu ». Non exécuté.

**Relecture indépendante.** Tenu. CliCommandRun.java:131-137 et MorpheusProjectMcpTools.java:108-109 nomment les trois exceptions, qui étendent RuntimeException ; MorpheusHttpFailureResponses.java:82-88 ne les nomme pas et MorpheusProjectSyncApiService.java:72-79 n'en attrape que deux autres. SnapshotLifecycleService.java:51-54 enveloppe tout échec de validation ou de transition. Un diagnostic ERROR ordinaire ne passe pas par là (ProjectSnapshotImportService.java:136-138, KnowledgeStoreException, donc 409) : la fréquence faible annoncée est juste.

### AUD-ARC-39 : L’état de synchronisation, le statut d’un changement et ses conditions bloquantes sont projetés deux fois, en HTTP et en MCP, sans classe partagée ni test de convergence

**Sévérité** Faible · **Axes** Architecture, Qualité · **Effort** S · **Sprint 4 (Une seule réponse par cas sur les trois surfaces)** · **Statut** Ouvert

**Preuve.** Comparaison par script (7 lignes normalisées consécutives) : 21 lignes communes entre MorpheusDiagnosticsApiService.java:108-131 et McpContentPayloads.lifecycleFacts/finding. Lu : changeStatus et blockingConditions écrits clé pour clé dans MorpheusDiagnosticsApiService.java:36-68 et MorpheusChangeMcpTools.java:130-158, textes status et reason compris ; get\_sync\_status dans MorpheusProjectSyncApiService.java:89-98 et MorpheusSyncStatusMcpTools.java:45-54. PublicPayloads et ProjectSynchronizationPublicView portent déjà les formes voisines dans l’application. SharedDomainProjectionArchitectureTest.SHARED\_TYPES ne couvre que huit types du domaine, et PublicPayloadConvergenceTest ces mêmes types.

**Impact.** Une clé ajoutée ou un libellé corrigé d’un seul côté fait diverger deux surfaces que le manifeste donne pour la même capacité, sans qu’un test échoue.

**Action.** Déplacer ces trois projections dans morpheus-application (à côté de PublicPayloads et de ProjectSynchronizationPublicView) et les ajouter à l’inventaire de convergence.

**Tentative de réfutation.** Les copies sont identiques aujourd’hui : aucun écart de réponse constaté. PagedEnvelope et les runtimes (ApiRuntime, CliRuntime, MorpheusMcpRuntime) sont aussi en double, mais c’est écrit et gardé (ADR-0151, ADR-0162) : non retenus.

**Relecture indépendante.** Tenu. Comparaison refaite : lifecycleFacts est identique hors signature entre McpContentPayloads et MorpheusDiagnosticsApiService.java:107-119 ; finding identique (:121-132 et McpContentPayloads.java:38-49) ; sync-status identique clé pour clé (MorpheusProjectSyncApiService.java:89-98, MorpheusSyncStatusMcpTools.java:45-54). SHARED\_TYPES porte huit types (SharedDomainProjectionArchitectureTest.java:52-60). Aucune divergence aujourd'hui : Faible est juste.

### AUD-ARC-40 : L’accès au répertoire d’un projet enregistré est écrit dans les trois transports, et la CLI rend USAGE (2) quand le répertoire a disparu, au lieu d’un refus d’état

**Sévérité** Faible · **Axes** Architecture, Qualité · **Effort** S · **Sprint 4 (Une seule réponse par cas sur les trois surfaces)** · **Statut** Ouvert

**Preuve.** Lu. Schéma file, Path.of, normalisation et isDirectory : ProjectWorkspace.java:18-25 et :46-53 (CLI), McpProjectWorkspace.java:22-33 (MCP), MorpheusProjectSyncApiService.java:115-132 (HTTP). La CLI passe par existingDirectory, commun à l’argument --workspace et à la racine enregistrée, donc CliFailure.usage ; MCP et HTTP répondent « project workspace is no longer a directory », refus d’état (409 en HTTP). composition sync (MorpheusCompositionCli.java:84) ne contrôle ni le schéma ni l’existence. CLI.md §19 : « 2 est réservé à un appel mal formé ».

**Impact.** sync et analyze-change, correctement appelés, annoncent une erreur d’usage quand le workspace a été déplacé : un script corrige l’appel au lieu de réenregistrer le projet. DATA-0193 dit les préconditions identiques sur les trois surfaces.

**Action.** Écrire une fois dans l’application la résolution de la racine enregistrée, avec un refus d’état nommé que chaque transport relaie (chemin tu hors de la CLI), et garder existingDirectory pour l’argument --workspace.

**Tentative de réfutation.** Cherché un test ou une page qui fixe ce code 2 pour une racine enregistrée : les tests qui portent « workspace is not a directory » visent l’enregistrement par HTTP, où le chemin est un argument, et aucune transcription de la CLI ne contient ce texte ; ADR BE-0174 exige un refus explicite sans fixer son code. La politique d’autorisation de répertoire propre à HTTP (AllowedWorkspaceRoots) reste légitimement dans son adaptateur. Non exécuté.

**Relecture indépendante.** Tenu, texte corrigé. ProjectWorkspace.java:24 appelle existingDirectory (:47-53), qui lève CliFailure.usage ; McpProjectWorkspace.java:27-31 et MorpheusProjectSyncApiService.java:125-129 rendent un refus d'état. composition sync (MorpheusCompositionCli.java:84) ne contrôle rien. Aucun test ne fixe le code 2 pour une racine enregistrée.

### AUD-QUA-44 : sync --revision sans source modifiée change la révision de l'état de synchronisation mais pas celle du snapshot ACTIVE

**Sévérité** Faible · **Axes** Qualité, Documentation · **Effort** S · **Sprint 5 (Synchronisation et archive : la borne et le coût)** · **Statut** Ouvert

**Preuve.** EXÉCUTÉ (programme d’essai) : sync avec révision A publie ; sync avec révision B sans fichier modifié rend published=false, l'état porte B et la version de spécification du snapshot porte A ; un sync suivant sans révision, toujours sans fichier modifié, rend published=true, REVISION\_SIGNAL\_LOST. LU : morpheus-application/src/main/java/com/morpheus/application/sync/ProjectSynchronization.java:102-103 (describeActive clôt le plan, dont l'inventaire porte la révision neuve). Texte contraire : morpheus-mcp/src/main/java/com/morpheus/mcp/MorpheusProjectMcpTools.java:69 et :75, description de sync\_project (« published is false when nothing changed », révision « recorded with the snapshot »), et docs/developer/specifications/mcp-project-bootstrap.md:39.

**Impact.** sync-status annonce une révision que le snapshot lu ne porte pas ; un client MCP qui omet revision après un sync --revision de la CLI republie tout sans changement et perd la révision enregistrée. La republication n'a lieu qu'une fois : l'appel suivant sans révision rend published=false.

**Action.** Décider et écrire la règle : soit une révision différente publie, soit elle n'est pas enregistrée ; puis corriger la description de sync\_project et la page durable. À défaut, dire dans le reçu que la révision n'a pas été attachée au snapshot.

**Tentative de réfutation.** ADR-0175 assume qu'un doute mène à une reconstruction complète : REVISION\_SIGNAL\_LOST est donc un choix et n'est cité que contre la description de l'outil. Aucun ADR ni exigence de project-synchronization ne traite l'écart entre les deux révisions.

**Relecture indépendante.** Tenu. REJOUÉ : révision A publiée ; révision B sans changement, published=false, état B, snapshot A ; sans révision, REVISION\_SIGNAL\_LOST, published=true. ProjectSynchronization.java:102-103 clôt le plan avec l'inventaire neuf ; IncrementalSyncService.java:278-280 porte la règle. Texte contraire exact : MorpheusProjectMcpTools.java:69 et :75-76, mcp-project-bootstrap.md:39. ADR-0175 ne traite pas l'écart.

### AUD-SEC-28 : Le journal d'accès distant et le journal opérationnel naissent lisibles à chaque rotation, et un fichier déjà présent en 0644 n'est jamais durci

**Sévérité** Faible · **Axes** Sécurité, Tests · **Effort** S · **Sprint 3 (Fichiers privés et frontières de confiance)** · **Statut** Ouvert

**Preuve.** Lu : morpheus-application/src/main/java/com/morpheus/application/operability/RotatingOperationalLogFile.java:138-140, Files.createFile puis hardenFile, et rien si le fichier existe déjà. Mesuré par strace sur les classes du dépôt, répertoire 0755 : openat(…, O\_CREAT|O\_EXCL, 0666) puis chmod 0600, à chaque rotation. Mesuré : un fichier préexistant rw-r--r-- reste rw-r--r-- après openFile et write. openspec/specs/remote-access-journal/spec.md:60 exige un journal « created with the permissions of a private file ».

**Impact.** Si le répertoire du fichier d'identités ou des journaux est traversable, un autre compte local peut ouvrir le fichier dans la fenêtre et lire les enregistrements suivants : principaux, rôles, routes, statuts. Un journal restauré ou recopié en 0644 reste lisible en permanence. Aucun jeton n'y figure. Le répertoire du journal distant est celui du fichier d'identités, créé par RemoteIdentityFileStore.java:58 avant son durcissement (:60) : même créé par MORPHEUS, il reste en 0755 sous umask 022. Celui du journal opérationnel naît bien en 0700.

**Action.** Remplacer createFile + hardenFile par createPrivateFile, et à l'ouverture durcir ou refuser un fichier existant plus ouvert que rw-------. Tester avec un répertoire préexistant en 0755. Retirer aussi le createDirectories de RemoteIdentityFileStore.java:58.

**Tentative de réfutation.** Le test theDirectoryAndTheFilesArePrivateToTheAccount passe parce qu'il laisse MORPHEUS créer le répertoire (0700) et lit les droits après coup. openFile n'exige d'un répertoire existant que l'absence d'écriture par autrui. Fichier distinct d'AUD-SEC-26.

**Relecture indépendante.** Tenu, texte corrigé. RotatingOperationalLogFile.java:138-140 relu : createFile puis hardenFile, rien si le fichier existe. Rejoué sur les classes du dépôt : fichier préexistant rw-r--r-- avant, rw-r--r-- après openFile et write. La spec remote-access-journal/spec.md:60 exige un fichier créé avec les permissions d'un fichier privé : défaut réel. Faible tenu : aucun jeton, seuls principaux, rôles, routes et statuts.

### AUD-SEC-29 : Un lien symbolique à la place de openspec/changes/archive fait énumérer un répertoire hors de l'espace de travail, et ses noms de dossiers reviennent dans le refus

**Sévérité** Faible · **Axes** Sécurité · **Effort** S · **Sprint 3 (Fichiers privés et frontières de confiance)** · **Statut** Ouvert

**Preuve.** Lu : morpheus-provider-openspec/src/main/java/com/morpheus/provider/openspec/OpenSpecWorkspaceListing.java:36 et :40, Files.isDirectory et Files.list suivent les liens, sans contrôle de frontière ; morpheus-provider-openspec/src/main/java/com/morpheus/provider/openspec/OpenSpecChangeMetadataReader.java:204 met le nom du dossier dans l'erreur ; morpheus-application/src/main/java/com/morpheus/application/sync/LocalSourceInventoryScanner.java:241-242 saute le lien sans échec. Exécuté sur les classes du dépôt : scan complet, puis refus « openspec/changes/archive/dossier-client-alpha/proposal.md: OpenSpec change has no proposal.md: dossier-client-alpha », où ce dossier est hors de l'espace. BoundedDiagnostics.remote laisse passer le nom. Même résultat avec un lien sur openspec/changes.

**Impact.** Qui peut pousser un lien dans un dépôt synchronisé fait révéler des noms de sous-dossiers de la machine : jusqu'à 32 diagnostics par les outils MCP sync\_project et analyze\_change ; pour un appelant distant de rôle WRITE, seulement si le message tient en 512 caractères (349 pour un dossier, 514 pour deux, alors remplacé par le type). Aucun contenu n'est lu : la lecture des fichiers refuse le lien, et rien n'est publié.

**Action.** Dans changeDirectories, passer par SafeWorkspaceFileResolver.requireDirectory avant d'énumérer, filtrer les enfants avec NOFOLLOW\_LINKS, et refuser par un message qui nomme le lien et non sa cible. Tester les deux emplacements.

**Tentative de réfutation.** ADR-0157 garantit qu'aucun contenu n'est lu à travers un lien et borne son périmètre à deux classes : l'énumération n'y est ni couverte ni assumée. Le lien sur openspec/changes préexistait ; l'archive est une entrée nouvelle (#726). La relecture HTTP n'a pas été exécutée : la taille et le filtre l'ont été, le passage par MorpheusHttpFailureResponses est lu.

**Relecture indépendante.** Tenu. OpenSpecWorkspaceListing.java:36 et :40 relus, sans garde de frontière. Programme de l'axe recompilé et rejoué : scan complet=true, puis refus nommant dossier-client-alpha, 349 caractères pour le lien sur archive, 364 pour le lien sur openspec/changes ; le diagnostic distant garde le nom. ADR-0157 borne son périmètre à SafeWorkspaceFileResolver et ScanWorkspaceBoundary (l. 66) et ne parle que du contenu. Le cas à deux dossiers (514) n'a pas été rejoué.

### AUD-SEC-31 : Les deux marketplaces de plugins Claude Code activés par le dépôt suivent une branche mobile, alors que les actions GitHub sont épinglées par SHA

**Sévérité** Faible · **Axes** Sécurité, Dépendances · **Effort** S · **Sprint 3 (Fichiers privés et frontières de confiance)** · **Statut** Ouvert

**Preuve.** .claude/settings.json:2-20 : archgate (dépôt git tiers, :6) et ai-toolkit-registry (:9-12) sans champ ref, et trois plugins activés. La documentation de Claude Code indique que ref accepte un SHA complet à partir de la version 2.1.324. .claude/rules/security.md interdit tout tag mutable pour les actions GitHub.

**Impact.** Une compromission de l'un de ces dépôts atteint le poste d'un contributeur à l'installation ou à la mise à jour suivante, par les hooks, agents et skills du plugin, sous son compte. Portée limitée : la confiance dans le dossier doit être accordée, et la mise à jour automatique est désactivée par défaut pour un marketplace tiers. La CI n'est pas concernée. Seul archgate appartient à un tiers ; ai-toolkit-registry est au même compte GitHub que le dépôt : commencer par archgate.

**Action.** Ajouter ref avec le SHA relu à chaque marketplace, épingler aussi par sha les plugins à source distante, et consigner la version minimale de Claude Code.

**Tentative de réfutation.** Le commit 4f66acb1 (29/11, après l'audit du 17/11) justifie l'activation, pas l'absence d'épinglage ; ni AI\_GOVERNANCE.md ni ADR-0190 n'en parlent dans les passages trouvés par recherche.

**Relecture indépendante.** Tenu. .claude/settings.json:2-20 relu : aucun ref, trois plugins activés. Context7 (plugins/marketplace-reference, settings-reference) : ref accepte un SHA complet à partir de 2.1.324, autoUpdate vaut false par défaut pour un marketplace tiers, la confiance du dossier est requise. .claude/rules/security.md:195-197 impose le SHA aux actions GitHub.

### AUD-TST-38 : La règle qui réserve la lecture des changements archivés à trois classes, et celle des lectures non bornées d’exigences, ne voient pas un appel écrit en référence de méthode

**Sévérité** Faible · **Axes** Tests, Architecture · **Effort** S · **Sprint 2 (Les gates disent vrai)** · **Statut** Ouvert

**Preuve.** Lu : ArchivedChangesReaderArchitectureTest.java:49 `.should().callMethodWhere(target(name(WHOLE_CONTENT_METHOD)))`, la constante valant findSnapshotContent ; même forme dans CurrentRequirementReaderArchitectureTest.java:68 et :79. Source d’ArchUnit consultée par Context7 (ArchConditions.java) : callMethodWhere s’appuie sur GET\_METHOD\_CALLS\_FROM\_SELF, qui ne rend que les JavaMethodCall ; une référence `store::methode` est un JavaMethodReference, visible seulement par accessTargetWhere. Le dépôt emploie déjà cette seconde forme pour cette raison : QualityAndAnalysisHaveOneAssemblerArchitectureTest.java:43, dont la Javadoc dit qu’une référence de constructeur compte. Exécuté : aucune référence de méthode vers ces cibles dans src/main aujourd’hui, donc aucune violation en place.

**Impact.** `activeSnapshot(id).map(KnowledgeSnapshotMetadata::id).flatMap(content::findSnapshotContent)` est une écriture courante de ce code : elle ferait entrer les changements archivés dans une lecture du travail en cours, build vert. Le test voisin qui vérifie que chaque classe listée lit encore le contenu a le même angle mort et refuserait à tort une classe listée réécrite ainsi.

**Action.** Remplacer callMethodWhere par accessTargetWhere (propriétaire et nom de la cible) dans ces trois règles, et getMethodCallsFromSelf par getAccessesFromSelf dans leurs contrôles de liste. Prouver chaque règle par une violation plantée en référence de méthode. Revoir ensuite les autres règles en callMethod / callConstructor du module. Les prédicats qui prennent un JavaMethodCall sont à élargir en JavaAccess.

**Tentative de réfutation.** Cherché un second filet : aucun interdit textuel de findSnapshotContent dans les tests d’architecture ; les tests de comportement (ArchivedChangesStayOutOfCurrentWorkTest) ne couvrent que les lecteurs existants. Limite non écrite dans ces deux classes, alors que CliOptionParsingRefusesUnknownOptionsTest.java:62 écrit la sienne. Comportement d’ArchUnit lu dans sa source sur la branche main, non exécuté sur la version 1.5.1 du dépôt : le JAR est absent ici.

**Relecture indépendante.** Tenu. Les deux classes relues (ArchivedChangesReaderArchitectureTest.java:49 et :61 ; CurrentRequirementReaderArchitectureTest.java:68, :79, :94). Source d'ArchUnit lue au tag v1.5.1, la version du POM : ArchConditions.java:218-219 (callMethodWhere sur GET\_METHOD\_CALLS\_FROM\_SELF), :290-291 (accessTargetWhere sur GET\_ACCESSES\_FROM\_SELF) ; JavaClass.java:1053-1054 et :1102-1103 (les accès réunissent appels et références). Aucune référence de méthode vers ces cibles dans src/main.

### AUD-TST-39 : Le test des écrivains du journal bloque le build au lieu d’échouer si un enregistrement manque : readLine attend sans borne sur un tube nommé

**Sévérité** Faible · **Axes** Tests · **Effort** S · **Sprint 2 (Les gates disent vrai)** · **Statut** Ouvert

**Preuve.** RotatingOperationalLogFileTest.java:204-211 : le bloc finally ouvre le tube en « rw » puis appelle reader.readLine() une fois par écrivain, sans délai. Le tube ouvert en écriture par le lecteur lui-même ne rend jamais de fin de fichier. Exécuté avec la classe de production compilée (JDK 21, : quatre écrivains, quatre lignes, fin normale ; un écrivain qui n’écrit pas, trois lignes lues puis blocage, processus tué à 60 s (code 124). Le contrat de la classe est de perdre et compter un événement qu’elle ne peut pas écrire. Aucun @Timeout sur ce test, et aucun délai global : ni junit.jupiter.execution.timeout ni forkedProcessTimeout dans le dépôt. L’assertion sur les compteurs, qui dirait la cause, vient après la lecture.

**Impact.** La régression que ce test doit signaler (un enregistrement perdu) se présenterait comme une jambe Linux muette jusqu’au timeout de 80 minutes de ci.yml:30, sans nom de test en échec, et bloquerait aussi un build local.

**Action.** Asserter metrics.snapshot().counters() avant de lire, et borner la lecture : @Timeout sur la méthode en mode SEPARATE\_THREAD, ou lecture dans un fil avec attente bornée. Asserter aussi l’ensemble exact des messages, chaque ligne n’étant contrôlée que par « event- ».

**Tentative de réfutation.** Vérifié que le test vaut quand même : avec write() remis en synchronized, la sonde rend elsewhere=false, donc l’assertion principale refuse bien l’ancien défaut ; elle passe aussi avec un seul processeur. Seul le mode d’échec est en cause.

**Relecture indépendante.** Tenu. RotatingOperationalLogFileTest.java:204-211 relu : le lecteur ouvre le tube en « rw », donc jamais de fin de fichier, et readLine est appelé une fois par écrivain sans délai ; l'assertion sur les compteurs vient après. Aucun @Timeout, aucun execution.timeout ni forkedProcessTimeout dans le dépôt ; ci.yml:30 = 80 minutes. Le blocage exécuté par l'axe n'a pas été rejoué.

### AUD-TST-40 : Deux des quatre tests des hooks passent au vert sous Linux sans rien vérifier, par un retour anticipé que le gate des tests sautés ne voit pas

**Sévérité** Faible · **Axes** Tests · **Effort** S · **Sprint 2 (Les gates disent vrai)** · **Statut** Ouvert

**Preuve.** ClaudeHooksContractTest.java:74 et :84 : `if (!windows()) { return; }`. theShellHookBlocksADestructiveCommandAndLeavesAnOrdinaryOneAlone n’asserte que par assertVerdict, qui sort dès la première ligne hors Windows ; theEditingHookTellsTheModelThatAGovernanceFileChanged sort de même. SkippedTestReasonGateTest (Javadoc) demande qu’une condition propre à un système soit déclarée par @EnabledOnOs ou @DisabledOnOs. Exécuté : recherche des retours anticipés dans tous les src/test/java, ce sont les deux seuls de cette forme.

**Impact.** Le rapport Linux annonce comme prouvé le comportement des garde-fous alors que rien n’a tourné, et rien ne distingue ces deux exécutions d'une preuve. La preuve existe sur la jambe Windows, donc le risque est la lecture du rapport, pas un trou de CI.

**Action.** Annoter les deux méthodes @EnabledOnOs(value = OS.WINDOWS, disabledReason = "…") et retirer les retours anticipés : le saut devient visible et expliqué.

**Tentative de réfutation.** La Javadoc dit que le comportement est prouvé sous Windows et que le texte est la seule prise ailleurs : la limite est connue, mais elle n’est ni visible dans le rapport ni conforme à la règle que le dépôt s’est donnée. Les deux jambes de CI exécutent ce test, voie documentaire comprise.

**Relecture indépendante.** Tenu. ClaudeHooksContractTest.java:74 et :84 relus ; quatre @Test, deux sans assertion hors Windows. Recherche refaite : seuls retours anticipés de cette forme dans les src/test/java.

### AUD-PRF-34 : Les lectures qui écartent les archives les chargent d'abord toutes depuis SQLite : 10 406 lignes lues pour 4 226 utiles sur ce dépôt

**Sévérité** Faible · **Axes** Performance · **Effort** S · **Sprint 5 (Synchronisation et archive : la borne et le coût)** · **Statut** Ouvert

**Preuve.** Lu : morpheus-application/src/main/java/com/morpheus/application/store/SnapshotBusinessContentStore.java:18-19 (findUnarchivedContent = findSnapshotContent puis filtre en mémoire) ; SqliteSnapshotBusinessContentStore ne la redéfinit pas ; appelée par la qualité, l'orchestration, l'analyse, le DSL et la spécification courante. morpheus-application/src/main/java/com/morpheus/application/query/compact/CompactQueryViewService.java:297 charge aussi tout le contenu, archives comprises, pour ne lire que les preuves citées par une trace ; get\_change\_context le charge donc deux fois. Mesuré (contenu réel de ce dépôt, SQLite par Python) : x1 = 21 ms contre 13 ms avec le filtre en SQL ; x10 = 355 contre 212 ms ; x50 = 2 552 contre 1 607 ms. Construction Java du contenu : 9,5 ms avec archives, 0,8 ms sans. Les comptes de lignes sont exacts ; les durées varient d'un passage à l'autre (17 et 11 ms à la relecture) et ne valent qu'en ordre de grandeur.

**Impact.** Négligeable à la taille actuelle. Le coût de chaque lecture courante suit désormais la taille de l'historique, qui ne décroît jamais.

**Action.** Redéfinir findUnarchivedContent dans le store SQLite avec le filtre archived\_in\_source dans les requêtes, sous le test de parité mémoire/SQLite, et ne lire que les preuves citées pour les vues compactes.

**Tentative de réfutation.** AUD-PRF-31 tenait la lecture en 16 requêtes : le nombre de requêtes n'a pas changé, c'est le volume lu qui augmente depuis les archives. ADR-0192 décide d'écarter les archives par défaut, pas de les charger.

**Relecture indépendante.** Tenu. SnapshotBusinessContentStore.java:18-19 relu, aucune redéfinition dans les stores ; CompactQueryViewService.java:297 et ChangeContextQueryService.java:95 chargent chacun tout le contenu pour get\_change\_context (MorpheusChangeMcpTools.java:120-127). Script rejoué : 10 406 lignes contre 4 226 ; x1 17 contre 11 ms, x10 336 contre 205 ms. x50 non rejoué.

### AUD-PRF-35 : analyze\_change relit toutes les archives du workspace pour un changement qui ne peut pas être archivé : environ 300 ms contre 65 à 83 ms, et 10 264 lectures d'identité au lieu de 4 084

**Sévérité** Faible · **Axes** Performance · **Effort** S · **Sprint 5 (Synchronisation et archive : la borne et le coût)** · **Statut** Ouvert

**Preuve.** Lu : morpheus-application/src/main/java/com/morpheus/application/analysis/WorkspaceChangeAnalysis.java:59 (lecture complète par ProjectContentIngestion) ; morpheus-application/src/main/java/com/morpheus/application/analysis/ProposedChangeSet.java:51 (un changement archivé est refusé comme inconnu) ; morpheus-application/src/main/java/com/morpheus/application/identity/ReadOnlyEntityIdentityResolver.java:29 (un SELECT par clé). Mesuré en Java sur ce dépôt (Linux, résolveur en mémoire) : lecture médiane à chaud 317 ms avec les 185 archives, 65 ms sans ; processus neuf, trois passes, 1 549 à 1 885 ms contre 1 064 à 1 242 ms. Profil : realpath et lstat répétés par SafeWorkspaceFileResolver.java:303-313 en tête. Remesuré à la relecture : 291 ms contre 83 ms.

**Impact.** Attente inutile à chaque analyse, qui croît avec l'archive et avec le coût des appels au système de fichiers. L'outil MCP et la commande CLI analyze-change passent par la même classe.

**Action.** Permettre à ProjectContentIngestion de demander une lecture sans archives, et l'employer dans WorkspaceChangeAnalysis ; la publication garde la lecture complète.

**Tentative de réfutation.** Vérifié que l'archive ne sert pas à l'analyse : ProposedChangeSet l'écarte et la référence vient de findUnarchivedContent. Les contrôles realpath/lstat sont exigés par SEC-0157 : l'action réduit le nombre de fichiers, pas les contrôles.

**Relecture indépendante.** Tenu. WorkspaceChangeAnalysis.java:59 et ProposedChangeSet.java:51 relus. Lecture remesurée sur les classes du dépôt : médiane 291 ms avec archives, 83 ms sans ; 10 264 clés contre 4 084.

### AUD-DEP-47 : Une répétition de release en attente peut être annulée par un autre lancement de la lane nocturne : toutes ses exécutions partagent un seul groupe de concurrence

**Sévérité** Faible · **Axes** Dépendances, Qualité · **Effort** S · **Sprint 2 (Les gates disent vrai)** · **Statut** Ouvert

**Preuve.** Lu. .github/workflows/nightly.yml:26-28 : group: morpheus-nightly-${{ github.workflow }}, sans ref, commit ni run, cancel-in-progress: false. .github/workflows/ci.yml:12-14 rappelle que GitHub ne garde qu'une exécution en attente par groupe même avec cette valeur, et ci.yml, security.yml et codeql.yml ont une clé par commit ou par run. docs/project/validation/RELEASE\_QUALIFICATION.md demande de lancer cette lane avec gh workflow run nightly.yml avant chaque tag. Le job Windows de répétition a un plafond de 150 minutes (nightly.yml).

**Impact.** Pendant qu'une exécution tourne, une répétition lancée pour un tag attend, puis est annulée si un cron ou un autre lancement arrive. La publication prend du retard ; aucun tag ne part à tort, la procédure exigeant une répétition verte.

**Action.** Donner au groupe une clé par run pour workflow\_dispatch, ou par commit, et garder un groupe unique pour le cron.

**Tentative de réfutation.** cancel-in-progress: false protège l'exécution en cours, pas celle qui attend. Aucun test ne fixe ce groupe (git grep morpheus-nightly : seul le workflow). AUD-DEP-34 ne portait que sur ci.yml et sa correction n'a pas touché la lane nocturne, devenue depuis une condition du tag.

**Relecture indépendante.** Tenu. nightly.yml:26-28 : groupe unique sans ref ni commit. ci.yml:12-14 énonce la règle GitHub d'une seule exécution en attente. RELEASE\_QUALIFICATION.md:48-53 fait lancer cette lane avant chaque tag, et sa règle 2 impose le bon headSha : aucun tag ne part à tort, seulement un retard. Aucun test ne fixe le groupe.

### AUD-DEP-48 : Les répertoires choisis en mode Avancé ne sont transmis qu'aux clients MCP : la CLI lancée au terminal reste sur la base par défaut

**Sévérité** Faible · **Axes** Dépendances, Qualité · **Effort** S · **Sprint 1 (Ne rien perdre, ne rien laisser passer)** · **Statut** Ouvert

**Preuve.** Lu, non exécuté. distribution/windows/MORPHEUS.iss n'écrit dans l'environnement utilisateur que Path (:139) ; MORPHEUS\_DATA\_DIR n'apparaît dans aucun .iss ni .ps1 de distribution/ (grep), alors que CliLayout.java:40 lit cette variable pour trouver la base. docs/user/MCP\_CLIENTS.md:91-92 cite le symptôme (« le client utilise un autre MORPHEUS\_DATA\_DIR que le terminal ») sans dire que l'installeur le cause.

**Impact.** Après une installation Avancée, morpheus projects add au terminal écrit dans la base par défaut, et list\_projects côté agent ne voit pas le projet.

**Action.** Écrire MORPHEUS\_DATA\_DIR et MORPHEUS\_CONFIG\_DIR dans l'environnement utilisateur quand les racines sont personnalisées, avec retrait à la désinstallation, ou l'annoncer sur la page Résumé avec la commande à lancer.

**Tentative de réfutation.** Cherché un relais dans configure-mcp-clients.ps1 et dans le lanceur : aucun. Aucun ADR ne l'assume dans les pages lues.

**Relecture indépendante.** Ajouté. Relevé par la relecture indépendante, vérifié ensuite dans MORPHEUS.iss et CliLayout.java.

## Info

### AUD-PRF-36 : Chaque publication ajoute 8,8 Mo à la base sur ce dépôt, dont environ la moitié pour les changements archivés recopiés à l’identique

**Sévérité** Info · **Axes** Performance · **Effort** S · **Hors sprint** · **Statut** Info

**Preuve.** Mesuré : migrations V001-V029 rejouées, contenu réel de ce dépôt inséré dans deux snapshots (Python) : 18,1 Mo, soit 8,8 Mo par snapshot. dbstat, pour les deux : tâches 3,06 Mo, preuves 2,47 Mo, décisions 1,50 Mo, changements 0,98 Mo. Toutes les tâches, décisions et changements lus ici sont archivés, ainsi que 3 090 des 5 132 preuves ; la part d'environ la moitié est une estimation tirée de ces tables et de leurs index.

**Impact.** Cent publications occuperaient environ 0,9 Go à contenu constant. sync\_project rend ces publications plus faciles à déclencher ; il ne publie rien quand aucune source n'a changé.

**Action.** Aucune action immédiate : ADR-0176 garde tout l'historique publié, sans purge ni compactage. Verser cette mesure au dossier si la rétention est rediscutée.

**Tentative de réfutation.** La rétention complète est un choix d'ADR-0176 et la place prise est une conséquence écrite d'ADR-0143 : ce n'est pas un défaut.

**Relecture indépendante.** Tenu. Script rejoué : 8,8 Mo par snapshot. ADR-0176 point 5 (KEEP\_ALL\_PUBLISHED, ni purge ni compactage) : Info sans action est juste.

## Documentation

### AUD-DOC-01 : Le guide des requêtes filtre et projette les exigences sur un champ « status » qui n'existe pas : cinq commandes d'exemple sont refusées

**Sévérité** Moyenne · **Axes** Documentation · **Effort** S · **Sprint 6 (La documentation décrit le code livré)** · **Statut** Ouvert

**Preuve.** docs/user/QUERY\_VIEWS\_REPORTING.md, cinq commandes avec --entity requirement : query execute (l. 88-95, --fields id,title,status), query execute --portfolio (l. 101-106), views create (l. 137-143), views update (l. 167-174), export query (l. 207-212), les quatre dernières avec --filter 'status eq CURRENT'. Exemples conceptuels l. 74, 75, 78 (status) et l. 76 (priority). QuerySchemaRegistry (morpheus-application/.../query/dsl, schemas()) déclare pour REQUIREMENT : id, projectId, specificationId, key, title, statement, providerId ; « status » n'existe que pour PORTFOLIO\_MEMBERSHIP et « priority » pour aucune entité. EXÉCUTÉ : QueryDslParser compilé hors dépôt rend « QUERY\_FIELD\_UNKNOWN at $.filter.field: unknown field: status » et « QUERY\_FIELD\_UNKNOWN at $.projection\[2\]: unknown field: status ». S'y ajoute la ligne 77 : « not(description exists) » est aussi refusée pour une exigence.

**Impact.** L'utilisateur qui recopie le guide n'obtient que des erreurs sur les requêtes, les vues enregistrées et les exports. Le guide ne liste pas non plus les champs de chaque entité, donc rien ne lui dit quoi écrire. La PR #731 a retouché cette page sans le voir.

**Action.** Remplacer les exemples par des champs déclarés (title, key, statement, providerId), retirer status et priority, et ajouter la table des champs par entité. Tenir la page par un test qui passe chaque --filter, --sort et --fields des blocs de code à QueryDslParser.

**Tentative de réfutation.** Cherché un champ status ou priority dans le registre pour toute entité interrogeable, un alias dans l'analyseur, et une garde sur les exemples du guide : aucun. L'exemple de l'aide embarquée (title, providerId) passe, lui.

**Relecture indépendante.** Tenu. QuerySchemaRegistry.java:36-37 : REQUIREMENT = id, projectId, specificationId, key, title, statement, providerId ; status n'existe que pour PORTFOLIO\_MEMBERSHIP (:58-60), priority nulle part. Les cinq commandes et les lignes 74, 75, 76, 78, 93, 104, 141, 143, 172, 174, 212 sont exactes. Exécuté avec QueryDslParser compilé : status et priority refusés (QUERY\_FIELD\_UNKNOWN), id,title,key accepté.

### AUD-DOC-02 : La page du provider OpenSpec donne pour connus et non corrigés trois écarts de lecture des blocs de code que le lecteur de deltas ne présente plus

**Sévérité** Faible · **Axes** Documentation · **Effort** S · **Sprint 6 (La documentation décrit le code livré)** · **Statut** Ouvert

**Preuve.** docs/developer/OPENSPEC\_PROVIDER.md, section « Écarts connus avec OpenSpec amont » (l. 252 et suivantes) : un « ### Requirement: » dans un bloc de code d'un delta crée une exigence ; une ligne « ## » dans un bloc fermé termine l'exigence et perd la suite ; un « #### Scenario: » dans un bloc est lu comme un vrai scénario. S'y ajoutent la ligne « Phantom » du tableau (l. 191) et son commentaire (l. 193-195). Code : OpenSpecRequirementDeltaReader.java:181 (titre masqué ignoré), :392-394 (requirementEnd consulte le masque), :270 et :292 (scénarios). Tests contraires dans OpenSpecRequirementDeltaReaderTest : l. 283, 313, 381, 438. EXÉCUTÉ : un delta contenant un exemple fermé avec « ## Overview » et « ### Requirement: Fantome » publie la seule exigence réelle, son texte après le bloc et son scénario, catégorie READ. La page durable docs/developer/specifications/openspec-provider-reading.md (R7) dit l'inverse d'OPENSPEC\_PROVIDER.md. La section Tests de la même page (l. 275) cite encore « faux positif Phantom ».

**Impact.** Un mainteneur ou un auteur de spécifications croit à une perte silencieuse d'exigences et évite les blocs de code. Deux pages vivantes se contredisent sur le même lecteur.

**Action.** Retirer les trois écarts et la ligne « Phantom », ne garder que les écarts encore vrais (préfixe littéral « ## », contenu RENAMED, bloc jamais fermé), et renvoyer à la page de spécification pour le reste.

**Tentative de réfutation.** Vérifié que la correction (AUD-QUA-29, AUD-QUA-41, tous deux fermés) est bien à HEAD, par lecture et par exécution ; ce n'est pas une régression du code mais la page qui n'a pas suivi.

**Relecture indépendante.** Tenu, texte corrigé. OPENSPEC\_PROVIDER.md:191, :193-195 et :252 et suivantes relues ; OpenSpecRequirementDeltaReader.java:181, :270, :292, :392 consultent le masque ; tests l. 283, 313, 381, 438 présents ; openspec-provider-reading.md R7, R8 et R10 disent l'inverse de la page. Constat exact, sévérité abaissée : page de développeur seulement, code juste, et les quatre tests refuseraient le retour à l'ancien comportement.

### AUD-DOC-03 : Deux pages disent que la CI exécute le gate M21 sur Windows, alors que la jambe Windows exécute M28 ou un simple clean verify ; deux autres taisent la différence

**Sévérité** Faible · **Axes** Documentation · **Effort** S · **Sprint 6 (La documentation décrit le code livré)** · **Statut** Ouvert

**Preuve.** .github/workflows/ci.yml : validate-m21.sh sous « if: runner.os == 'Linux' » ; sous Windows, validate-m28.ps1 ou mvnw.cmd clean verify pour une PR de documentation seule. Fausses : docs/developer/BUILD\_AND\_TEST.md:60 (« le même gate exact-head sur Windows et Ubuntu », contredit par sa l. 84) et CONTRIBUTING.md:102 (« utilisé par MORPHEUS CI », suivi de la commande Windows m21). Imprécises : docs/developer/README.md:119 et docs/developer/REMOTE\_SERVER\_PLATFORM.md:461 et :470. scripts/README.md dit au contraire que validate-m21.ps1 n'est pas sur cette jambe et tourne la nuit.

**Impact.** Un lecteur attribue au check Windows d'une PR des contrôles (ratchet agrégé conclu par le validateur, SBOM, provenance) qu'il ne fait pas par ce gate. La PR #731 a corrigé ce point dans arc42 (§8.12, §11.3) et a manqué ces pages.

**Action.** Reprendre dans les quatre pages la phrase d'arc42 §11.3 : M21 sur Ubuntu, M28 sur Windows, clean verify pour une PR de documentation seule, validate-m21.ps1 en lane nocturne.

**Tentative de réfutation.** Lu les deux branches Windows de ci.yml et la chaîne M28 -> R2 -> M27 : aucun appel à validate-m21. Les pages qui parlent seulement d'exact-head Windows + Ubuntu ont été écartées.

**Relecture indépendante.** Tenu, texte corrigé. ci.yml:48-50 (m21 sous Linux), :104-106 et :121-123 (clean verify ou m28 sous Windows) relus. Deux occurrences sont fausses : BUILD\_AND\_TEST.md:60 (« le même gate exact-head sur Windows et Ubuntu ») et CONTRIBUTING.md:102-106 (gate « utilisé par MORPHEUS CI » suivi de la commande Windows m21).

### AUD-DOC-04 : La page des surfaces publiques affirme qu'aucune garde ne vérifie la colonne cli du manifeste, alors qu'un test la compare dans les deux sens

**Sévérité** Faible · **Axes** Documentation · **Effort** S · **Sprint 6 (La documentation décrit le code livré)** · **Statut** Ouvert

**Preuve.** docs/developer/reference/PUBLIC\_SURFACES.md:35-36 : « Aucune garde ne vérifie encore la colonne cli ». Or morpheus-architecture-tests/src/test/java/com/morpheus/cli/PublicSurfaceManifestCoversEveryServedCliCommandTest.java compare la colonne à CliCommandPaths, ce que décrivent .claude/rules/governance.md:62, ADR-0186 et docs/developer/specifications/public-surface-convergence.md:14. La liste « M26 » de la même page (l. 102-106) omet server.identity.migrate-legacy, présente dans contracts/public-surfaces.tsv.

**Impact.** La page de référence du contrat sous-estime ses gardes : un contributeur peut croire libre la colonne cli, ou écrire un second test. La liste des opérations d'identité est incomplète.

**Action.** Remplacer la phrase par la garde existante et ses limites (options et notes hors garde), et compléter ou retirer la liste d'identités de cette page.

**Tentative de réfutation.** Vérifié que le test existe à HEAD et qu'il vient de fd17ba33 (AUD-TST-06) ; la page a été modifiée par #731 sans correction de cette phrase.

**Relecture indépendante.** Tenu, texte corrigé. PUBLIC\_SURFACES.md:35-36 relue, contredite par PublicSurfaceManifestCoversEveryServedCliCommandTest (comparaison dans les deux sens) et governance.md:62. server.identity.migrate-legacy est à la ligne 53 du manifeste et absente de PUBLIC\_SURFACES.md:102-106.

### AUD-DOC-05 : La page développeur du serveur distant admet le mot de passe TLS par propriété JVM, que le lancement refuse, et oublie six des 23 champs du statut

**Sévérité** Faible · **Axes** Documentation, Sécurité · **Effort** S · **Sprint 6 (La documentation décrit le code livré)** · **Statut** Ouvert

**Preuve.** docs/developer/REMOTE\_SERVER\_PLATFORM.md:58 : « mot de passe TLS via environnement/propriété ». RemoteApiLaunchOptions.java ne lit que environment.get("MORPHEUS\_SERVER\_TLS\_PASSWORD") et dit en commentaire qu'il n'y a pas de repli par propriété (ADR-0105) ; SECURITY.md et docs/user/TEAM\_REMOTE\_SERVER.md disent la propriété refusée. Même page, l. 315-331 : la liste de /server/status omet activePrivilegedRequests, maxConcurrentPrivilegedRequests, oldestActivePrivilegedRequestMillis, totalPrivilegedRequests, throttledPrivilegedRequests et responseWriteTimeouts, que MorpheusRemoteRuntimeState.java:184-198 rend.

**Impact.** Un mainteneur peut documenter ou rétablir un secret passé sur la ligne de commande, contre la décision de sécurité. Les champs qui servent à diagnostiquer une mutation bloquée ne sont pas dans la page.

**Action.** Écrire « variable d'environnement seulement (ADR-0105) » et renvoyer au schéma d'openapi/morpheus-v1-remote-m26.yaml au lieu de recopier la liste des champs.

**Tentative de réfutation.** Cherché un repli par propriété dans tout le lancement : aucun, et un test nommé par .claude/rules/security.md le refuse. L'OpenAPI déclare bien activePrivilegedRequests et responseWriteTimeouts.

**Relecture indépendante.** Tenu. REMOTE\_SERVER\_PLATFORM.md:58 relue ; RemoteApiLaunchOptions.java:159-162 et TlsKeystorePassword.java:21 : environnement seul ; TEAM\_REMOTE\_SERVER.md:50 dit la propriété refusée. MorpheusRemoteRuntimeState rend 23 champs, la page en liste 17 : les six manquants sont exactement ceux cités, tous présents dans openapi/morpheus-v1-remote-m26.yaml.

### AUD-DOC-06 : Trois pages réduisent ce que retire --tools core à l'administration des portefeuilles, vues et packs, alors que le profil retire 35 outils sur 62

**Sévérité** Faible · **Axes** Documentation · **Effort** S · **Sprint 6 (La documentation décrit le code livré)** · **Statut** Ouvert

**Preuve.** docs/user/CLI.md:512, docs/architecture/arc42/06-vue-execution.md:151, docs/architecture/adr/ARCH-0179-…:48. Code : McpToolProfile.ALL est déclaré par tous les outils de portefeuille (8), de requête, vue et export (10, dont execute\_query et export\_query), de policy (13, dont evaluate\_policies en lecture), de raisonnement (2), par apply\_change\_lifecycle\_transition et par check\_product\_update, soit 35 ; le manifeste en nomme 62. La liste complète est dans docs/developer/specifications/mcp-tool-profile.md ; docs/user/MCP\_CLIENTS.md:137 omet check\_product\_update et CORE\_INSTRUCTIONS (MorpheusMcpServer.java:102-103) tait execute\_query et export\_query.

**Impact.** Un utilisateur choisit core en pensant garder les requêtes, l'évaluation des règles, le raisonnement ou la transition de cycle de vie ; l'assistant reçoit alors l'erreur d'un outil inconnu.

**Action.** Compléter MCP\_CLIENTS.md et les instructions du serveur, puis faire renvoyer les trois pages à MCP\_CLIENTS.md au lieu de résumer.

**Tentative de réfutation.** Compté les déclarations de profil outil par outil contre la colonne mcp du manifeste ; get\_product\_info, dans la même classe que check\_product\_update, est bien CORE et n'est pas compté.

**Relecture indépendante.** Tenu, texte corrigé. Recompté dans le code contre le manifeste : 62 outils, 35 en ALL (8 portefeuilles, 10 requêtes/vues/exports, 12 + 1 packs, 2 raisonnement, 1 transition, check\_product\_update). CLI.md:512, 06-vue-execution.md:151 et ADR-0179:48 relus.

### AUD-DOC-07 : L'aide et deux phrases sur la ligne de commande ne suivent plus le parseur : pagination de policy audit, place des options globales, aide par commande

**Sévérité** Faible · **Axes** Documentation · **Effort** S · **Sprint 6 (La documentation décrit le code livré)** · **Statut** Ouvert

**Preuve.** (a) MorpheusCli.java:116 imprime « policy audit --id ID » alors que MorpheusPolicyCli.java:67 accepte offset et limit, que documente docs/user/POLICY\_PACKS.md ; docs/user/CLI.md:9 promet que « morpheus help &lt;commande> donne les options exactes ». (b) docs/user/CLI.md:68 : « Les options globales doivent précéder la commande ». EXÉCUTÉ : GlobalArgs.parse(\[projects, list, --json, --db, /tmp/x.db\]) rend json=true et databasePath=/tmp/x.db. (c) docs/architecture/adr/GEN-0186-…:65 : l'aide « se demande par morpheus help et morpheus reason help », alors que « sync --help », « sync -h » et « help sync » sont servis depuis #724 (GlobalArgs.helpRequestRead).

**Impact.** L'utilisateur d'un pack au journal long ne découvre pas par l'aide comment dépasser la première page de 50 entrées ; les deux autres phrases imposent une contrainte ou taisent une forme.

**Action.** Ajouter \[--offset N\] \[--limit N\] à la ligne d'aide, comparer dans un test les options de chaque ACTION\_OPTIONS à la ligne d'aide, et corriger CLI.md:68 et ADR-0186 (texte, pas décision).

**Tentative de réfutation.** Comparé les tables d'options de MorpheusPolicyCli, MorpheusPortfolioCli et MorpheusQueryCli à l'aide : seul policy audit diverge. ADR-0186 reconnaît que la garde de l'aide ne passe pas les options facultatives, ce qui explique l'écart sans le couvrir.

**Relecture indépendante.** Tenu. MorpheusCli.java:116 sans offset ni limit ; MorpheusPolicyCli.java:67 les accepte ; POLICY\_PACKS.md:214-221 les documente (50 par défaut). CLI.md:9 et :68 relues ; GlobalArgs.parse lit les options globales à toute position. ADR-0186:65 relu, helpRequestRead sert bien --help et -h.

### AUD-DOC-08 : Des consignes d'agent font chercher des chaînes dans des fichiers qui ne les portent plus et concluent sur un gate de couverture qui n'exécute rien

**Sévérité** Faible · **Axes** Documentation, Qualité · **Effort** S · **Sprint 6 (La documentation décrit le code livré)** · **Statut** Ouvert

**Preuve.** (a) .claude/commands/security-audit.md (l. 29-37) exige dans MorpheusRemoteHttpServer.java onze chaînes dont sept n'y sont plus (PKCS12, TLSv1.3, TLSv1.2, X-Frame-Options, Content-Security-Policy, PLUGIN\_SHA256\_REQUIRED, String upstreamMethod…), et dans MorpheusRemoteIdentityFile.java sept chaînes dont six n'y sont plus. MESURÉ par grep : elles vivent dans MorpheusRemoteHttpServerBootstrap, MorpheusRemoteResponseWriter, MorpheusRemoteProxyTargetResolver, MorpheusRemoteProxyTransport, RemoteIdentityCredentialService, RemoteIdentityAudit et RemoteIdentityFileStore. (b) .claude/commands/governance.md:34 lance « mvnw test -pl morpheus-coverage-report » pour l'échelle agrégée ; le POM de ce module saute default-test et lie aggregate-coverage-gate à la phase verify, ce que dit .claude/rules/testing.md. (c) .claude/commands/validate.md:28 annonce un failure-summary.txt pour tout milestone ; seuls m19 et m20 l'écrivent (scripts/). (d) .claude/rules/build.md:115-119 cite les ADR 0062, 0018, 0027, 0061 et 0017, tous archivés ; les ADR en vigueur sont 0179, 0182, 0185 et 0133. Même commande sans effet dans .claude/skills/coverage-ratchet/SKILL.md:165.

**Impact.** /security-audit signale treize chaînes manquantes sur un code sain, ce qui habitue à ignorer son verdict ; /governance peut annoncer une couverture agrégée tenue sans l'avoir lue.

**Action.** Nommer dans la page la classe qui porte chaque chaîne, ou renvoyer aux tests qui l'assertent ; remplacer la commande agrégée par mvnw verify ; corriger validate.md et la table de build.md. Étendre une garde existante aux numéros d'ADR nus des règles.

**Tentative de réfutation.** Vérifié que les chaînes existent ailleurs dans le module (le code est sain) et que GovernanceSurfaceCoherenceTest ne contrôle que des chiffres et des versions. La commande Maven a été lue contre le POM, pas exécutée (pas de build possible ici).

**Relecture indépendante.** Tenu, texte corrigé. Recompté par grep : 7 chaînes sur 11 absentes de MorpheusRemoteHttpServer.java et 6 sur 7 de MorpheusRemoteIdentityFile.java, chacune dans la classe nommée par le constat. governance.md:34, pom.xml de morpheus-coverage-report (default-test skipTests, gate lié à verify) et testing.md:111 relus. failure-summary : seuls validate-m19 et m20. ADR 0062, 0018, 0027, 0061, 0017 dans docs/project/history/adr ; 0179, 0182, 0185, 0133 en vigueur.

### AUD-DOC-09 : Les index vivants présentent comme référence du modèle et des ports quatre brouillons de cadrage du 22 juillet dont des types n'existent pas

**Sévérité** Faible · **Axes** Documentation · **Effort** M · **Sprint 6 (La documentation décrit le code livré)** · **Statut** Ouvert

**Preuve.** docs/developer/reference/README.md:25-26 et sa section « Modèle de domaine », docs/developer/README.md:262, docs/developer/ARCHITECTURE.md:125 et docs/architecture/arc42/08-concepts-transverses.md:60 (« le détail est dans le modèle de domaine ») renvoient à domain/MODEL.md, domain/CHANGE\_LIFECYCLE.md, contracts/SPECIFICATION\_PROVIDER.md et contracts/SPECIFICATION\_KNOWLEDGE\_STORE.md. Ces quatre pages portent « Proposition C0 » et une notice historique, et décrivent ProjectKey, ChangeKey, TaskState, RequirementCategory, EntityRef, ProbeResult, ProviderSnapshot, StoreSnapshotResult ou ALLOWED\_WITH\_WARNINGS, absents du code (MESURÉ par script). Aucun des renvois ne dit qu'il mène à un document historique. docs/project/README.md classe de même ECOSYSTEME.md « actif » alors que la page porte la même notice.

**Impact.** Un développeur ou un auteur de provider qui suit l'index lit un modèle jamais livré ; la seule vue exacte est le diagramme d'arc42 §8.1, qui renvoie elle-même au brouillon. Trois de ces renvois ont été écrits ou repris par #731.

**Action.** Qualifier les renvois (« cadrage C0, historique ») ou déplacer ces pages vers docs/project/, et écrire une référence courte du modèle et des ports réels, tirée du code.

**Tentative de réfutation.** La notice en tête de chaque page a été retenue : le contenu historique n'est pas reproché, seulement sa présentation comme référence courante dans les index.

**Relecture indépendante.** Tenu. Les quatre pages portent « Proposition C0 », 22 juillet 2026 et la notice ; les neuf types cités ont zéro occurrence en Java. Renvois relus : reference/README.md:25-26 et 30-31, developer/README.md:261-262, ARCHITECTURE.md:125, 08-concepts-transverses.md:60, project/README.md:17 (« actif »). Trois sont bien de b808fef3 (#731) par git blame.

### AUD-DOC-10 : Six énoncés isolés de pages actives décrivent un état dépassé : suivi NVD, clé NVD, section du README, version 1.2.1, découverte par MCP, constante absente

**Sévérité** Faible · **Axes** Documentation · **Effort** S · **Sprint 6 (La documentation décrit le code livré)** · **Statut** Ouvert

**Preuve.** docs/project/governance/DOCUMENTATION\_STATUS.md:200 garde ouvert « adopter Dependency-Check 13.0.1+ à sa publication » alors que pom.xml épingle 13.1.0. docs/developer/COLD\_START\_RECOVERY.md:68 date la clé NVD du 17/09 et du 22/09/2026 ; le registre des risques (l. 46) dit la clé en service posée le 11/11/2026. COLD\_START\_RECOVERY.md:147 renvoie à la liste « Invariants structurants » du README, que le README n'a plus. docs/user/TEAM\_REMOTE\_SERVER.md:160 : « reste supporté en 1.2.1 » dans le guide de 1.2.5. docs/developer/PRODUCTION\_INTEGRITY.md:133 : découverte de mise à jour par « appel explicite CLI/MCP », alors que l'outil MCP check\_product\_update est un bouchon qui rend une erreur. docs/developer/QUERY\_PLATFORM.md:267 nomme MAX\_FILTERS ; la constante est QueryBudgets.MAX\_PREDICATES.

**Impact.** Coût de lecture : un suivi ouvert déjà réalisé, une rotation de clé datée de travers dans la page faite pour une reprise à froid, un renvoi vers rien.

**Action.** Corriger les six énoncés ; clore ou reformuler le reliquat de RT-13 dans DOCUMENTATION\_STATUS.md. La section attendue par COLD\_START\_RECOVERY.md:147 existe sous le titre « Ce que MORPHEUS ne confond jamais » (README.md:125).

**Tentative de réfutation.** Chaque énoncé confronté à sa source (pom.xml, registre, titres du README, manifeste, QueryBudgets). Les relevés datés du registre qui parlent de 13.0.1 ont été écartés : ils sont signalés comme conservés.

**Relecture indépendante.** Tenu. Les six énoncés relus : DOCUMENTATION\_STATUS.md:200 contre pom.xml:67 (13.1.0) ; COLD\_START\_RECOVERY.md:68 contre register.md:46 ; COLD\_START\_RECOVERY.md:147 ; TEAM\_REMOTE\_SERVER.md:160 ; PRODUCTION\_INTEGRITY.md:133 contre PUBLIC\_SURFACES.md:126 (stub) ; QUERY\_PLATFORM.md:267 contre QueryBudgets.java:8.

### AUD-DOC-11 : Des pages de spécification citent comme preuve quatre méthodes de test inexistantes et gardent « changement actif » pour des changements archivés

**Sévérité** Faible · **Axes** Documentation, Tests · **Effort** S · **Sprint 6 (La documentation décrit le code livré)** · **Statut** Ouvert

**Preuve.** docs/developer/specifications/openspec-provider-reading.md:333 (aLevelTwoLineInsideACodeFenceNeitherEndsTheSectionNorWarns) et :342 (aSyncRefusedForAnUnsupportedSchemaSaysWhatWouldMakeItReadable, sur MorpheusApiProjectSyncIntegrationTest) ; provider-ingestion-budget.md:305 (aWholeDocumentIsCheckedForItsEncodedBytesAndItsLines) ; requirement-scenario-coverage.md:158 (aRequirementWithoutAScenarioCountsAmongTheFindingsAndInNoOtherMetric). MESURÉ : aucun de ces noms n'est dans une source Java. Le dernier dit l'inverse du test actuel, QualityThresholdFactTest.java:97 aRequirementWithoutAScenarioIsReportedAndCountsInNoMetric. « changement actif » : mcp-project-bootstrap.md:201, mcp-quality-and-analysis.md:185, project-synchronization.md:173, requirement-scenario-coverage.md:150, alors qu'openspec/changes/ ne contient que archive/.

**Impact.** La traçabilité exigence vers test, raison d'être de ces pages, mène à une preuve absente ; un lecteur en déduit aussi que FINDINGS compte les exigences sans scénario, ce que 1.2.5 a retiré.

**Action.** Corriger les quatre noms et les quatre statuts, puis étendre aux pages de specifications/ le contrôle que AdrSourceCitationTest fait pour les ADR.

**Tentative de réfutation.** Cherché chaque nom dans tout le Java suivi par Git, puis le test de remplacement ; les pages dont les méthodes citées existent (toutes les autres, par le même script) ne sont pas en cause.

**Relecture indépendante.** Tenu. Script refait sur docs/developer et docs/architecture : les quatre méthodes citées n'existent dans aucune source Java, aux lignes 333, 342, 305 et 158 annoncées, et ce sont les seules des pages specifications/ sous la forme #méthode. « changement actif » aux quatre lignes citées ; openspec/changes ne contient que archive. QualityThresholdFactTest.java:97 dit bien l'inverse du nom cité.

### AUD-DOC-12 : Le compteur source-watch reste documenté pour l’exploitant alors qu’aucun code ne l’incrémente ; l’écart est noté comme question ouverte dans une page de spécification

**Sévérité** Faible · **Axes** Documentation, Qualité · **Effort** S · **Sprint 6 (La documentation décrit le code livré)** · **Statut** Ouvert

**Preuve.** docs/developer/OPERABILITY.md:226 décrit failure.suppressed.source-watch (« un changement sous une racine surveillée n'a pas pu devenir un signal »). SuppressedFailureFamily.java:32 déclare SOURCE\_WATCH ; MESURÉ par git grep, aucune autre source Java ne nomme cette constante. ADR-0175 acte l'absence de surveillance des sources ; la classe LocalSourceWatcher a été retirée par 80bb7e06 (AUD-QUA-27, fermé). L'écart est déjà noté « Famille sans émetteur », avec une \[QUESTION\] ouverte, dans docs/developer/specifications/suppressed-failure-trace.md:188-190.

**Impact.** L'exploitant attend un compteur qui ne bougera jamais et croit qu'une surveillance de fichiers existe. La constante est du code mort que la règle des types publics ne voit pas, puisqu'elle porte sur les types.

**Action.** Trancher la question ouverte : retirer la famille SOURCE\_WATCH, sa Javadoc et la ligne d'OPERABILITY.md, ou compter de nouveau l'échec ; puis clore la question dans la page de spécification.

**Tentative de réfutation.** Cherché une construction par valueOf ou par nom de famille et un appelant dans les tests : aucun. Reste d'AUD-QUA-27, qui portait sur les classes et non sur ce compteur ni sur cette page.

**Relecture indépendante.** Tenu, texte corrigé. OPERABILITY.md:226 et SuppressedFailureFamily.java:32 relus ; aucune autre source Java ne nomme SOURCE\_WATCH ; ADR-0175:52 écarte la surveillance.

### AUD-DOC-13 : CLI.md conseille d'archiver des changements pour repasser sous la borne de lecture, alors que la 1.2.5 lit et compte les archives

**Sévérité** Faible · **Axes** Documentation, Qualité · **Effort** S · **Sprint 6 (La documentation décrit le code livré)** · **Statut** Ouvert

**Preuve.** LU : docs/user/CLI.md:167-168 (« Réduire le volume lu (par exemple archiver des changements terminés) fait passer le total sous la borne »). Depuis 2a44a5fd, OpenSpecSpecificationContentReader lit archivedChangeRoots avec le même budget et docs/user/UPGRADE\_1\_2\_5.md:51 écrit « L'archive compte dans les bornes de lecture d'un projet ».

**Impact.** L'utilisateur dont la synchronisation est refusée suit un remède qui ne retire plus de la lecture que les deltas du changement : proposition, décisions et tâches restent lues et comptées.

**Action.** Remplacer l'exemple par un remède qui réduit la lecture, et dire que l'archive compte.

**Tentative de réfutation.** Vérifié que les deltas archivés ne sont pas lus : l'effet n'est donc pas nul, mais la phrase promet un résultat que rien n'assure. La phrase était juste avant 1.2.5 ; CLI.md a été modifié dans le même lot sans la reprendre. Gain réel non mesuré.

**Relecture indépendante.** Tenu. CLI.md:167-168 et UPGRADE\_1\_2\_5.md:51 relues ; OpenSpecSpecificationContentReader.java:186-191 lit les archives sur le même budget, les deltas ne reçoivent que activeRoots. Seule occurrence de ce conseil hors docs/project.

**Dépend de** AUD-PRF-33 (le remède à écrire dépend de la borne choisie pour l’archive)

### AUD-DOC-14 : Deux pages durables disent que le refus d'un provider non embarqué nomme les providers disponibles, le message ne nomme que le provider enregistré

**Sévérité** Faible · **Axes** Documentation, Qualité · **Effort** S · **Sprint 6 (La documentation décrit le code livré)** · **Statut** Ouvert

**Preuve.** LU : docs/developer/specifications/mcp-project-bootstrap.md:56 et docs/developer/specifications/mcp-quality-and-analysis.md:70 (« le provider enregistré et ceux qui sont disponibles ») ; morpheus-application/src/main/java/com/morpheus/application/provider/ProviderNotPackagedException.java:8 (« the provider of this project is not packaged by this launcher: » suivi du seul identifiant).

**Impact.** Le client MCP ne reçoit pas l'information annoncée pour réparer son appel, et une page marquée « existant vérifié » est fausse.

**Action.** Ajouter les providers embarqués au message, comme le fait déjà ProjectRegistration, ou corriger les deux pages.

**Tentative de réfutation.** Suivi l'exception jusqu'à la sortie MCP : MorpheusProjectMcpTools et MorpheusChangeAnalysisMcpTools relaient son texte par relayableText, sans rien y ajouter.

**Relecture indépendante.** Tenu. mcp-project-bootstrap.md:56 et mcp-quality-and-analysis.md:70 relues ; ProviderNotPackagedException.java:8 ne rend que l'identifiant. ProjectRegistration.java:53 liste bien les providers embarqués, ce qui rend l'action simple. Relais du texte par les outils MCP non rejoué.
