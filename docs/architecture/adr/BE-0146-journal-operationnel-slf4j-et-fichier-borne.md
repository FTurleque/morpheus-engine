---
id: BE-0146
title: "Journal opérationnel : un seul binding SLF4J, un fichier borné à la demande"
domain: backend
rules: true
files: ["**/pom.xml", "**/src/main/java/**/*.java"]
---

# Journal opérationnel : un seul binding SLF4J, un fichier borné à la demande

## Context

Le SDK MCP et ses dépendances ne journalisent que par SLF4J : une poignée de main qui expire, un flux rompu ou une trame
indécodable n'est dit nulle part ailleurs. Un binding qui jette tout (`slf4j-nop`) perd ces informations.

Le produit publie aussi un répertoire de logs (réglable par `MORPHEUS_LOGS_DIR`, imprimé par `paths`). Si aucun journal
n'y est écrit, l'opérateur d'un service doit capturer lui-même la sortie d'erreur. Le puits du journal est choisi dans
`morpheus-application`, qui ne connaît pas la disposition du processus : elle est résolue dans `morpheus-cli`, depuis
l'environnement et l'option `--data-dir`.

Les classes du produit qui emploient `System.Logger` (`morpheus-mcp-transport`, persistance SQLite) écrivent déjà leurs
enregistrements `INFO` et au-dessus sur la sortie d'erreur, jamais sur la sortie standard.

### Critères de décision

1. L'opérateur qui n'a rien demandé ne voit aucun changement ; celui qui demande un journal l'obtient entier ou apprend
   pourquoi il ne l'a pas. Ce critère prime.
2. Aucun secret d'un message de bibliothèque n'entre dans le journal, et rien n'atteint le flux du protocole MCP.
3. Plusieurs processus d'un même compte écrivent dans le même journal, qui reste borné.

### Alternatives

Étudiées à l'époque de la décision, pour le binding :

- **Garder `slf4j-nop`** — ce que les bibliothèques rapportent reste jeté.
- **`slf4j-simple` ou `slf4j-jdk14`** — texte libre sur la sortie d'erreur, sans rédaction et quel que soit le mode : le
  JSON par ligne n'en serait plus.
- **Logback ou Log4j** — une dépendance, une configuration et une surface de vulnérabilités pour router deux niveaux.
- **Reprendre le message d'un échec joint** — il peut nommer un emplacement du serveur ; comme pour
  `FAILURE_SUPPRESSED`, seul le type est gardé.

Pour le fichier :

- **Retirer le répertoire de logs du produit** — laisse l'opérateur sans autre journal que la sortie d'erreur.
- **Écrire dès que le répertoire existe** — la présence d'un répertoire n'est pas un choix de l'opérateur.
- **Résoudre le répertoire dans `morpheus-application`** — y recopie la disposition du processus.
- **Tenir le fichier ouvert et compter en mémoire** — faux dès que deux processus écrivent, et la rotation d'un fichier
  ouvert échoue sous Windows.

### Rotation, pertes et `System.Logger`

À chaque rotation, la plus ancienne génération est supprimée : le journal occupe au plus `KEPT_GENERATIONS + 1` fois la
borne. Deux processus qui la franchissent au même instant peuvent tourner deux fois : aucune ligne n'est coupée, mais
une génération peut être plus courte. Une écriture perdue en cours de route est seulement comptée : le journal ne peut
pas rapporter sa propre panne, et le produit ne s'arrête pas pour elle.

Router `System.Logger` exigerait un `System.LoggerFinder`, qui capte aussi ce que le JDK journalise et remplace, journal
coupé, un comportement que l'opérateur observe. Les échecs que ces classes signalent et qui comptent pour l'exploitation
passent par les compteurs `failure.suppressed.*`.

## Decision

**Statut : acceptée (2026-10-24).** Responsable : mainteneur du dépôt.

Le produit fournit son binding SLF4J et n'écrit un fichier borné que sur demande.

1. **Binding** : `morpheus-cli` déclare `slf4j-api` (compilation, version du POM racine) et fournit
   `OperationalSlf4jServiceProvider` par `META-INF/services/org.slf4j.spi.SLF4JServiceProvider`, seul fournisseur SLF4J
   (`slf4j-nop` exclu).
2. **Niveaux** : `WARN` et `ERROR` deviennent un événement `THIRD_PARTY_LOG` (logger, message formaté, **type** de
   l'échec joint). Les autres sont refusés à la source (`isInfoEnabled()` faux) ; journal coupé, tous.
3. **Puits** : l'opérationnel, donc `SensitiveValueRedactor` ; message borné à
   `OperationalSlf4jServiceProvider.MAX_MESSAGE_CHARACTERS` ; rien sur la sortie standard.
4. **Mode `file`** : `MORPHEUS_OPERATIONAL_LOGS=file` (`OperationalLogMode.FILE`) écrit du JSON par ligne dans
   `morpheus-operational.jsonl` (`RotatingOperationalLogFile.FILE_NAME`) du répertoire de logs, rien sur la sortie
   d'erreur.
5. **Rotation** : `RotatingOperationalLogFile.MAX_FILE_BYTES`, générations `.1` (récente) à `.<KEPT_GENERATIONS>` ; un
   événement plus grand est écrit seul. Répertoire et fichiers passent par `LocalWritePermissionHardener`.
6. **Lanceur** : `MorpheusMain` résout le répertoire comme `paths` et le donne au runtime
   (`OperationalRuntime.writeLogFileIn`, ADR-0115) avant toute action ; `DeferredOperationalEventSink` refuse une
   seconde destination.
7. **Échecs** : répertoire non créable ou non privé, fichier non inscriptible : arrêt par
   `OPERATIONAL_LOG_FILE_UNUSABLE` et `CliExitCode.IO_ERROR`, sans repli. Une écriture perdue ensuite incrémente
   `operational.log.write.failed`.
8. **Rien d'ouvert** : taille relue et fichier rouvert à chaque événement.
9. **`System.Logger`** reste sur la sortie d'erreur, hors fichier ; aucun `System.LoggerFinder`.

Périmètre : `morpheus-cli`, `morpheus-application`. Hors périmètre : le journal d'accès distant (ADR-0188).

## Do's and Don'ts

### Do

- Déclarer `slf4j-api` sans version dans `morpheus-cli/pom.xml`.
- Ne garder d'un échec joint que son type.
- Nommer le répertoire depuis `MorpheusMain`, une seule fois, avant toute autre action.
- Arrêter le processus quand le répertoire ou le fichier est inutilisable.
- Compter une écriture perdue.

### Don't

- Ne pas embarquer un second fournisseur SLF4J (`slf4j-nop`, `slf4j-simple`, `slf4j-jdk14`, Logback, Log4j).
- Ne rien écrire sur la sortie standard depuis le binding : c'est le flux de protocole du serveur MCP.
- Ne pas résoudre le répertoire de logs dans `morpheus-application`.
- Ne pas retomber sur la sortie d'erreur ni sur l'absence de journal.
- Ne pas tenir le fichier ouvert entre deux événements.
- Ne pas installer de `System.LoggerFinder`.

## Consequences

### Positive

- Ce que les bibliothèques signalent rejoint le journal opérationnel, rédigé et borné.
- L'opérateur d'un service obtient un journal borné et privé sans capturer la sortie d'erreur.
- Un répertoire inutilisable est signalé au lancement, pas découvert par l'absence de journal.

### Negative

- `slf4j-api` est une dépendance de compilation de `morpheus-cli`.
- En mode `file`, tout lancement crée le répertoire de logs, même pour une commande qui n'émet rien.
- Un événement émis avant que le lanceur ait nommé le répertoire est perdu ; hors du lanceur, rien n'est écrit.
- Le texte des utilisateurs de `System.Logger` reste sur la sortie d'erreur.
- Rouvrir le fichier à chaque événement coûte plus qu'un fichier tenu ouvert.

### Risks

- Avec un second fournisseur au classpath, SLF4J en choisirait un et le journal pourrait se taire : une règle le refuse.
- Un message de bibliothèque peut nommer un chemin : le rédacteur remplace le répertoire personnel, et aucun transport
  ne sert ce journal à distance.
- Le refus `OPERATIONAL_LOG_FILE_UNUSABLE` nomme le répertoire, sur la seule sortie d'erreur locale, comme `paths`.

### Réversibilité

Le binding et le mode `file` se retirent par Git, sans migration : un journal existant reste un fichier lisible. Le coût
est la valeur `file` de `MORPHEUS_OPERATIONAL_LOGS`, réglage publié.

## Compliance and Enforcement

### Automated Enforcement

- Règle Archgate `BE-0146-journal-operationnel-slf4j-et-fichier-borne.rules.ts` : `no-other-slf4j-provider`,
  `no-logger-finder`.
- `OperationalSlf4jServiceProviderTest` (`morpheus-cli`) : niveaux, borne, rédaction, fournisseur unique, processus réel
  avec journal actif puis coupé.
- `OperationalLogFileLaunchTest` (`morpheus-cli`) : répertoire de `paths`, sortie d'erreur vide, arrêt nommé.
- `RotatingOperationalLogFileTest` et `DeferredOperationalEventSinkTest` (`morpheus-application`) : rotation,
  permissions, écriture perdue comptée, destination unique.
- `ProductReleaseContractTest` (`morpheus-architecture-tests`) : le POM de `morpheus-cli` déclare `slf4j-api` et ne
  nomme pas `slf4j-nop`.

### Manual Enforcement

- Aucun point de revue propre à cet ADR.

## References

- Changement OpenSpec : [inject-the-operational-runtime](../../../openspec/changes/archive/2026-10-16-inject-the-operational-runtime) ;
  spécifications [third-party-log-capture](../../../openspec/specs/third-party-log-capture/spec.md),
  [operational-log-mode](../../../openspec/specs/operational-log-mode/spec.md) et
  [logs-directory-truth](../../../openspec/specs/logs-directory-truth/spec.md).
- Vues arc42 : [section 8, observabilité](../arc42/08-concepts-transverses.md).
- Étude ou PR : [ADR-0105](SEC-0105-no-secret-vault-no-reusable-secret-at-rest.md), secrets ;
  [ADR-0115](ARCH-0115-the-operational-runtime-is-a-value-the-launcher-hands-on.md), runtime transmis par le lanceur ;
  ADR-0179, SDK MCP ; ADR-0185, distribution native ; ADR-0189, diagnostics expurgés.
- Remplace : [ADR-0111](../../project/history/adr/0111-the-product-ships-one-logging-binding-its-own.md),
  [ADR-0112](../../project/history/adr/0112-the-logs-directory-holds-a-bounded-operational-log.md) · Remplacé par : —
