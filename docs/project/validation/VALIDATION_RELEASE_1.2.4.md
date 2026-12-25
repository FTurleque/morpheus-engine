# Validation de la release MORPHEUS 1.2.4

Relevé daté de la qualification publique de `v1.2.4`, établi selon
[`RELEASE_QUALIFICATION.md`](RELEASE_QUALIFICATION.md). C'est la première release dont les artefacts sont attestés par le
job `attest`.

```text
tag                 v1.2.4
commit              97e5a39abc74b4dda1bb9946c71c62d9beddd5a1
pull request        PR #718, commit ci-dessus sur main
release workflow    run 51699868367 : signed-provenance (linux-x64) success, signed-provenance (windows-x64) success,
                    attest release assets success, publish immutable GitHub release success
publication         2026-12-25T01:43:44Z
qualification       2026-12-25, depuis le poste du mainteneur (Windows 10), hors runner
```

## Chemin parcouru avant le tag

- Les tags `v1.2.2` et `v1.2.3` n'ont produit aucune release : le gate M28 du workflow a refusé l'installeur Windows
  ([`PRODUCT_VERSION.md`](../../developer/PRODUCT_VERSION.md)).
- Sur le commit tagué : CI Linux et Windows, SonarQube (run 51686804614), CodeQL (run 51686804703) et Security
  (run 51686804677) verts.
- Lane nocturne complète (run 51686824740), répétition de la release comprise, verte à la seconde tentative. À la
  première, trois validateurs ont échoué : `m23` Linux sur un refus de Maven Central (HTTP 429), `m26` Windows sur une
  machine perdue par GitHub, `r3` Windows sur des processus que Windows n'a pas pu démarrer (code `0xC0000142`), étapes
  GitHub suivantes comprises. Les trois ont été relancés sans changement de code et sont verts.

Les sorties ci-dessous sont reproduites telles quelles, à une exception : le chemin du répertoire de travail temporaire
est abrégé (`...`) sur la ligne `Workdir`.

## Sortie de `scripts\verify-release-provenance.ps1 -Tag v1.2.4`

Windows PowerShell 5.1, `C:\Windows\System32` en tête du `PATH`.

```text
MORPHEUS release qualification
Tag:     v1.2.4
Version: 1.2.4
Workdir: .../scratchpad/q-ps

From https://github.com/FTurleque/morpheus-engine
 * branch                main       -> FETCH_HEAD
tag reachable from main (97e5a39abc74b4dda1bb9946c71c62d9beddd5a1): PASS
published asset set (12 assets): PASS
published checksums (4 verified): PASS
release manifests: PASS
public provenance (4 artifacts): PASS
preserved attestation bundles: PASS
published inventory (33 components, both archives covered): PASS
Embedded runtime binaries (reported, not judged): 62 signed, 0 unsigned
  UNSIGNED: MORPHEUS-1.2.4-windows-x64-setup.exe carries no embedded Authenticode signature
  UNSIGNED: morpheus.exe carries no embedded Authenticode signature
AUTHENTICODE_NOT_REQUIRED_YET: no signing baseline is declared; 2 Windows binaries of v1.2.4 carry no signature

RELEASE QUALIFICATION PASS: v1.2.4 @ 97e5a39abc74b4dda1bb9946c71c62d9beddd5a1
Record this output in docs/project/validation/VALIDATION_RELEASE_<version>.md before closing issue #185.
```

## Sortie de `bash scripts/verify-release-provenance.sh v1.2.4`

Avec la lecture corrigée décrite dans « Écart rencontré ». Cette variante termine toujours par `INCOMPLETE` : elle ne
vérifie pas la signature Authenticode, que la variante Windows ci-dessus a jugée.

```text
MORPHEUS release qualification
Tag:     v1.2.4
Version: 1.2.4
Workdir: .../scratchpad/q-sh

tag reachable from main (97e5a39abc74b4dda1bb9946c71c62d9beddd5a1): PASS
assets: 12 published, all expected
published asset set: PASS
published checksums (4 verified): PASS
manifests: ['linux-x64', 'windows-x64'] agree on version, tag and commit
release manifests: PASS
public provenance (4 artifacts): PASS
preserved attestation bundles: PASS
inventory: 33 components, both archives covered
published inventory: PASS
  MORPHEUS-1.2.4-windows-x64-setup.exe: the manifest states unsigned
  morpheus-1.2.4-windows-x64.zip: the manifest states unsigned
  signing baseline: none declared
AUTHENTICODE_NOT_VERIFIED_ON_THIS_PLATFORM: the Authenticode signature of the Windows binaries was not verified by this variant; only scripts\verify-release-provenance.ps1, run on Windows, verifies it

RELEASE QUALIFICATION INCOMPLETE: v1.2.4 @ 97e5a39abc74b4dda1bb9946c71c62d9beddd5a1 -- every check of this variant passed, the Authenticode signature was not verified on this platform
Record this output with the Windows variant's in docs/project/validation/VALIDATION_RELEASE_<version>.md before closing issue #185.
```

## Écart rencontré : le manifeste Windows porte un BOM

La variante shell du commit tagué refuse la release au contrôle 4 (`Unexpected UTF-8 BOM`). Le fichier
`morpheus-1.2.4-windows-x64-release-manifest.json` commence par les octets `EF BB BF` : le build Windows de `v1.2.4`
s'exécute sous Windows PowerShell 5.1, où `Set-Content -Encoding utf8` écrit cette marque. La répétition ne lance pas
la variante shell sur le manifeste Windows et ne l'a donc pas vu.

- Le contenu du manifeste est exact : version, tag, commit, tailles et empreintes concordent dans les deux variantes.
- Aucun autre asset texte ni aucun fichier de l'archive Windows ne porte cette marque, et aucun programme installé ne lit
  le manifeste.
- L'asset publié n'est pas remplacé. La variante shell lit un manifeste avec ou sans marque, et
  `distribution/build-release.ps1` l'écrit sans, ce que tient `ReleaseQualificationContractTest`.

## Ce que ce relevé ne couvre pas

- L'installation de l'installeur publié sur une machine propre : le gate M28 du workflow a exercé l'installeur construit
  sur le commit tagué, pas l'asset téléchargé.
- L'installeur complet lancé depuis PowerShell 7 : la CI le lance sous Windows PowerShell 5.1, et seul le script
  d'installation est exercé avec les modules de PowerShell 7 (`scripts/verify-windows-transactional-upgrade.ps1`).
- La signature d'éditeur : les binaires Windows de MORPHEUS ne sont pas signés, et aucune version de base n'est déclarée.
- `immutable` vaut `false` dans la réponse de l'API pour cette release : la protection d'immuabilité de GitHub n'est pas
  activée sur le dépôt. Le workflow refuse néanmoins d'écraser une release existante.
