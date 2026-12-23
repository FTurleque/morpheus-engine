# Proposition : créer le fichier de capacité locale privé dès sa création (AUD-SEC-26)

## Why

`LocalApiCapabilityFile.publish` (`com.morpheus.api.local`) crée le fichier `local-api-capability` par
`Files.createFile`, donc avec les droits que laisse l'umask, puis le restreint à son propriétaire, puis y écrit la
capacité. Les droits d'un fichier ne sont contrôlés qu'à son ouverture : un autre compte qui l'ouvre avant la
restriction garde un descripteur valide et y lit ensuite le jeton.

L'attaque demande un répertoire de données qui existe déjà et que les autres comptes peuvent traverser. Un répertoire
créé par MORPHEUS est privé et ferme la fenêtre ; un répertoire existant n'est contrôlé que contre l'écriture
(`LocalWritePermissionHardener.hardenDirectory`). Avec le jeton, l'autre compte retrouve tout ce que la capacité
devait lui refuser : enregistrer un répertoire, le synchroniser, lire et écrire dans la base de l'opérateur.

Preuve : constat `AUD-SEC-26` (Élevée), `docs/project/audits/2026-11-17/findings.md`. L'audit a rejoué la séquence avec
deux comptes et obtenu 108 jetons sur 200 publications. Le code est inchangé à `365923d0` (22/12/2026). C'est aussi tout
ce qui reste d'`AUD-SEC-22`, dernier constat non fermé du sprint 3.

## What Changes

- Le fichier de capacité est créé avec ses droits définitifs en une seule opération, sous POSIX comme sous Windows.
- Un système de fichiers qui ne sait pas créer un fichier ainsi fait refuser le démarrage, par le refus existant.
- Un test observe les droits du fichier à sa création, et non après la publication.
- Une règle d'architecture refuse que `LocalApiCapabilityFile` crée son fichier autrement.
- La décision 3 de SEC-0171 et la section « Local API » de `SECURITY.md` décrivent cette création.

Aucune route, commande, option, ligne de `contracts/public-surfaces.tsv` ni opération OpenAPI ne change.

## Capabilities

### New Capabilities

### Modified Capabilities
- `local-api-trust-boundary` : une exigence ajoutée, le fichier de capacité n'est jamais ouvert à un autre compte, pas
  même entre sa création et son écriture.

## Périmètre et exclusions

**Inclus :** la création du fichier `local-api-capability`, sa preuve, et les textes qui la décrivent.

**Exclus :**
- le refus d'un répertoire de données lisible par d'autres comptes (D2 de design.md) ;
- les autres appelants de `LocalWritePermissionHardener` (base, copies, journaux), non examinés ici ;
- les autres constats du sprint 11, et les réserves d'`AUD-SEC-19` et d'`AUD-SEC-24`.

## Acteurs et surfaces concernés

- Le compte qui lance `morpheus api` et ses clients locaux : aucun changement visible.
- Un autre compte de l'hôte : il ne peut plus ouvrir le fichier, à aucun moment.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Le fichier existe avec les droits de l'umask avant d'être restreint | existant vérifié | `LocalApiCapabilityFile.publish` |
| Un répertoire existant n'est contrôlé que contre l'écriture | existant vérifié | `LocalWritePermissionHardener.hardenDirectory` |
| 108 jetons lus sur 200 publications | constat d'audit, non rejoué ici | `AUD-SEC-26` |
| Le fichier est créé avec ses droits définitifs | exigence | delta `local-api-trust-boundary` |
| SEC-0171 est clarifiée, sans nouvel ADR | décision du mainteneur (22/12/2026) | D3 de design.md |

## Impact

- `morpheus-application` : `LocalWritePermissionHardener` reçoit la création d'un fichier privé.
- `morpheus-api` : `LocalApiCapabilityFile`.
- `morpheus-architecture-tests` : `LocalApiTrustBoundaryArchitectureTest` gagne une règle (à justifier dans la PR).
- Documentation : SEC-0171, `SECURITY.md`, `docs/developer/specifications/local-api-trust-boundary.md`.
- Persistance, contrats publics : sans objet.

## Questions ouvertes

Aucune.
