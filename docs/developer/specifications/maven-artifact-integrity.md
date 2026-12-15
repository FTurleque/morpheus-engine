# Sommes de contrôle des artefacts Maven résolus (`maven-artifact-integrity`)

Spec de référence : [`openspec/changes/verify-the-checksums-of-every-resolved-maven-artifact/specs/maven-artifact-integrity/spec.md`](../../../openspec/changes/verify-the-checksums-of-every-resolved-maven-artifact/specs/maven-artifact-integrity/spec.md)
· Relevé du 2026-12-15 sur `6d062450`.

## Objet et périmètre

Le wrapper vérifie la distribution Maven ; le résolveur, lui, avertit d'une somme de contrôle absente ou fausse et
continue. `.mvn/maven.config` transforme cet avertissement en échec pour toute exécution du wrapper, et les jobs de
release résolvent depuis le dépôt distant au lieu de restaurer un cache rempli par une autre exécution.

- **Acteurs** : développeur, CI, build de release.
- **Inclus** : `.mvn/maven.config`, les jobs de `.github/workflows/release.yml` qui exécutent Maven.
- **Exclus** : les caches des autres workflows (`ci.yml`, `security.yml`), qui ne produisent pas d'artefact distribué ; la
  vérification de signature PGP des artefacts Maven.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Toute résolution Maven du dépôt DOIT échouer sur une somme de contrôle absente ou fausse | `.mvn/maven.config` porte `--strict-checksums` sur une ligne ; le build échoue sinon en nommant le fichier et l'option | `[EXIGENCE]` |
| R2 | Le build de release NE DOIT PAS restaurer un cache Maven rempli par une autre exécution | aucun `cache: maven`, `actions/cache` ni `~/.m2` dans un job de `release.yml` qui exécute Maven | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` ([`MavenArtifactIntegrityContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/d2/MavenArtifactIntegrityContractTest.java), classe de cohérence).

- **R1** : le test lit `.mvn/maven.config`, exige `--strict-checksums` sur une ligne propre et refuse `--lax-checksums`.
  Le fichier est en fins de ligne LF (`.gitattributes`) pour que l'option soit lue de la même façon sous Windows.
  Une somme n'est vérifiée qu'au téléchargement : un dépôt local déjà rempli n'est pas rejugé, d'où R2 pour la release.
- **R2** `[DÉCISION]` (option a de la conception) : les deux jobs de release résolvent depuis Maven Central à chaque
  exécution ; leur durée augmente du temps de téléchargement. L'option b (conserver le cache et vérifier des sommes de
  confiance) n'est pas retenue.
- Relevé du 2026-12-15 : un `./mvnw -DskipTests verify` sur un dépôt local vide, sous `--strict-checksums`, passe sur
  l'arbre courant (Windows, 1 min 16 s). Le même essai sous Linux et un `clean verify` complet restent à faire en CI.

## Diagrammes

### Où l'intégrité d'un artefact est-elle vérifiée ?

Cible réalisée. Exigences R1 et R2.

```mermaid
flowchart LR
    W["./mvnw"] -->|"--strict-checksums"| R["résolution"]
    R -->|"artefact absent du dépôt local"| D["téléchargement : somme vérifiée, échec si absente ou fausse"]
    R -->|"artefact déjà en cache"| C["non rejugé"]
    G["job de release"] -->|"aucun cache restauré"| D
```

## Écarts et questions ouvertes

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

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Un artefact altéré sur le dépôt distant est refusé au téléchargement | organigramme | `verify-the-checksums-of-every-resolved-maven-artifact` | essai manuel du 2026-12-15 (voir Écarts) ; **aucun test automatisé** |
| R1 | Le réglage retiré fait échouer le build | idem | idem | `MavenArtifactIntegrityContractTest#everyInvocationOfTheWrapperFailsOnAMissingOrWrongChecksum` (violations plantées : option `--lax-checksums`, fichier supprimé) |
| R1 | Le reactor se construit à cache vide sous le réglage | idem | idem | **Preuve partielle** : `./mvnw -DskipTests verify` à dépôt local vide, Windows |
| R2 | Les jobs de release résolvent depuis le dépôt distant | idem | idem | `MavenArtifactIntegrityContractTest#noJobOfTheReleaseWorkflowThatRunsMavenRestoresARepositoryAnotherRunFilled` |
| R2 | Un cache réintroduit fait échouer le build | idem | idem | idem (violation plantée : `cache: maven` sur `windows-release`) |

## Sources

- Page de build : [`../BUILD_AND_TEST.md`](../BUILD_AND_TEST.md).
- Pages liées : [`release-attestation-isolation.md`](release-attestation-isolation.md).
