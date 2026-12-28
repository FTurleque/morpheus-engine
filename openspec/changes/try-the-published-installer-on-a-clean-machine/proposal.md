# Proposition : essayer l'installeur publié sur une machine neuve

## Why

L'installeur que télécharge un utilisateur n'a jamais été installé par un contrôle du projet. Le workflow de release exerce
un installeur que le gate construit pour lui, puis en construit un autre, qu'il publie ; la qualification télécharge ce
dernier, vérifie sa somme, sa provenance et sa signature, et ne l'installe pas. Les relevés de 1.2.4 et 1.2.5 consignent ce
manque, et la feuille de route le retient. Un installeur publié inutilisable serait découvert par un utilisateur. De même,
l'installeur complet n'est jamais lancé depuis PowerShell 7, alors que son moteur a déjà dû être corrigé pour ce cas.

## What Changes

- Un workflow lancé à la demande, avec un tag, télécharge l'installeur publié sur un runner Windows neuf et l'essaie.
- L'essai vérifie les octets avant de les exécuter, puis joue le cycle de vie existant et un usage réel : version,
  synchronisation d'un projet, échange MCP, désinstallation qui garde la base.
- L'essai se joue deux fois : installeur lancé depuis PowerShell 7 et depuis Windows PowerShell 5.1.
- Le relevé de qualification d'une release nomme cet essai ; le build refuse un relevé qui l'omet.

## Type et parties touchées

Type : preuve de release. Parties : Distribution et CI ; Gates et preuves.

## Capabilities

### New Capabilities
- `published-installer-trial` : ce qui est essayé de l'installeur publié, où, et comment la release en garde la preuve.

### Modified Capabilities

Aucune. `release-gate-rehearsal` porte sur ce qui précède le tag ; ses exigences restent telles quelles.

## Périmètre et exclusions

**Inclus :** un workflow, un script d'essai, la procédure de qualification, le contrat du relevé.

**Exclus :**
- Les clics de l'assistant : l'essai est silencieux ; les pages restent relues à la main.
- L'archive ZIP et Linux : leur contenu publié reste vérifié, non exécuté.
- Une machine dédiée, Windows 10 ou un compte sans droits d'administration : le runner hébergé ne les offre pas.
- Retirer une release dont l'essai échoue : décision du mainteneur, hors workflow.
- Réessayer à chaque nuit une release déjà essayée : les octets publiés ne changent pas.

## Acteurs et surfaces concernés

Mainteneur qui qualifie une release ; utilisateur Windows de l'installeur. CLI et serveur MCP : exécutés tels que publiés.
HTTP local et serveur distant : non exercés.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Le gate de release exerce un installeur distinct de celui qui est publié | existant vérifié | `release.yml`, job `windows-release` : `validate-m28.ps1`, puis `distribution/build-release.ps1` |
| La qualification n'exécute pas l'installeur | existant vérifié | `scripts/verify-release-provenance.ps1` ; huit contrôles de `RELEASE_QUALIFICATION.md` |
| L'essai sur une machine propre n'est pas couvert | existant vérifié | `VALIDATION_RELEASE_1.2.5.md`, « Ce que ce relevé ne couvre pas » |
| Le cycle de vie accepte n'importe quel Setup par chemin | existant vérifié | `scripts/verify-windows-setup-lifecycle.ps1`, `-SetupExePath` |
| Seul le script du moteur est exercé avec les modules de PowerShell 7 | existant vérifié | `scripts/verify-windows-transactional-upgrade.ps1`, scénario 20 |
| Un runner hébergé est neuf à chaque exécution | hypothèse | documentation de GitHub ; l'essai refuse de toute façon une machine qui porte MORPHEUS |
| Essai à la demande après publication | proposition | option recommandée du lot |

## Impact

`.github/workflows/published-installer-trial.yml` (à créer), `scripts/verify-published-windows-installer.ps1` (à créer),
`scripts/tests/test_script_inventory.py`, `ReleaseGateRehearsalContractTest`, `RELEASE_QUALIFICATION.md`, `ROADMAP.md`. Aucun
fichier livré ne change. ADR : aucun nouveau, c'est une preuve, pas une décision de structure. Coûteux à inverser : rien ;
une release ne peut toutefois plus être qualifiée sans cet essai.

Indépendant des trois autres changes de l'installeur. Une fois la séparation des données et du programme livrée, l'essai la
constate aussi sur les octets publiés.

## Questions ouvertes

Aucune.
