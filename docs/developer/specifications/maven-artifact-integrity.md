# Sommes de contrôle des artefacts Maven résolus (`maven-artifact-integrity`)

Spec de référence : [`openspec/specs/maven-artifact-integrity/spec.md`](../../../openspec/specs/maven-artifact-integrity/spec.md)
· Relevé du 2026-12-15 sur `6d062450`.
· Vues relevées le 2026-12-24 sur `9edf499a`.
· Relevé de R3 et de sa vue : 2026-12-28, changement `2026-12-29-retry-a-nightly-lane-that-failed-on-infrastructure`.

## Objet et périmètre

Le wrapper vérifie la distribution Maven ; le résolveur, lui, avertit d'une somme de contrôle absente ou fausse et
continue. `.mvn/maven.config` transforme cet avertissement en échec pour toute exécution du wrapper, et les jobs de
release résolvent depuis le dépôt distant au lieu de restaurer un cache rempli par une autre exécution. Les autres workflows
partagent une archive Maven par système, qu'un seul job écrit.

- **Acteurs** : développeur, CI, build de release.
- **Inclus** : `.mvn/maven.config`, les jobs de `.github/workflows/release.yml` qui exécutent Maven, et l'étape Java des jobs de
  `ci.yml`, `codeql.yml`, `security.yml` et `nightly.yml` qui restaurent l'archive partagée.
- **Exclus** : le contenu de cette archive, qui n'entre dans aucun artefact distribué ; la
  vérification de signature PGP des artefacts Maven.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Toute résolution Maven du dépôt DOIT échouer sur une somme de contrôle absente ou fausse | `.mvn/maven.config` porte `--strict-checksums` sur une ligne ; le build échoue sinon en nommant le fichier et l'option | `[EXIGENCE]` |
| R2 | Le build de release NE DOIT PAS restaurer un cache Maven rempli par une autre exécution | aucun `cache: maven`, `actions/cache` ni `~/.m2` dans un job de `release.yml` qui exécute Maven | `[EXIGENCE]` |
| R3 | Seul un job qui résout tout le réacteur écrit l'archive Maven partagée | un écrivain nommé au plus par système ; tout autre job porte `cache-read-only: true` | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` ([`MavenArtifactIntegrityContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/d2/MavenArtifactIntegrityContractTest.java), classe de cohérence).

- **R1** : le test lit `.mvn/maven.config`, exige `--strict-checksums` sur une ligne propre et refuse `--lax-checksums` et sa
  forme courte `-c`.
  Le fichier est en fins de ligne LF (`.gitattributes`) pour que l'option soit lue de la même façon sous Windows.
  Une somme n'est vérifiée qu'au téléchargement : un dépôt local déjà rempli n'est pas rejugé, d'où R2 pour la release.
- **R2** `[DÉCISION]` (option a de la conception) : les deux jobs de release résolvent depuis Maven Central à chaque
  exécution ; leur durée augmente du temps de téléchargement. L'option b (conserver le cache et vérifier des sommes de
  confiance) n'est pas retenue.
- Relevé du 2026-12-15 : un `./mvnw -DskipTests verify` sur un dépôt local vide, sous `--strict-checksums`, passe sur
  l'arbre courant (Windows, 1 min 16 s). Le même essai sous Linux et un `clean verify` complet restent à faire en CI.

- **R3** `[EXISTANT VÉRIFIÉ]` : `actions/setup-java` enregistre l'archive à la fin d'un job réussi quand la clé, dérivée des POM,
  n'existe pas encore, et une clé écrite ne se réécrit pas : le premier job fini en fixe le contenu pour tous. Un job qui ne
  résout qu'une partie du réacteur laisserait chaque nocturne télécharger le reste depuis une dizaine de jobs à la fois, ce que
  Maven Central refuse par un statut 429.
- **R3, écrivains** : `verify` de `ci.yml` écrit l'archive de Linux et celle de Windows. macOS n'a pas d'écrivain : le build de
  `macos-smoke` porte `continue-on-error`, donc ce job peut finir vert sur un réacteur incomplet. Si `verify` échoue, aucune
  archive n'est écrite pour la clé et chaque job télécharge ce qui lui manque.
- **R3, contrat** : la table `ARCHIVE_WRITERS` du test nomme les écrivains. Il refuse deux écrivains pour un système, un lecteur
  sans `cache-read-only: true`, un écrivain qui ne vérifie pas tout le réacteur, qui masque son échec ou qui tourne sur un
  système pour lequel il n'est pas nommé, et une archive enregistrée par `actions/cache`.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Activité | flowchart (activité, adaptation UML) | Où l'intégrité d'un artefact est-elle vérifiée ? | Distribution et CI | R1, R2 | [ci-dessous](#où-lintégrité-dun-artefact-est-elle-vérifiée-) |
| Activité | flowchart (activité, adaptation UML) | Que refuse le contrat du build ? | Gates et preuves ; Distribution et CI | R1, R2 | [ci-dessous](#que-refuse-le-contrat-du-build-) |
| Composants | flowchart (vue de composants, adaptation UML) | Qui écrit l'archive Maven partagée ? | Distribution et CI ; Gates et preuves | R3 | [ci-dessous](#qui-écrit-larchive-maven-partagée-) |

Non applicables : séquence (le dialogue avec le dépôt distant est celui de Maven, non du dépôt ; gate remplacé par l'activité) ; classes (aucun type de production) ; états (un artefact est rejugé ou non, dit par la première vue) ; persistance (aucune table) ; paquets (aucune frontière de module) ; cas d'utilisation (aucune surface publique) ; déploiement (les jobs de release et leurs droits sont dans [`release-attestation-isolation`](release-attestation-isolation.md)) ; contexte (seul système externe : le dépôt Maven distant, dans la première vue).

### Où l'intégrité d'un artefact est-elle vérifiée ?

Type : flowchart (activité, adaptation UML) · Existant vérifié · Exigences R1, R2.

```mermaid
flowchart LR
    W["./mvnw"] -->|"--strict-checksums"| R["résolution"]
    R -->|"artefact absent du dépôt local"| D["téléchargement : somme vérifiée, échec si absente ou fausse"]
    R -->|"artefact déjà en cache"| C["non rejugé"]
    G["job de release"] -->|"aucun cache restauré"| D
```

Une somme n'est jugée qu'au téléchargement. R1 rend ce jugement bloquant ; R2 garantit que la release passe par lui, puisqu'un
cache restauré porterait des artefacts que personne ne rejuge.

### Que refuse le contrat du build ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`MavenArtifactIntegrityContractTest`) · Exigences R1, R2.

```mermaid
flowchart TD
    A{".mvn/maven.config présent ?"} -- "non" --> X1["Échec : le fichier et --strict-checksums"]
    A -- "oui" --> B{"--strict-checksums<br/>sur une ligne propre ?"}
    B -- "non" --> X1
    B -- "oui" --> C{"--lax-checksums ou -c présent ?"}
    C -- "oui" --> X2["Échec : la politique<br/>redevient un avertissement"]
    C -- "non" --> OK1["R1 tenue"]
    J["Jobs de release.yml"] --> M{"Le corps lance mvnw, build-release<br/>ou validate-mN ?"}
    M -- "non" --> I["Hors règle"]
    M -- "oui" --> K{"cache: maven, actions/cache<br/>ou ~/.m2 dans le job ?"}
    K -- "oui" --> X3["Échec : job nommé"]
    K -- "non" --> OK2["R2 tenue"]
    J -. "aucun job Maven" .-> X4["Échec : the rule would pass on nothing"]
```

Les deux méthodes sont indépendantes et lisent du texte : elles prouvent que le réglage est écrit, pas que Maven l'applique.
Un job qui lancerait Maven par un script d'un autre nom que `build-release` ou `validate-mN` ne serait pas vu.

### Qui écrit l'archive Maven partagée ?

Type : flowchart (vue de composants, adaptation UML) · Existant vérifié (`MavenArtifactIntegrityContractTest`, workflows) ·
Exigence R3.

```mermaid
flowchart LR
    verify["ci.yml : verify, seul écrivain"]
    subgraph archives["Archives Maven partagées"]
        linux[("Linux")]
        windows[("Windows")]
    end
    subgraph readers["Lecteurs seuls"]
        checks["ci.yml : sonar, codeql.yml, security.yml"]
        lanes["nightly.yml : tous les jobs qui lancent Maven"]
    end
    central["Maven Central"]
    contract["MavenArtifactIntegrityContractTest"]
    verify -->|"écrit"| linux
    verify -->|"écrit"| windows
    linux --> checks
    archives --> lanes
    checks -->|"ce qui manque"| central
    lanes -->|"ce qui manque"| central
    contract -.->|"tient les écrivains"| archives
```

`release.yml` n'est pas dans la vue : il ne restaure aucune archive (R2). Aucune archive macOS n'est écrite : celles qui ont été
enregistrées avant ce contrat se restaurent encore, jusqu'à leur expiration ou au prochain changement de POM.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **Reconnaissance d'un job Maven** : le test reconnaît un job qui lance Maven aux textes `mvnw`,
  `build-release` et `validate-m<N>` ; un script de construction d'un autre nom sortirait de R2 sans signal.
- `[EXISTANT VÉRIFIÉ]` **Essai d'altération du 2026-12-15** (manuel, dépôt local vide, dépôt `file:` jetable qui sert un JAR
  dont la somme publiée ne correspond pas) : sous `--strict-checksums`, par l'option ou par un `.mvn/maven.config`
  lu depuis le répertoire du projet, la résolution échoue et nomme `org.example:foo:jar:1.0` ; sans l'option, la même
  résolution n'émet qu'un avertissement et réussit. Le fichier `.mvn/maven.config` n'est lu que pour un projet situé sous
  le dépôt : `./mvnw -f <pom d'un autre répertoire>` ne le lit pas.
- **Preuve non rejouée dans le build (R1, « Un artefact altéré sur le dépôt distant est refusé »)** : l'essai ci-dessus est
  manuel ; aucun test du dépôt ne sert un artefact altéré.
- **Preuve manquante (R1, « Le reactor se construit à cache vide »)** : relevé partiel seulement (voir plus haut) ; la
  preuve complète est un `clean verify` à cache vide sur les deux plateformes.
- **Durée de release** : à relever sur la première exécution sans cache.

- **Limite de preuve (R3)** : le build tient le texte des workflows. L'enregistrement par `verify` seul et la restauration par les
  autres jobs se lisent dans les journaux (« Cache saved with the key », « Cache restored »), après la fusion. Une archive déjà
  enregistrée reste en place jusqu'au prochain changement de POM ; la supprimer une fois revient au mainteneur.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Un artefact altéré sur le dépôt distant est refusé au téléchargement | organigramme | archive `2026-12-15-verify-the-checksums-of-every-resolved-maven-artifact` | essai manuel du 2026-12-15 (voir Écarts) ; **aucun test automatisé** |
| R1 | Le réglage retiré fait échouer le build | organigramme du contrat | idem | `MavenArtifactIntegrityContractTest#everyInvocationOfTheWrapperFailsOnAMissingOrWrongChecksum` (violations plantées : option `--lax-checksums`, fichier supprimé) |
| R1 | Le reactor se construit à cache vide sous le réglage | idem | idem | **Preuve partielle** : `./mvnw -DskipTests verify` à dépôt local vide, Windows |
| R2 | Les jobs de release résolvent depuis le dépôt distant | les deux organigrammes | idem | `MavenArtifactIntegrityContractTest#noJobOfTheReleaseWorkflowThatRunsMavenRestoresARepositoryAnotherRunFilled` |
| R2 | Un cache réintroduit fait échouer le build | organigramme du contrat | idem | idem (violation plantée : `cache: maven` sur `windows-release`) |
| R3 | Le scan de sécurité finit le premier | vue « Composants » ; D1 | `2026-12-29-retry-a-nightly-lane-that-failed-on-infrastructure` | `MavenArtifactIntegrityContractTest#onlyTheNamedJobOfASystemSavesTheSharedMavenArchive` ; journaux d'une fusion : **manuel**, après la fusion |
| R3 | Un job partiel devient écrivain | idem | idem | `MavenArtifactIntegrityContractTest#aJobThatBecomesAWriterOrASecondWriterOfASystemIsRefusedByName` |
| R3 | Deux écrivains pour un système | idem | idem | même méthode |
| R3 | Aucune archive disponible | idem | idem | `cache-read-only` tenu par `#onlyTheNamedJobOfASystemSavesTheSharedMavenArchive` ; téléchargement réel : **manuel**, après la fusion |

## Sources

- Page de build : [`../BUILD_AND_TEST.md`](../BUILD_AND_TEST.md).
- Pages liées : [`release-attestation-isolation.md`](release-attestation-isolation.md),
  [`nightly-infrastructure-retry.md`](nightly-infrastructure-retry.md).
