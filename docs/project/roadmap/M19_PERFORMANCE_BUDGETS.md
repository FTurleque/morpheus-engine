# M19 — Performance & Capacity Budgets

Statut : **FROZEN BEFORE OPTIMIZATION — M19-S1**

Date de gel : 26 juillet 2026

Ce document fixe les volumes, métriques et seuils de M19 **avant toute optimisation de code**. Les seuils ne seront pas relevés après observation d'une implémentation pour faire passer le gate. Toute modification future d'un seuil devra être motivée comme changement de contrat, avec historique explicite.

## 1. Environnement de référence

Le gate doit enregistrer :

```text
OS / architecture
CPU logical processors
RAM visible
filesystem du workspace et de la DB
java -version
mvnw --version
Git SHA
```

Environnement minimum de référence pour appliquer les budgets bloquants :

```text
CPU    >= 4 logical processors
RAM    >= 8 GiB
Disk   local SSD / runner local filesystem
Java   >= 21, compilation target release 21
```

Les résultats sur une machine inférieure restent informatifs et ne doivent pas être présentés comme preuve de budget.

## 2. Fixture de gate `M19-LARGE-GATE-1`

La fixture est **générée déterministiquement** ; elle n'est pas stockée comme milliers de fichiers Git.

```text
seed                         1901
source files                 5,000
source bytes                 >= 10 MiB total
changed files incremental    50
requirements                 10,000
changes                      2,000
acceptance criteria          4,000
traceability links           25,000
composition observations     10,000
composition conflicts        1,000
published snapshots retained 5
query page size              50
trace maxDepth               4
```

Le générateur doit produire les mêmes identités logiques, chemins, contenus, graphes et checksums pour un même seed.

## 3. Protocole de mesure

Sauf mention contraire :

```text
warmup iterations    1
measured iterations  5
reported latency     p95 (nearest-rank)
time source           System.nanoTime()
GC                    aucune exigence de GC forcé entre itérations
process timeout       seuil + marge de sécurité du validateur
```

Les mesures sont exécutées après compilation ; le temps Maven de compilation ne fait pas partie des latences applicatives.

## 4. Budgets bloquants

| Opération | Fixture | Budget M19 |
|---|---|---:|
| scan inventaire complet | 5,000 fichiers / >=10 MiB | p95 <= 20 s |
| diff + plan incrémental | 5,000 entrées, 50 modifiées | p95 <= 2 s |
| publication full snapshot | 10,000 requirements / 25,000 liens | p95 <= 60 s |
| recherche requirements | 10,000 requirements | p95 <= 1,000 ms |
| traversal traceability | 25,000 liens, depth 4 | p95 <= 2,000 ms |
| composition status/conflicts | 10,000 observations / 1,000 conflits | p95 <= 1,000 ms |
| reopen SQLite + active snapshot lookup | DB de gate | p95 <= 2,000 ms |
| launcher `--json version` packagé | app-image chaud/froid mélangé, 5 runs | p95 <= 5,000 ms |
| heap Java benchmark | gate complet in-process | <= 768 MiB (`-Xmx768m`) |
| taille SQLite | 5 snapshots de gate | <= 512 MiB |
| coût rétention | snapshot supplémentaire équivalent | croissance <= 128 MiB |

Le budget de `publication full snapshot` couvre la persistance et l'activation du nouveau snapshot mais exclut la génération de la fixture.

### 4 bis. Budgets ajoutés après le gel — 13 octobre 2026

Les lignes ci-dessus sont celles du gel et ne changent pas. Celles-ci sont ajoutées selon l'amendement du 13 octobre
2026 d'ADR-0085 : un coût trouvé sans budget en reçoit un, daté, **déclaré avant que le code qu'il jugera ne soit
modifié**. Elles sont écrites avant leurs gates et avant les corrections du sprint 6 de l'audit du 9 octobre 2026, dont
trois n'avaient aucun budget auquel se mesurer. Aucune n'a encore été mesurée : la première mesure se fera sur le code
non corrigé, et son résultat sera consigné ici, qu'il passe ou qu'il échoue.

| Opération | Fixture | Budget | Raison de la valeur |
|---|---|---|---|
| lecture du contenu d'un snapshot | les 2,000 changes et 4,000 critères du profil gelé, dans une base propre à cette mesure ; chaque change avec périmètre, hors-périmètre et risques, chaque contrainte avec cibles bloquantes et preuves, chaque critère avec preuves de vérification, chaque scénario avec préconditions | p95 <= 1,000 ms | une lecture interactive, comme la recherche de requirements ; elle est derrière la plupart des lectures des trois transports |
| analyse d'un change | une proposition dont chaque delta atteint, par des liens `DEPENDS_ON`, un sous-graphe au budget de nœuds de la traversée, dans les deux sens | p95 <= 2,000 ms | une analyse est une poignée de traversées et doit en coûter une poignée ; c'est le budget d'une traversée |
| lecture d'une page de journal | une page de 50 entrées dans un journal de 100,000 | p95 <= 1,000 ms | une lecture interactive ; **ce budget n'aura de gate que si la correction ajoute un index ou une migration** — sinon la preuve par comptage de la suite ordinaire suffit, et cette ligne sera retirée avec sa raison écrite ici |

Ce que ces lignes ne changent pas : le protocole (§ 3), le tas de 768 MiB, les tailles de la fixture `M19-LARGE-GATE-1`
et chaque mesure du tableau du gel. La mesure de lecture du contenu publie son propre snapshot dans son propre fichier,
pour que ni le temps de publication, ni la taille SQLite, ni le coût de rétention ne bougent.

**Première mesure, code non corrigé, 13 octobre 2026** (Windows, 16 processeurs, JDK 24.0.1, tas de 768 MiB, une
exécution du seul gate) :

```text
lecture du contenu d'un snapshot   snapshot_content_read_p95_ms=516   budget 1,000 ms   passe
analyse d'un change                change_analysis_first_ms=63007 (un delta)   budget 2,000 ms   manque
lecture d'une page de journal      pas mesurée avant correction (voir ci-dessous)
```

La lecture du contenu **passe son budget avant correction**. Sa correction (une requête par table fille au lieu d'une
par ligne parente) ne se justifie donc pas par ce temps : elle se justifie par le nombre de requêtes, qui croît avec
les données et qu'un test de la suite ordinaire compte. La fixture mesurée tient 2,000 changes, 2,000 contraintes,
4,000 scénarios et 4,000 critères, chacun avec ses listes filles non vides. Linux n'est pas mesuré.

Après correction, même machine, même jour : `snapshot_content_read_p95_ms=335`.

**Analyse d'un change, 17 octobre 2026** (Windows, 16 processeurs, JDK 21.0.12, tas de 768 MiB). Le gate est la méthode
`changeAnalysisOverDependencyMeshesAtTheNodeBudgetStaysWithinBudget` de `M19TraceabilityPerformanceGate` : 5,000
requirements, 25,000 liens `DEPENDS_ON`, trois deltas dont chacun atteint le budget de nœuds dans les deux sens (six
traversées tronquées, 5,994 impacts). Sur le code non corrigé, **une seule analyse d'un seul delta a pris 63 s**, soit
trente fois le budget : le gate ne conclut pas en un temps raisonnable avec trois deltas et six itérations, ce qui est
la mesure. Après correction (une traversée par requirement et par sens, chemins reconstruits en mémoire) :
`change_analysis_p95_ms=399`, trois deltas, budget tenu. La correction se justifie ici par le temps, et elle est aussi
tenue par un test de comptage de la suite ordinaire (`ChangeAnalysisTraversalCostTest` : 92 lectures du store pour 12
requirements, 326 pour 24, avant ; proportionnel après). Linux n'est pas mesuré.

**Lecture d'une page de journal, 17 octobre 2026** (Windows, 16 processeurs, JDK 21.0.12, tas de 768 MiB). Ce budget est
**conservé** : la correction ajoute une migration (21) et un index, donc le plan de la requête est ce qu'on croit sur
parole (ligne du 13 octobre). Le gate est la méthode
`aPageOfThePolicyAuditInAJournalOfOneHundredThousandStaysWithinBudget` de `M19QueryPerformanceGate` : un journal de
100,001 enregistrements, écrit par une seule instruction avec la clé d'ordre calculée par la même expression que la
migration, sur les trois écritures d'un instant dont le texte se trie mal ; la page mesurée est la dernière, la plus
profonde (`OFFSET` 99,950). `policy_audit_page_p95_ms=29`, budget 1,000 ms. **La lecture avant correction n'a pas été
mesurée** : le gate appelle le port paginé, qui n'existait pas, et l'ancienne lecture construisait les 100,001
enregistrements puis les triait ; la correction se justifie par le nombre d'enregistrements construits (la requête
porte `LIMIT`, `SqlitePolicyAuditPageTest`), non par un temps mesuré. Linux n'est pas mesuré.

**`validate-m19` complet, Windows, 17 octobre 2026** (`PASS`, sur le commit d'archivage des deux changements) : les cinq
classes de gate passent dans le tas de 768 MiB, avec `change_analysis_p95_ms=404`, `policy_audit_page_p95_ms=28`,
`snapshot_content_read_p95_ms=166`, `trace_traversal_p95_ms=142`, `trace_frontier_check_p95_ms=279`,
`requirement_query_p95_ms=85`, `full_publish_p95_ms=2306`. Les budgets du gel n'ont pas bougé. La preuve Linux reste à
produire par la lane nocturne (`workflow_dispatch` sur `develop` tant que ce workflow n'est pas sur `main`).

Les valeurs suivent la recommandation de la spécification
(`openspec/changes/archive/2026-11-05-declare-a-budget-before-bounding-a-cost`), qui les laissait au mainteneur ; il a lancé le sprint sans
les fixer. Elles sont choisies d'après ce à quoi sert l'opération, pas d'après une exécution.

#### Lignes du 15 décembre 2026 : orchestration, rapport qualité, évaluation de gouvernance, page de portfolio

Quatre opérations que l'audit du 17 novembre 2026 relève coûteuses n'avaient aucun budget. Les lignes ci-dessous sont
écrites **avant** leurs gates, avant leur première mesure et avant les corrections qu'elles jugeront (état
d'orchestration, rapport qualité et évaluation de gouvernance : sprint 5 de l'audit ; page de portfolio : sprint 6).
Elles suivent la règle de la décision 9 d'ADR-0085 : une valeur tirée de l'usage de l'opération, par analogie avec les
lignes du 13 octobre 2026 : une lecture interactive (rapport qualité, page de portfolio) est jugée comme la lecture du
contenu d'un snapshot, une opération composée de lectures (état d'orchestration, évaluation d'un pack) comme l'analyse
d'un change.

| Opération | Fixture | Budget | Raison de la valeur |
|---|---|---|---|
| état d'orchestration d'un change | le snapshot actif d'un projet qui tient les nombres du profil gelé : 10,000 requirements, 2,000 changes (chacun avec une contrainte), 4,000 scénarios et 4,000 critères, dans une base propre à cette mesure ; l'état du change du milieu, cycle de vie fourni par l'appelant | p95 <= 2,000 ms | une opération composée de lectures, comme l'analyse d'un change ; c'est le budget d'une traversée |
| rapport qualité d'un snapshot | le même snapshot, rapport complet du snapshot actif | p95 <= 1,000 ms | une lecture interactive, comme la lecture du contenu d'un snapshot ; elle est derrière le rapport des trois transports |
| évaluation d'un pack de gouvernance | un pack de 128 règles (`PolicyBudgets.MAX_RULES_PER_PACK`, toutes des seuils de qualité, les huit métriques en rotation), actif dans le scope du projet de ce snapshot, dans une base propre au pack | p95 <= 2,000 ms | une opération composée, comme l'analyse d'un change ; 128 règles est le plus grand pack que le contrat admet |
| page de références d'un portfolio | un portfolio de 25,000 références (autant que les liens du profil gelé) entre 5 projets membres, dans une base propre à cette mesure ; une page de 50 à l'offset 12,500, au milieu de la liste | p95 <= 1,000 ms | une lecture interactive, comme la recherche de requirements |

Ce que ces lignes ne changent pas : le protocole (§ 3), le tas de 768 MiB, la fixture `M19-LARGE-GATE-1`, chaque ligne
du tableau du gel et chaque mesure de la section 4 bis ci-dessus. Le snapshot de ces mesures, le pack et le portfolio
sont écrits chacun dans un fichier à eux, pour que ni le temps de publication, ni la taille SQLite, ni le coût de
rétention du profil gelé ne bougent. Une fixture plus petite que celle-ci fait échouer le gate avant de mesurer. Un
échauffement qui prend dix fois le budget conclut le manque sans les cinq itérations : sur du code non corrigé, la
première exécution seule peut prendre plusieurs minutes (analyse d'un change, 17 octobre 2026), et le p95 de l'échauffement
est alors le chiffre consigné. Chaque correction qui juge l'une de ces lignes apporte son test de comptage dans la suite
ordinaire (décision 9) et consigne sa mesure après correction ici.

##### Première mesure, code non corrigé (15 décembre 2026)

Prise sur Windows 10, 16 processeurs logiques, JDK 24.0.1, tas de 768 MiB, en lançant les classes de gate seules
(`./mvnw -o test -pl morpheus-architecture-tests -am -Dtest=<gate> -DargLine=-Xmx768m`), non par `validate-m19`. Les
mesures par les validateurs sont ci-dessous. Le code jugé est celui d'avant les corrections des sprints 5 et 6.

| Opération | Métriques `M19_METRIC` | Verdict |
|---|---|---|
| état d'orchestration d'un change | `orchestration_state_first_ms=16412`, `orchestration_state_p95_ms=12628` | manque (borne 2,000 ms) |
| rapport qualité d'un snapshot | `quality_report_first_ms=15517` ; l'échauffement dépasse dix fois la borne, les cinq itérations n'ont pas lieu | manque (borne 1,000 ms) |
| évaluation d'un pack de gouvernance | `policy_pack_evaluation_first_ms=1546050` (environ 25,8 minutes : chacune des 128 règles relit le rapport qualité du snapshot) ; les cinq itérations n'ont pas lieu | manque (borne 2,000 ms) |
| page de références d'un portfolio | `portfolio_references_page_first_ms=557`, `portfolio_references_page_p95_ms=706`, `portfolio_references=25000` | passe (borne 1,000 ms) |

Une seconde exécution du même gate, sur la même machine, donne `orchestration_state_first_ms=10963`,
`orchestration_state_p95_ms=18347`, `quality_report_first_ms=8509`, `quality_report_p95_ms=8262` (l'échauffement
tenait sous dix fois la borne, les cinq itérations ont eu lieu) et `policy_pack_evaluation_first_ms=1360128` : les trois
opérations manquent leur borne d'un facteur de six à plus de sept cents.

Mesures par les validateurs, même code non corrigé :

| Opération | `validate-m19.ps1`, Windows 10, 15 décembre 2026 (`09c3f2ad`) | lane nocturne `validate-m19` Linux, runner GitHub à 4 processeurs, JDK 21.0.13 (run `49640254612`, `main` à `e9f6ea9f`) | Borne |
|---|---|---|---|
| état d'orchestration, p95 | `orchestration_state_p95_ms=16430` | `orchestration_state_p95_ms=4814` | 2,000 ms |
| rapport qualité | `quality_report_first_ms=11368` | `quality_report_p95_ms=3385` | 1,000 ms |
| évaluation d'un pack | `policy_pack_evaluation_first_ms=1492749` | `policy_pack_evaluation_first_ms=422785` | 2,000 ms |
| page de références d'un portfolio, p95 | `portfolio_references_page_p95_ms=405` | `portfolio_references_page_p95_ms=224` | 1,000 ms |

Les trois premières opérations manquent leur borne sur les deux plateformes, la page de portfolio la tient, et les gates
des autres métriques passent sur les deux.

Le gate des trois premières lignes mesure les trois opérations avant d'en juger aucune, puis échoue sur la première borne
manquée : son échec nomme l'état d'orchestration (12,628 ms contre 2,000 ms). Tant que la correction de la gouvernance
n'est pas livrée, ce gate prend environ vingt-sept minutes à lui seul.

##### Rapport qualité : borne encore manquée, puis correction (23 décembre 2026)

Après les corrections des sprints 5 et 6, la lane nocturne manque encore cette seule borne : 1,169 ms (run
`50965546856`, `a8b7530b`, échec sous Linux et Windows) et 1,360 ms (run `51240180040`, `b2f32d14`, échec sous Windows
seulement). La borne, la fixture et le protocole ne changent pas.

La cause est dans le code, pas dans la mesure. L'échantillonnage JFR du gate (124 échantillons du rapport) place 48 % du
temps dans la lecture du contenu du snapshot et 15 % dans celle des exigences courantes : chacune était faite quatre
fois par rapport, une fois par analyse. Environ 16 % allaient à la complétude des changements, qui parcourait toutes les
contraintes, décisions, tâches et critères du snapshot pour chaque changement. Le rapport lit maintenant le contenu et
les exigences une fois, et les éléments d'un changement sont indexés en un passage.

Même machine (Windows 10, 16 processeurs logiques, JDK 21.0.12, tas de 768 MiB), même gate lancé seul, JFR actif :

| Métrique | Avant | Après (deux exécutions) | Borne |
|---|---|---|---|
| `quality_report_first_ms` | 2221 | 624 ; 505 | |
| `quality_report_p95_ms` | 1259 | 533 ; 523 | 1,000 ms |
| `policy_pack_evaluation_p95_ms` | 1302 | 445 ; 586 | 2,000 ms |
| `orchestration_state_p95_ms` | 389 | 398 ; 349 | 2,000 ms |

La preuve déterministe de la suite ordinaire est `QualityReportReadCostTest` (`morpheus-application`) : quatre lectures
du contenu et quatre des exigences avant, une et une après.

La lane nocturne tient les trois bornes sous Linux et sous Windows après correction (run `51344224333`, `3126f313`,
lancé à la main sur `main`, runners GitHub, sans JFR) :

| Métrique | Linux | Windows | Borne |
|---|---|---|---|
| `quality_report_first_ms` | 245 | 446 | |
| `quality_report_p95_ms` | 219 | 383 | 1,000 ms |
| `policy_pack_evaluation_p95_ms` | 212 | 353 | 2,000 ms |
| `orchestration_state_p95_ms` | 178 | 264 | 2,000 ms |


##### Recherche d'exigences : la fixture porte des scénarios (25 décembre 2026)

La recherche lit aussi les scénarios de chaque exigence et replie les accents (ADR-0192). La fixture de
`M19QueryPerformanceGate#tenThousandRequirementSqliteQueryStaysWithinFrozenBudgetAndOrderingIsStable` porte donc 30,000
scénarios accentués, trois par exigence : sans eux, le gate ne jugerait pas ce que la recherche lit. Les 10,000
exigences, la page, le protocole et la borne ne changent pas ; la comparaison avec les mesures antérieures est entre
deux corpus différents.

Windows 10, 16 processeurs logiques, JDK 21.0.12, tas de 768 MiB, le gate lancé seul, machine partagée avec d'autres
builds ; « avant » est `206299c3`, sur la fixture sans scénarios :

| Métrique | Avant (trois exécutions) | Première écriture | Après (deux exécutions) | Borne |
|---|---|---|---|---|
| `requirement_query_p95_ms` | 104 ; 65 ; 101 | 525 | 245 ; 327 | 1,000 ms |
| `requirement_query_last_page_p95_ms` | 201 ; 124 ; 133 | 802 | 235 ; 360 | 1,000 ms |
| `requirement_query_no_match_p95_ms` | 133 ; 131 ; 220 | 977 | 318 ; 261 | 1,000 ms |

La première écriture tenait la borne de justesse : elle décidait chaque ligne deux fois, une pour le total et une pour la
page, et décomposait chaque corpus entier. L'énoncé décide maintenant chaque ligne une fois, et le repli lit une table
pour les caractères courants.

Mesures par les validateurs, même jour, `0073e171`, verdict PASS sur les deux plateformes :

| Métrique | `validate-m19.ps1`, Windows 10 | `validate-m19.sh`, WSL Ubuntu, même machine | Borne |
|---|---|---|---|
| `requirement_query_p95_ms` | 249 | 290 | 1,000 ms |
| `requirement_query_last_page_p95_ms` | 361 | 327 | 1,000 ms |
| `requirement_query_no_match_p95_ms` | 222 | 300 | 1,000 ms |

##### Recherche d'exigences : les résultats par pertinence (25 décembre 2026)

Une recherche avec termes trie ses correspondances sur leur rang, qu'aucun index ne porte (ADR-0192). Le même gate mesure
une quatrième lecture, `requirement_query_scenario_match_last_page_p95_ms` : la dernière page d'un terme que seuls les
scénarios portent, donc chaque texte de chaque exigence lu, puis les 10,000 correspondances triées. La fixture, le
protocole et la borne ne changent pas.

Même machine et même tas que ci-dessus, le gate lancé seul, « avant » (`feca943a`, avec la quatrième lecture) et « après »
(`328a7ce7`) en alternance, trois exécutions chacun :

| Métrique | Avant | Après | Borne |
|---|---|---|---|
| `requirement_query_p95_ms` | 288 ; 244 ; 218 | 208 ; 183 ; 208 | 1,000 ms |
| `requirement_query_last_page_p95_ms` | 277 ; 244 ; 220 | 209 ; 197 ; 304 | 1,000 ms |
| `requirement_query_scenario_match_last_page_p95_ms` | 310 ; 259 ; 203 | 227 ; 314 ; 216 | 1,000 ms |
| `requirement_query_no_match_p95_ms` | 252 ; 219 ; 241 | 209 ; 224 ; 202 | 1,000 ms |

Le tri ne porte que le rang et les clés d'ordre ; un terme trouvé dans le titre dispense de normaliser l'énoncé et les
scénarios.

##### Rapport qualité : la couverture par les scénarios (26 décembre 2026)

Le rapport compare aussi les exigences aux scénarios et émet un constat par exigence sans scénario. Il ne lit rien de
plus (`QualityReportReadCostTest`). La fixture, le protocole et les bornes ne changent pas.

Windows 10, 16 processeurs logiques, JDK 21.0.12, tas de 768 MiB, le gate lancé seul, trois exécutions chacun, les deux
dernières en alternance ; « avant » est `7e847eee`. D'autres builds chargeaient la machine, surtout pendant ces deux
dernières :

| Métrique | Avant | Après | Borne |
|---|---|---|---|
| `quality_report_first_ms` | 499 ; 987 ; 1339 | 938 ; 1126 ; 867 | |
| `quality_report_p95_ms` | 423 ; 1102 ; 951 | 571 ; 885 ; 829 | 1,000 ms |
| `policy_pack_evaluation_p95_ms` | 475 ; 583 ; 681 | 539 ; 1020 ; 1233 | 2,000 ms |
| `orchestration_state_p95_ms` | 349 ; 903 ; 844 | 760 ; 599 ; 870 | 2,000 ms |

La dispersion de la machine dépasse l'écart entre les deux versions : l'état d'orchestration, qui ne lit pas ce rapport,
varie du simple au double. Le seul dépassement (1,102 ms) est celui de la version « avant ».

Mesures par les validateurs, même jour, `b3904a1c`, verdict PASS sur les deux plateformes :

| Métrique | `validate-m19.ps1`, Windows 10 | `validate-m19.sh`, WSL Ubuntu, même machine | Borne |
|---|---|---|---|
| `quality_report_p95_ms` | 771 | 538 | 1,000 ms |
| `policy_pack_evaluation_p95_ms` | 749 | 712 | 2,000 ms |
| `orchestration_state_p95_ms` | 408 | 288 | 2,000 ms |

#### Ligne du 30 décembre 2026 : première publication avec identités persistantes

L'audit du 27 décembre 2026 relève qu'une première synchronisation valide chaque identité neuve dans sa propre transaction
(AUD-PRF-32), et aucune ligne ne mesurait ce chemin : « publication full snapshot » publie un contenu dont les identités
existent déjà. La ligne ci-dessous est écrite **avant** la correction qu'elle jugera, avec la borne que le mainteneur a fixée
avant toute mesure.

| Opération | Fixture | Budget | Raison de la valeur |
|---|---|---|---|
| première publication avec identités persistantes | le contenu de la publication full snapshot (10,000 requirements, 15,000 scénarios, 25,000 liens), lu par `ProjectSynchronization` avec les stores SQLite d'une opération, dans une base qui ne connaît aucune identité : 50,002 identités demandées au résolveur et enregistrées | p95 <= 60 s | la borne de la publication full snapshot, dont cette opération est le premier passage |

Le gate est la méthode `firstPublicationWithPersistentIdentitiesStaysWithinItsDeclaredBudget` de
`M19FullPublishPerformanceGate`. La mesure comprend l'ouverture et la migration de la base neuve, la construction du contenu
par le lecteur et le scan du workspace. Aucune ligne existante ne change.

**Première mesure, code non corrigé, 30 décembre 2026** (Windows 10, 16 processeurs logiques, JDK 21.0.12, tas de 768 MiB, le
gate lancé seul, un autre build Maven en cours sur la machine) : manque.

```text
M19_METRIC first_publication_identities_first_ms=296522
M19_METRIC first_publication_identities_p95_ms=533186
```

**Mesure après correction, 30 décembre 2026**, même machine et même commande, les identités neuves enregistrées en une
transaction : tenu.

```text
M19_METRIC first_publication_identities_first_ms=5868
M19_METRIC first_publication_identities_p95_ms=5695
```

## 5. Budgets de comportement non temporels

Ces contraintes sont également bloquantes :

```text
same fixture + same baseline -> same ordered query results
same fixture + same seed -> same logical fixture manifest
incremental plan deterministic across runs
query page order deterministic
trace traversal bounded by maxDepth
failed candidate never becomes ACTIVE
previous ACTIVE remains authoritative after failed publish
SQLite reopen preserves last valid ACTIVE and composition provenance
```

## 6. Mesures informatives obligatoires

Elles sont enregistrées mais ne bloquent pas M19 tant qu'aucun seuil n'est défini ici :

```text
provider read timing per provider
external MINOS timing when enabled
external NEXUS timing when enabled
composition phase timing
SQLite file size per snapshot
history-retention cumulative size
number of operational warnings/errors
```

Une intégration optionnelle absente doit produire `UNAVAILABLE`/`DISABLED`, pas une mesure fictive de succès.

## 7. Reproductibilité Windows / Linux

Le même générateur, le même seed et les mêmes budgets sont utilisés sur Windows et Linux.

```text
Windows PASS != Linux PASS
Linux PASS != inferred from Windows
```

Le validateur Windows enregistre la preuve Windows. Une exécution séparée de `scripts/validate-m19.sh` doit enregistrer la preuve Linux. Si elle n'existe pas, l'état reste explicitement `LINUX PROOF MISSING`.

## 8. Politique anti-déplacement des seuils

Après ce commit :

- une optimisation peut faire baisser les temps/mémoire/taille ;
- une correction de mesure peut être acceptée si le protocole était objectivement erroné ;
- un seuil ne peut pas être augmenté simplement parce que le code le dépasse ;
- un changement de fixture/seuil exige une justification dans la PR et l'issue M19, et invalide la comparaison avec la baseline précédente.

Cette règle est un invariant de gouvernance de M19.
