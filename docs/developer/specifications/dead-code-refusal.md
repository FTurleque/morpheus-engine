# Refus du code mort et des branches inatteignables (`dead-code-refusal`)

Spec de référence : [`openspec/specs/dead-code-refusal/spec.md`](../../../openspec/specs/dead-code-refusal/spec.md)
· Relevé du 2026-11-04 sur `2913fc30`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Le produit ne porte ni méthode publique que rien ne référence, ni, sur un chemin de sécurité, une branche qu'un
constructeur ou une garde rend inatteignable. Une branche que personne ne peut atteindre est une branche que personne ne
teste : elle est sûre tant qu'une garde tient, et à une garde relâchée de ne plus l'être. Le build refuse les deux.

- **Acteurs** : auteur d'un service applicatif ou d'une passerelle ; relecteur ; les passerelles MCP MINOS et NEXUS ; le
  scanneur d'inventaire de sources.
- **Inclus** : `SourceScanPolicy`, `LocalSourceInventoryScanner`, `MinosMcpCodeGateway`, `NexusMcpContextGateway`, trois
  portes d'architecture (`UnreachableSecurityBranchArchitectureTest`, `UnreferencedPublicMethodArchitectureTest`,
  `UnreferencedPublicTypeArchitectureTest`).
- **Exclus** : l'API publiée du SDK de plugins (son seul SPI, l'hôte de plugins étant jugé) ; le refus de lire à travers un lien dans la lecture de contenu
  (ADR `SEC-0157`).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | A source scan SHALL never follow symbolic links, and no parameter SHALL offer to | aucun réglage de parcours de liens dans `SourceScanPolicy` ; le scanneur refuse sans condition une racine, un répertoire ou un fichier symboliques | `[EXIGENCE]` |
| R2 | An MCP peer SHALL be launched from the verified copy of its JAR or not at all | les passerelles lancent la copie vérifiée et ne portent aucun chemin qui nomme le JAR d'origine | `[EXIGENCE]` |
| R3 | A public method of a product module SHALL be referenced or excused by name | toute méthode publique d'un module du produit est appelée par une classe de production, redéfinit un supertype, ou figure sur une liste avec sa raison ; un appel écrit dans un test ne compte pas ; le SPI du SDK est hors règle, l'hôte de plugins est jugé ; sinon le build échoue | `[EXIGENCE]` |
| R4 | A public type of a product module SHALL have a production caller or a written reason | tout type public de premier rang d'un module du produit est nommé par une autre source principale, déclaré par un fichier de service d'un module de production, ou listé avec sa raison ; les tests ne comptent pas ; l'outillage de vérification et le SPI du SDK sont hors règle, l'hôte de plugins est jugé | `[EXIGENCE]` |

## Comportement détaillé

### Pas de parcours de liens (R1)

`[EXISTANT VÉRIFIÉ]` `SourceScanPolicy` est un record de six composantes (noms de répertoires ignorés, profondeur,
répertoires, fichiers, octets par fichier, octets agrégés) : aucune ne concerne les liens symboliques. Sa Javadoc dit
qu'un paramètre qui ne pourrait être que faux serait une branche prête à être réactivée sans test.
[`UnreachableSecurityBranchArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/UnreachableSecurityBranchArchitectureTest.java)
lit toutes les sources du paquet `sync` de l'application : `followSymbolicLinks` est interdit ; `FOLLOW_LINKS` non précédé
de `NO` aussi ; `FileVisitOption` ne peut apparaître que sous la forme `EnumSet.noneOf(FileVisitOption.class)` (le type
n'a qu'une constante, tout autre ensemble suit les liens). Le scanneur doit contenir au moins trois appels à
`Files.isSymbolicLink(` (racine, répertoire, fichier).

### Pas de lancement hors de la copie vérifiée (R2)

`[EXISTANT VÉRIFIÉ]` Dans `MinosMcpCodeGateway.launch`, la copie est obtenue par
`settings.jarSha256().map(pin -> ExternalJarIntegrity.stageVerifiedCopy(jar, pin))`, puis `Path launchJar = staged.orElseThrow();`
fournit le seul chemin passé à `-cp`. Un JAR sans empreinte épinglée rend `settings.enabled()` faux avant toute
passerelle. Un échec d'intégrité supprime la copie et lève `MinosIntegrationException`. La passerelle NEXUS suit la même forme.

### Aucune méthode publique orpheline (R3)

`[EXISTANT VÉRIFIÉ]`
[`UnreferencedPublicMethodArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/UnreferencedPublicMethodArchitectureTest.java)
lit les seules sources `src/main/java` de tous les modules `morpheus-*`, blanchit chaînes, commentaires et blocs de texte,
puis compte les occurrences d'identifiant. Une méthode publique d'un module jugé est « nommée ailleurs » quand son nom
apparaît dans une source de production plus souvent qu'il n'est déclaré : un appel écrit dans un test ne la sauve pas, et
une fabrique de record que seuls les tests appellent est refusée (les tests passent par le constructeur canonique). Un
`@Override` et le `main` statique ne sont pas jugés. Les modules d'outillage et de plugins (`morpheus-provider-testkit`,
`morpheus-provider-reference`, les deux modules de qualification) et le seul SPI de `morpheus-provider-sdk`
(`com.morpheus.sdk.provider`) sont dispensés : une méthode du SPI que MORPHEUS n'appelle pas est une API offerte aux
plugins, et leurs sources comptent comme appelants. L'hôte de plugins (`com.morpheus.sdk.provider.host`) est jugé comme
n'importe quel module du produit ; une méthode hôte plantée sans appelant est refusée en la nommant, et
`ofTheSdkModuleOnlyThePluginHostIsJudged` tient la frontière. `PUBLIC_AND_NAMED_NOWHERE_ELSE` (table de faits
`fichier#méthode` vers raison, déclarée dans `ProductionClassListsArchitectureTest`) porte neuf entrées : des méthodes
qu'une porte ou un test d'observation lit, ou qu'un ADR accepté fixe sans qu'aucune surface les serve encore, chacune avec
sa raison. La porte refuse une entrée sans raison, et une entrée dont la méthode a désormais un appelant de production ou
n'existe plus. L'exécution compte plus de 300 méthodes examinées, sinon elle échoue.

### Aucun type public sans appelant de production (R4)

`[EXISTANT VÉRIFIÉ]`
[`UnreferencedPublicTypeArchitectureTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/UnreferencedPublicTypeArchitectureTest.java)
lit les sources de tous les modules `morpheus-*` et les fichiers `META-INF/services`, blanchit chaînes et commentaires,
puis compte l'identifiant d'un type public de premier rang dans les **autres** sources principales (`src/main/java`) :
un test ne vaut pas appelant. Un type est accepté quand une autre source principale le nomme, quand un fichier de
service d'un module jugé le déclare, ou quand `PUBLIC_AND_NAMED_NOWHERE_ELSE` (table de faits, qualifié vers raison)
le liste. Les six modules de `NOT_JUDGED` (testkit, plugin de référence, store mémoire, provider synthétique, tests
d'architecture, rapport de couverture), chacun avec sa raison, et le seul SPI de `morpheus-provider-sdk`
(`com.morpheus.sdk.provider`) ne sont pas jugés, mais leurs sources comptent comme appelants. L'hôte de plugins
(`com.morpheus.sdk.provider.host`) est jugé comme n'importe quel module du produit, et
`ofTheSdkModuleOnlyThePluginHostIsJudged` tient la frontière ; un fichier de service du module SDK n'excuse aucun type.
Une entrée sans raison, pour un type qui a un appelant ou qui n'existe plus, échoue ; l'exécution examine au
moins 400 types, sinon elle échoue. Une classe de niveau imbriqué ou privée au paquet n'est pas jugée.

La table ne porte qu'une entrée : `ExternalTraceabilityLinkFactory`, dont DATA-0142 point 4 fixe la règle
(un lien vers une référence externe n'est jamais créé sans résolution) et qu'aucun chemin livré n'appelle encore ; la
retirer ne laisserait aucune classe pour tenir ce point.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Que garantit chaque porte, et à quel niveau ? | Gates et preuves | R1, R2, R3, R4 | [ci-dessous](#que-garantit-chaque-porte-et-à-quel-niveau-) |
| Activité | flowchart (activité, adaptation UML) | Comment le lancement d'un pair MCP se décide-t-il ? | Intégrations MINOS et NEXUS, Socle applicatif | R2 | [ci-dessous](#comment-le-lancement-dun-pair-mcp-se-décide-t-il-) |
| Activité | flowchart (activité, adaptation UML) | Quand un nom public sans appelant fait-il échouer le build ? | Gates et preuves | R3, R4 | [ci-dessous](#quand-un-nom-public-sans-appelant-fait-il-échouer-le-build-) |

Non applicables : séquence (le seul comportement à l'exécution, le lancement d'un pair, est montré en activité ; ses échanges sont dans
[`mcp-peer-launch-command.md`](mcp-peer-launch-command.md)) ; classes (aucun type du domaine ni port ne porte la règle) ;
états (aucun cycle de vie) ; persistance (aucune table) ; paquets (la règle nomme des modules exclus, pas un ordre de
paquets) ; cas d'utilisation, déploiement et contexte (aucun acteur ni système externe).

### Que garantit chaque porte, et à quel niveau ?

Type : flowchart (composants, adaptation UML).
Existant vérifié. Il répond à R1, R2, R3 et R4 : deux portes textuelles ciblées sur la sécurité, une porte par nom sur toute la
surface publique des méthodes et une sur celle des types.

```mermaid
flowchart TD
    subgraph sec["UnreachableSecurityBranchArchitectureTest (textuel)"]
        A["sync/* : pas de followSymbolicLinks,<br/>pas de FOLLOW_LINKS, FileVisitOption seulement noneOf (R1)"]
        B["passerelles MINOS et NEXUS :<br/>Path launchJar = staged.orElseThrow();<br/>pas de staged.orElse( ni orElseGet( (R2)"]
    end
    subgraph pub["UnreferencedPublicMethodArchitectureTest (noms)"]
        C["méthode publique d'un module jugé :<br/>nom plus fréquent que ses déclarations<br/>dans les sources principales, ou @Override,<br/>ou entrée de liste avec raison (R3)"]
    end
    subgraph typ["UnreferencedPublicTypeArchitectureTest (noms, sources principales seules)"]
        T["type public de premier rang d'un module jugé :<br/>nommé par une autre source principale,<br/>ou fichier de service, ou entrée de table avec raison (R4)"]
    end
    A --> OK["build"]
    B --> OK
    C --> OK
    T --> OK
```

### Comment le lancement d'un pair MCP se décide-t-il ?

Type : flowchart (activité, adaptation UML).
Existant vérifié (R2). Il n'existe pas de branche vers le JAR d'origine.

```mermaid
flowchart TD
    S{"Pin SHA-256 configuré ?"} -->|"non"| D["integration non activée : settings.enabled() = false"]
    S -->|"oui"| V["stageVerifiedCopy(jar, pin)"]
    V -->|"intégrité refusée"| E["copie supprimée ; MinosIntegrationException"]
    V -->|"copie vérifiée"| L["staged.orElseThrow() : lancement de la copie"]
```

### Quand un nom public sans appelant fait-il échouer le build ?

Type : flowchart (activité, adaptation UML) · Existant vérifié · Exigences R3, R4.

```mermaid
flowchart TD
    start["Méthode ou type public<br/>sous src/main/java"]
    judged{"Module ou paquet jugé ?"}
    skip["Non jugé<br/>ses sources comptent comme appelants"]
    ref{"Nommé par le code d'une source principale,<br/>hors de sa propre déclaration ?"}
    excused{"Entrée de PUBLIC_AND_NAMED_NOWHERE_ELSE ?"}
    reason{"Raison non vide ?"}
    ko1["Échec : aucun appelant de production"]
    ko2["Échec : une excuse exige sa raison"]
    stale{"Une excuse le nomme-t-elle encore ?"}
    ko3["Échec : excuse périmée"]
    ok["Accepté"]
    start --> judged
    judged -- non --> skip
    judged -- oui --> ref
    ref -- non --> excused
    excused -- non --> ko1
    excused -- oui --> reason
    reason -- non --> ko2
    reason -- oui --> ok
    ref -- oui --> stale
    stale -- oui --> ko3
    stale -- non --> ok
```

Les deux portes suivent la même décision. Une mention dans un commentaire, une chaîne ou un test ne compte pas. Pour un
type, un appelant est une autre source principale, ou un fichier `META-INF/services` d'un module jugé. Du module du SDK,
seul le paquet `com.morpheus.sdk.provider.host` est jugé.

## Écarts et questions ouvertes

- **Preuve manquante : la passerelle NEXUS sous le test d'exécution non épinglée (R2).** La spec nomme
  `MinosUnpinnedExecutionTest#existingUnpinnedJarIsNeverExecutable` « and its NEXUS counterpart ». Seul le test MINOS existe
  (`morpheus-integration-minos`) ; il ne vérifie que `settings.enabled()` faux pour un JAR sans empreinte, pas un lancement. Aucun
  test de ce nom ni de cette forme n'existe dans `morpheus-integration-nexus`. Les tests voisins sont
  `NexusIntegrationRuntimeTest#aPinnedJarThatWasSubstitutedYieldsAnUnavailableObservationBeforeLaunch` et
  `NexusIntegrationSettingsTest#aPinnedJarThatStillMatchesPassesTheIntegrityCheckAndIsLaunched`.
- **Portée de la preuve textuelle (R1, R2).** La porte de R1 ne lit que le paquet `sync` de l'application ; elle ne couvre
  pas un autre scanneur éventuel. La porte de R2 cherche la forme `staged.orElse(` ; un chemin écrit avec un autre nom de
  variable ne serait pas vu. Le garde sur les trois `Files.isSymbolicLink(` est un compte de texte, pas un comportement :
  le comportement est tenu par les tests de scan (platform-dépendants, ils portent « WhenPlatformSupportsLinks »).
- **La règle est plus étroite que son énoncé (R3).** La spec dit que la méthode doit être « called by a class of the repository ».
  La porte compte les **noms** : une méthode morte qui partage son nom avec une méthode vivante (`status()`, `parse()`) n'est
  jamais vue, ce que la Javadoc du test déclare (« The known limit is what remains, and it is wide »). La forme bytecode,
  essayée d'abord, a été abandonnée parce que le module d'architecture ne voit pas les tests des autres modules.
- **Modules exclus.** La spec exclut le SPI du SDK publié aux auteurs de plugins. La porte des méthodes exclut quatre modules
  (`NOT_JUDGED` : le testkit, la référence de plugin, les tests d'architecture et le rapport de couverture), de l'outillage non
  nommé par la spec, et, du module du SDK, tout sauf le paquet de l'hôte de plugins (`isJudged`).
  La porte des types exclut les six modules de son propre `NOT_JUDGED` (les quatre mêmes, le store mémoire et le provider
  synthétique) et place la même frontière dans le module du SDK. Chaque porte prouve cette frontière par son test
  `ofTheSdkModuleOnlyThePluginHostIsJudged`.
- **« The sixteen methods ».** Le nombre de la spec est celui de l'audit. Le changement archivé relève après revue **dix-sept**
  méthodes (la porte corrigée a trouvé `MinosIntegrationRuntime.disabled()`) ; la spec garde seize.
- **Preuve manquante : « The misleading peer environment is gone ».** Aucun test ne fige l'absence de `processEnvironment` dans
  `MinosIntegrationSettings`. Une recherche des sources (2026-11-04) ne la trouve nulle part ; la porte R3 ne la verrait revenir
  que si elle n'était référencée nulle part.
- **La porte des types compte aussi des noms (R4).** Un type mort dont le nom est repris par un type vivant d'un autre
  paquet, ou cité dans le code d'une classe elle-même sans appelant, n'est pas vu ; une classe retirée peut en laisser
  d'autres sans appelant, que la porte nomme alors à l'exécution suivante (les dix classes du relevé du 2026-11-17 sont
  parties sans qu'aucune autre ne s'y ajoute).
- **Le dernier type listé (R4).** `ExternalTraceabilityLinkFactory` reste sur la table de faits tant qu'aucune
  surface ne crée de lien vers une référence externe ; supprimer la classe est une décision à prendre avec DATA-0142.
- `[DÉCISION]` Un mécanisme voisin existe pour la lecture de contenu à travers un lien : ADR `SEC-0157`
  ([registre](../../architecture/adr/SEC-0157-aucun-contenu-n-est-lu-a-travers-un-lien-ni-hors-de-l-espace-de-travail.md)).
- `[EXISTANT VÉRIFIÉ]` `SourceScanPolicySymlinkTest` a été supprimé avec le paramètre qu'il testait (tâche 3.1 du changement
  archivé) : le scénario « Links are still refused » est tenu par les tests de scan conservés, cités plus bas.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | The flag is gone | portes textuelles | archive `2026-10-30-remove-unreachable-and-unreferenced-code` | `UnreachableSecurityBranchArchitectureTest#aSourceScanCannotBeAskedToFollowSymbolicLinks` |
| R1 | Links are still refused | portes textuelles | idem | [`LocalSourceInventorySecurityTest`](../../../morpheus-application/src/test/java/com/morpheus/application/sync/LocalSourceInventorySecurityTest.java)`#safeDefaultDoesNotTraverseExternalSymbolicLinkWhenPlatformSupportsLinks`, `#rejectsSourceRootThatIsItselfASymbolicLinkWithoutTraversingItsTarget`, `#replacementBySymbolicLinkDuringScanProducesNoInventoryWhenLinksAreSupported` ; [`IntermediateSymlinkBoundaryTest`](../../../morpheus-application/src/test/java/com/morpheus/application/sync/IntermediateSymlinkBoundaryTest.java)`#scannerRejectsRootWhoseIntermediateComponentEscapesWorkspace` |
| R2 | The launch cannot name the unverified JAR | arbre de lancement | idem | `UnreachableSecurityBranchArchitectureTest#anMcpPeerIsLaunchedFromItsVerifiedCopyOrNotAtAll` |
| R2 | An unpinned JAR is still never executed | arbre de lancement | idem | [`MinosUnpinnedExecutionTest`](../../../morpheus-integration-minos/src/test/java/com/morpheus/integration/minos/MinosUnpinnedExecutionTest.java)`#existingUnpinnedJarIsNeverExecutable` ; homologue NEXUS : **preuve manquante** ; lancement d'une copie épinglée : [`MinosIntegrationSettingsTest`](../../../morpheus-integration-minos/src/test/java/com/morpheus/integration/minos/MinosIntegrationSettingsTest.java)`#aPinnedJarThatStillMatchesPassesTheIntegrityCheckAndIsLaunched` et [`NexusIntegrationSettingsTest`](../../../morpheus-integration-nexus/src/test/java/com/morpheus/integration/nexus/NexusIntegrationSettingsTest.java)`#aPinnedJarThatStillMatchesPassesTheIntegrityCheckAndIsLaunched` |
| R3 | The sixteen methods are gone | porte par noms | `count-only-production-sources-as-callers-of-a-public-method` | `UnreferencedPublicMethodArchitectureTest#everyPublicMethodOfAProductModuleHasAProductionCallerOrSaysWhy` |
| R3 | A public method called only by tests fails the build | porte par noms | idem | `UnreferencedPublicMethodArchitectureTest#aMethodCalledOnlyByATestIsReported` |
| R3 | A static factory of a record called only by tests fails the build | porte par noms | idem | `UnreferencedPublicMethodArchitectureTest#aRecordFactoryCalledOnlyByATestIsReported` |
| R3 | A new uncalled public method fails the build | porte par noms | idem | même test ; la forme du refus : `#aMethodNamedOnlyByItsOwnDeclarationIsReportedAndACallerClearsIt`, `#overloadsNothingCallsDoNotVouchForEachOther`, `#aMentionInACommentInDocumentationOrInAStringIsNotAReference` |
| R3 | The plugin SDK is not judged by MORPHEUS's own calls | porte par noms | `separate-the-provider-plugin-spi-from-the-plugin-host` (D5) | `UnreferencedPublicMethodArchitectureTest#ofTheSdkModuleOnlyThePluginHostIsJudged` ; `#aCallFromANonJudgedProductionModuleStillCounts` (un appel du SDK compte) |
| R3 | An uncalled public method of the plugin host fails the build | porte par noms | idem | même test ; violation plantée (`plantedUncalledMethod` dans `ProviderPluginDiscoveryResult`) refusée en nommant la méthode, retirée |
| R3 | An excuse without a reason, or for a method that is called, fails | porte par noms | `count-only-production-sources-as-callers-of-a-public-method` | `UnreferencedPublicMethodArchitectureTest#anExcuseWithoutAReasonOrForACalledMethodFails` |
| R3 | The misleading peer environment is gone | — | idem | **preuve manquante** dédiée |
| R4 | A type named only by its tests fails the build | porte par noms (types) | `give-every-public-type-of-the-product-a-production-caller` | `UnreferencedPublicTypeArchitectureTest#aTypeNamedOnlyByItsTestsIsReportedAndAProductionCallerClearsIt`, `#aTypeNamedOnlyByItsOwnFileIsReported`, `#aMentionInACommentInDocumentationOrInAStringIsNotAReference` |
| R4 | A type loaded through a service registration is not reported | porte par noms (types) | idem | `UnreferencedPublicTypeArchitectureTest#aTypeDeclaredByAServiceRegistrationIsNotReported`, `#aServiceRegistrationOfANonJudgedModuleDoesNotVouchForAJudgedType` |
| R4 | Verification tooling and the plugin SDK are not judged | porte par noms (types) | idem | `UnreferencedPublicTypeArchitectureTest#verificationToolingAndThePluginSdkAreNotJudgedButTheirSourcesStillCallJudgedTypes` |
| R4 | An excuse without a reason, or for a type that has a caller, fails | porte par noms (types) | idem | `UnreferencedPublicTypeArchitectureTest#anExcuseWithoutAReasonOrForATypeThatHasACallerOrNoLongerExistsFails`, `#aScanThatExaminesTooFewTypesFailsInsteadOfPassingOnNothing` |
| R4 | No type of the audit remains without a production caller or a reason | porte par noms (types) | idem | `UnreferencedPublicTypeArchitectureTest#everyPublicTypeOfAProductModuleHasAProductionCallerOrSaysWhy` |
| R4 | An uncalled public type of the plugin host fails the build | porte par noms (types) | `judge-the-plugin-host-in-the-public-type-gate` (D1, D2) | `UnreferencedPublicTypeArchitectureTest#ofTheSdkModuleOnlyThePluginHostIsJudged` ; violation plantée (`PlantedUncalledHostType` dans l'hôte) refusée en nommant le type, retirée |

## Sources

- Changement archivé : `2026-12-23-give-every-public-type-of-the-product-a-production-caller` (AUD-QUA-27, R4) ; ADR : `BE-0174`,
  `DATA-0175` et `DATA-0176`, proposés pour remplacer les décisions que portaient les classes retirées.
- Changement archivé : `2026-12-23-judge-the-plugin-host-in-the-public-type-gate` (AUD-ARC-34, R4) ; ADR : `SEC-0173`, qui dit l'hôte de
  plugins jugé et le seul SPI dispensé.
- Changement archivé : `2026-10-30-remove-unreachable-and-unreferenced-code` (tâches 1.2, 2.1, 2.2, 3.1 à 3.4 et revues du 2026-10-12 et 2026-10-13).
- ADR : `SEC-0157` (lecture à travers un lien).
- Règles du dépôt : [`.claude/rules/security.md`](../../../.claude/rules/security.md), section « Processus MCP externes » ; [`.claude/rules/code-style.md`](../../../.claude/rules/code-style.md), « Jamais de code mort ».
- Pages liées : [`mcp-peer-launch-command.md`](mcp-peer-launch-command.md), [`record-construction.md`](record-construction.md).
