# Intégrations cross-engine

MORPHEUS reste autonome. Les intégrations externes implémentent des ports explicites et ne transfèrent pas la propriété du domaine.

```text
MORPHEUS = specification facts + intent + lifecycle rules
           + controlled state invariants + provider composition facts
MINOS    = code intelligence
NEXUS    = context selection / ranking / fusion / compression
JARVIS   = sequencing / orchestration / action choice
```

## 1. Règle commune

Le domaine et l’application MORPHEUS ne dépendent jamais des classes MINOS, NEXUS ou JARVIS. Une observation externe live ne devient pas silencieusement une donnée persistée. L’absence d’un moteur optionnel reste distincte d’un échec MORPHEUS.

Les providers OpenSpec et Structured Markdown sont des adapters MORPHEUS ; ils ne sont pas des moteurs cross-engine.

## 2. MINOS

MINOS résout une `ExternalReference` vers l’état observé du code indexé.

Contrats importants :

```text
FOUND
NOT_FOUND
UNAVAILABLE
AMBIGUOUS
REVISION_MISMATCH
UNSUPPORTED
```

`NOT_FOUND != UNAVAILABLE`.

La résolution reste live, `persisted=false`, et ne réécrit pas un snapshot publié.

Configuration :

```text
MORPHEUS_MINOS_JAR
MORPHEUS_MINOS_JAR_SHA256
MORPHEUS_MINOS_JAVA
MORPHEUS_MINOS_HOME
MORPHEUS_MINOS_TIMEOUT_SECONDS
```

Le runtime embarqué par l'image (`--add-modules jdk.httpserver,java.sql,java.net.http` dans
`distribution/build-portable.ps1` et `build-portable.sh`) n'est pas étendu pour MINOS, qui emploie entre autres
`jdk.compiler` et `java.desktop` : sur une installation, MINOS exige `MORPHEUS_MINOS_JAVA`, et son lanceur par défaut
échoue au démarrage (`javax/tools/DiagnosticListener` introuvable). NEXUS démarre sur le runtime embarqué.

La compatibilité avec un vrai pair se vérifie sur l'image construite, sous Windows par
`distribution/test-minos-compatibility.ps1` et `test-nexus-compatibility.ps1`, sous Linux par leurs équivalents `.sh`.
Le smoke MINOS se lance avec un lanceur Java absolu.

## 3. NEXUS

MORPHEUS produit une intention structurée ; NEXUS construit le contexte technique sous contraintes et budget.

```text
MORPHEUS = construction de l’intention déterministe
NEXUS    = sélection / ranking / fusion / compression / budget technique
```

MORPHEUS ne reranke pas le `ContextBundle`, ne le fusionne pas une seconde fois et ne le persiste pas dans `KnowledgeSnapshot`.

Le mapping projet NEXUS est explicite. Le bundle reste `persisted=false`.

Configuration :

```text
MORPHEUS_NEXUS_JAR
MORPHEUS_NEXUS_JAR_SHA256
MORPHEUS_NEXUS_JAVA
MORPHEUS_NEXUS_HOME
MORPHEUS_NEXUS_TIMEOUT_SECONDS
```

## Intégrité des JAR externes

Les variables `MORPHEUS_MINOS_JAR_SHA256` et `MORPHEUS_NEXUS_JAR_SHA256` activent le mode
`trusted-only` pour l'intégration correspondante. Le pin doit contenir exactement les 64 caractères
hexadécimaux du SHA-256 du JAR. MORPHEUS vérifie le digest à la résolution de la configuration puis de nouveau
immédiatement avant chaque lancement ; une valeur absente de chemin, mal formée ou différente désactive
l'intégration sans exécuter le binaire.

Pour mettre à jour un JAR : déposer le nouveau binaire, calculer son SHA-256 avec un outil de confiance,
mettre à jour le chemin et le pin dans la même opération de configuration, redémarrer MORPHEUS puis contrôler
le statut de l'intégration. Ne jamais déduire la confiance du nom de fichier ou de son manifeste.

## Réenregistrer les réponses des pairs

Les tests de `morpheus-integration-minos` et de `morpheus-integration-nexus` rejouent des réponses réelles, versionnées sous
`src/test/resources/recorded/` ([contrat](specifications/mcp-peer-response-contract.md)). Adopter une nouvelle version d'un pair, ou
changer le projet neutre, demande un nouvel enregistrement. Un fichier enregistré ne se corrige pas à la main.

1. Recopier `morpheus-integration-minos/src/test/resources/recorded/neutral-project` dans un dossier jetable, sous la forme d'un
   projet Maven : `pom.xml.txt` devient `pom.xml`, le contenu de `main/` va dans `src/main/java/`, celui de `test/` dans
   `src/test/java/`, et chaque fichier perd son suffixe `.txt`. Le rangement versionné évite que les contrôles du dépôt prennent ce
   projet pour un module ou pour des sources de production. Créer un répertoire de données vide par pair. Pointer `MINOS_HOME` et `NEXUS_HOME` dessus pour les étapes 2 et 3, et donner `-Duser.home` à MINOS :
   son import écrit aussi un dossier de travail dans le répertoire du compte.
2. Enregistrer et indexer le projet sous le nom `neutral-greeting` avec chaque pair. Sous Linux, MINOS demande, pour un projet
   Java, un dépôt Maven désigné (`MINOS_SCIP_JAVA_MAVEN_REPOSITORY`) et un cgroup délégué, qu'il occupe seul
   (`systemd-run --user --pipe --wait -p Delegate=yes <java> -jar <JAR> index neutral-greeting`).
3. Vérifier que `minos project list` et `nexus project list` ne rendent que ce projet, puis retirer les deux variables.
4. Préparer le chemin de classes, puis lancer l'outil avec un JDK 21, depuis la racine du dépôt. `recorder.commitSource` vaut `manifest`
   quand le JAR écrit son commit, `deduced` sinon. Pour NEXUS, remplacer `minos` par `nexus`. Sous Linux ou WSL :

   ```bash
   ./mvnw test-compile dependency:build-classpath -Dmdep.outputFile=target/recorder.classpath \
     -pl morpheus-integration-minos -am
   M=morpheus-integration-minos
   java -Drecorder.jar=<JAR du pair> -Drecorder.commit=<commit du JAR> -Drecorder.commitSource=deduced \
     -Drecorder.dataDirectory=<répertoire de données dédié> -Drecorder.neutralProject=<copie du projet neutre> \
     -Drecorder.output=$M/src/test/resources/recorded/minos \
     -cp "$M/target/test-classes:$M/target/classes:$(cat $M/target/recorder.classpath)" \
     com.morpheus.integration.minos.PeerResponseRecorder
   ```

   Sous Windows, dans PowerShell, où chaque option se met entre guillemets :

   ```powershell
   .\mvnw.cmd test-compile dependency:build-classpath "-Dmdep.outputFile=target/recorder.classpath" `
     -pl morpheus-integration-minos -am
   $M = "morpheus-integration-minos"
   java "-Drecorder.jar=<JAR du pair>" "-Drecorder.commit=<commit du JAR>" "-Drecorder.commitSource=deduced" `
     "-Drecorder.dataDirectory=<répertoire de données dédié>" "-Drecorder.neutralProject=<copie du projet neutre>" `
     "-Drecorder.output=$M/src/test/resources/recorded/minos" `
     -cp "$M/target/test-classes;$M/target/classes;$(Get-Content $M/target/recorder.classpath)" `
     com.morpheus.integration.minos.PeerResponseRecorder
   ```

5. Relire l'écart dans Git, puis mettre à jour les valeurs attendues de `RecordedPeerResponsesTest`. Un champ que le contrôle de
   forme dit absent est un changement du pair : c'est la passerelle qui se corrige, pas l'enregistrement.

L'outil refuse d'écrire quand le répertoire de données est celui du pair par défaut, quand l'index n'est pas prêt, ou quand une
réponse porte un autre projet, un emplacement du poste ou le nom du compte.

## 4. JARVIS

JARVIS consomme les faits et décisions MORPHEUS mais reste propriétaire du choix et du séquencement des actions.

### Évaluation read-only

```text
GET  /api/v1/projects/{projectId}/changes/{changeId}/orchestration
POST /api/v1/projects/{projectId}/changes/{changeId}/transition-check
```

Le `transition-check` retourne :

```text
ALLOWED
BLOCKED
UNKNOWN
REQUIRES_INPUT
```

Il n’applique aucune transition.

### Controlled write M17

La mutation est un endpoint distinct :

```text
POST /api/v1/projects/{projectId}/changes/{changeId}/lifecycle-transitions
```

Elle exige :

```text
WRITE_CHANGE capability
confirmation explicite
expectedRevision / CAS
idempotencyKey
transition réellement ALLOWED
audit append-only
```

Résultats :

```text
APPLIED
ALREADY_APPLIED
CONFLICT
NOT_AUTHORIZED
REQUIRES_CONFIRMATION
REJECTED
```

Invariants :

```text
transition evaluation != lifecycle mutation
READ_CHANGES != WRITE_CHANGE
ALLOWED != applied
published snapshot != operational lifecycle state
stale revision != overwrite
idempotent retry != duplicate mutation/audit
MORPHEUS rules != JARVIS action sequencing
```

JARVIS choisit qu’une action soit tentée ; MORPHEUS vérifie ses invariants puis applique éventuellement son propre état opérationnel.

## 5. Composition de providers

La composition MORPHEUS est distincte du ranking/fusion NEXUS et de l’orchestration JARVIS.

```text
OpenSpec + Structured Markdown
        ↓
ProviderContribution
        ↓
MultiProviderCompositionService
        ↓
CompositionSnapshotState
        ↓
Memory / SQLite
```

Invariants :

```text
provider identifier != DomainIdentity
source path != identity
precedence != provenance erasure
conflict != silent last-write-wins
ambiguous continuity must be surfaced
optional provider absence != project failure when optional
```

## 6. Propriété des données

| Donnée/capacité | Propriétaire | Persistée MORPHEUS ? |
|---|---|---:|
| requirement normalisé | MORPHEUS | oui |
| traceability link | MORPHEUS | oui |
| état de composition/provider provenance | MORPHEUS | oui, snapshot-scoped |
| ExternalReference | MORPHEUS | oui |
| observation symbole MINOS | MINOS | non |
| ContextBundle NEXUS | NEXUS | non |
| décision de transition | MORPHEUS | calculée |
| lifecycle operational state/audit | MORPHEUS | oui si commande appliquée |
| choix de l’action suivante | JARVIS | non |

## 7. Failure semantics

Conserver distinctement : succès métier, résultat négatif, indisponibilité et contrat invalide/incompatible.

Exemples :

- MINOS `NOT_FOUND` est un résultat métier négatif ;
- MINOS `UNAVAILABLE` signifie résolution indisponible ;
- NEXUS absent signifie contexte technique indisponible seulement ;
- provider optionnel absent n’est pas un échec projet ;
- `NOT_AUTHORIZED` indique l’absence de `WRITE_CHANGE`, pas une panne transport ;
- un conflit provider est un fait explicite à exposer.

## 8. Règles d’architecture

Les tests d’architecture interdisent les dépendances inverses vers les adapters et moteurs externes, ainsi que la fuite des types provider dans le domaine/application.

Ces règles s’exécutent dans `./mvnw test -pl morpheus-architecture-tests`, et les tests de chaque intégration dans son module. La preuve d’origine du jalon M18 est [`VALIDATION_M18.md`](../project/validation/VALIDATION_M18.md).

## 9. Voir aussi

- [Architecture](ARCHITECTURE.md)
- [API HTTP](API.md)
- [MCP](MCP.md)
- [Guide utilisateur des intégrations](../user/INTEGRATIONS.md)
- [ADR-0084](../architecture/adr/ARCH-0084-provider-neutral-multi-provider-composition.md)
