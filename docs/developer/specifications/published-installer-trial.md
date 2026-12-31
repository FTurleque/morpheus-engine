# Essai de l'installeur publié sur une machine neuve (`published-installer-trial`)

Spec de référence : [`openspec/specs/published-installer-trial/spec.md`](../../../openspec/specs/published-installer-trial/spec.md) · Changement
`2026-12-30-try-the-published-installer-on-a-clean-machine` · Relevé du 2026-12-30 sur `61bf15c50` et ce changement.

## Objet et périmètre

L'installeur que le gate de release installe est construit par ce gate ; celui que télécharge un utilisateur est un autre
fichier. L'essai prend le fichier publié, l'installe, l'emploie et le désinstalle sur une machine qui n'a jamais porté MORPHEUS.

- **Acteurs** : mainteneur qui qualifie une release ; GitHub Actions ; suite d'architecture.
- **Inclus** : [`published-installer-trial.yml`](../../../.github/workflows/published-installer-trial.yml),
  [`verify-published-windows-installer.ps1`](../../../scripts/verify-published-windows-installer.ps1), la ligne
  `essai installeur` d'un relevé de qualification.
- **Exclus** : les pages de l'assistant, l'archive ZIP, l'archive Linux, le serveur HTTP local et le serveur distant.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | L'essai porte sur l'installeur publié, vérifié avant d'être exécuté | téléchargé par son tag, somme et attestation d'abord ; rien n'est construit | `[EXIGENCE]` |
| R2 | L'essai se fait sur une machine sans MORPHEUS | refus avant tout téléchargement ; ni Java ni jeton dans les programmes lancés | `[EXIGENCE]` |
| R3 | L'essai couvre les deux PowerShell | un runner par interpréteur, l'édition réelle est comparée à l'édition attendue | `[EXIGENCE]` |
| R4 | L'essai exerce un usage réel | version, projet synchronisé, exigence lue par MCP, désinstallation, base inchangée | `[EXIGENCE]` |
| R5 | Le relevé de qualification nomme l'essai | ligne exigée à partir de la version qui suit 1.2.5 | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` :

- **Refus sans effet** : tag qui n'a pas la forme `vX.Y.Z`, édition de PowerShell inattendue, clé de désinstallation de MORPHEUS
  présente, répertoire `MORPHEUS` ou `Programs\MORPHEUS` dans le profil, variable `MORPHEUS_*` qui déplacerait les données, tag
  absent du dépôt. Aucun programme téléchargé n'existe encore ; seul le relevé de l'essai est écrit.
- **Vérification** : la release lue est celle du tag et n'est pas un brouillon ; l'installeur et son `.sha256` sont téléchargés ; la
  somme est comparée, puis l'attestation est vérifiée. Elle doit avoir été signée par `release.yml` de ce dépôt, sur ce tag et sur
  le commit que le tag désigne dans le dépôt local : un fichier attesté par un autre workflow, un autre tag ou un autre commit est
  refusé. Un seul écart arrête l'essai, et aucun installeur n'a été lancé.
- **Même fichier** : la somme de l'installeur est relue juste avant chaque lancement, celui du cycle de vie et celui de l'usage réel.
  Un fichier modifié depuis sa vérification n'est pas lancé.
- **Environnement** : après les refus et avant le premier programme, le script retire toute variable dont le nom évoque un jeton, un secret, un mot de
  passe ou une clé d'API, `GH_TOKEN` et `GITHUB_TOKEN` compris, les variables de Java et chaque entrée du `PATH` qui porte un
  Java. Il s'arrête si une commande `java` reste joignable. Seul `gh` reçoit le jeton ; `git`, l'installeur et MORPHEUS ne le
  reçoivent pas. L'environnement est rétabli à la fin.
- **Cycle de vie du tag** : `verify-windows-setup-lifecycle.ps1` et le projet d'exemple
  [`openspec-basic`](../../../experiments/m0/fixtures/openspec-basic) sont extraits du tag par `git archive`, pas pris dans la
  révision qui lance l'essai. Un installeur est jugé par la vérification de sa propre version.
- **Usage réel** : installation silencieuse sans répertoire nommé ; répertoire lu dans la clé de désinstallation ; version égale à
  celle du tag ; `projects add` et `sync` ; échange MCP `initialize` puis `find_requirements`, dont la réponse contient la
  première exigence du projet d'exemple, lue dans ses fichiers. Le script ferme ensuite l'entrée du serveur, qui doit s'arrêter de
  lui-même en 30 secondes, avec un code de sortie nul. Sinon l'essai échoue : un serveur encore vivant est arrêté et sa sortie
  d'erreur imprimée.
- **Désinstallation** : le répertoire du programme et la clé ont disparu ; la somme de la base et de ses fichiers voisins est égale
  avant et après.
- **Bornes** : chaque programme a la sienne, dans la table `$TimeLimits` du script. Un programme qui la dépasse est
  arrêté avec ses descendants, l'essai échoue et le relevé est écrit. Le calcul est [ci-dessous](#bornes-de-durée).
- **Relevé** : `validation-output/published-installer-trial/published-installer-trial.txt`, écrit en cas d'échec aussi, avec le
  motif ; les journaux de l'installeur sont à côté, et leur fin est imprimée en cas d'échec. Le workflow téléverse le répertoire
  dans tous les cas.
- **Paramètres d'essai** : `-UninstallRegistryKey`, `-ProfileRoot` et `-TestTimeLimits` servent aux tests du script. Le troisième est
  refusé sans les deux premiers. Donnés ensemble, sur une clé hors
  des programmes installés, ils ne laissent lancer qu'un exécutable dont le nom de produit est celui du double des tests. Ils ne
  mènent donc pas à l'essai d'un installeur réel sur une machine équipée, et le relevé dit qu'il ne qualifie rien.

### Bornes de durée

| Programme ou attente | Nombre | Borne (s) | Total (s) |
|---|---|---|---|
| `git` | 3 | 60 | 180 |
| `gh`, lecture du dépôt et de la release | 2 | 90 | 180 |
| `gh`, attestation | 1 | 90 | 90 |
| `gh`, téléchargement | 1 | 240 | 240 |
| Vérification du cycle de vie | 1 | 720 | 720 |
| Installeur | 1 | 240 | 240 |
| Commandes `morpheus` | 4 | 90 | 360 |
| Réponses du serveur MCP | 2 | 90 | 180 |
| Arrêt du serveur MCP | 1 | 30 | 30 |
| Désinstalleur | 1 | 240 | 240 |
| Disparition du programme, puis de la clé | 2 | 30 | 60 |
| **Total** | | | **2 520, soit 42 minutes** |

Le job a 52 minutes : il en reste 10 pour récupérer le dépôt, calculer les sommes, extraire l'archive, arrêter un programme bloqué et
téléverser le relevé. Ces opérations du script n'ont pas de borne propre. Le script additionne les bornes qu'il accorde et écrit
le total dans le relevé, en cas d'échec aussi : c'est alors ce qu'il avait accordé jusque-là. Un test exige que le total laisse au moins dix minutes au job.

### Ce que l'essai ne prouve pas

- **La machine** est un runner GitHub hébergé, sous un compte administrateur : ni Windows 10, ni un compte ordinaire.
- **Aucun clic** : l'installation est silencieuse ; les pages de l'assistant se relisent à la main. Aucun client IA n'est configuré
  par l'installeur publié ; la vérification du cycle de vie essaie le gestionnaire installé sur une configuration jetable.
- **Le cycle de vie du tag** ne sait que ce que sa version savait vérifier. Celui de `v1.2.5` est, octet pour octet, celui du commit
  du relevé : le tag et la branche donnent ici le même verdict. Une vérification ajoutée plus tard ne s'applique pas à un tag
  antérieur, et l'essai ne le dit pas à sa place.
- **Le profil** a déjà servi au cycle de vie quand commence l'usage réel : le programme en a disparu, `%LOCALAPPDATA%\MORPHEUS`
  peut rester.
- **La signature Authenticode** est jugée par `verify-release-provenance.ps1`.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (vue de composants, adaptation UML) | Qui exécute l'installeur, et lequel ? | Distribution et CI ; Gates et preuves | R1, R4, R5 | [ci-dessous](#qui-exécute-linstalleur-et-lequel-) |
| Activité | flowchart (activité, adaptation UML) | Par quelles étapes l'installeur publié est-il jugé ? | Distribution et CI | R1 à R5 | [ci-dessous](#par-quelles-étapes-linstalleur-publié-est-il-jugé-) |
| Déploiement | flowchart (déploiement, adaptation UML) | Sur quelles machines l'essai tourne-t-il ? | Distribution et CI | R2, R3 | [ci-dessous](#sur-quelles-machines-lessai-tourne-t-il-) |
| Contexte | C4Context (C4, contexte) | De quels services l'essai dépend-il ? | Distribution et CI | R1 | [ci-dessous](#de-quels-services-lessai-dépend-il-) |

Non applicables : séquence (la vue d'activité la remplace pour un workflow) ; classes, états, persistance, paquets (aucun code de
production) ; cas d'utilisation (un acteur, un geste).

### Qui exécute l'installeur, et lequel ?

Type : flowchart (vue de composants, adaptation UML) · Existant vérifié (`release.yml`, `published-installer-trial.yml`, scripts) ·
Exigences R1, R4, R5.

```mermaid
flowchart LR
    gate["validate-m28.ps1"]
    construit["Setup construit par le gate"]
    build["build-release.ps1"]
    publie["Setup publié"]
    prov["verify-release-provenance.ps1"]
    wf["published-installer-trial.yml"]
    essai["verify-published-windows-installer.ps1"]
    cycle["verify-windows-setup-lifecycle.ps1, au tag"]
    contrat["ReleaseGateRehearsalContractTest"]
    releve["VALIDATION_RELEASE"]
    gate -->|"installe"| construit
    build -->|"produit"| publie
    prov -->|"vérifie sans installer"| publie
    wf -->|"lance"| essai
    essai -->|"vérifie puis installe"| publie
    essai -->|"lance"| cycle
    cycle -->|"installe"| publie
    contrat -.->|"exige la ligne de l'essai"| releve
```

Seul l'essai installe le Setup publié.

### Par quelles étapes l'installeur publié est-il jugé ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`verify-published-windows-installer.ps1`) · Exigences R1 à R5.

```mermaid
flowchart TD
    d(["Lancement avec un tag"]) --> c{"Tag, interpréteur et machine conformes ?"}
    c -->|"non"| x["Échec, rien n'est exécuté"]
    c -->|"oui"| e["Extraire du tag le cycle de vie et le projet d'exemple"]
    e --> t["Télécharger installeur et somme"]
    t --> v{"Somme et attestation valides ?"}
    v -->|"non"| x
    v -->|"oui"| j["Retirer jetons et Java de l'environnement"]
    j --> l["Cycle de vie du tag"]
    l --> u["Installer par défaut, lire la version, synchroniser, interroger en MCP"]
    u --> r["Désinstaller, comparer la base"]
    r --> q{"Toutes les étapes réussies ?"}
    q -->|"oui"| p["Relevé PASS, cité par la qualification"]
    q -->|"non"| n["Relevé FAIL et journaux, release non qualifiée"]
```

L'étape qui échoue arrête l'essai ; le losange du bas résume cette sortie. Le relevé est téléversé sur toutes les branches.

### Sur quelles machines l'essai tourne-t-il ?

Type : flowchart (déploiement, adaptation UML) · Existant vérifié (matrice du job `trial`) · Exigences R2, R3.

```mermaid
flowchart LR
    rel["Release GitHub"]
    subgraph a["windows-latest neuf, PowerShell Core (pwsh)"]
        ea["Job trial, Core"]
        ia["MORPHEUS installé"]
    end
    subgraph b["windows-latest neuf, PowerShell Desktop (powershell)"]
        eb["Job trial, Desktop"]
        ib["MORPHEUS installé"]
    end
    rel -->|"installeur publié"| ea
    rel -->|"installeur publié"| eb
    ea -->|"installe, utilise, désinstalle"| ia
    eb -->|"installe, utilise, désinstalle"| ib
```

Deux machines séparées : la seconde ne profite d'aucun reste de la première, et l'échec de l'une n'arrête pas l'autre.

### De quels services l'essai dépend-il ?

Type : C4Context (C4, contexte) · Existant vérifié (`verify-published-windows-installer.ps1`) · Exigence R1.

```mermaid
C4Context
    title Essai de l'installeur publié
    Person(m, "Mainteneur", "Qualifie une release")
    System(e, "Essai de l'installeur publié", "Workflow et script du dépôt")
    System_Ext(r, "GitHub Releases", "Installeur et somme publiés")
    System_Ext(t, "Attestations GitHub", "Provenance de l'installeur")
    Rel(m, e, "Lance avec un tag, lit le relevé")
    Rel(e, r, "Télécharge", "HTTPS")
    Rel(e, t, "Vérifie", "HTTPS")
```

Ce sont les services de la qualification ; l'essai n'en ajoute aucun.

## Écarts et questions ouvertes

- **Premier essai réel (R1 à R4)** : le 2026-12-31, exécution `52937897919` sur `v1.2.5`, verte sous les deux PowerShell ; il
  éprouve le workflow et ne réécrit pas le relevé de 1.2.5. Les preuves notées « manuel, après la fusion » ci-dessous se
  constatent sur une telle exécution.
- **Durée** : 1 min 43 s (PowerShell Core) et 1 min 28 s (Desktop) à ce premier essai. La limite du job, 52 minutes, vient donc de
  la somme des limites du script (42 minutes) et des dix minutes laissées aux autres étapes, non du double de la mesure
  ([règle](workflow-job-time-limit.md)).
- **R5 reste en partie une règle de procédure** : le build lit la ligne, la revue lit le verdict et le tag de l'exécution.

## Traçabilité

Le changement est `2026-12-30-try-the-published-installer-on-a-clean-machine`. « Tests du script » désigne
[`test_published_windows_installer.py`](../../../scripts/tests/test_published_windows_installer.py), exécuté sous les deux PowerShell.

| Exigence | Scénario | Conception ou diagramme | Preuve |
|---|---|---|---|
| R1 | Release publiée | composants, activité ; D1, D2 | tests du script, `test_a_published_installer_goes_through_the_whole_trial` (installeur factice) ; installeur réel **manuel**, après la fusion |
| R1 | Somme différente | activité ; D2 | `test_another_checksum_is_refused_with_both`, `test_a_checksum_file_that_holds_no_checksum_is_refused`, `test_a_setup_altered_after_its_verification_is_not_launched` ; attestation d'un autre tag ou d'un autre commit : `test_a_refused_attestation_is_refused` |
| R1 | Tag mal formé | activité | `test_a_malformed_tag_is_refused_with_the_expected_form` ; release absente : `test_an_absent_release_is_refused` |
| R2 | Machine déjà équipée | activité ; D1 | `test_a_machine_where_morpheus_is_registered_is_refused_and_left_alone`, `test_a_profile_that_holds_a_directory_of_morpheus_is_refused_and_left_alone`, `test_test_locations_launch_nothing_but_the_double` |
| R2 | Runner qui fournit un JDK | activité | `test_no_launched_program_receives_java_or_a_credential` ; runtime embarqué réel **manuel**, après la fusion |
| R3 | Installeur lancé depuis PowerShell 7 | déploiement ; D3 | matrice tenue par [`PublishedInstallerTrialContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m20/PublishedInstallerTrialContractTest.java) ; exécution réelle **manuelle**, après la fusion |
| R3 | Interpréteur inattendu | activité ; D3 | `test_an_unexpected_interpreter_is_refused_with_both_versions` |
| R4 | Parcours complet | activité ; D4 | `test_a_published_installer_goes_through_the_whole_trial`, et un refus par étape : `test_an_answer_without_the_requirement_is_refused`, `test_a_utf8_console_adds_no_byte_to_the_first_message`, `test_a_server_that_fails_after_its_answers_is_refused`, `test_a_server_that_outlives_its_input_is_stopped_and_refused`, `test_a_changed_database_is_refused`, `test_a_program_left_behind_is_refused`, `test_a_registration_left_behind_is_refused` ; parcours réel **manuel**, après la fusion |
| R4 | Version différente du tag | activité | `test_another_version_is_refused_with_both` |
| R5 | Relevé sans essai | composants ; D5 | [`ReleaseGateRehearsalContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m20/ReleaseGateRehearsalContractTest.java)`#aRecordThatDoesNotNameItsTrialIsRefusedAndNamed` |
| R5 | Relevé antérieur | D5 | même méthode ; `#aQualificationRecordNamesTheTrialOfThePublishedInstaller` lit les relevés du dépôt |

## Sources

- Procédure : [`RELEASE_QUALIFICATION.md`](../../project/validation/RELEASE_QUALIFICATION.md#essayer-linstalleur-publié).
- Pages liées : [`release-gate-rehearsal.md`](release-gate-rehearsal.md), [`workflow-job-time-limit.md`](workflow-job-time-limit.md),
  [`release-attestation-isolation.md`](release-attestation-isolation.md),
  [`installer-program-data-separation.md`](installer-program-data-separation.md).
