# ADR-0103 — Assertion textuelle et règle ArchUnit n'enforcent pas la même chose

> **Archivée.** Le critère de choix entre assertion textuelle et règle ArchUnit est une convention de test, tenue par `.claude/rules/architecture.md` et la skill `enforcement-choice`. Les décisions de contrat qu'il portait sont consolidées : options de la CLI dans [ADR-0130](BE-0130-contrat-des-options-de-la-cli.md), query string, énumérés publiés et lecture du chemin HTTP dans [ADR-0066](../../../architecture/adr/ARCH-0066-versioned-http-api-contract.md). Ce texte n'est plus en vigueur et n'est pas tenu à jour.

- Statut : **Remplacée par ADR-0130**
- Date : 10 septembre 2026
- Dépend de : ADR-0078 et ADR-0093 (sémantique tri-state), ADR-0085 (déterminisme des gates)
- Portée : `morpheus-architecture-tests` — critère de choix du mécanisme d'enforcement

## Contexte

`morpheus-architecture-tests` compte 119 classes de test. Une large part de ses assertions ne sont pas
des assertions sur du comportement mais sur du **texte** : elles lisent un fichier du dépôt et y
cherchent une chaîne. Une sous-famille a la forme strictement mécanique :

```java
assertFalse(<source .java lu>.contains("<Identifiant>"));
```

Chacune dit « cette classe ne doit pas dépendre de celle-là », ce qui est mot pour mot l'énoncé d'une
règle ArchUnit. ArchUnit 1.5.0 est déjà une dépendance déclarée du module et n'y servait avant ce
pilote que dans **cinq** classes.

Les totaux exacts dépendent de la regex de comptage et **ne doivent pas être recopiés** (`rules/meta.md`).
Mesure du 10/09/2026 sur `origin/develop`, méthode citée pour être rejouable :

| Grandeur | Commande | Valeur mesurée |
|---|---|---|
| assertions du module | `grep -rhoE "assert[A-Z][A-Za-z]*\("` | 2 885 |
| dont `assertTrue/False(<var>.contains(` | `grep -rhoE "assert(True\|False)\([a-zA-Z0-9_]+\.contains\("` | 1 525 |
| famille mécanique ci-dessus | `grep -rhoE "assertFalse\([a-zA-Z0-9_]+\.contains\(\"[A-Z][A-Za-z0-9_]*\"\)\)"` | 198 |
| classes la portant | même motif, `grep -rl` | 30 |

L'audit du 10/09/2026 annonçait 2 880 / 1 428 / 197 / 32 avec une regex plus large — l'écart est de
définition, pas de fond, et **aucune décision de cet ADR n'en dépend**.

Ce même audit a résolu 502 de ces assertions jusqu'à leur fichier cible pour chercher celles que seul
un commentaire satisfait — le cas où l'assertion serait creuse. **Une seule sur 502**, et elle est
délibérée. Il n'y a donc **aucun contournement vivant** : ce qui suit réduit une dette de forme, ne
répare pas une fuite. La barre est en conséquence « aucune règle affaiblie », pas « le build est
vert ».

### La question que cet ADR tranche

La formulation intuitive — « ArchUnit est le bon outil, le texte est un pis-aller historique » — est
fausse, et il faut l'écrire avant qu'un mainteneur ne migre la famille entière sur cette croyance.

Les deux formes n'enforcent pas la même proposition :

| | `assertFalse(src.contains("X"))` | `noClasses()…should().dependOnClassesThat()…` |
|---|---|---|
| Interdit | la **mention** de `X` dans la source | la **dépendance** compilée vers `X` |
| Voit un nom en commentaire ou en littéral | **oui** | non |
| Voit une dépendance que personne n'a épelée | non | **oui** |
| Voit une dépendance indirecte | non | **oui** |
| Voit une référence à une constante de compilation | **oui** | **non** — javac l'inline |
| Portée | tout `src/main/java`, y compris hors classpath | le classpath du module de test |

**Aucune des deux colonnes ne domine l'autre.** Le choix se fait donc par intention, jamais par
préférence d'outil.

### L'angle mort mesuré, pas supposé

La quatrième ligne du tableau est celle qu'on oublie, et elle a été vérifiée expérimentalement sur le
pilote plutôt que déduite.

`javac` remplace toute référence à une constante de compilation (`static final` d'un type primitif ou
`String`, initialisée par une expression constante) par sa valeur. La classe compilée qui écrit
`MorpheusRemoteRoutePolicy.GET` porte le `String` `"GET"` et **aucune référence** à la classe dont il
vient. Une règle ArchUnit passe ; une recherche du nom échoue.

Parmi les huit identifiants interdits par le pilote, deux appartiennent à des classes qui déclarent
de telles constantes : `MorpheusHttpResponseWriter` (une) et `MorpheusRemoteRoutePolicy` (trois).
Toutes quatre sont `private` aujourd'hui — l'angle mort est donc fermé **par accident, pas par
conception** : ces classes partagent leur package avec leurs consommateurs, donc élargir une
constante en package-private est un changement d'un mot qui le rouvre sans rien pour le signaler.

L'expérience 5 du pilote a exécuté exactement ce scénario. La règle ArchUnit a **passé** ; seule
l'assertion textuelle conservée a mordu.

Et ce n'est pas un scénario de laboratoire : **l'angle mort est déjà exercé dans le code actuel.**
`MorpheusHttpServer` déclare `public static final String API_PREFIX = "/api/v1"`, empruntée par neuf
classes de `morpheus-api`, dont quatre routeurs `*HttpRoutes`. Chacune de ces références est inlinée
à la compilation : pour ArchUnit, ces routeurs ne dépendent **pas** de `MorpheusHttpServer`. Toute
règle qui prétendrait borner ce couplage sans assertion textuelle le manquerait aujourd'hui, sur du
code livré.

### Une seconde asymétrie : `contains` produit des faux positifs

L'inverse existe aussi et se constate sur les mêmes fichiers. `assertFalse(x.contains("HttpServer"))`
vise le type `com.sun.net.httpserver.HttpServer`, mais la chaîne est également un sous-mot de
`MorpheusHttpServer`. Six routeurs écrivent `MorpheusHttpServer.SyncRequest` ou
`MorpheusHttpServer.API_PREFIX` : appliquée à eux, l'assertion échouerait sur un couplage qu'elle ne
visait pas. Une règle de package ne confond pas les deux.

Le texte rate donc des dépendances réelles **et** en signale d'imaginaires ; la règle ArchUnit fait
l'exact opposé. C'est la raison de fond pour laquelle le choix se fait par intention et non par
préférence d'outil.

## Décision

**Le mécanisme d'enforcement se choisit par l'intention de la règle, énoncée en une phrase avant
d'écrire quoi que ce soit.**

### 1. Une règle ArchUnit remplace le texte quand l'intention est « aucune dépendance »

Et à trois conditions cumulatives, vérifiées et non supposées :

1. **La classe visée est réellement dans l'ensemble importé.** `importPackages("com.morpheus")` ne
   voit que le classpath de `morpheus-architecture-tests`. `morpheus-mcp-transport` y arrive
   transitivement via `morpheus-mcp` ; **`morpheus-provider-reference` et `morpheus-provider-testkit`
   n'y sont pas** — le premier est délibérément chargé comme JAR depuis `target/` par les tests M22.
2. **Le type interdit ne peut pas être atteint par une constante inlinée**, ou le texte est conservé
   en plus (voir 3).
3. **La règle exprime la vraie portée de l'intention.** Un littéral peut être un *préfixe de
   famille*, pas un nom de classe : `assertFalse(x.contains("MorpheusRemote"))` interdit dix types,
   pas un. Traduit naïvement en une règle sur une classe unique, il en perd neuf.

### 2. L'assertion textuelle reste seule quand l'intention est « ce nom ne doit pas apparaître ici »

C'est le cas de tout ce qui n'est pas du Java compilé, et de certains invariants de sécurité.

**Les assertions visant un artefact non-Java ne sont pas concernées par cette décision** — `.yml`,
`.ps1`, `.md`, `.iss`, `.yaml`, `.sh`, `.xml`. Pour un workflow, un script
ou un Markdown, le texte est la **seule prise possible** et c'est le bon outil. `.claude/rules/security.md`
l'écrit déjà : ces invariants sont *« assertés textuellement dans les sources »* et *« supprimer une
de ces chaînes casse le build »*. Rien ici ne change cela.

Restent seuls textuels, même quand la cible est du Java :

- **Les interdits de chaîne par nature** : `activateDefaultTyping(`, `enableDefaultTyping(`,
  `request.header("Authorization"`, `token + "|"`. Ceux-là sont scannés sur **tout**
  `src/main/java`, au-delà du classpath d'ArchUnit — les migrer perdrait les fichiers des modules
  absents de ce classpath. C'est la perte que cet ADR existe surtout pour empêcher.
- **Les expressions de câblage.** MORPHEUS câble explicitement (`.claude/rules/architecture.md`) et
  aucune règle sur le bytecode ne peut dire *quel argument* un constructeur a reçu.
  `new MorpheusDiagnosticsHttpRoutes(this.service)` n'est pas exprimable en ArchUnit.

### 3. Les deux formes coexistent quand chacune voit ce que l'autre rate

Le coût de deux assertions qui disent la même chose sous deux angles est très inférieur à celui d'une
règle perdue. La coexistence est donc le défaut en cas de doute, et elle est **obligatoire** dès que
le type interdit déclare une constante de compilation.

Elle est également retenue pour les frontières de sécurité, où la mention elle-même est un signal :
`MorpheusRemoteRole` est un `enum`, ses constantes ne sont jamais inlinées et la règle le voit — il
garde son assertion textuelle parce qu'il **est** la frontière RBAC.

### 4. Une règle migrée n'est acceptée qu'après avoir été cassée

Une règle qui passe ne prouve rien : une règle vide passe aussi. Toute règle migrée doit être
accompagnée de la violation qui la fait échouer, introduite puis retirée, et le résultat consigné.

Cette exigence n'est pas nouvelle dans ce dépôt : `CoverageQualityGateTest#ratchetRejectsARegressionThatTheOldD2FloorWouldHaveAccepted`
et `perModuleRatchetWindowRejectsAnUnqualifiedRaiseAndAReturnToTheD2Floor` prouvent déjà la fenêtre du
ratchet aux deux bouts au lieu de se contenter de la valeur configurée du jour.

Le filet d'ArchUnit y aide et **reste activé** : `archRule.failOnEmptyShould` vaut `true` par défaut
et rien dans ce dépôt ne le désactive. Une règle dont la clause `that()` ne retient aucune classe
échoue bruyamment. Vérifié : une règle pointée sur `ReferenceSpecificationProvider`, classe hors du
classpath, produit *« failed to check any classes »* et casse le build. **Ne pas le désactiver.**

### 5. Découper par intention, jamais par classe

Regrouper huit assertions textuelles en une règle ArchUnit par classe de test ferait **descendre** le
nombre de méthodes `@Test`, et `.claude/rules/testing.md` interdit d'affaiblir `architectureTestsMinimum`.

Le pilote montre que le découpage par intention produit l'effet inverse : une méthode qui portait deux
intentions et seize assertions en a donné **six**, et le compte du module est passé de **414 à 419**.
Compter avant, compter après ; si le total descend, c'est le découpage qui est faux, pas le ratchet.

## Conséquences

### Acquis

- Le pilote `LocalDiagnosticsHttpRoutesArchitectureTest` couvre strictement plus qu'avant :
  la famille `MorpheusRemote*` entière (dix types au lieu de deux), les packages
  `com.sun.net.httpserver..` et `tools.jackson..` entiers au lieu de trois noms, et toute méthode
  nommée `routeDiagnostics` quelle que soit sa signature.
- Sept violations ont été introduites puis retirées ; chacune a fait échouer la règle visée et elle
  seule. Le détail est dans la PR du pilote.
- `architectureTestsMinimum` n'est pas touché et ne l'a jamais été.

### Assumé

- **La migration est additive plus souvent que substitutive.** Trois des huit littéraux du pilote
  gardent leur assertion textuelle. Un mainteneur qui espérait supprimer 198 assertions doit
  s'attendre à en supprimer une partie seulement, et à en ajouter des règles.
- **Le gain n'est pas la réduction de volume, c'est la portée.** Compter les lignes supprimées est le
  mauvais indicateur ; ce qui compte est le nombre de violations désormais atteignables.

### Non décidé par cet ADR

> Tranché par l'amendement du 11 septembre 2026, en fin de document. Le texte ci-dessous est conservé tel
> qu'il a été écrit le 10 septembre.

La généralisation aux **vingt-neuf classes restantes** de la famille mécanique (trente la portent, une
est pilotée ; l'audit en annonçait trente-deux, écart de regex sans incidence). Le pilote donne la méthode et
son coût réel ; il ne donne pas mandat. Toute extension applique les cinq règles ci-dessus,
classe par classe, avec sa preuve de violation.

**Et surtout : le périmètre par classe est porteur, pas accidentel.** L'idée naturelle en voyant
trente classes répéter les mêmes interdits est d'exprimer la frontière **une fois** sur la famille
`*HttpRoutes`, comme `LayerDependencyTest` le fait pour les modules. Mesuré, ce raccourci est faux :
sur les dix-sept routeurs `*HttpRoutes` de `morpheus-api`, **neuf portent légitimement `HttpExchange`**
et le décodeur ou le mapper qui va avec — ce sont exactement ceux qui lisent un corps de requête. Une
règle unique sur la famille échouerait immédiatement, et l'affaiblir pour qu'elle passe reviendrait à
supprimer l'invariant des huit routeurs en lecture seule.

La partition utile n'est donc pas « par classe » ni « par famille » mais **par capacité** : les
routeurs qui lisent un corps et ceux qui n'en lisent pas. Trois interdits en revanche sont bien
famille-larges et vérifiés tels quels — aucun des dix-sept ne porte `MorpheusRemote*`,
`MorpheusHttpResponseWriter` ni `MorpheusHttpPathParser`. Ceux-là, et eux seuls, s'expriment une fois
pour toutes.

### Ce qu'il ne faut pas faire

Migrer `assertFalse(src.contains("activateDefaultTyping("))` vers ArchUnit. Ce scan porte aujourd'hui
sur **tout** `src/main/java`, y compris les fichiers absents du classpath des tests d'architecture.
Une règle ArchUnit équivalente serait silencieusement plus étroite — exactement le genre de perte que
la section 2 existe pour interdire.

## Amendement du 11 septembre 2026 — la généralisation est décidée, par groupe de capacité

La section « Non décidé par cet ADR » laissait un mandat ouvert. Il est tranché ici en trois groupes, et chacun
reçoit son propre verdict : un mandat ouvert indéfiniment finit par être rouvert par quelqu'un qui n'a pas le
contexte du pilote.

### Le périmètre, recompté

Recompté le 11/09/2026 sur `develop` (`a1417cc8`), avec la regex de la famille mécanique donnée plus haut :
**193** assertions dans **30** classes, pilote compris, donc **29** classes restantes — le brief de reliquat en
annonçait 31 et 192, écart de définition sans incidence sur la décision.

Leur répartition décide du découpage mieux que leur nombre :

| Groupe de classes | Classes | Assertions de la famille |
|---|---|---|
| tests de routeurs `Local*HttpRoutesArchitectureTest` | 13 (pilote compris) | 83 |
| autres cibles : services `*ApiService`, plomberie `LocalHttp*`, bootstraps local et remote, serveur remote | 17 | 110 |

Sur les 83 assertions des routeurs, **49** portent les trois interdits vérifiés famille-larges
(`MorpheusRemoteRoutePolicy` 13, `MorpheusRemoteRole` 13, `MorpheusHttpResponseWriter` 13,
`MorpheusHttpPathParser` 10) et **32** la frontière transport/JSON (`JsonMapper` 11, `HttpServer` 9,
`HttpExchange` 6, `MorpheusHttpRequestDecoder` 5, `CanonicalJsonSerializer` 1).

Et un fait que le décompte par assertion cachait : `morpheus-api` déclare **dix-sept** routeurs pour **treize**
tests de routeur. `MorpheusPolicyHttpRoutes`, `MorpheusPolicyManagementHttpRoutes`, `MorpheusQueryHttpRoutes` et
`MorpheusReasoningHttpRoutes` ne portaient **aucun** de ces interdits.

### Groupe 1 — les trois interdits famille-larges : oui, livré

`HttpRoutesFamilyArchitectureTest` les exprime une fois sur tous les `*HttpRoutes` : aucun routeur n'atteint le
modèle d'autorisation remote (`MorpheusRemote*`), n'écrit la réponse lui-même (`MorpheusHttpResponseWriter`), ne
parse le chemin lui-même (`MorpheusHttpPathParser`).

**Ce groupe ne supprime aucune assertion** : les 49 assertions textuelles par routeur restent. Son gain est la
portée — les quatre routeurs sans test, et tout routeur ajouté ensuite, sont couverts sans que personne ait à
s'en souvenir.

Les règles de la section Décision, appliquées :

- **Classe dans l'ensemble importé.** Les dix-sept routeurs sont dans `morpheus-api`, sur le classpath. Mais
  `failOnEmptyShould` ne voit pas une famille qui rétrécit de dix-sept à seize ; une quatrième méthode exige donc
  que les routeurs vus par ArchUnit soient **exactement** ceux que déclarent les sources de tous les modules.
- **Constante inlinable — c'est ici que ce groupe diffère du pilote.** Les constantes du pilote étaient toutes
  `private`. La famille `MorpheusRemote*` en expose qui ne le sont pas : `MorpheusRemoteHttpServer` en déclare
  deux `public` et trois package-private, `MorpheusRemoteIdentityFile` quatre `public`. La coexistence est donc
  **obligatoire** : la règle `MorpheusRemote*` est doublée d'un scan textuel de toutes les sources
  `*HttpRoutes.java`, de même que la règle `MorpheusHttpResponseWriter` (une constante `private`,
  `JSON_CONTENT_TYPE`). `MorpheusHttpPathParser` n'en déclare aucune : règle seule.
- **Portée réelle.** `MorpheusRemote` est un préfixe de famille ; il est exprimé comme tel
  (`haveSimpleNameStartingWith`), pas comme deux noms.
- **Cassée avant d'être acceptée.** Six exécutions, chaque violation retirée ensuite. Chacune a lancé la classe
  de la famille avec les trois seules suites qui nomment l'un des quatre routeurs sans test
  (`D2RepositoryHardeningArchitectureTest`, `RepositoryDocumentationCoherenceTest`,
  `LocalHttpServerBootstrapArchitectureTest`) :

| # | Violation introduite | Résultat |
|---|---|---|
| E0 | aucune | tout est vert |
| E1 | `MorpheusRemoteProxyTransport.class` dans `MorpheusPolicyHttpRoutes` | la règle `MorpheusRemote*` échoue ; les trois autres suites **passent** — avant ce groupe, rien ne l'attrapait |
| E2 | `MorpheusRemoteHttpServer.MAX_CONCURRENT_REQUESTS` dans `MorpheusQueryHttpRoutes` | **la règle ArchUnit passe**, javac ayant inliné la valeur ; seul le scan textuel échoue (`routers mentioning MorpheusRemote: [MorpheusQueryHttpRoutes]`) |
| E3 | `MorpheusHttpResponseWriter.class` dans `MorpheusReasoningHttpRoutes` | `noRouterWritesTheResponseItself` échoue, et elle seule |
| E4 | `MorpheusHttpPathParser.class` dans `MorpheusPolicyManagementHttpRoutes` | `noRouterParsesThePathItself` échoue, et elle seule |
| E5 | `ProbeHttpRoutes` déclaré dans `morpheus-provider-testkit`, hors du classpath ArchUnit | `theRulesSeeEveryRouterTheSourcesDeclare` échoue en le nommant |

E2 rejoue sur la famille `MorpheusRemote*` l'expérience 7 du pilote, avec une différence qui aggrave le
constat : la constante utilisée est **publique aujourd'hui**. Pour cette famille, l'angle mort n'est pas fermé
par accident ; il est ouvert, et seul le texte le couvre.

Quatre méthodes `@Test` ajoutées, aucune retirée : le compte du module monte.

### Groupe 2 — la frontière transport/JSON, par capacité : oui, dans une PR dédiée

Ces 32 assertions ne sont pas famille-larges ; c'est la **capacité** qui les partage.

- **Les huit routeurs sans corps de requête** — `Composition`, `Diagnostics`, `ExternalReference`,
  `IntegrationStatus`, `ProviderPlugin`, `Root`, `Specifications`, `Versions` — ne dépendent ni de
  `com.sun.net.httpserver..`, ni de `tools.jackson..`, ni de `MorpheusHttpRequestDecoder`. Le pilote l'exprime
  déjà pour `Diagnostics`. La règle vise les huit **listés explicitement** dans le `that()`, jamais par suffixe :
  un neuvième routeur doit être classé par quelqu'un, pas par défaut.
- **Les neuf routeurs qui lisent un corps** — `Changes`, `Policy`, `PolicyManagement`, `Portfolio`,
  `ProjectRoot`, `ProjectSync`, `Query`, `Reasoning`, `Requirements` — portent légitimement `HttpExchange` et un
  décodeur. Ce qui leur reste interdit, le serveur et le mapper JSON notamment, s'établit littéral par littéral
  avant d'écrire la règle.

C'est le premier groupe **substitutif** : `HttpServer`, `HttpExchange` et `JsonMapper` sont des types JDK et
Jackson, et la règle de package corrige en passant le faux positif de `contains("HttpServer")` sur
`MorpheusHttpServer`. Il n'est pas livré avec le groupe 1 — une PR par groupe, chacune avec ses preuves — et il
est suivi comme **DT-15** dans le registre des risques, pour ne pas redevenir un mandat implicite.

**Livré le 15/09/2026, sur une partition corrigée par la mesure.** L'établissement littéral par littéral a
montré que les neuf routeurs à corps forment deux groupes — cinq lisent leur corps par
`MorpheusHttpRequestDecoder` sans jamais toucher Jackson, quatre (`Policy`, `PolicyManagement`, `Query`,
`Reasoning`) construisent leur propre `JsonMapper` —, si bien que `HttpRoutesTransportBoundaryArchitectureTest`
livre un découpage 8/5/4 où la règle du dernier groupe exige la configuration stricte du mapper au lieu d'interdire
une dépendance. `MorpheusHttpServer` n'y est la frontière d'aucun groupe, quatre routeurs n'en lisant qu'une
constante inlinée et deux en décodant des records imbriqués ; le détail et les violations exécutées sont dans la
clôture de DT-15 du registre des risques.

### Groupe 3 — les cibles sans famille : non

Les 110 assertions des 17 autres classes visent des cibles uniques ou presque — `QualityReportService`,
`LocalSourceInventoryScanner`, `RequirementQueryService`, les services `*ApiService`, la plomberie `LocalHttp*`,
les bootstraps et le serveur remote. **Elles ne migrent pas.**

- Sans famille, le coût du pilote ne se mutualise pas : chaque littéral redemande son comptage de constantes et
  son cycle de violation, pour un gain de portée que rien, aujourd'hui, ne mesure.
- `RemoteServerArchitectureTest` (19 assertions) garde des frontières de sécurité, où la mention elle-même est
  un signal (section 3).

Ce refus se rouvre sur un **fait** — une dépendance réelle qu'une de ces assertions textuelles a manquée —, pas
sur l'impression que la famille est répétitive.

## Amendement du 16 septembre 2026 — un interdit famille-large doit être vrai de chaque membre, pas seulement juste d'intention

L'amendement précédent tranche *où* énoncer une règle : par groupe de capacité, jamais par famille entière. Il ne
disait pas comment reconnaître qu'un interdit déjà écrit sur une famille n'y a jamais eu sa place. DT-17 en a
fourni le cas, et il est plus instructif qu'une erreur de portée ordinaire.

`HttpRoutesFamilyArchitectureTest#noRouterWritesTheResponseItself` interdisait à tout `*HttpRoutes` de dépendre de
`MorpheusHttpResponseWriter`, au motif qu'« un routeur retourne un `MorpheusHttpRouteResponse` ; l'encodage
appartient au serveur ». L'intention est juste et la formulation était verte depuis le 11/09/2026.

Elle était pourtant fausse de quatre des dix-sept routeurs. Les treize que le serveur porte en champ retournent
bien une valeur et ne touchent jamais l'échange. Les quatre qui enregistrent leur propre contexte HTTP ont
toujours écrit leur réponse eux-mêmes — ils n'avaient pas d'autre interlocuteur. Pour eux, **le seul moyen de
satisfaire un interdit portant sur le writer partagé était d'en garder une copie privée** : trois méthodes d'envoi
identiques octet pour octet à celle du writer, plus douze records d'enveloppe redéclarés en `private`. La règle
nommait la bonne intention et **entretenait exactement la duplication qu'elle était censée empêcher**.

Le défaut n'est pas la portée, c'est la **cible**. L'interdit visait le *collaborateur* — un type — là où
l'intention visait la *mécanique* : écrire soi-même sur l'échange. Depuis DT-17 la règle interdit l'appel
`sendResponseHeaders`, qui est vrai des dix-sept et dit ce que le nom de la méthode annonçait déjà : déléguer au
writer du serveur n'est pas écrire sa réponse. Le writer, lui, est devenu une propriété **de groupe** — exigé des
quatre, interdit des deux autres groupes.

### Ce qu'il faut en retenir avant d'écrire un interdit sur une famille

1. **Un interdit vert n'est pas un interdit vrai.** Celui-ci passait parce que les quatre routeurs concernés
   avaient chacun leur duplicata ; c'est la duplication qui le rendait vert. Un interdit qu'un membre ne peut
   satisfaire qu'en dupliquant quelque chose est un interdit mal ciblé — la question à se poser est *comment* ce
   membre le satisfait, pas *s'il* le satisfait.
2. **Interdire une mécanique, pas un collaborateur**, quand l'intention est « X ne fait pas cette chose
   lui-même ». Un collaborateur partagé est le moyen normal de ne pas faire une chose soi-même ; l'interdire
   force chacun à se la refaire.
3. **Une propriété qui s'inverse d'un sous-groupe à l'autre n'est pas une propriété de famille.** Le writer est
   exigé des uns et interdit des autres : aucune règle famille-large ne peut l'exprimer, et essayer produit soit
   un faux, soit un interdit que la duplication satisfait.

Le contrôle correspondant s'ajoute à la section 4 : avant d'accepter une règle **famille-large**, vérifier non
seulement qu'elle est verte, mais **par quel moyen chaque membre la rend verte**. Casser la règle reste
obligatoire ; ici la cassure d'origine (`MorpheusHttpResponseWriter.class` écrit dans
`MorpheusReasoningHttpRoutes`, E3 du 11/09/2026) avait bien échoué — elle prouvait que la règle mordait, pas
qu'elle visait juste.

## Amendement du 26 septembre 2026 (CLI-6) — une aide intégrée se confronte à son parseur en l'exécutant

`morpheus help` documentait `provider-plugins probe --directory PATH --plugin ID --workspace PATH`, une invocation que
`MorpheusProviderPluginCli` refuse sans condition (`probe requires --sha256 HEX`) : l'empreinte de confiance est
exigée par le manifeste de convergence, et c'est l'aide qui était fausse. La documentation de référence était juste ;
rien ne comparait l'aide embarquée au parseur qu'elle décrit.

La proposition à tenir est : **aucune invocation que l'aide documente n'est refusée comme erreur d'usage.** Ni une
règle ArchUnit ni une assertion textuelle ne l'expriment. Le bytecode ne dit rien d'une chaîne d'aide ; une
comparaison textuelle exigerait de connaître, pour chaque commande, ses options reconnues et obligatoires — une donnée
qui n'existe nulle part sous forme lisible, puisque trois adaptateurs les encodent dans une chaîne de `if`. Le
mécanisme retenu est donc **comportemental** : `MorpheusHelpInvocationsParseTest` lit les deux aides embarquées telles
qu'elles sont imprimées (`morpheus help` et `morpheus reason help`), développe chaque ligne d'usage en invocations —
groupes `[...]` retirés, **chaque** branche d'une alternative de commande (`get|versions`) et d'un groupe
`(--project ID | --portfolio ID)` gardée, marqueurs remplis — et les exécute. Un refus d'usage (code `2`) fait échouer
la garde ; les lignes qui démarrent un serveur (`mcp`, `api`, `api --remote`) sont confiées à leur parseur de lancement
au lieu d'être démarrées. Un marqueur que la garde ne sait pas remplir échoue au lieu de sauter la ligne : une nouvelle
ligne d'aide est couverte le jour où elle est écrite. Le bloc `Commands:` de l'aide cœur finit au titre de section
suivant, jamais à une ligne vide, et la garde exige qu'il produise des invocations.

Développer les alternatives a trouvé un second cas de la même classe, que la première version de la garde — qui ne
gardait que la première branche — laissait passer : `policy pack list|get|versions [--id ID]` présentait `--id` comme
facultatif, alors que `get` et `versions` l'exigent. L'aide porte désormais deux lignes, `policy pack list` et
`policy pack get|versions --id ID`.

### Alternatives écartées

- **Le test étroit** — transformer la seule ligne `probe` en arguments et vérifier que le parseur l'accepte. Il ferme ce
  constat et laisse passer toutes les autres lignes d'aide ; il aurait laissé passer `policy pack get`.
- **Rendre `--sha256` facultatif** pour que le code rejoigne l'aide : c'est une régression de sécurité, l'empreinte est
  la décision (`contracts/public-surfaces.tsv`, `provider.plugins.probe`).

### Ce que la garde ne prouve pas

Elle prouve qu'aucune invocation documentée n'est refusée **comme erreur d'usage** ; tout autre code vaut
acceptation. Chaque invocation s'exécute contre son propre store vide — aucune ne relit un état qu'une autre a écrit, et
l'ordre des lignes d'aide ne change aucun verdict ; une première version partageait un store, et les lignes
`server identity` ne passaient que parce que `create` précédait les autres. Le store vide l'aveugle sur trois formes,
mesurées en retirant une à une les options obligatoires de chaque ligne :

- **Une commande qui résout l'état avant de valider ses options.** `lifecycle apply` sans `--confirm`,
  `change-orchestration transition-check` sans `--from` ou `--to`, `external-references list` sans `--owner` et
  `resolve` sans `--reference` rendent « projet introuvable » (code `4`) quelles que soient leurs options : si
  l'aide perdait l'une d'elles, la garde resterait verte.
- **Un refus d'état en code `2`.** Plusieurs adaptateurs rendent `2` pour un refus qui porte sur l'état et non sur
  l'invocation : entité inconnue (pack ou version de pack, vue sauvegardée, portefeuille — alors que l'aide publie `3`
  pour « introuvable »), pack non actif dans la portée, et une commande `server identity` lancée alors qu'aucun
  fichier d'identités n'existe. Ces refus sont listés par leur préfixe exact (`STATE_REFUSALS`) ; tout autre refus d'usage fait échouer la
  garde. Mais un refus listé masque ce que le parseur aurait dit ensuite : `views update` sans `--name` est refusé
  comme « vue inconnue ». Le classement de ces refus en code `2` est un défaut distinct, hors du périmètre de ce constat.
- **Les options facultatives et les valeurs.** Une option entre crochets n'est jamais passée ; une alternative de
  valeur (`--role READ|WRITE|ADMIN`) n'est exercée que sur sa première branche — une invocation par valeur, contre un
  store partagé, se heurterait aux doublons qu'elle crée elle-même. Tout mot qui suit une option est lu comme sa
  valeur : une alternative de commande écrite après un drapeau booléen ne serait exercée que sur sa première branche.

**Preuve.** Sur l'aide d'origine, la garde échoue avec exactement la ligne `provider-plugins probe … -> probe requires
--sha256 HEX` ; une fois les alternatives développées, avec exactement `policy pack get` et `policy pack versions ->
--id is required`. Les deux cas sont gardés en fixture (`theGuardRefusesTheProbeLineWithoutItsTrustedPin`,
`theGuardRefusesAPackReadDocumentedWithAnOptionalId`), comme la fin du bloc `Commands:`.

## Amendement du 26 septembre 2026 (CLI-8) — une garde d'option découvre les parseurs au lieu de les nommer

La garde écrite pour CLI-3 cherchait le littéral `SimpleOptions.parse(` et exigeait un `rejectUnknown` dans la même
méthode. Le module compte pourtant plusieurs familles de parseurs permissifs, chacune avec son propre `rejectUnknown`
(`SimpleOptions`, `MorpheusCli.CommandOptions`, les `Options` de `MorpheusCompositionCli` et de
`MorpheusExternalIntegrationCli`), plus des parseurs fermés par un `switch`. Une sous-commande nouvelle appelant
`CommandOptions.parse` sans `rejectUnknown` aurait accepté une option mal orthographiée, code `0`, garde verte. C'est
une garde plus étroite que la classe de défaut : elle nommait un membre là où l'intention visait la famille.

**Décision.** `CliOptionParsingRefusesUnknownOptionsTest` **découvre** les parseurs par leur forme, jamais par leur nom,
et applique trois règles après avoir neutralisé commentaires, littéraux et text blocks (un `rejectUnknown` dans un
commentaire ou un message ne satisfait rien) :

1. **Familles permissives.** Un type qui déclare `void rejectUnknown(` est un parseur qui accepte toute clé. Tout appel
   `<Famille>.parse(` est suivi, **dans le bloc qui l'englobe** — ou dans sa branche, quand ce bloc est le corps d'un
   `switch`, avec ou sans accolades, flèche ou deux-points —, d'un appel `rejectUnknown` ; si un `switch` aiguille
   avant tout appel, chaque branche qui ne se contente pas de lever doit le faire. Chaque famille découverte a au moins
   un site — une famille sans site rendrait la règle vide pour elle. La règle impose une forme : un `rejectUnknown`
   placé après le `try`, le `if` ou la lambda qui contient le `parse` est refusé, bien qu'il s'exécute ; c'est le prix
   d'une borne qui ne laisse pas une branche voisine satisfaire la sienne.
2. **`switch` d'options.** Un `switch` qui porte un libellé `case "--…"` décide quelles options existent ; il a une
   branche `default` qui lève. Transmettre le jeton (`remaining.add(token)`) n'est admis que d'un `switch` qui ne porte
   **que les options globales** (`--json`, `--data-dir`, `--config-dir`, `--db`), dans un parseur du vecteur brut
   d'arguments (`String[]`) : ses restes sont la commande qu'un sous-parseur lira. La contre-vérification a montré
   qu'un critère sur le seul type `String[]` laissait passer `MorpheusReasoningCli.parse`, parseur terminal de ce
   type.
3. **Parseurs terminaux.** Une méthode `parse` dont le premier paramètre est une `List<String>` appartient à une
   famille, ou contient un `switch` d'options, ou **lève** elle-même un refus `unknown … option` — le mentionner ne
   suffit pas. Une famille qui perdrait son `rejectUnknown` tombe ici, sauf si son `parse` refuse déjà lui-même par
   nom : c'est le cas de l'`Options` de `MorpheusCompositionCli`, fermé sur `--project` et `--revision`.

La résolution d'un nom suit la portée Java : un `Options.parse(` désigne d'abord le type imbriqué du même fichier, de
sorte qu'un `Options` fermé par `switch` n'est pas confondu avec l'`Options` permissif d'un autre adaptateur.

Sur l'arbre de ce jour, la garde voit quatre familles et dix-neuf sites d'appel (`CommandOptions` 12, `SimpleOptions` 5,
les deux `Options` 1 chacun) et neuf parseurs terminaux. Ses vingt-trois `switch` d'options ne sont pas tous des
parseurs : trois sont des aiguillages de commande comptés pour un libellé `--help` ou `--version`, six sont ceux des
parseurs de lancement, huit sont des pré-parseurs d'options globales, six sont des parseurs terminaux.

Elle a refusé l'arbre d'origine sur deux sites que la garde précédente laissait passer : `MorpheusCompositionCli` et
`MorpheusExternalIntegrationCli` appelaient `rejectUnknown` dans les méthodes appelées, pas dans celle du `parse`. Le
second était sain, mais ne refusait qu'après la recherche du projet (code `4` au lieu de `2`) ; le premier était un vrai
défaut de la classe CLI-3 : `composition status` et `conflicts` acceptaient `--revision` sans le lire, code `0`. Les
deux vérifient maintenant leurs options avant tout accès à l'état, derrière un `switch` qui refuse d'abord l'action
inconnue.

### Alternatives écartées

- **Quatre littéraux au lieu d'un.** C'est le même défaut avec quatre noms : la cinquième famille ne serait pas vue.
- **Une règle ArchUnit** « une méthode qui appelle `parse` appelle aussi `rejectUnknown` ». Elle verrait la
  co-occurrence, pas l'ordre ni les branches d'un `switch`, et rien de la forme d'un `default`.
- **Un test comportemental par commande** (ajouter `--zz` à chaque invocation). C'est l'invariant vrai, mais il exige
  une invocation valide de chaque commande et un état où elle atteint le parseur ; la contre-vérification de CLI-6 a
  montré que plusieurs commandes résolvent l'état avant leurs options, ce qui masque le refus.

### Ce que la garde ne couvre pas

- **L'argument de `rejectUnknown`.** Un appel autorisant toutes les options satisferait la règle 1 tout en rouvrant
  CLI-3 ; le receveur de l'appel n'est pas vérifié non plus. Les ensembles exacts, vérifiés à la main, sont tenus par
  les tests des adaptateurs, pas par la garde.
- **Un aiguillage par chaîne de `if`** n'est vérifié que pour la présence d'un appel, pas branche par branche.
- **Trois parseurs du vecteur brut** : `MorpheusProductCli.parse` et `MorpheusProviderPluginCli.parse` refusent en fin
  de chaîne de `if`, `MorpheusServerCli.options` contrôle une liste autorisée dans une méthode qui ne s'appelle pas
  `parse`. Chacun a désormais un test d'adaptateur qui soumet une option inconnue ; aucun n'en avait avant ce
  changement.
- **Les parseurs de lancement** (`ApiLaunchOptions`, `McpLaunchOptions`, `RemoteApiLaunchOptions`) passent la règle 2 sur
  un `default` inatteignable : leur vrai refus accumule les jetons inconnus et lève après la boucle, ce que la règle ne
  voit pas. `MorpheusMainTest#eachLaunchParserNamesAnUnknownArgument` le tient pour les trois.
- **Une référence de méthode** (`SimpleOptions::parse`) et **un `switch` dont les libellés sont des constantes**.

**Preuve.** Les auto-tests par fixture épinglent chaque règle dans les deux sens : découverte d'une famille inédite et
homonyme non confondu ; garde dans une autre méthode, un commentaire, une chaîne, une branche voisine (à accolades, sans
accolades, `case` à deux-points) ou après un text block qui contient `\"""` ; `switch` sans `default`, transmission hors options globales, refus mentionné sans être levé.
Cassée pour de vrai sur l'arbre : les deux adaptateurs d'origine, un `rejectUnknown` retiré de `MorpheusCli.syncStatus`,
un `default` de parseur terminal qui stocke le jeton, un `default` de `MorpheusReasoningCli` qui le transmet, un text
block `\"""` ajouté à `MorpheusQueryCli` avec un `rejectUnknown` retiré — chaque fois la garde tombe sur le bon site.

## Amendement du 29 septembre 2026 (API-5) — un énuméré publié est confronté à l'énuméré Java, dans les deux sens

`CompositionConflict.entityType` listait quatre valeurs dans `docs/developer/reference/openapi/morpheus-v1.yaml` alors que
`CompositionEntityType` en publie dix depuis CMP-1 ; `resolution`, trois lignes plus bas, avait été corrigé dans le même
commit. Un énuméré recopié dans un contrat est une liste tenue à la main à côté d'une liste Java, et rien ne les liait :
un client qui valide contre le schéma rejette une réponse que le serveur envoie légitimement, un générateur de client typé
produit une désérialisation qui lève. C'est le défaut des gardes trop étroites vu de l'autre côté — ici il n'y avait pas de
garde du tout.

**Décision.** `PublishedEnumsMatchJavaEnumsTest` déclare une table `(fichier, schéma, propriété, énuméré Java)` et exige
l'égalité des ensembles **dans les deux sens** : une valeur que seul Java connaît est une réponse que le contrat interdit,
une valeur que seul le YAML connaît est une requête que le code refuse. Trois propriétés la tiennent honnête :

1. chaque ligne doit résoudre un énuméré YAML non vide — un chemin qui ne résout rien échoue en le disant, la table ne
   peut pas être vide ;
2. **tout** `enum:` (style flux ou bloc) écrit dans les contrats de `docs/developer/reference/openapi/` (la liste des fichiers lus est elle-même confrontée au répertoire) est soit une ligne de la table, soit une exemption déclarée
   avec sa raison : un énuméré nouveau est refusé tant que personne ne l'a classé, au lieu de rester silencieusement non
   gardé (le Javadoc de CLI-3 se contentait de l'écrire) ;
3. le localisateur est prouvé sur un document synthétique — valeur retirée, schéma ou propriété inconnus, énuméré absent.

La lecture est textuelle : aucun analyseur YAML n'est ajouté, et la proposition — ces deux listes de noms sont égales —
porte sur le texte du contrat (voir plus haut le critère de choix).

Sur l'arbre de ce jour la table compte 24 lignes (dont 1 sur une constante `Set<String>`, `TechnicalContextOptions.ALLOWED_SOURCES`, faute
d'énuméré Java) et 3 exemptions. Elle a refusé l'arbre d'origine sur **deux** défauts, pas un : `entityType` (six valeurs
absentes) et `TraversalRequest.direction` de m23, qui publiait `OUTBOUND`/`INBOUND` là où le code, ses tests et le CLI
n'acceptent que `OUTGOING`/`INCOMING` — une requête écrite d'après le contrat était refusée.

### Alternatives écartées

- **Corriger `entityType` seul.** C'est remettre les deux copies d'accord une fois de plus ; la suivante dériverait
  pareil, et m23 en était la preuve.
- **Générer le YAML depuis les énuméré Java.** Le contrat est une pièce rédigée à la main (bornes, descriptions) ; un
  générateur en déplacerait la maintenance sans supprimer la copie.
- **Un analyseur YAML dans le module de tests.** Une dépendance de plus pour lire trois formes de ligne ; le localisateur
  refuse d'ailleurs ce qu'il ne comprend pas plutôt que de deviner.

### Ce que la garde ne couvre pas

- **Les trois exemptions** : `ScopeKind` (m24 et m25, dérivé des records scellés de `PolicyScope`) et `Error.code`
  (littéraux de chaîne de `ApiFailure`). Leur existence est vérifiée, pas leurs valeurs.
- **Les énumérations écrites autrement** : `const`, `oneOf`, prose, ou une propriété typée sur un énuméré sans liste `enum:`. Un `enum:` en style bloc est compté, donc classé, mais une ligne de table sur lui échoue à résoudre tant que le localisateur ne lit que le style flux — aucun n'existe aujourd'hui.
- **Le sens Java → OpenAPI d'un énuméré que le code n'émet pas encore** : la garde compare ce que déclare l'énuméré, pas
  ce que les services produisent.

**Preuve.** Cassée pour de vrai : `TASK` retiré de `entityType` (l'arbre corrigé) fait tomber la règle en nommant la
valeur ; un `enum:` inédit ajouté à `morpheus-v1-query-m24.yaml` fait tomber la règle de classement (« writes 3 enum
list(s) but … classify 2 ») ; l'arbre d'origine tombait sur `entityType` et `direction`.

## Amendement du 29 septembre 2026 (API-4) — le budget de query string est imposé par découverte, plus par deux chemins nommés

`HttpQueryBudget` s'annonce « partagé par tous les parseurs de query string de MORPHEUS », et `BoundaryResilienceContractTest`
le gardait en lisant **deux** fichiers en dur (`MorpheusHttpQuery`, `MorpheusRemoteProxyTargetResolver`) et le seul
littéral `rawQuery.split("&")`. Le module comptait pourtant cinq parseurs : les routes `saved-views`, `policy-overrides` et
`policy-activations`, qui enregistrent leurs propres contextes HTTP et donc ne passent pas par `MorpheusHttpServer.handle`,
faisaient chacune `raw.split("&")` puis `URLDecoder.decode`, sans jamais appeler le budget. Une même requête était refusée sur
`/api/v1/projects/…` et intégralement traitée sur `/api/v1/saved-views` : une garde plus étroite que la classe de défaut.

**Décision.** Les trois parseurs locaux **disparaissent** au profit de `MorpheusHttpQuery` (les routes gardent leurs contextes
propres ; seul ce qui parse change), et la garde **découvre** les parseurs sur toutes les sources main de `morpheus-api`,
commentaires retirés : (1) aucun `.split("&")` ; (2) toute source qui lit `getRawQuery()` autrement que par un test de nullité ou de
blanc — un refus qui ne parse rien — appelle `MorpheusHttpQuery.parse(` ou `HttpQueryBudget.requireBoundedQuery(` ; (3) toute source qui appelle
`requireBoundedQuery(` applique aussi les bornes de nombre, de nom et de valeur ; (4) la découverte trouve au moins un lecteur.
Les deux chemins en dur et l'affirmation « both parsers » disparaissent. Les règles sont prouvées sur fixtures dans les deux sens.

Sur l'arbre de ce jour la garde voit six sources qui lisent ou budgètent une query : deux parseurs (`MorpheusHttpQuery`, le
résolveur de cible du proxy remote) et quatre qui délèguent (`MorpheusHttpServer` et les trois routes converties). Sur l'arbre d'origine elle refuse les trois routes,
sur deux règles chacune.

**Différences de comportement, décidées.** `MorpheusHttpQuery` accepte un segment vide (`?a=1&&b=2`, `?a=1&`) que les parseurs locaux refusaient :
c'est ce que font déjà toutes les autres routes, et un segment vide ne porte aucune clé. Un nom vide (`?=x`) est refusé par « query parameter name must not
be blank ». Le message d'un doublon devient `duplicate query parameter: <clé>` (et non plus `invalid or duplicate query parameter`), et `policy-overrides`
dit `query parameter is required: <clé>` comme les quatre autres routes (et non `missing query parameter`).

### Alternatives écartées

- **Corriger les trois parseurs sur place.** Trois copies au lieu d'une : le constat serait déplacé, pas fermé.
- **Une règle ArchUnit.** Le défaut est une chaîne (`"&"`) et l'absence d'un appel sur une valeur ; aucune règle de bytecode ne voit
  l'un ni l'autre sans faux négatifs (ADR-0103, critère de choix).
- **Le second parseur du résolveur remote** (`parseQuery`/`addParameter`) est conservé : il lève une `ResolutionException` avec un code d'enveloppe
  remote, pas une `ApiFailure`. C'est une copie **nécessaire**, désormais gardée par les règles 2 et 3.

### Dettes assumées

- **Le résolveur remote garde sa propre copie** de `parseQuery`/`addParameter`/`decode`. Elle est réductible en paramétrant `MorpheusHttpQuery` par une `Function<String, RuntimeException>` comme le fait déjà `HttpQueryBudget` ; non fait ici pour ne pas mêler une refonte du proxy remote au correctif. Le risque est une dérive des deux copies (règle du segment vide, par exemple), tenue aujourd'hui par les règles 2 et 3 et par `MorpheusRemoteProxyTargetResolverTest`.
- **Ordre de `rejectUnknown`** : `MorpheusHttpQuery` garde une `Map.copyOf`, donc avec plusieurs paramètres inconnus la clé nommée dans l'erreur n'est pas déterministe. Préexistant (les parseurs supprimés faisaient de même), hors périmètre.

### Ce que la garde ne couvre pas

Une query lue par `getQuery()` (déjà décodée) ; un parseur atteint par référence de méthode ; un `split` à séparateur non littéral ; la règle 1 voit aussi `splitAsStream`, `StringTokenizer(` et `Pattern.compile("…&…")`, mais pas un séparateur construit ; un
budget appelé sur une autre chaîne que celle qui est parsée (la règle est par source, pas par appel) ; du code qui suit un `//`
à l'intérieur d'un littéral sur la même ligne. Le risque n'est **pas** démontré comme un déni de service : le travail reste borné par la ligne de requête que
`jdk.httpserver` accepte, ce que cet amendement n'a pas mesuré. Le constat porte sur l'asymétrie entre routes et sur une garde qui affirmait plus qu'elle ne vérifiait.

**Preuve.** Cassée pour de vrai : l'ancien code de production remis fait tomber la règle sur les trois routes ; un `raw.split("&")` réintroduit dans
`MorpheusPolicyManagementHttpRoutes` la fait tomber sur ce fichier. Côté HTTP, `ExtensionRoutesRequestBoundaryParityTest` refuse, sur les trois routes, une query de plus de 16 paramètres
et une query de plus de 16 Kio — rouge avant le correctif.

## Amendement du 30 septembre 2026 (PRV-7) — `morpheus-provider-reference` entre dans l'ensemble importé

La décision 1, condition 1, écrit que `morpheus-provider-reference` et `morpheus-provider-testkit` ne sont pas sur le
classpath de `morpheus-architecture-tests`. C'était vrai à sa date ; depuis cet amendement, **seul
`morpheus-provider-testkit` n'y est pas**. Le plugin de référence est devenu dépendance de test pour que la règle de
racine de projet cesse d'être vacante sur lui (ADR-0028, amendement PRV-7, qui porte la décision, la mesure de ce que
l'ajout a déclenché et le risque latent de classloader qu'il introduit).

Deux conséquences pour qui applique cet ADR :

- la condition 1 reste une vérification à faire, pas une liste à recopier : relire le `pom.xml` du module ;
- une dépendance que seul l'import de classpath d'ArchUnit lit n'a pas d'usage de bytecode, et
  `dependency:analyze` la déclare inutilisée. Elle se déclare utilisée (`usedDependencies`) avec un commentaire qui
  nomme le test qui tombe si elle disparaît ; sans ce test, la déclaration affirmerait un usage que rien ne vérifie.

Les exécutions datées de cet ADR (dont E5, `ProbeHttpRoutes` dans `morpheus-provider-testkit`) ne sont pas réécrites :
le testkit est toujours hors de l'ensemble importé.

## Amendement du 13 octobre 2026 — l'interdit de famille sur le parseur de chemin tient le parseur, pas le chemin

`noRouterParsesThePathItself` interdit à tout `*HttpRoutes` de dépendre de `MorpheusHttpPathParser`. Son motif disait
qu'un routeur « reçoit des segments que le serveur a déjà lus ». C'était faux de quatre routeurs sur dix-sept : ceux qui
enregistrent leur propre contexte ne reçoivent rien du serveur. Ils satisfaisaient l'interdit en gardant chacun une
copie privée du découpage — deux d'entre eux avec un second décodage — exactement comme, avant DT-17, ils satisfaisaient
l'interdit sur le writer en gardant une copie de ses huit lignes. La règle nommait la bonne intention et enforçait son
contraire, une seconde fois.

Depuis le 12 octobre 2026 ces quatre routeurs demandent leurs segments à `MorpheusHttpRequestDecoder`, qu'ils doivent
déjà tenir, et le parseur n'a plus qu'une instance. L'interdit de famille est inchangé et reste vrai des dix-sept.
Mais il ne tenait plus que sur un nom : un routeur porté par le serveur tient le même décodeur et pouvait lui demander
le chemin, ce qui est la seconde lecture que l'interdit veut empêcher, sous un autre collaborateur.

- Le motif et la Javadoc de `noRouterParsesThePathItself` disent maintenant les deux façons d'obtenir des segments.
- `HttpRoutesTransportBoundaryArchitectureTest#onlyARouterThatRegistersItsOwnContextAsksTheDecoderForThePath` est une
  règle **de groupe** : seuls les routeurs de `ROUTERS_REGISTERING_THEIR_OWN_CONTEXT` appellent
  `MorpheusHttpRequestDecoder.pathSegments*`, et ceux-là doivent le faire. Cassée pour preuve le 13 octobre 2026 :
  `requestDecoder.pathSegments(exchange)` écrit dans `MorpheusProjectSyncHttpRoutes` fait échouer cette méthode, et
  elle seule — l'interdit de famille passe, ce qui est le trou qu'elle ferme.
- `HttpPathReadingArchitectureTest` tient le reste par le texte, parce que rien sur le bytecode ne dit ce qu'une classe
  fait d'une chaîne : les lecteurs du chemin brut sont une liste fermée, nommée, et aucun ne le compare comme du texte.

### Ce qu'il faut en retenir

Un interdit sur un collaborateur ne dit rien du besoin que ce collaborateur servait. Quand le besoin est réel pour une
partie de la famille, il faut lui donner une voie nommée et interdire cette voie au reste — sinon la famille entière se
conforme en recopiant.
