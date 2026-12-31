---
id: GEN-0186
title: "Tenir un contrat CLI scriptable, dont chaque invocation est validée avant tout effet"
domain: general
rules: true
files: ["docs/user/CLI.md", "morpheus-cli/src/main/java/com/morpheus/cli/command/CliExitCode.java"]
---

# Tenir un contrat CLI scriptable, dont chaque invocation est validée avant tout effet

## Context

La CLI sert une personne et des scripts. Un pipeline ne lit souvent que le code de sortie, et `docs/user/CLI.md`
prescrit de lever sur tout code non nul. Une option mal orthographiée, vide ou répétée qui passe donne un résultat
calculé sur la mauvaise population avec le code `0`, ou un fichier de base créé avant le refus.
Ce qui n'est pas observé doit être dit (ADR-0124), par le processus aussi.

### Critères de décision

1. Le code de sortie et le message disent ce qui a été observé. Ce critère prime.
2. Une invocation fautive ne laisse aucun effet.
3. Une règle tient en un seul endroit, qu'un nouveau site ne peut pas oublier.

### Alternatives

Étudiées à l'époque (ADR-0059 et ADR-0130) :

- **Un framework CLI externe** — une dépendance de plus, pour un contrat moins explicite qu'un petit parseur.
- **Un refus par site de lecture** — chaque futur site devrait s'en souvenir.
- **Transmettre une valeur vide, ou garder une valeur d'une option répétée** — l'échec viendrait plus loin sans nommer
  l'option, ou la CLI choisirait entre deux intentions contradictoires.
- **Déduire un code du texte d'un message** — le texte deviendrait un contrat implicite.
- **Des exceptions d'état hors d'`IllegalArgumentException`** — chaque `catch` HTTP et MCP (ADR-0102) devrait les
  ajouter ; un oubli serait une erreur interne.
- **Ouvrir le store paresseusement** — la propriété dépendrait de l'ordre des lectures de chaque branche.
- **Un code propre à `UNKNOWN`** — `4` dit déjà « résultat métier non applicable ».
- **Garder l'ordre d'une map jusqu'au rendu** — un `copyOf` ajouté par réflexe romprait cet ordre sans bruit.

### Lecture des options

- Une option est refusée quand elle n'est pas déclarée, n'a pas de valeur ou porte une valeur blanche, et quand une option
  unique est répétée ; un mot hors option l'est aussi.
- Un chemin est la suite de mots avant la première option (`portfolio list`). Une action ajoutée au seul `switch` d'une
  sous-commande est inatteignable.
- Le pré-parseur global (`--json`, `--data-dir`, `--config-dir`, `--db`) lit le vecteur brut et transmet au parseur de
  la commande les jetons qu'il ne lit pas. Tout autre `switch` lève en `default`.
- Messages : `unknown option: --x`, `duplicate option: --x`,
  `--x requires a non-blank value; omit the option to leave it unset`. Un parseur de lancement nomme l'argument inconnu.
- Le blanc est tout point de code `<= ' '` (ce que `trim()` retire) ou `Character.isWhitespace` (ce que `isBlank()`
  retient), disposition comprise. Il se teste après la clé : une option inconnue et vide est d'abord inconnue. Une
  variable d'environnement vide vaut absente. Le répertoire courant s'écrit `.`.
- La répétition se voit par la table du parseur ou par `OptionOccurrence.once`, sur le nom (`--x v` = `--x=v`), avant
  lecture. `--workspace-root` accumule ; `--json`, `--stdio` et `--remote` se répètent.
- Tables d'options par action : `MorpheusPortfolioCli.ACTION_OPTIONS`, `MorpheusPolicyCli.ACTION_OPTIONS`,
  `MorpheusQueryCli.EXECUTE_OPTIONS`, `VIEW_ACTION_OPTIONS`, `EXPORT_ACTION_OPTIONS`. Un refus qui lit la valeur (option
  obligatoire absente, identifiant ou entier invalide, portée absente ou double) peut suivre l'ouverture du store.

### Launcher et disposition

Couverture, trace, comparaison d'analyse, parsing OpenSpec, cycle de vie de snapshot et politique de qualité
appartiennent à `morpheus-application`. `MorpheusMain` s'appuie sur `MorpheusCli`, `CliRuntime`, `CliLayout` et
`CliExitCode`. Il lit `--data-dir`, `--config-dir`, `--db` et les variables `MORPHEUS_DATA_DIR`, `MORPHEUS_CONFIG_DIR`,
`MORPHEUS_DB`, `MORPHEUS_LOGS_DIR`, `MORPHEUS_BACKUPS_DIR`. Toute commande vérifie la disposition, même celle qui ne la
lit pas : un même préfixe `morpheus --data-dir "$D"` échoue partout de la même façon. Les deux exceptions de refus sont
dans `com.morpheus.application.store`. L'aide se demande par `morpheus help`, `morpheus help <commande>`,
`<commande> --help` ou `-h`, et `morpheus reason help`. Le manifeste est `contracts/public-surfaces.tsv` (ADR-0089).

### Ordre des sorties

L'ordre des collections immuables du JDK part d'un sel tiré par JVM, et `CanonicalJsonSerializer` trie les clés de map,
pas les collections. `MorpheusServerCli` rend donc une identité selon `IDENTITY_FIELDS`, `minos-status` et
`nexus-status` trient les détails par clé, et `ProviderCapabilitySet` suit l'ordre de `ProviderCapability` (`EnumSet`
non modifiable), dans le domaine parce que le JSON la montre aussi.

### Décisions et observations partielles

`policy evaluate` et `policy dry-run` impriment toujours leur décision (`MorpheusPolicyCli.exitCodeOf`). Un
`analyze-change` tronqué n'est pas un refus : il imprime `warningCodes=…`, un code par avertissement dans l'ordre du
résultat, et un `truncationReason=…` par raison, reconnue au détail `ChangeAnalysisWarning.TRUNCATION_REASON`.

## Decision

**Statut : acceptée (2026-12-22).** Responsable : mainteneur du dépôt.

La CLI, adaptateur mince, refuse une invocation fautive avant tout effet et donne un code à chaque observation : un
script se fie au code seul.

### Invocation

1. **Frontière** : `com.morpheus.cli.MorpheusMain` câble les services de `morpheus-application`, sans règle métier ni
   framework CLI.
2. **Chemins** : `CliCommandPaths` les déclare seul ; `MorpheusMain.run` refuse tout autre d'emblée. Manifeste (colonne
   `cli`) et aide lui sont comparés ; chaque ligne d'aide passe son parseur.
3. **Options** : lues par `CommandOptions`. Code `2`, jeton nommé, pour un mot hors option ou une option inconnue, sans
   valeur, blanche, ou unique et répétée. `OptionValue.nonBlank` ou `OptionValue.path` teste seul le blanc.
4. **Avant tout effet** : ni store, ni port, ni STDIO ouvert avant d'accepter action, options et disposition ; seul un
   refus qui lit la valeur peut suivre.

### Codes de sortie

5. **Codes** (`CliExitCode`, valeurs stables) :
   - `0 SUCCESS` ; `2 USAGE` : appel mal formé seul ;
   - `3 NOT_FOUND` : `EntityNotFoundException` ;
   - `4 STATE_ERROR` : état refusé (`EntityStateException`) ou résultat métier non applicable ;
   - `5 IO_ERROR` ; `10 INTERNAL_ERROR`.

   Ces deux exceptions s'interceptent avant `IllegalArgumentException`.
6. **Décisions** : politique `PASS` / `WARN` : `0` ; `BLOCK` / `UNKNOWN` : `4`. Analyse tronquée : `0`, troncature
   imprimée.

### Sorties

7. **Sorties** : texte stable, compact par défaut ; résultat sur `stdout`, erreurs sur `stderr`, jamais dans un JSON de
   succès. `--json` passe par `CanonicalJsonSerializer` ou une vue compacte. Le code déclare l'ordre de toute sortie,
   texte ou JSON.
8. **Disposition** : `CliLayout` seul résout option > variable `MORPHEUS_*` > défaut (ADR-0185). Une invocation ouvre une
   base et ferme chaque ressource.

Périmètre : `morpheus-cli`. Hors périmètre : classes de capacité (ADR-0149), stores (ADR-0162).

## Do's and Don'ts

### Do

- Déclarer un chemin dans `CliCommandPaths`, la colonne `cli` du manifeste et l'aide.
- Passer toute option à valeur d'un parseur à variables par `OptionOccurrence.once`.
- Ajouter l'action et ses options à la table de l'adaptateur avant le `case` qui l'exécute.
- Lever `EntityNotFoundException` ou `EntityStateException` pour un refus qui porte sur l'état.
- Faire regrouper par `--data-dir`, par défaut, la base, la configuration, les logs et les sauvegardes.
- Fixer l'ordre d'une sortie par une liste de champs, un tri ou un `EnumSet`.

### Don't

- Ne pas remplacer une option inconnue, vide ou répétée par une valeur par défaut.
- Ne pas écrire un second test du blanc dans `morpheus-cli`.
- Ne pas rendre `2` pour un refus d'état, ni tirer un code du texte d'un message.
- Ne pas convertir `UNKNOWN` en `0`, ni faire échouer une observation seulement tronquée.
- Ne pas imprimer en texte un compteur que le JSON détaille sans en nommer le contenu.
- Ne pas suivre l'ordre d'itération d'une map ou d'un ensemble du JDK.
- Ne pas changer la valeur numérique d'un code de `CliExitCode`.

## Consequences

### Positive

- Un script reçoit le même refus, avec le même code et l'option nommée, quelle que soit la commande.
- Une invocation fautive ne laisse rien sur disque.
- La même invocation donne le même texte d'une JVM à l'autre.
- `--data-dir` suffit à un usage portable.

### Negative

- Le parseur maison se maintient, et chaque action s'écrit deux fois : clé de table et `case`.
- La liste des champs d'une identité existe dans la vue et dans `IDENTITY_FIELDS` : une clé ajoutée à une seule
  disparaît du texte.
- Un fichier au nom fait de blancs Unicode s'écrit `./…`.

### Risks

- Un futur parseur peut omettre `OptionValue` ou `OptionOccurrence` : la preuve repose sur des tables d'invocations
  écrites à la main.
- L'espace insécable, `U+200B` et `U+FEFF` restent des valeurs ; MCP et HTTP ont leur propre définition du blanc.
- Une liste faite de séparateurs (`--providers ","`) vaut l'omission.
- La garde de l'aide n'exerce que la première valeur d'une alternative et ne voit pas une option acceptée qu'aucune
  table ne déclare et que l'aide n'écrit nulle part.
- Deux exécutions dans une même JVM ne prouvent rien sur l'ordre : un test asserte l'ordre attendu.

### Réversibilité

Les codes, les chemins et les refus sont lus par des scripts d'utilisateurs : les changer rompt un contrat public et
s'annonce dans les notes de version. Le parseur se remplace sans effet visible si ses tables de refus passent encore.

## Compliance and Enforcement

### Automated Enforcement

- Règle Archgate `GEN-0186-tenir-un-contrat-cli-scriptable-valide-avant-tout-effet.rules.ts` :
  `user-guide-exit-codes-match-the-enum`.
- Dans `morpheus-architecture-tests` : `PublicSurfaceManifestCoversEveryServedCliCommandTest` (chemins et manifeste),
  `CliOptionParsingRefusesUnknownOptionsTest` (option inconnue, parseur privé),
  `CliOptionValueHasOneBlankDefinitionTest` (un seul test du blanc).
- Dans `morpheus-cli` :
  - chemins et aide : `CliCommandPathsTest`, `MorpheusHelpInvocationsParseTest` ;
  - refus : `CliOptionRefusalTableTest`, `OptionValueTest`, `CommandOptionsTest`, `BlankOptionValueRefusalTest`,
    `DuplicateOptionRefusalTest`, `MorpheusMainTest#eachLaunchParserNamesAnUnknownArgument` ;
  - aucun effet : `NothingIsCreatedBeforeTheOptionsAreAcceptedTest` ;
  - codes : `MorpheusStateRefusalExitCodeTest`, `MorpheusPolicyCliTest`,
    `MorpheusCliTest#aTruncatedAnalysisNamesItsTruncationInTextAsInJsonAndStillSucceeds` ;
  - ordre et disposition : `MorpheusServerCliTest`, `MorpheusMainTest`, `MorpheusCliTest`.
- `ProviderCapabilitySetTest` (`morpheus-domain`) : ordre des capacités.

### Manual Enforcement

- La revue vérifie la stabilité des valeurs de `CliExitCode` et l'emploi des deux aides par un nouveau parseur.

### Écarts constatés

Au 2026-12-22, contre le point 5 :

- Des refus d'état lèvent une `IllegalArgumentException` simple et rendent `2` : budgets de packs et d'overrides
  (`PolicyBudgets`), observation de fraîcheur qui recule (`PortfolioFreshness`).
- `MorpheusServerCli` rend `10` pour une `IllegalStateException` ou une `KnowledgeStoreException`, que `CliCommandRun`
  classe en `4`.

## References

- Changement OpenSpec : [share-one-argument-base-across-cli-subcommands](../../../openspec/changes/archive/2026-10-29-share-one-argument-base-across-cli-subcommands/proposal.md),
  [answer-an-unforeseen-cli-failure-as-an-internal-error](../../../openspec/changes/archive/2026-12-15-answer-an-unforeseen-cli-failure-as-an-internal-error/proposal.md).
- Vues arc42 : [section 9, décisions](../arc42/09-decisions.md).
- Étude ou PR : [référence de la CLI](../../user/CLI.md), [preuve du jalon M9](../../project/validation/VALIDATION_M9.md) ;
  ADR-0089 (manifeste), ADR-0093 (politiques), ADR-0102 (échecs MCP), ADR-0123 (JSON canonique), ADR-0124 (ce qui n'est
  pas observé est dit).
- Remplace : [ADR-0059](../../project/history/adr/GEN-0059-stable-local-cli-contract.md),
  [ADR-0130](../../project/history/adr/BE-0130-contrat-des-options-de-la-cli.md) · Remplacé par : —
