# Actualité d'un fait recopié par un document vivant (`stated-fact-currency`)

Spec de référence : [`openspec/specs/stated-fact-currency/spec.md`](../../../openspec/specs/stated-fact-currency/spec.md)
· Changements : archive `2026-11-06-compare-every-document-that-states-a-fact-to-its-source` (R1 à R4) ;
  `2026-12-26-keep-the-installer-names-of-user-guides-current` (R5) ;
  `2026-12-29-keep-query-guide-examples-executable` (R6) ; `2026-12-30-point-agent-instructions-at-what-they-verify` (R7, R8) ;
  `2026-12-30-check-the-tests-specification-pages-cite` (R9, R10).
· Relevé du 2026-11-06 sur `8c038add`.
· Vues relevées le 2026-12-24 sur `9edf499a` ; celles de R6 le 2026-12-29 et celles de R7 à R10 le 2026-12-30, sur
  le changement qui les porte.

## Objet et périmètre

Un document vivant qui recopie un fait dont la source est lisible par un test est comparé à cette source par le build.
Neuf faits sont couverts : une valeur de cliquet recopiée dans `.claude/rules/`, la version produit courante énoncée
par une page de gouvernance IA, un nom de paquet `com.morpheus` cité par un changement OpenSpec actif, la version que
porte un nom d'installeur ou d'archive cité par un guide utilisateur, les champs qu'un exemple de requête d'un guide
utilisateur emploie, le numéro d'un ADR cité par une page de gouvernance IA, le fichier où la commande d'audit de
sécurité attend une chaîne, le test qu'une page de spécification donne pour preuve, et le changement qu'elle nomme.

- **Acteurs** : agent qui lit `AGENTS.md` à chaque session et `.claude/rules/` selon les fichiers touchés ; contributeur qui reprend un changement OpenSpec
  actif ; mainteneur qui relève un cliquet ou monte la version ; utilisateur qui cherche le fichier à télécharger
  ou recopie un exemple de requête ; mainteneur qui change le schéma de requête, archive un ADR ou déplace une chaîne
  de sécurité.
- **Inclus** : les pages de `.claude/rules/` (lignes de table) ; les pages de gouvernance IA (`AGENTS.md`, `CLAUDE.md`,
  `.github/AI_GOVERNANCE.md`, règles, commandes, agents, skills) pour la version produit courante et les numéros d'ADR ; les tables de
  `.claude/commands/security-audit.md` ; les fichiers Markdown de `openspec/changes/` hors
  `archive/` ; les pages actives de `docs/user/` pour les noms d'installeur et d'archive, et pour les exemples de
  requête de leurs blocs de code ; les spans de code des pages de `docs/developer/specifications/`, hors blocs
  clôturés.
- **Exclus** : les chemins de fichiers qu'une page de spécification écrit en code ; la justesse d'une preuve citée ;
  les ADR, tenus par [`decision-record-source-citations`](decision-record-source-citations.md) ; les guides `UPGRADE_*.md`, les notes `release-notes/RELEASE_NOTES_*.md` et toute version écrite en prose
  dans `docs/user/` ; les options d'une commande étrangères au DSL de requête, tenues par
  [`cli-command-help`](cli-command-help.md) ; les paragraphes datés d'une page de règles et les relevés de requalification de
  `docs/project/history/REQUALIFICATIONS_COUVERTURE.md` ; les releases datées
  (« livré dans 1.2.0 », « la 1.2.1 publiée ») ; les archives
  OpenSpec ; les specs principales `openspec/specs/` ; les versions de dépendances, tenues par
  [`dependency-version-management`](dependency-version-management.md).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Une valeur de cliquet qu'une page de règles recopie sous le nom de sa clé DOIT égaler cette clé | ligne de table `` `clé` `` puis valeur, comparée à `config/m21-quality-ratchets.properties` ; clé retirée refusée ; scan vide refusé | `[EXIGENCE]` |
| R2 | Un nom de paquet `com.morpheus` cité dans un changement OpenSpec actif DOIT exister dans les sources du réacteur | paquet ou préfixe d'un paquet déclaré sous `src/main/java` ou `src/test/java` d'un module du POM racine | `[EXIGENCE]` |
| R4 | Une version produit courante qu'une page de gouvernance IA énonce DOIT égaler la version du POM racine | version en gras ou en span de code après `:morpheus-engine`, « baseline », « actuellement », « version courante » ou « version produit », comparée à `pom.xml` et à `ProductMetadata.version()` ; scan vide refusé | `[EXIGENCE]` |
| R3 | Seule une mention marquée « (ancien nom) » ou « (à créer) » DOIT être admise pour un paquet absent des sources | la marque suit le nom sur la même ligne ; « (à créer) » sur un paquet qui existe est refusé | `[EXIGENCE]` |
| R5 | Un nom d'installeur cité par un guide utilisateur actif DOIT porter la version du POM racine | noms `morpheus-<version>-` suivis de `windows-x64-setup.exe`, `windows-x64.zip` ou `linux-x64.tar.gz`, comparés à `pom.xml` ; guides de mise à niveau et notes de version exemptés par leur nom ; scan vide refusé | `[EXIGENCE]` |
| R6 | Un exemple de requête d'un guide utilisateur actif DOIT être accepté par l'analyseur du DSL | entité, filtre, tri et champs passés à `QueryDslParser#parse` ; exemple sans entité refusé ; mêmes exemptions que R5 ; scan vide refusé | `[EXIGENCE]` |
| R7 | Un numéro d'ADR cité par une page de gouvernance IA DOIT désigner un ADR du registre en vigueur | `ADR-NNNN`, préfixe et numéro, ou numéro nu d'une colonne « ADR », comparé aux fichiers de `docs/architecture/adr/` ; l'archivé est distingué de l'inconnu ; scan vide refusé | `[EXIGENCE]` |
| R8 | Une chaîne que l'audit de sécurité attend d'un fichier DOIT se lire dans ce fichier | une ligne de table par chaîne attendue ou interdite, comparée au fichier qu'elle nomme ; fichier absent ou ambigu, table absente ou vide refusés | `[EXIGENCE]` |
| R9 | Un test cité par une page de spécification DOIT exister avec la méthode nommée | classes et méthodes des tests Java et Python ; méthode accolée jugée dans sa classe, méthode seule dans tout le dépôt ; mention avec sa raison pour un nom qui n'est pas un test ; scan vide refusé | `[EXIGENCE]` |
| R10 | Une page de spécification DOIT nommer un changement qui existe | « actif » de la colonne du changement suivi du nom d'un dossier de `openspec/changes/` ; nom daté comparé à `openspec/changes/archive/` | `[EXIGENCE]` |

## Comportement détaillé

- **R1** `[EXISTANT VÉRIFIÉ]` ([`GovernanceSurfaceCoherenceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/GovernanceSurfaceCoherenceTest.java)`#everyRatchetARulePageCopiesUnderItsKeyEqualsTheKey`) :
  le test lit, dans chaque page de `.claude/rules/`, les lignes de table dont la première cellule est un nom de clé en
  span de code terminé par `Minimum` ou `Maximum`, et compare le premier nombre de la cellule suivante à la clé, en
  valeur décimale (`0.9260` égale `0.926`). Il échoue en nommant la page, la clé et les deux valeurs, ou la clé que le
  fichier ne déclare pas ; il échoue aussi quand il ne lit aucune ligne. La seule copie de `.claude/rules/` est la
  table de `coverage.md`.
- **R2** `[EXISTANT VÉRIFIÉ]` ([`OpenSpecChangePackageCitationTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/OpenSpecChangePackageCitationTest.java)`#everyPackageAnActiveChangeCitesExistsInTheReactorSources`) :
  le nom cité est la plus longue suite de segments en minuscules après `com.morpheus.` (`com.morpheus.api..` donne
  `com.morpheus.api`, un nom de classe qualifié donne son paquet). L'arbre est parcouru par `RepositoryTree.files`. Un
  refus nomme le fichier, la ligne et le paquet. Le test exige que l'ensemble des paquets lus contienne
  `com.morpheus.application`, pour ne pas passer sur un scan vide ; sans changement actif, rien n'est lu.
- **R3** `[EXISTANT VÉRIFIÉ]` (même classe) : entre le nom et sa marque ne peuvent figurer que la fin d'un nom
  qualifié, la fermeture d'un span de code et des espaces. Une autre tournure (« renommé depuis », « formerly ») n'est
  pas une marque. Aucune liste d'exceptions n'est tenue dans le test.

- **R4** `[EXISTANT VÉRIFIÉ]` ([`GovernanceSurfaceCoherenceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/GovernanceSurfaceCoherenceTest.java)`#everyCurrentProductVersionAGovernancePageStatesEqualsTheRootPom`) :
  le motif nommé `CURRENT_PRODUCT_VERSION_CLAIM` définit l'énoncé d'une version courante : l'une des cinq marques
  (coordonnées `:morpheus-engine`, « baseline », « actuellement », « version courante », « version produit »), puis,
  au plus après des espaces et une parenthèse ouvrante, une version `X.Y.Z` en gras ou en span de code. Une version
  sans marque ni emphase est un relevé daté et n'est pas lue ; une version de dépendance écrite comme propriété du POM
  relève de [`dependency-version-management`](dependency-version-management.md). La valeur est comparée à la version
  sous les coordonnées `morpheus-engine` du POM racine, que `ProductMetadata.version()` rapporte aussi sous Maven. Un
  refus nomme la page et les deux versions ; un scan qui ne lit rien échoue.
- **R5** `[EXISTANT VÉRIFIÉ]` ([`UserGuideInstallerNamesTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/UserGuideInstallerNamesTest.java)`#everyInstallerNameOfAnActiveUserPageCarriesTheRootPomVersion`) :
  les trois formes d'asset sont lues sans égard à la casse, y compris dans un bloc de code et devant `.sha256`. Une
  version suffixée (`-SNAPSHOT`) est lue entière, donc refusée. Un nom dont la version est un gabarit (`<version>`) ou un
  joker (`*`) n'énonce aucune version : il n'est pas lu et ne compte pas pour le refus d'un scan vide. Les pages actives
  sont celles de `UserDocumentationSpeaksOfTheInstalledProductTest`, moins les guides `UPGRADE_*.md` et les notes de
  `release-notes/` ; chaque exemption doit désigner au moins une page. Un refus nomme la page, la ligne et la version lue.
- **R6** `[EXISTANT VÉRIFIÉ]` ([`UserGuideQueryExamplesTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/UserGuideQueryExamplesTest.java)`#everyQueryExampleOfAnActiveUserPageIsAcceptedByTheProductParser`) :
  un exemple est, dans un bloc de code délimité, une commande qui porte `--entity`, `--filter`, `--sort` ou `--fields`,
  ou un objet JSON qui porte un membre de l'un de ces noms : à plat, à côté de `scopeKind`, dans les arguments d'un appel
  MCP ; dans `query`, à côté de `scopeKind`, dans un corps HTTP. Chaque forme est refusée chez l'autre transport. La
  commande est découpée comme la découpe le shell de son bloc : guillemets et continuation par accent grave dans un bloc
  `powershell`, `pwsh` ou `ps1`, règles POSIX et `\` ailleurs. Une option de requête répétée, sans valeur, ou suivie d'un
  mot de trop (`--fields id, title`) est refusée, comme par la CLI. `--offset` et `--limit`, quand ils sont écrits, vont
  aussi à l'analyseur. Un bloc de code porte des exemples à recopier : un synopsis (`--entity TYPE`, `[--filter DSL]`) y
  est refusé, et sa syntaxe s'écrit en prose. `--project` ou `scopeKind` donne la portée d'un projet ; sans elle, la portée est celle d'un portfolio,
  qui admet toutes les entités. Le test ne tient ni liste de champs ni grammaire. Un refus nomme la page, la ligne où
  l'exemple commence et chaque diagnostic de l'analyseur ; le guide des requêtes doit fournir au moins un exemple.
- **R7** `[EXISTANT VÉRIFIÉ]` ([`GovernanceSurfaceCoherenceTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/GovernanceSurfaceCoherenceTest.java)`#everyDecisionRecordAGovernancePageCitesIsInForce`) :
  un numéro est lu sous la forme `ADR-NNNN`, sous le préfixe d'un ADR du registre ou de l'archive, ou nu dans une colonne
  de table intitulée « ADR ». Les préfixes et les numéros viennent des noms de fichier, sans liste dans le test. Un ADR
  archivé, un numéro que personne ne porte et un préfixe qui n'est pas celui de l'ADR sont refusés, chacun sous son nom.
  Un ADR archivé se cite par son chemin sous `docs/project/history/adr/`. Un refus nomme la page, la ligne et le numéro ; un
  scan qui ne lit aucun numéro échoue.
- **R8** `[EXISTANT VÉRIFIÉ]` ([`SecurityAuditCommandAnchorsTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/SecurityAuditCommandAnchorsTest.java)`#everyStringTheCommandStatesIsTrueOfItsFile`) :
  chaque table de `.claude/commands/security-audit.md` a les colonnes « Fichier », « Attente » et « Chaîne ». Le fichier est
  un nom, cherché parmi les `src/main/` des modules, ou un chemin depuis la racine du dépôt ; il est cherché avant la
  chaîne, donc un interdit sur un fichier disparu est refusé. Une ligne ou un bloc d'une autre forme, même une ligne isolée par
  une ligne vide, est refusé, jamais sauté ; chacune des sections 1 à 5 garde au moins une ligne en table. Un refus nomme la
  ligne, le fichier et la chaîne ; il faut au moins une chaîne attendue et une interdite.
- **R9** `[EXISTANT VÉRIFIÉ]` ([`SpecificationPageCitationTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/SpecificationPageCitationTest.java)`#everyCitationOfASpecificationPageExistsOrIsAMentionWithItsReason`) :
  un span cite une classe de test quand il porte un nom terminé par `Test`, `Gate` ou `IT`, avec le membre écrit après
  `#` ou `.`, que cette classe déclare. Un membre écrit seul (`#méthode`) contre un lien vers un test, au plus après des
  espaces, est jugé dans ce test ; ailleurs, il est déclaré par un test quelconque du dépôt, comme un nom `test_…`
  de Python. Un alias de une à quatre capitales (`N#méthode`) est jugé dans la classe que la page lui donne par `` `N` = `…Test` ``, lien compris ; un alias que la page ne déclare pas est refusé. Un fichier `test_….py` cité existe sous `scripts/tests/`. Les tests sont lus une fois et leurs
  déclarations indexées, commentaires et chaînes Java ôtés. La lecture des spans et la règle de déclaration sont celles
  d'`AdrSourceCitationTest`, dans `CodeCitations`. `MENTIONS` associe une page et une citation à une raison ; une entrée
  périmée ou sans raison est refusée. Un refus nomme la page, la ligne et la citation, et le test qui déclare la méthode
  quand un autre la porte. Le corpus doit fournir une classe, une méthode accolée, une méthode seule, un nom daté et une colonne « Changement ».
- **R10** `[EXISTANT VÉRIFIÉ]` (même classe) : dans une table dont l'en-tête d'une colonne commence par « Changement »,
  chaque « actif » ou « actifs » d'une cellule est suivi du nom en code d'un dossier de `openspec/changes/`, ou d'une
  liste de noms séparés par des virgules ou « et ». Un nom daté cité en span de code, où qu'il soit dans la page, est un
  dossier de `openspec/changes/archive/`.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Quelle copie est comparée à quelle source ? | Gates et preuves | R1 à R5 | [ci-dessous](#quelle-copie-est-comparée-à-quelle-source-) |
| Activité | flowchart (activité, adaptation UML) | Quand une valeur recopiée est-elle refusée ? | Gates et preuves | R1, R4 | [ci-dessous](#quand-une-valeur-recopiée-est-elle-refusée-) |
| Activité | flowchart (activité, adaptation UML) | Quelle mention d'un paquet est admise dans un changement actif ? | Gates et preuves | R2, R3 | [ci-dessous](#quelle-mention-dun-paquet-est-admise-dans-un-changement-actif-) |
| Activité | flowchart (activité, adaptation UML) | Comment le gate juge-t-il une page de `docs/user/` ? | Gates et preuves | R5 | [ci-dessous](#comment-le-gate-juge-t-il-une-page-de-docsuser-) |
| Composants | flowchart (composants, adaptation UML) | Quels éléments jugent un exemple du guide ? | Gates et preuves ; Requêtes et analyse | R6 | [ci-dessous](#quels-éléments-jugent-un-exemple-du-guide-) |
| Activité | flowchart (activité, adaptation UML) | Quand un exemple est-il refusé ? | Gates et preuves | R6 | [ci-dessous](#quand-un-exemple-est-il-refusé-) |
| Composants | flowchart (composants, adaptation UML) | Quelle consigne est confrontée à quelle source ? | Gates et preuves | R7, R8 | [ci-dessous](#quelle-consigne-est-confrontée-à-quelle-source-) |
| Activité | flowchart (activité, adaptation UML) | Quand une consigne est-elle refusée ? | Gates et preuves | R7, R8 | [ci-dessous](#quand-une-consigne-est-elle-refusée-) |
| Composants | flowchart (composants, adaptation UML) | Quels éléments jugent une citation ? | Gates et preuves | R9, R10 | [ci-dessous](#quels-éléments-jugent-une-citation-) |
| Activité | flowchart (activité, adaptation UML) | Quand une citation est-elle refusée ? | Gates et preuves | R9, R10 | [ci-dessous](#quand-une-citation-est-elle-refusée-) |

Non applicables : séquence (gates statiques, remplacée par les vues d'activité) ; classes (aucun type de production) ; états (la vie d'une marque « (à créer) » tient en deux branches de la dernière vue) ; persistance (aucune table) ; paquets (la règle lit des noms, elle ne pose aucune arête ; voir [`module-package-correspondence`](module-package-correspondence.md)) ; cas d'utilisation (aucune surface publique) ; déploiement (aucun processus) ; contexte (aucun système externe).

### Quelle copie est comparée à quelle source ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1 à R5.

```mermaid
flowchart LR
    R[config/m21-quality-ratchets.properties] --> G[GovernanceSurfaceCoherenceTest]
    V["pom.xml : version de morpheus-engine"] --> G
    G --> C["pages de gouvernance IA : version courante en gras ou en code"]
    G --> T[".claude/rules : ligne de table `clé` | valeur"]
    V --> U[UserGuideInstallerNamesTest]
    U --> N["docs/user, pages actives : nom d'installeur ou d'archive"]
    S["sources du réacteur : paquets déclarés et leurs préfixes"] --> P[OpenSpecChangePackageCitationTest]
    P --> O["openspec/changes hors archive : com.morpheus… cité"]
    O -. "marque (ancien nom) / (à créer)" .-> A[admis si absent]
```

À gauche les sources, au centre les trois classes de test, à droite les copies. Aucune copie ne sert de source à une autre.

### Quand une valeur recopiée est-elle refusée ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`GovernanceSurfaceCoherenceTest`) · Exigences R1, R4.

```mermaid
flowchart TD
    P["Page de gouvernance IA"] --> K{"Que porte le texte ?"}
    K -- "ligne de table .claude/rules :<br/>clé Minimum ou Maximum, puis valeur" --> C{"Clé déclarée dans<br/>m21-quality-ratchets.properties ?"}
    K -- "marque, puis X.Y.Z<br/>en gras ou en code" --> V{"Égale la version<br/>du POM racine ?"}
    K -- "paragraphe daté,<br/>version sans emphase" --> I["Non lu"]
    C -- "non" --> X1["Refus : page et clé retirée"]
    C -- "oui" --> E{"Même valeur décimale ?"}
    E -- "non" --> X2["Refus : page, clé, deux valeurs"]
    E -- "oui" --> OK["Accord"]
    V -- "non" --> X3["Refus : page, deux versions"]
    V -- "oui" --> OK
    P -. "aucune valeur lue" .-> X4["Échec : rien à comparer"]
```

Tous les désaccords d'une lecture sont rendus ensemble. C'est la **forme** qui fait d'un nombre une affirmation courante : un
relevé daté écrit en prose reste vrai à sa date et n'est pas touché. La comparaison décimale admet un zéro final de plus.

### Quelle mention d'un paquet est admise dans un changement actif ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`OpenSpecChangePackageCitationTest#refusals`) · Exigences R2, R3.

```mermaid
flowchart TD
    M["Mention com.morpheus… dans un .md<br/>de openspec/changes, hors archive"] --> D{"Paquet ou préfixe d'un paquet<br/>déclaré dans les sources ?"}
    D -- "oui" --> C{"Suivi de « (à créer) » ?"}
    C -- "non" --> OK["Admise"]
    C -- "oui" --> X1["Refus : exists,<br/>remove the mark"]
    D -- "non" --> A{"Suivi de « (ancien nom) »<br/>ou « (à créer) » ?"}
    A -- "oui" --> OK
    A -- "non" --> X2["Refus : is no package<br/>of the reactor sources"]
```

Un refus nomme le fichier, la ligne et le paquet. « (à créer) » expire donc d'elle-même : le changement qui crée le paquet doit
retirer la marque. Sans changement actif rien n'est lu, et le test sur corpus prouve que le refus existe.

### Comment le gate juge-t-il une page de `docs/user/` ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`UserGuideInstallerNamesTest`) · Exigence R5.

```mermaid
flowchart TD
    p(["Page de docs/user/"]) --> ex{"Guide de mise à niveau<br/>ou note de version ?"}
    ex -->|"oui"| skip["Non lue"]
    ex -->|"non"| noms["Relever les noms d'installeur et d'archive<br/>qui énoncent une version"]
    noms --> v{"Chaque nom porte<br/>la version du POM ?"}
    v -->|"non"| ko["Refus : page, ligne, version lue"]
    v -->|"oui"| ok["Page conforme"]
    ok --> total{"Au moins un nom relevé<br/>sur l'ensemble ?"}
    total -->|"non"| vide["Échec : rien à comparer"]
    total -->|"oui"| fin(["Passe"])
```

L'exemption tient au nom du fichier, jamais à une marque dans la page : une page ne peut pas s'exempter elle-même. Tous
les noms refusés d'une lecture sont rendus ensemble.

### Quels éléments jugent un exemple du guide ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigence R6.

```mermaid
flowchart LR
    subgraph docs["docs/user"]
        guide["Pages actives"]
    end
    subgraph gates["Gates et preuves"]
        t["UserGuideQueryExamplesTest"]
    end
    subgraph req["Requêtes et analyse"]
        p["QueryDslParser"]
        v["QueryValidator"]
        r["QuerySchemaRegistry"]
    end
    t -->|"lit les exemples"| guide
    t -->|"parse"| p
    p --> v
    v --> r
```

L'analyseur appelé est celui de la CLI, de MCP et de HTTP : un exemple est jugé comme le produit le juge. Un champ retiré
de `QuerySchemaRegistry` fait échouer le build tant qu'un guide l'emploie.

### Quand un exemple est-il refusé ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`UserGuideQueryExamplesTest`) · Exigence R6.

```mermaid
flowchart TD
    a(["Page de docs/user/"]) --> b{"Guide de mise à niveau<br/>ou note de version ?"}
    b -->|"oui"| c["Non lue"]
    b -->|"non"| d["Lire les commandes et les objets JSON<br/>des blocs de code"]
    d --> e{"Entité, filtre, tri<br/>ou champs présents ?"}
    e -->|"non"| f["Non jugé"]
    e -->|"oui"| q{"Guillemets fermés,<br/>valeur après chaque option ?"}
    q -->|"non"| x["Refus : page, ligne, défaut de la commande"]
    q -->|"oui"| g{"Entité écrite ?"}
    g -->|"non"| h["Refus : page, ligne, entité demandée"]
    g -->|"oui"| i{"QueryDslParser accepte ?"}
    i -->|"non"| j["Refus : page, ligne, diagnostics"]
    i -->|"oui"| k["Exemple conforme"]
    k --> l{"Au moins un exemple lu<br/>sur l'ensemble ?"}
    l -->|"non"| m["Échec : rien à juger"]
    l -->|"oui"| n(["Passe"])
```

Tous les exemples refusés d'une lecture sont rendus ensemble. Une continuation que le shell du bloc ne connaît pas laisse
une option sans son entité : elle est refusée comme le shell la couperait.

### Quelle consigne est confrontée à quelle source ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R7, R8.

```mermaid
flowchart LR
    subgraph ia["Pages de gouvernance IA"]
        regles["Règles, commandes, agents, skills"]
        audit["commands/security-audit.md"]
    end
    subgraph gates["Gates et preuves"]
        g["GovernanceSurfaceCoherenceTest"]
        s["SecurityAuditCommandAnchorsTest"]
    end
    subgraph src["Sources"]
        pom["pom.xml et ratchets"]
        adr["Registre et archive des ADR"]
        code["src/main des modules, fichiers nommés par chemin"]
    end
    g -->|"versions et cliquets"| regles
    g --> pom
    g -->|"numéros d'ADR"| regles
    g --> adr
    s -->|"tables des chaînes"| audit
    s --> code
```

L'archive n'est lue que pour dire d'un numéro refusé qu'il est archivé, ou pour admettre le chemin d'un ADR retiré.

### Quand une consigne est-elle refusée ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`GovernanceSurfaceCoherenceTest`,
`SecurityAuditCommandAnchorsTest`) · Exigences R7, R8.

```mermaid
flowchart TD
    a(["Page de gouvernance IA"]) --> b{"Que lit-on ?"}
    b -->|"numéro d'ADR"| c{"Au registre en vigueur ?"}
    c -->|"oui"| ok["Conforme"]
    c -->|"non"| d["Échec : page, ligne, numéro, archivé ou inconnu"]
    b -->|"ligne d'une table d'audit"| m{"Fichier, attente, chaîne ?"}
    m -->|"non"| n["Échec : ligne mal formée"]
    m -->|"oui"| e{"Un seul fichier de ce nom ?"}
    e -->|"non"| f["Échec : fichier absent ou ambigu"]
    e -->|"oui"| h{"Chaîne présente ?"}
    h -->|"oui, et attendue"| ok
    h -->|"non, et interdite"| ok
    h -->|"autre cas"| i["Échec : ligne, fichier, chaîne"]
    ok --> j{"Au moins une valeur de chaque sorte,<br/>une table par section auditée ?"}
    j -->|"non"| k["Échec : contrôle à vide"]
    j -->|"oui"| l(["Passe"])
```

Le fichier est cherché avant la chaîne : sans cela, une chaîne interdite passerait à vide le jour où son fichier disparaît.

### Quels éléments jugent une citation ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R9, R10.

```mermaid
flowchart LR
    subgraph docs["Documentation"]
        adr["docs/architecture/adr"]
        spec["docs/developer/specifications"]
    end
    subgraph gates["Gates et preuves"]
        a["AdrSourceCitationTest"]
        s["SpecificationPageCitationTest"]
        l["CodeCitations"]
    end
    subgraph src["Sources"]
        j["src/test/java des modules"]
        p["scripts/tests"]
        o["openspec/changes et son archive"]
    end
    a -->|"lit"| adr
    a --> l
    s -->|"lit"| spec
    s --> l
    a -->|"cherche"| j
    s -->|"indexe"| j
    s -->|"indexe"| p
    s -->|"liste"| o
```

`CodeCitations` porte les spans de code, la forme d'un nom de test et la règle de déclaration d'un membre. Chaque test
garde son périmètre et sa liste de mentions.

### Quand une citation est-elle refusée ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`SpecificationPageCitationTest`) · Exigences R9, R10.

```mermaid
flowchart TD
    a(["Span de code hors bloc clôturé"]) --> b{"Quelle forme ?"}
    b -->|"classe ou fichier de test,<br/>avec ou sans méthode"| c{"Test connu ?"}
    c -->|"non"| ko["Refus : page, ligne, citation"]
    c -->|"oui"| d{"Méthode accolée déclarée<br/>par ce test ?"}
    d -->|"oui, ou aucune méthode"| ok["Admise"]
    d -->|"non"| ko
    b -->|"méthode contre un lien<br/>vers un test"| c
    b -->|"méthode seule"| e{"Déclarée par un test<br/>du dépôt ?"}
    e -->|"oui"| ok
    e -->|"non"| ko
    b -->|"nom daté"| f{"Dossier de l'archive ?"}
    f -->|"oui"| ok
    f -->|"non"| ko
    g(["« actif » dans la colonne<br/>du changement"]) --> h{"Suivi du nom d'un<br/>changement actif ?"}
    h -->|"oui"| ok
    h -->|"non"| ko
    ko --> m{"Mention de la page<br/>avec sa raison ?"}
    m -->|"oui"| ok
    m -->|"non"| x["Échec du build"]
```

Une méthode seule est admise dès qu'un test la déclare : une suite de preuves change de classe par un alias, et la
comparer à la classe écrite au-dessus refuserait des pages justes.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **Version courante sans emphase** : une phrase qui énoncerait la version courante sans gras ni
  span de code, ou sans l'une des cinq marques, n'est pas lue ; la convention des pages de gouvernance est d'écrire la
  version courante en emphase.
- `[EXISTANT VÉRIFIÉ]` **Marque « (ancien nom) » sur un paquet existant** : admise ; la spec ne dit rien de ce cas.
- `[EXISTANT VÉRIFIÉ]` **Version d'un guide utilisateur hors d'un nom d'asset** : un titre (« Démarrage rapide MORPHEUS
  1.2.4 »), une phrase ou un nom d'une autre forme (`…-release-manifest.json`) n'est pas lu ; il se relit à la montée de
  version.
- `[EXISTANT VÉRIFIÉ]` **Expression de filtre écrite en prose** : seuls les blocs de code délimités sont lus. Une
  expression citée dans une phrase, ou seule dans un bloc sans option ni membre JSON, n'est pas jugée ; les guides n'en
  portent aucune qui cite un champ.
- `[EXISTANT VÉRIFIÉ]` **Valeur d'un champ** : l'analyseur accepte toute valeur non vide d'un champ texte, identité ou
  énuméré. Un exemple qui cite un statut inexistant passe, et rend une réponse vide. Un provider inexistant est refusé
  par [`PublishedProviderExamplesTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/PublishedProviderExamplesTest.java),
  qui compare aux providers embarqués ceux que citent les exemples des guides, des contrats OpenAPI et de l'aide. Ce
  contrôle, hors des exigences R1 à R6, lit les filtres `providerId` par `eq`, `neq` ou `in` et les valeurs de `--provider` et
  `--providers`. Un filtre `providers contains` et un membre JSON `providers` ne sont pas lus.
- `[EXISTANT VÉRIFIÉ]` **Options hors du DSL** : `export query` refuse `--offset` et `--limit`, et une requête sans portée
  est refusée par la CLI ; ce contrôle ne voit ni l'un ni l'autre. Un corps JSON à plat est lu comme des arguments MCP
  quand son bloc ne cite aucune route `/api/v1/`.
- `[EXISTANT VÉRIFIÉ]` **Guillemets internes sous Windows PowerShell 5.1** : cette version ne protège pas les `"` d'un
  argument passé à un exécutable. `--filter 'title contains "session"'` y arrive sans guillemets, ce que l'analyseur
  accepte ; `--filter 'title contains "session expiry"'` y arrive coupé en deux arguments, que la CLI refuse. Il faut y
  écrire `\"`. PowerShell 7 transmet l'argument tel quel. Essai du 2026-12-29 avec un programme Java qui affiche ses
  arguments, sous 5.1.19041 et 7.6.11. Le contrôle lit un bloc comme PowerShell 7 ; les exemples actuels du guide sont
  dans des blocs `bash`.
- `[EXISTANT VÉRIFIÉ]` **Numéro d'ADR sous une autre forme** : « ADR 0065 » avec une espace, un intervalle
  (« ADR-0065 à 0070 ») ou un numéro nu hors d'une colonne « ADR » n'est pas lu. La convention des pages est `ADR-NNNN`. Le test
  dit que l'ADR est en vigueur, pas qu'il porte le choix de la ligne : la revue le lit.
- `[EXISTANT VÉRIFIÉ]` **ADR archivé sans préfixe** : un chemin d'archive comme `0027-native-distribution-without-container-image.md`
  n'est pas lu, donc une page peut citer un chemin inexistant de cette forme. Une ligne coupée de sa table par une ligne
  vide n'a plus de colonne « ADR » : son numéro nu n'est pas lu non plus.
- `[EXISTANT VÉRIFIÉ]` **Table retirée d'une section qui en a plusieurs** : R8 exige une table par section, pas chacune des
  siennes. La section 3 en a trois : la perte de l'une se lit à la revue.
- `[EXISTANT VÉRIFIÉ]` **Chaîne présente dans un commentaire** : R8 cherche un texte, donc une chaîne qui ne vit plus que
  dans un commentaire passe. Les commandes `grep`, les phrases hors table et les sections sur la CI de la commande d'audit
  ne sont pas jugées.

- `[EXISTANT VÉRIFIÉ]` **Méthode seule qui change de classe** : R9 l'admet tant qu'un test porte ce nom. Un champ ou une
  variable d'un test qui porte ce nom l'admet aussi.
- `[EXISTANT VÉRIFIÉ]` **Changement actif écrit en prose** : R10 ne juge « actif » que dans la colonne du changement.
  Un nom daté dit actif hors d'une table passe, parce que son dossier d'archive existe ; la revue le lit.
- `[EXISTANT VÉRIFIÉ]` **Changement cité sans date ni « actif »** : il n'est pas jugé.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Un cliquet relevé sans la page de règles | « Quand une valeur… » | archive `2026-11-06-compare-every-document-that-states-a-fact-to-its-source` | `GovernanceSurfaceCoherenceTest#everyRatchetARulePageCopiesUnderItsKeyEqualsTheKey` ; `#aRatchetRowIsComparedByValueAndARetiredKeyIsRefusedWhileADatedParagraphIsNotRead` |
| R1 | Une clé retirée du fichier | idem | idem | `GovernanceSurfaceCoherenceTest#aRatchetRowIsComparedByValueAndARetiredKeyIsRefusedWhileADatedParagraphIsNotRead` |
| R1 | Une mesure datée n'est pas comparée | idem | idem | idem |
| R1 | Le contrôle a trouvé des valeurs à comparer | idem | idem | idem (scan vide refusé) |
| R4 | Un passage de version qui ne touche que le POM | « Quand une valeur… » | idem | `GovernanceSurfaceCoherenceTest#everyCurrentProductVersionAGovernancePageStatesEqualsTheRootPom` ; `#aCurrentVersionStatementIsComparedWhileADatedReleaseAndADependencyVersionAreNot` |
| R4 | La forme d'un énoncé courant | idem | idem | `GovernanceSurfaceCoherenceTest#aCurrentVersionStatementIsComparedWhileADatedReleaseAndADependencyVersionAreNot` |
| R4 | Une release datée n'est pas comparée | idem | idem | `GovernanceSurfaceCoherenceTest#aCurrentVersionStatementIsComparedWhileADatedReleaseAndADependencyVersionAreNot` |
| R4 | Le contrôle a trouvé une version courante à comparer | idem | idem | idem (scan vide refusé) |
| R2 | Le paquet supprimé par un renommage | « Quelle mention… » | idem | `OpenSpecChangePackageCitationTest#everyPackageAnActiveChangeCitesExistsInTheReactorSources` ; `#anAbsentPackageIsRefusedWhereverItIsCitedAndAnExistingOneUnderEveryForm` |
| R2 | Un paquet existant cité sous plusieurs formes | idem | idem | `OpenSpecChangePackageCitationTest#anAbsentPackageIsRefusedWhereverItIsCitedAndAnExistingOneUnderEveryForm` |
| R2 | Une archive cite un ancien nom | idem | idem | idem |
| R2 | Aucun changement actif | idem | idem | `OpenSpecChangePackageCitationTest#noActiveChangeIsReadAsNoCitationWhileTheCorpusProvesTheRefusal` |
| R3 | Un renommage raconté | idem | idem | `OpenSpecChangePackageCitationTest#onlyTheTwoMarksAdmitAnAbsentPackageAndTheCreationMarkDoesNotOutliveTheCreation` |
| R3 | Un paquet qu'un changement propose de créer | idem | idem | idem |
| R3 | Une marque restée après la création | idem | idem | idem |
| R3 | Une autre formulation n'est pas une marque | idem | idem | idem |
| R5 | Guide à la version courante | « Comment le gate juge-t-il… » | `2026-12-26-keep-the-installer-names-of-user-guides-current` | `UserGuideInstallerNamesTest#everyInstallerNameOfAnActiveUserPageCarriesTheRootPomVersion` ; `#aGuideAtTheRootPomVersionIsAccepted` |
| R5 | Guide resté à une version passée | idem | idem | `UserGuideInstallerNamesTest#aGuideLeftAtAPastVersionIsRefusedWithItsPageLineAndVersion` |
| R5 | Guide de mise à niveau | idem | idem | `UserGuideInstallerNamesTest#anUpgradeGuideAndAReleaseNoteKeepTheNamesOfTheirRelease` ; `#everyExemptionByNameStillDesignatesAPage` |
| R5 | Aucun nom d'installeur trouvé | idem | idem | `UserGuideInstallerNamesTest#pagesThatNameNoVersionedInstallerAreRefusedAsAnEmptyScan` |
| R6 | Les exemples de la révision courante sont acceptés | « Quels éléments… », « Quand un exemple… » | `2026-12-29-keep-query-guide-examples-executable` | `UserGuideQueryExamplesTest#everyQueryExampleOfAnActiveUserPageIsAcceptedByTheProductParser` ; `#aCommandIsReadAsTheShellOfItsBlockReadsIt` ; `#everyNameOfPowerShellGivesABlockItsQuoting` |
| R6 | Un exemple filtre un champ que son entité ne porte pas | « Quand un exemple… » | idem | `UserGuideQueryExamplesTest#aFilterOnAFieldTheEntityDoesNotCarryIsRefusedWithItsPageLineAndDiagnostic` ; `#theArgumentsOfAnMcpCallAndAnHttpBodyAreJudgedLikeACommand` ; `#aQueryWrittenInTheShapeOfTheOtherTransportIsRefused` ; `#aJsonQueryTheProductCouldNotReadIsRefused` ; `#thePageAnExampleAsksForIsJudgedToo` |
| R6 | Un exemple projette un champ que son entité ne porte pas | idem | idem | `UserGuideQueryExamplesTest#aProjectedFieldTheEntityDoesNotCarryIsRefusedWithItsName` ; `#everyRefusedExampleAndEveryDiagnosticAreGivenAtOnce` |
| R6 | Un filtre est donné en exemple sans son entité | idem | idem | `UserGuideQueryExamplesTest#aFilterWrittenWithoutItsEntityIsRefusedAndTheEntityIsAskedFor` ; `#aCommandItsShellWouldBreakIsRefused` ; `#aQueryOptionGivenTwiceOrAValueCutByASpaceIsRefusedAsTheCommandLineRefusesIt` ; `#aSyntaxWrittenInACodeBlockIsSentBackToProse` |
| R6 | Un relevé daté garde ses exemples d'époque | idem | idem | `UserGuideQueryExamplesTest#anUpgradeGuideAndAReleaseNoteKeepTheExamplesOfTheirRelease` |
| R6 | Aucun exemple n'est lu | idem | idem | `UserGuideQueryExamplesTest#pagesThatGiveNoQueryExampleAreRefusedAsAnEmptyScan` |
| R7 | Les pages de la révision courante citent des ADR en vigueur | « Quelle consigne… », « Quand une consigne… » | `2026-12-30-point-agent-instructions-at-what-they-verify` | `GovernanceSurfaceCoherenceTest#everyDecisionRecordAGovernancePageCitesIsInForce` |
| R7 | Une règle cite un ADR archivé | « Quand une consigne… » | idem | `GovernanceSurfaceCoherenceTest#anArchivedRecordAndAnUnknownNumberAreRefusedWhileAnOrdinaryNumberIsNotRead` |
| R7 | Une page cite un numéro jamais attribué | idem | idem | idem |
| R7 | Un nombre de quatre chiffres n'est pas un ADR | idem | idem | idem |
| R7 | Aucun numéro n'est lu | idem | idem | `GovernanceSurfaceCoherenceTest#pagesThatCiteNoDecisionRecordFailInsteadOfPassing` |
| R8 | Les attentes de la révision courante sont vraies | « Quelle consigne… », « Quand une consigne… » | idem | `SecurityAuditCommandAnchorsTest#everyStringTheCommandStatesIsTrueOfItsFile` ; `#aPathFromTheRootAndAStringThatHoldsAPipeAreRead` |
| R8 | Une chaîne a suivi une extraction | « Quand une consigne… » | idem | `SecurityAuditCommandAnchorsTest#aStringThatFollowedAnExtractionIsRefusedWithItsLineItsFileAndTheString` |
| R8 | Une chaîne interdite apparaît | idem | idem | `SecurityAuditCommandAnchorsTest#aBannedStringThatAppearsIsRefusedWithItsLineItsFileAndTheString` |
| R8 | Le fichier nommé a disparu | idem | idem | `SecurityAuditCommandAnchorsTest#aFileThatIsGoneIsRefusedForAnExpectedAndForABannedString` ; `#aNameTwoMainSourcesCarryIsRefusedWhileATestSourceOfThatNameIsNotRead` |
| R8 | La table a été retirée | idem | idem | `SecurityAuditCommandAnchorsTest#anAuditedSectionThatLostItsTableIsRefusedWhileTheOthersKeepTheirs` ; `#aCommandThatExpectsOrBansNothingFailsInsteadOfPassing` ; `#aRowCutFromItsTableByABlankLineIsRefusedInsteadOfReadAsAHeader` ; `#aRowOrATableOfAnotherShapeIsRefusedInsteadOfSkipped` |
| R9 | Les pages de la révision courante citent des tests qui existent | « Quels éléments… », « Quand une citation… » | `2026-12-30-check-the-tests-specification-pages-cite` | `SpecificationPageCitationTest#everyCitationOfASpecificationPageExistsOrIsAMentionWithItsReason` |
| R9 | Une méthode accolée à sa classe a été renommée | « Quand une citation… » | idem | `SpecificationPageCitationTest#aRenamedMemberIsRefusedAfterItsClassAndAfterALinkToIt` |
| R9 | Une méthode est écrite après un alias | « Quand une citation… » | idem | `SpecificationPageCitationTest#aMemberWrittenAfterAnAliasIsJudgedInTheClassThePageNamesForIt` |
| R9 | Une méthode citée seule n'existe nulle part | idem | idem | `SpecificationPageCitationTest#aMemberWrittenAloneIsDeclaredBySomeJavaOrPythonTest` |
| R9 | Une classe de test citée a disparu ; Un bloc de code n'est pas une citation | idem | idem | `SpecificationPageCitationTest#aTestClassThatIsGoneIsRefusedWhileAFencedBlockAndAPathAreNotRead` |
| R9 | Une page raconte un test supprimé | idem | idem | `SpecificationPageCitationTest#aMentionIsAdmittedForItsOwnPageAndRefusedWhenItIsStaleOrHasNoReason` |
| R9 | Rien n'est lu | idem | idem | `SpecificationPageCitationTest#pagesThatCiteNoTestAreRefusedAsAnEmptyScan` |
| R10 | Un changement actif est nommé ; Un changement actif est anonyme ; Le changement a été archivé depuis | « Quand une citation… » | idem | `SpecificationPageCitationTest#aChangeCalledActiveIsNamedAndIsInFolderOfActiveChanges` |
| R10 | Un changement archivé n'existe pas | idem | idem | `SpecificationPageCitationTest#aDatedChangeThatTheArchiveDoesNotHoldIsRefused` |
| R10 | Aucune colonne du changement n'est lue | « Quand une citation… » | idem | `SpecificationPageCitationTest#pagesThatCiteNoTestAreRefusedAsAnEmptyScan` |

## Sources

- Règles de dépôt : `.claude/rules/meta.md`, `.claude/rules/coverage.md` (table des cliquets), `.claude/rules/governance.md`.
- Conventions de rédaction OpenSpec : [`../OPENSPEC_SCHEMA.md`](../OPENSPEC_SCHEMA.md).
- Pages liées : [`dependency-version-management.md`](dependency-version-management.md),
  [`module-package-correspondence.md`](module-package-correspondence.md).
