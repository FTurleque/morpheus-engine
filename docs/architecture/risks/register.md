# Registre des risques et de la dette — MORPHEUS ENGINE

> Synthèse opérationnelle de [§11](../arc42/11-risques-dette.md).
> Ce registre décrit l'état de `main`. Les versions publiées sont dans les
> [notes de version](../../user/release-notes/) et leurs preuves dans les [validations](../../project/validation/README.md).
>
> **P** = probabilité, **I** = impact, **E** = exposition = P × I ; échelle 1 à 3.
>
> L'état d'une entrée se lit à sa place : une ligne du premier tableau de « Risques techniques » ou de « Dette
> technique / documentaire » est ouverte, un identifiant cité entre accents graves dans un en-tête `###` de
> requalification qui le dit position est une position, toute autre mention est close. Clore une entrée, c'est retirer
> sa ligne du tableau. Un workflow ne renvoie qu'à une entrée ouverte ou à une position, et une ligne gardée au tableau
> dont l'en-tête de détail dit « clos » est refusée : `RiskRegisterReferencesTest` le tient.

---

## Risques techniques

| ID | Risque | P | I | E | Mitigation actuelle | Révision |
|----|--------|:-:|:-:|:-:|---------------------|----------|
| RT-01 | Concurrence SQLite si le mode remote devient fortement multi-écrivain | 2 | 3 | **6** | `journal_mode=PERSIST`, busy timeout, transactions bornées, une connexion physique scopée par opération API/Query/CLI, leases, réservation persistante atomique des séquences de version, index d'unicité, backups ; **observabilité de contention** (`sqlite.contention.*`, `sqlite.transaction.duration`) et tests de stress multi-écrivain | Si le profil d'usage remote évolue |
| RT-02 | Rollback applicatif après migration de schéma | 2 | 3 | **6** | Migrations forward-only, checksums, refus des schémas futurs, backup/restore offline | À chaque évolution de schéma |
| RT-03 | Limites de `jdk.httpserver` sous forte charge | 2 | 2 | **4** | Concurrence remote bornée, timeouts/budgets et inventaires filesystem bornés ; **harnais de charge reproductible** (`MorpheusRemoteLoadProfileTest`) et **critères objectifs de remplacement** documentés — mesurer avant substitution | Lors de load tests représentatifs |
| RT-04 | Breaking change MCP SDK / clients MCP | 2 | 2 | **4** | Version épinglée, tests de contrat, budgets de frames/queues, cancellation serveur, cleanup fail-closed et diagnostics redacted | À chaque upgrade MCP |
| RT-05 | Provider externe malformé, bloquant ou non fiable | 2 | 2 | **4** | Discovery metadata-only sans symlink avec revalidation d'identité avant/après lecture, activation explicite, SHA-256 obligatoire en remote, staging vérifié, budgets d'ingestion et environnement enfant minimisé | À chaque évolution du Provider SDK |
| RT-13 | Le gate CVE dépend du NVD pour rafraîchir sa base : ses deux sources, l'API avec `NVD_API_KEY` et les flux de données JSON 2.0, sont publiées par le même service | 1 | 2 | **2** | Deux sources indépendantes de la clé l'une de l'autre (les flux ne demandent pas de clé et ne passent pas par le client API), sentinelle de fraîcheur fail-closed (`STALE_DATABASE` à 72 h), annotation `REFRESHED_FROM_DATA_FEED` quand la clé ne sert plus, alerte `REFRESH_KEY_UNUSABLE` quand les flux échouent aussi, alerte `REFRESH_OVERDUE` aux deux tiers du budget, rotation annuelle documentée dans [COLD_START_RECOVERY](../../developer/COLD_START_RECOVERY.md). **Risque résiduel accepté** par le mainteneur le 2026-12-27 : pas de troisième source | À chaque changement de version de Dependency-Check ou du format des flux du NVD, et à chaque rotation de la clé |
| RT-12 | Peer MCP externe MINOS/NEXUS compromis | 2 | 2 | **4** | JAR optionnel/pinnable, environnement hérité réduit à une allowlist, descendants observés et terminés, frames/queues bornées, stderr et exceptions peer redacted ; la frontière n'est pas une sandbox OS | À chaque évolution du transport MCP |
| RT-14 | Distribution Windows non signée : Windows présente l'installeur et le lanceur comme venant d'un éditeur inconnu, et l'utilisateur n'a aucun moyen natif de distinguer l'installeur officiel d'un substitut | 3 | 2 | **6** | Somme SHA-256 et attestation de provenance publiées avec chaque binaire ; la qualification refuse dès maintenant une signature invalide, non approuvée, d'un autre éditeur ou sans horodatage ; chemin de signature exercé chaque nuit avec une identité d'essai jetable ; `distribution/windows/authenticode-signing.properties` ne déclare encore ni éditeur ni version de base. **Risque accepté** par le mainteneur le 2026-10-31 : les releases restent non signées tant qu'aucun certificat gratuit n'est accessible | Si un certificat de signature sans coût devient accessible : la voie gratuite pour l'open source (SignPath Foundation) exige une licence approuvée par l'OSI, que la licence propriétaire de MORPHEUS n'est pas |
| RT-15 | Expiration ou révocation du certificat de signature entre deux releases : le build de la release suivante échoue à l'étape de signature, le jour du tag. La répétition nocturne ne détient pas l'identité de release et ne peut pas le voir | 2 | 2 | **4** | Échec nommé (`WINDOWS_SIGNING_FAILED`) avant toute publication ; toute signature est horodatée, donc un binaire déjà publié reste vérifiable après l'expiration ; l'échéance du certificat est suivie par le mainteneur | À chaque renouvellement du certificat |
| RT-06 | Diagnostic runtime limité : par défaut, aucun fichier de journal n'est écrit | 2 | 2 | **4** | Health/metrics, erreurs structurées, diagnostics MCP sanitizés ; journal opérationnel borné et expurgé, écrit dans un fichier quand `MORPHEUS_OPERATIONAL_LOGS=file` ([ADR-0146](../adr/BE-0146-journal-operationnel-slf4j-et-fichier-borne.md)) ; préserver stdout MCP | Permanent |
| RT-09 | Drift documentaire entre sources historiques et HEAD | 2 | 2 | **4** | Hiérarchie des sources, version produit non recopiée dans le dossier d'architecture, guides actifs réconciliés et contrats d'architecture sur les invariants CI | À chaque release/hardening |
| RT-07 | Auth remote sans SSO/LDAP | 1 | 2 | **2** | Bearer auth + RBAC, mutations inter-processus sérialisées, live reload, audit secret-free roulant borné ; mot de passe TLS résolu tardivement en `char[]` et jamais retenu dans les options de lancement | Si besoin entreprise démontré |
| RT-08 | macOS non qualifié | 2 | 1 | **2** | Support officiel Windows + Linux uniquement ; lane `macos-smoke` **advisory** (`continue-on-error`) de `nightly.yml`, sur cadence quotidienne bornée et non par pull request, qui exécute le reactor complet et publie les faits système observés — observation, pas qualification | Si support macOS décidé |

### RT-13 — le gate CVE dépend du NVD pour rafraîchir sa base (constaté le 09/09/2026, ouvert)

> **Ouvert, réduit.** La base Dependency-Check se rafraîchit par **deux sources** sur une branche épinglée à 13.1.0 :
> l'API du NVD avec `NVD_API_KEY`, puis, chaque fois que celle-ci n'a pas rafraîchi la base (clé absente, refusée ou
> panne de l'API), les flux de données CVE JSON 2.0 que le NVD publie
> (`https://nvd.nist.gov/feeds/json/cve/2.0/nvdcve-2.0-{0}.json.gz`, variable `NVD_DATAFEED_URL` de `security.yml`).
> Les flux ne demandent pas de clé et passent par le chemin *data feed* de Dependency-Check, qui n'atteint pas le
> client API que l'amont cassait en 13.0.0 ([#8715](https://github.com/dependency-check/DependencyCheck/issues/8715)). Une clé
> perdue ne fait donc plus échouer le gate. Le risque qui reste est que les deux sources viennent du même service : une
> panne du NVD plus longue que le budget de 72 h arrête chaque scan en `STALE_DATABASE`, ce qui est voulu.
>
> **Risque résiduel accepté** par le mainteneur le 27/12/2026. Les sources restent ces deux-là : la mise à jour anonyme
> par l'API interroge le même service et ne protégerait pas de sa panne. La sortie 2 de l'analyse du 09/09/2026
> ci-dessous, qui la remettait en service, n'est donc pas retenue, bien que le correctif amont #8716 soit dans la
> version épinglée. `DependencyCheckWorkflowContractTest` refuse une autre source dans `security.yml`. L'entrée reste
> ouverte pour la surveillance et la rotation de la clé.
>
> **État de la clé.** La clé en service a été posée et activée le 11/11/2026, après le refus de la précédente par
> le NVD (« Invalid API Key ») sur chaque `schedule` de `main` du 06/11/2026 (run `42162196141`) au 11/11/2026 (run
> `42958923568`). Elle est acceptée depuis :
>
> | Branche | Dependency-Check | Run | Constat |
> |---|---|---|---|
> | `main` | 13.0.0 | `43108324489` (`workflow_dispatch`, 11/11/2026) | `obtained via NVD API key refresh: 0h 00m old` ; le scan qui suit échoue sur `sqlite-jdbc` 3.53.4.0, une détection, pas un défaut de la clé |
> | `develop` | 13.0.0 | `43109249424` (`workflow_dispatch`, 11/11/2026) | `obtained via NVD API key refresh: 0h 00m old`, run vert |
>
> Prochaine rotation au plus tard le **11/11/2027** ; procédure, détenteur et vérification dans
> [COLD_START_RECOVERY §2](../../developer/COLD_START_RECOVERY.md).
>
> **Second chemin.** Exécuté avec Dependency-Check 13.0.0, sans clé, le 28/10/2026 (`update-only` avec
> `-DnvdDatafeedUrl`, voir le relevé d'audit du jour) ; `security.yml` l'essaie après chaque échec du chemin par clé et
> écrit alors la sentinelle `via NVD data feed refresh`. `scripts/tests/test_trusted_update_step.py` exécute l'étape
> sur chaque issue des deux sources.
>
> **Surveillance.** Un run renouvelé par les seuls flux porte l'annotation
> `MORPHEUS_DEPENDENCY_CHECK_REFRESH=REFRESHED_FROM_DATA_FEED`, qui nomme la raison pour laquelle la clé n'a pas servi.
> Quand les deux sources échouent, une clé refusée ou absente lève `MORPHEUS_DEPENDENCY_CHECK_ALERT=REFRESH_KEY_UNUSABLE`
> dès le premier run qui le constate ; sinon `MORPHEUS_DEPENDENCY_CHECK_ALERT=REFRESH_OVERDUE` part aux deux tiers du
> budget. Les deux alertes font échouer le job « Dependency-Check refresh alert », hors des checks requis.
>
> **Ce qu'une base neuve change.** Une base construite de zéro par Dependency-Check 13.0.0, mesurée le 28/10/2026
> avec les flux, classe `cpe:/a:sqlite:sqlite` dans l'écosystème natif ; la base de longue date du CI ne le fait pas.
> Deux identifications en dépendent. `morpheus-store-sqlite` n'est plus associé à tort à SQLite : sa règle de
> suppression porte `base="true"` (`config/dependency-check-suppressions.xml`), pour qu'une base neuve ne fasse pas
> échouer le scan par une règle inutilisée. Et le JAR `sqlite-jdbc`, dépendance Java, n'est plus associé au SQLite natif
> qu'il embarque : l'analyseur CPE écarte un CPE d'un autre écosystème que la dépendance, et une preuve `sqlite` ajoutée
> au JAR n'y change rien, il en porte déjà par ses noms de paquets.
>
> **Le rattachement au moteur SQLite.** Il ne dépend plus de l'histoire de la base. `config/dependency-check-hints.xml`,
> chargé par les profils `d2-security` et `d2-security-tests`, donne le vendeur et le produit `sqlite` et la version du
> pilote aux bibliothèques natives que Dependency-Check extrait du JAR (`sqlite-jdbc-<version>.jar: sqlitejdbc.dll`),
> qui ne sont pas des dépendances Java. L'étape « Verify that sqlite-jdbc is identified as the SQLite engine it embeds »
> de `security.yml` lit le rapport produit après les deux scans et échoue sur
> `MORPHEUS_DEPENDENCY_CHECK_FAILURE=SQLITE_ENGINE_NOT_IDENTIFIED` quand ni le JAR ni une bibliothèque extraite ne porte
> `cpe:2.3:a:sqlite:sqlite:<version du pilote>` (`scripts/check-dependency-check-sqlite-identification.py`, exécuté par
> `scripts/tests/test_check_dependency_check_sqlite_identification.py`). `DependencyCheckWorkflowContractTest` épingle
> l'indice, son câblage, la version égale à `<sqlite-jdbc.version>` et l'étape. Mesuré le 03/11/2026 sur un poste de
> développement, contre la base construite par les flux le 28/10/2026 : sans l'indice, le rapport produit ne porte aucun
> identifiant `sqlite:sqlite` ; avec lui, la bibliothèque extraite porte `cpe:2.3:a:sqlite:sqlite:3.53.4.0`, et le scan
> passe. Le rapport du CI du 28/10/2026, base de longue date et sans indice, porte cet identifiant sur le JAR, et la
> vérification l'accepte. Sur la base du CI rafraîchie par les flux le 03/11/2026 (run `41718895786`), l'indice fait
> apparaître sur la bibliothèque extraite de `sqlite-jdbc` 3.53.4.0 les CVE de SQLite antérieures à 3.54.0, dont quatre
> au-dessus du seuil : le pilote passe à 3.54.1.0, qui embarque SQLite 3.54.1. Seule CVE-2026-119586 vise encore cette
> version ; elle porte sur l'outil `sqlite3` en ligne de commande, que le pilote n'embarque pas. L'avis s'arrête à SQLite
> 3.54.1 et le pilote livré (`<sqlite-jdbc.version>` du POM racine) est plus récent : aucune règle de
> `config/dependency-check-suppressions.xml` ne nomme cette CVE, donc le scan la signale si elle réapparaît.
>
> Le texte ci-dessous est l'analyse du 09/09/2026, conservée telle quelle : elle date d'avant le second chemin.

Ce risque n'est pas une hypothèse : c'est une panne **datée**, qui se déclenchera environ
**72 heures après la promotion de 1.2.1 sur `main`**, et qu'aucune modification de workflow ne peut
éviter. Il est enregistré ici parce que sa résolution appartient au propriétaire du dépôt, pas au code.

Constats du 09/09/2026, vérifiés sur le dépôt et non recopiés :

- `NVD_API_KEY` **n'est pas configuré**. `gh api repos/FTurleque/morpheus-engine/actions/secrets` ne
  retourne que `SONAR_TOKEN` ; il n'existe ni secret d'organisation (le dépôt appartient à un compte
  utilisateur) ni environnement GitHub.
- Le job planifié quotidien **réussit** — dernière exécution `34311308046`, 09/09/2026 04:31 UTC — mais il
  s'exécute sur `main`. Un déclencheur `schedule` est toujours dispatché sur la branche par défaut : le
  filtre `branches: [main, develop]` ne s'applique qu'à `push` et `pull_request` et n'a aucun effet ici.
- `main` épingle encore Dependency-Check **12.2.2**, dont la mise à jour anonyme fonctionne (`3 788`
  enregistrements, 210 s dans ce run) et dont l'étape de sauvegarde de cache est inconditionnelle. C'est
  **cette** exécution qui alimente le cache que toutes les pull requests de `develop` restaurent via la
  `restore-key` `dependency-check-v12-trusted-`.
- `develop` épingle **13.0.0**, dont la mise à jour anonyme est cassée en amont
  ([issue #8715](https://github.com/dependency-check/DependencyCheck/issues/8715)). Le correctif #8716 est
  mergé mais jalonné **13.0.1**, qui n'est pas publiée : la dernière release est 13.0.0 du 03/08/2026.

Enchaînement une fois 1.2.1 promue : le workflow de `main` devient celui de `develop`, la branche de repli
s'active, elle ne rafraîchit rien, et l'étape de sauvegarde est conditionnée à
`steps.dependency-check-update.outputs.updated == 'true'` — donc plus aucun cache n'est publié. Le dernier
cache `v12` cesse de vieillir sous surveillance et franchit `DEPENDENCY_CHECK_MAX_CACHE_AGE_HOURS: 72`.
À partir de là, le job planifié **et chaque pull request** échouent, sur un motif qui n'est pas une
vulnérabilité.

Ce qui a été fait le 09/09/2026 (PR #299), et ce que ça ne fait pas : la panne devient **visible avant de se
produire** — âge du cache, marge restante et voie d'obtention publiés dans le résumé de job, alerte aux deux
tiers du budget, motif d'échec nommé `STALE_DATABASE` et distingué de `VULNERABILITY_THRESHOLD_EXCEEDED`.
**Aucune de ces améliorations ne remplace le secret manquant.** Elles transforment une falaise en pente ; elles
ne rafraîchissent pas la base.

#### Ce que la première mesure a réellement montré (corrigé le 09/09/2026)

Le premier rapport de fraîcheur a annoncé une base à **54 h, 75 % du budget consommé**, alors que le job
planifié avait réussi 15 h plus tôt. Les deux chiffres ne pouvaient pas être vrais ensemble, et c'est le
rapport qui avait tort. **Cette valeur était un artefact de mesure, pas un âge.** Trois constats, tous
vérifiés sur les artefacts et non déduits :

- La sonde lisait `stat -c %Y` sur le fichier retourné par `find … -print -quit`, c'est-à-dire **le premier
  fichier que la marche du système de fichiers croisait** — ni la base, ni le plus récent.
- `actions/cache` restaure via tar, qui **préserve les mtimes**. Même en visant le bon fichier, la date lue
  est celle de la dernière écriture par Dependency-Check, pas celle de la restauration ; et un `update-only`
  incrémental qui ne réécrit rien laisse un mtime ancien sur une base courante.
- Aucun de ces mécanismes ne mesurait la seule chose qui compte : **quand le flux de vulnérabilités a
  réellement été renouvelé**.

Conséquence pour l'appréciation du risque : **un job planifié vert sur `main` n'a jamais prouvé que la base
scannée par `develop` était fraîche.** Il prouvait qu'un rafraîchissement avait réussi sur `main` ; rien, dans
la chaîne, ne datait la base que `develop` restaurait. RT-13 restait donc juste sur le fond — il n'y a pas de
source de rafraîchissement propre à `develop` — mais l'instrumentation censée le surveiller ne le surveillait
pas.

#### Ce qui n'était **pas** un défaut : le repli de clé `v12`

L'audit soupçonnait que la `restore-key` `dependency-check-v12-trusted-` faisait scanner `develop` (13.0.0)
avec une base écrite par 12.2.2, et que la version dans la clé existait précisément pour l'empêcher. **Mesuré,
ce n'est pas le cas** :

- 12.2.2 et 13.0.0 déclarent tous deux `data.version=5.6` dans le `dependencycheck.properties` de
  `dependency-check-core`, et livrent des `data/initialize.sql` et `data/dbStatements.properties`
  **identiques octet pour octet**. Le changement de schéma amont a eu lieu **à 12.2.2**, pas à 13.0.0 — les
  notes de version 13.0.0 le disent explicitement (« highlighting 12.2.2 DB schema change »).
- `DatabaseManager#ensureSchemaVersion` vérifie le schéma **à chaque ouverture de connexion**. Sous
  `-DautoUpdate=false`, que tous les scans MORPHEUS passent, une base d'un autre schéma fait lever
  `DatabaseException` au lieu d'être migrée silencieusement. La compatibilité est donc **déjà fail-closed**,
  au seul endroit qui peut la connaître.

La version du plugin dans la clé de cache mesurait donc la mauvaise variable : trop stricte (elle orphelinait
une base parfaitement lisible à chaque bump de routine) et sans rapport avec ce qu'elle prétendait garantir.
La clé est désormais construite sur la **version de schéma** (`<dependency-check.data.version>` du POM
racine), et il n'y a plus de repli : un changement de schéma produit une clé différente, aucun `hit`, et un
démarrage à froid honnête — qui est de toute façon le seul résultat qu'un repli aurait pu produire, puisque
l'analyseur aurait refusé la base.

#### Correctif du 09/09/2026 — la fraîcheur est un fait, plus une déduction

Un **sentinelle horodaté** (`dependency-check-refresh.sentinel`) est écrit dans le répertoire de données
**uniquement** par un rafraîchissement réussi, avant toute publication de cache, et voyage avec le cache. Il
porte l'epoch du rafraîchissement, la **version de schéma** (divergence = refus) et la **version du plugin**
qui l'a écrit (divergence = signalée, jamais fatale — 12.2.2 et 13.0.0 écrivent le même schéma, donc la
réutilisation croisée est correcte et doit être *visible*, pas interdite). Plus aucune lecture de fraîcheur ne
passe par un mtime.

**Un cache restauré sans sentinelle est traité comme périmé**, jamais comme frais : son âge est *inconnu*, et
la règle tri-state de ce dépôt (ADR-0119, ADR-0093) interdit de convertir `UNKNOWN` en `PASS`.
`DependencyCheckWorkflowContractTest` verrouille les cinq points.

**Effet attendu et assumé de ce correctif :** le premier scan qui suit ne trouvera ni cache à la nouvelle clé,
ni sentinelle dans l'ancien, et **refusera** — `STALE_DATABASE`. Ce n'est pas une régression : c'est la
première mesure honnête. Elle se résorbe dès qu'un événement de confiance écrit une sentinelle, c'est-à-dire
au premier `schedule`/`workflow_dispatch` exécuté sur `main` **après** que ce correctif y soit promu (12.2.2 y
rafraîchit encore anonymement), ou immédiatement si `NVD_API_KEY` est configuré. Ne **pas** relâcher le gate
pour raccourcir cette fenêtre.

Trois sorties possibles, par ordre de préférence :

1. **Configurer `NVD_API_KEY`** (clé gratuite auprès du NIST) — **retenue, en service depuis le 22/09/2026**.
   Elle restaure un vrai rafraîchissement mais reste une source unique : elle ne clôt pas RT-13.
2. Attendre la publication de **13.0.1** et bumper le pin — remet la mise à jour anonyme en service comme
   secours de la clé, et clôt RT-13 ; la date de publication n'est pas maîtrisée.
3. Revenir à **12.2.2**. Réévalué le 09/09/2026 avec les deux vérifications qu'exige un tel retour, et
   **écarté sur la première** :
   - *Aucune déficience corrigée par 13.0.0 ?* **Faux.** 13.0.0 contient
     [#8509](https://github.com/dependency-check/DependencyCheck/pull/8509) (« use more conservative CPE 22
     prefix suppression syntax **to avoid false negatives** ») et
     [#8548](https://github.com/dependency-check/DependencyCheck/pull/8548), qui resserrent le *matching* des
     suppressions CPE 2.2. Redescendre en 12.2.2 réintroduirait une classe de **faux négatifs de suppression**
     dans le gate dont la raison d'être est précisément de ne pas en avoir — et ce dépôt exécute
     `failBuildOnUnusedSuppressionRule`, dont la sémantique dépend de ce même *matching*. Échanger une gêne
     d'exploitation contre un angle mort de détection est le mauvais sens de l'échange.
   - *Aucune configuration `d2-security` dépendante de 13.0.0 ?* **Vrai, vérifié** : les douze paramètres
     configurés par les profils `d2-security` et `d2-security-tests` (`failBuildOnCVSS`, `junitFailOnCVSS`,
     `failBuildOnUnusedSuppressionRule`, `skipTestScope`, `prettyPrint`, `format`, `suppressionFiles`,
     `outputDirectory`, `failOnError`, `dataDirectory`, `autoUpdate`, `nvdApiKeyEnvironmentVariable`) existent
     tous dans le `plugin.xml` de 12.2.2. Ce critère-là ne bloquait pas ; le premier bloque.

   S'y ajoute que le retour n'était pas nécessaire au problème de cache : le schéma étant identique
   (voir ci-dessus), `develop` scanne déjà avec le *matching* de 13.0.0 une base rafraîchie par 12.2.2, ce qui
   est la meilleure des deux combinaisons et non un compromis. Enfin
   `D2RepositoryHardeningArchitectureTest#dependencyAndQualityBaselineIsPinned` épingle 13.0.0 textuellement.

Ne **pas** relâcher `DEPENDENCY_CHECK_MAX_CACHE_AGE_HOURS` pour faire disparaître le symptôme : une base plus
vieille est une base moins fiable, et le problème est le rafraîchissement, pas le seuil.

### Risques de gouvernance résolus le 27/08/2026

Les anciens risques `RT-10` (promotion stable sans ruleset complet) et `RT-11` (push direct sur `develop`) ne sont plus actifs : le ruleset **Protect main** protège `main`, seule branche longue, exige une pull request, la résolution des conversations, les checks exact-head Linux/Windows, Dependency-Check et CodeQL, et interdit suppression/non-fast-forward sans bypass.

Ils restent traçables dans l'historique Git et les issues #154/#166, mais ne doivent plus être présentés comme risques ouverts.

---

## Dette technique / documentaire

| ID | Dette | Domaine | Priorité | Action |
|----|-------|---------|----------|--------|
| DT-10 | Couverture historique globale encore modeste malgré un changed-code gate strict | Qualité | **Moyenne** | Ratchets M21 actifs à `5079 / 2417 / 1539`, couverture `92,9% / 81,4%` agrégée et `91,4% / 78,3%` par module. Un ratchet ne monte que dans le plafond qualifié de son échelle, dont les preuves Linux et Windows sont dans `config/coverage-qualification/`. Les deux échelles et leurs deux clés se traitent séparément. Mesures passées : [requalifications de couverture](../../project/history/REQUALIFICATIONS_COUVERTURE.md) et [texte antérieur de cette ligne](../../project/history/DETTES_ET_RISQUES_CLOS.md) |
| DT-19 | Interdits textuels de type sans intention écrite (`assertFalse(source.contains("UnType"))` sans message) : leur échec ne dit pas si c'est la mention ou la dépendance qui est refusée | Gouvernance des tests | Basse | Compteur : `UNEXPLAINED_TYPE_BAN_CEILING` dans `EnforcementMechanismAccountingTest`, égal à la mesure : la famille est vide et le plafond vaut 0, donc un interdit de type écrit sans message fait échouer le build. Un interdit dont la cible ne déclare aucune constante inlinable s'écrit en règle ArchUnit ; les autres portent leur message d'intention. La composition se lit dans `morpheus-architecture-tests/target/enforcement-composition-summary.txt` ; aucun chiffre n'est recopié ici |

`DT-10` et `DT-19` dépendent du seul dépôt : la première avance par la remontée des ratchets, la seconde par chaque
interdit textuel de type qui reçoit son intention et baisse son plafond.

### Dettes closes

Le récit complet de chaque clôture et ses mesures sont dans le [relevé des dettes closes](../../project/history/DETTES_ET_RISQUES_CLOS.md).

| Dette | Close le | Ce qui la clôt | Ce qui la rouvrirait |
|---|---|---|---|
| `DT-01` — statuts périmés de documents vivants | 16/09/2026 | les documents vivants sont corrigés, les documents de cadrage C0 portent une notice historique | un document vivant qui annonce comme attendu un état déjà atteint |
| `DT-03` — gates de performance introuvables depuis arc42 | 16/09/2026 | [§10.3](../arc42/10-exigences-qualite.md) nomme les gates M19 et leur contrat de fixture | un gate de performance ajouté sans y être nommé |
| `DT-06`, `DT-09` — protection des branches | 27/08/2026 | le ruleset GitHub | — |
| `DT-11` — workflow de release attestée jamais exercé par une vraie release | 16/10/2026 | `v1.2.1` est publiée par ce workflow et [qualifiée](../../project/validation/VALIDATION_RELEASE_1.2.1.md) ; l'issue 185 est close | une release publiée que `scripts/verify-release-provenance` refuse |
| `DT-14` — workflows historiques M9 à M12 | 11/09/2026 | les quatre workflows sont supprimés, et un test refuse leur retour | — |
| `DT-15` — frontière transport/JSON des routeurs HTTP | 15/09/2026 | `HttpRoutesTransportBoundaryArchitectureTest` | — |
| `DT-16` — lecture de requête dupliquée par quatre routeurs | 15/09/2026 | ils lisent par le `MorpheusHttpRequestDecoder` du serveur | — |
| `DT-17` — enveloppe de réponse dupliquée par quatre routeurs | 16/09/2026 | ils écrivent par le `MorpheusHttpResponseWriter` du serveur | un routeur qui écrit une réponse hors de ce writer |
| `DT-18` — transport réseau dans l'application | 28/10/2026 | le manifeste de mise à jour est lu par le port `UpdateManifestSource` ([ADR-0150](../adr/ARCH-0150-ce-que-le-coeur-applicatif-peut-toucher.md)) | une classe de l'application qui atteint le réseau |

Les constats F-11 (ratchets de comptage) et F-12 (parseur non couvert, taille des classes) de l'audit du 09/09/2026 sont
clos depuis le 11/09/2026 ; leur analyse est dans le même relevé.

### Requalification du 22/09/2026 — `DT-13` est une position, pas une dette

`DT-13` décrivait la double exécution de `ci.yml` sur un même commit quand une PR de promotion `develop -> main` restait
ouverte. Le coût était accepté. La position est close : aucune PR de promotion n'existe, toute pull request vise `main`,
et la garde de couverture des lignes modifiées `origin/main...HEAD` tourne sur chacune. Les mesures et les conditions de
réouverture de l'époque sont dans le [relevé des dettes closes](../../project/history/DETTES_ET_RISQUES_CLOS.md).

### Requalifications du 16/09/2026 — `DT-04`, `DT-05`, `DT-12` sont des positions, pas des dettes

Ces trois lignes décrivaient des **positions tenues**. Les garder dans un tableau de dette suggérait qu'on
avait l'intention d'en sortir, ce qui était faux pour les trois. Chacune part là où elle appartient, avec
l'événement qui la rouvrira — une requalification qui ne nomme pas cet événement est une disparition, et le
prochain audit recréerait la ligne sous un autre numéro.

- **`DT-04` — SQLite unique backend persistant → [ADR-0182, point 5](../adr/DATA-0182-isoler-la-persistance-derriere-des-ports-avec-sqlite-pour-backend.md).**
  Son action se lisait « n'engager un backend alternatif qu'après besoin et ADR dédiés », c'est-à-dire *ne rien
  faire jusqu'à nouvel ordre*. Les critères de réouverture n'étaient pas à écrire : ADR-0182, point 5 les porte déjà,
  au nombre de cinq (volume ou latence hors objectifs, concurrence multi-utilisateur prioritaire, traversées
  complexes dominantes, distribution du driver problématique, mode serveur central devenu déploiement principal).
  La ligne n'a jamais décrit autre chose que cette section.
- **`DT-05` — distribution macOS absente → [arc42 §10.4](../arc42/10-exigences-qualite.md).**
  La position y est déjà écrite, documentée **et outillée** : macOS n'est pas déclaré supporté par analogie avec
  Linux, une lane `macos-smoke` **advisory** (`runs-on: macos-latest`, `continue-on-error: true`) exécute le
  reactor complet dans `nightly.yml` sur une cadence bornée, et §10.4 conclut « **observation n'est pas
  qualification** ». Vérifié le 16/09/2026 : cette lane ne publie qu'un artefact de preuve
  (`macos-smoke-evidence` — rapports surefire et profil de charge), **aucun artefact de distribution**, et la
  liste des plateformes qualifiées reste `Windows` / `Linux`. **Événement de réouverture** : une décision
  produit de supporter macOS, qui appelle alors packaging et qualification dédiés — pas la simple accumulation
  de lanes smoke vertes, que §10.4 refuse explicitement comme preuve de support.
- **`DT-12` — identités remote historiques à trois champs → [ADR-0094](../adr/SEC-0094-optional-team-remote-server-mode.md).**
  Le tableau disait lui-même que retirer le format « reste une évolution explicitement incompatible, pas un
  patch 1.2.1 » : c'est la définition d'une position. Elle est verrouillée par test, visible par
  `server identity list` et migrable par `server identity migrate-legacy`. **Événement de réouverture** : une
  version majeure qui assume la rupture, ou la constatation qu'une identité historique non expirante a servi à
  un accès non légitime — auquel cas c'est un incident, pas une dette.

### Sorties du registre technique du 16/09/2026 — `DT-07` et `DT-08` vivent dans #154

```text
DT-07  Quality Gate SonarCloud potentiellement moins strict que le gate repository
DT-08  État des alertes Dependabot / Secret Scanning non vérifiable par le connecteur
```

Ces deux lignes ne décrivaient **rien qui vive dans le dépôt**. Ce sont des réglages de comptes externes : leur
action se lisait « vérifier/activer les réglages administrateur », aucun commit ne peut les fermer, aucun test
ne peut les surveiller, et elles portaient déjà **le même numéro d'issue**, ce qui disait bien qu'elles étaient
suivies ailleurs. Le tableau porte le mot « dette **technique / documentaire** » ; une case de configuration
chez SonarCloud n'est ni l'un ni l'autre.

**Ce n'est pas « c'est réglé » — c'est « c'est suivi ailleurs », et la nuance est tout le contenu de ce
paragraphe.** Ce que le dépôt garantit **indépendamment** de tout verdict externe, et qui ne bouge pas avec
ces deux lignes : le gate de couverture des lignes modifiées (`>= 80 %` changed-line, `>= 70 %`
changed-branch, `scripts/check-diff-coverage.py`), `dependabot.yml` versionné sur les écosystèmes `maven` et
`github-actions`, OWASP Dependency-Check avec `failBuildOnCVSS = 7.0`, et CodeQL épinglé par SHA exécutant les
requêtes `security-extended`. **Événement de réouverture** : une divergence constatée entre un verdict externe
et un gate du dépôt — un Quality Gate qui passe sur un changement que le gate repository refuse, ou l'inverse.
C'est ce constat qui ferait revenir le sujet dans ce tableau, pas l'état d'une case de configuration.

---

## Correctifs issus de la passe post-audit du 04/09/2026 (A-02 à A-09)

| Constat | Traitement |
|---|---|
| **A-02** — une mutation remote bloquée retenait ses slots sans être observable, et `server/status` était admis par le sémaphore qu'il décrit : un serveur à son plafond répondait `429` à la seule question utile | status servi sur une **voie bornée dédiée** (hors budget de requêtes, toujours authentifié et autorisé) ; status expose `activePrivilegedRequests`, `maxConcurrentPrivilegedRequests`, `oldestActivePrivilegedRequestMillis`, `throttledPrivilegedRequests` ; tests adversariaux de saturation, de refus et de libération de tous les slots. **Délai amont** : la façade abandonne une écriture ou un appel ADMIN après 300 s (60 s pour une lecture) et répond `504 UPSTREAM_WRITE_TIMEOUT`, un résultat inconnu à relire avant tout nouvel essai ; le slot est rendu alors que l'opération locale peut continuer, et c'est le contrôle d'admission du serveur local qui borne ce travail ([TEAM_REMOTE_SERVER](../../user/TEAM_REMOTE_SERVER.md)) |
| **A-03** — la contention SQLite n'avait aucun signal en production ; `SqliteFailureClassifier` n'avait **aucun appelant** hors tests | compteurs process-local `sqlite.transaction.{started,committed,rolled_back}`, `sqlite.contention.{busy_or_locked,connection_open}` et timing `sqlite.transaction.duration`, exposés par `GET /api/v1/metrics` ; tests de stress multi-écrivain (aucune perte d'update, aucun doublon d'identité, aucun lease abandonné). **Portée déclarée** : transactions explicites et ouvertures de connexion, pas les écritures mono-instruction en autocommit |
| **A-04** — les deux frontières d'exécution externe (probe plugin, pair MCP) avaient des allowlists d'environnement identiques **par coïncidence**, sans contrat | `ExternalCodeTrustBoundaryArchitectureTest` : allowlists asserties identiques, aucun secret MORPHEUS ni variable d'injection JVM, environnement reconstruit depuis vide, pin + staging vérifié, et scan de **toute** source de production interdisant une revendication de sandbox |
| **A-05** — couverture historique globale modeste | tests ciblés sur les zones à risque (disponibilité remote, contention SQLite, migration d'identités, parsing fail-closed du fichier d'identités, cycle de vie du secret TLS, charge HTTP) ; ratchets relevés uniquement dans la marge déjà qualifiée sur les deux plateformes |
| **A-06** — le format d'identité sans expiration n'avait aucune sortie opérable | `server identity migrate-legacy` (dry-run, échéance explicite, aucune rotation de token, écriture atomique verrouillée, audit sans secret, refus complet d'un lockout ADMIN) et visibilité `nonExpiring` dans le listing. Le format reste supporté en 1.2.1 |
| **A-07** — `jdk.httpserver` jamais mesuré sous charge | `MorpheusRemoteLoadProfileTest` : tempête de lectures au-delà de la capacité, charge mixte lecture/mutation, corps surdimensionnés, fermeture de la façade. Le scénario « client abandonné » de cette suite s'est révélé faux (voir A-11) et vit désormais dans `MorpheusRemoteAdversarialClientTest`. Les propriétés sont asserties, les latences **enregistrées comme preuve** dans `target/remote-load-profile.txt` ; critères objectifs de remplacement documentés |
| **A-08** — `RemoteApiLaunchOptions` retenait le mot de passe TLS en `String` pendant toute la vie du serveur, et un record rend tous ses composants | les options ne portent plus que le moyen de retrouver la valeur ; résolution tardive en `char[]`, effacé dès que le `SSLContext` existe. **Pas une promesse d'effacement** : la JVM détient déjà le `String` d'origine |
| **A-09** — macOS inconnu | lane `macos-smoke` **advisory** exécutant le reactor complet et publiant les faits système observés. Aucun packaging, aucun engagement de support ; RT-08 reste ouvert |
| **A-01** — qualification de la chaîne de release attestée | **non traitée volontairement.** Aucun tag, aucune release, aucune simulation. #185 et DT-11 restent ouverts |


---

## Correctifs issus de la passe post-audit du 04/09/2026 (A-10 à A-16)

| Constat | Traitement |
|---|---|
| **A-10** — la façade remote bornait le nombre de requêtes, la mémoire et la taille des réponses, mais pas le **temps** qu'un client pouvait mettre à lire ; un client TLS authentifié qui cesse de lire retenait permits, slot de réponse et thread aussi longtemps qu'il restait connecté | `TimedBoundedResponseWriter` applique deux budgets à **toutes** les écritures de réponse (enveloppe et corps proxifié) : stall 15 s réarmé à chaque bloc réellement écrit, total 120 s. La deadline interrompt le thread écrivain — fermeture de canal spécifiée par `java.nio.channels.InterruptibleChannel`, **pas** la propriété interne `sun.net.httpserver.maxRspTime`. Compteur `responseWriteTimeouts` dans `server/status`. **Résiduel assumé** : la réponse est avortée, le client voit un corps tronqué et aucune enveloppe d'erreur ne peut lui parvenir — la connexion qui la porterait est la ressource récupérée. **Phase avant la requête** : une connexion arrêtée dans sa poignée TLS ou ses en-têtes n'était bornée ni en temps ni en nombre ; le lancement du mode remote pose quatre propriétés de `jdk.httpserver` avant tout serveur et refuse de démarrer si elles ne sont pas en place (`RemoteServerPreAuthenticationBounds`, ADR-0170). **Résiduel** : les bornes sont par processus, pas par adresse ; un terminateur TLS ou un proxy est recommandé devant un serveur exposé |
| **A-11** — le scénario « client abandonné » de `MorpheusRemoteLoadProfileTest` utilisait `BodyHandlers.discarding()`, qui **consomme** le corps normalement : il ne pouvait pas échouer | scénario retiré et renommé pour ce qu'il testait réellement (corps surdimensionné). `MorpheusRemoteAdversarialClientTest` pilote une socket TLS brute contre la vraie façade : lecture des seuls en-têtes puis arrêt, lecture lente avec pauses, disparition brutale (`SO_LINGER 0`). `TimedBoundedResponseWriterTest` exerce le mécanisme sur des canaux TCP réels. Fixture dimensionnée pour dépasser les tampons de socket, sinon un client bloqué ne coûte rien au serveur |
| **A-12** — une seule ligne `# audit\|…` illisible faisait échouer **toute** mutation ultérieure du fichier d'identités : le credential compromis restait valide et devenait irrévocable | l'audit historique est une **preuve, pas une autorité**. Les entrées illisibles sont mises en quarantaine et la perte est elle-même enregistrée (`AUDIT_QUARANTINED`, sujet réservé `morpheus.audit`, aucun écho de la ligne rejetée). `revoke`, `rotate` et `create` aboutissent ; le fichier reste parsable et l'audit borné. La lecture stricte `audit(Path)` reste stricte : elle rapporte l'état du disque sans bloquer une opération de sécurité |
| **A-13** — `MorpheusHttpQuery.parse` et le resolver remote découpaient et décodaient la query **avant** toute limite MORPHEUS | `HttpQueryBudget` partagé par les deux parseurs : 16 KiB de query, 16 paramètres, 128 octets de nom, 8 KiB de valeur, comptés en **octets UTF-8** et vérifiés sur le texte brut avant allocation (le décodage ne peut que rétrécir). Dépassement = `400 BAD_REQUEST` déterministe, jamais `500` ; encodage `%` invalide également |
| **A-14** — `BoundedStdioClientTransport` n'avait aucune machine d'état : un second `connect()` démarrait un second pair et écrasait la référence au premier, laissant un processus que plus rien ne pouvait nommer — donc plus rien ne pouvait terminer | lifecycle explicite `NEW → CONNECTING → CONNECTED → CLOSING → CLOSED/FAILED`, revendiqué **avant** tout démarrage. Démarrage et teardown partagent un verrou, donc ils ne courent plus après le même processus. `claimTeardown()` donne le ticket unique à `closeGracefully()` ou à `failClosed()`, et un second `close` attend le premier au lieu de le répéter. Tests : double connect séquentiel et concurrent, connect après close, close concurrent, échec de démarrage — chacun comptant les lancements **côté pairs** |
| **A-15** — le ruleset exige une PR mais pas d'approbation humaine | **décision de gouvernance, aucune modification GitHub effectuée.** `.github/CODEOWNERS` existe déjà et couvre `.github/`, `scripts/`, `distribution/`, `morpheus-api/`, `morpheus-provider-sdk/`, `morpheus-mcp-transport/`, `morpheus-store-sqlite/` ; le ruleset **Protect main & develop** exige une PR mais porte `require_code_owner_review=false` et `required_approving_review_count=0`, assumé pour un dépôt à mainteneur unique. Si le dépôt devient collaboratif, la recommandation est d'activer au minimum une revue obligatoire (`required_approving_review_count >= 1` et/ou `require_code_owner_review=true`) sur le ruleset existant — `CODEOWNERS` n'est pas à créer, il est déjà en place |
| **A-16** — couverture à renforcer | uniquement par des scénarios adversariaux réels : slow reader, stalled reader, déconnexion brutale, récupération des permits, audit d'identités corrompu, budgets de query aux bornes, double connect MCP séquentiel et concurrent, nettoyage après échec de démarrage. Aucun seuil abaissé, aucun test supprimé, aucune exclusion de couverture |

Constat connexe relevé pendant la passe et corrigé : le schéma `ServerStatus` de `docs/developer/reference/openapi/morpheus-v1-remote-m26.yaml` portait `additionalProperties: false` tout en omettant sept champs que la réponse émettait déjà depuis M26 (`activePrivilegedRequests`, `oldestActivePrivilegedRequestMillis`, `requestBodyReadTimeoutMillis`, `totalPrivilegedRequests`, `throttledPrivilegedRequests`, `requestTimeouts`, `maxConcurrentPrivilegedRequests`). Le contrat publié rejetait donc la réponse réelle du serveur. Les champs manquants et `responseWriteTimeouts` y sont désormais décrits.

Constat connexe relevé pendant la passe et corrigé : `AuditHardeningWorkflowContractTest` interdisait `continue-on-error` dans **tout** `ci.yml`. Exact tant que le fichier ne portait qu'un seul job, faux dès qu'une lane advisory apparaît à côté. Le contrat vise désormais précisément le job `verify` requis : ce qui ne doit jamais être advisory est le job qui garde les merges, pas le fichier.

Observation de mesure, sans correction : l'agrégat JaCoCo **sous-estime structurellement** la couverture, parce que le rapport de `morpheus-architecture-tests` est exclu de l'agrégation alors que cette suite couvre une large part de `morpheus-application`. Aucun changement n'a été fait : inclure ce rapport ferait monter le chiffre sans ajouter un seul test, ce qui est exactement le jeu que les ratchets existent pour empêcher.

---

## Correctifs issus de l'audit du 30/08/2026

| Constat | Traitement |
|---|---|
| `nextSpecificationVersionSequence()` utilisait `MAX(sequence)+1`, ce qui pouvait attribuer le même numéro à deux connexions/processus concurrents | migration V017 `specification_version_sequences`, réservation durable dans une transaction d'écriture avant la publication, prise en compte du maximum déjà stocké, parité du store mémoire et test de concurrence à deux stores indépendants |
| La discovery provider validait un chemin puis rouvrait le JAR sans vérifier qu'il s'agissait toujours du même fichier | revalidation des attributs/identité avant et après la lecture metadata, diagnostic `PLUGIN_JAR_CHANGED_DURING_SCAN` en cas de remplacement ; l'activation exécutable conserve la frontière plus forte SHA-256 + staging vérifié déjà existante |
| `QueryFieldType.NUMBER` existait dans l'API mais héritait de l'égalité/du tri textuels | sémantique numérique explicite basée sur `BigDecimal` pour l'égalité canonique et l'ordre ; comportement historique TEXT/ENUM/BOOLEAN/IDENTITY préservé |
| L'audit initial signalait l'absence d'un gate changed-branch à 70 % et un registre de risques obsolète | ces deux points étaient déjà corrigés sur `develop` avant cette branche : gate `>=80%` lignes / `>=70%` branches et ruleset `main/develop` actifs ; aucun correctif redondant ajouté |
| La couverture globale restait modeste | les ratchets avaient déjà été qualifiés à `52,0%` lignes / `45,0%` branches et #184 clôturée ; les nouveaux correctifs ajoutent des tests ciblés, sans relever artificiellement les seuils avant mesure exact-head |
| La chaîne de release 1.2.1+ n'avait pas encore de qualification réelle | le workflow attesté existe déjà sur `develop`; #185 reste volontairement ouvert jusqu'à une vraie release, aucune release artificielle n'est créée pour fermer le constat |

La migration V017 change la version de schéma durable de 16 à 17. Les validations M26 Linux et Windows sont alignées sur `schemaVersion=17` pour les scénarios backup, verify et restore ; les migrations historiques V001..V016 restent immuables.

---

## Correctifs issus du réaudit post-#183 du 27/08/2026

| Constat | Traitement |
|---|---|
| `QueryDefinitionCodec.decode()` pouvait commencer une récursion avant application des budgets globaux M24 | codec désormais fail-fast : taille encodée <= 16 KiB avant Base64, profondeur <= 8 avant récursion, compteurs globaux <= 128 nœuds et <= 64 prédicats ; validation sémantique avant retour |
| `QueryValidator` continuait à parcourir l'AST après dépassement structurel | parcours interrompu dès le premier dépassement structurel pour borner aussi les AST construits directement en mémoire |
| HTTP/MCP/CLI pouvaient dépendre implicitement du comportement du codec sans garde d'architecture dédiée | contrat d'architecture ajouté : les trois adapters policy doivent passer par `QueryDefinitionCodec` et ne peuvent introduire un décodeur Base64 parallèle |
| Couverture historique à 50,7896 % lignes / 43,2215 % branches | aucun seuil abaissé ; tests adversariaux ciblés ajoutés ; la remontée progressive a ensuite permis de clôturer #184 après qualification des ratchets `52,0% / 45,0%` |
| Réglages SonarCloud / alertes administrateur externes non qualifiables par le code | vérifiés directement sur leurs plateformes ; #154 clôturée, aucune correction repository-side supplémentaire n'était requise |
| Workflow release attestée correct mais jamais exécuté sur une vraie release | qualification end-to-end suivie par #185 ; aucune release artificielle créée pour fermer le constat |

Les tests adversariaux du codec couvrent notamment une représentation >16 KiB, 10 000 `NOT` imbriqués, le 129e nœud et le 65e prédicat. La preuve M24 historique reste immuable ; ADR-0092 contient un addendum de hardening post-audit.

---

## Correctifs issus de l'audit du 27/08/2026

| Constat | Traitement dans la baseline corrective |
|---|---|
| Cache OWASP accepté 72 h mais refresh trusted hebdomadaire | refresh trusted quotidien à 04:17 UTC, TTL PR centralisé à 72 h et contrat d'architecture interdisant le retour au cron hebdomadaire |
| Release avec checksum sans preuve d'origine | workflow `MORPHEUS Release` sur tags `vX.Y.Z`, tag obligatoirement atteignable depuis `main`, attestation GitHub OIDC/Sigstore via `actions/attest` pinné par SHA, assets non écrasables |
| Changed-code gate uniquement par lignes | gate PR `>= 80%` lignes et `>= 70%` branches sur les lignes exécutables modifiées, preuve archivée dans `diff-coverage.txt` |
| Diagnostics MCP pouvant journaliser un `Throwable` peer brut | redaction JSON/named secrets, `describe(Throwable)` sanitizé, suppression des logs bruts dans les transports client et serveur, tests de régression |
| Guide build/test désynchronisé | reactor, baselines, ratchets, sécurité, release et couverture différentielle réconciliés |
| #166 et registre de risques encore basés sur `develop` non protégée | état GitHub réconcilié ; #166 peut être clôturée comme complétée |

---

## Correctifs issus de l'audit du 26/08/2026

| Constat | Traitement dans la baseline corrective |
|---|---|
| Environnement MORPHEUS intégralement hérité par MINOS/NEXUS | `BoundedStdioClientTransport` conserve uniquement une allowlist de lancement puis applique les variables explicitement configurées pour le peer ; **incomplet jusqu'au 23/09/2026 (MCP-5)** : ces variables « explicites » étaient relues sur le `ServerParameters` du SDK, dont le builder remplit sa propre allowlist par défaut — un pair lancé sans configuration recevait sur Windows huit variables hors de celle de MORPHEUS (`APPDATA`, `USERPROFILE`, `USERNAME`…). **Fermé** : l'environnement explicite vient de `McpPeerLaunch`, construit par la passerelle ; mesuré sur un vrai processus pair |
| Descendant MCP pouvant survivre après sortie du parent | observation périodique des `ProcessHandle`, rétention des descendants vus puis cleanup forcé même si le parent a déjà disparu ; **résiduel assumé** : un descendant créé et orphelin dans un même intervalle d'observation n'est plus attribuable au pair et n'est pas terminé (cf. `SECURITY.md`, section Process-tree termination) |
| Descendant de plugin provider survivant au worker | **fermé** : `ProviderPluginProbeWorker` termine son propre sous-arbre avant de sortir, tant qu'il est encore énumérable ; le cleanup côté parent reste une seconde ligne de défense |
| Secret NVD disponible sur le chemin PR | `security.yml` sépare les événements de confiance du chemin `pull_request`; l'update PR n'injecte aucun repository secret |
| Absence de SAST versionné | `.github/workflows/codeql.yml` ajouté, actions CodeQL pinnées par SHA, Java `security-extended` |
| Ratchets devenus trop permissifs | M21 relevé progressivement ; baseline qualifiée au 02/09/2026 `1150 / 310 / 54,0% / 47,0%` (valeur historique ; voir l'état CI actif pour la baseline courante) |
| Manifeste update distant en HTTP | `UpdateDiscoveryService` accepte `file:` et `https:` uniquement ; `http:` est refusé avant I/O |

La réduction d'environnement et le suivi des descendants sont des mesures de confinement de lifecycle et de secrets ; ils ne transforment pas un JAR externe explicitement configuré en code non fiable sandboxé. MINOS/NEXUS et les plugins exécutables restent sous le même compte OS que MORPHEUS.

---

## Correctifs issus de l'audit post-#153

Les constats techniques démontrés le 13 août 2026 ont reçu des mitigations exécutables dans la baseline corrective 1.2.1 :

| Constat | Traitement actif |
|---|---|
| Sync déjà commité reclassé en échec | relecture du commit durable, un retry idempotent borné, puis `BASELINE_INCONSISTENT` si publication potentiellement déjà effective |
| `SCAN_INCOMPLETE` écrasé par `EXECUTION_FAILED` | cause spécifique conservée |
| `Error` hors rollback SQLite | rollback best-effort sur `Error`, erreur primaire réémise, cleanup/rollback en suppressed |
| Audit d'identités pouvant remplir 256 KiB | fenêtre roulante atomique des 512 derniers événements sans secret |
| Discovery plugin suivant les symlinks | `NOFOLLOW_LINKS`, répertoire et JAR symboliques refusés |
| Probe plugin retournant 504 sans cancellation garantie | délai façade des appels ADMIN (300 s) ; à son terme `504 UPSTREAM_WRITE_TIMEOUT`, qui dit que le probe a pu aboutir et continuer ; le worker du probe termine son propre sous-arbre avant de sortir |
| Query/CLI ouvrant plusieurs connexions physiques | `SqliteConnectionScope` partagé par opération/runtime |
| Version 1.2.0 réutilisée après release publiée | reactor, gates et builders actifs en `1.2.1`; tag/release `v1.2.0` historique inchangé |
| SCA uniquement manuel | workflow `MORPHEUS Security` + Dependabot |

La publication de snapshot et la baseline d'inventaire restent physiquement deux transactions distinctes. La mitigation est volontairement une **réconciliation bornée et fail-safe**, pas une prétendue transaction distribuée atomique.

---

## État CI actif

Le job `exact-head` de `ci.yml` choisit son gate selon la plateforme :

| Plateforme | Changement examiné | Commande |
|---|---|---|
| Ubuntu | tous | `scripts/validate-m21.sh` |
| Windows | tous, sauf une PR de documentation seule | `scripts/validate-m28.ps1`, qui enchaîne M28, R2 et M27 et construit les installeurs |
| Windows | PR de documentation seule | `mvnw clean verify` |

Le job s'exécute sur les pull requests ainsi que sur les pushes sur `main`, seule branche longue. Les actions tierces des workflows actifs sont référencées par SHA immuable et le Maven Wrapper vérifie le SHA-256 de la distribution Maven.

L'analyse SonarQube Cloud tourne dans le job `sonar` de `ci.yml` sur chaque push sur `main`, donc sur chaque fusion ; c'est le seul job qui porte `SONAR_TOKEN`, un secret durable qui ne doit jamais côtoyer du code non mergé. La lane advisory `macos-smoke` tourne sur une **cadence bornée** plutôt que par pull request, dans `nightly.yml`, qui n'a **aucun** déclencheur `pull_request`.

Ratchets actifs :

```text
Surefire written        >= 5079
Surefire generated      >= 2417
architecture            >= 1539
aggregate line          >= 92.9%
aggregate branch        >= 81.4%
per-module line         >= 91.4%
per-module branch       >= 78.3%
changed-line            >= 80%
changed-branch          >= 70%
```

Les mesures qui justifient ces valeurs sont dans `config/coverage-qualification/` et leur historique dans les [requalifications de couverture](../../project/history/REQUALIFICATIONS_COUVERTURE.md).

`MORPHEUS Security` exécute OWASP Dependency-Check (CVSS >= 7 bloquant) sur PR/push `main`, quotidiennement et sur demande. Les PR n'obtiennent pas la clé NVD depuis ce workflow. `MORPHEUS CodeQL` exécute un SAST Java versionné avec `security-extended`.

Le ruleset GitHub actif **Protect main** rend ces checks obligatoires avant merge sur `main`. Le nom **M21** désigne le gate durable d'intégrité et de convergence des surfaces, pas le dernier jalon livré.

---

## Incohérences documentaires connues

| ID | Incohérence | Gravité | Traitement recommandé |
|----|-------------|---------|-----------------------|
| IC-02 | `docs/architecture/overview.md` conserve son statut de proposition C0 | **Faible si qualifié comme historique** | Ne pas le promouvoir artificiellement ; utiliser les ADR/code/validations récents comme sources actives |
| IC-03 | Certains documents de milestone restent ancrés sur leurs versions historiques | **Faible si explicitement historiques** | Ne pas modifier leurs preuves ; maintenir les guides actifs séparément |

---

## Principes de traitement

1. Corriger immédiatement toute documentation active qui affirme une version, un provider, un gate ou une architecture faux.
2. Conserver les documents de validation historiques immuables lorsque leur rôle est de prouver un milestone passé.
3. Ne pas inventer un ADR à partir d'un risque : créer l'ADR seulement après besoin démontré.
4. Ne pas remplacer automatiquement le gate M21 de la lane Linux par le numéro du dernier milestone fonctionnel.
5. Toute évolution sécurité, stockage, remote ou packaging doit conserver des preuves exact-head reproductibles.
6. Les réglages externes (SonarCloud, alertes/scanning GitHub non exposés au connecteur) restent ouverts tant qu'ils n'ont pas été vérifiés sur leur plateforme respective.
