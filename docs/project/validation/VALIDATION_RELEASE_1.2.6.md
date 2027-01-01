# Validation de la release MORPHEUS 1.2.6

Relevé daté de la qualification publique de `v1.2.6`, établi selon
[`RELEASE_QUALIFICATION.md`](RELEASE_QUALIFICATION.md).

```text
tag                 v1.2.6
commit              7855a853f36cd765e49e6de03d8dbed32c6269dd
répétition          run 53060898069, tentative 1
reprise             aucune
commit répété       7855a853f36cd765e49e6de03d8dbed32c6269dd
essai installeur    run 53072971613
pull request        PR #742, commit ci-dessus sur main
release workflow    run 53067944042 : signed-provenance (linux-x64) success, signed-provenance (windows-x64) success,
                    attest release assets success, publish immutable GitHub release success
publication         2027-01-01T02:00:08Z
qualification       2027-01-01, depuis le poste du mainteneur (Windows 10), hors runner
```

## Chemin parcouru avant le tag

- Sur le commit tagué : CI Linux et Windows, SonarQube, CodeQL et Security verts.
- Lane nocturne complète lancée à la demande sur le commit tagué (run 53060898069), verte à la première tentative : les
  trois tâches « Release rehearsal » (Linux, Windows, noms d'assets attendus), les validateurs et les budgets M19.

## Essai de l'installeur publié

L'exécution 53072971613 de `published-installer-trial.yml` a essayé l'asset téléchargé de `v1.2.6`,
`MORPHEUS-1.2.6-windows-x64-setup.exe`, sha256 `0fa3d6482af5aa3de657abdba58d47ee3a5b827f3f8637ca793f633493ef95f9`.
Les deux jobs, `Published installer (PowerShell Core)` et `Published installer (PowerShell Desktop)`, sur
Windows NT 10.0.26100.0, donnent les mêmes étapes et finissent par `result PASS` :

```text
checksum=PASS attestation=PASS lifecycle=PASS installation=PASS version=PASS
synchronization=PASS mcp=PASS uninstallation=PASS database=PASS
result              PASS
PUBLISHED INSTALLER TRIAL PASS: v1.2.6
```

Les sorties ci-dessous sont reproduites telles quelles, à une exception : le chemin du répertoire de travail temporaire
est abrégé (`...`) sur la ligne `Workdir`.

## Sortie de `scripts\verify-release-provenance.ps1 -Tag v1.2.6`

Windows PowerShell 5.1, `C:\Windows\System32` en tête du `PATH`.

```text
MORPHEUS release qualification
Tag:     v1.2.6
Version: 1.2.6
Workdir: .../scratchpad/q126

From https://github.com/FTurleque/morpheus-engine
 * branch                main       -> FETCH_HEAD
tag reachable from main (7855a853f36cd765e49e6de03d8dbed32c6269dd): PASS
published asset set (12 assets): PASS
published checksums (4 verified): PASS
release manifests: PASS
public provenance (4 artifacts): PASS
preserved attestation bundles: PASS
published inventory (33 components, both archives covered): PASS
Embedded runtime binaries (reported, not judged): 62 signed, 0 unsigned
  UNSIGNED: MORPHEUS-1.2.6-windows-x64-setup.exe carries no embedded Authenticode signature
  UNSIGNED: morpheus.exe carries no embedded Authenticode signature
AUTHENTICODE_NOT_REQUIRED_YET: no signing baseline is declared; 2 Windows binaries of v1.2.6 carry no signature

RELEASE QUALIFICATION PASS: v1.2.6 @ 7855a853f36cd765e49e6de03d8dbed32c6269dd
Record this output in docs/project/validation/VALIDATION_RELEASE_<version>.md before closing issue #185.
```

## Sortie de `bash scripts/verify-release-provenance.sh v1.2.6`

Cette variante termine toujours par `INCOMPLETE` : elle ne vérifie pas la signature Authenticode, que la variante Windows
ci-dessus a jugée.

```text
MORPHEUS release qualification
Tag:     v1.2.6
Version: 1.2.6
Workdir: .../scratchpad/q126sh

tag reachable from main (7855a853f36cd765e49e6de03d8dbed32c6269dd): PASS
assets: 12 published, all expected
published asset set: PASS
published checksums (4 verified): PASS
manifests: ['linux-x64', 'windows-x64'] agree on version, tag and commit
release manifests: PASS
public provenance (4 artifacts): PASS
preserved attestation bundles: PASS
inventory: 33 components, both archives covered
published inventory: PASS
  MORPHEUS-1.2.6-windows-x64-setup.exe: the manifest states unsigned
  morpheus-1.2.6-windows-x64.zip: the manifest states unsigned
  signing baseline: none declared
AUTHENTICODE_NOT_VERIFIED_ON_THIS_PLATFORM: the Authenticode signature of the Windows binaries was not verified by this variant; only scripts\verify-release-provenance.ps1, run on Windows, verifies it

RELEASE QUALIFICATION INCOMPLETE: v1.2.6 @ 7855a853f36cd765e49e6de03d8dbed32c6269dd -- every check of this variant passed, the Authenticode signature was not verified on this platform
Record this output with the Windows variant's in docs/project/validation/VALIDATION_RELEASE_<version>.md before closing issue #185.
```

## Ce que ce relevé ne couvre pas

- Les limites de l'essai de l'installeur publié, dites par
  [sa page](../../developer/specifications/published-installer-trial.md#ce-que-lessai-ne-prouve-pas) : runner hébergé sous un
  compte administrateur, installation silencieuse, aucun client IA configuré.
- La mise à jour réelle d'une installation 1.2.5 vers 1.2.6 : l'essai installe sur une machine neuve.
- La signature d'éditeur : les binaires Windows de MORPHEUS ne sont pas signés, et aucune version de base n'est déclarée.
- `immutable` vaut `false` dans la réponse de l'API pour cette release : la protection d'immuabilité de GitHub n'est pas
  activée sur le dépôt. Le workflow refuse néanmoins d'écraser une release existante.
