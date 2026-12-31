---
paths:
  - "morpheus-architecture-tests/**"
  - "config/enforcement-ceiling-ratchets.properties"
  - "config/debt-counter-ratchets.properties"
---

# Règles — Écrire un test d'architecture

La procédure (choisir, migrer, prouver) est la skill `enforcement-choice` ; cette page dit ce qui est exigé.

## Anatomie d'une règle de couche (exemple réel)

`LayerDependencyTest.java` encode chaque interdit comme une règle ArchUnit `noClasses()`,
avec un `because(...)` qui explique le *pourquoi* — c'est ce message qui apparaît dans le
rapport de test en cas de violation :

```java
@Test
void applicationMustNotDependOnAdapters() {
    noClasses()
            .that().resideInAPackage("com.morpheus.application..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "com.morpheus.provider..", "com.morpheus.store..", "com.morpheus.cli..",
                    "com.morpheus.mcp..", "com.morpheus.api..", "com.morpheus.integration..",
                    "com.morpheus.transport..", "com.minos..", "com.nexus..", "com.jarvis..")
            .because("application services define use cases and ports without depending on adapters")
            .check(classes);
}
```

**Ajouter une nouvelle frontière de module** = ajouter un test de cette forme dans
`LayerDependencyTest.java` (règles transverses) ou dans un `*ArchitectureTest` dédié au
milestone (règles de sous-plateforme, ex. `m24/QueryPlatformArchitectureTest`). Ne jamais
se contenter d'une convention non testée — si ArchUnit ne la vérifie pas, elle n'existe pas.

## Règle ArchUnit ou assertion textuelle

Beaucoup d'interdits de dépendance sont aujourd'hui écrits `assertFalse(<source lue>.contains("X"))`.
**Ce n'est pas une forme dégradée à migrer par réflexe** : les deux mécanismes n'enforcent pas la
même proposition, et aucun ne domine l'autre.

| | `assertFalse(src.contains("X"))` | règle ArchUnit |
|---|---|---|
| Interdit | la **mention** de `X` | la **dépendance** compilée |
| Dépendance indirecte, ou non épelée | ratée | **vue** |
| Référence à une constante de compilation | **vue** | ratée — `javac` l'inline |
| Portée | tout `src/main/java` | classpath de `morpheus-architecture-tests` |

Avant de choisir, **écrire l'intention en une phrase**. « Aucune dépendance » → ArchUnit.
« Ce nom ne doit pas apparaître ici » → texte. Dans le doute, **garder les deux**.
La phrase se recopie dans la description de la pull request, section « Intention de chaque assertion textuelle » de
`.github/pull_request_template.md`, avec le mécanisme retenu et, pour une règle sur le bytecode, la violation plantée :
la revue la lit là. `PullRequestTemplateCoherenceTest` tient le gabarit, jamais la description.

Restent textuels par nature, ne pas les migrer :

- les interdits de chaîne scannés sur tout le dépôt (`activateDefaultTyping(`,
  `request.header("Authorization"`, `token + "|"`) — ArchUnit ne voit pas les fichiers hors classpath ;
- les expressions de **câblage explicite** — aucune règle sur le bytecode ne dit quel argument un
  constructeur a reçu ;
- tout ce qui vise un `.yml`, `.ps1`, `.md`, `.iss`, `.sh`, `.xml`, `.tsv` : le texte y est la seule prise.

Trois obligations avant d'accepter une règle migrée :

1. **Vérifier que la classe visée est dans l'ensemble importé.** `morpheus-provider-testkit` n'y est
   pas (`morpheus-provider-reference` y est, ADR-0028) — relire
   le `pom.xml` de `morpheus-architecture-tests` plutôt que cette ligne. Le garde-fou `archRule.failOnEmptyShould` est actif et
   fait échouer une règle qui ne retient aucune classe — **ne pas le désactiver**. `AnEmptyArchitectureRuleFailsTest`
   le prouve en évaluant une règle vide, et refuse `allowEmptyShould` dans le code des tests du module ainsi que tout
   réglage de `failOnEmptyShould` autre que `true` dans un `archunit.properties`, un POM, `.mvn/`, `scripts/` ou un
   workflow. Une règle légitimement vide se réécrit ou se supprime : le scan n'a pas de liste d'exemptions.
2. **Vérifier qu'un littéral n'est pas un préfixe de famille.** `contains("MorpheusRemote")` interdit
   toute une famille de types, pas un seul.
3. **Casser la règle pour prouver qu'elle tient** : introduire la violation, constater l'échec,
   revenir en arrière. Une règle vide passe aussi.

Découper par **intention**, jamais par classe de test : regrouper fait descendre le compte de
méthodes `@Test`, et `architectureTestsMinimum` ne se baisse pas (`rules/testing.md`).

## Un interdit d'appel refuse aussi la référence

`callMethod`, `callConstructor` et `callCodeUnit` n'examinent que les appels : une méthode interdite transmise en
référence (`Type::methode`, `Type::new`) passe. Un interdit s'écrit `should().accessTargetWhere(...)` avec un prédicat
d'`AccessRules`, et une liste de classes qui le complète se vérifie par `getAccessesFromSelf` avec le même prédicat. Une
condition écrite à la main lit les appels **et** les références (`AccessRules.codeUnitAccessesFrom`). Une obligation
d'appeler (`classes().should().callMethod`) reste sur les appels. `CallBansSeeReferencesTest` le tient sur le texte des
sources de la suite : énoncés `noClasses` et leurs pareils, argument de `never` ou de `not`, restrictions `onlyCall…That`
et lectures écrites à la main. Il ne voit pas une condition construite dans une variable, ou rendue par une méthode, puis
passée à la règle : la revue la lit. `AccessRulesTest` tient que les prédicats voient appels et références.

> `noBanOfTheSuiteIsWrittenWithAConditionThatSeesCallsOnly`, `everyHandWrittenReadOfTheCallsReadsTheReferencesOrIsNamed`,
> `aMethodIsSeenCalledAndReferenced`

## Un interdit textuel de type écrit son intention

Un interdit textuel de type (`assertFalse(source.contains("UnType"))`) porte son intention **en message** :
`assertFalse(source.contains("UnType"), "<la mention, ou la dépendance qu'elle représente>")`. Son échec se lit alors
comme une phrase au lieu de `expected: <false> but was: <true>`. Les interdits sans message forment la **famille non
expliquée**, définie par l'expression que tient `EnforcementMechanismAccountingTest` (pas par une commande recopiée
ici) : son compte doit **égaler** `UNEXPLAINED_TYPE_BAN_CEILING`. Un membre ajouté fait échouer le build ; un membre
retiré aussi, tant que le plafond n'est pas baissé dans le même changement. Aucune raison connue ne justifie de
relever le plafond. Ce plafond et celui de `AWAITING_A_RULE_CEILING` égalent chacun leur clé de
`config/enforcement-ceiling-ratchets.properties` : un relèvement touche ce fichier de gouvernance et se justifie dans la
PR, une baisse abaisse la clé dans le même changement.

Un interdit de type dont la cible ne déclare aucune constante inlinable s'écrit **en règle ArchUnit**, l'assertion
textuelle pouvant rester à côté ; les autres portent leur message. `TypeBansAwaitingABytecodeRuleTest` tient cette
convention : il compte les interdits textuels d'un nom de type, avec ou sans message et quel que soit le récepteur,
dont la cible est une source principale d'un module importé par la suite, ne déclare aucun champ `static final` non
privé de type `String` ou primitif, et n'est nommée par aucune classe qui évalue des règles sur le bytecode. Ce compte
doit **égaler** `AWAITING_A_RULE_CEILING`, qui ne fait que baisser : lire la constante, pas cette page. Une règle qui
remplace ou double un interdit textuel est livrée avec la trace de sa violation plantée (Javadoc de la méthode, tâches
ou PR) : le build ne lit pas cette trace, la revue la lit.

La part textuelle de l'enforcement n'est **pas** plafonnée, et ce refus est délibéré : un ratio se fait baisser en
supprimant un contrôle de documentation ou en ajoutant une règle qui ne voit rien de neuf, et la plupart des
assertions textuelles visent des fichiers où le texte est la seule prise. Ce que le module publie de sa propre
composition se lit dans `morpheus-architecture-tests/target/enforcement-composition-summary.txt`, dont la première
ligne nomme la méthode ; aucun document ne recopie ces comptes.

Une classe de test du module qui n'évalue aucune règle sur le bytecode, ne lit aucune source de production et ne
charge aucune classe de production porte `@CoherenceCheck` (tag JUnit `coherence`), et aucune autre ne le porte :
`CoherenceCheckMarkerTest` dérive la propriété de la source de chaque classe, en suivant les classes de la suite
qu'elle nomme, et refuse un désaccord dans les deux sens. Une telle classe **reste** dans le module et dans son paquet
de milestone : sortir les contrôles de cohérence du module ferait baisser `architectureTestsMinimum`.
`./mvnw test -pl morpheus-architecture-tests -Dgroups=coherence` les lance seules.
Un échec d'une classe marquée est une **désynchronisation documentaire**, tout autre échec une **violation
d'architecture** : `EnforcementVerdictListener` (écouteur de la plateforme JUnit, sources de test du module) les
sépare dans l'exécution Surefire unique, imprime deux lignes `[enforcement verdict]` avant l'échec de Maven et écrit
`morpheus-architecture-tests/target/enforcement-verdict.txt`. Lire ce fichier avant de corriger : on ne répare pas
une page de `docs/` en touchant au code, ni l'inverse.

Une règle se généralise **par groupe de capacité**, jamais par famille entière : le patron est celui des routeurs, décrit
dans `architecture-api.md`.

## Les listes de classes de production

Toute liste d'un test d'architecture qui nomme une classe de production, quel que soit son module, est un compteur de
dette ou une table de faits, déclarée dans `ProductionClassListsArchitectureTest` ; une liste qui serait un rôle est un
paquet. Un compteur de dette déclare l'ADR qui le dit, et cet ADR, accepté, le nomme par `TestClass.CHAMP` ; sa taille
égale sa clé de `config/debt-counter-ratchets.properties`, qui ne fait que baisser. Une liste qui ne promet pas de
rétrécir est une table de faits ; elle déclare l'ADR qui l'énonce s'il y en a un (`tableOfFactsUnder`), et cet ADR,
accepté, la nomme par `TestClass.CHAMP`. Un ADR accepté qui nomme une table de faits par `TestClass.CHAMP` est celui
qu'elle déclare, et le seul : ni une table déclarée sans lui, ni deux ADR pour une table. Quand l'ADR **énumère** la liste au
lieu de la nommer par sa seule référence, sa sorte le dit (`debtCounterEnumeratedBy`, `tableOfFactsEnumeratedBy`) et
l'ADR l'écrit entre `<!-- liste TestClass.CHAMP -->` et `<!-- fin de liste -->` : le build compare ces noms à la
constante, dans les deux sens, et nomme l'écart. Ajouter un nom à la constante sans l'ADR, ou l'inverse, casse le build.
Une énumération que personne n'a déclarée est refusée aussi : un paragraphe d'ADR accepté qui nomme une liste par
`TestClass.CHAMP` et écrit hors balises deux de ses noms, ou une balise ouverte pour une liste que `KINDS` ne déclare pas
énumérée par cet ADR.

> `everyListOfProductionClassesIsADebtCounterOrATableOfFacts`, `everyListIsNamedByTheAcceptedDecisionRecordItDeclares`, `everyTableOfFactsAnAcceptedRecordNamesDeclaresThatRecord`, `everyDebtCounterHoldsExactlyTheSizeItsRatchetAllows`, `everyListADecisionRecordEnumeratesEqualsItsEnumeration`, `everyEnumerationADecisionRecordWritesIsDelimitedAndDeclared`
