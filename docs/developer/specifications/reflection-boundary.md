# Réflexion, chargement de classes et injection (`reflection-boundary`)

Spec de référence : [`openspec/specs/reflection-boundary/spec.md`](../../../openspec/specs/reflection-boundary/spec.md)
· Relevé du 2026-11-04 sur `2913fc30`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

La réflexion, le chargement de services et de classes ne sont employés que par des classes nommées pour cela, chacune
avec sa raison ; aucun framework d'injection ne câble le produit ; la page de règles du dépôt dit exactement ce que le
build interdit.

- **Acteurs** : auteur d'une classe qui a besoin de réflexion, de `ServiceLoader` ou d'un `ClassLoader` ; relecteur.
- **Inclus** : toutes les classes sous `com.morpheus..`. Le produit est partagé entre deux tests : hors de
  `com.morpheus.application`, `ReflectionAndClassLoadingBoundaryArchitectureTest` ; dans l'application,
  `ApplicationTechnologyBoundaryArchitectureTest` (ARCH-0150), que le premier vérifie qu'il conserve.
- **Exclus** : l'activation d'un plugin et son pin SHA-256 ([`../PROVIDER_SDK.md`](../PROVIDER_SDK.md)) ; les accesseurs
  de `java.lang.Class` (`getName`, `getSimpleName`, `isRecord`, `getClassLoader`), qui ne sont pas de la réflexion ici.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Reflection SHALL be used only by classes named for it | `java.lang.reflect..` seulement par une classe de la liste, avec sa raison ; une classe listée qui n'en dépend plus échoue | `[EXIGENCE]` |
| R2 | Service and class loading SHALL be used only by classes named for it | `ServiceLoader`, `ClassLoader`, `Class.forName` seulement par une classe de la seconde liste, avec son ADR | `[EXIGENCE]` |
| R3 | The product SHALL depend on no injection framework | aucun framework d'injection ni annotation d'injection | `[EXIGENCE]` |
| R4 | The repository rule SHALL forbid what the build forbids | la page de règles énonce les interdits comme les tests les imposent et renvoie au test qui tient les listes | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` Deux familles, vues sur le bytecode importé de `com.morpheus` :

| Famille | Types | Appels | Liste (hors application) |
|---|---|---|---|
| réflexion | `java.lang.reflect.*`, `java.lang.invoke.*` | — | `REFLECTION` : classe -> raison (trois classes du runtime SQLite : proxys de `java.sql.Connection` et lecture de leur gestionnaire) |
| chargement de services et de classes | `ServiceLoader` (et ses types imbriqués), `ClassLoader`, `SecureClassLoader`, `URLClassLoader` | `Class.forName` | `LOADING` : classe -> ADR (deux classes du SDK de provider, ADR SEC-0173) |

- **Hors application** : `reflectionIsReachedOnlyByTheClassesNamedForIt` et
  `serviceAndClassLoadingAreReachedOnlyByTheClassesNamedForThem` refusent toute classe non nommée ;
  `everyNamedClassStillReachesItsFamily` exige l'égalité exacte entre la liste et les classes qui atteignent la
  famille, donc une classe listée qui n'y touche plus échoue. Les classes imbriquées ou anonymes sont rapportées à leur
  classe de premier niveau.
- **Dans l'application** : `ApplicationTechnologyBoundaryArchitectureTest` confine la famille « reflection and class
  loading » aux classes de `REFLECTION_AND_LOADING` (dette ARCH-0150) ;
  `theApplicationKeepsItsOwnConfinementOfReflectionAndLoading` lit le texte de ce test pour exiger qu'il garde cette
  famille.
- **Jumeau textuel** : une lambda dont le seul lien avec `java.lang.reflect` est son type cible
  (`(InvocationHandler) (p, m, a) -> …`) laisse le type dans un descripteur `invokedynamic`, où ArchUnit ne le lit pas.
  `noSourceOutsideTheApplicationNamesReflectionOrLoadingUnlessItsClassIsNamed` (et son équivalent dans l'application)
  cherche `java.lang.reflect`, `java.lang.invoke`, `ServiceLoader`, `ClassLoader`, `Class.forName` dans le texte
  des sources, commentaires retirés, de tous les modules.
- **Injection** : `noProductClassDependsOnAnInjectionFramework` interdit à toute classe de `com.morpheus..` une
  dépendance vers Spring, Quarkus, Micronaut, Guice, `jakarta.inject`, `javax.inject`, `jakarta.enterprise`,
  `javax.enterprise` ; la règle n'a aucune exception.

`[EXISTANT VÉRIFIÉ]` Documentation (R4), relue à la main le 2026-11-04 : la section « Pas de framework, pas de magie »
de `.claude/rules/architecture.md` interdit l'injection sans exception, dit que réflexion et chargement
« n'existent que dans les classes nommées pour eux, chacune avec sa raison et, pour un chargement, l'ADR qui le décide »,
et renvoie à `ReflectionAndClassLoadingBoundaryArchitectureTest` et `ApplicationTechnologyBoundaryArchitectureTest`
pour les listes. `.claude/rules/code-review.md` répète la même nuance.

### Comportement vérifié absent de la spec

- `[EXISTANT VÉRIFIÉ]` Le partage application / hors application : la spec parle d'« une liste » alors que le code en
  tient deux régimes (listes `REFLECTION` et `LOADING` ici, `REFLECTION_AND_LOADING` dans l'application).
- `[EXISTANT VÉRIFIÉ]` `ReasoningAdapterRegistry` (application) emploie `ServiceLoader` et `CanonicalJsonSerializer`
  emploie `java.lang.reflect` ; ARCH-0150 les range sous « réflexion » dans son tableau de décision.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Activité | flowchart (activité, adaptation UML) | Quel test juge quelle classe ? | Gates et preuves | R1, R2, R3 | [ci-dessous](#quel-test-juge-quelle-classe-) |
| Activité | flowchart (activité, adaptation UML) | Quelle moitié voit quel usage ? | Gates et preuves | R1, R2 | [ci-dessous](#quelle-moitié-voit-quel-usage-) |
| Composants | flowchart (composants, adaptation UML) | Quelles classes du produit emploient la réflexion ou le chargement, et pour quoi ? | Persistance, Providers et plugins, Socle applicatif, Requêtes et analyse | R1, R2 | [ci-dessous](#quelles-classes-du-produit-emploient-la-réflexion-ou-le-chargement-et-pour-quoi-) |

Non applicables : séquence (l'activation d'un plugin relève des capacités de plugins, la règle se juge au build) ; classes (aucun type du
domaine ni port ne porte la règle) ; états (aucun cycle de vie jugé ici) ; persistance (aucune table) ; paquets (la règle
nomme des classes ; leurs paquets figurent dans les composants) ; cas d'utilisation, déploiement et contexte (aucun acteur
ni système externe).

### Quel test juge quelle classe ?

Type : flowchart (activité, adaptation UML).
Existant vérifié. Organigramme (pas UML) : le produit est partagé selon que la classe réside ou non sous
`com.morpheus.application`. Exigences : R1, R2, R3.

```mermaid
flowchart TD
    cls["Classe de production sous com.morpheus"]
    inj["noProductClassDependsOnAnInjectionFramework<br/>(toutes les classes)"]
    app{"Dans com.morpheus.application ?"}
    appt["ApplicationTechnologyBoundaryArchitectureTest<br/>famille reflection and class loading<br/>liste REFLECTION_AND_LOADING"]
    out["ReflectionAndClassLoadingBoundaryArchitectureTest<br/>listes REFLECTION et LOADING"]
    cls --> inj
    cls --> app
    app -- oui --> appt
    app -- non --> out
```

### Quelle moitié voit quel usage ?

Type : flowchart (activité, adaptation UML).
Existant vérifié. Organigramme de décision. Exigences : R1, R2.

```mermaid
flowchart LR
    use["Usage d'un type de réflexion<br/>ou de chargement"]
    kind{"Comment le type apparaît-il<br/>dans la classe compilée ?"}
    dep["Dépendance compilée<br/>(import, nom qualifié, appel)"]
    lam["Type seulement dans le descripteur<br/>invokedynamic d'une lambda"]
    bc["Règle ArchUnit sur le bytecode"]
    tx["Scan du texte des sources"]
    use --> kind
    kind --> dep
    kind --> lam
    dep --> bc
    dep --> tx
    lam --> tx
```

### Quelles classes du produit emploient la réflexion ou le chargement, et pour quoi ?

Type : flowchart (composants, adaptation UML) · Existant vérifié · Exigences R1, R2.

```mermaid
flowchart LR
    subgraph sqlite["Persistance"]
        scope["SqliteConnectionScope"]
        lease["SqliteDatabaseLease"]
        metrics["SqliteContentionMetrics"]
    end
    subgraph host["Providers et plugins"]
        activator["ProviderPluginActivator"]
        activation["ProviderPluginActivation"]
    end
    subgraph app["Application"]
        json["query.compact.CanonicalJsonSerializer"]
        registry["reasoning.ReasoningAdapterRegistry"]
    end
    reflect["réflexion<br/>java.lang.reflect, java.lang.invoke"]
    loading["chargement<br/>ServiceLoader, ClassLoader, Class.forName"]
    others["Toute autre classe du produit"]
    scope -->|"mandataire de connexion partagée"| reflect
    lease -->|"mandataire qui libère le bail"| reflect
    metrics -->|"lit le gestionnaire des deux mandataires"| reflect
    activator -->|"ouvre le chargeur du plugin vérifié"| loading
    activation -->|"garde le chargeur jusqu'à la fermeture"| loading
    json -->|"lit les composantes d'un record"| reflect
    registry -->|"trouve les adaptateurs de raisonnement"| loading
    others -. "refusé" .-> reflect
    others -. "refusé" .-> loading
```

Les trois classes de la persistance vivent dans `com.morpheus.store.sqlite.runtime`, les deux de l'hôte de plugins dans
`com.morpheus.sdk.provider.host`. Les raisons de ces cinq classes sont celles des tables `REFLECTION` et
`LOADING`. Les deux classes de l'application sont tenues par `ApplicationTechnologyBoundaryArchitectureTest.REFLECTION_AND_LOADING`, qui réunit les deux
usages en une famille et n'écrit pas de raison dans le test (voir Écarts). Aucune de ces classes ne câble le produit.

## Écarts et questions ouvertes

- **« Chaque entrée cite sa décision » n'est pas imposé (R2, scénario 2).** `LOADING` associe à chaque classe une chaîne
  qui commence par `SEC-0173:`, mais aucun test ne lit ces chaînes : les règles n'utilisent que les clés
  (`names.containsKey`). Preuve manquante. L'identifiant de l'ADR s'écrit `SEC-0173` dans le code, `ADR-0173`
  dans la spec et les règles : même décision, deux écritures.
- **Raison absente côté application (R1, R2).** Les classes de `REFLECTION_AND_LOADING` forment un `Set<String>` sans raison
  ni ADR par entrée. L'ADR qui les décide, ARCH-0150, est déclaré pour la liste entière
  (`ProductionClassListsArchitectureTest.KINDS`), pas par classe. La spec attend « la raison » (R1) et « l'ADR » (R2)
  pour chaque classe listée. `ReasoningAdapterRegistry`, qui emploie `ServiceLoader`, est rangée dans la liste de
  réflexion de l'ADR.
- **Cas « une lambda sans import » (R1, scénario 2).** Sa tenue est portée par le scan textuel, qui voit la chaîne
  `java.lang.reflect` y compris dans un `import` ; aucun test ne rejoue le cas avec une lambda synthétique. Preuve par
  rejeu manquante. Tout nom d'un type de `java.lang.reflect` ou `java.lang.invoke` s'écrit par un import ou un nom qualifié
  qui contient la chaîne cherchée : le cas est couvert par construction, non par un test dédié.
- **Scénarios « A new … fails the build » (R1, R2, R3).** Les règles sont exécutées sur le bytecode réel ; aucun test ne
  plante une classe fautive pour constater l'échec nommant la classe. Preuve par rejeu manquante.
- **Page de règles (R4).** Aucun test ne vérifie l'absence de la phrase absolue ni la présence du nom du test. Relu à la
  main. Preuve automatique manquante.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | A new reflective class fails the build | « Quel test juge quelle classe ? » | archive `2026-10-29-name-every-use-of-reflection` | [`ReflectionAndClassLoadingBoundaryArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ReflectionAndClassLoadingBoundaryArchitectureTest.java)`#reflectionIsReachedOnlyByTheClassesNamedForIt` (ArchUnit) ; côté application [`ApplicationTechnologyBoundaryArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/ApplicationTechnologyBoundaryArchitectureTest.java)`#aConfinedFamilyIsReachedOnlyByTheClassesNamedForIt` |
| R1 | A use spelled without an import is seen | « Quelle moitié voit quel usage ? » | idem | `ReflectionAndClassLoadingBoundaryArchitectureTest#noSourceOutsideTheApplicationNamesReflectionOrLoadingUnlessItsClassIsNamed` (texte) et `ApplicationTechnologyBoundaryArchitectureTest#noApplicationSourceNamesReflectionOrLoadingUnlessItsClassIsNamed` ; rejeu : preuve manquante |
| R1 | A listed class stops using reflection | composants | idem | `ReflectionAndClassLoadingBoundaryArchitectureTest#everyNamedClassStillReachesItsFamily` (ArchUnit, égalité exacte) ; côté application `ApplicationTechnologyBoundaryArchitectureTest#everyNamedClassStillReachesItsFamily` |
| R2 | A new service lookup fails the build | « Quel test juge quelle classe ? » | idem | `ReflectionAndClassLoadingBoundaryArchitectureTest#serviceAndClassLoadingAreReachedOnlyByTheClassesNamedForThem` (ArchUnit) |
| R2 | Each entry cites its decision | composants | idem | Preuve manquante : les valeurs de `LOADING` ne sont lues par aucun test |
| R3 | An injection annotation fails the build | — | idem | `ReflectionAndClassLoadingBoundaryArchitectureTest#noProductClassDependsOnAnInjectionFramework` (ArchUnit) |
| R4 | The absolute sentence is gone | — | idem | revue seule : `.claude/rules/architecture.md`, section « Pas de framework, pas de magie » ; preuve automatique manquante. `#theApplicationKeepsItsOwnConfinementOfReflectionAndLoading` tient seulement que le test de l'application garde sa famille |

## Sources

- ADR : [SEC-0173](../../architecture/adr/SEC-0173-plugin-provider-code-de-confiance-launcher-porte-le-sdk.md) (chargement du plugin),
  [ARCH-0150](../../architecture/adr/ARCH-0150-ce-que-le-coeur-applicatif-peut-toucher.md) (réflexion dans l'application),
  [ARCH-0162](../../architecture/adr/ARCH-0162-racines-de-composition-nommees-paquets-sans-cycle-hors-une-paire-bornee-et-decisions-dans-le-domaine.md)
  (proxy de connexion SQLite, câblage explicite).
- Règles du dépôt : `.claude/rules/architecture.md` (section « Pas de framework, pas de magie »), `.claude/rules/code-review.md`.
- Pages liées : [`application-technology-boundary.md`](application-technology-boundary.md),
  [`provider-sdk-dependency-boundary.md`](provider-sdk-dependency-boundary.md).
