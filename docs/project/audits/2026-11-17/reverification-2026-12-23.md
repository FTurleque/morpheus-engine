# Revérification de l'audit du 17 novembre 2026 — 23 décembre 2026

**Base** `origin/main` = `b2f32d14` · **5 commits** depuis `a8b7530b` (revérification du 22 décembre) · PR #700 à #704 ·
version produit 1.2.2 · 354 fichiers modifiés, dont la réécriture du registre des ADR. **Suivi du mainteneur** : messages de
commit et changements OpenSpec ; les descriptions de PR n'ont pas été lues.

## Verdict

**Les dix sprints du 17 novembre sont soldés.** Les trois partiels du 19 décembre sont fermés, et trois des six constats du
sprint 11 aussi, dont la seule Élevée. Il reste **trois constats Faibles** : AUD-QUA-41, AUD-ARC-34 et AUD-DEP-43.

| | 19/12 | 22/12 | 23/12 |
|---|---|---|---|
| Fermés sans réserve | 26 | 25 | 29 |
| Fermés avec réserve | 25 | 26 | 28 |
| Partiels | 3 | 3 | 0 |
| Ouverts | 5 | 6 | 3 |

Ce qui a changé :

- **AUD-SEC-26 (Élevée) est corrigé, et la correction tient à l'épreuve** (PR #703). Le fichier de capacité locale naît
  privé, au lieu d'être rendu privé après coup. Rejoué ici avec deux comptes : l'ancienne séquence laissait l'autre compte lire
  195 jetons sur 200, la nouvelle ne lui laisse ouvrir aucun descripteur. AUD-SEC-22, dont c'était le reste, se ferme avec lui.
- **Les six ADR en attente sont acceptés** (22/12, PR #701), et les ADR qu'ils remplacent sont archivés. AUD-ARC-26 et
  AUD-QUA-27 se ferment ; AUD-ARC-33 se ferme avec une réserve.
- **Jackson 3.3.1 et dependency-check 13.1.0** (PR #700) ferment AUD-DEP-42.

## Build

`./mvnw clean verify` sur la machine du mainteneur, Windows, JDK 21.0.13.1, worktree détaché sur `b2f32d14` : **BUILD SUCCESS en 10 min 54**, **5 974 tests** (+12 depuis le 22), 0 échec, 22 ignorés, dont **1 266** dans `morpheus-architecture-tests` (+4), les deux verdicts d'enforcement à **0**. Les trois tests ignorés de plus sont deux dans `morpheus-application` et un dans `morpheus-api`. Ceux de `morpheus-application` sont des tests POSIX de création privée, éteints sous Windows et exécutés en CI Linux ; celui de `morpheus-api` n'a pas été identifié.
Journal : `N:\workspace-dev\build-audit-20261223.log`.

## Notes par axe

Recalculées sur les seuls constats **non fermés** (barème inchangé).

| Axe | 17/11 | 19/12 | 22/12 | 23/12 | Ce qui reste |
|---|---|---|---|---|---|
| Architecture | 66 | 87 | 87 | 99 | AUD-ARC-34 (F) |
| Qualité | 52 | 95 | 95 | 99 | AUD-QUA-41 (F) |
| Sécurité | 49 | 76 | 75 | 99 | AUD-DEP-43 (F) |
| Tests | 56 | 98 | 98 | 98 | AUD-QUA-41, AUD-ARC-34 (F) |
| Performance | 47 | 100 | 100 | 100 | — |
| Dépendances | 87 | 96 | 95 | 99 | AUD-DEP-43 (F) |

**À savoir avant de lire ces notes.** Le barème ne compte que les constats non fermés. Il ne voit pas les **28 réserves**
écrites sur des constats fermés avec réserve. Exemples : aucun contrôle ne garde les chemins cités par les ADR (AUD-ARC-33),
le commentaire du POM sur Reactor est faux (AUD-DEP-31), et quatre réserves de coût restent sur l'axe Performance. Une note de
99 dit « plus de défaut ouvert de cette campagne », pas « plus rien à surveiller ». Le double compte de l'axe Sécurité
(AUD-SEC-22 et AUD-SEC-26) a disparu avec la correction.

## Constats revérifiés

### AUD-SEC-26 — Ouvert → **Fermé**

`LocalApiCapabilityFile.publish` passe désormais par `LocalWritePermissionHardener.createPrivateFile`. Cette méthode crée le
fichier en une seule opération, `Files.createFile` avec les droits `rw-------` en POSIX ou, sous Windows, une ACL qui ne nomme
que le compte d'exécution. Elle relit ensuite les droits et refuse un fichier qui ne naîtrait pas privé. Le jeton n'est écrit
qu'après. Une règle de `LocalApiTrustBoundaryArchitectureTest` interdit à `LocalApiCapabilityFile` de créer le fichier
elle-même.

Le test que demandait le constat existe. `LocalWritePermissionHardenerTest#createsAPrivateFileWithItsFinalPosixPermissionsInADirectoryOthersCanTraverse`
lit le mode **au moment de la création**, par un observateur, dans un répertoire `rwxr-xr-x` et sous un umask qui laisse lire.
Il ne se contente pas de l'état final. Les cas Windows ont leurs propres tests.

**Rejeu.** OpenJDK 21, deux comptes, répertoire de données en `0755`, umask `022`, 200 publications. Un second compte tente
d'ouvrir le fichier en boucle et lit par les descripteurs qu'il garde :

| Séquence | Descripteurs obtenus | Jetons lus |
|---|---|---|
| ancienne (`createFile`, puis restriction, puis écriture) | 2 953 | 195 / 200 |
| nouvelle (`createFile` avec les droits définitifs) | 0 | 0 |

`SECURITY.md` (ligne 109) décrit la création privée et un cas propre à Windows : un serveur lancé en élevé reste lisible par
le compte qui l'exécute. Le changement OpenSpec est archivé (PR #704).

### AUD-SEC-22 — Partiel → **Fermé**

Son reste était AUD-SEC-26. Toutes les routes, hors `health` et `readiness`, exigent la capacité locale (ADR-0171), et le
fichier qui la publie n'est plus jamais lisible par un autre compte.

### AUD-ARC-26 — Partiel → **Fermé**

SEC-0173 est accepté le 22/12. SEC-0129 est déplacé dans `docs/project/history/adr/`, marqué « Remplacée par ADR-0173 ».
`contracts/public-surfaces.tsv` cite ADR-0173 aux trois lignes qui citaient ADR-0129. Plus aucun ADR actif ne dit que le
launcher ignore le SDK.

**Écart avec le suivi.** Le changement `remove-the-unserved-provider-plugin-mcp-tool` n'a plus aucune case ouverte, mais il
n'est pas archivé.

### AUD-QUA-27 — Partiel → **Fermé avec réserve**

DATA-0175, BE-0174 et DATA-0176 sont acceptés. DATA-0125, BE-0020 et BE-0035 sont archivés. Le code était déjà propre le 19.
La réserve reste : la porte des types sans appelant cherche le nom simple, si bien que deux types homonymes se couvrent.

**Écart avec le suivi.** `give-every-public-type-of-the-product-a-production-caller` garde trois cases ouvertes, et
`publish-a-project-through-the-provider-it-was-registered-with` en garde deux.

### AUD-ARC-33 — Ouvert → **Fermé avec réserve**

Les trois ADR obsolètes sont remplacés et archivés, et ADR-0155 ne nomme plus `MorpheusProjectSyncApiService`. J'ai refait le
contrôle à la main sur les 60 ADR du registre, tous acceptés : chaque chemin de fichier, et chaque nom de test ou de classe cité
en span de code, se résout dans l'arbre. Les six mentions non résolues à première lecture sont légitimes : une option écartée,
un interdit (« ne pas ajouter de `module-info.java` »), et des workflows que mon script avait exclus à tort.

**Réserve.** La seconde moitié de l'action n'est pas faite : aucun contrôle ne résout les chemins et les tests qu'un ADR cite.
Le registre est juste aujourd'hui parce qu'il vient d'être réécrit en entier ; rien ne le garde juste au prochain renommage.

### AUD-DEP-42 — Ouvert → **Fermé**

La PR #700 passe `jackson.version` à 3.3.1 et `dependency-check.maven.plugin.version` à 13.1.0. Les copies que les gates
comparent au POM suivent. Avec la PR #694, les cinq versions du constat sont intégrées. Le scan OWASP n'a pas été relancé ici.

### AUD-DEP-31 — reste **Fermé avec réserve**

Reactor passe en 2025.0.10, toujours sur la ligne qualifiée. La réserve du 22/12 est inchangée : `pom.xml:111` dit encore
« The MCP SDK is built on reactor-core 3.7.x ».

### Restent ouverts

| Constat | À `b2f32d14` |
|---|---|
| AUD-DEP-43 (Faible) | La suppression `base="true"` de CVE-2026-119586 est toujours là (`suppressedDetections=3`). Sa note dit de la retirer quand « a later driver clears it » : c'est le cas depuis sqlite-jdbc 3.55.0.0. |
| AUD-ARC-34 (Faible) | `UnreferencedPublicTypeArchitectureTest.java:62-63` exempte toujours tout `morpheus-provider-sdk`, hôte compris. |
| AUD-QUA-41 (Faible) | Dans `OpenSpecRequirementDeltaReader`, le contrôle `currentKind == null` précède toujours le saut des lignes clôturées. |

## La réécriture du registre des ADR (PR #701)

Le registre passe de 87 à 60 décisions, sur trois gabarits. Les textes retirés vont de `docs/architecture/adr/archive/` à
`docs/project/history/adr/` (129 textes et un index). Le changement est large : j'ai vérifié ce qu'un audit peut tenir sans relire les
129 textes un par un.

- **Les règles suivent.** `.claude/CLAUDE.md`, `rules/adr.md` et `rules/documentation.md` nomment le nouvel emplacement, et le
  dossier `history/` est déclaré dans l'arborescence figée de `docs/`.
- **Aucune citation vivante ne pointe dans le vide.** Hors relevés datés, les chemins d'ADR cités par le code, les tests, les
  règles et la documentation vivante se résolvent tous. Les seuls renvois vers l'historique sont des liens « Remplace » et des
  fixtures de test.
- **ADR-0167 est reclassé.** La décision sur les deux échelles de couverture vit désormais dans
  `docs/developer/QUALITY_BUDGETS.md`, et `config/m21-per-module-coverage-floors.properties` y renvoie. Aucune règle ni aucun test
  ne cite plus ADR-0167.
- **Un nouveau compteur de dette.** `StaticOperationalRuntimeUsersArchitectureTest.MAIN_USERS=6` relève d'ADR-0115.

Je n'ai pas comparé règle par règle chaque ADR fusionné à ses originaux. Le commit dit l'avoir fait (« restore the rules the
rewrite had dropped or narrowed ») ; c'est un angle mort de cette passe.

## Ce que le mainteneur peut faire maintenant

Il ne reste que trois constats Faibles, tous de taille S :

1. **AUD-DEP-43** : retirer la règle de CVE-2026-119586 et baisser `suppressedDetections` à 2.
2. **AUD-QUA-41** : déplacer le saut des lignes clôturées avant le contrôle `currentKind == null`.
3. **AUD-ARC-34** : ne dispenser du SDK que le paquet du SPI.

Au même passage : corriger le commentaire de `pom.xml:111`, archiver `remove-the-unserved-provider-plugin-mcp-tool`, et
envisager le contrôle des chemins cités par les ADR (réserve d'AUD-ARC-33).

## Rappel

Le dossier `docs/project/audits/2026-11-17/` n'est **toujours pas commité**, et la ligne d'index de
`docs/project/audits/README.md` reste une modification locale. Rien de cet audit n'existe encore dans `origin/main`.
