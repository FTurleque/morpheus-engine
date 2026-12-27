# Proposition : signaler un plancher de présence oublié et le refuser avant une release

## Why

Trois minimums bornent le nombre de tests exécutés : déclarés, générés, d'architecture. Chacun est posé dix sous une mesure du
15 décembre 2026, et `config/m21-quality-ratchets.properties` dit lui-même qu'un écart plus grand est un plancher oublié. À la
révision auditée, l'écart est de 558 tests déclarés, 38 générés et 206 d'architecture (AUD-TST-37) : autant de tests peuvent
disparaître sans refus. Le même défaut avait déjà été corrigé une fois ; rien ne prévient quand il revient.

## What Changes

- La marge documentée, dix, devient une clé du fichier de ratchets, lue par les validateurs.
- `validate-m21` et `validate-d2` avertissent, sans échouer, quand un compte dépasse son plancher de plus que cette marge ; le message
  donne la clé, le compte, le plancher et la valeur à écrire.
- La répétition de release demandée à la main refuse ce même écart, avant qu'un tag n'existe.
- Les trois planchers sont relevés à la mesure d'un même commit de `main`, lue sur les deux jambes de CI.

## Type et parties touchées

Type : outillage (gates). Parties : Gates et preuves ; Distribution et CI.

## Capabilities

### New Capabilities

Aucune.

### Modified Capabilities

- `gate-verdict-currency` : un plancher en retard est signalé par les validateurs, et refusé par la répétition demandée (deux ADDED).

## Périmètre et exclusions

**Inclus :** le fichier de ratchets, `validate-m21`, `validate-d2` et `validate-m20.ps1`, une aide partagée par langage de script, le
passage du mode par `nightly.yml`, les pages actives qui recopient les valeurs.

**Exclus :**
- Les ratchets de couverture, dont la marge a déjà sa règle exécutable (`CoverageQualificationEvidenceTest`).
- Le gate de `release.yml` sur un tag : un refus y consommerait un numéro de version.
- L'échec d'une pull request ou de la nocturne planifiée sur ce motif.
- Le relèvement automatique : une valeur se relève par un commit relu.

## Acteurs et surfaces concernés

Personnes qui ajoutent des tests, qui lisent la CI ou qui publient une release. Aucune surface CLI, MCP ou HTTP.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Planchers posés dix sous la mesure, dix étant la marge voulue | existant vérifié | commentaires de `config/m21-quality-ratchets.properties` |
| Écarts de 558, 38 et 206 à la révision auditée, sous Windows | existant vérifié | AUD-TST-37, rapports Surefire du build de l'audit |
| Les comptes sont déterministes et égaux sur les deux systèmes | existant vérifié | même fichier ; relevé du 26/12/2026 (`6230` et `6230`) dans le changement archivé `2026-12-26-synchronize-a-project-through-one-application-use-case` |
| `validate-m20.sh` ne lit aucun rapport Surefire, `validate-m20.ps1` les lit | existant vérifié | les deux scripts |
| Avertir dans les validateurs, refuser à la qualification | proposition à valider | rédacteur principal du lot |
| Refuser dans la répétition demandée, jambe Windows | proposition à valider | dernier moment où un refus ne coûte pas un numéro |

## Impact

- `scripts/`, `scripts/lib/`, `scripts/tests/`, `config/`, `nightly.yml`, tests d'architecture qui recopient les valeurs, pages actives.
- Une pull request qui ajoute un test après un relèvement voit un avertissement : information, jamais un échec.
- Rupture pour la procédure de release : un plancher en retard doit être relevé sur `main` avant la répétition.
- ADR : GEN-0089 reste vrai (deux clés, `testsMinimum` qui ne fait que monter). Aucun ADR nouveau.

## Questions ouvertes

Aucune.
