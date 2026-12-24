# Attestation de release dans un job sans code du dépôt (`release-attestation-isolation`)

Spec de référence : [`openspec/specs/release-attestation-isolation/spec.md`](../../../openspec/specs/release-attestation-isolation/spec.md)
· Relevé du 2026-12-15 sur `6d062450`.
· Vues relevées le 2026-12-24 sur `9edf499a`.

## Objet et périmètre

Seul un job qui n'exécute aucun code du dépôt peut obtenir un jeton OIDC et signer la provenance d'une release. Les
jobs qui construisent (`distribution/build-release.*`, `scripts/validate-m28.ps1`) ne portent que `contents: read` ; le
job `attest` télécharge leurs octets, les atteste et publie les paquets d'attestation que `publish` joint à la release.

- **Acteurs** : mainteneur qui publie un tag `vX.Y.Z` ; auteur d'un changement de `release.yml` ; build.
- **Inclus** : `.github/workflows/release.yml`, ses jobs et leurs permissions.
- **Exclus** : la vérification publique d'une release (`scripts/verify-release-provenance.*`), l'ensemble des actifs
  attendus (`release-component-disclosure`), la signature Authenticode.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Seul un job qui n'exécute aucun code du dépôt DOIT porter les permissions d'attestation | un job qui porte `id-token: write` ou `attestations: write` n'a ni `run:` ni `actions/checkout` ; aucune de ces permissions au niveau global ; au moins un job d'attestation | `[EXIGENCE]` |
| R2 | Le job d'attestation DOIT attester les octets téléversés par le build | téléchargement par `actions/download-artifact` avec `digest-mismatch: error` ; paquets publiés avec la release ; `publish` attend `attest` | `[EXIGENCE]` |

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` ([`AuditHardeningWorkflowContractTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m21/AuditHardeningWorkflowContractTest.java)`#onlyAJobThatRunsNoRepositoryCodeHoldsTheAttestationPermissions`) :

- **R1** : le test découpe `release.yml` en jobs, refuse `id-token: write` et `attestations: write` dans le bloc
  `permissions` de premier niveau, et pour chaque job qui porte l'une des deux refuse toute étape `run:` et tout
  `actions/checkout`. Il échoue quand aucun job ne porte la permission d'attestation. Le refus nomme le job et l'étape.
- **R2** : le job `attest` (`ubuntu-latest`, `needs: [linux-release, windows-release]`) télécharge `release-*` avec
  `digest-mismatch: error`, atteste l'archive Linux et l'inventaire CycloneDX, puis le zip et l'installeur Windows, et
  téléverse un artefact `attestation-linux-x64` et un `attestation-windows-x64`. Le job `publish` en dépend, les
  télécharge avec le même contrôle de digest, exige un paquet non vide par plateforme et le copie sous le nom attendu
  (`morpheus-<version>-<plateforme>.attestation.jsonl`) avant de publier. La liste des actifs attendus de `publish` ne
  change pas : `ReleaseQualificationContractTest` la compare à celle des deux scripts de qualification.
- Le job `attest` ne restaure aucun cache et ne lance aucun script : il n'exécute que des actions épinglées par SHA.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Séquence | sequenceDiagram (UML, séquence) | Quel job détient quel droit, et que reçoit-il ? | Distribution et CI | R1, R2 | [ci-dessous](#quel-job-détient-quel-droit-et-que-reçoit-il-) |
| Activité | flowchart (activité, adaptation UML) | Comment le contrat juge-t-il un job de `release.yml` ? | Gates et preuves ; Distribution et CI | R1, R2 | [ci-dessous](#comment-le-contrat-juge-t-il-un-job-de-releaseyml-) |

Non applicables : composants (les quatre jobs sont les participants de la séquence) ; classes (aucun type de production) ; états (un artefact est conforme ou non, branche `alt` de la séquence) ; persistance (aucune table) ; paquets (aucune frontière de module) ; cas d'utilisation (seul acteur : le mainteneur qui pousse un tag) ; déploiement (les jobs tournent sur des runners hébergés, sans processus MORPHEUS ; la distribution est dans [arc42 §7.6](../../architecture/arc42/07-vue-deploiement.md#76-distribution-et-release)) ; contexte (GitHub est la plateforme du workflow, non un système que MORPHEUS appelle).

### Quel job détient quel droit, et que reçoit-il ?

Type : sequenceDiagram (UML, séquence) · Existant vérifié (`.github/workflows/release.yml`) · Exigences R1, R2.

```mermaid
sequenceDiagram
    participant L as linux-release (contents: read)
    participant W as windows-release (contents: read)
    participant S as stockage d'artefacts de l'exécution
    participant A as attest (id-token, attestations: write)
    participant P as publish (contents: write)
    L->>S: upload release-linux-x64
    W->>S: upload release-windows-x64
    A->>S: download-artifact, digest-mismatch: error
    alt digest différent
        S-->>A: échec, aucune attestation
        Note over P: non lancé, needs attest
    else digest conforme
        A->>A: actions/attest sur les fichiers téléchargés
        A->>S: upload attestation-linux-x64 et attestation-windows-x64
        P->>S: download release-* et attestation-*, digest-mismatch: error
        P->>P: un paquet non vide par plateforme, copié sous son nom attendu
        P->>P: refus d'une release déjà publiée, contrôle des actifs, gh release create
    end
```

Le droit de signer et le code du dépôt ne se croisent jamais : les deux jobs de construction exécutent les scripts sans jeton OIDC,
`attest` porte le jeton sans `run:` ni checkout. `publish` dépend des trois autres jobs : un digest différent arrête la chaîne
avant toute publication.

### Comment le contrat juge-t-il un job de `release.yml` ?

Type : flowchart (activité, adaptation UML) · Existant vérifié (`#onlyAJobThatRunsNoRepositoryCodeHoldsTheAttestationPermissions`) · Exigences R1, R2.

```mermaid
flowchart TD
    T{"id-token ou attestations: write<br/>avant la clé jobs ?"} -- "oui" --> X1["Échec : permission au premier niveau"]
    T -- "non" --> J{"Pour chaque job :<br/>porte une permission d'attestation ?"}
    J -- "non" --> I["Hors règle"]
    J -- "oui" --> C{"Étape run ou actions/checkout ?"}
    C -- "oui" --> X2["Faute : job et étape"]
    C -- "non" --> D{"Au moins un actions/download-artifact ?"}
    D -- "non" --> X3["Faute : downloads nothing<br/>the build job uploaded"]
    D -- "oui" --> M{"digest-mismatch: error<br/>sur chaque téléchargement ?"}
    M -- "non" --> X4["Faute : job et étape"]
    M -- "oui" --> P{"publish attend ce job (needs) ?"}
    P -- "non" --> X5["Échec : publish must wait"]
    P -- "oui" --> OK["Contrat tenu"]
    J -. "aucun job d'attestation" .-> X6["Échec : a release must<br/>publish its attestations"]
```

Les fautes d'un job sont accumulées et rendues ensemble, avec le nom de l'étape. Le contrôle est textuel : il lit les droits
écrits dans le workflow, pas les droits accordés par GitHub à l'exécution. Le contrôle de digest de `publish` n'est pas lu par
cette méthode, qui ne juge que les jobs d'attestation.

## Écarts et questions ouvertes

- `[EXISTANT VÉRIFIÉ]` **Digest à la publication** : `publish` télécharge aussi avec `digest-mismatch: error`, mais cette méthode
  n'exige ce réglage que des jobs qui portent une permission d'attestation, comme l'écrit R2.
- **Preuve manquante (R2, « Une release vérifie publiquement »)** : le workflow n'a pas été rejoué sur un tag ; la preuve
  est la première release qui suit, relue par `scripts/verify-release-provenance.sh` ou `.ps1` selon l'étape de la
  [procédure de qualification](../../project/validation/RELEASE_QUALIFICATION.md#après-chaque-publication--vérifier-lattestation-de-chaque-artefact).
- `[EXISTANT VÉRIFIÉ]` **Noms des sujets** : `actions/attest` reçoit des motifs (`release-assets/morpheus-*-linux-x64.tar.gz`…)
  parce que la version n'est connue que d'un script ; le test ne vérifie pas que chaque motif désigne un fichier.

## Traçabilité

| Exigence | Scénario | Conception ou diagramme | Changement | Preuve |
|---|---|---|---|---|
| R1 | Les jobs de construction ne peuvent pas obtenir de jeton OIDC | séquence | archive `2026-12-16-attest-release-artifacts-in-a-job-that-runs-no-repository-code` | `AuditHardeningWorkflowContractTest#onlyAJobThatRunsNoRepositoryCodeHoldsTheAttestationPermissions` (rouge sur l'arbre précédent, nommant `linux-release` et `windows-release`) |
| R1 | Une étape de build ajoutée au job d'attestation fait échouer le build | organigramme du contrat | idem | idem (violation plantée : une étape `run:` dans `attest`) |
| R1 | Une permission déclarée au niveau du workflow fait échouer le build | idem | idem | idem (violation plantée : `id-token: write` au niveau global) |
| R1 | Le contrôle a trouvé un job d'attestation | idem | idem | idem |
| R2 | Une release vérifie publiquement | séquence | idem | **Preuve manquante** ; voir Écarts |
| R2 | Un artefact altéré entre deux jobs n'est pas attesté | idem | idem | idem (violation plantée : `digest-mismatch: ignore` sur le téléchargement) ; l'échec du téléchargement lui-même est celui d'`actions/download-artifact` |
| R2 | Un téléchargement sans contrôle de digest fait échouer le build | organigramme du contrat | idem | idem |
| R2 | `publish` attend `attest` | idem | idem | idem (violation plantée : `needs` sans `attest`) |

## Sources

- Règle de dépôt : `.claude/rules/security.md` (chaîne d'approvisionnement CI).
- Pages liées : [`../BUILD_AND_TEST.md`](../BUILD_AND_TEST.md), [`../PRODUCTION_INTEGRITY.md`](../PRODUCTION_INTEGRITY.md).
