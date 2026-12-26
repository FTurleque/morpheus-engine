# Validation de la release MORPHEUS 1.2.5

Relevé daté de la qualification publique de `v1.2.5`, établi selon
[`RELEASE_QUALIFICATION.md`](RELEASE_QUALIFICATION.md).

```text
tag                 v1.2.5
commit              109464f8ccdede3015cc767f18638d20aecc3a33
répétition          run 51995390658
commit répété       109464f8ccdede3015cc767f18638d20aecc3a33
pull request        PR #727, commit ci-dessus sur main
release workflow    run 52002833638 : signed-provenance (linux-x64) success, signed-provenance (windows-x64) success,
                    attest release assets success, publish immutable GitHub release success
publication         2026-12-26T20:50:44Z
qualification       2026-12-26, depuis le poste du mainteneur (Windows 10), hors runner
```

## Chemin parcouru avant le tag

- Sur le commit tagué : CI Linux et Windows, SonarQube, CodeQL et Security verts.
- Lane nocturne complète lancée à la demande sur le commit tagué (run 51995390658), verte à la première tentative : les
  trois tâches « Release rehearsal » (Linux, Windows, noms d'assets attendus) et les validateurs.
- La lane nocturne précédente (run 51892030709, commit `5f7ddb09b`) a échoué sous Windows sur un seul test,
  `RemoteSchedulerAvailabilityUnderSqliteWaitTest`, dans la répétition et dans `r3`. La cause est un défaut du serveur
  distant, décrit ci-dessous ; l'installeur n'est pas en cause.

Les sorties ci-dessous sont reproduites telles quelles, à une exception : le chemin du répertoire de travail temporaire
est abrégé (`...`) sur la ligne `Workdir`.

## Sortie de `scripts\verify-release-provenance.ps1 -Tag v1.2.5`

Windows PowerShell 5.1, `C:\Windows\System32` en tête du `PATH`.

```text
MORPHEUS release qualification
Tag:     v1.2.5
Version: 1.2.5
Workdir: .../scratchpad/q-ps

From https://github.com/FTurleque/morpheus-engine
 * branch                main       -> FETCH_HEAD
tag reachable from main (109464f8ccdede3015cc767f18638d20aecc3a33): PASS
published asset set (12 assets): PASS
published checksums (4 verified): PASS
release manifests: PASS
public provenance (4 artifacts): PASS
preserved attestation bundles: PASS
published inventory (33 components, both archives covered): PASS
Embedded runtime binaries (reported, not judged): 62 signed, 0 unsigned
  UNSIGNED: MORPHEUS-1.2.5-windows-x64-setup.exe carries no embedded Authenticode signature
  UNSIGNED: morpheus.exe carries no embedded Authenticode signature
AUTHENTICODE_NOT_REQUIRED_YET: no signing baseline is declared; 2 Windows binaries of v1.2.5 carry no signature

RELEASE QUALIFICATION PASS: v1.2.5 @ 109464f8ccdede3015cc767f18638d20aecc3a33
Record this output in docs/project/validation/VALIDATION_RELEASE_<version>.md before closing issue #185.
```

## Sortie de `bash scripts/verify-release-provenance.sh v1.2.5`

Cette variante termine toujours par `INCOMPLETE` : elle ne vérifie pas la signature Authenticode, que la variante Windows
ci-dessus a jugée. Elle lit le manifeste Windows publié, qui ne porte pas de BOM.

```text
MORPHEUS release qualification
Tag:     v1.2.5
Version: 1.2.5
Workdir: .../scratchpad/q-sh

tag reachable from main (109464f8ccdede3015cc767f18638d20aecc3a33): PASS
assets: 12 published, all expected
published asset set: PASS
published checksums (4 verified): PASS
manifests: ['linux-x64', 'windows-x64'] agree on version, tag and commit
release manifests: PASS
public provenance (4 artifacts): PASS
preserved attestation bundles: PASS
inventory: 33 components, both archives covered
published inventory: PASS
  MORPHEUS-1.2.5-windows-x64-setup.exe: the manifest states unsigned
  morpheus-1.2.5-windows-x64.zip: the manifest states unsigned
  signing baseline: none declared
AUTHENTICODE_NOT_VERIFIED_ON_THIS_PLATFORM: the Authenticode signature of the Windows binaries was not verified by this variant; only scripts\verify-release-provenance.ps1, run on Windows, verifies it

RELEASE QUALIFICATION INCOMPLETE: v1.2.5 @ 109464f8ccdede3015cc767f18638d20aecc3a33 -- every check of this variant passed, the Authenticode signature was not verified on this platform
Record this output with the Windows variant's in docs/project/validation/VALIDATION_RELEASE_<version>.md before closing issue #185.
```

## Défaut connu de cette release

Le serveur distant peut cesser de répondre pendant une écriture lente de son journal d'accès : les requêtes qui attendent
le journal gardent les fils porteurs, en nombre égal à celui des processeurs. Mesuré sur des runners Windows, jusqu'à
3,1 s. Le serveur local, la CLI et le serveur MCP n'écrivent pas ce journal. Le code concerné est celui de 1.2.4. La PR #728
le corrige pour la version suivante.

## Ce que ce relevé ne couvre pas

- L'installation de l'installeur publié sur une machine propre : le gate M28 du workflow a exercé l'installeur construit
  sur le commit tagué, pas l'asset téléchargé.
- La signature d'éditeur : les binaires Windows de MORPHEUS ne sont pas signés, et aucune version de base n'est déclarée.
- `immutable` vaut `false` dans la réponse de l'API pour cette release : la protection d'immuabilité de GitHub n'est pas
  activée sur le dépôt. Le workflow refuse néanmoins d'écraser une release existante.
