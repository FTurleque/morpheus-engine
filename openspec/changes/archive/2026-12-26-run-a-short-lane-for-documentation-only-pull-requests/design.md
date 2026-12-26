# Conception : exécuter une voie courte pour les pull requests de documentation seule

**Profil :** complet — un workflow change et un gate de build est ajouté.

## Contexte

- [EXISTANT VÉRIFIÉ] `ci.yml` : déclencheurs `push` sur `main`, `pull_request`, `workflow_dispatch` ; job `verify` nommé
  `exact-head (<os>)` sur `ubuntu-latest` et `windows-latest` ; job `sonar` sur push de `main` seulement.
- [EXISTANT VÉRIFIÉ] Jambe Linux : `bash ./scripts/validate-m21.sh`, tests des scripts, couverture différentielle des PR.
  Jambe Windows : tests des scripts, `validate-m28.ps1`.
- [EXISTANT VÉRIFIÉ] `./mvnw test -pl morpheus-architecture-tests` est la commande que `AGENTS.md` donne pour « tous les
  gates » ; elle a besoin des modules en amont (`-am`).
- [EXISTANT VÉRIFIÉ] `WorkflowText` lit les workflows pour les contrats existants.
- [EXISTANT VÉRIFIÉ] Pages de `docs/` nommées par le gate M28 et les scripts qu'il enchaîne (`validate-m28`, `validate-r2`,
  `validate-m27`, leurs bibliothèques, `distribution/`, `integration/`) : `docs/user/MCP_CLIENTS.md`,
  `docs/project/roadmap/M28_EXECUTION.md` et `docs/project/validation/VALIDATION_M28.md` (`validate-m28.sh`) ;
  `docs/developer/reference/openapi/morpheus-v1-reasoning-m27.yaml` (`validate-m27`, les deux variantes) ;
  `validate-r2` n'en nomme aucune. La liste les retire toutes, et `DocumentationOnlyLaneContractTest` refait ce relevé à
  chaque build.
- [EXISTANT VÉRIFIÉ] `github.event` est la charge utile du webhook `pull_request`
  ([GitHub Docs, contextes](https://docs.github.com/en/actions/reference/workflows-and-actions/contexts)) ;
  `pull_request.base.sha` y est un commit de la branche de base. Constaté par l'API sur les PR 720 et 721 : la tête de
  `main` à leur ouverture (`1b525a974`, `37718335a`). La comparaison part de l'ancêtre commun (`<base>...HEAD`) : une base
  plus récente que la branche n'ajoute aucun fichier, une base plus ancienne peut en ajouter, ce qui mène à la voie complète.
- [EXISTANT VÉRIFIÉ] Un workflow sauté par un filtre de chemins laisse son contrôle requis en attente et bloque la fusion
  ([GitHub Docs, contrôles requis](https://docs.github.com/en/pull-requests/collaborating-with-pull-requests/collaborating-on-repositories-with-code-quality-features/troubleshooting-required-status-checks)).

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `documentation-only-change-lane` | Une pull request de documentation seule exécute la voie courte | D1, D2 |
| `documentation-only-change-lane` | Le classement d'une pull request échoue fermé | D3 |
| `documentation-only-change-lane` | La liste des chemins documentaires est déclarée une fois et gardée | D4 |

## Composants et frontières

`.github/workflows/ci.yml` ; la liste `config/documentation-only-paths.txt` ; le classement
`scripts/classify-pull-request-lane.py`, en Python comme `check-diff-coverage.py`, donc une seule version pour les deux
systèmes ; un test de contrat. Aucun module de production.

## Modèle de domaine et invariants

Sans objet : aucun code de production.

## Traitements et interactions

Voir la vue d'activité.

## États et transitions

Sans objet.

## Contrats d'interface

Sans objet : aucune surface publique du produit.

## Persistance et intégrité

Sans objet.

## Transactions, concurrence et idempotence

Sans objet.

## Sécurité et isolation

Le classement lit les noms de fichiers d'une pull request, contenu non fiable : ils ne sont comparés qu'à la liste, jamais
interpolés dans une commande, et le journal les échappe. La liste lue est celle du commit de base : une PR n'est pas jugée
par la liste qu'elle élargit. Le workflow et le script exécutés sont en revanche ceux de la PR, comme pour tout déclencheur
`pull_request` : une PR qui les modifie n'est pas documentaire, et sa revue la juge. Le job extrait l'historique complet
(`fetch-depth: 0`) : la liste se lit par `git show` au commit de base de l'événement.

## Gestion des erreurs et reprise

Toute erreur du classement donne la voie complète. Le script qui ne tourne pas laisse une sortie vide, et l'étape M28 est
conditionnée par « autre que `documentation-only` » : elle s'exécute.

## Observabilité

Le journal du job dit la voie retenue et, pour la voie complète, le premier fichier hors liste.

## Performance et stratégie de mesure

Aucun seuil. La durée de la voie courte se lit sur la première PR documentaire, après la fusion.

## Compatibilité, migration et retour arrière

Sans effet sur le produit. Retour arrière : retirer la condition ; la voie complète redevient la seule.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Non applicable : un seul workflow et un fichier de liste ; la vue d'activité montre tout ce qui interagit | | | |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : pour un workflow, la vue d'activité remplace la séquence | | | |
| Activité ou décision | flowchart (activité) | Comment la CI choisit-elle la voie d'une exécution ? | Distribution et CI | les trois | page durable ; `docs/developer/BUILD_AND_TEST.md` |
| Domaine et ports | classDiagram (UML) | Non applicable | | | |
| États | stateDiagram-v2 (UML) | Non applicable | | | |
| Persistance | erDiagram (entité-relation) | Non applicable | | | |
| Paquets et modules | flowchart (paquets) | Non applicable | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable | | | |
| Déploiement | flowchart (déploiement) | Non applicable : mêmes runners | | | |
| Contexte externe | C4Context (C4) | Non applicable | | | |

### Comment la CI choisit-elle la voie d'une exécution ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : les trois exigences de `documentation-only-change-lane`

```mermaid
flowchart TD
    e(["Déclenchement de ci.yml"]) --> pr{"Événement pull_request ?"}
    pr -->|"non"| full["Voie complète : M21 sur Linux, M28 sur Windows"]
    pr -->|"oui"| diff{"Liste de la base lue, fichiers modifiés établis, au moins un ?"}
    diff -->|"non"| full
    diff -->|"oui"| tous{"Tous dans la liste documentaire de la base ?"}
    tous -->|"non"| full
    tous -->|"oui"| court["Voie courte : M21 sur Linux, clean verify sur Windows"]
    court --> verdict(["Contrôles exact-head : verdict rendu"])
    full --> verdict
```

Une seule branche mène à la voie courte : c'est le sens de « échoue fermé ».

## Décisions

### D1 : la voie courte exécute le réacteur entier
- **Nature** : [DÉCISION]
- **Exigences servies** : Une pull request de documentation seule exécute la voie courte
- **Choix** : jambe Linux inchangée ; jambe Windows : tests des scripts et `./mvnw clean verify`, sans le gate M28.
- **Alternatives écartées** : la seule suite d'architecture sur Linux (GEN-0133 exige le réacteur sur les deux systèmes à
  chaque pull request, et des tests d'autres modules lisent `docs/`) ; ne lancer que les tests « documentaires » par motif de nom (une règle sur un texte porte
  n'importe quel nom ; la sélection serait un gate affaibli).
- **Compromis** : seul le temps des installeurs est gagné.
- **ADR** : GEN-0133, point 4, respecté.

### D2 : mêmes jobs, étapes conditionnelles
- **Nature** : [DÉCISION]
- **Exigences servies** : Une pull request de documentation seule exécute la voie courte
- **Choix** : le job `verify` garde son nom et sa matrice ; ses étapes lourdes portent une condition.
- **Alternatives écartées** : filtre `paths` au niveau du déclencheur (un contrôle requis qui ne démarre pas reste « en
  attente » et bloque la fusion) ; second workflow (deux jeux de noms de contrôles).
- **Compromis** : une condition par étape lourde à relire.
- **ADR** : non concerné.

### D3 : classement par exclusion, liste lue de la base
- **Nature** : [DÉCISION]
- **Exigences servies** : Le classement d'une pull request échoue fermé
- **Choix** : la voie courte n'est accordée que si chaque fichier est reconnu ; toute incertitude donne la voie complète.
  La comparaison se fait sans détection de renommage : un script déplacé dans `docs/` compte à son ancien chemin. Seule la
  jambe Windows classe, car aucune étape Linux n'en dépend.
- **Alternatives écartées** : liste de chemins « de code » qui déclenchent la voie complète (un chemin oublié allège la
  preuve en silence).
- **Compromis** : une PR mixte paie toujours le plein tarif.
- **ADR** : non concerné.

### D4 : la liste est gardée par une assertion textuelle
- **Nature** : [DÉCISION]
- **Exigences servies** : La liste des chemins documentaires est déclarée une fois et gardée
- **Choix** : test qui refuse dans la liste tout motif recouvrant un module du réacteur, `scripts/`, `config/`, `.github/`,
  `.mvn/`, `contracts/`, un POM ou le wrapper, et tout fichier admis qui est exécutable, un contrat OpenAPI ou lu par le gate
  M28 ; intention : la voie courte ne s'étend jamais à ce qui s'exécute (skill
  `enforcement-choice`).
- **Alternatives écartées** : revue seule.
- **Compromis** : la liste des interdits est elle-même à tenir ; le test lit les modules du POM racine plutôt qu'une copie.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| `ci.yml` porte la version produit en dur dans deux commandes | `ci.yml` | `nightly.yml`, qui la lit du POM | hors périmètre ; signalé aussi par `rehearse-the-tag-time-installer-gate-before-tagging` |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| … exécute la voie courte | les deux | `DocumentationOnlyLaneContractTest#eachLaneRunsItsSteps`, `#aLaneThatLosesOrGainsAStepIsRefused`, `#everyRequiredCheckAlwaysReportsUnderItsName` ; première PR documentaire | écrit ; constat manuel, après la fusion |
| Le classement … échoue fermé | les cinq | `scripts/tests/test_classify_pull_request_lane.py` | écrit, vu rouge avant le script |
| La liste … déclarée une fois et gardée | les deux | `DocumentationOnlyLaneContractTest#theListAdmitsDocumentationOnly`, `#aPathThatIsNotDocumentationIsRefusedByName` | écrit, violation plantée |

## Documentation durable et diagrammes à mettre à jour

Page durable `documentation-only-change-lane.md` ; `docs/developer/BUILD_AND_TEST.md` ; `scripts/README.md` ;
`.claude/rules/build.md`.

## Questions ouvertes

Tranchées par le mainteneur le 2026-12-25, à la préparation de la campagne PREMIER-CONTACT :

- Liste : `docs/**`, les `*.md` de la racine et `openspec/**`, sauf `docs/developer/reference/openapi/` et les pages que lit
  le gate M28. `.claude/` en est absent. Les règles Archgate `docs/architecture/adr/*.rules.ts` en sont retirées aussi : ce
  sont des scripts, que l'exigence interdit dans la liste ; le retrait ne fait que rendre la voie complète.
- Couverture différentielle : l'étape reste, elle constate zéro ligne Java.
