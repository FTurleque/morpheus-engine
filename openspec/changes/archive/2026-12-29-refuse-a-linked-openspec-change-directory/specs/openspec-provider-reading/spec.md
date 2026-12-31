# Spec delta : openspec-provider-reading

## ADDED Requirements

### Requirement: Un répertoire OpenSpec atteint par un lien est refusé par son nom sans être énuméré

Avant d'énumérer `openspec/specs`, `openspec/changes`, `openspec/changes/archive` ou un dossier de changement, le provider DOIT (MUST)
refuser un chemin dont un segment est un lien symbolique ou une jonction, où qu'il mène et même rompu. Le refus DOIT être un
diagnostic `INVALID_SOURCE` dont la source est le lien, relatif à l'espace de travail. Il NE DOIT PAS (MUST NOT) nommer la cible ni un
élément qu'elle contient, et aucune exception NE DOIT sortir de `read`.

#### Scenario: L'archive est un lien vers un répertoire hors de l'espace
- **GIVEN** un espace dont un changement actif est valide et dont `openspec/changes/archive` est un lien vers un répertoire extérieur
  contenant `dossier-client-alpha`
- **WHEN** le provider lit l'espace
- **THEN** ARCHIVES est FAILED, CHANGES est PARTIAL, et un seul diagnostic `INVALID_SOURCE` a pour source `openspec/changes/archive`
- **AND** `dossier-client-alpha` et le chemin de la cible n'apparaissent dans aucun diagnostic, et rien n'est publié

#### Scenario: Le répertoire des changements est un lien
- **GIVEN** un espace dont `openspec/changes` est un lien vers un répertoire qui contient des sous-dossiers et un dossier `archive`
- **WHEN** le provider lit l'espace
- **THEN** CHANGES est FAILED et un seul diagnostic a pour source `openspec/changes`
- **AND** aucun nom de sous-dossier de la cible n'apparaît, et rien n'est publié

#### Scenario: Un dossier de changement est un lien
- **GIVEN** un espace avec un changement valide et un lien `openspec/changes/linked`, que sa cible contienne ou non un `proposal.md`
- **WHEN** le provider lit l'espace
- **THEN** CHANGES est PARTIAL et le diagnostic a pour source `openspec/changes/linked`, avec le même texte dans les deux cas
- **AND** le changement valide est lu, et la publication est refusée

#### Scenario: Le lien est rompu
- **GIVEN** un espace dont `openspec/changes` est un lien vers un chemin absent
- **WHEN** le provider lit l'espace
- **THEN** CHANGES est FAILED avec un diagnostic dont la source est `openspec/changes`, et non ABSENT
- **AND** le chemin de la cible n'apparaît pas

#### Scenario: Le répertoire des spécifications est un lien
- **GIVEN** un espace dont `openspec/specs` est un lien
- **WHEN** le provider lit l'espace
- **THEN** CURRENT_SPECIFICATIONS est FAILED, le diagnostic a pour source `openspec/specs`, et aucune exception ne sort de la lecture
- **AND** aucun chemin absolu n'apparaît dans le diagnostic

#### Scenario: Un dossier archivé lié, hors de la fenêtre lue
- **GIVEN** une archive plus longue que son budget et un dossier archivé ancien, hors de la fenêtre lue, qui est un lien
- **WHEN** le provider lit l'espace
- **THEN** aucun diagnostic ne nomme ce dossier, et le changement est compté parmi ceux laissés de côté
- **AND** le même lien dans la fenêtre lue est refusé comme un dossier de changement lié

#### Scenario: Une jonction Windows
- **GIVEN** un espace Windows dont `openspec/changes/archive` est une jonction vers un répertoire extérieur
- **WHEN** le provider lit l'espace
- **THEN** le résultat est celui d'un lien symbolique au même endroit

#### Scenario: Un espace sans lien
- **GIVEN** un espace sans lien, avec ou sans `openspec/changes/archive`
- **WHEN** le provider le lit
- **THEN** le contenu, les statuts et les diagnostics sont ceux d'avant ce changement

### Requirement: Un document OpenSpec atteint par un lien est refusé par son nom, quelle que soit sa cible

Avant de tester le type d'un document qu'il lit, le provider DOIT (MUST) refuser un chemin dont un segment est un lien, `openspec`
compris, que la cible soit un fichier, un répertoire ou absente, dans l'espace ou hors de lui. Le refus DOIT être un diagnostic
`INVALID_SOURCE` dont la source est le lien et dont le texte ne dépend pas de la cible. Un document lié NE DOIT PAS (MUST NOT) être
traité comme absent.

#### Scenario: La cible est un fichier
- **GIVEN** un changement dont `proposal.md`, `design.md` ou `tasks.md` est un lien vers un fichier, dans l'espace ou hors de lui
- **WHEN** le provider lit l'espace
- **THEN** le changement est rejeté, le diagnostic a pour source ce lien, et rien n'est publié

#### Scenario: La cible est absente
- **GIVEN** le même lien vers un chemin absent
- **WHEN** le provider lit l'espace
- **THEN** le diagnostic est celui d'une cible fichier, mot pour mot, et rien n'est publié

#### Scenario: La cible est un répertoire
- **GIVEN** le même lien vers un répertoire
- **WHEN** le provider lit l'espace
- **THEN** le diagnostic est celui d'une cible fichier, mot pour mot, et rien n'est publié

#### Scenario: La configuration est un lien
- **GIVEN** un espace dont `openspec/config.yaml` est un lien, quelle que soit sa cible
- **WHEN** le provider sonde l'espace
- **THEN** la sonde est INVALID et son seul diagnostic a pour source `openspec/config.yaml`

#### Scenario: Le répertoire openspec est un lien
- **GIVEN** un espace dont `openspec` est un lien, que sa cible contienne ou non un `config.yaml`, ou soit absente
- **WHEN** le provider sonde l'espace
- **THEN** la sonde est INVALID, et non UNSUPPORTED, et son seul diagnostic a pour source `openspec`
