# Statut et autorité de la documentation MORPHEUS

Statut : **ACTIF — MORPHEUS 1.2.5 PUBLIÉ — BASELINE DÉVELOPPEMENT 1.2.6**

Dernière mise à jour : 28 décembre 2026

## Hiérarchie d’autorité

Pour l’état courant de développement :

```text
root pom.xml + code + tests
        ↓
docs/project/governance/ROADMAP.md
        ↓
docs/developer/BUILD_AND_TEST.md
        ↓
GitHub exact-head CI / Security / CodeQL
```

Pour les preuves historiques D2 :

```text
docs/project/roadmap/D2_EXECUTION.md
        ↓
docs/project/validation/VALIDATION_D2.md
        ↓
PR #121 exact-head Windows + Linux/WSL evidence
```

Pour la release stable déjà publiée :

```text
docs/project/validation/VALIDATION_RELEASE_1.2.5.md
        ↓
v1.2.5 + exact-tag assets publiés
```

Les plans et preuves des jalons terminés restent des archives factuelles. Ils ne sont jamais réécrits pour leur attribuer un résultat, une commande ou un SHA postérieur.

## Organisation de `docs/`

Depuis le 11 octobre 2026, `docs/` contient trois espaces, un par lecteur, le dossier d’architecture et une page d’aiguillage :

```text
docs/README.md      aiguillage
docs/user/          installer, configurer, utiliser ; notes de version
docs/developer/     build, guides de plateforme, contrats machine (reference/)
docs/project/       gouvernance, plans d’exécution, preuves, audits, cadrage, études
docs/architecture/  dossier d’architecture arc42, scénarios qualité, risques
  adr/              registre unique des ADR et son gabarit
```

Une page appartient à un seul de ces emplacements. Une page de `docs/user/` ne suppose ni le dépôt ni le build ; ce qui parle de SHA, de gates ou de qualification va dans `docs/developer/` ou `docs/project/`. La correspondance avec l’ancienne arborescence, que les relevés datés citent encore dans leur prose, est tenue dans `docs/project/README.md`.

## Documentation active

```text
README.md
docs/README.md
docs/user/README.md
docs/user/INSTALLATION.md
docs/user/QUICKSTART.md
docs/user/CLI.md
docs/user/GLOSSAIRE.md
docs/user/MCP_CLIENTS.md
docs/user/UPGRADE_1_2_6.md
docs/user/UPGRADE_1_2_5.md
docs/developer/README.md
docs/developer/BUILD_AND_TEST.md
docs/developer/MCP.md
distribution/README.md
docs/project/governance/ROADMAP.md
docs/project/governance/DOCUMENTATION_STATUS.md
docs/project/validation/README.md
docs/project/validation/VALIDATION_RELEASE_1.2.5.md
docs/user/release-notes/RELEASE_NOTES_1.2.1.md
docs/user/release-notes/RELEASE_NOTES_1.2.4.md
docs/user/release-notes/RELEASE_NOTES_1.2.5.md
integration/README.md
scripts/README.md
```

`docs/project/roadmap/D2_EXECUTION.md` et `docs/project/validation/VALIDATION_D2.md` restent référencés comme **archives historiques D2**, pas comme état actif du produit.

## Release stable publiée

La dernière version publiée est **1.2.5** (tag `v1.2.5`), qualifiée par
[`VALIDATION_RELEASE_1.2.5.md`](../validation/VALIDATION_RELEASE_1.2.5.md).

### Relevé de R3 — 1.2.0, juillet 2026

```text
Version                    1.2.0
Tag                        v1.2.0
Tag target                 3ad9ebf030b58df97482e21e272c24feae6b9d86
Qualified executable SHA   d08542026817f0d743766656a0197790c6809eca
PR                         #118 MERGED
Issue                      #117 CLOSED / completed
GitHub Release             stable / latest
Assets                     8/8 uploaded
Published parity           8/8 PASS
Exact-tag Windows          PASS
Exact-tag Linux            PASS
```

## D2 — terminé et historique

D2 a été qualifié et intégré le 11 août 2026.

```text
Issue                      #120 CLOSED / completed
PR                         #121 MERGED
Qualified exact head       fa54b3d6a316357b2ef79afd2243619a64a05f3b
Develop merge commit       c12882d6e43daab600f6580f22f8eff2fbc6f4de
Windows local gate         PASS
Linux/WSL local gate       PASS
Same exact SHA             PASS
.github/workflows delta    NONE
CI used as D2 gate         false
```

Hardening D2 intégré :

```text
Jackson                    3.1.5 LTS
sqlite-jdbc                3.53.2.0
OWASP Dependency-Check     12.2.2
absolute coverage floors   40% lines / 35% branches
dependency hygiene         blocking
```

La règle « CI NOT USED » appartient exclusivement au protocole historique D2. Elle ne s’applique pas aux protections continues actuelles.

## Baseline développement 1.2.6

```text
Version                    1.2.6
Java                       21
Maven Wrapper              3.10.3
Maven modules              18
MCP SDK                    2.2.1
SQLite JDBC                3.55.0.0
Jackson                    3.3.1
OWASP Dependency-Check     13.1.0
```

Qualité continue :

```text
MORPHEUS CI                exact-head Windows + Ubuntu
MORPHEUS Security          OWASP Dependency-Check
MORPHEUS CodeQL            security-extended
Surefire written ratchet   >= 3801
Surefire generated ratchet >= 1872
Architecture ratchet       >= 1141
Aggregate line ratchet     >= 92.9%
Aggregate branch ratchet   >= 81.4%
Per-module line ratchet    >= 91.4%
Per-module branch ratchet  >= 78.3%
PR changed line coverage   >= 80%
PR changed branch coverage >= 70%
JaCoCo canonical report    morpheus-coverage-report/target/site/jacoco-aggregate/jacoco.xml
Dependency hygiene         blocking
CycloneDX SBOM             required
Build provenance           required
```

Le rapport JaCoCo canonique est généré après les tests d’architecture et fusionne leur exécution cross-module avec les classes des modules de production. Les classes du module de tests d’architecture ne sont pas comptées comme code produit. Le gate différentiel et Sonar privilégient ce rapport agrégé.

Le gate durable est documenté dans [`../../developer/BUILD_AND_TEST.md`](../../developer/BUILD_AND_TEST.md).

## Autorité des commandes Windows

Le dispatcher actif est :

```powershell
.\scripts\validate.cmd <target> [arguments]
```

Pour la baseline courante :

```powershell
.\scripts\validate.cmd m21 -Version 1.2.6
```

Les anciens wrappers `validate-*.cmd` à la racine ne font plus partie de la documentation active.

## Suivis clôturés

```text
#154  vérifier SonarCloud et les réglages GitHub Security administrateur — clôturée
#184  relever progressivement la couverture historique sur les frontières prioritaires — clôturée
```

## Suivis encore ouverts

Les éléments suivants ne doivent pas être déclarés terminés sans preuve externe ou événement réel :

```text
RT-13 deux sources de rafraîchissement (NVD_API_KEY, flux JSON 2.0 du NVD) toutes deux publiées par le NVD ; adopter Dependency-Check 13.0.1+ (correctif amont #8716) à sa publication
```

## Suivis clos

```text
#185  workflow de release attestée qualifié sur la release v1.2.1 — close le 17/10/2026
#287  NVD_API_KEY configuré et accepté en 12.2.2 (main, run 35701902846) et 13.0.0 (develop, run 35744008694) — la clé est en service
```

## État fonctionnel

```text
C0 → M28       ✅ validés / intégrés
D0 + D1        ✅ validés / intégrés
R1             ✅ 1.0.0 publié
R2             ✅ 1.1.0 publié
R3             ✅ 1.2.0 publié
D2             ✅ qualifié / intégré
1.2.1          ✅ publié
1.2.4          ✅ publié
1.2.5          ✅ publié
1.2.6          🔧 baseline de développement active, non publiée
```
