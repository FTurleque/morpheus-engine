# Fiche FURY de MORPHEUS

Ce que les agents d'une campagne FURY doivent savoir de ce dépôt, en plus d'`AGENTS.md` et de la page de
`.claude/rules/` de leur domaine. Cette fiche renvoie aux règles ; elle ne les recopie pas.

## Contrôles par zone

Toujours `./mvnw`, avec un JDK 21 dans `JAVA_HOME`. Exiger `BUILD SUCCESS` et un nombre de tests non nul.

| Zone | Contrôle ciblé |
|---|---|
| un module Java | `./mvnw test -pl <module> -am -Dtest=<Test> -Dsurefire.failIfNoSpecifiedTests=false` |
| tous les modules et les règles d'architecture | `./mvnw test -pl morpheus-architecture-tests -am "-Dtest=*Test,!CoverageQualityGateTest,!ProviderPluginPlatformContractTest" -Dsurefire.failIfNoSpecifiedTests=false`, environ 20 min |
| textes et cohérence seulement | la même commande avec `-Dgroups=coherence`, environ 3 min |
| `scripts/*.py` | `python -B -m unittest discover -s scripts/tests` |
| OpenSpec | `openspec validate --all --strict` : un avertissement est un échec |
| dépendances | `./mvnw dependency:analyze` : aucun avertissement |
| lignes modifiées, après `clean verify` | `scripts/check-diff-coverage.py`, 80 % des lignes et 70 % des branches |

- `CoverageQualityGateTest` et `ProviderPluginPlatformContractTest` lisent les rapports JaCoCo et un JAR que seul `verify`
  produit : ils échouent sous `test` dans un worktree neuf. La suite complète les prouve.
- Le motif `*Test` en tête du filtre écarte les gates M19, longs et qui exigent un tas borné : leur validateur les lance.
- Suite complète : `./mvnw clean verify`. Rien ne s'édite pendant qu'elle tourne.
- Le pilote lance la suite complète et les validateurs de jalon ; un agent s'en tient aux contrôles ciblés.
- Seule la CI contrôle : le Setup Windows réel (`validate-m28.ps1` complet), CodeQL, `dependency-check`, et SonarQube sur
  `main` seulement. Une exécution de pull request dure environ 40 min.

## Relecteurs par zone

| Zone | Relecteur | Seconde relecture |
|---|---|---|
| `morpheus-domain`, `morpheus-application`, règles d'architecture | `architect` | — |
| CLI, MCP, HTTP, `contracts/`, OpenAPI | `contract-guardian` | `security-reviewer` si la surface distante change |
| `morpheus-store-sqlite`, migrations | `security-reviewer` | `architect` |
| installeur, scripts, workflows, réglages d'agent | `security-reviewer` | — |
| le reste | `fury:reviewer` | — |

`bug-investigator` modifie des fichiers : ce n'est pas un relecteur.

## Skills du projet

`live-numbers` avant d'écrire un chiffre, `enforcement-choice` avant une règle d'architecture, `public-capability` pour une
surface publique, `coverage-ratchet` pour un ratchet.

## Commandes à éviter ou à remplacer

- Aucun `validate-m20`, `verify-windows-setup-lifecycle.ps1` ni `validate-m28.ps1` sans `-SkipInstaller` sur un poste où
  MORPHEUS est installé : ils agissent sur l'installation et sur la configuration des clients.
- Aucun `./mvnw install` : il change le dépôt Maven local partagé.
- Lire les tags par `git for-each-ref refs/tags`. Committer en nommant les chemins.

## Pièges connus

- Un seul `clean verify` ou validateur de performance à la fois sur le poste ; un `TMP` propre à chaque agent.
- `archgate check` ne prouve rien sur un arbre en CRLF : exiger un total non nul sur un clone en LF.
- Un `.ps1` reste en ASCII, et s'essaie sous Windows PowerShell 5.1 et sous `pwsh`.
- Dans Git Bash, `unset NoDefaultCurrentDirectoryInExePath` avant un validateur PowerShell.
- `Decision` et `Do's and Don'ts` d'un ADR tiennent chacune en 2 000 caractères.
- Un test de plus fait bouger les planchers de présence : les relire dans `config/`, jamais les baisser.
- Sous WSL, exporter `JAVA_HOME` vers un JDK 21 ; depuis Git Bash, préfixer `wsl.exe` par `MSYS_NO_PATHCONV=1`.
- Une montée de version cherche aussi la forme échappée `1\.2\.5`.
- Des tests de délai de `morpheus-api` peuvent échouer sous la charge de plusieurs builds : les relancer seuls avant de
  chercher une régression, et le dire.
- Un test propre à un système le déclare par `@EnabledOnOs` : un saut par `assumeTrue` fait échouer
  `SkippedTestReasonGateTest`, que seul `clean verify` lance.
- Les tests Linux se lancent sous un compte ordinaire : sous `root`, `ExternalJarIntegrityTest` saute un cas et
  `OpenSpecSpecificationContentReaderTest` échoue.
- `sed -i` de Git Bash réécrit un fichier en LF : employer `sed -b -i`.
- Un worktree porte un nom court : les chemins Windows sont limités.
- Après `openspec archive`, les pages citent le changement par son dossier daté, sans « actif » ; les liens des fiches
  archivées gagnent un `../` : `SpecificationPageCitationTest` et `RepositoryDocumentationCoherenceTest` le refusent sinon.
- `jacoco.xml` n'est écrit qu'à `verify` : après `test`, lancer `jacoco:report` avant de le lire.
- Une classe neuve couverte par les seuls tests d'un autre module fait échouer `BorrowedCoverageGateTest`, que seul
  `clean verify` lance.
- Retirer le dernier appelant d'une méthode publique fait échouer `UnreferencedPublicMethodArchitectureTest`.
- Une nouvelle opération ajoute ses lignes dans `NamedEntityStatusTableTest`, `NamedEntityExitCodeTableTest` et
  `PublishedEnumsMatchJavaEnumsTest`.
- `SUIVI.md` est écrit par le moteur de FURY ; ne pas l'éditer.
