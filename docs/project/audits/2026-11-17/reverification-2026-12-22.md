# Revérification de l'audit du 17 novembre 2026 — 22 décembre 2026

**Base** `origin/main` = `a8b7530b` · **2 commits** depuis `be16d585` (revérification du 19 décembre) · PR #694 et #665 ·
version produit 1.2.2. **Suivi du mainteneur** : messages de commit et changements OpenSpec ; ni l'API GitHub du dépôt ni `gh`
n'ont répondu, les descriptions de PR n'ont pas été lues.

## Verdict

Passe courte : les deux commits ne font que monter des dépendances (Dependabot groupé, #694 : `actions/setup-java`,
`github/codeql-action`, Surefire 3.7.0, wrapper Maven 3.10.3, SDK MCP 2.2.1, sqlite-jdbc 3.55.0.0 ; et la montée seule de
`codeql-action`, #665). Aucun constat ouvert ou partiel du 19 décembre n'est traité : **les six ADR restent « Proposée »,
AUD-SEC-26 et la part Jackson d'AUD-DEP-42 sont inchangés**.

La passe déplace deux choses :

- **AUD-DEP-31 passe de *Fermé* à *Fermé avec réserve*.** Le gate de ligne Reactor a joué son rôle : la montée du SDK MCP n'est
  passée qu'avec une entrée de table qualifiée et prouvée. Mais le commentaire du POM racine dit encore une chose fausse.
- **Un constat Faible est ouvert, AUD-DEP-43** : la suppression de CVE-2026-119586 reste après le passage à SQLite 3.55, hors de
  la plage que vise l'avis.

Bilan : **51 des 54 constats actionnables du 17 novembre restent fermés** (25 sans réserve, 26 avec), 3 partiels, et le
sprint 11 compte désormais **6 constats ouverts**.

## Build

`./mvnw clean verify` sur la machine du mainteneur, Windows, JDK 21.0.13.1, worktree détaché sur `a8b7530b` : **BUILD SUCCESS en 9 min 59**, **5 962 tests** (autant que le 19), 0 échec, 19 ignorés, dont **1 262** dans `morpheus-architecture-tests`, les deux verdicts d'enforcement à **0**. Les montées de Surefire 3.7.0, du wrapper Maven 3.10.3, du SDK MCP 2.2.1 et de sqlite-jdbc 3.55.0.0 passent donc tout le réacteur sous Windows.
Journal : `N:\workspace-dev\build-audit-20261222.log`.

## Notes par axe

Recalculées sur les seuls constats **non fermés** (barème inchangé ; un *Partiel* compte pour son poids entier).

| Axe | 17/11 | 19/12 | 22/12 | Ce qui bouge |
|---|---|---|---|---|
| Architecture | 66 | 87 | 87 | — |
| Qualité | 52 | 95 | 95 | — |
| Sécurité | 49 | 76 | 75 | AUD-DEP-43 (F) |
| Tests | 56 | 98 | 98 | — |
| Performance | 47 | 100 | 100 | — |
| Dépendances | 87 | 96 | 95 | AUD-DEP-43 (F) |

**Deux notes communiquent toujours faux, à savoir avant de les lire.** *Sécurité* compte deux fois le même défaut : le reste
d'AUD-SEC-22 *est* AUD-SEC-26, et une correction de quelques lignes la ferait remonter de 75 à 95. *Performance* à 100 ne veut
pas dire que tous les coûts sont tenus : quatre réserves écrites subsistent (voir la passe du 19 décembre).

## Constats revérifiés

### AUD-DEP-31 — Fermé → **Fermé avec réserve**

La PR #694 monte `mcp-sdk.version` de 2.1.0 à 2.2.1. Le POM de `mcp-core` 2.2.1 (dépôt local Maven) déclare `reactor-core`
**3.9.0** ; le POM racine importe `reactor-bom` 2025.0.9, soit `reactor-core` **3.8.9**. Le gate
`DependencyLineCurrencyTest` a forcé, dans la même PR, l'entrée `QUALIFIED_REACTOR_LINE_BY_MCP_SDK = {"2.2.1": "2025.0"}`, et
la qualification est écrite dans `docs/developer/specifications/dependency-line-currency.md` (lignes 41 à 45) : les sources du
SDK n'emploient ni `bufferTimeout`, ni `windowTimeout`, ni `fairBackpressure`, et les tests réels du transport, de MINOS, de
NEXUS, du serveur MCP et de la CLI STDIO passent sur 3.8.9. C'est exactement ce que demandait le constat.

**Réserve.** Le commentaire qui précède l'import de `reactor-bom` (`pom.xml:111`) dit encore « The MCP SDK is built on
reactor-core 3.7.x ». C'est faux depuis 2.2.1, et c'est le premier endroit que lit un contributeur qui monte la version. Le test
ne lit pas cette phrase. Le SDK tourne donc une ligne mineure sous celle de sa compilation : la décision est assumée et prouvée,
mais elle est mal écrite là où on la cherche.

### AUD-DEP-42 — reste **Ouvert**, en partie résorbé

`jackson.version` est toujours 3.3.0 (`pom.xml:56`) : les trois avis (CVE-2026-142546, CVE-2026-142547, CVE-2026-150521),
corrigés en 3.3.1, restent la part principale. Des quatre versions disponibles citées le 19 décembre, la PR #694 en a intégré
trois (sqlite-jdbc 3.55.0.0, Surefire 3.7.0, Maven 3.10.3). `dependency-check` reste en 13.0.0. La montée de Jackson touche aussi
l'épinglage textuel de `D2RepositoryHardeningArchitectureTest`.

### AUD-DEP-40 — **Tient**, avec une réserve nouvelle

Les trois règles de suppression restent bornées et justifiées, mais celle de CVE-2026-119586 ne sert plus : voir AUD-DEP-43.

### Inchangés, relus dans le code

| Constat | Statut | Constat à `a8b7530b` |
|---|---|---|
| AUD-SEC-26 | Ouvert | `LocalApiCapabilityFile.java:42-45` : `Files.createFile`, puis `hardenFile`, puis `writeString` ; le fichier existe toujours lisible avant d'être durci |
| AUD-SEC-22 | Partiel | son reste est AUD-SEC-26 |
| AUD-ARC-26, AUD-QUA-27 | Partiel | SEC-0173, DATA-0175, BE-0174, DATA-0176, ARCH-0177, ARCH-0178 toujours « Proposée » ; SEC-0129 toujours dans le registre |
| AUD-ARC-33 | Ouvert | DATA-0125, BE-0020, BE-0035 toujours acceptés dans le registre |
| AUD-ARC-34 | Ouvert | `UnreferencedPublicTypeArchitectureTest.java:63` exempte toujours `morpheus-provider-sdk` |
| AUD-QUA-41 | Ouvert | aucun changement dans les lecteurs OpenSpec |

Le commit #694 touche aussi `BoundedStdioClientTransport.java` et `PageArguments.java` (deux lignes chacun, adaptation à l'API
du SDK MCP 2.2.1) : aucun constat fermé n'en dépend, et le build les exerce.

## Nouveau constat

### AUD-DEP-43 — La suppression de CVE-2026-119586 survit au passage à SQLite 3.55 (Faible, Dépendances et Sécurité, S)

**Preuve.** `config/dependency-check-suppressions.xml:21-36` porte `<suppress base="true">` sur CVE-2026-119586, avec une note
qui cite la plage de l'avis, « through 3.54.1 ». Depuis la PR #694, `pom.xml:51` livre `sqlite-jdbc` 3.55.0.0 ; la PR n'a changé
dans ce fichier que la version citée dans une autre note. L'avis vise l'interpréteur en ligne de commande de SQLite jusqu'à
3.54.1, correctif en 3.54.2 et au-delà (Debian security tracker, OpenCVE). L'attribut `base="true"` exempte la règle de
`failBuildOnUnusedSuppressionRule`.

**Impact.** Risque nul aujourd'hui : la règle ne nomme que cette CVE, sur les seules bibliothèques natives du pilote. Mais une
règle qui ne supprime plus rien reste dans la table exacte des détections éteintes, et la clé de
`config/dependency-check-suppression-ratchets.properties`, qui ne doit que baisser, reste haute d'une unité. C'est justement
l'exemption `base="true"` qui empêche tout outil de le voir : la règle ne partira que si quelqu'un relit sa note.

**Action.** Retirer la règle, baisser la clé du cliquet dans le même changement (justification dans la PR) et mettre à jour
`DependencyCheckSuppressionContractTest`. Pour garder une protection contre un retour en arrière du pilote, remplacer
`base="true"` par un test qui échoue quand la version livrée sort de la plage de l'avis.

**Limite.** Le scan OWASP n'a pas été rejoué : que la règle ne serve plus est déduit de la plage de l'avis et de la version
livrée, pas observé dans un rapport.

## Ce que le mainteneur peut faire maintenant

1. **AUD-SEC-26** (Élevée, S) : créer le fichier de capacité avec les droits `rw-------` dès sa création. Ferme aussi le reste
   d'AUD-SEC-22.
2. **AUD-DEP-42** (Moyenne, S) : Jackson 3.3.1 et l'épinglage D2 qui va avec.
3. **Accepter les six ADR proposés** et archiver ceux qu'ils remplacent : ferme AUD-ARC-26, AUD-QUA-27 et l'essentiel
   d'AUD-ARC-33.
4. Au même passage : retirer la suppression de CVE-2026-119586 (AUD-DEP-43) et corriger le commentaire `pom.xml:111` (réserve
   d'AUD-DEP-31).

## Rappel

Le dossier `docs/project/audits/2026-11-17/` n'est **toujours pas commité** (`git status` : non suivi), et la ligne d'index de
`docs/project/audits/README.md` est une modification locale. Rien de cet audit n'existe encore dans `origin/main`.
