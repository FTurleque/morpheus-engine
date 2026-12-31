## ADDED Requirements

### Requirement: Un exemple de requête d'un guide utilisateur actif DOIT être accepté par l'analyseur du DSL

Le build DOIT (MUST) lire chaque exemple de requête d'une page active de `docs/user/` (entité, filtre, tri, champs) et le
refuser quand l'analyseur du produit le refuse, en nommant la page, la ligne et le diagnostic. Un filtre, un tri ou une
liste de champs écrit sans entité DOIT aussi être refusé. Les guides de mise à niveau et les notes de version ne sont pas
lus. Un contrôle qui ne lit aucun exemple DOIT échouer.

#### Scenario: Les exemples de la révision courante sont acceptés

- **GIVEN** des pages actives dont chaque exemple de requête emploie des champs de son entité
- **WHEN** le contrôle est exécuté
- **THEN** il réussit et a lu au moins un exemple

#### Scenario: Un exemple filtre un champ que son entité ne porte pas

- **GIVEN** une page active dont une commande interroge `requirement` avec le filtre `status eq CURRENT`
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page, la ligne et le diagnostic `QUERY_FIELD_UNKNOWN`

#### Scenario: Un exemple projette un champ que son entité ne porte pas

- **GIVEN** une page active dont une commande interroge `requirement` avec les champs `id,title,status`
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page, la ligne et le champ `status`

#### Scenario: Un filtre est donné en exemple sans son entité

- **GIVEN** une page active dont un exemple écrit une option de filtre sans option d'entité
- **WHEN** le contrôle est exécuté
- **THEN** il échoue en nommant la page et la ligne, et demande l'entité de l'exemple

#### Scenario: Un relevé daté garde ses exemples d'époque

- **GIVEN** une note de version dont un exemple emploie un champ retiré depuis
- **WHEN** le contrôle est exécuté
- **THEN** cet exemple n'est pas lu et ne fait pas échouer le contrôle

#### Scenario: Aucun exemple n'est lu

- **GIVEN** des pages actives sans aucun exemple de requête
- **WHEN** le contrôle est exécuté
- **THEN** il échoue parce qu'il n'a rien jugé
