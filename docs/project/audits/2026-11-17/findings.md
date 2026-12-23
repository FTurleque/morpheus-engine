# Audit MORPHEUS du 17 novembre 2026 — constats

> **État au 23 décembre 2026** (`b2f32d14`) : 29 fermé, 28 fermé avec réserve, 7 tient, 3 ouvert, 1 ne tient plus. Détail des passes dans [`reverification-2026-12-19.md`](reverification-2026-12-19.md), [`reverification-2026-12-22.md`](reverification-2026-12-22.md) et [`reverification-2026-12-23.md`](reverification-2026-12-23.md) ; les six constats du sprint 11 sont nés des deux premières.

Révision `a04f32bd` (`origin/main`), plus les constats ouverts les 19 et 22/12/2026. **68 constats** : 0 Critique, 5 Élevée, 24 Moyenne, 31 Faible, 8 Info.
Triés par sévérité, puis par axe principal (le premier de la liste), puis par identifiant. Chaque constat porte son sprint, ce dont il dépend et ce qu'il débloque ;
l'ordre d'exécution est dans [`sprints.md`](sprints.md). Les mêmes données, exploitables, sont dans [`findings.json`](findings.json).

Les identifiants continuent la numérotation de la campagne du 9 octobre ([`../2026-10-09/`](../2026-10-09/README.md)) : aucun ne désigne deux constats.

## Élevée (5)

### AUD-QUA-29 — Le lecteur de deltas OpenSpec ignore les blocs de code à l'intérieur d'une exigence, contrairement au lecteur de spécifications courantes : même texte, contenu différent

**Sévérité** Élevée · **Axes** Qualité, Tests · **Effort** S · **Sprint 3 (Les Élevées : remote, frontière locale, lecture OpenSpec)** · **Statut** Fermé avec réserve

**Preuve** — morpheus-provider-openspec/src/main/java/com/morpheus/provider/openspec/OpenSpecCurrentSpecificationReader.java:225-228 `requirementEnd(List<String> lines, OpenSpecCodeFences fences, int from) { … if (fences.isFenced(index)) continue;` contre OpenSpecRequirementDeltaReader.java:416-418 `requirementEnd(List<String> lines, int from) { … if (REQUIREMENT_HEADING.matcher(lines.get(index)).matches() || isSectionHeading(…))` sans clôture ; même absence pour l'en-tête d'exigence (OpenSpecRequirementDeltaReader.java:183, aucun `!fences.isFenced(index)`) et les scénarios (l. 272, 294). Le test épingle la troncature : OpenSpecRequirementDeltaReaderTest.java:305 attend l'énoncé « The renderer SHALL render level-two headings, for example: ```markdown ».

**Impact** — Un `## …` ou `### Requirement: …` écrit en exemple dans un bloc de code coupe l'énoncé d'une exigence ADDED/MODIFIED au milieu du bloc (fence ouvrant orphelin dans le texte publié) ; un `### Requirement:` en exemple sous une section valide est, d'après le code, publié comme delta fantôme. La même exigence lue dans specs/ garde son bloc entier : le delta promu et la spécification divergent sans diagnostic.

**Action** — Passer `fences` à requirementEnd et aux deux recherches de scénarios, ajouter `&& !fences.isFenced(index)` l. 183, réécrire l'attente de OpenSpecRequirementDeltaReaderTest.java:305 et ajouter le cas `### Requirement:` en exemple dans une section ADDED ; mutualiser requirementEnd entre les deux lecteurs (cf. AUD-QUA-34).

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. Le lecteur de deltas prend désormais les clôtures (OpenSpecCodeFences) dans requirementEnd, la recherche du premier scénario et celle des scénarios ; un en-tête d'exigence clôturé dans une section de delta est ignoré. requirementEnd n'est pas mutualisé (constat AUD-QUA-34, autre groupe).

*Preuve* — OpenSpecRequirementDeltaReader.java:392-401 (requirementEnd(lines, fences, from) saute les lignes clôturées), :270 et :292 (!fences.isFenced), :193-195 (if fences.isFenced(index) continue). Rejoué sur les lecteurs compilés depuis be16d585 : une exigence MODIFIED contenant un bloc avec « ## Overview », « ### Requirement: Ex » et « #### Scenario: S » donne le même énoncé que la spécification courante (« The renderer SHALL render, for example: ```markdown Text inside. ``` After the block. », equal=true, une seule exigence de chaque côté). Réserve démontrée : le contrôle de clôture vient APRÈS le contrôle « hors section » (:176-192 avant :193) ; un « ### Requirement: Example » dans un bloc fermé sous « ## Notes » ou avant la première section produit skippedRequirements=1 et un PARTIAL_INGESTION « outside any requirement delta section », que OpenSpecSpecificationContentReader.java:354-372 transforme en catégorie PARTIAL ; la même ligne dans une spécification courante ne produit aucun diagnostic.

*Test* — OpenSpecDeltaAndCurrentStatementParityTest#theSameTextReadAsADeltaAndAsACurrentSpecificationGivesTheSameStatementsAndScenarios ; OpenSpecRequirementDeltaReaderTest#aLevelTwoLineInsideACodeFenceNeitherEndsTheSectionNorTheRequirementNorWarns (attente l. 306 réécrite : énoncé entier), #aRequirementHeadingInsideACodeFenceOfADeltaSectionIsNotADelta, #aRequirementHeadingInAFencedExampleBeforeAnyRequirementOfADeltaSectionIsNotPublished

*Réserve* — Un « ### Requirement: » écrit en exemple dans un bloc fermé HORS d'une section de delta (préambule, « ## Notes ») est encore compté comme exigence sautée et rend la catégorie PARTIAL (voir nouveaux-B.json) ; aucun test ne couvre ce cas.

*Écart avec le suivi* — Le suivi dit « traité » ; l'ajout de « && !fences.isFenced(index) » à l'en-tête demandé par l'action n'est fait que pour les en-têtes situés dans une section.

**Débloque** — AUD-QUA-34

### AUD-SEC-19 — Le serveur HTTPS remote garde ouverte sans limite de temps ni de nombre une connexion non authentifiée bloquée au milieu de la poignée TLS ou des en-têtes

**Sévérité** Élevée · **Axes** Sécurité, Performance · **Effort** M · **Sprint 3 (Les Élevées : remote, frontière locale, lecture OpenSpec)** · **Statut** Fermé avec réserve

**Preuve** — morpheus-api/src/main/java/com/morpheus/api/remote/MorpheusRemoteHttpServerBootstrap.java:94 (HttpsServer.create, aucune propriété sun.net.httpserver.* / jdk.httpserver.maxConnections posée : grep sur tout le dépôt, distribution/build-portable.sh:109 --java-options sans elles, aucun System.setProperty dans */src/main) ; les seules échéances de la façade (REQUEST_BODY_READ_TIMEOUT, MorpheusRemoteHttpServer.java:51 et :507-516) s'appliquent au corps, après que jdk.httpserver a fini de lire les en-têtes. Reproduit ici sur OpenJDK 21.0.12 (HttpsServer + exécuteur virtuel, comme le bootstrap) : un client qui envoie 6 octets d'un ClientHello puis se tait, et un client TLS qui envoie « GET / HTTP/1.1\r\nHost: x\r\n » sans la ligne vide, sont tous deux encore ouverts après 100 s ; une connexion totalement muette est fermée à 39 s.

**Impact** — Préalable : remote non authentifié, simple accès réseau au port. L'attaquant ouvre des milliers de connexions qui n'atteignent jamais authenticate() : ni le sémaphore d'authentification, ni le compteur 401, ni le journal d'accès ne les voient. Elles consomment descripteurs de fichiers, moteurs SSL et fils virtuels jusqu'à épuisement (ulimit -n) : le serveur ne peut plus accepter de client légitime ni ouvrir la base SQLite, le fichier d'identités ou le journal, dont les ouvertures échouent alors.

**Action** — Borner la phase pré-authentification : poser au lancement du mode remote jdk.httpserver.maxConnections et sun.net.httpserver.maxReqTime (ou, si la décision de ne pas dépendre de propriétés internes est maintenue comme pour maxRspTime, mettre un terminateur TLS/proxy devant et le documenter comme exigence dans SECURITY.md et TEAM_REMOTE_SERVER.md). Ajouter un test qui ouvre une connexion à poignée TLS partielle et exige sa fermeture sous une échéance.

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. Le lancement remote pose, avant tout serveur, jdk.httpserver.maxConnections (4 × --max-concurrent), sun.net.httpserver.maxReqTime et idleInterval (20 s) et clockTick (1 000 ms), relit les valeurs et refuse une valeur absente, non numérique ou plus lâche (RemoteServerPreAuthenticationBounds, appelé par MorpheusMain.runRemoteApi). ADR SEC-0170.

*Preuve* — morpheus-cli/src/main/java/com/morpheus/cli/launch/RemoteServerPreAuthenticationBounds.java:35-53 ; MorpheusMain.java:296 (putInPlace avant startRemoteServer, sur System.getProperties(), :78) ; MorpheusRemoteHttpServer.java:53,55,144-150. Rejoué sur un HttpsServer minimal (TLSv1.3/1.2, exécuteur virtuel, comme le bootstrap), OpenJDK 21.0.13 : avec les valeurs du produit, la poignée arrêtée après 6 octets de ClientHello est fermée à 20,9 s (alerte TLS), les en-têtes incomplets « GET / HTTP/1.1\r\nHost: x\r\n » à 20,9 s, la connexion muette à 20,9 s ; avec maxConnections=4 et 4 connexions bloquées, la 5e est fermée en 0 ms. Témoin sans propriétés : poignée et en-têtes encore ouverts à 60 s, connexion muette fermée à 40 s (constat d'origine reproduit).

*Test* — MorpheusRemotePreAuthenticationBoundsIntegrationTest#aPartialTlsHandshakeIsClosedWithinTheBound, #partialHeadersAreClosedWithinTheBound, #aConnectionBeyondTheBoundIsNotHeldAndTheServerServesAgainOnceTheStalledOnesAreClosed ; RemoteServerPreAuthenticationBoundsTest ; RemoteHttpServerBootstrapArchitectureTest#theRemoteLaunchPutsThePreAuthenticationBoundsInPlaceBeforeItStartsAnyServer

*Réserve* — Bornes par processus, pas par adresse (ADR SEC-0170 §4) : un client qui rouvre 4 × --max-concurrent connexions toutes les 20 s occupe toujours tout le plafond et fait refuser les clients légitimes ; le terminateur TLS/proxy par adresse n'est que recommandé (SECURITY.md). Le test d'intégration démarre l'enfant avec des -D posés à la main : il prouve l'effet des propriétés, pas que le lancement réel les pose (ce que tiennent les deux autres tests).

### AUD-SEC-20 — Neuf expressions régulières du provider OpenSpec ont un coût quadratique : une ligne de 80 000 caractères coûte 19 s, et une ligne piégée bloque une synchronisation et un worker de base sans réagir à l'interruption

**Sévérité** Élevée · **Axes** Sécurité, Performance · **Effort** S · **Sprint 3 (Les Élevées : remote, frontière locale, lecture OpenSpec)** · **Statut** Fermé

**Preuve** — morpheus-provider-openspec/src/main/java/com/morpheus/provider/openspec/OpenSpecCurrentSpecificationReader.java:46-50, OpenSpecRequirementDeltaReader.java:45-49, OpenSpecChangeMetadataReader.java:42-44 : motifs de forme « (.+?)\\s*$ » (ex. Pattern.compile("^###\\s+Requirement:\\s*(.+?)\\s*$")), appliqués à chaque ligne non clôturée (OpenSpecCurrentSpecificationReader.java:231, OpenSpecRequirementDeltaReader.java:418, OpenSpecChangeMetadataReader.java:284). Seule borne : maxDocumentBytes = 1 Mio (morpheus-application/.../read/ProviderIngestionBudget.java:33-40), aucune longueur de ligne. Mesuré ici (OpenJDK 21) sur « ### Requirement: a » + n espaces + « b » : n=10 000 → 256 ms, 20 000 → 1 182 ms, 40 000 → 5 456 ms, 80 000 → 19 326 ms (×4 quand n double). La synchronisation HTTP lit ces fichiers dans un ApiRuntime ouvert (MorpheusProjectSyncApiService.java:50-71), sur un des 8 workers de DatabaseCallWorkers (DATABASE_WORKERS = 8, DatabaseCallWorkers.java:47), que l'interruption à l'échéance ne libère pas (« keeps its place until the call returns », :70-73) ; java.util.regex n'est pas interruptible.

**Impact** — Préalable : fichier piégé dans un workspace synchronisé (contributeur du dépôt, PR fusionnée, branche checkoutée) ; déclencheur : sync locale (CLI/HTTP) ou remote WRITE. Extrapolé de la mesure, une ligne d'1 Mio coûte de l'ordre d'une heure de CPU ; huit syncs concurrentes (ou huit fichiers dans une même sync répétée) occupent les huit workers et toute l'API locale et remote répond 429/refus pendant ce temps. Aucune erreur, aucune trace : la requête remote expire à 300 s, le travail continue.

**Action** — Réécrire les motifs sans paire paresseux + espace final (capturer "^###\\s+Requirement:(.*)$" puis strip()), ou poser une longueur maximale de ligne dans ProviderIngestionBudget refusée par nom avant toute regex. Ajouter un test de non-régression : une ligne de 1 Mio de ce gabarit doit être lue sous une seconde.

**Vérification du 19/12** (`be16d585`) — **Fermé**. Les motifs « (.+?)\s*$ » des trois lecteurs sont réécrits en « (.+)$ » suivi d'un trim() (OpenSpecCurrentSpecificationReader, OpenSpecRequirementDeltaReader, OpenSpecChangeMetadataReader) ; aucune borne de longueur de ligne n'est ajoutée, le coût étant rendu linéaire.

*Preuve* — OpenSpecCurrentSpecificationReader.java:41-42, OpenSpecRequirementDeltaReader.java:41-42, OpenSpecChangeMetadataReader.java:38-40 sur be16d585. Mesure rejouée (OpenJDK 21.0.13) sur « ### Requirement: a » + n espaces + « b » : motif actuel 4,0 ms / 1,6 ms / 1,2 ms / 6,5 ms pour n = 20 000 / 40 000 / 80 000 / 1 048 576, contre 382 ms / 1 209 ms pour l'ancien motif à 20 000 / 40 000 (quadratique reproduit). Les 12 motifs actuels du provider (sections, fences, STEP, TASK, scalaire YAML, SCHEMA_NAME…) passés en matches/lookingAt/find sur 21 gabarits piégés : ≤ 1 ms à 80 000 et ≤ 140 ms à 1 Mio. De bout en bout (lecteurs compilés depuis les sources de be16d585) : spécification courante 43/13/24 ms et delta 12/8/15 ms à 20 000/40 000/80 000 ; StableKey.fromTitle linéaire (23 ms à 1 Mio).

*Test* — OpenSpecLineReadingCostTest#everyLineRecognizerReadsALineOfSpacesInTimeLinearInItsLength, #everyLineRecognizerRefusesALineEndingInALineTerminatorInTimeLinearInItsLength (comptent les caractères lus, ≤ 6 × longueur, sur les 8 motifs de titre)

**Débloque** — AUD-QUA-34

### AUD-SEC-22 — L'API locale n'authentifie aucun appelant : tout autre compte de la machine peut enregistrer un répertoire arbitraire, le synchroniser et modifier la base de l'opérateur

**Sévérité** Élevée · **Axes** Sécurité · **Effort** M · **Sprint 3 (Les Élevées : remote, frontière locale, lecture OpenSpec)** · **Statut** Fermé

**Preuve** — morpheus-api/src/main/java/com/morpheus/api/local/MorpheusLocalHttpServerBootstrap.java:109 (lancement par MorpheusMain.java:381 : RemoteAccessControls(Optional.empty(), Optional.empty())) et :200 (sans capability, seule la LoopbackRequestPolicy s'applique : Host/Origin/Sec-Fetch-Site, triviaux à forger hors navigateur) ; MorpheusProjectRegistryApiService.java:41-44 : sans allowlist, existingDirectory(workspace) accepte tout répertoire ; la sync lit ensuite openspec/** de ce répertoire avec les droits du compte MORPHEUS. Ni SECURITY.md, ni ARCH-0065, ni docs/user/TEAM_REMOTE_SERVER.md ne disent que l'API loopback est ouverte aux autres comptes (grep « compte », « account », « unauthenticated »). Contre-preuve du modèle de menace : morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/runtime/SqliteDatabaseSecurity.java:54,61 (la base est durcie contre l'écriture par les autres comptes) ; SECURITY.md:25 « The protection is bounded to other accounts of the host ».

**Impact** — Préalable : autre compte local sur la même machine (poste partagé, serveur de rebond, session Windows TS) pendant que `morpheus api` tourne. Il peut lire les spécifications OpenSpec de tout répertoire que l'opérateur peut lire, tester l'existence de répertoires (« workspace is not a directory »), et écrire dans la base : packs de politique, activations, overrides, vues sauvegardées, transitions de cycle de vie (CliProjectWriteCapabilityResolver est câblé). Un gate de CI qui lit ces politiques peut être faussé.

**Action** — Au minimum documenter la frontière (« l'API locale fait confiance à tous les comptes de l'hôte ») dans SECURITY.md et le guide utilisateur. Mieux : réutiliser MorpheusInternalCapability en local, jeton écrit dans un fichier rw------- du répertoire de données et lu par les clients locaux, ou exiger --allowed-workspace-root aussi en local.

**Vérification du 23/12** (`b2f32d14`) — **Fermé**. ADR SEC-0171 (Acceptée) : l'API locale ne sert que le compte qui la lance. `morpheus api` démarre par startForLocalClients, qui tire une capacité de 32 octets, la publie dans <data>/local-api-capability et enveloppe le serveur dans CapabilityProtectedHttpServer : toute route hors GET health/readiness exige X-Morpheus-Local-Capability (comparaison MessageDigest.isEqual), sinon 401 LOCAL_CAPABILITY_REQUIRED. SECURITY.md et CLI.md disent la frontière.

*Preuve* — Le reste du constat était AUD-SEC-26, fermé à b2f32d14 (PR #703) : toutes les routes hors health/readiness exigent la capacité locale (ADR SEC-0171), et le fichier qui la publie n'est plus jamais lisible par un autre compte.

*Test* — MorpheusLocalApiCapabilityIntegrationTest (POST /projects, GET /version, /metrics, /projects/{id} refusés sans effet ; sondes ; fichier privé et renouvelé ; échec fermé) ; LocalApiTrustBoundaryArchitectureTest. Aucun test ne couvre la fenêtre de création du fichier ni un répertoire de données lisible par les autres comptes.

*Écart avec le suivi* — Le suivi dit « partiel (changement actif) » en renvoyant à map-every-http-failure-to-its-status-through-one-table, qui ne porte pas sur la frontière de confiance. Le partiel réel est ailleurs : la capacité fuit vers les autres comptes quand le répertoire de données préexiste et est traversable (--data-dir, MORPHEUS_DATA_DIR, XDG_DATA_HOME pointant sur un dossier 0755), ce qui rouvre l'attaque du constat. Voir nouveaux-B.json.

### AUD-SEC-26 — Le fichier de capacité de l'API locale est créé lisible avant d'être durci : un autre compte qui l'ouvre dans cette fenêtre lit ensuite le jeton par son descripteur

**Sévérité** Élevée · **Axes** Sécurité · **Effort** S · **Sprint 11 (Reliquats de décembre)** · **Statut** Fermé

**Preuve** — morpheus-api/src/main/java/com/morpheus/api/local/LocalApiCapabilityFile.java:40-52 sur be16d585 : hardenDirectory(parent) ; Files.createFile(target) (droits de l'umask, 0644 avec umask 022) ; hardenFile(target) (passe à rw------- ensuite) ; Files.writeString(token). LocalWritePermissionHardener.hardenDirectory (morpheus-application/.../files/LocalWritePermissionHardener.java:70-80) ne fait que VÉRIFIER un répertoire préexistant, et seulement contre l'écriture (requireWriteProtectedDirectory) : un répertoire de données 0755 est accepté tel quel. Les droits ne sont contrôlés qu'à l'ouverture : un descripteur obtenu pendant la fenêtre 0644 lit le jeton écrit après le chmod. Reproduit ici (OpenJDK 21.0.13, séquence exacte de publish() et hardener compilé depuis be16d585) : compte opx, répertoire de données /tmp/racedemo/data en 0755, umask 022, 200 publications ; un compte atk qui ouvre le fichier en boucle et lit par les descripteurs gardés a obtenu 108 jetons sur 200 ; fichier final rw------- (le test MorpheusLocalApiCapabilityIntegrationTest#theCapabilityFileIsPrivateAndRenewedAtEveryStart ne voit que l'état final).

**Impact** — Préalable : autre compte local, répertoire de données préexistant et traversable par les autres comptes (--data-dir, MORPHEUS_DATA_DIR ou XDG_DATA_HOME vers un dossier créé par l'utilisateur en 0755 ; le répertoire par défaut créé par MORPHEUS est 0700 et ferme la fenêtre). L'attaquant, qui guette le démarrage de `morpheus api`, obtient la capacité et retrouve tout ce qu'AUD-SEC-22 lui permettait : enregistrer un répertoire, synchroniser, écrire packs, overrides, vues et transitions dans la base de l'opérateur. ADR SEC-0171 affirme que le jeton « n'est jamais écrit dans un fichier qu'un autre compte peut lire », ce qui est vrai du contenu au moment de l'écriture mais pas de l'accès. C'est le mode d'échec propre au correctif d'AUD-SEC-22 : la frontière décidée tient sur toutes les routes, et le secret qui la porte fuit par sa création.

**Action** — Créer le fichier avec ses droits définitifs en une opération (Files.createFile(target, PosixFilePermissions.asFileAttribute(rw-------)) sur POSIX ; sous Windows, AclFileAttribute propriétaire seul), ou écrire dans un fichier temporaire créé ainsi puis ATOMIC_MOVE comme RemoteIdentityFileStore.writeAtomically ; vérifier en plus, avant publication, que le répertoire de données n'est ni lisible ni traversable par les autres comptes, ou le durcir. Test : répertoire 0755 + umask 022, le fichier n'existe jamais avec un mode autre que rw------- (observer le mode à la création, pas l'état final).

**Vérification du 23/12** (`b2f32d14`) — **Fermé**. PR #703 (af44218f) : fichier de capacité créé privé dès sa création ; changement OpenSpec archivé par #704.

*Preuve* — LocalApiCapabilityFile.publish (morpheus-api/.../local/LocalApiCapabilityFile.java) : hardenDirectory(parent), deleteIfExists, puis LocalWritePermissionHardener.createPrivateFile(target), qui crée le fichier par Files.createFile(file, attribut) avec rw------- en POSIX ou une ACL au seul compte d'exécution sous Windows, relit les droits (requirePrivateFile) et refuse un fichier qui ne naît pas privé ; le jeton n'est écrit qu'ensuite. Une règle de LocalApiTrustBoundaryArchitectureTest interdit à LocalApiCapabilityFile de créer le fichier elle-même. Rejoué ici (OpenJDK 21, deux comptes, répertoire de données 0755, umask 022, 200 publications, un compte qui ouvre le fichier en boucle) : ancienne séquence 195 jetons lus sur 200, nouvelle séquence aucun descripteur obtenu. SECURITY.md:109 décrit la création privée et le cas Windows élevé.

*Test* — LocalWritePermissionHardenerTest#createsAPrivateFileWithItsFinalPosixPermissionsInADirectoryOthersCanTraverse observe le mode au moment de la création (observateur afterCreate), dans un répertoire rwxr-xr-x et sous un umask qui laisse lire ; cas Windows createsAPrivateFileThatInheritsNoReadRightFromItsDirectory ; refus refusesAPrivateFileThatComesOutReadableByOtherAccounts.

## Moyenne (24)

### AUD-ARC-24 — La vue en blocs arc42 dessine trois arêtes provider -> SDK qu'un test interdit et omet 13 arêtes compile entre adaptateurs

**Sévérité** Moyenne · **Axes** Architecture · **Effort** S · **Sprint 7 (Plugins et carte : la décision écrite d'abord)** · **Statut** Fermé

**Preuve** — docs/architecture/arc42/05-vue-blocs.md:50-52 « POS --> PSDk / PMD --> PSDk / PSYN --> PSDk » (et :155-156 « O --> SDK / M --> SDK ») ; morpheus-provider-openspec/pom.xml, -markdown/pom.xml, -synthetic/pom.xml ne déclarent pas morpheus-provider-sdk ; morpheus-architecture-tests/.../AdapterSiblingArchitectureTest.java:73 BUILT_IN_PROVIDERS_IGNORE_THE_SDK « ADR-0028: the built-in providers do not depend on the SDK ». Arêtes compile réelles absentes du diagramme (script de comparaison POM/mermaid) : API->POS, API->PSDk, API->SQL, MCP->PSDk, MCP->SQL, CLI->API, CLI->MCP, CLI->MINOS, CLI->NEXUS, CLI->POS, CLI->PMD, CLI->PSDk, CLI->SQL. La page s'annonce « Sources actives : reactor pom.xml, POM des modules » (:3) ; RepositoryDocumentationCoherenceTest:56 ne la lit que pour la pile technique.

**Impact** — Le seul schéma de dépendances de la documentation d'architecture affirme le contraire d'une règle exécutable et cache les trois exceptions d'ADR-0162 (api/mcp -> store-sqlite, api -> openspec) ainsi que tout le câblage de morpheus-cli : un lecteur ou un agent qui raisonne sur ce schéma se trompe de sens sur la frontière SDK/providers.

**Action** — Redessiner §5.1 et §5.4 depuis les POM : providers -> application, SDK -> application, plugin de référence -> SDK ; ajouter les arêtes api/mcp -> store-sqlite et api -> openspec annotées ADR-0162, et cli -> tout. Ajouter un contrôle de cohérence (@CoherenceCheck) qui compare les arêtes mermaid de 05-vue-blocs.md aux <dependency> compile des POM.

**Vérification du 19/12** (`be16d585`) — **Fermé**. docs/architecture/arc42/05-vue-blocs.md §5.1 et §5.4 redessinés depuis les POM : plus d'arête provider -> SDK, ajout de cli -> api/mcp/minos/nexus/openspec/markdown/sdk/sqlite, api/mcp -> sqlite annotées ARCH-0162, api -> sdk, PREF -> SDK -> APP ; nouveau contrôle BlockViewDependenciesCoherenceTest (@CoherenceCheck).

*Preuve* — Recompte par script (/home/claude/scripts/blocks.py, lecture des <dependency> compile/runtime des 18 POM et des arêtes mermaid) : bloc §5.1, 27 arêtes inter-modules dessinées, 0 dessinée sans dépendance POM, 0 écart d'atteignabilité (les 12 arêtes POM non dessinées sont toutes portées par un chemin : X -> application -> domain, reference -> sdk -> application, ce que la page annonce) ; bloc §5.4, 0 arête fausse, 0 écart. Les 13 arêtes manquantes de l'audit sont présentes (05-vue-blocs.md:45-55) ; plus aucune arête POS/PMD/PSYN -> PSDk ni O/M -> SDK.

*Test* — BlockViewDependenciesCoherenceTest#theBlockViewEdgesAreTheCompileDependenciesOfThePoms (+ 9 tests de forme : arête provider->SDK refusée, câblage CLI caché refusé, exception ARCH-0162 cachée refusée, page sans diagramme qui échoue)

### AUD-ARC-25 — La publication d'un projet est câblée sur OpenSpec en dur dans 5 classes de transport, et un projet ne porte aucun provider

**Sévérité** Moyenne · **Axes** Architecture · **Effort** M · **Sprint 10 (Chantiers de fond)** · **Statut** Fermé avec réserve

**Preuve** — morpheus-api/src/main/java/com/morpheus/api/MorpheusProjectSyncApiService.java:70 « new ProjectContentIngestion(new OpenSpecSpecificationContentReader()) » ; même expression dans morpheus-cli/.../command/MorpheusProjectCli.java:153 et MorpheusChangeCli.java:209 ; registres d'écriture à un seul provider : MorpheusControlledLifecycleCli.java:73-74 et launch/CliProjectWriteCapabilityResolver.java:27-28 « List.of(new OpenSpecSpecificationProvider()) » ; morpheus-domain/.../project/ProjectSpecification.java:8-11 (id, displayName, rootLocator : aucun ProviderId). ADR ARCH-0169 Decision : « OpenSpec-first, not OpenSpec-locked ».

**Impact** — La neutralité provider n'est prouvée qu'au port (ProviderAntiLockInTest instancie les trois readers) : aucun projet Structured Markdown ou plugin ne peut être publié, analysé ni autorisé en écriture, et la prochaine source publiable exige de modifier six sites dans deux adaptateurs plus le modèle du domaine. TransportsReadAProjectThroughTheProviderPortTest l'accepte puisque le type concret implémente le port.

**Action** — Enregistrer le ProviderId du projet à l'inscription, puis résoudre reader et provider par un SpecificationProviderRegistry unique construit par les racines (ApiRuntime, CliRuntime) au lieu de six new en dur ; ou, si OpenSpec-seul est voulu pour la publication, l'écrire dans ARCH-0169 avec sa règle.

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. ProjectStoreEntry porte un ProviderId (migration V028, `provider_id TEXT NOT NULL DEFAULT 'openspec'`, schéma 28) écrit à l'inscription par ProjectRegistration, qui sonde un PublishableProviderCatalog (provider, lecteur, répertoires sources, priorité). Le seul câblage qui construit des providers est com.morpheus.cli.launch.PackagedProviders (OpenSpec + Structured Markdown), remis par MorpheusMain aux commandes CLI et aux serveurs HTTP local et distant ; MorpheusProjectSyncApiService, MorpheusProjectCli, MorpheusChangeCli lisent par provider.reader() du provider inscrit et scannent ses sourceDirectories ; le résolveur d'écriture ne sonde que le provider inscrit. morpheus-api n'a plus openspec/markdown qu'en portée test.

*Preuve* — be16d585 : grep `new (OpenSpec|StructuredMarkdown)…(` dans api/cli/mcp src/main → seulement PackagedProviders.java:26-32 ; aucun `import com.morpheus.provider.` hors de ce fichier dans les trois transports ; morpheus-api/pom.xml:32-43 (provider-openspec et provider-markdown en <scope>test</scope>) ; ProjectStoreEntry.java (record id, rootLocator, providerId) ; V028__project_provider.sql:5 ; SqliteSchemaManager.java:62 SUPPORTED_SCHEMA_VERSION = 28 ; SqliteSpecificationKnowledgeStore.java:72,109,312,322,335 (provider_id écrit et relu) ; MorpheusProjectSyncApiService.java:62,82,142-148 (providers.providerOf(project), new ProjectContentIngestion(provider.reader())) ; MorpheusProjectCli.java:123,163 et MorpheusChangeCli.java:214-216 (ProjectWorkspace.providerOf) ; MorpheusMain.java:182-340 (PackagedProviders.catalog()). Publication Markdown : MorpheusCliTest#aStructuredMarkdownWorkspaceIsRegisteredAndSyncedThroughItsOwnProvider (provider structured-markdown, published=true, requirements > 0, resynchronisation après modification) et MorpheusProjectProviderBindingApiServiceContractTest#aStructuredMarkdownWorkspaceIsRegisteredAndPublishedThroughTheMarkdownProvider. Non rejoué (pas de build).

*Test* — TransportsReadAProjectThroughTheProviderPortTest#onlyTheNamedWiringConstructsAProviderTypeInATransport (règle bytecode callConstructorWhere sur api/cli/mcp, violation plantée tracée l.64) et #theNamedWiringStillConstructsEveryPackagedProvider ; ProjectRegistrationPersistenceParityTest ; ReleasedSchemaUpgradeTest (provider relu après migration) ; MorpheusCliTest#aStructuredMarkdownWorkspaceIsRegisteredAndSyncedThroughItsOwnProvider ; MorpheusProjectProviderBindingApiServiceContractTest

*Réserve* — Changement encore actif (openspec/changes/publish-a-project-through-the-provider-it-was-registered-with) : 4.2 ouverte — MorpheusApiProjectSyncIntegrationTest non écrit, et le refus d'un provider non embarqué tombe avant l'inventaire sans écrire l'état de synchronisation en échec (MorpheusProjectSyncApiService.java:62 avant :72, écart « décidé » dans design.md) ; 7.4 ouverte — pas de rejeu manuel avec la CLI installée. L'ADR qui porte la décision, ARCH-0178, est au statut « Proposée » (ARCH-0178-…md:11, README.md:150), donc non accepté. Le test HTTP de publication Markdown n'assert que published=true (pas le nombre de requirements) ; c'est le test CLI qui prouve que le contenu Markdown est lu. Les providers de plugins restent hors du catalogue (non publiables), ce que l'action citait.

*Écart avec le suivi* — Suivi « partiel (changement actif) » : le cœur de l'action (provider persisté, catalogue unique, plus aucun new en dur dans les transports, publication Markdown effective) est livré et tenu par une règle bytecode ; ce qui reste ouvert est secondaire (état de synchronisation au refus, test d'intégration, rejeu manuel, acceptation de l'ADR). Verdict : fermé avec réserve plutôt que partiel.

### AUD-ARC-26 — ADR-0129 affirme que le launcher ne dépend pas du SDK provider, alors que morpheus-cli le compile et que le probe l'exige sur son classpath

**Sévérité** Moyenne · **Axes** Architecture · **Effort** S · **Sprint 7 (Plugins et carte : la décision écrite d'abord)** · **Statut** Fermé

**Preuve** — docs/architecture/adr/SEC-0129-plugins-provider-code-de-confiance-hors-processus.md:118-119 « Ni morpheus-domain, ni morpheus-application (POM compris), ni le launcher ne dépendent du SDK » ; GEN-0127 (:40) nomme MorpheusMain le launcher unique ; morpheus-cli/pom.xml:29 morpheus-provider-sdk en compile ; morpheus-cli/.../command/MorpheusProviderPluginCli.java:5-9 (5 imports com.morpheus.sdk.provider) ; morpheus-provider-sdk/.../ProviderPluginProbeProcess.java:253-264 lance ProviderPluginProbeWorker avec « -cp » = java.class.path de l'hôte. Le seul contrôle, ProviderPluginPlatformContractTest.java:62, ne vérifie que l'absence de morpheus-provider-reference.

**Impact** — La section Decision d'un ADR actif, remise telle quelle aux agents par archgate review-context, énonce une contrainte fausse et invérifiable : un agent qui l'applique retirerait le SDK de la CLI et casserait discover/probe et la qualification M22 du launcher packagé.

**Action** — Corriger la phrase (le launcher n'embarque pas morpheus-provider-reference ; il porte le SDK, dont il exécute le worker) — clarification si l'intention était bien celle-là, sinon ADR consolidé qui remplace SEC-0129 ; garder le contrôle textuel M22 existant.

**Vérification du 23/12** (`b2f32d14`) — **Fermé**. ADR SEC-0173 (« le launcher porte le SDK ») rédigée pour remplacer SEC-0129, et contrôle ProviderPluginPlatformContractTest#theModulesThatCompileAgainstTheProviderSdkAreExactlyTheNamedOnes ajouté (liste exacte des modules qui compilent le SDK, dont morpheus-cli).

*Preuve* — docs/architecture/adr/SEC-0173-plugin-provider-code-de-confiance-launcher-porte-le-sdk.md : « Statut : acceptée (2026-12-22) » ; SEC-0129 déplacé dans docs/project/history/adr/ avec « Statut : Remplacée par ADR-0173 ». contracts/public-surfaces.tsv cite ADR-0173 aux trois lignes qui citaient ADR-0129. Plus aucun ADR actif ne dit que le launcher ignore le SDK.

*Test* — ProviderPluginPlatformContractTest#theModulesThatCompileAgainstTheProviderSdkAreExactlyTheNamedOnes (le fait est tenu ; la phrase fausse ne l'est par aucun test)

*Écart avec le suivi* — Le changement openspec/changes/remove-the-unserved-provider-plugin-mcp-tool n'a plus aucune case ouverte et n'est pas archivé.

**Débloque** — AUD-ARC-30

### AUD-ARC-33 — Quatre ADR acceptées décrivent un état disparu : trois nomment des classes supprimées et citent des tests qui n'existent plus, une quatrième une racine de composition retirée

**Sévérité** Moyenne · **Axes** Architecture · **Effort** M · **Sprint 11 (Reliquats de décembre)** · **Statut** Fermé avec réserve

**Preuve** — docs/architecture/adr/DATA-0125-detection-de-changement-des-sources.md:11 « Acceptée », :85 « Watcher : LocalSourceWatcher, facultatif » ; BE-0020-workspace-root-resolution.md:11 Acceptée, :75 nomme ProjectDiscoveryService, :143-148 cite WorkspaceRootResolverTest, ProjectDiscoveryServiceTest et OpenSpecDiscoveryIntegrationTest, tous absents de l'arbre ; BE-0035-explicit-requirement-delta-application-and-promotion.md:147-148 nomme RequirementDeltaApplicationService et RequirementDeltaPromotionService, :211 cite RequirementDeltaApplicationContractTest, absent. Les remplaçants DATA-0175, BE-0174 et DATA-0176 sont « Proposée » (ligne 11 de chacun). Aucun contrôle ne le voit : RepositoryDocumentationCoherenceTest ne résout que les liens Markdown, ces chemins sont des spans de code. ; et docs/architecture/adr/ARCH-0155-un-role-est-un-paquet-et-une-liste-de-classes-declare-sa-sorte.md:39-40 « déplacerait la racine de composition `MorpheusProjectSyncApiService`, que nomme `COMPOSITION_ROOTS` (ADR-0162) » ; or AdapterCompositionRootArchitectureTest.java:47-51 ne la nomme plus et ARCH-0178-….md:99, :141 dit qu'elle en sort.

**Impact** — Les sections Decision remises aux agents par archgate review-context décrivent des capacités (watcher, découverte, application et promotion de deltas) que le sprint 8 a retirées du code ; un agent qui les applique recrée du code mort ou cherche des tests de conformité inexistants. Le registre et le code se contredisent tant que le mainteneur n'a pas accepté les trois remplacements.

**Action** — Faire accepter (décision du mainteneur) DATA-0175, BE-0174 et DATA-0176 puis archiver DATA-0125, BE-0020 et BE-0035 « Remplacée par » ; ajouter à un @CoherenceCheck la résolution des chemins `morpheus-*/src/...java` cités par les sections de conformité des ADR acceptées. Corriger aussi la phrase du contexte d'ADR-0155 : Corriger la phrase du contexte d'ADR-0155 (clarification sans changement de sens, autorisée par rules/adr.md) : ApiRuntime est la racine de composition du paquet parent.

**Vérification du 23/12** (`b2f32d14`) — **Fermé avec réserve**.

*Preuve* — Les trois ADR obsolètes sont remplacés : DATA-0175, BE-0174 et DATA-0176 acceptés (22/12), DATA-0125, BE-0020 et BE-0035 archivés dans docs/project/history/adr/. ADR-0155 ne nomme plus MorpheusProjectSyncApiService. Recompte ici sur les 60 ADR du registre (tous acceptés) : chaque chemin de fichier et chaque nom de test ou de classe cité en span de code se résout dans l'arbre (6 mentions non résolues à première lecture, toutes légitimes : une option écartée, un interdit, des workflows).

*Réserve* — La seconde moitié de l'action n'est pas faite : aucun contrôle ne résout les chemins et les tests qu'un ADR cite (RepositoryDocumentationCoherenceTest ne lit que les liens Markdown). Le registre est juste aujourd'hui parce qu'il vient d'être réécrit en entier ; rien ne le garde juste au prochain renommage.

### AUD-QUA-27 — Dix classes de morpheus-application (1 212 lignes) ne sont référencées par aucune source de production, dont LocalSourceWatcher que la documentation présente comme appliqué

**Sévérité** Moyenne · **Axes** Qualité, Architecture · **Effort** M · **Sprint 8 (Code mort et lecteurs OpenSpec)** · **Statut** Fermé avec réserve

**Preuve** — Scan des identifiants (commentaires et chaînes retirés) sur tous les src/main/java : le nom simple n'apparaît que dans son propre fichier pour morpheus-application/src/main/java/com/morpheus/application/delta/RequirementDeltaApplicationService.java (317 l.), delta/RequirementDeltaPromotionService.java (112), discovery/ProjectDiscoveryService.java (102), history/RequirementLogicalRollbackService.java (177), project/LocalProjectRegistry.java (57), security/ExternalLinkPolicy.java (26), sync/LocalSourceWatcher.java (237), temporal/CurrentRequirementQueryService.java (33), temporal/TemporalProjection.java (88), traceability/ExternalTraceabilityLinkFactory.java (63). Contre-vérification : `grep -rnw "LocalSourceWatcher\|ProjectDiscoveryService\|RequirementLogicalRollbackService\|LocalProjectRegistry" --include=*.java morpheus-*/src/main` hors fichier propre -> 0 ligne ; aucun META-INF/services ne les charge. Documentation : docs/developer/REMOTE_SERVER_PLATFORM.md:195 « `LocalSourceWatcher` applique désormais les mêmes limites de profondeur… ».

**Impact** — 1 212 lignes testées (jusqu'à 6 classes de test chacune, dont des contrats d'architecture) qui ne s'exécutent dans aucun processus livré : elles pèsent dans les dénominateurs et numérateurs de couverture, et la documentation développeur décrit comme effectif un watcher que ni la CLI, ni le serveur, ni le MCP ne démarrent. UnreferencedPublicMethodArchitectureTest ne le voit pas : il compte les tests comme références et ne juge que des méthodes, pas des types. Deux de ces classes sont nommées par des décisions actives : LocalSourceWatcher est le point 9 de la section Decision d'ADR DATA-0125 (« Watcher : LocalSourceWatcher, facultatif »), et LocalSourceWatcher et ProjectDiscoveryService figurent dans la table des classes nommées d'ADR ARCH-0150 (:88, :170) et dans ApplicationTechnologyBoundaryArchitectureTest.java:68-69 ; ExternalLinkPolicyTest est lancé par scripts/validate-m19.sh:232 et validate-m19.ps1:348.

**Action** — Pour chaque classe, décider : câbler (si la capacité est voulue, avec sa ligne dans contracts/public-surfaces.tsv) ou supprimer avec ses tests et corriger REMOTE_SERVER_PLATFORM.md:195. Ajouter à la suite d'architecture une règle « tout type public d'un module produit est référencé par une autre source principale, ou listé avec sa raison » (même mécanisme que UnreferencedPublicMethodArchitectureTest, restreint à src/main). Supprimer LocalSourceWatcher exige un ADR consolidé qui remplace DATA-0125 (son point 9) ; retirer les deux noms d'ApplicationTechnologyBoundaryArchitectureTest et baisser la clé du compteur dans config/debt-counter-ratchets.properties dans le même changement ; retirer l'entrée LocalSourceWatcher de SilentCatchArchitectureTest.java:64 ; retirer ExternalLinkPolicyTest des -Dtest de validate-m19.sh/.ps1 et corriger docs/developer/OPERABILITY.md:313.

**Vérification du 23/12** (`b2f32d14`) — **Fermé avec réserve**. Neuf des dix classes supprimées avec leur cascade et leurs tests ; ExternalTraceabilityLinkFactory gardée avec raison ; nouvelle porte UnreferencedPublicTypeArchitectureTest (src/main seul, META-INF/services compris) ; CONFINED_FAMILIES 26 -> 23 et clé de ratchet baissée ; REMOTE_SERVER_PLATFORM.md, OPERABILITY.md, validate-m19.* corrigés ; ADR remplaçants BE-0174, DATA-0175, DATA-0176 rédigés.

*Preuve* — DATA-0175, BE-0174 et DATA-0176 acceptés le 22/12 ; DATA-0125, BE-0020 et BE-0035 dans docs/project/history/adr/ « Remplacée par ». DATA-0175 ne nomme plus LocalSourceWatcher que comme option écartée. Le code l'était déjà au 19/12.

*Test* — UnreferencedPublicTypeArchitectureTest#everyPublicTypeOfAProductModuleHasAProductionCallerOrSaysWhy (+ 10 tests de forme, garde MINIMUM_TYPES_EXAMINED = 400)

*Réserve* — Limite écrite de la porte UnreferencedPublicTypeArchitectureTest : elle cherche le nom simple, deux types homonymes se couvrent.

*Écart avec le suivi* — Les changements give-every-public-type-of-the-product-a-production-caller (3 cases) et publish-a-project-through-the-provider-it-was-registered-with (2 cases) restent actifs.

**Débloque** — AUD-QUA-28, AUD-QUA-38

### AUD-QUA-28 — 21 méthodes publiques et 8 fabriques de records n'ont d'appelant que dans les tests, trou de la règle qui compte les tests comme références

**Sévérité** Moyenne · **Axes** Qualité, Tests · **Effort** M · **Sprint 8 (Code mort et lecteurs OpenSpec)** · **Statut** Fermé avec réserve

**Preuve** — Scan des noms (commentaires/chaînes retirés) limité aux src/main/java, hors SDK et outillage : occurrences = déclarations. Exemples vérifiés par grep -rnw : morpheus-application/src/main/java/com/morpheus/application/query/export/QueryExportBudgetPolicy.java:17 `requireBytes` (seul appelant : morpheus-architecture-tests/.../m24/QueryExportContractTest.java:90, alors que la production borne via Utf8BoundedTextBuilder, QueryReportFormatter.java:41) ; quality/ChangeLifecycleQualityService.java:49,61 `assessDerivedSnapshot`/`assessExplicitActive` (seul appelant ChangeLifecycleQualityContractTest.java:203,272) ; analysis/ChangeAnalysisService.java:70 `analyzeSnapshot` ; query/saved/SavedViewService.java:62 ; morpheus-api/.../MorpheusQueryApiService.java:35 `executeProject` ; morpheus-mcp/.../server/MorpheusMcpServer.java:222,226. Fabriques de records : morpheus-domain/.../constraint/ConstraintBlockingPolicy.java:42,46 ; change/lifecycle/ChangeLifecyclePolicy.java:12,16 ; change/lifecycle/ChangeLifecycleFacts.java:15 ; reference/ExternalReference.java:41 ; morpheus-application/.../provider/ProviderSelectionRequest.java:22 ; reasoning/ReasoningContracts.java:135.

**Impact** — .claude/rules/code-style.md : « une fabrique qu'aucune classe de production n'appelle n'existe pas : un test passe par le constructeur canonique » — huit violations non détectées, car RecordSingleConstructorArchitectureTest ne juge que les constructeurs et UnreferencedPublicMethodArchitectureTest accepte un appel de test. Un contrat M24 prouve un budget d'octets que le chemin réel n'utilise pas : le jour où Utf8BoundedTextBuilder change, le contrat reste vert.

**Action** — Supprimer ou câbler chaque méthode ; réécrire les tests sur le constructeur canonique ; faire porter QueryExportContractTest sur QueryReportFormatter. Ajouter à UnreferencedPublicMethodArchitectureTest une seconde passe « référencée par une source principale » (avec sa propre liste d'exceptions motivées) au moins pour les méthodes statiques de records.

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. UnreferencedPublicMethodArchitectureTest ne compte plus que les sources principales ; requireBytes, executeProject, les deux méthodes de MorpheusMcpServer, la méthode de SavedViewService et les huit fabriques de records retirées ou câblées ; QueryExportContractTest porte sur QueryReportFormatter ; 9 méthodes gardées avec raison.

*Preuve* — Recompte (/home/claude/scripts/deadmethods.py, méthode du 17/11 : occurrences du nom dans src/main <= déclarations, outillage et SPI exclus) : 28 noms, dont 19 surcharges d'API externes (SLF4J, SDK MCP, FileVisitor) et exactement les 9 entrées de PUBLIC_AND_NAMED_NOWHERE_ELSE (UnreferencedPublicMethodArchitectureTest.java:74-98) ; aucune fabrique de record sans appelant ; grep requireBytes : 0 ; QueryExportContractTest.java:95-105 rend au budget d'octets par le formateur.

*Test* — UnreferencedPublicMethodArchitectureTest#everyPublicMethodOfAProductModuleHasAProductionCallerOrSaysWhy

*Réserve* — Neuf méthodes publiques restent sans appelant de production, excusées : trois le sont parce que des tests les lisent (McpPeerAdmission#openSessions, MorpheusHttpRouteTable#declaredRoutes, ProductMetadata#developmentRuntime), c'est-à-dire le trou que le constat reprochait, réintroduit par la liste ; cinq sont des formes dormantes d'ADR « no surface serves ... yet » (dont analyzeSnapshot, assessDerivedSnapshot, assessExplicitActive citées par l'audit).

*Écart avec le suivi* — Suivi « partiel (changement actif) » : le changement actif cité concerne AUD-QUA-27 ; celui de ce constat est archivé et sa mesure se vérifie. Verdict plus favorable sur le code, mais réserve sur la nature des exceptions.

**Dépend de** — AUD-QUA-27 : Une partie des méthodes sans appelant de production vit dans les classes mortes : les retirer d'abord évite de resserrer la règle deux fois.

### AUD-QUA-30 — La table « échec → statut HTTP » est recopiée dans cinq gestionnaires, déjà divergents, et ses branches 409 et 500 ne sont exercées dans aucun des quatre routeurs

**Sévérité** Moyenne · **Axes** Qualité, Architecture · **Effort** S · **Sprint 9 (Le socle des transports)** · **Statut** Fermé avec réserve

**Preuve** — morpheus-api/src/main/java/com/morpheus/api/local/MorpheusHttpServer.java:249-268 ; routes/owncontext/MorpheusPolicyHttpRoutes.java:166-192 ; MorpheusPolicyManagementHttpRoutes.java:110-135 ; MorpheusQueryHttpRoutes.java:153-190 ; MorpheusReasoningHttpRoutes.java:54-88 — même échelle `ApiFailure (405 + Allow) / IllegalArgumentException → 400 BAD_REQUEST / KnowledgeStoreException | IllegalStateException → 409 STATE_CONFLICT / RuntimeException → UnforeseenFailureTrace.record + 500`. Écarts : PublishedHistoryException → 409 seulement dans MorpheusHttpServer.java:260 ; le routeur reasoning n'a pas de branche 409 et nomme son 500 « internal MORPHEUS reasoning error » (l. 84). ExtensionRoutesResponseWritingParityTest (Javadoc) : « none of those four lines is exercised … policy's and policy-management's STATE_CONFLICT … stay out ».

**Impact** — Toute nouvelle exception métier doit être ajoutée à la main dans chaque copie ; un oubli la fait tomber en 500 INTERNAL_ERROR sur un routeur et en 409 sur l'autre. Le writer a été mutualisé (DT-17) mais pas la décision qu'il écrit, et les branches recopiées sont précisément celles qu'aucun test ne parcourt.

**Action** — Extraire dans com.morpheus.api.transport une classe unique (ex. MorpheusHttpFailureResponses) qui mappe la famille commune et accepte des correspondances propres au routeur (REVISION_CONFLICT, QUERY_VALIDATION…) ; un test unitaire de cette table couvre alors 409 et 500 une fois pour toutes. Respecter les groupes de HttpRoutesTransportBoundaryArchitectureTest (writer exigé dans owncontext).

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. MorpheusHttpFailureResponses (com.morpheus.api.transport) décide statut, code et texte ; MorpheusHttpServer.handle et les quatre routeurs owncontext lui délèguent et déclarent leurs correspondances propres (REVISION_CONFLICT, QUERY_VALIDATION, QUERY_BUDGET_EXCEEDED, REASONING_VALIDATION) ; règle HttpFailureStatusMappingArchitectureTest.

*Preuve* — Recompte des copies : une seule échelle 400/409/500 dans morpheus-api (transport/MorpheusHttpFailureResponses.java:66-89) ; les cinq gestionnaires appellent failureResponses.answer (local/MorpheusHttpServer.java:312-316, owncontext/MorpheusPolicyHttpRoutes.java:169-172, ...ManagementHttpRoutes:115, ...QueryHttpRoutes:163, ...ReasoningHttpRoutes:72) ; grep STATE_CONFLICT/INTERNAL_ERROR hors table : ApiFailure.java:48 (fabrique nommée) et remote/MorpheusRemoteHttpServer.java:336-340 (400/500 de la façade remote). PublishedHistoryException -> 409 désormais commun ; le 500 du raisonnement dit « internal MORPHEUS API error ».

*Test* — MorpheusHttpFailureResponsesTest (15 méthodes : 405+Allow, 400, 409 x3, 500 tracé une fois, ordre propre puis commun) ; OwnContextFailureMappingTest ; HttpFailureStatusMappingArchitectureTest#noHandlerOfTheLocalAdapterAnswersAFailureOfTheCommonFamilyByItself

*Réserve* — La façade remote garde sa propre échelle 400/500 (MorpheusRemoteHttpServer.java:336-340), exemptée par nom dans TRACING_FACADES ; la règle ne refuse que la branche 409 et le traçage, pas un catch IllegalArgumentException -> 400 écrit à la main ; tâche 3.1 non faite (aucun 409 de bout en bout sous un routeur, couvert seulement au niveau de la table).

*Écart avec le suivi* — Suivi « partiel » : le code est complet ; seule la tâche 3.1, jugée inatteignable par le mainteneur, reste ouverte.

### AUD-QUA-31 — Treize sous-commandes CLI rendent un défaut interne avec le code 4 (STATE_ERROR) quand le socle commun et `server` rendent 10 (INTERNAL_ERROR), sans le compter

**Sévérité** Moyenne · **Axes** Qualité · **Effort** S · **Sprint 2 (Signaler avant de corriger)** · **Statut** Fermé avec réserve

**Preuve** — morpheus-cli/src/main/java/com/morpheus/cli/command/CliCommandRun.java:78-80 `catch (RuntimeException failure) { … CliExitCode.INTERNAL_ERROR …` et MorpheusServerCli.java:92-93 (INTERNAL_ERROR) ; mais `catch (RuntimeException failure) { return CliErrorLine.refuse(args, err, CliExitCode.STATE_ERROR, failure);` dans MorpheusAcceptanceCriteriaCli.java:73, MorpheusConstraintSemanticsCli.java:68, MorpheusExternalIntegrationCli.java:58, MorpheusPortfolioCli.java:150, MorpheusReasoningCli.java:54, MorpheusAugmentedContextCli.java:62, MorpheusCompositionCli.java:72, MorpheusControlledLifecycleCli.java:104, MorpheusJarvisOrchestrationCli.java:75, MorpheusPolicyCli.java:108, MorpheusProductCli.java:52, MorpheusProviderPluginCli.java:46, MorpheusQueryCli.java:114. CliExitCode.java : STATE_ERROR(4), INTERNAL_ERROR(10).

**Impact** — CliExitCode se présente comme « Stable process exit codes for scriptable consumers » : un NullPointerException dans `portfolio`, `policy` ou `query` est annoncé comme un conflit d'état réessayable, alors que le même défaut sous `projects` sort en 10. Le HTTP compte ces défauts (UnforeseenFailureTrace → HTTP_INTERNAL_ERROR) ; la CLI ne les compte nulle part.

**Action** — Retirer le `catch (RuntimeException)` final des treize familles (laisser remonter vers CliCommandRun) ou le mapper sur INTERNAL_ERROR ; compter le défaut sur runtime.recorder() comme le fait le HTTP. Ajouter un test paramétré par famille qui injecte un RuntimeException non prévu et exige le code 10.

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. Le catch (RuntimeException) final des treize familles délègue à CliCommandRun.refuse, qui classe une fois : CliFailure → son code, IllegalArgumentException → USAGE, refus nommés/IllegalStateException/KnowledgeStoreException → STATE_ERROR, sinon INTERNAL_ERROR compté sur le recorder (famille CLI_INTERNAL_ERROR). MorpheusServerCli appelle CliCommandRun.internalError.

*Preuve* — Recherche rejouée `catch (RuntimeException` dans morpheus-cli/src/main : plus aucune famille ne rend STATE_ERROR dans ce catch (ex. MorpheusPortfolioCli.java:150-151, MorpheusQueryCli.java:114-115) ; CliCommandRun.java:105-149.

*Test* — UnforeseenFailureExitCodeTest#everyFamilyAnswersAnUnforeseenFailureWithTheInternalCodeAndCountsIt (fabrique sur 18 familles, texte et JSON, code 10 et compteur = 1) et #aRefusalOfAnotherCodeIsNotCountedOnAnyFamilyThatTakesOptions ; CliArgumentBaseArchitectureTest#noCommandClassWritesAnExitCodeInTheCatchOfARuntimeFailure ; CliInternalErrorCountTest.

*Réserve* — (1) Le défaut injecté (user.home) survient à la résolution du layout : pour les familles qui passent par CliCommandRun.run, c'est le catch de CliCommandRun qui répond, pas le catch final de la famille ; ce dernier n'est tenu que par la règle textuelle. (2) Les échecs de démarrage mcp/api/remote de MorpheusMain.java:250,282,305 sortent en 10 par CliErrorLine.refuse sans être comptés sur le recorder. (3) Toute IllegalStateException non prévue reste annoncée STATE_ERROR (CliCommandRun.java:119-121).

### AUD-QUA-32 — Le comptage déclaré/généré des ratchets de présence (ADR-0089) est recopié 18 fois dans les validateurs, à côté d'un répertoire scripts/lib qui existe

**Sévérité** Moyenne · **Axes** Qualité, Tests · **Effort** M · **Sprint 1 (Les mesures disent vrai)** · **Statut** Fermé avec réserve

**Preuve** — `function Get-SurefireTotals` : scripts/validate-m19.ps1:100, validate-m20.ps1:104, validate-m21.ps1:33, validate-m22.ps1:40, validate-m23.ps1:38, validate-m24.ps1:38, validate-m25.ps1:34, validate-m26.ps1:44, validate-m27.ps1:34 (9 copies, 4 variantes au hachage du corps normalisé) ; boucle en ligne dans validate-d2.ps1:126-137 ; heredoc Python `re.compile(r'\[[0-9]+\]$')` dans validate-m21.sh:57, validate-d2.sh:108, validate-m22.sh:51, validate-m23.sh:46, validate-m24.sh:46, validate-m25.sh:58, validate-m26.sh:73, validate-m27.sh:55. Aussi : `function Invoke-Native(` en 6 copies. scripts/lib/ porte déjà Read-QualityRatchets.ps1 et read-quality-ratchet.sh.

**Impact** — La définition d'une exécution « générée » (nom `méthode()[N]`) est la frontière entre testsMinimum et generatedTestsMinimum : la changer exige 18 éditions synchronisées en deux langages, et aucun test ne compare les copies (seule la lecture de la clé est vérifiée, D2RepositoryHardeningArchitectureTest.java:230).

**Action** — Créer scripts/lib/Get-SurefireTotals.ps1 et scripts/lib/surefire-totals.sh (ou .py appelé via lib/python.sh), les sourcer depuis les validateurs, et ajouter une assertion textuelle refusant `\[[0-9]+\]` hors de ces deux fichiers.

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. Le comptage déclaré/généré vit une fois par plateforme : scripts/lib/Get-SurefireTotals.ps1 et scripts/lib/surefire-totals.sh, sourcés par tous les validateurs (m19..m27, d2, r2, r3 en .ps1 ; m19, m21..m27, d2 en .sh). Les 9 fonctions Get-SurefireTotals et les 8 heredocs Python ont disparu.

*Preuve* — grep `\[[0-9]+\]` sous scripts/ (hors scripts/tests) sur be16d585 : seulement lib/Get-SurefireTotals.ps1:57 et lib/surefire-totals.sh:29 ; grep `function Get-SurefireTotals` : seul lib/Get-SurefireTotals.ps1:51. Tous les validateurs sourcent la lib (ex. validate-m21.sh:49, validate-m21.ps1:11, validate-d2.ps1:12).

*Test* — RepositoryTreeOwnershipTest#onlyTheTwoCountersNameTheSuffixOfAGeneratedExecution (+ #aSecondReadingOfTheSuffixAndAWalkOfTheRootAreFoundInEveryLanguage, #theScriptScansSeeTheCountersAndTheValidators) ; scripts/tests/test_surefire_totals.py rejoue les mêmes cas contre les deux compteurs (lancé par ci.yml:59 et :66, Linux et Windows).

*Réserve* — La duplication secondaire citée dans la preuve d'origine reste : `function Invoke-Native(` encore en 6 copies (validate-m22.ps1:30, m23:30, m24:30, m25:29, m26:39, m27:29) et Invoke-NativeProcessToLog en 2 (m19.ps1:43, m20.ps1:59). L'action ne l'exigeait pas.

### AUD-QUA-33 — Les invariants de persistance sont écrits deux fois, dans store-memory et store-sqlite : 66 messages d'erreur métier identiques

**Sévérité** Moyenne · **Axes** Qualité, Architecture · **Effort** L · **Sprint 10 (Chantiers de fond)** · **Statut** Fermé avec réserve

**Preuve** — comm -12 des littéraux ≥ 25 caractères de morpheus-store-memory/src/main/java/com/morpheus/store/memory/*.java et morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/adapter/*.java -> 66. Ex. : « policy update must advance revision and version by exactly one » MemoryPolicyPackStore.java:98-101 et SqlitePolicyPackStore.java:750-754 (même triple condition) ; « policy scope exceeds active pack budget » MemoryPolicyPackStore.java:154 / SqlitePolicyPackStore.java:335 ; « freshness observation must not move backwards » MemoryPortfolioStore.java:102 / SqlitePortfolioStore.java:270.

**Impact** — Les règles (CAS, budgets PolicyBudgets, monotonie de fraîcheur) vivent dans les adaptateurs et non dans l'application : toute évolution se fait en double, la parité n'étant tenue qu'a posteriori par des tests (PolicyPersistenceParityTest, PortfolioPersistenceParityTest) qui ne couvrent pas forcément chaque branche. Un store tiers devrait les réimplémenter une troisième fois.

**Action** — Remonter les contrôles indépendants du stockage (pas suivant, budgets, monotonie) dans des méthodes du domaine ou de l'application (ex. PolicyPack.Definition.requireNextStep), appelées par les deux stores ; ne laisser aux stores que la détection de conflit concurrent.

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. Les contrôles indépendants du stockage sont remontés une fois : PolicyPack…requireNextStep, PolicyBudgets.requireRoomForActivation/requireRoomForOverride/activePackBudgetExceeded, PortfolioFreshness.requireNotBefore (domaine), ProjectSyncState.requireCompletionBounds, etc., appelés par les stores mémoire et SQLite. Un gate textuel PersistenceInvariantOwnershipTest refuse tout littéral ≥ 25 caractères commun aux deux stores qui n'est pas dans STORAGE_OWNED (35 messages classés MISSING_ROW / CONCURRENT_STATE / COLLISION / SEQUENCE_EXHAUSTION) ; AWAITING_A_MOVE vide, plafond 0.

*Preuve* — be16d585 : mesure de l'audit rejouée (`grep -ohE '"[^"\\]{25,}"'` sur store-memory/*.java et store-sqlite/adapter/*.java, `comm -12`) → 36 lignes contre 66, dont un fragment de concaténation ; les 35 messages restants sont exactement les 35 clés de STORAGE_OWNED (PersistenceInvariantOwnershipTest.java:61-100), tous des absences de ligne, collisions, états concurrents ou épuisement de séquence. Exemples de l'audit : « policy update must advance revision and version by exactly one » n'existe plus qu'en PolicyPack.java:51, appelé par MemoryPolicyPackStore.java:92 et SqlitePolicyPackStore.java:722 ; « freshness observation must not move backwards » en PortfolioFreshness.java:30, appelé par MemoryPortfolioStore.java:147 et SqlitePortfolioStore.java:404 ; ProjectSyncState.requireCompletionBounds appelé par MemorySyncStateStore.java:94 et SqliteSyncStateStore.java:224. Aucun littéral commun entre store-memory et store-sqlite/runtime. Rejeu hors arbre de PersistenceInvariantOwnershipTest : 7/7 verts.

*Test* — PersistenceInvariantOwnershipTest#everyMessageBothStoresWriteIsStorageOwnedOrAwaitingItsMove, #everyStorageOwnedRefusalIsStillWrittenByBothStores, #theListOfRefusalsAwaitingTheirMoveEqualsItsCeiling ; PolicyPersistenceInvariantsTest, SyncPersistenceInvariantsTest (application), PortfolioObservationRefusalTest (domaine), PolicyPersistenceParityTest, PortfolioPersistenceParityTest

*Réserve* — Le budget d'activation et d'override reste décidé deux fois dans l'application : PolicyPackService.java:122-125 et :185-187 écrivent en ligne « policy scope exceeds active pack budget: » / « … override budget: » au lieu d'appeler PolicyBudgets.requireRoomFor* (PolicyBudgets.java:23-38, même texte) ; le gate ne lit que les stores et ne le voit pas (pré-check de service antérieur à l'audit, mais c'est le même invariant écrit deux fois). Changement encore actif : tâche 2.2 non faite (plafond en constante du test, pas de clé dans config/debt-counter-ratchets.properties, écarté faute d'ADR) ; les tests des contrôles remontés ont été écrits avec le code, sans rouge constaté (notes 3.1, 4.1, 5.1, 6.1, 7.2) ; la parité des familles des lots 5 et 6 n'a pas de nouveau test.

*Écart avec le suivi* — Suivi « partiel (changement actif) » : la duplication store-memory/store-sqlite mesurée par l'audit est résorbée et gardée par un gate (seuls des refus propres au stockage restent communs) ; le reste du changement est procédural. Fermé avec réserve plutôt que partiel.

### AUD-SEC-21 — Le fichier d'identités remote est chargé sans vérifier ses propres permissions ni son propriétaire, alors qu'ADR-0105 fonde le modèle de menace sur un fichier rw-------

**Sévérité** Moyenne · **Axes** Sécurité · **Effort** S · **Sprint 3 (Les Élevées : remote, frontière locale, lecture OpenSpec)** · **Statut** Fermé

**Preuve** — morpheus-api/src/main/java/com/morpheus/api/remote/RemoteIdentityFileStore.java:88-101 : readLines vérifie le répertoire parent (requireWriteProtectedDirectory, :93) puis lit le fichier (SafeWorkspaceFileResolver.readUtf8, :95) ; ni le mode, ni l'ACL, ni le propriétaire du fichier lui-même ne sont contrôlés (LocalWritePermissionHardener.requireWriteProtectedDirectory ne parcourt que des répertoires ; hardenFile n'est appelé qu'à l'écriture, :131-133). Même lecture pour le keystore TLS (MorpheusRemoteHttpServerBootstrap.java:163-165). docs/architecture/adr/SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md:73 : « protège contre les autres comptes de la machine — remote-auth.txt en rw------- ». Aucun test sous morpheus-api/src/test ni morpheus-architecture-tests ne mentionne GROUP_WRITE/OTHERS_WRITE pour ce fichier (grep).

**Impact** — Préalable : compte local partageant le groupe du fichier, ou ACL Windows héritée/élargie, et un fichier provisionné ou retouché hors de `server identity create` (copie, éditeur, umask 002). Ce compte ajoute une ligne `moi|ADMIN|sha256(jeton qu'il a choisi)` ; le cache la recharge dans la seconde (MorpheusRemoteIdentitySnapshotCache.java:33) et l'attaquant devient ADMIN remote (probe de plugin = exécution de code). Le démarrage le valide aussi sans broncher.

**Action** — Dans readLines, exiger avant lecture que le fichier soit un fichier régulier possédé par le compte d'exécution (ou un administrateur de confiance) et non inscriptible par groupe/autres/ACL non fiable — la vérification qu'applique déjà hardenFile, en mode lecture seule — et refuser par nom sinon. Idem pour le keystore. Test : fichier en rw-rw---- refusé au démarrage et à la requête.

**Vérification du 19/12** (`be16d585`) — **Fermé**. Le fichier d'identités (RemoteIdentityFileStore.readLines) et le keystore TLS (MorpheusRemoteHttpServerBootstrap.buildSslContext) sont vérifiés avant lecture par LocalWritePermissionHardener.requireWriteProtectedFile : fichier régulier, non lien, propriétaire = compte d'exécution ou administrateur de confiance, aucun bit d'écriture groupe/autres (POSIX), aucune entrée ALLOW donnant un droit d'écriture à un principal non fiable (ACL Windows). Vérification sans réparation ; refus nommés FOREIGN_WRITER_REFUSAL / KEYSTORE_FOREIGN_WRITER_REFUSAL.

*Preuve* — RemoteIdentityFileStore.java:89-108 et :110-117 ; MorpheusRemoteHttpServerBootstrap.java:170 et :193-195 ; LocalWritePermissionHardener.java:117-150 (POSIX + ACL). Rejoué avec le hardener compilé depuis be16d585, sous un compte opx : fichier 0600 → WRITE_PROTECTED ; fichier 0620 → « Sensitive file must not be writable by group or other users » ; fichier 0600 possédé par un autre compte → « owned by an untrusted principal ». Le cache de rechargement passe par readLines.

*Test* — RemoteIdentityFileStoreTest#anIdentityFileAnotherAccountCanWriteIsRefusedUnchanged ; MorpheusRemoteIdentitySnapshotCacheTest#aReloadOfAFileAnotherAccountCanWriteAuthenticatesNoIdentityUntilItsPermissionsAreRestored ; MorpheusRemoteHttpServerBootstrapContractTest#aKeystoreAnotherAccountCanWriteIsRefusedBeforeItIsReadAndLeftUnchanged (ForeignWriteAccess : bit groupe en POSIX, entrée ACL Everyone/Users sous Windows, assumeTrue si le SID ne se résout pas)

### AUD-SEC-23 — Un lecteur remote fait évaluer jusqu'à environ 1 000 appels de fonction Java par ligne de requirement, et une erreur SQL au-delà : le nombre de termes de recherche n'est pas borné

**Sévérité** Moyenne · **Axes** Sécurité, Performance · **Effort** S · **Sprint 3 (Les Élevées : remote, frontière locale, lecture OpenSpec)** · **Statut** Fermé

**Preuve** — morpheus-application/src/main/java/com/morpheus/application/query/RequirementSearchQuery.java:20-27 : terms() découpe le texte sur les blancs sans plafond ; morpheus-store-sqlite/.../adapter/SqliteVersionedRequirementStore.java:433-436 ajoute un « AND instr(morpheus_requirement_corpus(requirement_key, title, statement), ?) > 0 » par terme, fonction Java enregistrée par Function.create (:452-461) qui reconstruit et met en minuscules le corpus à chaque appel, évaluée dans le CTE du total et dans celui de la page (:441-444). Seule borne amont : 8 192 octets bruts par valeur (HttpQueryBudget.java:22) ; « a+a+…» (URLDecoder, MorpheusHttpQuery.java:103) donne 4 096 termes. Route : GET /projects/{projectId}/requirements?query=… (MorpheusRequirementsHttpRoutes.java:61), rôle READ.

**Impact** — Préalable : remote authentifié READ (ou appelant local). Chaque requête fait faire au plus ~998 × (lignes CURRENT du snapshot) × 2 rappels JNI (au-delà, la requête échoue en erreur SQL, à classer côté HTTP) sur un worker de base ; le coût exact n'a pas pu être mesuré ici (pas de sqlite-jdbc). Quelques requêtes concurrentes peuvent occuper les 8 workers au-delà de l'échéance READ de 60 s, la requête SQLite n'étant pas annulée par l'interruption.

**Action** — Plafonner le nombre de termes (et dédoublonner) dans RequirementSearchQuery ou RequirementPageCriteria, refusé par nom à la frontière ; calculer le corpus une fois par ligne (colonne générée ou sous-requête) plutôt qu'une fois par terme. Vérifier le statut HTTP rendu aujourd'hui pour ≥ 1 000 termes (SQLException) : un refus de requête doit être un 400 nommé, pas un 409/500.

**Vérification du 19/12** (`be16d585`) — **Fermé**. RequirementSearchQuery dédoublonne les termes et refuse plus de MAX_TERMS = 32 termes distincts dans son constructeur compact ; le store SQLite appelle une seule fonction morpheus_requirement_match par ligne avec tous les termes en un paramètre, et calcule le corpus une fois par ligne.

*Preuve* — morpheus-application/.../query/RequirementSearchQuery.java:17-26 ; SqliteVersionedRequirementStore.java:428-436 (un appel de MATCH_FUNCTION par ligne) et :456-470 (corpus construit une fois, termes découpés une fois par instruction). Les quatre chemins passent par le constructeur : HTTP local et remote (MorpheusRequirementQueryApiService.java:43 ; le remote relaie vers le serveur local), MCP (MorpheusRequirementMcpTools.java:53), CLI (MorpheusRequirementCli.java:62). Seule autre fabrique de critères à termes : RequirementPageCriteria.lexical, appelée uniquement par RequirementQueryService.java:61 avec query.terms().

*Test* — MorpheusRequirementSearchBoundIntegrationTest#aSearchBeyondTheBoundIsRefusedWith400AndNamesTheBound (400, pas une erreur SQL) ; CatalogueToolsAnswerTest (MCP) ; MorpheusCliTest (l. 160) ; RequirementQueryServiceTest#repeatedTermsCountOnceAndKeepTheOrderOfTheirFirstAppearance ; SqliteRequirementPageTest

### AUD-SEC-24 — Un lecteur remote lance un JVM pair MINOS/NEXUS par requête et peut tenir les 8 workers de base 20 s chacun, sans voie de concurrence dédiée

**Sévérité** Moyenne · **Axes** Sécurité, Performance · **Effort** M · **Sprint 3 (Les Élevées : remote, frontière locale, lecture OpenSpec)** · **Statut** Fermé avec réserve

**Preuve** — MorpheusRemoteRoutePolicy.java:70, :75 (augmented-context, POST, READ) et :92 (external-references/{referenceId}/resolution, GET, READ) ; chaque appel ouvre une nouvelle passerelle : MinosMcpExternalReferenceResolver.java:45 (gatewayFactory.open()), NexusMcpTechnicalContextProvider.java:46 et :63 — copie vérifiée du JAR épinglé (empreinte SHA-256) puis ProcessBuilder (BoundedStdioClientTransport.java:220) ; délai par défaut PeerLaunchSettings.java:22 (20 s). Le gestionnaire tourne entier sur un des 8 workers (DatabaseWorkOffloadingHttpServer.java:22-25, DatabaseCallWorkers.java:47) ; aucun sémaphore propre aux pairs (grep Semaphore dans morpheus-integration-* et morpheus-mcp-transport : aucun).

**Impact** — Préalable : remote READ, intégration MINOS ou NEXUS configurée. Huit requêtes en boucle maintiennent huit JVM pairs et huit copies de JAR en vie et saturent les workers : toute autre requête remote attend 10 s puis est refusée (ADMISSION_WAIT). Le rôle le plus faible obtient un déni de service de toute l'API.

**Action** — Donner aux appels de pair un plafond propre (sémaphore de 1-2 par pair, refus 429 nommé), ou réutiliser une session de pair par processus ; envisager le rôle WRITE pour ces routes en remote.

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. McpPeerAdmission (morpheus-mcp-transport) : sémaphore de SESSIONS_PER_PEER = 2 par pair, tryAcquire sans attente, refus « <PEER> MCP peer is saturated » avant toute copie de JAR ou lancement. Une admission par pair et par processus, tenue par MinosIntegrationRuntime / NexusIntegrationRuntime, résolus une fois au lancement de chaque mode (api, api --remote, mcp).

*Preuve* — McpPeerAdmission.java:17-37 ; MinosIntegrationRuntime.java:21,29,51 ; NexusIntegrationRuntime.java:22 ; NexusMcpTechnicalContextProvider.java:24-25 ; MorpheusMain.java:198-204, 240-241, 264-265 et runRemoteApi (résolution unique par processus). Les constructeurs package-private qui créent une admission neuve (MinosMcpCodeGateway.java:71-79, NexusMcpContextGateway.java:75-85) n'ont aucun appelant de production (grep */src/main). Le refus MINOS devient ExternalReferenceResolverResult.Status.UNAVAILABLE, NEXUS TechnicalContextObservation.unavailable (NexusMcpTechnicalContextProvider.java:65).

*Test* — NexusPeerBurstAdmissionIntegrationTest#aBurstOfReadersHoldsNoMoreSessionsThanTheBoundAndTheOthersAreRefusedAtOnce ; MinosMcpExternalReferenceResolverTest#aSaturatedPeerIsUnavailableBeforeItsJarIsCopiedAndAFreedPlaceServesAgain

*Réserve* — Le refus n'est pas un 429 nommé (option de l'action) mais une réponse dégradée UNAVAILABLE ; deux sessions par pair restent tenues jusqu'à 20 s sur des workers de base, soit au plus 4 des 8 workers pour MINOS + NEXUS ; les routes restent au rôle READ en remote.

### AUD-TST-29 — Les validateurs parcourent tout l'arbre depuis la racine sans écarter .claude/worktrees/ : validate-d2 échoue au compte des POM et les comptes Surefire de m19 à m27 et de d2 lisent les copies de travail

**Sévérité** Moyenne · **Axes** Tests, Qualité · **Effort** S · **Sprint 1 (Les mesures disent vrai)** · **Statut** Fermé avec réserve

**Preuve** — scripts/validate-d2.sh:66-69 (`for path in root.rglob('pom.xml') if 'target' not in path.parts` puis égalité stricte avec les modules) ; scripts/validate-d2.ps1:57-61 (même compte, filtre `target` seul) ; scripts/validate-m21.sh:61 (`base.rglob('target/surefire-reports/TEST-*.xml')`) ; scripts/validate-m21.ps1:37-38 et scripts/validate-m20.ps1:104-107,123-125 (`Get-ChildItem -Path $Root -Recurse`) ; même motif dans validate-m19/m22..m27/d2 (grep `rglob('target/surefire-reports` : 9 scripts .sh). .gitignore:37 ignore `.claude/worktrees/`. Le côté Java a corrigé exactement ce défaut : morpheus-architecture-tests/.../RepositoryTree.java:20-25 (« a gate that counted the reactor POMs found three times as many »), et RepositoryTreeOwnershipTest ne tient que les sources de test, pas scripts/ (grep `worktrees` dans scripts/ : 0 résultat).

**Impact** — Sur la machine du mainteneur, dès qu'un worktree d'agent existe : validate-d2 refuse un build sain (POM « unexpected ») ; validate-m21/m22..m27 additionnent les exécutions des copies, ce qui masque une baisse réelle de testsMinimum/architectureTestsMinimum, et importent leurs échecs ; validate-m20 refuse la répétition pour un skip d'une autre révision. La CI part d'un checkout propre et ne le voit pas : le relevé local cesse d'être une preuve.

**Action** — Dans chaque validateur (.sh et .ps1), restreindre le parcours aux modules déclarés par le POM racine (`<root>/<module>/target/surefire-reports`, comme SkippedTestReasonGateTest), ou écarter `.claude/worktrees` et tout répertoire portant son propre `.git` ; ajouter à GateReachabilityArchitectureTest ou à RepositoryTreeOwnershipTest un interdit textuel de `rglob(`/`Get-ChildItem -Recurse` depuis la racine dans scripts/.

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. Les comptes Surefire ne lisent plus que <racine>/<module déclaré>/target/surefire-reports (les deux libs lisent les <module> du POM racine). Le compte des POM de validate-d2 passe par `git ls-files --cached --others --exclude-standard`, qui écarte .claude/worktrees/ (ignoré). validate-m20 (Get-UnexplainedSkips) passe aussi par Get-SurefireReportFiles.

*Preuve* — scripts/lib/surefire-totals.sh:45 `(root / module / 'target' / 'surefire-reports').glob(...)` ; lib/Get-SurefireTotals.ps1:42 ; validate-d2.sh:67-69 et validate-d2.ps1:58-61 (git ls-files) ; validate-m20.ps1:109. grep `rglob(` / `Get-ChildItem … -Recurse -Path $repo` dans les validateurs : 0. Cas « a copy of the repository under .claude/worktrees is not counted » dans scripts/tests/test_surefire_totals.py, joué sur les deux compteurs.

*Test* — RepositoryTreeOwnershipTest#noScriptWalksTheRepositoryRootToFindItsReports (interdit textuel `rglob(`/`Get-ChildItem -Recurse`/`find` depuis la racine dans scripts/) ; scripts/tests/test_surefire_totals.py ; test_validator_verdicts.py.

*Réserve* — L'interdit est nominal (variables root|base|repo|repo_root) : scripts/check-diff-coverage.py:186 parcourt encore `Path(".").rglob(...jacoco.xml)` depuis la racine sans être vu par la règle. Il ne compte aucune présence et ne tourne qu'en CI (ci.yml:77, checkout propre), et le rapport agrégé y a priorité ; lancé localement avec un worktree, il lirait les rapports de la copie pour combler un trou.

### AUD-TST-31 — morpheus-store-sqlite a la couverture propre la plus basse des modules produit (81,15 % / 70,58 %) et porte 421 des 802 lignes de crédit emprunté

**Sévérité** Moyenne · **Axes** Tests · **Effort** M · **Sprint 2 (Signaler avant de corriger)** · **Statut** Fermé avec réserve

**Preuve** — config/coverage-qualification/per-module/Linux-42306627340.txt (module.morpheus-store-sqlite : lineCovered=3229, lineMissed=749, branchCovered=860, branchMissed=357) ; config/m21-per-module-coverage-floors.properties (morpheus-store-sqlite 0.803 / 0.692 : marge 34 lignes et 17 branches) ; morpheus-coverage-report/src/test/java/com/morpheus/coverage/BorrowedCoverageGateTest.java:72-73,97 (QUALIFIED_BORROWED_LINES=801, `morpheus-store-sqlite 421 125`). SqliteSnapshotBusinessContentWriter (303 lignes non vides) n'est nommé par aucun test du module (grep -w), seulement par SqliteStorePackagesArchitectureTest. À la tête a04f32bd (build du mainteneur) : 3228 couvertes / 750 manquées, 859 / 358 branches ; marge sur le seuil du module 0,803 / 0,692 : 33 lignes et 16 branches (3228 − ⌈0,803×3978⌉, 859 − ⌈0,692×1217⌉).

**Impact** — Le module qui porte les données, les migrations et le CAS laisse 749 lignes et 357 branches sans test propre, dont plus de la moitié de tout le crédit emprunté du réacteur : une régression d'un chemin SQLite n'est vue que par des tests de contrat du module d'architecture, que l'échelle par module ne crédite pas, et la marge de 17 branches sur le seuil du module est la plus serrée en valeur relative.

**Action** — Lire le rapport jacoco.xml propre du module après un clean verify, lister les classes de store-sqlite dont les lignes empruntées dominent, et écrire leurs tests dans morpheus-store-sqlite (en priorité SqliteSnapshotBusinessContentWriter et les chemins d'échec des stores à CAS) ; requalifier ensuite le seuil du module.

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. Tests ajoutés dans morpheus-store-sqlite (SqliteExternalReferenceStorePersistenceTest, SqliteRequirementVersionRefusalTest, etc.), requalification des trois grandeurs à e9f6ea9f, seuils du module relevés 0,803/0,692 → 0,888/0,770.

*Preuve* — config/coverage-qualification/per-module/*-49630298449/-49636048227.txt : module.morpheus-store-sqlite plus basse mesure (Linux-49630298449) 3582 couvertes / 402 manquées (89,91 %), 959 / 264 branches (78,41 %), contre 81,15 % / 70,58 % et 750 manquées au 17/11 ; crédit emprunté du module 421/125 → 90/52 (borrowed/*.txt, BorrowedCoverageGateTest.java:97). Seuils config/m21-per-module-coverage-floors.properties:32-33 = 0,888/0,770 ; marge rejouée : 3582 − ⌈0,888×3984⌉ = 44 lignes, 959 − ⌈0,770×1223⌉ = 17 branches.

*Test* — CoverageQualityGateTest#everyModuleOfThePopulationHoldsItsOwnFloor ; CoverageQualificationEvidenceTest#everyModuleFloorStaysInsideItsQualifiedWindow ; nouveaux tests du module.

*Réserve* — (1) La mesure conservée date de e9f6ea9f (15/12) : depuis, les sprints 5, 6 et 10 ont modifié lourdement le module (SqliteTraceabilityStore +283, SqliteSchemaManager +180, SqlitePortfolioStore +163, migrations V025-V028, audit-diffstat.txt) ; aucune mesure à be16d585 n'est disponible ici, seul le gate par module du build la tient. (2) La marge en branches reste 17, comme au 17/11. (3) SqliteSnapshotBusinessContentWriter n'est toujours nommé par aucun test du module ; le design du changement affirme 0 ligne manquée sur 186 par les tests du store (non revérifiable sans rapport JaCoCo).

### AUD-TST-32 — Les budgets de nœuds et de liens de TraceabilityTraversalService ne sont testés que dans morpheus-architecture-tests ; le module application ne teste que la troncature en profondeur

**Sévérité** Moyenne · **Axes** Tests, Architecture · **Effort** S · **Sprint 2 (Signaler avant de corriger)** · **Statut** Fermé

**Preuve** — morpheus-application/src/main/java/com/morpheus/application/traceability/TraceabilityTraversalService.java:125-131 (`LINK_BUDGET_REACHED:`/`NODE_BUDGET_REACHED:`) ; seuls tests qui les déclenchent : morpheus-architecture-tests/src/test/java/com/morpheus/architecture/TraceabilityTruncationContractTest.java:75-82,107-108. Dans application : ChangeAnalysisServiceTest.java:156-171 ne couvre que `DEPTH_BUDGET_REACHED`, CompactQueryViewServiceTest.java:250 recopie la chaîne sans traverser. La classe (177 lignes non vides) n'est nommée par aucun test d'application. Le module application concentre 933 des 2265 branches manquées de l'échelle par module (per-module/Linux-42306627340.txt) et 175 lignes / 136 branches empruntées (BorrowedCoverageGateTest.java:83).

**Impact** — La troncature bornée avec raison est un contrat de déterminisme (rules/code-style.md) exposé par trace_requirement et get_change_context ; sa preuve vit hors du module, n'est pas créditée par le seuil d'application et disparaîtrait avec une réorganisation du module d'architecture sans qu'aucun gate de couverture du module ne bouge.

**Action** — Écrire dans morpheus-application un test de TraceabilityTraversalService avec un double écrit à la main du port de traçabilité (exception prévue par rules/testing.md), qui atteint MAX_NODES et MAX_LINKS et asserte la raison exacte ; laisser le test de contrat en place.

**Vérification du 19/12** (`be16d585`) — **Fermé**. TraceabilityTraversalServiceTest dans morpheus-application, avec un double écrit à la main du port réduit à outgoing/incoming : atteint MAX_NODES et MAX_LINKS, asserte la raison exacte, les cas limites exacts non tronqués, le déterminisme et la traversée expliquée.

*Preuve* — morpheus-application/src/test/java/com/morpheus/application/traceability/TraceabilityTraversalServiceTest.java:46-136 ; raison produite TraceabilityTraversalService.java:126,131.

*Test* — TraceabilityTraversalServiceTest#aStarWiderThanTheNodeBudgetStopsAtTheBudgetAndNamesIt, #moreParallelLinksThanTheLinkBudgetStopAtTheBudgetAndNameIt, #aStarThatFillsTheNodeBudgetExactlyIsNotTruncated, #parallelLinksThatFillTheLinkBudgetExactlyAreNotTruncated.

### AUD-PRF-21 — L'état d'orchestration d'un changement recalcule 10 fois le rapport de complétude de tout le snapshot et recharge 20 fois son contenu métier

**Sévérité** Moyenne · **Axes** Performance · **Effort** M · **Sprint 5 (Le coût des lectures)** · **Statut** Fermé avec réserve

**Preuve** — morpheus-application/src/main/java/com/morpheus/application/orchestration/ChangeOrchestrationStateService.java:78 `completenessService.assessSnapshot(active.id())` (rapport complet, tous changements), :82 `contentStore.findSnapshotContent(active.id())`, :160-164 `for (ChangeLifecycleState target : ChangeLifecycleState.values()) { ... transitionService.evaluateActive(` (10 états, 9 cibles) ; ChangeTransitionEvaluationService.java:59 `lifecycleQuality.assessDerivedActive(` puis :163 `contentStore.findSnapshotContent(` ; ChangeLifecycleQualityService.java:177 `completenessService.assessSnapshot(snapshotId)` ; ChangeCompletenessService.java:68 (contenu), :72 (`listCurrentRequirementVersions`), :94 (`traceabilityStore.outgoing` par changement). SqliteSnapshotBusinessContentReader.find = 1 + 9 lectures parentes + 6 lectures enfants (`readValuesByOwner`) = 16 requêtes.

**Impact** — Un appel (HTTP GET /api/v1/projects/{projectId}/changes/{changeId}/orchestration, outil MCP get_change_orchestration_state, CLI change-orchestration state — contracts/public-surfaces.tsv:74) avec un cycle de vie observé exécute 10 rapports de complétude, 20 chargements du contenu métier (20 × 16 = 320 requêtes), 10 chargements intégraux des requirements CURRENT et 10 × C lectures de traçabilité (C = changements du snapshot, chacune 2 + L requêtes, cf. AUD-PRF-24), plus 10 fois le filtrage O(C × (contraintes + décisions + tâches + critères)) en mémoire. Sur les tailles du gate M19 de lecture de contenu (2 000 changements, 4 000 critères, budget 1 s par lecture), on parle de 20 000 lectures de traçabilité et, par extrapolation non mesurée, de l'ordre de la dizaine de secondes pour un appel que JARVIS fait en routine. Aucun budget M19 ne mesure ce chemin.

**Action** — Calculer le rapport de complétude et le contenu une seule fois par appel et les passer aux 9 évaluations : ajouter à ChangeTransitionEvaluationService/ChangeLifecycleQualityService une variante qui reçoit le snapshot, le ChangeCompletenessAssessment du changement et le SnapshotBusinessContent déjà lus ; n'évaluer la complétude que du changement demandé (pas de tout le snapshot). Ajouter un budget M19 (ou un test de coût en nombre de requêtes) sur l'état d'orchestration.

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. ChangeOrchestrationStateService.active lit une fois le snapshot actif, le contenu métier et n'évalue la complétude que du changement demandé (ChangeCompletenessService.assessChange, nouvelle surcharge sur contenu déjà lu) ; les 9 transitions passent par ChangeTransitionEvaluationService.evaluate(snapshot, content, completeness, …) → ChangeLifecycleQualityService.assessDerived(snapshot, completeness, …), qui ne relisent rien. Les lectures SQLite sous-jacentes sont en nombre fixe (AUD-PRF-24/26).

*Preuve* — be16d585 : ChangeOrchestrationStateService.java:78 (un findSnapshotContent), :81 (assessChange du seul changement), :160-171 (boucle sur 9 cibles appelant transitionService.evaluate avec content et completeness, aucun assessSnapshot) ; ChangeTransitionEvaluationService.java:84-97 ; ChangeLifecycleQualityService.java:87-133 (aucune lecture de store) ; ChangeCompletenessService.java:75-108 (une liste des requirements CURRENT, un outgoing AFFECTS du seul changement). Recompte comme l'audit : 1 évaluation de complétude (1 changement, plus 10 rapports de tout le snapshot), 1 chargement de contenu (au lieu de 20), 1 liste des requirements CURRENT (au lieu de 10), 2 lectures de traçabilité (AFFECTS du changement + liens non résolus) au lieu de 10 × C, 1 findByOwner. En requêtes SQLite, décompte statique : activeSnapshot 1 + contenu 16 (1 en-tête + 8 tables parentes + 7 readValuesByOwner, SqliteSnapshotBusinessContentReader.java:55-78) + requirements 1 + 2 × 2 traceability (SqliteTraceabilityStore.java:296-315) + findByOwner 4 (SqliteExternalReferenceStore.java:112-143) ≈ 26 requêtes, indépendantes de C et du nombre de transitions (audit : 320 requêtes pour le seul contenu). Rejeu : domaine + application + store-memory compilés par javac hors de l'arbre, ChangeOrchestrationStateCostTest exécuté par un lanceur minimal : 4/4 verts, comptes « content=1, requirements=1, traceability=2 » identiques avec 0 et 24 autres changements. Violation plantée (assessSnapshot réinséré dans la boucle de transitionEvaluations) : comptes content=10, requirements=10, traceability=11, everyTransitionIsEvaluatedOnOneContentRead rouge.

*Test* — ChangeOrchestrationStateCostTest#everyTransitionIsEvaluatedOnOneContentRead, #moreChangesInTheSnapshotCostNoMoreReads, #theStateOfAChangeDoesNotDependOnItsNeighbours (morpheus-architecture-tests, actifs) ; requêtes SQL par port : SqliteSnapshotBusinessContentReadCostTest, SqliteTraceabilityReadCostTest, SqliteExternalReferenceReadCostTest ; budget M19 orchestration_state (M19FullPublishPerformanceGate, lane nocturne)

*Réserve* — 1) Le test de coût compte des appels de ports (store mémoire), pas des requêtes : le nombre de requêtes d'un appel complet n'est tenu que par composition des tests de coût par store, aucun test ne compte les requêtes SQL d'un état d'orchestration de bout en bout. 2) La Javadoc de ChangeOrchestrationStateCostTest.java:75-78 affirme que la violation plantée fait rougir deux tests ; rejouée sur be16d585, seul everyTransitionIsEvaluatedOnOneContentRead rougit (moreChangesInTheSnapshotCostNoMoreReads reste vert, assessSnapshot ne lisant plus la traçabilité par changement depuis AUD-PRF-23/24) : la trace est périmée, la règle tient quand même. 3) docs/project/roadmap/M19_PERFORMANCE_BUDGETS.md exige de « consigner sa mesure après correction ici » (l.178) et ne porte que la mesure avant correction (l.188, 202) ; la mesure après (orchestration_state_p95 215 ms, Windows seul) n'est que dans les tasks.md archivés ; Linux non mesuré.

*Écart avec le suivi* — Suivi déclaré « partiel (changement actif) » : le seul changement actif cité (bound-the-runtime-to-adapter-edges-of-the-sqlite-store) ne porte aucune tâche de AUD-PRF-21, il cite le sprint 5 comme prérequis (tasks.md:3). La correction est livrée et tenue : fermé avec réserve.

**Débloque** — AUD-PRF-22

### AUD-PRF-22 — L'évaluation de gouvernance recalcule un rapport complet par règle, sans mémoïsation, jusqu'à 4 096 règles, et lit les overrides une requête par règle

**Sévérité** Moyenne · **Axes** Performance · **Effort** M · **Sprint 5 (Le coût des lectures)** · **Statut** Fermé avec réserve

**Preuve** — morpheus-application/src/main/java/com/morpheus/application/policy/PolicyEvaluationService.java:65 `PolicyEvaluation.Fact fact = facts.resolve(scope, rule);` et :67 `store.findOverride(scope, version.packId(), rule.id())` dans la boucle sur `version.rules()` ; PolicyBudgets.java:5-6,10 `MAX_RULES_PER_PACK = 128`, `MAX_ACTIVE_PACKS_PER_SCOPE = 32`, `MAX_DRY_RUN_EVALUATIONS = 4096` ; DefaultPolicyFactResolver.java:132 `quality.assessActive(project.projectId())` (QUALITY_THRESHOLD), :198 `compositions.findActive(` (même règle), :107 `lifecycle.evaluateActive(` (LIFECYCLE_GUARD → rapport de complétude complet, cf. AUD-PRF-21) ; QualityReportService.java:56-60 cinq sous-évaluations, dont 4 chargent le contenu et 4 la liste des requirements CURRENT.

**Impact** — POST /api/v1/policies/evaluate et l'outil MCP evaluate_policies (public-surfaces.tsv:42) : chaque règle QUALITY_THRESHOLD refait un rapport qualité complet (4 × 16 requêtes de contenu, 4 listes intégrales de requirements, ≈ 3R + 2T + 2C + 2D + E lectures de traçabilité, cf. AUD-PRF-23) et relit l'état de composition (1 requête par conflit) ; 128 règles de qualité dans un pack = 128 rapports identiques sur le même snapshot ACTIVE. Le budget borne le nombre de règles, pas le travail par règle. Les 4 096 `findOverride` sont un N+1 alors que `LIST_OVERRIDES` par portée existe (SqlitePolicyPackStore.java:41-45).

**Action** — Mémoïser par évaluation (instance de résolveur par appel) le rapport qualité, l'état de composition et le rapport de complétude par snapshot ACTIVE ; lire les overrides de la portée une fois (LIST_OVERRIDES) et les indexer par (pack, règle). Ajouter un budget M19 sur une évaluation de gouvernance à pleine charge.

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. PolicyEvaluationService ouvre une Evaluation par appel public (résolveur forOneEvaluation + overrides de la portée lus une fois par listOverrides et indexés par pack/règle). DefaultPolicyFactResolver.Evaluation mémoïse par projet le snapshot actif (ActiveSnapshot) : rapport qualité, état de composition et SnapshotTransitionEvaluations (contenu, requirements et complétude par changement lus une fois) calculés à la première règle qui les demande.

*Preuve* — be16d585 : PolicyEvaluationService.java:68-71 (boucle des règles : evaluation.facts.resolve et evaluation.override, plus de store.findOverride), :106-124 (listOverrides une fois, TreeMap) ; grep findOverride en production : seulement PolicyPackService.java:178,214 (écritures CAS) et les stores ; DefaultPolicyFactResolver.java:131-153 (Map activeSnapshots), :194-225 (report/composition/transitions mémoïsés) ; SnapshotTransitionEvaluations.java (contenu et requirements lus une fois). Rejeu hors arbre de PolicyEvaluationCostTest : 9/9 verts ; violation plantée (mémoïsation du rapport retirée dans ActiveSnapshot.metrics) → aPackOfQualityRulesComputesOneReport rouge (content=4/requirements=4/traceability=5/composition=1 pour 1 règle contre content=128… pour 32) et manyPacksOfQualityRulesComputeOneReport rouge (260 lectures de contenu).

*Test* — PolicyEvaluationCostTest#manyRulesReadTheOverridesOfTheScopeOnce, #aPackOfQualityRulesComputesOneReport, #manyPacksOfQualityRulesComputeOneReport, #lifecycleGuardsOnTwoChangesReadTheContentAndTheRequirementsOnce, #everyRuleOfASharedPackReportsWhatItReportsAlone ; budget M19 policy_pack_evaluation (lane nocturne)

*Réserve* — Un rapport qualité, calculé une fois par évaluation, coûte encore 4 chargements du contenu métier et 4 listes intégrales des requirements CURRENT (QualityReportService.java:64-70 appelle cinq sous-services qui relisent chacun ; mesuré au rejeu : content=4, requirements=4) — hors de l'action du constat, mais c'est la part restante de son impact. Budget M19 : mesure après correction consignée seulement dans les tasks.md archivés (policy_pack_evaluation_p95 978 ms, quality_report_p95 987 ms pour une borne de 1 000 ms, Windows seul) et non dans M19_PERFORMANCE_BUDGETS.md ; la marge du rapport qualité est de 1,3 %.

**Dépend de** — AUD-PRF-21 : La mémoïsation du rapport par évaluation réutilise la variante d'évaluation qui accepte un rapport déjà calculé, introduite par la correction de l'orchestration.

### AUD-PRF-23 — Le contrôle des requirements orphelins fait deux lectures complètes de liens (avec preuves) par requirement CURRENT pour tester une absence

**Sévérité** Moyenne · **Axes** Performance · **Effort** M · **Sprint 5 (Le coût des lectures)** · **Statut** Fermé

**Preuve** — morpheus-application/src/main/java/com/morpheus/application/quality/RequirementQualityService.java:62-70 `for (RequirementVersionRecord record : currentRequirements) { ... boolean hasOutgoing = !traceabilityStore.outgoing(snapshot.id(), subject, Set.of()).isEmpty(); boolean hasIncoming = !traceabilityStore.incoming(snapshot.id(), subject, Set.of()).isEmpty();` ; même motif par tâche (TaskQualityService.java:82), par décision (DecisionReferenceQualityService.java:103) et par racine de tout type (DecisionReferenceQualityService.java:201).

**Impact** — 2R lectures de traçabilité par rapport qualité (R = requirements CURRENT), chacune 2 + L requêtes et la construction de tous les liens et preuves, pour un booléen. Sur la fixture M19 (10 000 requirements, 25 000 liens) : ≥ 40 000 requêtes plus une par lien rencontré. Le rapport est atteint par la CLI `quality` et par chaque règle QUALITY_THRESHOLD (AUD-PRF-22).

**Action** — Ajouter au port TraceabilityStore une lecture ensembliste par snapshot (identités ayant au moins un lien entrant ou sortant, ou les liens par type d'extrémité en une requête : `SELECT DISTINCT source_identity_id ... UNION target_identity_id ... JOIN snapshot_traceability_links WHERE snapshot_id = ?`) et l'employer dans les quatre services qualité ; garder la parité store-memory.

**Vérification du 19/12** (`be16d585`) — **Fermé**. Le port TraceabilityStore gagne deux lectures ensemblistes, identitiesWithAnyLink(snapshot, kind) et linksBetweenKinds(snapshot, sources, relations, cibles), implémentées en mémoire et en SQLite ; RequirementQualityService, TaskQualityService (via ChangeAffectedRequirements.byChange), DecisionReferenceQualityService et ChangeCompletenessService.assessPublished les emploient au lieu d'une lecture outgoing/incoming par entité.

*Preuve* — be16d585 : RequirementQualityService.java:58-72 (une liste, un identitiesWithAnyLink, test d'appartenance en mémoire) ; grep `outgoing(|incoming(` dans application/quality : seul ChangeCompletenessService.java:146 (le changement demandé, cf. AUD-PRF-21) ; DecisionReferenceQualityService.java:100 et :208 et ChangeAffectedRequirements.java:23 en linksBetweenKinds ; SqliteTraceabilityStore.java:151-174 (identitiesWithAnyLink, une requête). Rejeu hors arbre de QualityReportTraceabilityCostTest : 2/2 verts (lectures de traçabilité d'un rapport égales entre un petit et un grand snapshot, constats identiques à la population). Un rapport fait 5 lectures de traçabilité au total (rejeu PolicyEvaluationCostTest), contre 2R + … à l'audit.

*Test* — QualityReportTraceabilityCostTest#aLargerSnapshotCostsTheSameTraceabilityReads, #theFindingsAreThoseTheLinksOfTheSnapshotEstablish ; TraceabilitySetReadParityTest (parité mémoire/SQLite) ; SqliteTraceabilityReadCostTest#theSetReadsPrepareTheSameStatementsWhateverTheNumberOfLinksAndOfEvidence

### AUD-PRF-24 — Chaque lecture de liens de traçabilité exécute une requête de preuves par lien et revérifie le snapshot à chaque appel

**Sévérité** Moyenne · **Axes** Performance, Tests · **Effort** S · **Sprint 5 (Le coût des lectures)** · **Statut** Fermé

**Preuve** — morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/adapter/SqliteTraceabilityStore.java:180 `requireSnapshot(snapshotId);` (SELECT 1 FROM knowledge_snapshots, à chaque appel), :191 `links.add(mapLink(result));` → :416 `return mapLink(result, linkId, evidence(linkId));` → :441-443 `SELECT evidence_id FROM traceability_link_evidence WHERE link_id = ? ORDER BY evidence_id`, préparée et exécutée dans la boucle du ResultSet parent. L'écriture lit pourtant les preuves en tranches (`findDefinitions`, :303-310). Le coût d'écriture est gardé (SqliteTraceabilityBatchWriteCostTest), aucun test de coût ne garde la lecture.

**Impact** — Une lecture outgoing/incoming coûte 2 + L requêtes (L = liens retournés) au lieu de 2. Toutes les traversées (TraceabilityTraversalService, ChangeAnalysisService, contexte de changement/requirement) et tous les services qualité multiplient ce coût par nœud. Le gate M19 de traversée mesure ce chemin avec exactement une preuve par lien (M19TraceabilityPerformanceGate.java:353), donc sous-estime un projet réel à plusieurs preuves par lien.

**Action** — Lire les preuves des liens retournés en une requête jointe (`LEFT JOIN traceability_link_evidence` ordonné par link_id, evidence_id, regroupé en mémoire) ou par la lecture en tranches existante ; vérifier l'existence du snapshot seulement si le résultat est vide. Ajouter un test de coût de lecture (nombre de prepareStatement indépendant de L) à côté de SqliteTraceabilityBatchWriteCostTest.

**Vérification du 19/12** (`be16d585`) — **Fermé**. SqliteTraceabilityStore.endpointQuery lit les liens en une requête puis les preuves de tous ces liens en une seconde requête (même sélection, regroupement en mémoire) ; l'existence du snapshot n'est vérifiée que si le résultat est vide. Même schéma pour les lectures ensemblistes.

*Preuve* — be16d585 : SqliteTraceabilityStore.java:296-315 (readRows, puis requireSnapshot seulement si rows.isEmpty(), puis readEvidence) et :331-344 ; la lecture de preuve par lien (evidence(linkId), :636) ne sert plus qu'à mapLink(ResultSet) des lectures d'un seul lien (findLink :123, findDefinitionInternal :581). SqliteTraceabilityReadCostTest.java:51-53 consigne la violation plantée (« 3 links=5 statements, 300 links=302 statements »). Non rejoué : sqlite-jdbc indisponible dans cette session (dépôt Maven inaccessible) ; vérification par lecture du code.

*Test* — SqliteTraceabilityReadCostTest#aSmallAndALargeReadPrepareTheSameStatements (2 requêtes pour 3 comme pour 300 liens à 4 preuves), #aRelationFilterAndAnEmptyReadCostTheSameWhateverTheSize, #everyLinkReadComesBackWithTheEvidenceItWasStoredWith (morpheus-store-sqlite, actif)

### AUD-PRF-25 — Les références inter-projets d'un portfolio sont chargées en entier puis paginées en mémoire, et chaque ajout relit toute la table du portfolio

**Sévérité** Moyenne · **Axes** Performance · **Effort** M · **Sprint 6 (Store SQLite : schéma et portfolio)** · **Statut** Fermé avec réserve

**Preuve** — morpheus-application/src/main/java/com/morpheus/application/portfolio/PortfolioQueryService.java:50 `return page(store.listReferences(portfolioId), offset, limit);`, :62 (filtre par projet en Java), :34 et :72 (vue d'ensemble, conflits) ; PortfolioRegistryService.java:120 `store.listReferences(portfolioId).stream().filter(item -> item.semanticKey().equals(...))` à chaque ajout ; QueryExecutionService.java:135-136 charge tout puis `requireSourceRowBudget(references.size(), ...)`, alors que les requirements sont lus avec `QueryBudgets.MAX_SOURCE_ROWS + 1` (:160) ; SqlitePortfolioStore.java:231 `WHERE portfolio_id = ? ORDER BY id` — EXPLAIN QUERY PLAN (SQLite 3.53.1 de Python, schéma V013) : `SEARCH ... USING INDEX idx_portfolio_reference_target (portfolio_id=?)` + `USE TEMP B-TREE FOR ORDER BY`.

**Impact** — Table append-only sans borne d'écriture : une page de 500 (MAX_PAGE_SIZE) coûte la lecture et le tri de toutes les références du portfolio ; remplir un portfolio de n références coûte O(n²) lignes lues (dédoublonnage en Java) ; une requête DSL de portée portfolio matérialise toute la table avant de refuser au-delà du budget. Même motif que AUD-PRF-05 du 09/10 (requirements), corrigé là mais pas ici. Aucun budget M19 sur le portfolio.

**Action** — Ajouter au PortfolioStore une page SQL (`LIMIT ? OFFSET ?` avec index (portfolio_id, id)), une lecture filtrée par projet (source OU cible), une recherche par clé sémantique pour le dédoublonnage (index ou contrainte UNIQUE sur la clé), et lire `MAX_SOURCE_ROWS + 1` dans la requête DSL. Parité store-memory.

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. PortfolioStore gagne referencePage, projectReferencePage, countReferences, conflictingReferences et findObservation, en SQL côté SQLite et en parité côté mémoire. Les services ne lisent plus listReferences. La requête DSL lit MAX_SOURCE_ROWS + 1. V026 ajoute l'index (portfolio_id, id). Un budget M19 du portfolio est déclaré.

*Preuve* — Lectures de production par opération (be16d585) : une page = 1 SELECT LIMIT/OFFSET (PortfolioQueryService.java:50) ; la page d'un projet = 1 contrôle d'appartenance + 1 SELECT (:59, :63) ; la vue d'ensemble = adhésions + fraîcheur + conflits + COUNT, 4 requêtes (:36-39) ; un ajout de référence = findObservation, 1 SELECT LIMIT 1 (PortfolioRegistryService.java:120) au lieu de la table entière ; DSL = referencePage(…, 0, MAX_SOURCE_ROWS + 1) (QueryExecutionService.java:135-137). `grep listReferences( src/main` : aucun appel de production (port, implémentations, `outgoing`/`incoming` du store mémoire). EXPLAIN QUERY PLAN rejoué (SQLite 3.53.1, V001–V028) : page `SEARCH USING INDEX idx_portfolio_reference_order (portfolio_id=?)` sans TEMP B-TREE ; COUNT `USING COVERING INDEX idx_portfolio_reference_order` ; findObservation `idx_portfolio_reference_source (4 colonnes)` ; page de projet : UNION des deux index puis tri limité aux références du projet.

*Test* — SqliteQueryPlanGuardTest (entrées portfolio-references.page/.count/.page-of-a-project/.conflicting/.find-observation) ; PortfolioReferenceReadParityTest (m23, parité mémoire/SQLite) ; M19PortfolioPerformanceGate (lane nocturne validate-m19, hors clean verify)

*Réserve* — (1) La pagination par OFFSET parcourt encore les `offset` premières entrées de l'index : une page profonde coûte O(offset). (2) La vue d'ensemble et les conflits regroupent toutes les références du portfolio à chaque appel (GROUP BY sur idx_portfolio_reference_source, deux LIST SUBQUERY au plan). (3) PortfolioStore.listReferences reste au port et dans les deux stores sans appelant de production (Javadoc « No production path reads it ») ; seuls des tests et le gate M19 l'utilisent. (4) Le budget M19 ne tourne qu'en lane nocturne.

### AUD-DEP-30 — Reactor est tenu sur reactor-core 3.7.19, version touchée par CVE-2026-47863 et CVE-2026-47857 (opérateurs non appelés par MORPHEUS), sur une ligne 3.7 qui ne reçoit plus de correctif open source

**Sévérité** Moyenne · **Axes** Dépendances, Sécurité · **Effort** M · **Sprint 4 (Chaîne d'approvisionnement)** · **Statut** Fermé avec réserve

**Preuve** — pom.xml:53 `<reactor-bom.version>2024.0.18</reactor-bom.version>` ; pom.xml:109 commentaire « MCP SDK 2.1.0 is built on the Reactor 2024.0.x/3.7.x line ». reactor-bom-2024.0.18.pom (repo1.maven.org) déclare reactor-core 3.7.19. Avis Spring CVE-2026-47863 (spring.io/security/cve-2026-47863, publié le 20/08/2026, Flux.bufferTimeout + fairBackpressure, DoS) : affecte 3.5.7 à 3.7.19, corrigé en 3.8.7 (OSS) et en 3.7.20 « Enterprise Support only ». OSV CVE-2026-47857 (Flux.windowTimeout + fairBackpressure, CVSS 5.9) : affecte 3.5.0 à 3.7.19. `grep -rn 'bufferTimeout\|windowTimeout\|fairBackpressure' --include=*.java .` : aucun résultat dans le code MORPHEUS. reactor-bom 2025.0.8 porte reactor-core 3.8.8.

**Impact** — Les deux CVE ont une note sous failBuildOnCVSS=7.0 (pom.xml:289) : le gate D2 reste vert sans que personne ait décidé de les accepter. Aucun opérateur visé n'est appelé par MORPHEUS, mais le SDK MCP n'a pas été vérifié. Surtout, la ligne 3.7 que le POM impose ne reçoit plus de correctif open source : la prochaine CVE de reactor-core n'aura pas de correctif atteignable sans changer de ligne, et dependabot.yml:12-14 refuse justement les changements de ligne.

**Action** — Vérifier si le SDK MCP 2.1.0 appelle bufferTimeout/windowTimeout avec fairBackpressure (lecture des sources du SDK). Puis soit qualifier mcp 2.1.0 sur reactor-bom 2025.0.x (reactor-core ≥ 3.8.7), en changeant pom.xml:109, la ligne de DependencyLineCurrencyTest et l'entrée ignore de dependabot dans le même lot, soit consigner une acceptation datée de ces deux CVE (RT du registre des risques) en attendant une version GA du SDK sur une ligne Reactor maintenue.

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. Reactor passe de la ligne 2024.0 à la ligne maintenue 2025.0 (pom.xml:53 reactor-bom.version 2025.0.9, reactive-streams 1.0.4 géré à part, pom.xml:121-127) ; le commentaire de l'import (pom.xml:111-113) et ARCH-0062 (Négatives, l.78-80) disent que le SDK construit sur 3.7 est qualifié sur 2025.0.x/3.8.x par les tests réels du transport ; la lecture des sources de mcp-core/mcp-json-jackson3 2.1.0 (aucun bufferTimeout/windowTimeout/fairBackpressure) est consignée dans le design du changement archivé.

*Preuve* — pom.xml:53 `<reactor-bom.version>2025.0.9</reactor-bom.version>` ; DependencyLineCurrencyTest.java MAINTAINED_REACTOR_LINE="2025.0". Avis rejoués le 19/12 : spring.io/security/cve-2026-47857 et -47863 (20/08/2026) affectent 3.8.0–3.8.6 et ≤3.7.19, correctif OSS 3.8.7 ; une recherche web d'avis reactor-core postérieurs au 17/11 ne remonte que ces deux CVE. L'audit établissait que 2025.0.8 porte reactor-core 3.8.8 : 2025.0.9 est donc hors des plages. Je n'ai pas pu relire le POM de reactor-bom 2025.0.9 (accès à Maven Central refusé par le proxy), d'où une version de reactor-core déduite et non lue. `grep -rn 'bufferTimeout\|windowTimeout\|fairBackpressure' --include=*.java` sur be16d585 : aucun résultat.

*Test* — DependencyLineCurrencyTest#theLineThePomHoldsStillReceivesOpenSourceFixes, #reactorIsOnAPatchedReleaseOfTheLineThePomHolds, #theUpdateBotProposesThePatchesOfTheHeldLineAndNothingElse (@CoherenceCheck, actifs)

*Réserve* — (1) « Ligne maintenue » est une constante déclarée à la main (MAINTAINED_REACTOR_LINE) : aucun test ne sait quand 2025.0 cessera de recevoir des correctifs open source. (2) Le SDK 2.1.0, compilé contre reactor-core 3.7, tourne sur 3.8.x : la qualification repose sur les tests réels du transport (morpheus-mcp-transport, actifs, sans @Disabled), mais aucune preuve conservée ne dit quelle exécution l'a établie. (3) La version de reactor-core apportée par 2025.0.9 n'a pas été lue directement.

**Débloque** — AUD-DEP-31

### AUD-DEP-31 — Aucun gate ne relie la version du SDK MCP à la ligne Reactor importée : un bump vers mcp 2.2.0 (bâti sur reactor-core 3.9.0-RC1) tournerait sans alerte sur reactor-core 3.7.19

**Sévérité** Moyenne · **Axes** Dépendances, Tests · **Effort** S · **Sprint 4 (Chaîne d'approvisionnement)** · **Statut** Fermé avec réserve

**Preuve** — pom.xml:52 `<mcp-sdk.version>2.1.0</mcp-sdk.version>`, pom.xml:110-116 import de reactor-bom ; mcp-bom maven-metadata.xml : <release>2.2.0</release>, lastUpdated 20261113 ; mcp-core-2.2.0.pom dépend de reactor-core 3.9.0-RC1, mcp-core-2.1.0.pom de reactor-core 3.7.0. DependencyLineCurrencyTest.java:41-43 n'asserte que `2024.0` sur reactor-bom.version, jamais mcp-sdk.version. pom.xml:205 `<dependencyConvergence/>` ne voit pas un écart résolu par un BOM importé. .github/dependabot.yml:3-15 : l'écosystème maven proposera mcp-bom 2.2.0 seul (aucun groupe).

**Impact** — La PR Dependabot mcp-bom 2.2.0 passera la convergence et l'Enforcer avec un SDK compilé contre Reactor 3.9 exécuté sur 3.7.19 ; seule une erreur à l'exécution dans un chemin couvert par les tests le révélerait. Le commentaire pom.xml:109 deviendrait faux sans qu'aucun test ne casse.

**Action** — Étendre DependencyLineCurrencyTest : lire mcp-sdk.version et exiger qu'il figure dans une table (version du SDK → ligne Reactor attendue), ou grouper mcp-bom et reactor-bom dans dependabot.yml et refuser un mcp-sdk.version non déclaré dans la table. Ne pas monter vers 2.2.0 tant que son reactor-core est une pré-version (3.9.0-RC1).

**Vérification du 23/12** (`b2f32d14`) — **Fermé avec réserve**. PR #694 : SDK MCP 2.2.1 qualifié sur Reactor 2025.0, entrée de la table du gate mise à jour dans le même lot.

*Preuve* — pom.xml:53 reactor-bom.version 2025.0.10 (PR #700), toujours sur la ligne 2025.0 qualifiée pour le SDK MCP 2.2.1 (DependencyLineCurrencyTest.QUALIFIED_REACTOR_LINE_BY_MCP_SDK).

*Test* — DependencyLineCurrencyTest#theMcpSdkVersionIsQualifiedOnTheReactorLineThePomHolds

*Réserve* — Inchangée : pom.xml:111 dit encore « The MCP SDK is built on reactor-core 3.7.x », alors que mcp-core 2.2.1 déclare reactor-core 3.9.0. Aucun test ne lit cette phrase.

**Dépend de** — AUD-DEP-30 : Le gate qui lie le SDK MCP à la ligne Reactor encode la ligne choisie : la décision sur Reactor doit être prise avant.

### AUD-DEP-42 — Jackson 3.3.0 est visé par trois avis publiés le 15/12/2026 (CVE-2026-142546, CVE-2026-142547, CVE-2026-150521) corrigés en 3.3.1, et quatre outils du build ont une GA plus récente

**Sévérité** Moyenne · **Axes** Dépendances, Sécurité · **Effort** S · **Sprint 11 (Reliquats de décembre)** · **Statut** Fermé

**Preuve** — pom.xml (be16d585) : jackson.version 3.3.0, sqlite-jdbc.version 3.54.1.0, dependency-check.maven.plugin.version 13.0.0, maven.surefire.plugin.version 3.6.1 ; .mvn/wrapper/maven-wrapper.properties:3 Maven 3.10.1. Publiés depuis l'audit : tools.jackson jackson-bom 3.3.1 (13/12/2026), corrige CVE-2026-142546 (jackson-databind 3.0.0–3.3.0, DoS polymorphe As.PROPERTY, CVSS v3 5.9 / v4 8.2) et CVE-2026-142547 / GHSA-qfgh-52x5-cx93 (jackson-core 3.0.0–3.3.0, collisions de hachage sur noms longs en entrée octets, CVSS 5.3) ; sqlite-jdbc 3.55.0.0 (09/12) ; dependency-check-maven 13.1.0 (13/12) ; maven-surefire-plugin 3.7.0 (10/12) ; Maven 3.10.3 (07/12). MORPHEUS analyse des octets non fiables par Jackson : MorpheusHttpRequestDecoder.java:86 (`mapper.readValue(body, type)`, corps ≤ 64 Kio) ; aucun @JsonTypeInfo dans les sources principales (CVE-2026-142546 n'est atteignable que par les types polymorphes du SDK MCP). Troisième avis, relevé à la consolidation : CVE-2026-150521, contournement du validateur de types polymorphes de tools.jackson.core:jackson-databind >=3.2.0 <3.3.1, corrigé en 3.3.1 (HeroDevs, 15/12/2026). Notes de version 3.3.1 : github.com/FasterXML/jackson/wiki/Jackson-Release-3.3.1.

**Impact** — Exposition DoS bornée (64 Kio par requête HTTP, pairs MCP de confiance) mais réelle pour GHSA-qfgh ; le scan OWASP quotidien peut se mettre à échouer selon la version CVSS retenue (seuil 7.0, v4 = 8.2) ; la règle de suppression CVE-2026-119586 (« through 3.54.1 ») est peut-être levable avec le pilote 3.55.0.0.

**Action** — Monter jackson.version à 3.3.1 (et l'épinglage textuel de D2RepositoryHardeningArchitectureTest#dependencyAndQualityBaselineIsPinned dans le même lot, avec justification de PR) ; évaluer sqlite-jdbc 3.55.0.0 (épinglage D2, notes des suppressions, retrait éventuel de la règle CVE-2026-119586 et baisse de suppressedDetections), dependency-check 13.1.0 (vérifier dependency-check.data.version avant), surefire 3.7.0 et Maven 3.10.3 (distributionSha256Sum). Lancer le scan d2-security après le bump.

**Vérification du 23/12** (`b2f32d14`) — **Fermé**. PR #700 : Jackson 3.3.1, dependency-check 13.1.0, Reactor 2025.0.10.

*Preuve* — PR #700 (46218a20) : pom.xml:56 jackson.version 3.3.1, pom.xml:67 dependency-check.maven.plugin.version 13.1.0 ; les copies que les gates comparent au POM (pages vivantes, validateurs D2, security.yml, littéraux des tests d'architecture) suivent. Avec la PR #694 (sqlite-jdbc, Surefire, Maven), les cinq versions du constat sont intégrées.

## Faible (31)

### AUD-ARC-27 — L'outil MCP de découverte des plugins est mort en production et porte seul l'arête POM morpheus-mcp -> morpheus-provider-sdk

**Sévérité** Faible · **Axes** Architecture, Qualité · **Effort** S · **Sprint 7 (Plugins et carte : la décision écrite d'abord)** · **Statut** Fermé

**Preuve** — morpheus-mcp/src/main/java/com/morpheus/mcp/server/MorpheusMcpServer.java:164 « tools.addAll(new MorpheusProviderPluginMcpTools().specifications()) » ; MorpheusProviderPluginMcpTools.java:30-31 le constructeur sans argument fixe Optional.empty() et :40-41 rend List.of() ; le constructeur MorpheusProviderPluginMcpTools(Path) (:34) n'est appelé que par morpheus-mcp/src/test (MorpheusProviderPluginMcpToolsTest:23, MorpheusProviderPluginMcpExposureTest:27) ; contracts/public-surfaces.tsv:7 colonne mcp = EXPLICITLY_NOT_EXPOSED ; les 2 seuls imports com.morpheus.sdk de morpheus-mcp sont dans ce fichier (:4-5) ; ProviderPluginPlatformContractTest.java:67-69 épingle le texte « this.pluginDirectory = Optional.empty() » et « ProviderPluginViews.remoteDiscovery ».

**Impact** — Un champ, trois méthodes et un constructeur public n'ont aucun chemin de production : c'est un interrupteur dormant (« any explicitly configured future MCP discovery ») que .claude/rules/code-style.md refuse, et il oblige morpheus-mcp à compiler contre l'hôte de plugins. UnreferencedPublicMethodArchitectureTest ne le voit pas : il ne juge pas les constructeurs et compte les appels des tests.

**Action** — Supprimer MorpheusProviderPluginMcpTools, son ajout dans MorpheusMcpServer, l'arête POM vers le SDK et les deux tests du constructeur ; remplacer les assertions textuelles M22 par l'absence d'outil discover_provider_plugins servi (justifier la modification de gouvernance dans la PR).

**Vérification du 19/12** (`be16d585`) — **Fermé**. MorpheusProviderPluginMcpTools, son ajout dans MorpheusMcpServer, ses deux tests et la dépendance morpheus-provider-sdk de morpheus-mcp/pom.xml supprimés ; assertions textuelles M22 remplacées par un contrôle d'absence ; note du manifeste réécrite.

*Preuve* — grep -rn 'MorpheusProviderPluginMcpTools\|discover_provider_plugins' hors openspec/docs : seulement les deux tests d'absence ; morpheus-mcp/pom.xml:19-43 sans morpheus-provider-sdk ; grep com.morpheus.sdk dans morpheus-mcp/src/main : 0 ; contracts/public-surfaces.tsv:7 « the MCP module declares no provider-plugin tool ».

*Test* — McpDeclaresNoProviderPluginToolTest#noMainSourceOfTheMcpModuleDeclaresAProviderPluginTool (+ garde de scan non vide et violation plantée derrière un constructeur non câblé) ; MorpheusMcpServesNoProviderPluginToolTest#theModuleDoesNotCarryTheProviderPluginHost

*Écart avec le suivi* — Le suivi dit « partiel (changement actif) » : la seule case ouverte du changement actif (3.3) porte sur SEC-0129, c'est-à-dire AUD-ARC-26 ; pour ce constat-ci tout est fait.

**Débloque** — AUD-ARC-29

### AUD-ARC-28 — Les deux paquets de morpheus-store-sqlite forment un cycle adapter <-> runtime qu'aucune règle anti-cycle ne couvre

**Sévérité** Faible · **Axes** Architecture · **Effort** S · **Sprint 6 (Store SQLite : schéma et portfolio)** · **Statut** Fermé avec réserve

**Preuve** — morpheus-store-sqlite/.../runtime/SqliteOperationRuntime.java:23-34 (12 imports com.morpheus.store.sqlite.adapter) et runtime/SqliteServerMaintenance.java:6 ; 12 fichiers de adapter importent runtime (grep -rln). Seules règles beFreeOfCycles : ApplicationPackageCyclesArchitectureTest:81,93, ApiPackageCyclesArchitectureTest:70, CliAndMcpPackageCyclesArchitectureTest:59, AdapterCompositionRootArchitectureTest:92 (domaine). .claude/rules/architecture.md : runtime « porte la connexion, la portée, le bail, le schéma et les transactions ».

**Impact** — Le paquet runtime porte aussi la fabrique des stores et la maintenance, qui dépendent des adaptateurs : le découpage d'ADR-0158 n'est pas un ordre, et une nouvelle classe du runtime peut dépendre de n'importe quel store sans que rien ne le refuse.

**Action** — Nommer SqliteOperationRuntime et SqliteServerMaintenance comme seules arêtes runtime -> adapter dans une règle de cycle du module (compteur de dette d'ADR-0158, clé dans config/debt-counter-ratchets.properties). Sortir ces deux classes dans un troisième paquet exige un ADR consolidé qui remplace ADR-0158 (décision 1 : « toute autre classe du store dans runtime ») et met à jour RUNTIME_ENTRY_POINTS, que les transports nomment.

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. SqliteStorePackagesArchitectureTest porte RUNTIME_TO_ADAPTER_EDGES, une liste exacte : SqliteOperationRuntime → 12 stores, SqliteServerMaintenance → SqliteSpecificationKnowledgeStore. Elle est tenue par une règle sur le bytecode, une comparaison exacte dans les deux sens avec les arêtes mesurées, un doublon textuel hors commentaires et un test de la règle elle-même. C'est un compteur de dette, déclaré sous ARCH-0158 dans ProductionClassListsArchitectureTest, avec la clé =13 dans config/debt-counter-ratchets.properties. ARCH-0177, ADR consolidé, est rédigé au statut Proposée.

*Preuve* — Arêtes mesurées sur be16d585 : `grep -l store.sqlite.adapter runtime/*.java` → seuls SqliteOperationRuntime.java (12 classes d'adapter) et SqliteServerMaintenance.java (1), soit 13 = config/debt-counter-ratchets.properties `SqliteStorePackagesArchitectureTest.RUNTIME_TO_ADAPTER_EDGES=13`. Méthodes : #theRuntimeDependsOnItsAdapterOnlyThroughTheListedEdges, #theRuleRefusesAnEdgeOfTheRuntimeToTheAdapterThatTheListDoesNotName, #theListedEdgesOfTheRuntimeToTheAdapterAreExactlyTheMeasuredOnes, #noSourceOfTheRuntimeNamesAClassOfTheAdapterBesideTheListedEdges, #theTextScanOfTheRuntimeReadsNamesOutsideCommentsAndRefusesAWholePackage. ProductionClassListsArchitectureTest.java:160 `debtCounterUnder("ARCH-0158")` ; ARCH-0158:101-106 nomme la liste par TestClass.CHAMP. ARCH-0177 en tête : `Statut : **Proposée**`, `Remplace : ADR-0158` ; index README.md:149 Proposée. Le changement openspec/changes/bound-the-runtime-to-adapter-edges-of-the-sqlite-store/ reste actif, avec quatre tâches ouvertes : 1.2 (acceptation d'ARCH-0177), 2.3 (passage des trois listes sous ARCH-0177), 2.4 (archivage d'ARCH-0158) et 4.3 (verify complet du réacteur).

*Test* — SqliteStorePackagesArchitectureTest#theRuntimeDependsOnItsAdapterOnlyThroughTheListedEdges, #theListedEdgesOfTheRuntimeToTheAdapterAreExactlyTheMeasuredOnes, #noSourceOfTheRuntimeNamesAClassOfTheAdapterBesideTheListedEdges ; ProductionClassListsArchitectureTest#everyDebtCounterHoldsExactlyTheSizeItsRatchetAllows

*Réserve* — Le cycle adapter↔runtime est borné, pas résorbé : la liste ne fait que rétrécir mais compte 13 arêtes. La gouvernance est transitoire : ARCH-0177 attend l'acceptation du mainteneur (tâche 1.2). En attendant, ARCH-0158, accepté, porte un paragraphe qui renvoie à un remplaçant non accepté (« tant que ADR-0177… n'est pas accepté »). Les tâches 2.3 et 2.4 (listes sous ARCH-0177, archivage d'ARCH-0158) en dépendent, et le verify d'ensemble (4.3) n'est pas fait.

*Écart avec le suivi* — Le suivi déclare « partiel (changement actif) ». L'action du constat (nommer les deux classes comme seules arêtes runtime→adapter dans une règle de cycle du module, compteur de dette d'ADR-0158, clé dans config/debt-counter-ratchets.properties) est entièrement faite et tenue par des tests actifs. Ce qui reste ouvert est la consolidation documentaire d'ARCH-0158 en ARCH-0177, que l'action ne demandait pas : c'est une réserve, pas un constat partiel.

### AUD-ARC-29 — Le serveur MCP est le seul transport dont aucune règle n'interdit d'atteindre une intégration MINOS/NEXUS ou l'hôte de plugins

**Sévérité** Faible · **Axes** Architecture · **Effort** S · **Sprint 7 (Plugins et carte : la décision écrite d'abord)** · **Statut** Fermé

**Preuve** — LayerDependencyTest.java:52-62 interdit à com.morpheus.api.. « com.morpheus.integration.. » ; aucun équivalent pour com.morpheus.mcp.. : AdapterSiblingArchitectureTest.java:100-101 MCP_IGNORES_HTTP_AND_CLI n'interdit que API et CLI ; AdapterCompositionRootArchitectureTest.java:41 CONCRETE_ADAPTERS = {"com.morpheus.store..", "com.morpheus.provider.."} (ni com.morpheus.integration.. ni com.morpheus.sdk..). grep -rn '"com.morpheus.mcp.."' dans morpheus-architecture-tests : aucun autre sujet.

**Impact** — Aujourd'hui seul le POM de morpheus-mcp empêche un outil MCP d'appeler MinosIntegrationRuntime ou NexusIntegrationRuntime en direct (adaptateurs frères) ; la javadoc d'AdapterSiblingArchitectureTest annonce précisément de refuser ce genre d'arête ajoutée à un POM. Même trou pour api/mcp -> com.morpheus.sdk.. (hôte qui lance des processus) hors racines nommées.

**Action** — Étendre MCP_IGNORES_HTTP_AND_CLI à INTEGRATIONS (et prouver la règle par une violation plantée) ; décider par écrit si l'hôte de plugins est un adaptateur concret au sens d'ADR-0162 et, si oui, l'ajouter à CONCRETE_ADAPTERS avec MorpheusProviderPluginApiService comme racine nommée.

**Vérification du 19/12** (`be16d585`) — **Fermé**. AdapterSiblingArchitectureTest : la règle du MCP interdit API, CLI, INTEGRATIONS et SDK (MCP_IGNORES_THE_OTHER_ADAPTERS_THE_INTEGRATIONS_AND_THE_SDK) avec jumeau textuel ; décision écrite (D3, option B) : l'hôte n'entre pas dans CONCRETE_ADAPTERS, l'accès de morpheus-api au SDK est borné par la table exacte API_CLASSES_REACHING_THE_SDK (MorpheusProviderPluginApiService seule).

*Preuve* — morpheus-architecture-tests/.../AdapterSiblingArchitectureTest.java:125-126 cibles List.of(API, CLI, INTEGRATIONS, SDK) ; :91-93 table API_CLASSES_REACHING_THE_SDK ; :43-50 Javadoc qui trace les violations plantées ; design D1-D3 de openspec/changes/archive/2026-12-18-forbid-the-mcp-server-from-reaching-an-integration-or-the-plugin-host/.

*Test* — AdapterSiblingArchitectureTest#mcpAdapterDoesNotDependOnTheHttpAdapterTheCliTheIntegrationsOrTheProviderSdk, #noMcpSourceNamesAnIntegrationOrSdkPackage (scan non vide asserté), règles API -> SDK exactes dans les deux sens

*Écart avec le suivi* — Suivi « partiel » : rien ne reste pour ce constat ; le changement actif cité ne porte plus que SEC-0129.

**Dépend de** — AUD-ARC-27 : Interdire com.morpheus.sdk.. depuis le serveur MCP casse le build tant que l'outil mort porte l'arête mcp -> sdk.

### AUD-ARC-30 — Le SDK publié aux auteurs de plugins mêle le SPI (3 types utilisés par un plugin) et l'hôte (6 types utilisés par les transports) dans un seul paquet public

**Sévérité** Faible · **Axes** Architecture · **Effort** M · **Sprint 7 (Plugins et carte : la décision écrite d'abord)** · **Statut** Fermé avec réserve

**Preuve** — morpheus-provider-reference et -testkit n'importent que MorpheusProviderPlugin, ProviderPluginMetadata, ProviderSdk ; api/mcp/cli importent ProviderPluginService, ProviderPluginDiscovery, ProviderPluginDiscoveryResult, ProviderPluginCandidate, ProviderPluginProbeOutcome, ProviderPluginViews (grep ^import com.morpheus.sdk) ; 13 types publics de premier rang dans com.morpheus.sdk.provider, dont ProviderPluginViews.java:33 (projections locale/remote-safe des transports, 336 lignes) ; morpheus-provider-sdk/pom.xml:15 « Public provider plugin SDK, metadata, discovery and explicit activation platform » ; UnreferencedPublicMethodArchitectureTest NOT_JUDGED exclut tout morpheus-provider-sdk « an API offered to plugins ».

**Impact** — La liste blanche de divulgation remote (ProviderPluginViews) et le moteur de probe font partie de l'artefact que SEC-0129 déclare « surface publique à maintenir de façon compatible » ; tout code hôte du SDK échappe au contrôle de code mort, et un plugin compile contre l'API de l'hôte.

**Action** — Séparer le SPI (com.morpheus.sdk.provider : plugin, métadonnées, version d'API) d'un paquet hôte non publié (ou module morpheus-provider-host) qui porte découverte, probe, service et vues ; restreindre NOT_JUDGED au seul SPI.

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. Dix-sept types hôtes déplacés dans com.morpheus.sdk.provider.host (même module) ; le SPI réduit à MorpheusProviderPlugin, ProviderPluginMetadata, ProviderSdk, tenu par ProviderPluginSpiArchitectureTest ; règle « un plugin n'atteint pas l'hôte » ; UnreferencedPublicMethodArchitectureTest juge désormais le paquet host.

*Preuve* — ls morpheus-provider-sdk/src/main/java/com/morpheus/sdk/provider : 3 types + host/ (17) ; imports de morpheus-provider-reference et -testkit : seulement les 3 types du SPI ; UnreferencedPublicMethodArchitectureTest.java:69-71 et :327-332 isJudged (host jugé).

*Test* — ProviderPluginSpiArchitectureTest#theSpiDeclaresExactlyTheTypesAPluginImplementsOrReads ; UnreferencedPublicMethodArchitectureTest (isJudged)

*Réserve* — Option A retenue : l'artefact publié morpheus-provider-sdk porte toujours l'hôte (morpheus-provider-sdk/pom.xml:15 inchangée : « Public provider plugin SDK, metadata, discovery and explicit activation platform ») ; la décision vit dans SEC-0173, encore Proposée ; et la nouvelle porte des types exempte tout le module SDK, hôte compris (voir nouveau constat).

**Dépend de** — AUD-ARC-26 : Séparer SPI et hôte dans le SDK suppose que la décision d'architecture dise d'abord qui dépend de quoi : l'ADR doit être réécrit avant l'implémentation.

### AUD-ARC-31 — L'aide de la CLI est répartie entre MorpheusCli et 113 appels println de MorpheusMain, hors des classes de capacité

**Sévérité** Faible · **Axes** Architecture, Qualité · **Effort** S · **Sprint 9 (Le socle des transports)** · **Statut** Fermé

**Preuve** — morpheus-cli/src/main/java/com/morpheus/cli/MorpheusMain.java:229-343 « if (exitCode == SUCCESS && isHelpRequest(args)) { out.println(); ... } » (113 println) ajouté après MorpheusCli.printHelp (MorpheusCli.java:67) ; .claude/rules/architecture.md (ADR-0149) : « MorpheusCli ne sert que l'aide » et MorpheusMain « distribue ».

**Impact** — Ajouter une commande impose d'éditer le dispatcher pour son texte d'aide, loin de sa classe de capacité ; deux classes possèdent l'aide, et 23 % des 491 lignes du point d'entrée du processus sont du texte.

**Action** — Déplacer le bloc dans MorpheusCli (ou faire déclarer son usage à chaque classe de capacité, assemblé par MorpheusCli) ; CliCommandPathsTest garde la couverture de l'aide.

**Vérification du 19/12** (`be16d585`) — **Fermé**. Toute l'aide générale est écrite par MorpheusCli (branche help) ; MorpheusMain n'écrit plus rien sur la sortie standard.

*Preuve* — grep println morpheus-cli/.../MorpheusMain.java : 2 lignes, toutes deux err.println d'annonce d'écoute (:277, :300), aucune aide ; MorpheusCli.java:173 case help et texte d'aide en bloc (:197).

*Test* — DispatchersHoldNoUseCaseArchitectureTest#theLauncherWritesNothingOnTheStandardOutput (violation plantée tracée en Javadoc :128-129) ; CliCommandPathsTest ; MorpheusMainTest ; CliCommandTranscriptTest

*Écart avec le suivi* — Suivi « partiel » : le changement de l'aide est archivé ; le changement actif cité est celui d'AUD-QUA-35.

**Débloque** — AUD-QUA-35

### AUD-ARC-34 — La porte des types publics sans appelant exempte tout le module SDK, hôte de plugins compris, que l'ADR qui le sépare déclare « jugé comme tout code du produit »

**Sévérité** Faible · **Axes** Architecture, Tests · **Effort** S · **Sprint 11 (Reliquats de décembre)** · **Statut** Ouvert

**Preuve** — morpheus-architecture-tests/src/test/java/com/morpheus/architecture/UnreferencedPublicTypeArchitectureTest.java:63 NOT_JUDGED contient "morpheus-provider-sdk" (« published to plugin authors ») et :289-290 isJudgedModule ne regarde que le module ; à comparer avec UnreferencedPublicMethodArchitectureTest.java:69-71 et :327-332, qui ne dispensent du SDK que ce qui n'est pas sous host/, et avec docs/architecture/adr/SEC-0173-plugin-provider-code-de-confiance-launcher-porte-le-sdk.md:81 « L'hôte est donc un paquet à part, jugé comme tout code du produit ».

**Impact** — Un type public de com.morpheus.sdk.provider.host que plus aucun transport n'appelle (le cas d'AUD-ARC-27, transposé à l'hôte) passe la porte des types introduite par le sprint 8 : la dispense par module que AUD-ARC-30 a retirée de la porte des méthodes a été recréée dans la porte voisine. Aucun type hôte n'est mort aujourd'hui (recompte : 0).

**Action** — Aligner isJudgedModule sur isJudged de la porte des méthodes (ne dispenser du SDK que le paquet du SPI) et ajouter le cas de forme « type hôte sans appelant refusé, type SPI sans appelant admis » ; justifier la modification de test d'architecture dans la PR.

**Vérification du 23/12** (`b2f32d14`) — **Ouvert**.

*Preuve* — UnreferencedPublicTypeArchitectureTest.java:62-63 exempte toujours tout morpheus-provider-sdk (NOT_JUDGED), :289-290 inchangé.

### AUD-TRV-09 — Le code de production du probe lit la propriété de test surefire.test.class.path avant java.class.path

**Sévérité** Faible · **Axes** Architecture, Qualité, Sécurité · **Effort** S · **Sprint 7 (Plugins et carte : la décision écrite d'abord)** · **Statut** Fermé

*Fusion de deux constats vus par deux axes.*

**Preuve** — morpheus-provider-sdk/src/main/java/com/morpheus/sdk/provider/ProviderPluginProbeProcess.java:253-256 « String classPath = System.getProperty("surefire.test.class.path"); if (classPath == null || classPath.isBlank()) { classPath = System.getProperty("java.class.path"); } » ; c'est la seule occurrence hors src/test (grep -rn sur le dépôt : 9 autres, toutes dans des tests).

**Impact** — Le classpath de la JVM enfant qui exécute du code tiers dépend d'une propriété de l'outillage de test : en production, une valeur posée par l'opérateur (options JVM) change silencieusement le code chargé par le worker. Le produit connaît son harnais de test. Côté sécurité : Un réglage de test conditionne le code exécuté par le seul chemin qui lance du code tiers : quiconque ajoute -Dsurefire.test.class.path au lanceur (variable JAVA_TOOL_OPTIONS d'un service mal configuré) choisit les classes chargées par le worker. Exploitation déjà équivalente à contrôler la JVM, d'où Faible ; c'est surtout un shim interdit par rules/code-style.md.

**Action** — Construire le classpath du worker depuis java.class.path seul (ou depuis l'emplacement du JAR de ProviderPluginProbeWorker), et passer le classpath de test par l'injection déjà prévue pour les tests.

**Vérification du 19/12** (`be16d585`) — **Fermé**. ProviderPluginProbeProcess (déplacé sous host/) prend le classpath du worker de java.class.path seul ; les tests injectent le leur par un Supplier<String> du constructeur package-private.

*Preuve* — morpheus-provider-sdk/.../host/ProviderPluginProbeProcess.java:66 « () -> System.getProperty("java.class.path") », :260-263 refus nommé d'un classpath vide ; grep -rn surefire.test.class.path hors src/test : 0 occurrence (25 occurrences, toutes en test).

*Test* — MainSourcesReadNoTestHarnessPropertyArchitectureTest#noMainSourceReadsASurefireProperty ; ProviderPluginProbeCommandTest#theChildClasspathIsTheHostClasspathWhateverTheTestHarnessSets

### AUD-QUA-34 — Le refus de budget et le refus de source illisible sont recopiés entre les lecteurs synthetic et Markdown, et les trois lecteurs OpenSpec recopient provenance, preuve et analyse des étapes de scénario

**Sévérité** Faible · **Axes** Qualité · **Effort** M · **Sprint 8 (Code mort et lecteurs OpenSpec)** · **Statut** Fermé

**Preuve** — budgetRefusal identique hors libellé : morpheus-provider-synthetic/src/main/java/com/morpheus/provider/synthetic/SyntheticSpecificationContentReader.java:139-161 et morpheus-provider-markdown/src/main/java/com/morpheus/provider/markdown/StructuredMarkdownSpecificationContentReader.java:134-156 ; les branches IOException voisines divergent déjà (clé `provider` absente des détails côté synthetic l. 123-124, raison de catégorie différente). OpenSpec : `provenance`/`evidence` dans OpenSpecCurrentSpecificationReader.java:402-432, OpenSpecRequirementDeltaReader.java:461-491, OpenSpecChangeMetadataReader.java:414-446 ; boucle GIVEN/AND/WHEN/THEN de normalizeScenario OpenSpecCurrentSpecificationReader.java:346-369 et OpenSpecRequirementDeltaReader.java:363-386 (33 lignes de diff sur 77, toutes de nommage).

**Impact** — Les écarts de AUD-QUA-29 (clôtures de code) sont nés de cette recopie : une correction faite dans un lecteur ne descend pas dans son jumeau. Les diagnostics d'un même refus diffèrent d'un provider à l'autre.

**Action** — Une classe package-private OpenSpecScenarioSteps / OpenSpecEvidence dans le module OpenSpec ; un utilitaire de refus de lecture complète dans application.read (à côté de ProviderIngestionBudget) partagé par synthetic et Markdown.

**Vérification du 19/12** (`be16d585`) — **Fermé**. WholeReadRefusal (application.read) porte les refus de budget et de source illisible pour synthetic et Markdown ; OpenSpecEvidence et OpenSpecScenarioSteps (package-private) partagés par les trois lecteurs OpenSpec.

*Preuve* — SyntheticSpecificationContentReader.java:120-122 et StructuredMarkdownSpecificationContentReader.java:110-112 appellent WholeReadRefusal.budgetExceeded/unreadableSource ; plus aucune méthode privée provenance/evidence dans morpheus-provider-openspec (seules OpenSpecEvidence.java:20,34) ; OpenSpecCurrentSpecificationReader.java:336 et OpenSpecRequirementDeltaReader.java:357 appellent OpenSpecScenarioSteps.read.

*Test* — WholeReadRefusalTest ; OpenSpecEvidenceTest ; OpenSpecScenarioStepsTest ; OpenSpecEvidenceBudgetQualificationTest

**Dépend de** — AUD-QUA-29 : Factoriser l'analyse partagée des lecteurs OpenSpec suppose d'abord d'aligner leur traitement des blocs de code, sinon la factorisation fige l'écart. ; AUD-SEC-20 : QUA-09 factorise les lecteurs OpenSpec dont SEC-02 réécrit les neuf motifs (OpenSpecCurrentSpecificationReader.java:46-50, OpenSpecRequirementDeltaReader.java:45-49, OpenSpecChangeMetadataReader.java:42-44) : factoriser avant figerait des motifs quadratiques dans le code partagé. L'ordre des sprints (3 puis 8) le respecte déjà ; l'arête le rend explicite.

### AUD-QUA-35 — 51 méthodes de production dépassent 60 lignes ; MorpheusMain.run en compte 191 dont 113 println d'aide, et scanRoot 183 avec un bloc de refus recopié quatre fois

**Sévérité** Faible · **Axes** Qualité · **Effort** M · **Sprint 9 (Le socle des transports)** · **Statut** Fermé avec réserve

**Preuve** — Scan des méthodes (accolades appariées, corps de records exclus) : morpheus-cli/src/main/java/com/morpheus/cli/MorpheusMain.java:155 run (191 l., `grep -c out.println` sur 155-345 -> 113, alors que l'autre moitié de l'aide est dans MorpheusCli.printHelp) ; morpheus-application/.../sync/LocalSourceInventoryScanner.java:145 scanRoot (183 l., visiteur anonyme ; bloc WORKSPACE_BOUNDARY_ESCAPED + budget.exhaust() l. 170, 191, 223, 296) ; SyntheticSpecificationContentReader.java:163 normalize (149) ; ChangeCompletenessService.java:84 assessChange (115) ; OpenSpecRequirementDeltaReader.java:232 (104) ; MorpheusRemoteHttpServer.java:241 serve (101). AUD-QUA-16 (09/10) relevait 24 méthodes ≥ 60 lignes et un maximum de 134 avec un autre outil : comparaison indicative.

**Impact** — L'aide CLI est éclatée entre le répartiteur et MorpheusCli (une commande ajoutée doit être documentée au bon des deux endroits) ; scanRoot est sur un chemin de sécurité (frontière d'espace de travail) où un refus recopié quatre fois peut diverger.

**Action** — Déplacer le texte d'aide de MorpheusMain.run dans MorpheusCli (ou une ressource texte) ; extraire le visiteur de scanRoot en classe nommée avec une méthode `boundaryEscaped(path, failure)` ; découper normalize/assessChange par catégorie.

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. Aide sortie de MorpheusMain.run ; visiteur de scanRoot extrait en classe imbriquée SourceRootWalk avec boundaryEscaped et depthExceeded ; normalize (synthetic) et assessChange découpés.

*Preuve* — Rescan des méthodes (/home/claude/scripts/longmethods.py, accolades appariées, commentaires et chaînes retirés) : scanRoot 27 lignes, normalize 40, assessChange 43, MorpheusMain.run 69 (191 à l'audit) ; LocalSourceInventoryScanner.java:216 SourceRootWalk, :345 boundaryEscaped appelé aux 4 sites (:172, :248, :271, :289). Total des méthodes de production > 60 lignes : 39 avec cet outil (51 à l'audit, outil différent : comparaison indicative) ; maximum 134 (SqliteSqlStatements.split), puis RemoteApiLaunchOptions.parse 133, MorpheusRemoteHttpServer.serve 101.

*Test* — LocalSourceInventoryScanBoundaryRefusalTest (4 sites ; 3 méthodes @DisabledOnOs(WINDOWS), actives sous Linux en CI)

*Réserve* — Aucune règle ne borne la longueur d'une méthode ; 39 méthodes dépassent encore 60 lignes, dont MorpheusMain.run (69). La tâche 1.1 du changement actif reste ouverte pour une vérification littérale (« aucun println ») que les deux err.println d'écoute font échouer.

*Écart avec le suivi* — Suivi « partiel (changement actif) » : les trois découpages demandés par l'action sont faits ; ce qui reste ouvert est une case de vérification, pas du code.

**Dépend de** — AUD-ARC-31 : La méthode la plus longue, MorpheusMain.run, l'est surtout par l'aide en println : la déplacer d'abord vide la moitié du constat.

### AUD-QUA-36 — Les 19 services de l'adaptateur HTTP exposent 91 méthodes publiques qui rendent Object

**Sévérité** Faible · **Axes** Qualité · **Effort** M · **Sprint 9 (Le socle des transports)** · **Statut** Fermé avec réserve

**Preuve** — `grep -n "public Object " morpheus-api/src/main/java/com/morpheus/api/*ApiService.java | wc -l` -> 91 ; 26 dans MorpheusApiService.java (ex. l. 58 `public Object health()`, l. 66 `public Object listProjects()`), 12 dans MorpheusPolicyApiService.java, 11 dans MorpheusPortfolioApiService.java, 9 dans MorpheusQueryApiService.java.

**Impact** — La forme d'une réponse n'est vérifiée qu'à l'exécution (PublicPayloadConvergenceTest, et seulement pour les types partagés) ; le compilateur ne voit ni un changement de type rendu ni une façade MorpheusApiService qui délègue au mauvais service. Les types réels existent déjà (PayloadMap, records de payload).

**Action** — Typer progressivement les retours (records de réponse ou PayloadMap) en commençant par la façade MorpheusApiService ; option : une règle ArchUnit qui plafonne le nombre de méthodes publiques rendant Object dans com.morpheus.api (compteur qui ne fait que baisser).

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. Les services de morpheus-api rendent des types déclarés (records de vue, Map<String, Object> de PayloadMap) ; règle HttpServiceAnswerTypesArchitectureTest (bytecode, retour brut Object refusé).

*Preuve* — grep -n 'public Object ' morpheus-api/.../*ApiService.java | wc -l -> 0 (91 à l'audit) ; répartition des retours publics des *ApiService : 47 Map<String, Object>, 2 List<Map<String, Object>>, le reste des records nommés.

*Test* — HttpServiceAnswerTypesArchitectureTest#aPublicServiceMethodDeclaresTheTypeOfItsAnswer (violation plantée tracée)

*Réserve* — 47 méthodes rendent Map<String, Object> : la forme PayloadMap que l'action admettait, mais la forme de la réponse reste invisible au compilateur pour la moitié des services.

### AUD-QUA-37 — Les échecs de nettoyage après commit de SqliteTransactionRunner ne sont écrits que dans System.Logger, hors de l'OperationalRecorder qui compte tous les autres échecs supprimés

**Sévérité** Faible · **Axes** Qualité · **Effort** S · **Sprint 2 (Signaler avant de corriger)** · **Statut** Fermé

**Preuve** — morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/runtime/SqliteTransactionRunner.java:14 `System.getLogger(...)` ; l. 110, 119 (WARNING) et 131 (ERROR « SQLite direct connection quarantined after post-commit cleanup failure ») ; aucune famille correspondante dans morpheus-application/.../operability/SuppressedFailureFamily.java (SQLITE_LEASE_RELEASE l. 66 existe pour le bail).

**Impact** — Une connexion mise en quarantaine (toute transaction suivante refusée) n'apparaît ni sur la route metrics ni dans le journal opérationnel structuré ; elle n'est visible que sur la stderr JUL par défaut. Contraire au modèle posé par SilentCatchArchitectureTest (« Record the failure (OperationalRecorder.suppressed) »).

**Action** — Ajouter une famille SQLITE_POST_COMMIT_CLEANUP et passer le recorder de la portée (SqliteContentionMetrics.of(connection) sait déjà la retrouver) à restoreAfterSuccessfulCommit.

**Vérification du 19/12** (`be16d585`) — **Fermé**. Famille SQLITE_POST_COMMIT_CLEANUP ajoutée ; restoreAfterSuccessfulCommit compte le premier échec une fois sur le recorder de la connexion (SqliteContentionMetrics.of), quelle que soit l'issue (réessai, récupération de portée, quarantaine). Les logs System.Logger restent en complément.

*Preuve* — SuppressedFailureFamily.java:72 ; SqliteTransactionRunner.java:110.

*Test* — SqliteTransactionRunnerTest (l.226-282) : compté une fois en quarantaine, une fois quand le réessai réussit, zéro sans échec, événement porteur de la famille et du type sans message.

### AUD-QUA-38 — Le refus d'un plan d'application de delta imprime deux HashSet et choisit l'identifiant réutilisé signalé selon l'ordre de hachage

**Sévérité** Faible · **Axes** Qualité · **Effort** S · **Sprint 8 (Code mort et lecteurs OpenSpec)** · **Statut** Fermé

**Preuve** — morpheus-application/src/main/java/com/morpheus/application/delta/RequirementDeltaApplicationService.java:237-243 `Set<DomainIdentity> missing = new HashSet<>(…); … "…; missing=" + missing + ", extra=" + extra` ; l. 245-253 `Set<EntityVersionId> ids = new HashSet<>(…); ids.stream().filter(activeIds::contains).findFirst()`.

**Impact** — Deux exécutions sur la même entrée produisent des messages différents, contre « Ne jamais laisser un HashMap/HashSet déterminer un ordre observable » (.claude/rules/code-style.md). Portée réduite : la classe n'a pas d'appelant de production (AUD-QUA-27).

**Action** — Trier missing/extra (TreeSet ou sorted()) avant de les écrire, et itérer les candidats dans l'ordre du plan ; ou supprimer la classe si AUD-QUA-27 conclut à sa suppression.

**Vérification du 19/12** (`be16d585`) — **Fermé**. RequirementDeltaApplicationService supprimée avec sa cascade (décision D1 de give-every-public-type-of-the-product-a-production-caller), ce que l'action prévoyait.

*Preuve* — find -name RequirementDeltaApplicationService.java : 0 ; grep -rlw dans src/main : 0.

*Test* — UnreferencedPublicTypeArchitectureTest (empêche une réintroduction sans appelant)

*Écart avec le suivi* — Suivi « partiel » : le défaut a disparu avec la classe ; ce qui reste ouvert dans le changement actif (validateurs non rejoués, ADR proposées) ne touche pas ce constat.

**Dépend de** — AUD-QUA-27 : Le refus imprimé par HashSet vit dans une classe du lot mort ; la corriger avant de savoir si elle survit serait du travail perdu.

### AUD-QUA-39 — Deux Javadoc de production citent des identifiants de constat (MCP-2, MCP-3)

**Sévérité** Faible · **Axes** Qualité · **Effort** S · **Sprint 9 (Le socle des transports)** · **Statut** Fermé avec réserve

**Preuve** — morpheus-mcp/src/main/java/com/morpheus/mcp/PageArguments.java:17 « so the three tools of the MCP-2 finding » ; l. 39 « export finding (MCP-3), not of this one ».

**Impact** — .claude/rules/code-style.md interdit tout commentaire « référençant la tâche courante, un ticket » ; l'identifiant n'a de sens que pour qui a l'audit sous les yeux.

**Action** — Remplacer les identifiants par la propriété qu'ils désignent (outils paginés, borne d'export).

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. Javadoc de PageArguments réécrite : elle nomme les outils paginés et la borne d'export au lieu de MCP-2/MCP-3.

*Preuve* — grep -rnoE '\b(MCP|CLI|SEC|DT|RT|PRF|QUA|TRV|DEP|ARC|TST|AUD|O)-[A-Z]{0,4}-?[0-9]+\b' sur tous les src/main/java, hors identifiants d'ADR : 0 ; morpheus-mcp/.../PageArguments.java:14-33 sans identifiant de constat.

*Réserve* — Aucun test ne refuse un identifiant de constat dans une source principale : la propreté est constatée, pas tenue.

### AUD-QUA-41 — Un « ### Requirement: » écrit en exemple dans un bloc de code hors d'une section de delta rend la lecture des deltas PARTIAL

**Sévérité** Faible · **Axes** Qualité, Tests · **Effort** S · **Sprint 11 (Reliquats de décembre)** · **Statut** Ouvert

**Preuve** — morpheus-provider-openspec/src/main/java/com/morpheus/provider/openspec/OpenSpecRequirementDeltaReader.java:176-192 (en-tête reconnu, currentKind == null → skippedRequirements++ et PARTIAL_INGESTION « outside any requirement delta section ») précède :193-195 (if fences.isFenced(index) continue). OpenSpecSpecificationContentReader.java:354-372 transforme skippedRequirementDeltas > 0 en ReadCategoryStatus.PARTIAL. Rejoué sur les lecteurs compilés depuis be16d585 : delta « ## ADDED Requirements / ### Requirement: Real … / ## Notes / ```markdown / ### Requirement: Example / ``` » → skipped=1, diagnostics [UNRECOGNIZED_SECTION, PARTIAL_INGESTION « outside any requirement delta section »] ; même exemple en préambule avant la première section → skipped=1 ; le même texte dans une spécification courante → aucun diagnostic.

**Impact** — Un changement OpenSpec qui documente le format (exemple d'exigence dans une note ou un préambule) est signalé comme partiellement ingéré, avec une exigence « non normalisée » qui n'existe pas ; un opérateur ou un gate qui lit le statut PARTIAL voit une fausse alerte. Aucun delta fantôme n'est publié.

**Action** — Placer « if (fences.isFenced(index) && !isAfterUnclosedFence(fences, index)) continue; » avant le contrôle currentKind == null, et ajouter le cas (exemple clôturé sous « ## Notes » et en préambule) à OpenSpecRequirementDeltaReaderTest.

**Vérification du 23/12** (`b2f32d14`) — **Ouvert**.

*Preuve* — OpenSpecRequirementDeltaReader.java : le contrôle currentKind == null (PARTIAL_INGESTION) précède toujours le saut des lignes clôturées (fences.isFenced).

### AUD-DEP-32 — Un principal de rôle READ peut faire tourner le journal d'accès distant (5 fichiers de 4 Mio) jusqu'à en chasser les traces des écritures et des actions d'administration

**Sévérité** Faible · **Axes** Sécurité · **Effort** M · **Sprint 3 (Les Élevées : remote, frontière locale, lecture OpenSpec)** · **Statut** Fermé

**Preuve** — morpheus-api/src/main/java/com/morpheus/api/remote/RemoteAccessJournal.java:39-40 `MAX_FILE_BYTES = 4L * 1024 * 1024; KEPT_GENERATIONS = 4;` ; :88 `void completed(...)` écrit une ligne pour toute requête autorisée, lectures comprises (MorpheusRemoteHttpServer.java:336-338, dans le finally). La seule limite est de concurrence (MorpheusRemoteHttpServer.java:297-303, 429 « concurrency limit »), aucune limite de débit. RotatingOperationalLogFile.rotate() supprime la génération la plus ancienne. ADR SEC-0113 (docs/architecture/adr/SEC-0113-…md:30-31) écarte la journalisation des 401 parce qu'« un journal qu'un appelant non authentifié peut remplir est un journal qu'il peut faire tourner jusqu'à en chasser ce qui compte », sans traiter le même risque pour un principal authentifié de rôle READ.

**Impact** — Après l'usage abusif d'un jeton WRITE ou ADMIN, n'importe quel détenteur d'un jeton READ (le moins privilégié, ou le même attaquant) efface la preuve en enchaînant des GET /api/v1/health : à environ 240 octets par ligne (estimation de l'auditeur), la fenêtre de 20 Mio tient environ 85 000 requêtes, soit quelques minutes à 64 requêtes simultanées. L'attribution qu'ADR-0113 promet disparaît précisément quand elle sert.

**Action** — Séparer la rétention des écritures et des actions d'administration de celle des lectures (deux fichiers, ou ne pas faire tourner les lignes `accepted` des mutations hors de leur propre budget), ou borner le débit de lecture par principal ; inscrire ce risque et sa parade dans ADR-0113 (ADR consolidé si la décision change) et un test qui prouve qu'un flot de lectures ne chasse pas une ligne d'écriture. À défaut, écrire dans SECURITY.md (section access journal) qu'un principal authentifié peut faire tourner le journal et que la collecte continue en est la seule garantie.

**Vérification du 19/12** (`be16d585`) — **Fermé**. RemoteAccessJournal écrit dans deux fichiers à rétention séparée : morpheus-remote-access-writes.jsonl pour les requêtes autorisées qui modifient quelque chose (route WRITE, ou ADMIN hors GET/HEAD), morpheus-remote-access.jsonl pour tout le reste (lectures, refus 403). ADR-0113 archivé, remplacé par SEC-0172 qui nomme le risque et la parade.

*Preuve* — RemoteAccessJournal.java:36-40 (javadoc), :43-48, :80-86, :112-114 (retentionOf : writes seulement si changesSomething && held.allows(required)) ; docs/architecture/adr/archive/0113-… et SEC-0172-the-remote-access-journal-keeps-writes-in-a-retention-reads-cannot-rotate.md. La seule route ADMIN en GET est metrics (MorpheusRemoteRoutePolicy.java:36), qui ne modifie rien. Le journal n'existe que sur le remote, seul chemin concerné.

*Test* — RemoteAccessJournalTest#aFloodOfReadsDoesNotRotateAWayAWriteRecord, #theWriteRetentionRotatesWithinItsBound, #aWriteFileThatCannotBeWrittenRefusesTheWriteAndLeavesTheReadsRecorded ; RemoteAccessJournalHttpTest

### AUD-DEP-33 — Les jobs de release exécutent Maven, jpackage et, sous Windows, toute la chaîne M28 avec id-token: write et attestations: write dans leur portée

**Sévérité** Faible · **Axes** Sécurité, Dépendances · **Effort** S · **Sprint 4 (Chaîne d'approvisionnement)** · **Statut** Fermé

**Preuve** — .github/workflows/release.yml:20-23 et :104-107 `id-token: write` / `attestations: write` au niveau du job ; dans ces mêmes jobs, :49-58 `bash distribution/build-release.sh` (Maven + jpackage), :133-140 `./scripts/validate-m28.ps1` (clean verify complet, dépendances de test comprises), puis :63-65 et :154-156 `actions/attest`. setup-java `cache: maven` (:37, :121) restaure ~/.m2.

**Impact** — Tout code exécuté par le build (plugin Maven, dépendance de test, script) peut demander un jeton OIDC au runner et produire une attestation de provenance signée pour un binaire de son choix au nom du dépôt. Exploitation conditionnée à la compromission d'un artefact épinglé de Maven Central ou du cache, d'où la sévérité faible ; mais l'attestation est la garantie que la release vend.

**Action** — Construire et tester dans des jobs sans id-token, téléverser les artefacts, puis attester dans un job dédié qui télécharge les artefacts (digest-mismatch: error), n'exécute aucun code du dépôt et seul porte id-token: write / attestations: write. Ajuster AuditHardeningWorkflowContractTest.java:58-59 pour exiger cette séparation.

**Vérification du 19/12** (`be16d585`) — **Fermé**. release.yml est découpé : linux-release et windows-release construisent et téléversent avec contents: read seulement ; un job attest dédié (sans checkout ni run:) télécharge les artefacts avec digest-mismatch: error et seul porte id-token: write / attestations: write ; publish attend attest. cache: maven est retiré des deux jobs de build.

*Preuve* — Lecture par PyYAML des permissions par job sur be16d585 : release.yml linux-release {contents: read}, windows-release {contents: read}, attest {contents: read, id-token: write, attestations: write}, publish {contents: write}, permissions de niveau workflow {contents: read}. release.yml:137-188 (attest : download-artifact digest-mismatch: error, actions/attest, upload-artifact, aucun run:). Aucun autre workflow ne porte id-token (grep).

*Test* — AuditHardeningWorkflowContractTest#onlyAJobThatRunsNoRepositoryCodeHoldsTheAttestationPermissions (refuse une permission au niveau workflow, un run: ou un checkout dans un job qui atteste, et un download sans digest-mismatch: error ; exige que publish attende le job qui atteste)

### AUD-DEP-37 — classify-sonar-quality-gate.sh envoie SONAR_TOKEN à l'URL lue dans le premier report-task.txt trouvé sous le workspace, sans vérifier l'hôte

**Sévérité** Faible · **Axes** Sécurité · **Effort** S · **Sprint 4 (Chaîne d'approvisionnement)** · **Statut** Fermé

**Preuve** — scripts/classify-sonar-quality-gate.sh:10 `find "$workspace" -type f -path '*/target/sonar/report-task.txt' -print -quit` ; :20 `ce_task_url="$(property ceTaskUrl)"` ; :27-31 `curl ... -H "Authorization: Bearer ${SONAR_TOKEN}" "$1"`. Aucun contrôle `https://sonarcloud.io` dans le script. Appelé par ci.yml:187-192 après `./mvnw clean verify` (ci.yml:155) dans le même workspace.

**Impact** — Tout fichier report-task.txt déposé sous un target/sonar/ pendant le build (un test, un plugin) choisit la destination du jeton Sonar durable. Le job ne tourne que sur main, d'où la sévérité faible ; le contrôle coûte une ligne.

**Action** — Refuser un ceTaskUrl ou serverUrl dont le préfixe n'est pas `https://sonarcloud.io/` (la valeur de sonar.host.url, ci.yml:182), et lire report-task.txt au chemin exact du module racine plutôt qu'au premier trouvé.

**Vérification du 19/12** (`be16d585`) — **Fermé**. scripts/classify-sonar-quality-gate.sh lit report-task.txt au chemin exact du module racine (plus de find) et refuse un ceTaskUrl hors de `https://sonarcloud.io/` ou un serverUrl autre que l'hôte avant toute requête. L'hôte est le même que -Dsonar.host.url de ci.yml.

*Preuve* — scripts/classify-sonar-quality-gate.sh:9 sonar_host, :12 chemin exact, :30-37 deux refus préfixés par l'hôte suivi de `/` (refuse sonarcloud.io.evil et sonarcloud.io@evil) ; curl sans -L (pas de redirection suivie). Test rejoué sur une copie de be16d585 : `python3 -I -m unittest discover -s scripts/tests -p 'test_classify_sonar*'` → 11 tests OK, dont test_a_task_address_on_another_host_is_refused_before_any_request, test_a_server_address_on_another_host_is_refused_before_any_request et test_a_report_found_only_in_a_module_is_not_read ; ce fichier est lancé par ci.yml:59/:66 (unittest discover).

*Test* — SonarQualityGateClassificationContractTest#theClassifierReadsTheRootReportAndSendsTheTokenOnlyToTheConfiguredHost ; scripts/tests/test_classify_sonar_quality_gate.py (ClassifySonarQualityGateDestinationTest, curl enregistreur)

### AUD-TST-30 — Un test désactivé sur les deux plateformes de CI par une condition d'OS passe le gate des tests sautés et reste compté dans testsMinimum

**Sévérité** Faible · **Axes** Tests · **Effort** S · **Sprint 1 (Les mesures disent vrai)** · **Statut** Fermé

**Preuve** — morpheus-coverage-report/src/test/java/com/morpheus/coverage/SkippedTestReasonGateTest.java:44,155 (`if (!reason.startsWith("Disabled on operating system"))` : tout skip d'OS est accepté, quel que soit l'OS) ; scripts/validate-m21.sh:63,67 (`tests += int(suite.attrib.get('tests'))` … `return tests - generated` : les exécutions sautées ne sont pas retranchées ; idem validate-m21.ps1:164). Aucun test ne refuse une condition qui exclut Linux ET Windows (grep `EnabledOnOs|DisabledOnOs|OS.MAC` dans morpheus-architecture-tests et morpheus-coverage-report : seulement la Javadoc du gate). Aujourd'hui les 19 conditions du dépôt incluent toutes LINUX ou WINDOWS.

**Impact** — `@EnabledOnOs(OS.MAC)` ou `@DisabledOnOs({OS.LINUX, OS.WINDOWS})` désactive un test pour toujours sans `@Disabled` ni ticket (interdit par rules/testing.md) : il est accepté par le gate, compté comme exécution déclarée, et son module garde son compte. Le chiffre « 3566 identiques sur Linux et Windows » n'est identique que parce que les skips sont comptés.

**Action** — Dans SkippedTestReasonGateTest, exiger qu'un test sauté sur l'OS courant ait été exécuté sur l'autre plateforme de CI (ou refuser à la source toute condition `@EnabledOnOs`/`@DisabledOnOs` dont l'ensemble n'inclut pas LINUX et WINDOWS une fois chacun) ; retrancher `skipped` dans les comptes de présence, ou le publier à part dans le relevé.

**Vérification du 19/12** (`be16d585`) — **Fermé**. Nouvelle règle textuelle sur les sources de test de tous les modules : un test que ses conditions @EnabledOnOs/@DisabledOnOs (classe, classes englobantes, méthode) n'activent ni sur LINUX ni sur WINDOWS est refusé ; une condition non littérale ou une annotation composée portant une condition l'est aussi. Les skips sont publiés à part (skippedTests=) par validate-m21 et validate-d2 sur les deux plateformes.

*Preuve* — morpheus-architecture-tests/.../OperatingSystemConditionLeavesACiPlatformTest.java (judge : intersection/soustraction, `anyMatch(CI_PLATFORMS::contains)`) ; validate-m21.sh:61,209 et validate-m21.ps1:150,232 ; validate-d2.sh:120,217 et validate-d2.ps1:147,230.

*Test* — OperatingSystemConditionLeavesACiPlatformTest#noOperatingSystemConditionOfTheRepositoryDisablesATestOnBothCiPlatforms, #theRealRepositoryHoldsOperatingSystemConditionsThatTheRuleReads (anti-vide), #aTestEnabledOnMacOnlyIsRefusedWithItsClassMethodAndCondition, #aTestDisabledOnBothCiPlatformsIsRefused.

### AUD-TST-33 — Le crédit emprunté n'a aucune preuve conservée : sa mesure qualifiée (801/380 au 30/10) est sous celle qu'impliquent les preuves du 07/11 (802/383), et son maximum reste au sommet de sa fenêtre (873/413)

**Sévérité** Faible · **Axes** Tests, Qualité · **Effort** S · **Sprint 1 (Les mesures disent vrai)** · **Statut** Fermé avec réserve

**Preuve** — morpheus-coverage-report/src/test/java/com/morpheus/coverage/BorrowedCoverageGateTest.java:57-75 (mesure du 30/10 à d3580dc9, artefacts CI expirables, MAXIMUM_MARGIN = 3×24 / 3×11) ; config/m21-quality-ratchets.properties:39-40 (873 = 801+72, 413 = 380+33) ; config/coverage-qualification/evidence.tsv : seules les échelles per-module et aggregate sont conservées, à dbd65062. Calcul sur ces preuves (lineCovered agrégé − par module, même population de 16 modules) : 802 lignes sur les quatre runs, 381 à 383 branches. CoverageQualificationEvidenceTest ne lit aucune clé `borrowed` (grep).

**Impact** — Les deux échelles doivent être qualifiées à une seule tête avec preuve gardée (AUD-TST-22 de la campagne du 09/10) ; la troisième grandeur ne l'est pas : sa constante ne peut être vérifiée par personne et le maximum, censé « ne faire que baisser », laisse passer 71 lignes et 30 branches d'emprunt supplémentaire sans échec.

**Action** — Conserver m21-borrowed-coverage-summary.txt des runs de qualification sous config/coverage-qualification/borrowed/, faire vérifier QUALIFIED_BORROWED_* par CoverageQualificationEvidenceTest (même tête que les deux échelles), puis abaisser le maximum vers la mesure.

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. Les résumés du crédit emprunté sont conservés sous config/coverage-qualification/borrowed/ (4 runs, Linux et Windows) à la même tête que les deux échelles (e9f6ea9f, evidence.tsv) ; CoverageQualificationEvidenceTest vérifie QUALIFIED_BORROWED_* contre la plus haute mesure conservée et la même tête. Mesure qualifiée 801/380 → 470/309, maximum 873/413 → 542/342.

*Preuve* — evidence.tsv (12 lignes, une tête) ; borrowed/*.txt : borrowedLines 470/470/469/469, borrowedBranches 307/309/308/308 → max 470/309 = BorrowedCoverageGateTest.java:72-73 ; config/m21-quality-ratchets.properties:39-40 = 542/342 = 470+72 / 309+33.

*Test* — CoverageQualificationEvidenceTest#theBorrowedCreditIsQualifiedOnKeptEvidenceAtTheHeadOfBothScales (+ cas de refus l.459-535) ; BorrowedCoverageGateTest (fenêtre du maximum).

*Réserve* — Le maximum reste exactement au sommet de sa fenêtre (qualifié + 3×24 / 3×11) : il laisse encore 72 lignes et 33 branches d'emprunt supplémentaire passer sans échec. C'est la règle de fenêtre assumée par ADR-0167, mais « abaisser le maximum vers la mesure » n'est fait qu'au niveau du plafond de fenêtre.

### AUD-TST-34 — Trois assertions d'ordre textuel passent à vide si leur ancre de gauche disparaît (indexOf = -1)

**Sévérité** Faible · **Axes** Tests · **Effort** S · **Sprint 1 (Les mesures disent vrai)** · **Statut** Fermé

**Preuve** — morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m26/RemoteAccessJournalArchitectureTest.java:69 (`assertTrue(serve.indexOf("identity.role().allows(route.role())") < accepted, …)`, ancre non vérifiée ailleurs) ; d2/DependencyCheckWorkflowContractTest.java:811 (`security.indexOf("- name: Run OWASP Dependency-Check scan over build and test dependencies") < security.indexOf(verify)` ; le décompte `scans >= 2` l.805 ne lit pas ce nom) ; m21/AuditHardeningWorkflowContractTest.java:127 (`sonarJob.indexOf("clean verify") < …`, aucune assertion `contains("clean verify")`).

**Impact** — Renommer la vérification de rôle, l'étape OWASP ou retirer `clean verify` du job Sonar rend l'assertion vraie quel que soit l'ordre. Pour le journal d'accès, RemoteAccessJournalHttpTest.java:79 couvre le comportement ; pour les deux workflows, rien d'autre.

**Action** — Précéder chaque comparaison d'un `assertTrue(idx >= 0, "<ancre> introuvable")` ou comparer via un helper qui refuse -1 ; casser chaque règle une fois pour prouver qu'elle tient (rules/architecture.md).

**Vérification du 19/12** (`be16d585`) — **Fermé**. Helper TextOrder.assertBefore qui refuse une ancre absente (des deux côtés) avant de comparer ; les trois sites l'emploient ; une règle refuse toute assertion qui compare deux indexOf hors du helper.

*Preuve* — RemoteAccessJournalArchitectureTest.java:70, DependencyCheckWorkflowContractTest.java:834, AuditHardeningWorkflowContractTest.java:282 → TextOrder.assertBefore. Recherche rejouée sur tout le dépôt (`assert…indexOf(…) < …indexOf(`) : seul le cas planté d'AnEmptyArchitectureRuleFailsTest.java:154. Recherche des comparaisons via variables int = indexOf : toutes gardées (ancre gauche ≥ 0 ou > 0 vérifiée avant).

*Test* — TextOrderTest (ancre gauche absente, droite absente, ordre inversé) ; AnEmptyArchitectureRuleFailsTest#noOrderAssertionComparesAPositionOutsideTheHelper et #aBarePositionComparisonInAnAssertionIsSeenAndTheHelperCallIsNot.

### AUD-TST-35 — Six assertions tautologiques `assertTrue(x != null)` et un test sans assertion, dont un test nommé « le catalogue contient les outils portfolio » qui n'en vérifie aucun

**Sévérité** Faible · **Axes** Tests · **Effort** S · **Sprint 1 (Les mesures disent vrai)** · **Statut** Fermé avec réserve

**Preuve** — morpheus-mcp/src/test/java/com/morpheus/mcp/MorpheusPortfolioMcpToolsTest.java:39-46 (`serverCatalogContainsPortfolioTools` → `assertTrue(server != null)`) ; idem MorpheusPolicyMcpManagementToolsTest.java:38, MorpheusPolicyMcpToolsTest.java:76, MorpheusReasoningMcpToolsTest.java:65, MorpheusQueryMcpToolsTest.java:232 ; morpheus-api/src/test/java/com/morpheus/api/local/LoopbackRequestProtectedHttpServerTest.java:44 ; morpheus-mcp-transport/src/test/java/com/morpheus/transport/mcp/BoundedStdioClientTransportTest.java:399-406 (`acceptsCustomStderrHandler` : aucune assertion).

**Impact** — Une fabrique statique ne rend jamais null : ces assertions ne prouvent que l'absence d'exception, et le nom du test portfolio promet une propriété que seul le test voisin (l.35) vérifie. Coût faible, mais elles gonflent testsMinimum sans preuve.

**Action** — Remplacer par `assertDoesNotThrow` nommé pour ce qu'il prouve, ou asserter le contenu du catalogue servi ; dans acceptsCustomStderrHandler, vérifier que le gestionnaire reçoit une ligne (comme le test suivant).

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. Les cinq tests MCP passent par assertDoesNotThrow nommé (et le test portfolio renommé serverBuildsWithThePortfolioToolsWithoutCollision, le contenu du catalogue restant vérifié par le test voisin) ; LoopbackRequestProtectedHttpServerTest asserte des valeurs ; acceptsCustomStderrHandler exige qu'une ligne du pair atteigne le gestionnaire.

*Preuve* — grep `assertTrue(… != null)` sur be16d585 : 0 ; MorpheusPortfolioMcpToolsTest.java:39-46, MorpheusPolicyMcpToolsTest.java:71-72, MorpheusReasoningMcpToolsTest.java:60-61, MorpheusQueryMcpToolsTest.java:227-228 ; LoopbackRequestProtectedHttpServerTest.java:37-42 ; BoundedStdioClientTransportTest.java:400-422 (latch + assertTrue(await)).

*Test* — Les tests eux-mêmes ; aucune règle ne refuse un retour de cette famille.

*Réserve* — Même famille non citée par l'audit et restée : morpheus-mcp/src/test/java/com/morpheus/mcp/server/MorpheusMcpServerContractTest.java:54 `assertNotNull(server)` sur le retour d'une fabrique, dans un test nommé buildsBoundedServerWithInjectedStdioAndHandlesImmediateEof qui n'asserte rien sur l'EOF.

### AUD-PRF-26 — N+1 résiduels à la lecture : historique et attributs par référence externe, candidats par conflit de composition

**Sévérité** Faible · **Axes** Performance · **Effort** S · **Sprint 5 (Le coût des lectures)** · **Statut** Fermé

**Preuve** — morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/adapter/SqliteExternalReferenceStore.java:266 `resolvedAttributes(snapshotId, referenceId)` et :291 `history(snapshotId, referenceId)` appelés depuis `mapReference` dans la boucle de `findByOwner` (:104-106) ; SqliteCompositionStateStore.java:202 `readCandidates(result.getLong("conflict_id"))` dans la boucle de `readConflicts` (:195-205).

**Impact** — findByOwner : 2 + K + K_résolues requêtes (K références du propriétaire), appelé par chaque état d'orchestration (ChangeOrchestrationStateService.java:186). Composition : 2 + N requêtes, N = conflits ; le gate M19 de composition mesure ce chemin à 3 004 conflits sous 1 s (M19CompositionPerformanceGate.java:48-49,135), donc risque borné tant que ce gate tourne. Relue aussi par chaque règle QUALITY_THRESHOLD (AUD-PRF-22).

**Action** — Lire chaque table enfant en une requête par snapshot (ou par propriétaire) ordonnée par (référence, event_index) / (conflict_id, candidate_order) et regrouper en mémoire, comme SqliteSnapshotBusinessContentReader.readValuesByOwner le fait déjà.

**Vérification du 19/12** (`be16d585`) — **Fermé**. SqliteExternalReferenceStore.findByOwner lit les attributs résolus et l'historique de toutes les références du propriétaire en une requête chacun (readAttributesOfOwner, readHistoryOfOwner) ; SqliteCompositionStateStore.readConflicts lit tous les candidats du snapshot en une requête (readCandidates par snapshot) regroupés par conflict_id.

*Preuve* — be16d585 : SqliteExternalReferenceStore.java:112-143 (requireSnapshot + références + attributs + historique = 4 requêtes quel que soit K ; les lectures par référence resolvedAttributes/history ne restent qu'à findReferenceInternal :160-178, lecture d'une seule référence) ; SqliteCompositionStateStore.java:214-238 (readCandidates(snapshotId) avant la boucle, plus d'appel par conflit) et :240-250. Non rejoué (sqlite-jdbc indisponible) ; tests consignant la violation plantée : SqliteCompositionStateReadCostTest.java:44-46 (« 2 conflicts=6 statements, 300 conflicts=304 statements »).

*Test* — SqliteExternalReferenceReadCostTest (STATEMENTS_OF_A_READ = 4 pour 2 et 200 références, et pour une lecture vide) ; SqliteCompositionStateReadCostTest (STATEMENTS_OF_A_STORED_STATE = 4 pour 2 et 300 conflits)

*Écart avec le suivi* — Suivi déclaré « partiel (changement actif) » : le changement actif cité (bound-the-runtime-to-adapter-edges-of-the-sqlite-store) n'a aucune tâche sur ces lectures, il cite le sprint 5 comme prérequis. La correction est complète et testée.

### AUD-PRF-27 — La vérification de schéma de chaque opération recharge 24 scripts de migration deux fois depuis le classpath et les rehache

**Sévérité** Faible · **Axes** Performance · **Effort** S · **Sprint 6 (Store SQLite : schéma et portfolio)** · **Statut** Fermé

**Preuve** — morpheus-store-sqlite/src/main/java/com/morpheus/store/sqlite/runtime/SqliteSchemaManager.java:51-55 `for (Migration migration : MIGRATIONS) { applyMigration(current, migration); }` dans une transaction, une fois par portée (`schemaReadyIfActive`, :47) ; :86 `String script = canonicalScript(migration);` puis :143-148 `accepts` → `canonicalScript(migration)` de nouveau et `TextDigest.sha256(script)` (et la variante CRLF si la première ne concorde pas) ; :156-166 `getResourceAsStream(...).readAllBytes()`. `cat db/migration/*.sql | wc -c` = 34 073 octets ; 24 fichiers.

**Impact** — Chaque requête HTTP, appel MCP et commande CLI (une portée = une opération, ADR-0162) relit ~68 Ko de ressources, en hache au moins 34 Ko, et exécute 24 SELECT sur schema_migrations, pour un résultat constant dans la vie du processus. Coût de l'ordre de la milliseconde par opération, non mesuré par M19 ; pas de verrou d'écriture (constat : `CREATE TABLE IF NOT EXISTS` sur table existante passe sous un RESERVED étranger, SQLite 3.53.1).

**Action** — Calculer une fois par classe (champ statique paresseux) le texte canonique et les deux empreintes de chaque migration ; en régime établi, lire `schema_migrations` en une requête et comparer à la table en mémoire. La vérification par opération décidée reste, seul son coût baisse.

**Vérification du 19/12** (`be16d585`) — **Fermé**. SqliteSchemaManager construit une fois par processus un Catalog immuable : texte canonique et deux empreintes, LF et CRLF, de chaque migration, dans un AtomicReference qu'aucune lecture ratée ne fige. En régime établi, une opération lit le registre schema_migrations en une requête (LEDGER_READ) et le compare au catalogue en mémoire. SqliteServerMaintenance passe par le même catalogue.

*Preuve* — SqliteSchemaManager.java:82-95 : CREATE TABLE IF NOT EXISTS, une lecture LEDGER_READ (:65, :119-129), puis comparaison en mémoire (:139-147). Le catalogue est chargé par Catalog.ofProcess (:222-229), et le seul site de production `new SqliteSchemaManager()` (SqliteStoreConnection.java:78) l'emploie. Compte par opération sur une base à jour : 2 instructions (création idempotente du registre et une lecture), contre 24 SELECT et ~68 Ko relus et rehachés à l'audit. Aucune ressource n'est relue après le premier chargement.

*Test* — SqliteSchemaVerificationCostTest#aCurrentDatabaseIsVerifiedByOneReadOfTheLedger (exactement une lecture du registre, aucun INSERT) et #theMigrationsAreReadOncePerCatalogWhateverTheNumberOfOperations ; SqliteMigrationLineEndingCompatibilityTest#aLedgerAlteredBetweenTwoOperationsOfTheSameProcessIsRefusedByTheSecond (la vérification par opération reste réelle)

### AUD-PRF-28 — L'index idx_policy_audit_pack (pack_id, at, id) n'est plus lu depuis V021 mais reste maintenu à chaque écriture d'audit

**Sévérité** Faible · **Axes** Performance · **Effort** S · **Sprint 6 (Store SQLite : schéma et portfolio)** · **Statut** Fermé

**Preuve** — morpheus-store-sqlite/src/main/resources/db/migration/V015__policy_packs.sql:70 `CREATE INDEX idx_policy_audit_pack ON policy_audit(pack_id, at, id)` ; V021__policy_audit_order_key.sql crée `idx_policy_audit_pack_order ON policy_audit(pack_id, at_key, id)` sans retirer l'ancien, alors que V023 retire son jumeau pour la même raison (`-- No statement searches the archives by the text of archived_at: the index on it is maintained on every write and read by nothing.` puis `DROP INDEX idx_sync_source_archives_project_time;`). Aucune requête de production ne trie ni ne filtre sur `at` (`grep -rn "ORDER BY at" --include=*.java` : uniquement des tests). SqliteSchemaMigrationTest.java:126 épingle `assertTrue(indexExists(connection, "idx_policy_audit_pack"))` ; SqliteIndexRedundancyTest ne voit que les répétitions de colonnes de tête, pas un index dont la colonne de tête est servie par un autre.

**Impact** — Écriture d'audit de politique (table append-only) qui maintient un B-tree inutile ; incohérence documentée entre deux migrations sœurs. Faible coût unitaire, croissance monotone.

**Action** — Migration V025 `DROP INDEX idx_policy_audit_pack;` avec le commentaire de V023, inverser l'assertion de SqliteSchemaMigrationTest:126, vérifier que SqliteQueryPlanGuardTest garde le plan de AUD_PAGE_SQL et du COUNT sur idx_policy_audit_pack_order.

**Vérification du 19/12** (`be16d585`) — **Fermé**. La migration V027__drop_unread_policy_audit_index.sql supprime idx_policy_audit_pack. Le numéro V025 de l'action était déjà pris par d'autres migrations. SqliteSchemaMigrationTest inverse son assertion, et un test d'ouverture d'une base au niveau précédent prouve que la suppression s'applique.

*Preuve* — V027:5 `DROP INDEX idx_policy_audit_pack;`, avec un commentaire calqué sur celui de V023 ; SqliteSchemaManager.java:59-60 enregistre la migration 27. Schéma rejoué V001–V028 sous SQLite 3.53.1 : seul idx_policy_audit_pack_order subsiste ; EXPLAIN de AUDIT_PAGE_SQL et de AUDIT_COUNT_SQL → `SEARCH policy_audit USING COVERING INDEX idx_policy_audit_pack_order (pack_id=?)`, sans tri temporaire.

*Test* — SqliteSchemaMigrationTest (l.128 assertFalse(indexExists(…, "idx_policy_audit_pack"))) ; SqlitePolicyAuditPageTest (base au niveau antérieur, index présent puis supprimé à l'ouverture) ; SqliteQueryPlanGuardTest (policy-audit.page, policy-audit.count sur idx_policy_audit_pack_order)

### AUD-PRF-29 — 21 commandes CLI relisent à chaque lancement tout l'historique des snapshots de chaque projet pour trouver les publications interrompues

**Sévérité** Faible · **Axes** Performance · **Effort** S · **Sprint 6 (Store SQLite : schéma et portfolio)** · **Statut** Fermé avec réserve

**Preuve** — morpheus-cli/src/main/java/com/morpheus/cli/command/CliRuntime.java:57 `new RuntimeSnapshotRecovery(runtime.snapshots(), recorder).recoverAll(Instant.now());` (`grep -rn "CliRuntime.recovering(" morpheus-cli/src/main | wc -l` = 21) ; RuntimeSnapshotRecovery.java:36-40 `store.listProjects()` puis par projet SnapshotRecoveryService.java:41 `for (KnowledgeSnapshotMetadata snapshot : store.listSnapshots(projectId))` filtré en Java sur BUILDING/VALIDATING (:69-71) ; SqliteSpecificationKnowledgeStore.java:162-166 `WHERE project_id = ? ORDER BY created_at, id` sans filtre d'état ; l'index `idx_knowledge_snapshots_project_state (project_id, state)` (V001) existe ; aucun snapshot n'est jamais supprimé (PublishedHistoryRetentionPolicy.java:3 `KEEP_ALL_PUBLISHED`).

**Impact** — 1 + P requêtes et la lecture de toutes les métadonnées de snapshot jamais créées, à chaque commande CLI, en croissance monotone avec le nombre de publications. Coût faible aujourd'hui (lignes courtes), mais linéaire en historique sur un chemin interactif.

**Action** — Ajouter au port une lecture des candidats récupérables (`WHERE project_id = ? AND state IN ('BUILDING','VALIDATING') AND created_at <= ?`, servie par idx_knowledge_snapshots_project_state), ou une seule requête tous projets confondus.

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. Le port reçoit listUnfinishedSnapshots(projectId). SQLite l'implémente par `WHERE project_id = ? AND state IN ('BUILDING','VALIDATING')`, servi par idx_knowledge_snapshots_project_state, et le store mémoire en parité. SnapshotRecoveryService ne lit plus listSnapshots.

*Preuve* — SqliteSpecificationKnowledgeStore.java:34-38 LIST_UNFINISHED_SQL ; SnapshotRecoveryService.java:41. EXPLAIN rejoué (V001–V028) : `SEARCH knowledge_snapshots USING INDEX idx_knowledge_snapshots_project_state (project_id=? AND state=?)`. `grep -rn 'CliRuntime.recovering(' morpheus-cli/src/main | wc -l` = 21, toujours. Compte par lancement CLI : 1 listProjects + P lectures filtrées, chacune ne ramenant que les snapshots inachevés. L'historique publié n'est plus lu.

*Test* — SnapshotRecoveryServiceTest#aLongPublishedHistoryIsNeverReadByTheRecovery ; UnfinishedSnapshotReadParityTest (m19 : parité et #everyShippedStoreDeclaresTheReadItself, qui empêche de retomber sur le défaut du port) ; SqliteQueryPlanGuardTest (knowledge-snapshots.unfinished-of-a-project)

*Réserve* — Le motif 1 + P requêtes par commande CLI demeure : l'option « une seule requête tous projets confondus » n'a pas été retenue. Le port garde une méthode default qui lit tout l'historique ; un store tiers qui ne la redéfinit pas retombe sur l'ancien coût. Seuls les deux stores livrés sont tenus de la déclarer.

### AUD-PRF-30 — Les budgets M19 ne mesurent ni les rapports qualité, ni l'orchestration, ni l'évaluation de politiques, ni le portfolio

**Sévérité** Faible · **Axes** Performance, Tests · **Effort** M · **Sprint 2 (Signaler avant de corriger)** · **Statut** Fermé

**Preuve** — `grep -ln "QualityReportService\|PolicyEvaluationService\|ChangeOrchestrationStateService\|ChangeCompleteness\|RequirementQualityService" morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m19/*.java` : aucun fichier. Ce qui est mesuré : scan d'inventaire 5 000 fichiers ≤ 20 s et plan incrémental ≤ 2 s (M19PerformanceGate.java:29-30), requête de requirements 10 000 ≤ 1 s et journal d'audit 100 000 lignes (M19QueryPerformanceGate.java:54,198), traversée 25 000 liens ≤ 2 s (M19TraceabilityPerformanceGate.java:62-65), composition 3 004 conflits ≤ 1 s, publication 15 000 scénarios ≤ 60 s et lecture de contenu 2 000 changements / 4 000 critères ≤ 1 s (M19FullPublishPerformanceGate.java:53-61).

**Impact** — Les chemins les plus coûteux relevés ici (AUD-PRF-21 à 23, AUD-PRF-25) peuvent régresser sans qu'aucune lane ne le voie ; leurs corrections ne seront mesurées que par le test de coût que chacune apporte, pas dans la durée.

**Action** — Ajouter à la lane nocturne M19 des budgets prédéclarés (ADR-0085) sur la fixture large existante : état d'orchestration d'un changement, rapport qualité, évaluation de gouvernance à 128 règles, page de références de portfolio ; ou, moins cher et déterministe, des tests de coût en nombre de requêtes dans morpheus-store-sqlite.

**Vérification du 19/12** (`be16d585`) — **Fermé**. Quatre budgets prédéclarés ajoutés à la lane M19 : état d'orchestration (2 s), rapport qualité (1 s), évaluation d'un pack à MAX_RULES_PER_PACK règles (2 s) dans M19FullPublishPerformanceGate, et page de références d'un grand portfolio (1 s) dans la nouvelle classe M19PortfolioPerformanceGate, chacun avec une garde de fixture.

*Preuve* — M19FullPublishPerformanceGate.java:82-84,218-296 ; M19PortfolioPerformanceGate.java:42,48-98 ; la nouvelle classe est nommée dans le -Dtest= des deux validateurs : scripts/validate-m19.sh:227 et validate-m19.ps1:341 ; ces validateurs sont lancés par nightly.yml:172 (Linux) et :177 (Windows).

*Test* — M19FullPublishPerformanceGate#orchestrationQualityAndPolicyReadsOverTheProfileSnapshotStayWithinTheirDeclaredBudgets ; M19PortfolioPerformanceGate#aPageInTheMiddleOfTheReferencesOfALargePortfolioStaysWithinItsDeclaredBudget ; GateReachabilityArchitectureTest (atteignabilité).

### AUD-DEP-34 — ci.yml annule le run en cours sur main à chaque nouveau merge : un commit fusionné peut n'avoir ni verdict CI ni analyse Sonar, contrairement à ce que dit le workflow

**Sévérité** Faible · **Axes** Dépendances, Tests · **Effort** S · **Sprint 1 (Les mesures disent vrai)** · **Statut** Fermé

**Preuve** — .github/workflows/ci.yml:12-14 `group: morpheus-ci-${{ github.workflow }}-${{ github.ref }}` / `cancel-in-progress: true` (aussi pour push sur main) ; ci.yml:131-132 « this job gives every merge its verdict » ; .claude/rules/testing.md:233 et docs/project/audits/2026-10-09/closures-2026-11-06.md:83 : « le run push du même SHA a été annulé par le groupe de concurrence de ci.yml ». Même motif dans .github/workflows/security.yml:28-30 : un push sur main annule le rafraîchissement planifié en cours (même groupe refs/heads/main).

**Impact** — Deux merges rapprochés laissent le premier sans verdict sur main ni analyse Sonar ; la qualification de couverture a déjà dû passer par des workflow_dispatch pour cette raison. Côté security.yml, un push au mauvais moment annule la sauvegarde du cache NVD rafraîchi.

**Action** — `cancel-in-progress: ${{ github.event_name == 'pull_request' }}` dans ci.yml et security.yml (ou un groupe distinct pour schedule), et un test de contrat qui le tient.

**Vérification du 19/12** (`be16d585`) — **Fermé**. ci.yml et codeql.yml : groupe de concurrence clé par SHA hors pull_request et `cancel-in-progress: ${{ github.event_name == 'pull_request' }}` ; security.yml : groupe clé par run_id hors pull_request, même condition d'annulation.

*Preuve* — .github/workflows/ci.yml:15-17, codeql.yml:18-20, security.yml:31-33 sur be16d585.

*Test* — AuditHardeningWorkflowContractTest (méthode à la l.64 : ci.yml et codeql.yml, groupe et cancel) ; DependencyCheckWorkflowContractTest (l.38-43 : groupe de security.yml par run et cancel réservé aux PR).

### AUD-DEP-35 — Le job verify de ci.yml, le plus long et le seul requis sur Windows, n'a pas de timeout-minutes, alors que les 15 autres jobs des 5 workflows en ont un

**Sévérité** Faible · **Axes** Dépendances · **Effort** S · **Sprint 1 (Les mesures disent vrai)** · **Statut** Fermé

**Preuve** — .github/workflows/ci.yml:17-23 (job verify, aucun timeout-minutes) ; `grep -n timeout-minutes .github/workflows/*.yml` : présent sur sonar, codeql, les 3 jobs de release, les 2 de security et les 8 de nightly. Le seul test qui lit un timeout est D2RepositoryHardeningArchitectureTest.java:430 (security.yml).

**Impact** — Une installation Inno Setup ou un processus pair bloqué dans validate-m28.ps1 (ci.yml:90-93, assistant d'installation réel) consomme le défaut GitHub de 360 minutes de runner Windows avant d'échouer, et retarde d'autant le verdict d'une PR.

**Action** — Ajouter `timeout-minutes` au job verify (environ deux fois l'écart haut mesuré du lane M28 cité ci.yml:78-80) et l'exiger dans AuditHardeningWorkflowContractTest pour tout job.

**Vérification du 19/12** (`be16d585`) — **Fermé**. Le job verify de ci.yml porte `timeout-minutes: 80` ; tout job de tout workflow en porte un.

*Preuve* — ci.yml:30 ; relevé rejoué (parse des 5 workflows) : 17 jobs, 17 timeout-minutes (verify 80, sonar 30, codeql 60, nightly 10–120, release 15–60, security 5/90).

*Test* — AuditHardeningWorkflowContractTest#everyJobOfEveryWorkflowDeclaresItsOwnTimeLimit (lit tous les .yml, refuse un job sans timeout, échoue si aucun job n'est lu).

### AUD-DEP-36 — sonar-maven-plugin 5.5.0.6356 est épinglé en ligne de commande, hors pluginManagement et hors de portée de Dependabot : quatre versions de retard (5.9.0.7382 publiée le 16/11/2026)

**Sévérité** Faible · **Axes** Dépendances · **Effort** S · **Sprint 4 (Chaîne d'approvisionnement)** · **Statut** Fermé avec réserve

**Preuve** — .github/workflows/ci.yml:185 `org.sonarsource.scanner.maven:sonar-maven-plugin:5.5.0.6356:sonar`, recopié dans AuditHardeningWorkflowContractTest.java:125 ; absent de pom.xml. Liste repo1.maven.org/maven2/org/sonarsource/scanner/maven/sonar-maven-plugin/ : 5.5.0.6356 (05/12/2025), puis 5.6.0.6792, 5.7.0.6970, 5.8.0.7211, 5.9.0.7382 (16/11/2026). .claude/rules/build.md exige « tout plugin dans son <pluginManagement> ».

**Impact** — Ni l'écosystème maven (il lit les POM) ni github-actions (il lit les `uses:`) de .github/dependabot.yml ne voient cette version : le scanner, qui tourne avec SONAR_TOKEN, ne sera jamais proposé à la mise à jour et vieillit en silence.

**Action** — Déclarer le plugin dans le pluginManagement racine (propriété sonar.maven.plugin.version), appeler `sonar:sonar` sans version dans ci.yml et faire lire la propriété par le test de contrat.

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. sonar-maven-plugin est déclaré dans le pluginManagement racine sous la propriété sonar.maven.plugin.version ; ci.yml l'appelle sans version (`org.sonarsource.scanner.maven:sonar-maven-plugin:sonar`). Un test généralisé exige que tout plugin appelé par un workflow ou un validateur ait sa version décidée par le POM racine.

*Preuve* — pom.xml:66 `<sonar.maven.plugin.version>5.5.0.6356</sonar.maven.plugin.version>`, pom.xml:181-185 dans pluginManagement ; .github/workflows/ci.yml:192 appel sans version. WorkflowMavenPluginVersionContractTest#everyPluginAWorkflowOrAValidatorRunsHasItsVersionDecidedByTheRootPom, plus deux tests du détecteur lui-même (#theRuleRefusesAPluginTheRootPomDoesNotDeclareAndAVersionThatDiffers, #theRuleIgnoresTimestampsActionReferencesAndUrls).

*Test* — WorkflowMavenPluginVersionContractTest#everyPluginAWorkflowOrAValidatorRunsHasItsVersionDecidedByTheRootPom

*Réserve* — La version reste 5.5.0.6356, au moins quatre versions de retard (5.9.0.7382 du 16/11/2026 selon l'audit). Le plugin est désormais visible de l'écosystème maven de Dependabot, mais il n'a pas été mis à jour : le retard du titre subsiste jusqu'à la fusion de la PR du robot.

### AUD-DEP-38 — Aucune configuration Maven ne renforce l'intégrité des artefacts téléchargés : ni .mvn/maven.config, ni --strict-checksums, ni sommes de contrôle de confiance

**Sévérité** Faible · **Axes** Dépendances, Sécurité · **Effort** M · **Sprint 4 (Chaîne d'approvisionnement)** · **Statut** Fermé avec réserve

**Preuve** — `ls -la .mvn` : seul .mvn/wrapper/ existe (maven-wrapper.properties). La distribution Maven elle-même est vérifiée (.mvn/wrapper/maven-wrapper.properties:4 distributionSha256Sum, mvnw:226), pas les dépendances ni les plugins résolus ensuite. Les jobs de release (release.yml:37, :121) restaurent ~/.m2 depuis le cache.

**Impact** — L'intégrité des dépendances et plugins repose sur HTTPS et sur la politique de checksums par défaut du résolveur ; un artefact altéré dans le cache ou sur un miroir ne serait pas refusé par le build qui produit la release attestée.

**Action** — Ajouter .mvn/maven.config avec `--strict-checksums`, et évaluer les trusted checksums du résolveur (aether.trustedChecksumsSource) au moins pour le profil de release ; à défaut, désactiver `cache: maven` dans release.yml.

**Vérification du 19/12** (`be16d585`) — **Fermé avec réserve**. .mvn/maven.config porte `--strict-checksums` ; cache: maven est retiré des jobs de release (option a de D2 : pas de sommes de confiance du résolveur).

*Preuve* — .mvn/maven.config = `--strict-checksums` ; release.yml : aucun `cache: maven` (grep), alors que ci.yml:44/:157, codeql.yml:45, nightly.yml et security.yml:60 le gardent. Le test refuse l'absence du fichier, `--lax-checksums` et le retour du cache dans un job de release qui exécute Maven (violations plantées décrites dans sa Javadoc).

*Test* — MavenArtifactIntegrityContractTest (d2)

*Réserve* — Les trusted checksums du résolveur (aether.trustedChecksumsSource) ne sont pas adoptés : --strict-checksums compare l'artefact à la somme que publie le même dépôt, ce qui protège d'une corruption en transit ou d'un dépôt local altéré, pas d'un artefact remplacé à la source avec sa somme. Décision écrite (design D2, option a).

### AUD-DEP-43 — La suppression de CVE-2026-119586 survit au passage à SQLite 3.55, hors de la plage que vise l'avis, et base="true" empêche le scan de le signaler

**Sévérité** Faible · **Axes** Dépendances, Sécurité · **Effort** S · **Sprint 11 (Reliquats de décembre)** · **Statut** Ouvert

**Preuve** — config/dependency-check-suppressions.xml:21-36 à a8b7530b : <suppress base="true"> sur CVE-2026-119586, note « "through 3.54.1" » ; pom.xml:51 <sqlite-jdbc.version>3.55.0.0</sqlite-jdbc.version> depuis PR #694, qui n'a changé dans ce fichier que la version citée dans une autre note (diff be16d585..a8b7530b : 1 ligne). Avis : SQLite command-line shell « through 3.54.1 », correctif ≥ 3.54.2 (security-tracker.debian.org/tracker/CVE-2026-119586, app.opencve.io/cve/CVE-2026-119586). base="true" exempte la règle de failBuildOnUnusedSuppressionRule.

**Impact** — Une règle qui ne supprime plus rien reste dans la table exacte des détections éteintes, et sa clé de cliquet (config/dependency-check-suppression-ratchets.properties), qui ne doit que baisser, reste haute d'une unité. Le risque est nul aujourd'hui (la règle ne nomme que cette CVE, sur les seules bibliothèques natives du pilote), mais c'est précisément l'exemption base="true" qui empêche tout outil de le voir : la règle ne partira que si quelqu'un relit sa note.

**Action** — Retirer la règle, baisser la clé du cliquet dans le même changement (justification dans la PR), et mettre à jour DependencyCheckSuppressionContractTest. Si l'on veut garder la protection pour un retour en arrière du pilote, remplacer base="true" par une note datée et un test qui échoue quand la version du pilote sort de la plage de l'avis.

**Vérification du 23/12** (`b2f32d14`) — **Ouvert**.

*Preuve* — config/dependency-check-suppressions.xml à b2f32d14 : la règle base="true" sur CVE-2026-119586 est toujours là, suppressedDetections=3. Sa note dit elle-même de la retirer « when the NVD record or a later driver clears it » : le pilote livré est sqlite-jdbc 3.55.0.0 depuis la PR #694.

## Info (8)

### AUD-ARC-32 — Info : les racines de composition, les cycles nommés et l'isolement du transport MCP tiennent exactement ce qu'annoncent ADR-0162 et ADR-0165

**Sévérité** Info · **Axes** Architecture · **Effort** S · **Hors sprint (Info)** · **Statut** Tient

**Preuve** — Imports api/mcp -> store/provider concrets observés dans exactement 5 classes (ApiRuntime, MorpheusProjectSyncApiService, remote/MorpheusRemoteHttpServer, remote/MorpheusRemoteHttpServerBootstrap, MorpheusMcpRuntime) = AdapterCompositionRootArchitectureTest.java:44-49 ; cycles de paquets mesurés (Tarjan sur les imports) : domaine provider<->source et requirement<->scenario, application query.dsl<->query.saved, rien d'autre hors store-sqlite ; morpheus-mcp-transport/pom.xml sans module MORPHEUS ; aucun import inter-module sans arête POM compile ; plus grosse classe de production 805 lignes (SqlitePolicyPackStore).

**Impact** — Ces frontières sont tenues et mesurées : ne pas les « corriger » ; le graphe complet est dans arch-graph.json.

**Action** — Aucune.

**Vérification du 19/12** (`be16d585`) — **Tient**. La liste des racines de composition a rétréci de 5 à 4 : MorpheusProjectSyncApiService en est sorti (ADR-0178, sprint 10, PR #690), et morpheus-api ne compile plus aucun provider (provider-openspec/markdown/synthetic passés en scope test dans morpheus-api/pom.xml:32-54).

*Preuve* — AdapterCompositionRootArchitectureTest.java:47-51 nomme ApiRuntime, remote.MorpheusRemoteHttpServer, remote.MorpheusRemoteHttpServerBootstrap, MorpheusMcpRuntime ; `grep -rlE '^import com\.morpheus\.(store|provider)\.' morpheus-api/src/main/java morpheus-mcp/src/main/java` renvoie exactement ces 4 fichiers, et aucun nom pleinement qualifié hors import ; config/debt-counter-ratchets.properties : COMPOSITION_ROOTS=4, QUERY_DSL_AND_SAVED_EDGES=15 ; cycles du domaine toujours limités aux deux paires nommées (AdapterCompositionRootArchitectureTest.java:92-104) ; morpheus-mcp-transport/pom.xml sans aucun module MORPHEUS (mcp-core, reactor-core, reactive-streams, mcp-json-jackson3) ; plus grosse classe de production 764 lignes (SqlitePolicyPackStore, contre 805).

*Test* — AdapterCompositionRootArchitectureTest#onlyTheNamedCompositionRootsReachAConcreteStoreOrProvider, #domainPackagesAreFreeOfCyclesBesideTheTwoNamedOnes ; ApplicationPackageCyclesArchitectureTest#theEdgesBetweenTheQueryDslAndTheSavedViewsAreExactlyTheListedOnes

*Réserve* — Le contexte d'ADR-0155 (docs/architecture/adr/ARCH-0155-…md:39-40, statut Acceptée) écrit encore que MorpheusProjectSyncApiService est une racine « que nomme COMPOSITION_ROOTS » : faux depuis #690 (voir nouveaux-F.json). Le graphe Tarjan complet n'a pas été rejoué ; la frontière est établie par les imports et par la liste exacte du test.

### AUD-QUA-40 — Info : ce qui tient — aucun marqueur de dette, aucun catch silencieux non expliqué, HashMap/HashSet cantonnés aux index et aux contrôles d'unicité, aucun UNKNOWN converti

**Sévérité** Info · **Axes** Qualité · **Effort** S · **Hors sprint (Info)** · **Statut** Tient

**Preuve** — `grep -rnE "TODO|FIXME|HACK" --include=*.java morpheus-*/src/main` -> 0 marqueur réel (seule occurrence : \uXXXX dans SyntheticJsonParser.java:184). Les catch à corps vide ou nommés `ignored` sont exactement ceux d'EXPLAINED (SilentCatchArchitectureTest). 93 sites HashMap/HashSet/toSet/toMap examinés : index de recherche (SqliteTraceabilityStore.java:307-321), ensembles « seen » ; les sorties sont triées (ex. ProviderSelectionPolicy.java:146-150 `.sorted()`, ChangeAnalysisService.java:418-422). Aucun motif `UNKNOWN … -> PASS|BLOCKED`, `orElse(…PASS|BLOCKED)` ou `default -> …PASS` (grep -rnE). Scripts : tous les .sh exécutables portent `set -euo pipefail`, tous les .ps1 non sourcés `$ErrorActionPreference = 'Stop'`.

**Impact** — Ne pas « corriger » ces sites : HashMap/HashSet d'index ou d'unicité sont admis par les règles, et les catch silencieux sont nommés avec leur raison.

**Action** — Aucune.

**Vérification du 19/12** (`be16d585`) — **Tient**. Rien qui contredise le constat.

*Preuve* — `grep -rnE 'TODO|FIXME|HACK|XXX' --include=*.java morpheus-*/src/main` → seule occurrence SyntheticJsonParser.java:184 (\uXXXX) ; motifs UNKNOWN→PASS/BLOCKED, orElse(…PASS|BLOCKED), default -> …PASS|BLOCKED : 0 ; seul Collectors.toSet() de production : ProviderSelectionPolicy.java:135, sortie triée ensuite ; aucun `return new HashMap/HashSet` ; SilentCatchArchitectureTest.EXPLAINED présent (:50) ; .sh sans `set -euo pipefail` : scripts/lib/*.sh (bibliothèques sourcées, ex. validate-d2.sh:99) et .claude/skills/live-numbers/numbers.sh (`set -uo pipefail`, inchangé depuis l'audit) ; .ps1 sans `$ErrorActionPreference='Stop'` : les deux hooks, fail-open par conception (CLAUDE.md).

*Test* — SilentCatchArchitectureTest ; PayloadMapConstructionArchitectureTest (déterminisme des cartes publiques)

*Réserve* — Le décompte « 93 sites HashMap/HashSet » n'a pas été rejoué à l'identique : le motif de l'audit n'est pas écrit (mon motif large en compte 236) ; vérifié par absence de retour direct d'une collection non ordonnée.

### AUD-DEP-41 — Info : la release Windows 1.2.2 sortirait non signée Authenticode ; release.yml ne passe aucun -SigningState et la déclaration de signature est vide

**Sévérité** Info · **Axes** Sécurité, Dépendances · **Effort** M · **Hors sprint (Info)** · **Statut** Tient

**Preuve** — distribution/windows/authenticode-signing.properties : `publisherSubject=`, `signingBaseline=`, `timestampAuthority=` vides ; distribution/build-release.ps1:8 `$SigningState = 'none'` par défaut, :75-78 « built unsigned » ; .github/workflows/release.yml:150 appelle build-release.ps1 sans -SigningState et ne nomme aucun `environment:`.

**Impact** — Conforme à la bascule documentée dans le fichier de déclaration (le changement qui remplit les trois champs câble release.yml). À savoir : un utilisateur Windows reçoit un Setup.exe que SmartScreen signale ; remplir signingBaseline sans câbler release.yml fait échouer la release (WINDOWS_SIGNING_REQUIRED), ce qui est voulu.

**Action** — Aucune dans cet axe ; suivre la bascule de signature comme un lot.

**Vérification du 19/12** (`be16d585`) — **Tient**. Aucun : la bascule de signature n'a pas eu lieu.

*Preuve* — distribution/windows/authenticode-signing.properties : publisherSubject=, signingBaseline=, timestampAuthority= toujours vides ; distribution/build-release.ps1:8 `$SigningState = 'none'` par défaut, :72-75 refus WINDOWS_SIGNING_REQUIRED puis branche non signée ; .github/workflows/release.yml:121 appelle build-release.ps1 sans -SigningState et aucune ligne `environment:`.

*Test* — WindowsReleaseSigningContractTest (non relu en détail ; l'état est établi par les fichiers)

*Réserve* — Une release Windows 1.2.2 sortirait toujours non signée Authenticode : décision documentée, pas un défaut.

### AUD-SEC-25 — Info : la façade remote ne laisse aucune contrebande de paramètres ni de chemin vers le saut interne, et l'authentification reste à temps constant

**Sévérité** Info · **Axes** Sécurité · **Effort** S · **Hors sprint (Info)** · **Statut** Tient

**Preuve** — MorpheusRemoteProxyTargetResolver.java:44-80 : pour discover/probe la requête est décodée puis ré-encodée depuis une Map (directory refusé, imposé par le serveur ; sha256 contrôlé par regex ; workspace par AllowedWorkspaceRoots), donc le serveur local lit exactement ce que la façade a validé ; autorité amont fixe http://127.0.0.1:<port> (:80) ; route et rôle lus une fois sur getRawPath par le même MorpheusHttpPathParser (MorpheusRemoteRoutePolicy.java:134-143) ; couverture exacte de la table de routes au chargement (:160-183) ; RemoteIdentityCredentialService.java:69-82 compare toutes les identités par MessageDigest.isEqual ; seuls Content-Type et Accept sont relayés (MorpheusRemoteProxyTransport.java:118-121).

**Impact** — Aucun ; à ne pas « simplifier » (notamment le ré-encodage de la requête).

**Action** — Rien.

**Vérification du 19/12** (`be16d585`) — **Tient**. Aucun changement de fond sur la façade remote.

*Preuve* — MorpheusRemoteProxyTargetResolver.java:44-81 : discover/probe décodés puis ré-encodés depuis une Map, `directory` refusé (SERVER_CONFIGURED_PLUGIN_DIRECTORY) puis imposé, sha256 `[0-9a-fA-F]{64}`, workspace par AllowedWorkspaceRoots.requireAllowedDirectory, paramètre dupliqué refusé (:116-118), autorité fixe http://127.0.0.1:<port> (:80) ; MorpheusRemoteRoutePolicy.java:119 PATHS = MorpheusHttpPathParser.api() ; RemoteIdentityCredentialService.java:69-82 boucle complète avec MessageDigest.isEqual ; MorpheusRemoteProxyTransport.java:118-121 ne relaie que Content-Type et Accept.

*Test* — HttpPathReadingArchitectureTest ; tests du resolver/proxy remote dans morpheus-api (non rejoués)

### AUD-TST-36 — Info : ce qui tient — aucun @Disabled, skips d'hypothèse refusés au build, aucun port fixe lié, aucune date future proche, ratchets et plafonds égaux à leurs preuves

**Sévérité** Info · **Axes** Tests · **Effort** S · **Hors sprint (Info)** · **Statut** Tient

**Preuve** — grep `@Disabled` hors gates : 0 ; SkippedTestReasonGateTest.java:50-57 refuse un skip d'hypothèse ; ports : seules des chaînes d'en-tête (LoopbackRequestPolicyTest) et des InetSocketAddress de bouchon ; dates codées postérieures au 17/11/2026 : 2027-01-01 (attribut `until` accepté), 2030/2031 (horloge injectée), 2099 ; .claude/rules/testing.md (table) = config/m21-quality-ratchets.properties sur les 7 clés (3556/1819/1058/0.928/0.811/0.901/0.773) ; CoverageQualityGateTest.java:151-152 et AggregateCoverageGateTest.java:116-117 = plus basse mesure Linux de config/coverage-qualification (0.904147/0.776803, 0.930970/0.814348) ; les sleeps fixes restants sont des preuves d'absence documentées (BoundedStdioClientTransportLifecycleTest.java:280-293).

**Impact** — Ne pas « corriger » ces points : ils bornent la fragilité et la dérive documentaire.

**Action** — Aucune.

**Vérification du 19/12** (`be16d585`) — **Tient**. Ratchets et plafonds requalifiés à e9f6ea9f (sprint 4) ; la table de .claude/rules/testing.md a suivi.

*Preuve* — `grep -rn '@Disabled'` → seulement des @DisabledOnOs(WINDOWS) avec raison (ScanWorkspaceBoundaryTest.java:118-130, LocalSourceInventoryScanBoundaryRefusalTest.java:62-105), tenus par OperatingSystemConditionLeavesACiPlatformTest ; SkippedTestReasonGateTest présent (morpheus-coverage-report) ; .claude/rules/testing.md:15-21 = config/m21-quality-ratchets.properties sur les 7 clés (3801/1872/1141/0.929/0.814/0.914/0.783) ; CoverageQualityGateTest.java:77-78 (0.916499/0.787587) et AggregateCoverageGateTest.java:61-62 (0.932029/0.817599) = plus basses mesures Linux de config/coverage-qualification/{per-module,aggregate} ; seule date future proche : `until="2027-01-01Z"` dans un corpus fabriqué (DependencyCheckSuppressionContractTest.java:182), que le contrat admet sans comparer à l'horloge.

*Test* — SkippedTestReasonGateTest#everyTestThisReactorSkippedWasDisabledByAnOperatingSystemCondition ; GovernanceSurfaceCoherenceTest#everyRatchetARulePageCopiesUnderItsKeyEqualsTheKey ; CoverageQualificationEvidenceTest

### AUD-PRF-31 — Info : lecture du contenu métier en 16 requêtes, écriture de traçabilité à coût constant, journaux paginés par index et scan d'inventaire borné tiennent — à ne pas « corriger »

**Sévérité** Info · **Axes** Performance · **Effort** S · **Hors sprint (Info)** · **Statut** Tient

**Preuve** — Lecture de contenu métier en 16 requêtes indépendantes de la taille (SqliteSnapshotBusinessContentReader.java:318-345, correction de l'ancien AUD-PRF-01) ; écriture de traçabilité à nombre de requêtes constant (SqliteTraceabilityStore.java:200-207, :298-335) ; journaux append-only paginés par index (SqlitePolicyPackStore.java:47-51, SqliteSyncStateStore.java:39-44, SqliteChangeLifecycleMutationStore.java:41-46) ; scan d'inventaire borné en profondeur, fichiers et octets (LocalSourceInventoryScanner.java:199-247) ; `PRAGMA journal_mode = PERSIST` délibéré pour les sidecars (SqliteDatabaseSecurity.java:132-149) ; `KEEP_ALL_PUBLISHED` (PublishedHistoryRetentionPolicy.java:3) : croissance de la base par publication assumée, bornée par le budget M19 de 128 Mio par publication large (M19FullPublishPerformanceGate.java:57).

**Impact** — Aucun ; rappelle que la croissance monotone de la base et le mode de journal sont des décisions, pas des défauts.

**Action** — Aucune.

**Vérification du 19/12** (`be16d585`) — **Tient**. Le sprint 5 (#687) a resserré d'autres lectures en nombre fixe de requêtes ; les sites cités restent en place et l'écriture de traçabilité est en lots.

*Preuve* — SqliteSnapshotBusinessContentReader.java:57-345 : requêtes préparées à plat, aucune requête dans une boucle de lignes ; SqliteTraceabilityStore.java:382-445 putBatchInternal → une lecture de définitions puis trois PreparedStatement en SlicedBatch ; pagination LIMIT ? OFFSET ? ordonnée (SqlitePolicyPackStore.java:49-50, SqliteSyncStateStore.java:43-44, SqliteChangeLifecycleMutationStore.java:45) ; LocalSourceInventoryScanner.java:251, 277, 392 (bornes profondeur/fichiers) ; SqliteDatabaseSecurity.java:139-144 `PRAGMA journal_mode = PERSIST` ; PublishedHistoryRetentionPolicy.java:5 KEEP_ALL_PUBLISHED ; M19FullPublishPerformanceGate.java:77, 140 budget 128 Mio.

*Test* — M19FullPublishPerformanceGate (lane nocturne, hors clean verify) ; tests de nombre de requêtes des changements archivés du 18/12 (non rejoués)

*Réserve* — Nombre de requêtes non rejoué sur une base réelle : vérifié par lecture du code.

### AUD-DEP-39 — Info : hors Reactor et du scanner Sonar, toutes les dépendances et tous les outils de build vérifiés sont à la dernière version GA publiée au 17/11/2026

**Sévérité** Info · **Axes** Dépendances · **Effort** S · **Hors sprint (Info)** · **Statut** Ne tient plus

**Preuve** — pom.xml:49-65 comparé aux maven-metadata.xml de repo1.maven.org : jackson-bom 3.3.0 (release 3.3.0, 08/11/2026), sqlite-jdbc 3.54.1.0 (dernière release GitHub, 29/10), slf4j-api 2.0.20 (au-delà : 2.1.0-alpha1), junit-bom 6.1.3 (au-delà : 6.2.0-M1), archunit 1.5.1, jacoco 0.8.16, surefire 3.6.1, cyclonedx 2.9.3, dependency-check 13.0.0 (dernière release, 03/08/2026). Maven 3.10.1 (maven.apache.org/docs/history.html, 11/11/2026) et wrapper 3.3.4 avec distributionSha256Sum (.mvn/wrapper/maven-wrapper.properties:1-4). Inno Setup 7.0.2 téléchargé avec SHA-256 épinglé (distribution/ensure-inno-setup.ps1:11-14, :114-116). mcp-sdk 2.1.0 a un successeur 2.2.0 : voir AUD-DEP-31.

**Impact** — Rien à corriger : à ne pas « mettre à jour » par réflexe vers une pré-version (Maven 4.0.0-rc-7, compiler 4.0.0-beta-5, junit 6.2.0-M1).

**Action** — Aucune.

**Vérification du 19/12** (`be16d585`) — **Ne tient plus**. pom.xml n'a pas bougé sur les versions vérifiées par l'audit (jackson 3.3.0, sqlite-jdbc 3.54.1.0, dependency-check 13.0.0, surefire 3.6.1, Maven 3.10.1) ; reactor-bom passe de 2024.0.18 à 2025.0.9 et spotbugs/pitest sont ajoutés. Pendant ce temps, plusieurs GA sont sorties, dont une avec correctifs de sécurité.

*Preuve* — pom.xml (be16d585) : jackson.version 3.3.0, sqlite-jdbc.version 3.54.1.0, maven.surefire.plugin.version 3.6.1, dependency-check.maven.plugin.version 13.0.0 ; .mvn/wrapper/maven-wrapper.properties:3 apache-maven-3.10.1. Relevés web : tools/jackson/jackson-bom 3.3.1 publié le 13/12/2026 (repo1.maven.org), qui corrige CVE-2026-142546 (jackson-databind 3.0.0–3.3.0, DoS sur désérialisation polymorphe As.PROPERTY, CVSS v3 5.9 / v4 8.2, publié le 15/12/2026, mend.io) et CVE-2026-142547 / GHSA-qfgh-52x5-cx93 (jackson-core 3.0.0–3.3.0, collisions de hachage ByteQuadsCanonicalizer sur entrée octets, CVSS 5.3, publié le 15/12/2026, osv.dev) ; org.xerial:sqlite-jdbc 3.55.0.0 (09/12/2026, SQLite 3.55.0) ; dependency-check-maven 13.1.0 (13/12/2026) ; maven-surefire-plugin 3.7.0 (10/12/2026) ; Maven 3.10.3 (07/12/2026, maven.apache.org/docs/history.html). Toujours à jour : junit 6.1.3 (6.2.0 encore en milestone), archunit 1.5.1, jacoco 0.8.16, slf4j 2.0.20, maven-compiler 3.16.0, cyclonedx 2.9.3, spotbugs-maven-plugin 4.10.5.0 (copie d'octobre). mcp-sdk 2.1.0 → 2.2.0 relève d'AUD-DEP-31. Non vérifiés (pages inaccessibles) : reactor-bom 2025.0.x, maven-wrapper, sonar-maven-plugin, pitest, enforcer/jar/shade/dependency.

*Test* — D2RepositoryHardeningArchitectureTest#dependencyAndQualityBaselineIsPinned (épingle 3.3.0, 3.54.1.0 et 13.0.0 : elle ne signale pas l'écart, elle impose qu'un bump touche aussi ce test)

*Réserve* — Ne tient plus depuis le 13/12/2026 : Jackson 3.3.1 corrige trois avis qui visent 3.3.0. Suivi comme AUD-DEP-42. Exposition MORPHEUS aux deux avis Jackson : aucune annotation @JsonTypeInfo/@JsonSubTypes dans les sources principales (CVE-2026-142546 n'est atteignable que par les types polymorphes du SDK MCP) ; GHSA-qfgh vise l'analyse d'octets, ce que fait MorpheusHttpRequestDecoder.java:86 (`mapper.readValue(body, type)` sur un byte[] borné à 64 Kio). Atteignable, borné, non démontré exploitable. Le dépassement du seuil CVSS 7.0 de security.yml dépend de la version CVSS que retient Dependency-Check : non vérifié.

*Écart avec le suivi* — Le suivi ne déclarait rien (constat Info) ; l'état « tout est à la dernière GA » est périmé depuis le 07/12/2026.

### AUD-DEP-40 — Info : les 3 suppressions Dependency-Check tiennent : bornées à un purl ou à un fichier, justifiées, et CVE-2026-119586 vise bien le shell sqlite3 que MORPHEUS ne livre pas

**Sévérité** Info · **Axes** Dépendances, Sécurité · **Effort** S · **Hors sprint (Info)** · **Statut** Tient

**Preuve** — config/dependency-check-suppressions.xml:3-46 (3 règles, égal à config/dependency-check-suppression-ratchets.properties `suppressedDetections=3`). La version 1.2.2 des purl est liée à la version du POM par DependencyCheckSuppressionContractTest.java:466-473. CVE-2026-119586 est publiée (Red Hat bug 2565587 : « Arbitrary command execution via .recover command ») ; la règle ne la supprime que sur les natives extraites de sqlite-jdbc (filePath, ligne 34).

**Impact** — Rien à corriger ; la règle CVE-2026-119586 est à retirer quand le NVD ou un pilote ultérieur la lève, comme sa note le dit.

**Action** — Aucune.

**Vérification du 22/12** (`a8b7530b`) — **Tient**. Aucun : config/dependency-check-suppressions.xml est identique (3 règles), la clé de cliquet aussi.

*Preuve* — config/dependency-check-suppressions.xml:3-48 : faux positif CPE sqlite sur morpheus-store-sqlite@1.2.2 (base=true), CVE-2026-119586 bornée par filePath aux natives extraites de sqlite-jdbc (base=true), faux positif github:cli sur morpheus-cli@1.2.2 ; config/dependency-check-suppression-ratchets.properties suppressedDetections=3 ; le lien purl ↔ version du POM et le pilote sqlite-jdbc sont lus par DependencyCheckSuppressionContractTest.java:566-576 (reactor()).

*Test* — DependencyCheckSuppressionContractTest#theSuppressionFileOfTheRevisionHoldsToTheContract, #theDetectionsTheFileSwitchesOffAreExactlyTheTableAndTheTableHoldsTheSizeItsRatchetAllows, #aPackageUrlLeftAtAnotherVersionThanTheReactorIsRefusedNamingBoth

*Réserve* — Les trois règles restent bornées et justifiées, mais celle de CVE-2026-119586 ne sert plus depuis le passage à sqlite-jdbc 3.55.0.0 (PR #694) : voir AUD-DEP-43.
