# Dépendance tenue sur une ligne de versions (`dependency-line-currency`)

Spec de référence : [`openspec/specs/dependency-line-currency/spec.md`](../../../openspec/specs/dependency-line-currency/spec.md)
· Relevé du 2026-12-15 sur `6d062450`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Le POM racine tient le BOM Reactor sur une ligne de versions qui reçoit encore des correctifs open source et sur
laquelle le SDK MCP est qualifié par les tests réels du transport. Une dépendance tenue volontairement sur une ligne
reçoit les correctifs de cette ligne, et le robot de mises à jour propose ces correctifs, jamais un changement de
ligne : sans cela, le robot ne proposait que la ligne suivante, qu'on refusait, et Reactor restait refusé en bloc,
correctifs compris. Le SDK MCP est construit sur sa propre ligne Reactor ; l'import du BOM Reactor décide de la version
résolue, donc la ligne tenue est un choix du dépôt, déclaré dans le test, et la version du SDK est liée à cette ligne.

- **Acteurs** : mainteneur qui change le SDK MCP ou la ligne ; Dependabot ; build.
- **Inclus** : les propriétés `reactor-bom.version` et `mcp-sdk.version` du POM racine, le commentaire de l'import du
  BOM Reactor, l'entrée `ignore` de `.github/dependabot.yml`.
- **Exclus** : les autres BOM ; la montée du SDK MCP vers une version bâtie sur une pré-version de Reactor.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Reactor SHALL be on a patched release of a maintained line the MCP SDK is qualified on | `reactor-bom.version` est de la ligne que nomme le commentaire de l'import, cette ligne est déclarée maintenue par le test, le SDK y est qualifié par les tests réels, et la version n'est pas la première de sa ligne | `[EXIGENCE]` |
| R2 | The update bot SHALL propose the patches of a held line and nothing else | `ignore` des mises à jour majeures et mineures de `io.projectreactor:reactor-bom`, jamais des correctifs ; l'entrée et la ligne tenue vont ensemble | `[EXIGENCE]` |
| R3 | Le build DOIT refuser une version du SDK MCP qu'aucune entrée ne lie à la ligne Reactor tenue | `mcp-sdk.version` est lue dans le POM et cherchée dans une table du test de ligne ; une version absente ou liée à une autre ligne fait échouer le build | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` ([`DependencyLineCurrencyTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/d2/DependencyLineCurrencyTest.java), classe de cohérence).

- **Valeur tenue** : la propriété `reactor-bom.version` du [POM racine](../../../pom.xml), valeur à lire là. Le BOM est
  importé dans `<dependencyManagement>` sous un commentaire qui nomme la ligne (`Reactor <année>.<mineure>.x`) et se
  termine par la phrase « Keep the transport on that compatible train. ». Le BOM de la ligne 2025.0.x ne gère pas l'API
  Reactive Streams que le transport déclare : le POM racine la gère par la propriété `reactive-streams.version`.
- **R1** : le test exige une version à trois parties, la présence de la phrase, la ligne du commentaire égale aux deux
  premiers nombres de la version, et un troisième nombre supérieur à zéro. La ligne maintenue est déclarée par la
  constante `MAINTAINED_REACTOR_LINE` du test : une ligne que la constante ne déclare pas fait échouer le build en
  nommant la ligne et `reactor-bom.version`. Changer de ligne change la propriété, le commentaire et la constante dans le
  même lot.
- **Qualification de la ligne tenue** `[EXISTANT VÉRIFIÉ]` : `mcp-core` 2.2.1 déclare `reactor-core` 3.9.0 ; ses sources
  (`mcp-core` et `mcp-json-jackson3`, 205 fichiers) ne nomment ni `bufferTimeout`, ni `windowTimeout`, ni
  `fairBackpressure` ; sur `reactor-bom` 2025.0.10 (`reactor-core` 3.8.10, hors des plages de CVE-2026-47863 et de
  CVE-2026-47857), les tests du transport STDIO borné, des clients MINOS et NEXUS, du serveur MCP et de l'intégration
  STDIO de la CLI passent sans modification.
- **R2** : le test lit `.github/dependabot.yml`. Si le POM tient la ligne (la phrase est présente), l'entrée
  `dependency-name: "io.projectreactor:reactor-bom"` doit exister, lister `version-update:semver-major` et
  `version-update:semver-minor`, et ne pas lister `version-update:semver-patch`. Si le POM ne tient plus la ligne, l'entrée
  doit disparaître, sinon le robot ne proposerait jamais de nouvelle ligne.
- **R3** : la table `QUALIFIED_REACTOR_LINE_BY_MCP_SDK` du test porte une entrée par version du SDK qualifiée,
  `version du SDK → ligne Reactor`. Le test lit `mcp-sdk.version`, cherche l'entrée et la compare aux deux premiers
  nombres de `reactor-bom.version`. La table ne nomme aucune classe de production. Le refus nomme la version du SDK, la
  ligne déclarée et la ligne tenue ; une montée proposée seule par le robot échoue donc au lieu de tourner sur une ligne
  que personne n'a qualifiée. Aucun groupe Dependabot ne réunit `mcp-bom` et `reactor-bom` : l'entrée `ignore` sur les
  mises à jour mineures empêcherait de toute façon un groupe de proposer un changement de ligne.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Activité | flowchart (activité, adaptation UML) | Que décident le POM, le test et le robot ensemble ? | Gates et preuves ; Distribution et CI | R1, R2, R3 | [ci-dessous](#que-décident-le-pom-le-test-et-le-robot-ensemble-) |
| Composants | flowchart (composants, adaptation UML) | Quel code s'exécute sur la ligne tenue ? | Serveur MCP ; Intégrations MINOS et NEXUS ; Gates et preuves | R1, R3 | [ci-dessous](#quel-code-sexécute-sur-la-ligne-tenue-) |

Non applicables : séquence (gate statique, remplacée par l'activité) ; classes (la règle vit dans deux constantes d'un test, sans type de production) ; états (une ligne est tenue ou libérée, deux branches de la vue d'activité) ; persistance (aucune table) ; paquets (aucune frontière entre modules MORPHEUS en jeu) ; cas d'utilisation (aucune surface publique) ; déploiement (aucun processus) ; contexte (le build est hors ligne ; Dependabot n'est lu que par sa configuration).

### Que décident le POM, le test et le robot ensemble ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`DependencyLineCurrencyTest`) · Exigences R1, R2, R3.

```mermaid
flowchart TD
    P["pom.xml : phrase 'Keep the transport on that compatible train.'<br/>présente ?"] -->|"oui : ligne tenue"| A["R1 : reactor-bom.version = ligne du commentaire,<br/>ligne déclarée maintenue, x supérieur à 0"]
    P -->|"oui : ligne tenue"| B["R2 : dependabot.yml ignore major et minor,<br/>laisse patch"]
    P -->|"non : ligne libérée"| C["R2 : l'entrée ignore doit disparaître"]
    A --> S["R3 : mcp-sdk.version est dans la table du test,<br/>liée à la ligne de reactor-bom.version"]
    B --> D["Le robot propose les correctifs de la ligne seulement"]
    C --> E["Le robot peut proposer une autre ligne"]
    S -->|"version absente ou autre ligne"| F["le build échoue et nomme version, table et ligne"]
```

Une seule phrase du commentaire du POM fait basculer les deux contrôles : présente, la ligne est tenue et l'entrée `ignore` est
obligatoire ; absente, l'entrée devient un défaut. R3 s'ajoute à R1 : une ligne maintenue ne suffit pas, le SDK MCP doit y être
qualifié.

### Quel code s'exécute sur la ligne tenue ?

Type : flowchart (composants, adaptation UML) · Existant vérifié (POM racine et POM des modules) · Exigences R1, R3.

```mermaid
flowchart LR
    subgraph POM["pom.xml racine"]
        SV["mcp-sdk.version<br/>(mcp-bom)"]
        RV["reactor-bom.version<br/>(reactor-bom)"]
        RS["reactive-streams.version"]
    end
    subgraph MOD["Modules MORPHEUS"]
        T["morpheus-mcp-transport"]
        M["morpheus-mcp"]
        I["morpheus-integration-minos<br/>morpheus-integration-nexus"]
    end
    C["mcp-core"]
    R["reactor-core"]
    A["reactive-streams"]
    M --> C
    I --> C
    T --> C
    T --> R
    T --> A
    C -->|"dépendance transitive"| R
    SV -.->|"décide la version"| C
    RV -.->|"décide la version, y compris transitive"| R
    RS -.->|"décide la version"| A
```

Trait plein : dépendance déclarée. Trait pointillé : version décidée par le POM racine. Seul `morpheus-mcp-transport`
déclare `reactor-core` ; le serveur MCP et les deux clients le reçoivent par `mcp-core`. L'import de `reactor-bom` l'emporte
sur la ligne avec laquelle le SDK est construit : c'est ce que qualifient les tests du transport (R1) et ce que la table de R3
lie à la version du SDK.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **« while later ones exist »** : le test ne consulte aucun dépôt de versions ; il refuse seulement un
  troisième nombre égal à zéro.
- `[EXISTANT VÉRIFIÉ]` **Ligne déclarée à la main** : la constante `MAINTAINED_REACTOR_LINE` se met à jour avec la
  propriété ; le test ne lit pas l'état de maintenance d'une ligne, le build étant hors ligne.
- `[EXISTANT VÉRIFIÉ]` **Commentaire et version du SDK** : le commentaire de l'import ne nomme pas la version du SDK ; la
  table de R3 est la seule à la lier à une ligne.
- **Preuve manquante (R1, « The transport still works on it »)** : aucun test ne porte ce scénario par son nom ; la
  preuve archivée est l'exécution, dans les checks requis de la pull request, des tests du transport STDIO avec
  processus réel, par exemple
  [`BoundedStdioClientTransportTest`](../../../morpheus-mcp-transport/src/test/java/com/morpheus/transport/mcp/BoundedStdioClientTransportTest.java)`#exchangesJsonRpcFramesOverRealStdioProcess`
  et [`PeerOperationDeadlineTest`](../../../morpheus-mcp-transport/src/test/java/com/morpheus/transport/mcp/PeerOperationDeadlineTest.java)`#anOperationStillRunningAtItsDeadlineIsAbortedOnce`.
  Les « MCP client timeout tests » de la spec ne sont pas nommés ; le fichier qui configure `requestTimeout` est
  `BoundedStdioClientTransportTest`.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | The shipped Reactor is a patched one | organigramme | archive `2026-10-30-keep-reactor-on-its-patched-line` ; `2026-12-15-decide-the-reactor-line-the-mcp-transport-runs-on` | [`DependencyLineCurrencyTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/d2/DependencyLineCurrencyTest.java)`#reactorIsOnAPatchedReleaseOfTheLineThePomHolds` |
| R1 | The transport still works on it | vue de composants | idem | **Preuve manquante** par test nommé ; voir Écarts |
| R1 | The shipped reactor-core is outside the ranges of the two known advisories | vue de composants ; D1 | archive `2026-12-15-decide-the-reactor-line-the-mcp-transport-runs-on` | `./mvnw dependency:tree -pl morpheus-mcp-transport` (manuel) |
| R1 | A line without open-source fixes fails the build | organigramme ; D2 | idem | `DependencyLineCurrencyTest#theLineThePomHoldsStillReceivesOpenSourceFixes` |
| R2 | The ignore entry exists with both update types | organigramme | archive `2026-10-30-keep-reactor-on-its-patched-line` | `DependencyLineCurrencyTest#theUpdateBotProposesThePatchesOfTheHeldLineAndNothingElse` |
| R2 | Removing the entry while the line is held fails the build | idem | idem | `DependencyLineCurrencyTest#theUpdateBotProposesThePatchesOfTheHeldLineAndNothingElse` (rupture jouée dans la tâche archivée 3.4) |
| R2 | Releasing the line removes the entry | idem | idem | `DependencyLineCurrencyTest#theUpdateBotProposesThePatchesOfTheHeldLineAndNothingElse` (branche « ligne libérée », non exercée tant que la phrase est présente) |
| R3 | La version courante du SDK est liée à la ligne tenue | organigramme | archive `2026-12-15-tie-the-mcp-sdk-version-to-the-reactor-line-it-is-qualified-on` | `DependencyLineCurrencyTest#theMcpSdkVersionIsQualifiedOnTheReactorLineThePomHolds` |
| R3 | Une montée du SDK proposée seule fait échouer le build | idem | idem | idem (violation plantée consignée dans la Javadoc) |
| R3 | Une version déclarée sur une autre ligne fait échouer le build | idem | idem | idem |
| R3 | Le contrôle a trouvé la propriété à lire | idem | idem | idem (`assertTrue(sdk.find())`) |

## Sources

- Règle de dépôt : `.claude/rules/build.md` (versions pilotées par propriété, couplage `reactor-bom` / `mcp-sdk`).
- Configuration : [`.github/dependabot.yml`](../../../.github/dependabot.yml).
- Décision d'architecture : [ARCH-0179](../../architecture/adr/ARCH-0179-servir-mcp-par-le-sdk-java-officiel-en-stdio.md).
- Pages liées : [`dependency-version-management.md`](dependency-version-management.md).
