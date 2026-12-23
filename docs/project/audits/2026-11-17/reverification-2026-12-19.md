# Revérification de l'audit du 17 novembre 2026 — 19 décembre 2026

**Base** `origin/main` = `be16d585` (19/12/2026, 3 h 23) · **38 commits** depuis `a04f32bd` · PR #670 à #693 · version produit 1.2.2.
**Suivi du mainteneur** : les changements OpenSpec qui citent les constats (`openspec/changes/archive/` = terminé, `openspec/changes/`
= en cours). Les descriptions de PR n'ont pas pu être lues depuis cette session.

## Verdict

**51 des 54 constats actionnables sont fermés** (26 sans réserve, 25 avec réserve), **3 restent partiels**, et la revérification
en ouvre **5 nouveaux**, dont une **Élevée**. Sur les 8 constats Info, 7 tiennent et 1 ne tient plus. Les dix sprints du
17 novembre sont livrés : sept sont soldés, trois gardent un reliquat, et un **sprint 11** rassemble les nouveaux constats.

Le travail est massif et, sur le fond, il est juste : chaque mesure qui avait ouvert un constat a été rejouée sur la nouvelle
tête, et elle ne retrouve plus le défaut. Exemples : neuf regex passées de 19 s à 1,2 ms sur 80 000 caractères, une connexion
TLS suspendue désormais fermée à 20,9 s, un appel d'orchestration ramené de 320 requêtes de contenu à environ 26 requêtes au
total, la couverture propre de `store-sqlite` passée de 81,15 % à 89,91 % des lignes.

**Ce qui reste n'est presque plus du code : ce sont des décisions.** Six ADR rédigés attendent leur acceptation
(SEC-0173, DATA-0175, BE-0174, DATA-0176, ARCH-0177, ARCH-0178). Les accepter et archiver ceux qu'ils remplacent fermerait
AUD-ARC-26 et AUD-QUA-27, la plus grande part d'AUD-ARC-33, et sortirait AUD-ARC-25 et AUD-ARC-28 de leur gouvernance
transitoire. C'est une décision du mainteneur, pas une tâche d'implémentation.

## Build

`./mvnw clean verify` sur la machine du mainteneur, Windows, JDK 21.0.13.1, worktree détaché sur `be16d585` : **BUILD SUCCESS en
10 min 28**, **5 962 tests** (+487 depuis le 17/11), 0 échec, 19 ignorés, dont **1 262** dans `morpheus-architecture-tests`
(+162), les deux verdicts d'enforcement à **0**. Les cinq tests ignorés de plus sont dans `morpheus-application` et conditionnés à
POSIX (`LocalWritePermissionHardenerTest`, `ScanWorkspaceBoundaryTest`, `LocalSourceInventoryScanBoundaryRefusalTest`) : éteints
sous Windows, ils tournent en CI Linux, ce que le gate d'AUD-TST-30 exige désormais. Journal : `N:\workspace-dev\build-audit-20261219.log`.

## Notes par axe

Recalculées sur les seuls constats **non fermés** (barème inchangé ; un *Partiel* compte pour son poids entier).

| Axe | 17/11 | 19/12 | Ce qui reste |
|---|---|---|---|
| Architecture | 66 | 87 | AUD-ARC-26, AUD-QUA-27 partiels ; AUD-ARC-33 (M), AUD-ARC-34 (F) |
| Qualité | 52 | 95 | AUD-QUA-27 partiel ; AUD-QUA-41 (F) |
| Sécurité | 49 | 76 | AUD-SEC-22 partiel ; AUD-SEC-26 (É), AUD-DEP-42 (M) |
| Tests | 56 | 98 | AUD-QUA-41, AUD-ARC-34 (F) |
| Performance | 47 | 100 | — |
| Dépendances | 87 | 96 | AUD-DEP-42 (M) |

**Deux notes communiquent faux, à savoir avant de les citer.** *Sécurité* compte **deux fois le même défaut** : le reste
d'AUD-SEC-22 *est* AUD-SEC-26, si bien qu'une seule correction de quelques lignes fait remonter l'axe de 76 à 96. *Performance* à
100 ne veut pas dire que tous les coûts sont tenus : quatre réserves écrites subsistent (un rapport qualité relit encore quatre fois
le contenu, pagination portfolio par `OFFSET`, `1 + P` requêtes par commande CLI, tests de coût qui comptent des appels de port et
non des requêtes SQL), aucune assez grave pour rester un constat.

## Les trois partiels

- **AUD-SEC-22** (Élevée, sprint 3) — toutes les routes d'écriture exigent maintenant la capacité locale, décidée par SEC-0171.
  Mais le fichier qui publie cette capacité fuit : voir AUD-SEC-26.
- **AUD-ARC-26** (Moyenne, sprint 7) — le code est conforme, mais SEC-0129, qui dit le contraire, est toujours *Acceptée*, et son
  remplaçant SEC-0173 est *Proposée* : deux ADR actifs portent la même décision, ce que `rules/adr.md` refuse.
- **AUD-QUA-27** (Moyenne, sprint 8) — les classes mortes sont retirées et une porte les refuse. Il manque l'ADR qui remplace
  DATA-0125 : DATA-0175 est rédigé, pas en vigueur.

## Les cinq nouveaux constats (sprint 11)

- **AUD-SEC-26 (Élevée, S)** — `LocalApiCapabilityFile.publish` crée le fichier avec les droits de l'umask (`Files.createFile`), puis
  le passe en `rw-------`. Si le répertoire de données existe déjà et que les autres comptes peuvent le traverser (`--data-dir` ou
  variable d'environnement vers un dossier existant ; `hardenDirectory` préserve un répertoire préexistant), un autre compte qui ouvre
  le fichier dans cette fenêtre garde son descripteur et lit le jeton écrit ensuite. **Reproduit avec deux comptes : 108 jetons
  lus sur 200 publications.** Le répertoire par défaut, créé en 0700, ferme la fenêtre. Correction : créer le fichier avec
  l'attribut `rw-------` d'emblée. C'est le mode d'échec propre au correctif d'AUD-SEC-22.
- **AUD-DEP-42 (Moyenne, S)** — Jackson 3.3.0 est visé par trois avis du 15/12, corrigés en 3.3.1 (sorti le 13/12) :
  CVE-2026-142546 (déni de service dans databind, CVSS v3 5,9 / v4 8,2 ; que le scan OWASP quotidien, seuil 7,0, échoue ou non dépend du score qu'il retient, non vérifié), CVE-2026-142547
  (collisions de hachage dans jackson-core) et CVE-2026-150521 (contournement du validateur de types polymorphes). MORPHEUS lit des
  octets non fiables par Jackson (corps HTTP bornés à 64 Kio, trames MCP). Quatre outils du build ont aussi une GA plus récente
  (sqlite-jdbc 3.55.0.0, dependency-check 13.1.0, surefire 3.7.0, Maven 3.10.3).
- **AUD-ARC-33 (Moyenne, M)** — quatre ADR *Acceptée* décrivent un état disparu : DATA-0125, BE-0020 et BE-0035 nomment des classes
  supprimées et citent des tests qui n'existent plus ; ADR-0155 nomme encore `MorpheusProjectSyncApiService` comme racine de
  composition, ce qui est faux depuis #690. Aucun gate ne résout les chemins cités par une section de conformité.
- **AUD-QUA-41 (Faible, S)** — un `### Requirement:` écrit en exemple dans un bloc de code *hors* d'une section de delta est encore
  compté comme exigence sautée, et la lecture passe en `PARTIAL` avec un diagnostic qui ne correspond à rien. C'est la réserve
  d'AUD-QUA-29 : l'exclusion des blocs de code n'a été posée que dans les sections de delta.
- **AUD-ARC-34 (Faible, S)** — la porte des types publics sans appelant exempte tout le module SDK, hôte de plugins compris, alors
  que SEC-0173 déclare l'hôte « jugé comme tout code du produit » ; la porte des méthodes, elle, ne dispense que le SPI.

## Écarts avec le suivi

Le suivi a été lu ainsi : un changement OpenSpec archivé vaut constat traité, un changement encore actif vaut partiel. Deux
écarts sont réels :

- **AUD-QUA-29** est déclaré traité, mais un cas reste : c'est AUD-QUA-41.
- **AUD-SEC-22** est déclaré partiel, mais au titre d'un changement sans rapport (la table des statuts HTTP) ; le vrai reste est la
  fuite du fichier de capacité.

Pour douze autres constats, le suivi est **plus prudent que le code** : sept changements restent actifs pour des cases de
vérification (validateurs à rejouer, rejeu manuel, test d'intégration « à écrire ») ou pour une ADR à accepter, alors que l'action
de chaque constat est livrée et tenue par un test. Ces douze constats sont ici fermés : sans réserve pour AUD-PRF-26, ARC-27,
ARC-29, ARC-31 et QUA-38, avec une réserve qui dit ce que le changement actif garde pour AUD-PRF-21, ARC-25, ARC-28, QUA-28,
QUA-30, QUA-33 et QUA-35. Archiver ces changements alignerait le suivi sur le code.

## Réserves qui méritent un œil

Parmi les 25 fermetures avec réserve, celles qui pourraient redevenir des constats :

- **AUD-ARC-25** — le test d'intégration `MorpheusApiProjectSyncIntegrationTest` n'est pas écrit, et un projet dont le provider
  n'est pas embarqué ne marque pas sa synchronisation en échec.
- **AUD-QUA-28** — neuf méthodes publiques restent sans appelant de production, et trois sont excusées *parce que des tests les
  lisent* : c'est exactement le trou que le constat reprochait, revenu par la liste d'exceptions.
- **AUD-TST-31** — la mesure conservée de `store-sqlite` date du 15/12 (`e9f6ea9f`) ; les sprints 5, 6 et 10 ont lourdement
  modifié le module depuis, et aucune mesure n'est conservée à `be16d585`.
- **AUD-SEC-19** — la borne de connexions est par processus, pas par adresse (SEC-0170, assumé) : un client qui rouvre ses
  connexions toutes les 20 s occupe toujours tout le serveur.
- **AUD-QUA-33** — le budget des packs de politique reste écrit deux fois dans `PolicyPackService` au lieu d'appeler `PolicyBudgets`.

## Méthode

Un agent par groupe de sprints, un pour les Info, lecture directe du code, aucun serveur d'indexation. Pour chaque constat : la
preuve d'origine est-elle encore là, la correction est-elle complète au regard de l'action, le test est-il actif, la mesure qui
avait ouvert le constat retrouve-t-elle le défaut, et quel est le mode d'échec propre au correctif. Ce dernier geste a produit
les deux nouveaux constats les plus utiles (AUD-SEC-26, AUD-QUA-41). Rejeux : regex et lecteurs OpenSpec compilés hors du dépôt,
serveur HTTPS minimal configuré comme le bootstrap, deux comptes système pour la fuite du fichier de capacité (supprimés
ensuite), tests de coût de l'orchestration et des politiques avec une violation plantée qui les fait rougir. Les avis Jackson ont
été revérifiés à la consolidation, et le troisième (CVE-2026-150521) y a été trouvé.

## Angles morts de cette passe

- Les descriptions des PR #670 à #693 n'ont pas été lues : la session n'a pas accès à l'API GitHub du dépôt.
- Aucune mesure de couverture conservée à `be16d585` : celle de `store-sqlite` date de `e9f6ea9f`.
- Les tests de coût des stores SQLite n'ont pas été rejoués ici (pilote `sqlite-jdbc` inaccessible) ; ils passent dans le build du
  mainteneur.
- La version de `reactor-core` apportée par `reactor-bom` 2025.0.9 n'a pas pu être lue (Maven Central inaccessible) ; elle est
  déduite.
- Les ACL Windows du fichier de capacité n'ont pas été rejouées : la fuite d'AUD-SEC-26 est démontrée sur POSIX.
