# Revérification de l'audit du 17 novembre 2026 — 24 décembre 2026

**Base** `origin/main` = `3d805c9f` · **11 commits** depuis `b2f32d14` (revérification du 23 décembre) · PR #705 à #715 ·
version produit 1.2.2 · 330 fichiers modifiés. **Suivi du mainteneur** : messages de commit et changements OpenSpec ; les
descriptions de PR n'ont pas été lues. Le dossier de cet audit est **versionné depuis la PR #705** : la version commitée est
celle que j'avais écrite, aux fins de ligne près.

## Verdict

**Les onze sprints sont soldés. Les 60 constats actionnables sont fermés**, 39 sans réserve et 21 avec une réserve écrite.

| | 19/12 | 22/12 | 23/12 | 24/12 |
|---|---|---|---|---|
| Fermés sans réserve | 26 | 25 | 29 | 39 |
| Fermés avec réserve | 25 | 26 | 28 | 21 |
| Partiels | 3 | 3 | 0 | 0 |
| Ouverts | 5 | 6 | 3 | 0 |

La PR #705 ferme les trois Faibles du sprint 11. Ses commits portent chacun la trace rouge d'avant la correction et une
violation plantée pour la porte qui change. Les PR #700, #706, #707 et #711 lèvent en plus **dix réserves**, dont celle
d'AUD-ARC-33 : un test résout désormais chaque source que cite un ADR. **Plus aucun changement OpenSpec n'est actif** : les
sept que je signalais hier sont archivés, et les tâches qui restaient ouvertes ont été faites, pas cochées. Les deux tests qui
manquaient existent (`MorpheusApiProjectSyncIntegrationTest`, `ExtensionRoutesResponseWritingParityTest`), et le rejeu manuel de
la CLI est consigné.

## Build

`./mvnw clean verify` sur la machine du mainteneur, Windows, JDK 21.0.13.1, worktree détaché sur `3d805c9f` : **BUILD SUCCESS en 10 min 31**, **6 002 tests** (+28 depuis le 23), 0 échec, 22 ignorés, dont **1 273** dans `morpheus-architecture-tests` (+7), les deux verdicts d'enforcement à **0**.
Journal : `N:\workspace-dev\build-audit-20261224.log`.

## Notes par axe

**Ces notes trompent : à savoir avant de les lire.** Elles passent toutes à 100 parce que le barème ne compte que les
constats non fermés, et il n'en reste aucun. Elles ne disent rien des **21 réserves** ci-dessous, qui sont désormais la seule
matière restante de cette campagne. Une réserve porte encore sur une Élevée (AUD-SEC-19).

| Axe | 17/11 | 19/12 | 22/12 | 23/12 | 24/12 |
|---|---|---|---|---|---|
| Architecture | 66 | 87 | 87 | 99 | 100 |
| Qualité | 52 | 95 | 95 | 99 | 100 |
| Sécurité | 49 | 76 | 75 | 99 | 100 |
| Tests | 56 | 98 | 98 | 98 | 100 |
| Performance | 47 | 100 | 100 | 100 | 100 |
| Dépendances | 87 | 96 | 95 | 99 | 100 |

## Constats fermés dans cette passe

| Constat | Avant | Preuve à `3d805c9f` |
|---|---|---|
| AUD-QUA-41 (F) | Ouvert | `OpenSpecRequirementDeltaReader` saute un titre d'exigence d'un bloc refermé avant de juger la section ; après un bloc jamais refermé, le titre reste compté et nommé. Trois tests rouges avant la correction. |
| AUD-DEP-43 (F) | Ouvert | La règle de CVE-2026-119586 a quitté le fichier de suppressions et les tables du contrat ; `suppressedDetections=2`. |
| AUD-ARC-34 (F) | Ouvert | La porte des types publics ne dispense du SDK que le SPI et juge l'hôte. Un type planté dans l'hôte est refusé, un type planté dans le SPI ne l'est pas. |
| AUD-ARC-33 (M) | avec réserve | `AdrSourceCitationTest` exige que chaque chemin et chaque test cité par un ADR du registre existe, membre compris. Les quatre mentions sans source ont leur raison dans une table de faits. |
| AUD-DEP-31 (M) | avec réserve | Le commentaire `pom.xml:111-113` dit maintenant juste : le SDK déclare reactor-core 3.9.x, l'import tient la ligne 2025.0.x qualifiée (#706). |
| AUD-QUA-29 (M) | avec réserve | Sa réserve était AUD-QUA-41. |
| AUD-QUA-33 (M) | avec réserve | `PolicyPackService` appelle `PolicyBudgets.requireRoomFor*` au lieu d'écrire le refus en ligne (#711). |
| AUD-PRF-22 (M) | avec réserve | Le rapport qualité lit une fois le contenu et les exigences (#707), tenu par `QualityReportReadCostTest`. p95 M19 de 1 259 ms à 219 ms sous Linux et 383 ms sous Windows (#708). |
| AUD-DEP-36 (F) | avec réserve | sonar-maven-plugin 5.9.0.7382 (#700). |
| AUD-ARC-30 (M) | avec réserve | SEC-0173 accepté, et l'hôte jugé par la porte (AUD-ARC-34). |

L'Info **AUD-DEP-39** repasse à « Tient » : Jackson, dependency-check, Surefire, Maven et sqlite-jdbc sont aux versions que le
relevé du 19 décembre donnait comme dernières. Seul sqlite-jdbc 3.55.0.0 a été revérifié aujourd'hui ; les autres relevés datent
du 19.

## Les 21 réserves, par nature

Chacune est écrite en entier dans `findings.json`. Seize dataient du 19 décembre. Sept ont été relues par une commande sur
`3d805c9f` (inchangées) ; les neuf autres ont été confrontées au diff, qui n'en lève aucune (#710 et #711 touchent
`store-sqlite`, sujet d'AUD-TST-31, sans y conserver de mesure).

**Choix écrits, à ne pas rouvrir sans raison nouvelle** (7) :

- AUD-SEC-19 (Élevée) : bornes TLS par processus, pas par adresse. Un client qui rouvre ses connexions peut occuper tout le
  plafond ; le terminateur par adresse n'est que recommandé (SEC-0170).
- AUD-SEC-24 : refus dégradé `UNAVAILABLE` plutôt qu'un 429 nommé.
- AUD-DEP-38 : sommes de contrôle strictes, mais pas les sommes de confiance du résolveur.
- AUD-PRF-29 : 1 + P requêtes par commande CLI, l'option d'une requête unique n'a pas été retenue.
- AUD-ARC-25 : le refus d'un provider non embarqué n'écrit pas d'état de synchronisation.
- AUD-ARC-28 : cycle adapter↔runtime borné à 13 arêtes, pas résorbé.
- AUD-TST-33 : maximum du crédit emprunté au sommet de sa fenêtre.

**Limites d'un contrôle, que rien ne garde encore** (7) :

- AUD-QUA-27 : la porte des types cherche le nom simple, deux homonymes se couvrent.
- AUD-QUA-28 : neuf méthodes excusées, dont trois parce que des tests les lisent.
- AUD-QUA-30 : la façade remote garde son échelle 400/500, exemptée par nom.
- AUD-QUA-35 : aucune règle ne borne la longueur d'une méthode. 14 méthodes dépassent 60 lignes, selon une heuristique
  d'accolades qui ne voit pas les signatures sur plusieurs lignes.
- AUD-QUA-39 : aucun identifiant de constat dans les sources principales, mais aucun test ne le refuse.
- AUD-TST-29 : la règle sur les parcours d'arbre est nominale ; `scripts/check-diff-coverage.py:186` lui échappe.
- AUD-QUA-31 : une partie des sorties d'erreur de la CLI n'est tenue que par une règle textuelle.

**Résidus mesurables** (7) :

- AUD-PRF-21 : le test de coût compte des appels de ports, pas des requêtes SQL ; sa Javadoc annonce deux tests rouges, le
  rejeu du 19 n'en a vu qu'un.
- AUD-PRF-25 : pagination du portfolio par `OFFSET`, en O(offset) sur une page profonde.
- AUD-TST-31 : pas de mesure conservée de la couverture de `store-sqlite` depuis le 15/12, alors que #710 et #711 y ajoutent un
  verrou de préparation. Le seuil par module tient au build.
- AUD-TST-35 : un `assertNotNull(server)` seul dans un test qui promet d'exercer l'EOF.
- AUD-QUA-32 : six copies de `Invoke-Native` dans les validateurs.
- AUD-QUA-36 : 47 méthodes de service rendent `Map<String, Object>`.
- AUD-DEP-30 : la « ligne Reactor maintenue » est une constante écrite à la main.

## Le nouveau code des zones critiques

Relu sans constat :

- **Verrou de préparation SQLite** (#710, #711) : `SqliteInitializationGate`, un verrou équitable par base et par processus. Les
  connexions qui trouvent le schéma à jour se vérifient ensemble ; une seule prépare. Le verrou est rendu dans un `finally`, et
  `verify` puis `prepare` sont appelés l'un après l'autre, jamais imbriqués (pas de montée de verrou). L'attente est bornée à
  60 s, avec un refus nommé `SQLITE_BUSY`. Entre deux processus, `busy_timeout` reste la seule attente, ce que dit le commit.
  Le `PRAGMA busy_timeout = ` concaténé porte un entier borné, et le faux positif est accepté par le mainteneur dans la
  configuration du superviseur (#715).
- **Relais du `Retry-After`** (#714) : la façade remote recopie l'en-tête d'un refus du serveur local, en loopback, par le même
  chemin que `Allow`. Il ne passe aucune donnée d'un tiers.

## Angles morts de cette passe

Le scan OWASP n'a pas été relancé. Aucune couverture n'a été mesurée hors du gate du build. La réécriture du registre des ADR
(#701) n'a pas été comparée règle par règle à ses originaux, mais `AdrSourceCitationTest` garde maintenant les citations du
registre.

## Et maintenant

La campagne du 17 novembre est soldée. Ce qui reste n'appelle pas de sprint : les réserves « limites d'un contrôle » sont les
seules qui pourraient se transformer en défaut sans que le build le voie, et AUD-QUA-39, AUD-QUA-35 et AUD-TST-29 se
ferment chacune par une règle courte. Un prochain audit complet partirait d'une base propre.
