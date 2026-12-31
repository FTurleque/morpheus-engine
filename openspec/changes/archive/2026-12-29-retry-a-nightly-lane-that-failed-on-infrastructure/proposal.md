# Proposition : relancer une fois une lane nocturne tombée sur une panne d'infrastructure

## Why

La lane nocturne mêle deux sortes d'échec : un verdict (test, budget M19, gate) et une panne passagère (dépôt Maven qui refuse,
runner perdu). Les deux donnent le même rouge, et la personne qui le reçoit doit lire les journaux pour savoir s'il y a un
défaut. Sur les 60 exécutions examinées, du 7 novembre au 27 décembre 2026, 40 tentatives ont échoué : 16 uniquement pour des
pannes d'infrastructure, 10 pour un mélange, 14 pour des verdicts. Trois ont été relancées à la main et sont passées. La feuille
de route demande une reprise automatique.

L'examen montre aussi que la première cause de panne vient du dépôt lui-même : 26 des 68 jobs en échec ont reçu un refus HTTP 429
de Maven Central, tous sous Linux, parce que l'archive Maven partagée y est incomplète. Relancer sans corriger traiterait le symptôme.

## What Changes

- Seul le job `verify` de `ci.yml`, qui résout tout le réacteur, écrit l'archive Maven partagée ; les autres la lisent.
- Un workflow distinct examine une nocturne en échec et relance ses jobs en échec, une seule fois, si chacun porte la signature d'une
  panne d'infrastructure observée.
- Un seul échec non reconnu, ou un seul verdict, et rien n'est relancé : l'exécution reste rouge.
- Chaque job de la nocturne extrait le commit de l'exécution, pour qu'une tentative suivante juge le même.
- La décision et sa raison, job par job, sont écrites dans le résumé.

## Type et parties touchées

Type : outillage (CI). Parties : Distribution et CI ; Gates et preuves.

## Capabilities

### New Capabilities

- `nightly-infrastructure-retry` : quels échecs d'une nocturne sont relancés, combien de fois, et ce qui ne l'est jamais. Aucune
  capacité existante ne porte ce sujet : `gate-reachability` dit quels gates tournent, pas ce qui suit un échec.

### Modified Capabilities

- `maven-artifact-integrity` : qui a le droit d'écrire l'archive Maven partagée (ADDED).

## Périmètre et exclusions

**Inclus :** `ci.yml`, `codeql.yml`, `security.yml`, `nightly.yml` (réglage du cache ; commit extrait par la nocturne), un workflow de reprise, un script de
classement et ses tests.

**Exclus :**
- Toute reprise de `ci.yml`, `security.yml`, `codeql.yml` et `release.yml`.
- Toute reprise sur un test instable, même connu : il se corrige.
- La clé de concurrence de `nightly.yml` : changement `keep-a-waiting-release-rehearsal-in-the-queue`. Les deux touchent le même
  fichier à des endroits différents et s'archivent dans n'importe quel ordre ; une relance garde l'identifiant de l'exécution, donc
  son groupe.
- Un miroir de Maven Central.

## Acteurs et surfaces concernés

La personne qui reçoit l'alerte de la nocturne ou qui attend une répétition de release. Aucune surface CLI, MCP ou HTTP.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| 68 jobs en échec sur 40 tentatives : 26 refus 429, 8 runners perdus, 22 échecs de test, 11 budgets M19, 1 limite de temps | existant vérifié | `gh run list --workflow nightly.yml`, journaux et annotations, relevé du 27/12/2026 |
| Chaque refus 429 porte sur `maven-enforcer-plugin`, avant tout test | existant vérifié | par exemple les jobs `160945575096` et `144800817124` |
| Un runner perdu laisse un journal vide et une annotation | existant vérifié | par exemple les jobs `159775327586` et `158623082503` |
| « 429 » seul ne suffit pas : un test a échoué sur `expected: <200> but was: <429>` | existant vérifié | job `141617709928` |
| Une relance des seuls jobs en échec aboutit, artefacts compris | existant vérifié | exécution `51612254495`, tentative 2 |
| L'archive Linux est écrite par le job `dependency-check`, sans les plugins du réacteur | existant vérifié | exécutions `51963933350` et `51686804677`, « Cache saved with the key » ; archive Linux d'environ 50 Mo contre 65 Mo sur les autres systèmes |
| Une reprise au plus, jamais sur un verdict | proposition à valider | rédacteur principal du lot |
| Le jeton du workflow avec `actions: write` peut relancer les jobs | hypothèse | documentation de GitHub ; à constater sur une exécution réelle, après la fusion |

## Impact

- Un workflow de plus, une permission `actions: write` limitée à son seul job.
- La nocturne corrigée reste signalée une fois : GitHub notifie l'échec de la première tentative, avant la reprise.
- Aucun contrat public, aucune rupture du produit. ADR : non concerné (outillage réversible).

## Questions ouvertes

Aucune.
