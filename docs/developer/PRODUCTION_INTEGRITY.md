# Production Integrity — M21

M21 transforme les garanties de production de MORPHEUS 1.x en gates durables et reproductibles.

## Autorités

```text
Build/version          pom.xml + ProductMetadata
Public surfaces        contracts/public-surfaces.tsv
Architecture           morpheus-architecture-tests
Release packaging      distribution/** + .github/workflows/release.yml
M21 gate               config/m21-quality-ratchets.properties + scripts/validate-m21.*
CI durable             .github/workflows/ci.yml
SCA durable            .github/workflows/security.yml
SAST durable           .github/workflows/codeql.yml
Preuve finale          docs/project/validation/VALIDATION_M21.md
```

La documentation humaine explique ces contrats ; elle ne doit pas devenir une deuxième source normative divergente.

## Quality gates M21

Baseline active :

```text
Tests written      >= 3801 PASS
Tests generated    >= 1872 PASS
Architecture       >= 1141 PASS
Reactor            18/18 SUCCESS
Windows            PASS
Linux              PASS
JaCoCo aggregate lines      >= 92.9 %
JaCoCo aggregate branches   >= 81.4 %
JaCoCo per-module lines     >= 91.4 %
JaCoCo per-module branches  >= 78.3 %
Changed lines       >= 80 %
Changed branches    >= 70 %
```

Chaque échelle borne ses propres ratchets par une baseline qualifiée enregistrée dans le gate qui la mesure : `CoverageQualityGateTest` pour l'échelle par module, `AggregateCoverageGateTest` pour l'échelle agrégée. Les seuils de `config/m21-quality-ratchets.properties` restent volontairement légèrement sous la baseline de leur propre échelle afin de former des ratchets stables, et chaque gate refuse un ratchet qui dépasserait la sienne. La qualification de la PR #187 sur `75768168ce552d97ede15a5fe4aa3979993ee108` (871 tests, 269 tests d’architecture, 51,3447 % de lignes sous Linux, 51,3530 % sous Windows, 43,9379 % de branches) est conservée comme trace d’audit et ne décrit plus les seuils actifs. Le changed-code gate complète les lignes par les branches situées sur les lignes exécutables modifiées.

Les ratchets durables sont définis une seule fois dans `config/m21-quality-ratchets.properties` : les ratchets de présence (`testsMinimum`, `generatedTestsMinimum`, `architectureTestsMinimum`), puis une paire de couverture par échelle (`aggregate*`, `perModule*`) ; le même fichier porte les deux maxima du crédit emprunté (`borrowed*CreditMaximum`), qui ne sont pas des ratchets de couverture. Les validateurs Linux/Windows concluent sur l'échelle agrégée et refusent une preuve produite sur l'autre ; chaque gate lit uniquement la paire de clés de l'échelle qu'il mesure.

## Reproducible-build hygiene

Le build fixe `project.build.outputTimestamp`, centralise les versions de plugins structurants et écrit les métadonnées de version dans les manifests JAR. Maven Enforcer impose Maven `>= 3.9.16` et `< 4.0.0`, la ligne JDK **21 uniquement** (`>= 21` et `< 22`) ainsi que la convergence des dépendances transitives. Une release reste construite à partir d’un ref/tag exact conformément au contrat M20.

Les métadonnées de release ne sont pas un état métier :

```text
release metadata != runtime business state
```

## Frontière HTTP des corps de requête

Les routes HTTP étendues lisent leur corps par le décodeur du serveur, `MorpheusHttpRequestDecoder`, qui passe par `HttpRequestBodyReader` puis `TimedBoundedInputReader` : c'est la frontière HTTP principale elle-même, pas une copie de sa politique.

```text
request body max size     65 536 bytes
request body read timeout 15 seconds
```

Les contextes Query/Saved Views/Export, Policy, Policy Management et Reasoning n'effectuent aucune lecture directe sur `HttpExchange.getRequestBody()`. Cette règle empêche un client local lent ou défaillant de conserver indéfiniment une lecture de body ouverte et est verrouillée par un contrat de repository.

## Supply chain et provenance de release

Le build M21 génère un SBOM CycloneDX JSON/XML et une provenance de build explicite. Les builders de release produisent également des checksums SHA-256.

Le workflow `MORPHEUS Release` ajoute une preuve d'origine authentifiée pour les releases futures :

- déclenchement uniquement sur tag `vX.Y.Z` ;
- tag obligatoirement atteignable depuis `main` ;
- build depuis le SHA exact du tag ;
- attestation GitHub via OIDC avec `actions/attest` pinné par SHA, dans un job dédié qui n'exécute aucun code du dépôt ;
- bundle d'attestation conservé avec les assets ;
- refus d'écraser une GitHub Release déjà publiée.

Politique de confiance :

```text
checksum          -> intégrité par rapport à une valeur attendue
SBOM              -> composition logicielle
build provenance  -> traçabilité du build
GitHub attestation -> preuve d'origine liée au workflow et au commit
```

Un checksum publié à côté d'un artefact ne suffit donc plus comme seule preuve de confiance pour les nouvelles releases produites par ce workflow.

Le workflow `MORPHEUS Security` complète ce contrôle par OWASP Dependency-Check. Le chemin `pull_request` n’injecte aucun secret NVD dans le code de la PR ; la clé NVD est réservée aux événements de confiance. La base trusted est rafraîchie quotidiennement et un cache PR âgé de plus de 72 h est refusé. `MORPHEUS CodeQL` fournit en plus un SAST Java versionné avec actions pinnées par SHA et requêtes `security-extended`.

## Releases Windows non signées

L'installeur, le désinstalleur qu'il déploie et le lanceur `morpheus.exe` sont publiés **sans signature Authenticode**.
Windows les présente comme venant d'un éditeur inconnu et SmartScreen peut avertir. Le mainteneur a accepté ce risque,
suivi par RT-14 dans le [registre des risques](../architecture/risks/register.md).

| Option | Pourquoi |
|---|---|
| Certificat gratuit pour l'open source (SignPath Foundation) | exclue : elle exige une licence approuvée par l'OSI, et celle de MORPHEUS est propriétaire |
| Certificat payant OV ou EV | exclue : coût récurrent, titulaire personne physique, clé à tenir hors du runner hébergé |
| Publier sans signature, avec deux preuves d'origine | **retenue** : somme SHA-256 et attestation de provenance GitHub avec chaque binaire |

Règles en vigueur :

1. Aucune release Windows n'est signée tant qu'aucun certificat de signature de code sans coût n'est accessible à
   MORPHEUS. Aucun certificat payant n'est pris.
2. Chaque binaire publié porte sa somme SHA-256 et son attestation GitHub.
   [`docs/user/INSTALLATION.md`](../user/INSTALLATION.md) annonce l'avertissement de Windows et donne la commande
   `gh attestation verify`. Aucune de ces preuves ne remplace une signature pour Windows : SmartScreen ne les lit pas.
3. Le mécanisme de signature reste en place, inactif. `release.yml` construit dans l'état `none`, les trois champs de
   `distribution/windows/authenticode-signing.properties` restent vides, et la branche `release` de
   `distribution/windows/sign-windows-binary.ps1` échoue tant qu'ils le sont. La lane nocturne exerce ce chemin avec une
   identité auto-signée jetable.

**Condition de réouverture.** Un certificat sans coût devient accessible : MORPHEUS passe sous une licence approuvée par
l'OSI, ou une offre sans coût accepte une licence propriétaire. Un même changement remplit alors les trois champs
ensemble, relie l'identité de release dans `release.yml` et remplace cette section. Ne jamais remplir un seul des trois
champs, ni brancher `release.yml` sur l'état `release` avant cela.

`WindowsReleaseSigningContractTest` refuse un workflow de release qui demande l'état `release` avec une déclaration
incomplète, et confine l'identité et l'outil de signature. `distribution/build-release.ps1` exige l'état `release`
(`WINDOWS_SIGNING_REQUIRED`) à partir de la version de base déclarée ; cette base étant vide, aucune release n'y est
soumise. La revue vérifie que la page d'installation garde l'avertissement et la commande, et que RT-14 reste ouvert.

## Update channel

La version courante et le channel `stable` sont exposés par `ProductMetadata`. La découverte d’une version disponible est strictement read-only :

```text
update discovery != automatic update
```

Elle est déclenchée uniquement par la commande `morpheus update-check --manifest`, avec une URI de manifeste ; ni MCP ni HTTP ne l’exposent. Construction et démarrage du runtime n’effectuent aucune requête réseau pour rechercher une mise à jour.

Un manifeste local `file:` peut rester minimal pour les tests et diagnostics :

```properties
version=1.2.1
channel=stable
artifactUri=https://example.invalid/morpheus-1.2.1.zip
sha256=<64 hex chars>
```

Un manifeste distant `https:` doit en plus déclarer une provenance :

```properties
version=1.2.1
channel=stable
artifactUri=https://downloads.example.invalid/morpheus-1.2.1.zip
sha256=<64 hex chars>
attestationUri=https://github.com/OWNER/REPO/attestations/...
```

Pour une source distante, `artifactUri` et `attestationUri` doivent tous deux être en HTTPS et l'attestation est obligatoire. Les URI d'artefact en HTTP/FTP/autres schémas sont rejetées. Cette règle ne transforme pas encore `update-check` en vérificateur d'attestation : le service ne télécharge, n’installe, ne remplace et n’exécute jamais l’artefact. Elle verrouille toutefois le contrat de sorte qu'un futur auto-updater ne puisse pas être construit silencieusement sur un simple couple URI + checksum sans provenance.

Toute future capacité d'installation devra vérifier cryptographiquement l'attestation avant utilisation de l'artefact et recevoir son propre ADR/contrat de sécurité.

## Public surface convergence

Voir [`reference/PUBLIC_SURFACES.md`](reference/PUBLIC_SURFACES.md) et la source normative [`../../contracts/public-surfaces.tsv`](../../contracts/public-surfaces.tsv).

Une capability peut avoir des formes différentes selon CLI/MCP/HTTP. Une différence doit être explicite. Une capacité WRITE reste distincte d’une lecture ou d’une simple décision d’autorisation.

## Qualification

Le gate M21 doit être exécuté sur le head exact. Les changements de sécurité, release, coverage ou update contract doivent rester couverts par des tests/contrats d'architecture afin d'éviter une régression silencieuse des gates.
