# Spec delta : local-api-trust-boundary

## ADDED Requirements

### Requirement: The capability file is never open to another account, not even while it is created
Le serveur local DOIT (MUST) créer le fichier `local-api-capability` avec un accès réservé au compte qui exécute MORPHEUS, dès l'instant où le fichier existe. Il NE DOIT PAS (MUST NOT) le créer avec des droits plus larges pour les restreindre ensuite. S'il ne peut pas le créer ainsi, il DOIT (MUST) refuser de démarrer.

#### Scenario: Un répertoire de données existant que les autres comptes peuvent traverser
- **GIVEN** un système de fichiers POSIX, un répertoire de données existant en `rwxr-xr-x` et un umask de `022`
- **WHEN** le serveur local crée son fichier de capacité
- **THEN** le fichier porte les droits `rw-------` dès sa création, avant toute autre opération sur lui
- **AND** les droits du répertoire de données ne sont pas modifiés

#### Scenario: Un répertoire de données Windows dont les droits hérités ouvrent la lecture
- **GIVEN** un système de fichiers à ACL et un répertoire de données dont une entrée héritable donne la lecture à un autre compte
- **WHEN** le serveur local crée son fichier de capacité
- **THEN** l'ACL du fichier, lue dès sa création, n'accorde aucun droit à cet autre compte

#### Scenario: Le fichier ne peut pas être créé privé
- **GIVEN** un emplacement où le fichier ne peut pas être créé avec un accès réservé à son propriétaire
- **WHEN** l'opérateur lance `morpheus api`
- **THEN** le serveur refuse de démarrer avec le message `local API capability file cannot be written with owner-only permissions`
- **AND** aucun fichier de capacité ne subsiste
