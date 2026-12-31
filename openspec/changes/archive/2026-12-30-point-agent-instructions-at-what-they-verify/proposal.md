# Proposition : faire pointer les consignes d'agent sur ce qu'elles vérifient

## Why

Des consignes d'agent envoient à des endroits où il n'y a plus rien (AUD-DOC-08). La commande `/security-audit` cherche dans
`MorpheusRemoteHttpServer.java` et `MorpheusRemoteIdentityFile.java` des chaînes parties dans leurs collaborateurs : l'agent
conclut à une régression de sécurité inexistante, ou apprend à ignorer ses propres échecs. `/governance` et la skill
`coverage-ratchet` vérifient la couverture agrégée par une commande qui n'exécute pas ce gate. `/validate` attend un
`failure-summary.txt` que la plupart des validateurs n'écrivent pas. La table de pile technique de `build.md` cite cinq ADR
retirés du registre. Rien ne compare ces consignes à leur cible.

## What Changes

- `/security-audit` nomme le fichier qui porte réellement chaque chaîne, dans une table que le build relit.
- `/governance` et `coverage-ratchet` lisent la mesure agrégée là où `./mvnw clean verify` l'écrit.
- `/validate` dit quels validateurs écrivent un relevé d'échec, et où lire l'échec des autres.
- `.claude/rules/build.md` cite les ADR en vigueur.
- Le build refuse une page de gouvernance IA qui cite un ADR absent du registre en vigueur.

## Type et parties touchées

Type : outillage et documentaire, avec un gate. Parties : Gates et preuves.

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities

- `stated-fact-currency` : ajout des exigences « Un numéro d'ADR cité par une page de gouvernance IA DOIT désigner un ADR du registre en vigueur » et « Une chaîne que l'audit de sécurité attend d'un fichier DOIT se lire dans ce fichier ».

## Périmètre et exclusions

**Inclus :** les pages de gouvernance IA déjà déclarées par `GovernanceSurfaceCoherenceTest` (`AGENTS.md`, `CLAUDE.md`, `.github/AI_GOVERNANCE.md`, règles, commandes, agents, skills).

**Exclus :**

- Le code de sécurité : aucune chaîne ne bouge.
- Les permissions partagées des agents, portées par un autre lot de l'audit.
- `.claude/agent-memory/`, carnet de travail et non consigne.
- L'exécution automatique de `/security-audit` : il reste une commande lancée par un humain ou un agent.

## Acteurs et surfaces concernés

Agents IA et mainteneur qui lancent ces commandes. Aucune surface du produit (CLI, MCP, HTTP local, HTTP distant) ne change.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Treize chaînes attendues de deux fichiers se lisent dans leurs collaborateurs | existant vérifié | `.claude/commands/security-audit.md`, section 3 ; relevé dans `design.md`, Écarts constatés |
| Le gate agrégé est lié à la phase `verify` ; `default-test` est ignoré dans son module | existant vérifié | `morpheus-coverage-report/pom.xml` ; `.claude/rules/testing.md` |
| Seuls `validate-m19` et `validate-m20` écrivent `failure-summary.txt` | existant vérifié | `scripts/` |
| Les ADR 0017, 0018, 0027, 0061 et 0062 sont sous `docs/project/history/adr/` | existant vérifié | registre `docs/architecture/adr/` et archive |
| Une table lue par un test | proposition | `design.md`, D1 |

## Impact

Des pages sous `.claude/` et `.github/AI_GOVERNANCE.md`, deux tests et leur lecteur de tables dans `morpheus-architecture-tests`, deux pages durables. Déplacer une chaîne surveillée ou retirer un ADR cité demandera de mettre la consigne à jour dans le même changement. La configuration IA étant de la gouvernance, la pull request le justifie. Aucune rupture, aucune migration, aucun ADR.

## Questions ouvertes

Aucune.
