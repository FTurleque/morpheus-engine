# Conception : garder une répétition de release demandée à l'abri des autres exécutions

**Profil :** complet — le comportement d'un workflow change.

## Contexte

- [EXISTANT VÉRIFIÉ] `nightly.yml` porte `group: morpheus-nightly-${{ github.workflow }}` et `cancel-in-progress: false`, qui protège
  l'exécution en cours, pas celle qui attend.
- [EXISTANT VÉRIFIÉ] `security.yml` donne à tout événement de confiance un groupe par `github.run_id`, tenu par
  `DependencyCheckWorkflowContractTest#aTrustedRunIsNeverCancelledByAnotherTrustedRun`.
- [EXISTANT VÉRIFIÉ] `WorkflowText.concurrencyBlock` extrait le bloc pour les tests de contrat ; `ReleaseGateRehearsalContractTest`
  tient déjà la répétition.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques |
|---|---|---|
| `release-gate-rehearsal` | Une répétition demandée n'est ni annulée ni remplacée par une autre exécution | §Traitements, D1 |

## Composants et frontières

`nightly.yml` (Distribution et CI) et `ReleaseGateRehearsalContractTest` (Gates et preuves). Le test est textuel : la cible est un
fichier `.yml`.

## Modèle de domaine et invariants

Sans objet : aucun type du produit ne change.

## Traitements et interactions

```yaml
concurrency:
  group: morpheus-nightly-${{ github.event_name == 'schedule' && 'schedule' || github.run_id }}
  cancel-in-progress: false
```

Tout événement autre que le cron prend l'identifiant de l'exécution, unique et conservé par une relance.

## États et transitions

Sans objet pour le produit ; les états d'une exécution dans la file sont ceux de GitHub, montrés dans la vue d'activité.

## Contrats d'interface

Sans objet : `gh workflow run nightly.yml --ref main` ne change pas.

## Persistance et intégrité

Sans objet : les artefacts appartiennent à une exécution et ne se mêlent pas.

## Transactions, concurrence et idempotence

Deux exécutions simultanées travaillent dans des runners distincts. Leur seul point commun est le cache Maven, que chaque clé
n'écrit qu'une fois.

## Sécurité et isolation

Les permissions du workflow restent `contents: read`. Le groupe ne dépend d'aucune valeur choisie par l'appelant.

## Gestion des erreurs et reprise

Relancer les jobs en échec garde `github.run_id` : la relance reste dans le groupe de son exécution. C'est ce dont dépend le
changement `retry-a-nightly-lane-that-failed-on-infrastructure`.

## Observabilité

Sans objet : la liste des exécutions de GitHub montre les deux événements.

## Performance et stratégie de mesure

Le chevauchement augmente les téléchargements simultanés depuis Maven Central. Aucun seuil n'est posé ; la cause des refus 429
observés est traitée par le changement voisin.

## Compatibilité, migration et retour arrière

Aucune migration. Une exécution déjà en file au moment de la fusion garde l'ancien groupe.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Quel événement va dans quel groupe ? | Distribution et CI | `release-gate-rehearsal` › Une répétition demandée n'est ni annulée ni remplacée par une autre exécution | `docs/developer/specifications/release-gate-rehearsal.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : la vue d'activité de la décision la remplace, comme pour tout gate, script ou workflow | | | |
| Activité ou décision | flowchart (activité) | Que devient une exécution qui arrive pendant qu'une autre tourne ? | Distribution et CI | la même | `docs/developer/specifications/release-gate-rehearsal.md` |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type de production, port ni record ne change | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun cycle de vie persisté ne change | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma SQLite ni format persisté du produit ne change | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune dépendance entre modules n'est ajoutée ni retirée | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune commande, aucun outil MCP ni aucune route ne change | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus, port réseau ni installeur du produit ne change | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe nouveau | | | |

### Quel événement va dans quel groupe ?

Type : flowchart (vue de composants, adaptation UML) · Portée : cible · Exigences : `release-gate-rehearsal` › Une répétition demandée n'est ni annulée ni remplacée par une autre exécution

```mermaid
flowchart LR
    cron["schedule"]
    manual["workflow_dispatch"]
    subgraph nightly["nightly.yml"]
        shared["Groupe commun : morpheus-nightly-schedule"]
        own["Groupe propre : morpheus-nightly-run_id"]
        rehearsal["Jobs release-rehearsal"]
    end
    contract["ReleaseGateRehearsalContractTest"]
    cron --> shared
    manual --> own
    shared --> rehearsal
    own --> rehearsal
    contract -->|"lit le bloc concurrency"| nightly
```

Les deux déclencheurs lancent les mêmes jobs ; seul le groupe diffère.

### Que devient une exécution qui arrive pendant qu'une autre tourne ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : la même

```mermaid
flowchart TD
    A["Nouvelle exécution"] --> B{"Événement = schedule ?"}
    B -- "non" --> C["Démarre dans son propre groupe"]
    B -- "oui" --> D{"Une exécution planifiée tourne ?"}
    D -- "non" --> E["Démarre"]
    D -- "oui" --> F["Attend, sans annuler celle qui tourne"]
    F --> G{"Une autre planifiée arrive ?"}
    G -- "oui" --> H["Remplacée par la plus récente"]
    G -- "non" --> E
```

Le remplacement ne subsiste qu'entre exécutions planifiées, où la plus récente vaut mieux.

## Décisions

### D1 : Un groupe par exécution demandée, un groupe commun pour le cron

- **Nature :** [PROPOSITION], suivant l'action de l'audit
- **Exigences servies :** `release-gate-rehearsal` › Une répétition demandée n'est ni annulée ni remplacée par une autre exécution
- **Choix :** la clé ci-dessus.
- **Alternatives écartées :** une clé par commit, qui ferait encore partager un groupe au cron et à la répétition de la tête de `main` ;
  la file étendue de GitHub (`queue: max`), qui évite l'annulation mais fait attendre la répétition derrière la nocturne ; un workflow
  séparé pour la répétition, qui double les jobs à tenir égaux à `release.yml`.
- **Compromis :** plusieurs exécutions peuvent occuper les runners en même temps.
- **ADR :** non concerné : réglage d'un workflow, réversible en une ligne.

## Écarts constatés

Aucun : le workflow est celui que l'audit décrit.

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Une répétition demandée n'est ni annulée ni remplacée par une autre exécution | Groupe commun réintroduit | `ReleaseGateRehearsalContractTest`, méthode et violations plantées | à écrire |
| idem | Le cron arrive pendant une répétition ; Deux répétitions demandées | deux lancements simultanés, `gh run list` | manuelle, après la fusion |
| idem | Deux exécutions planifiées | règle de concurrence de GitHub, clé tenue par le test | texte seul, à écrire comme limite |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/release-gate-rehearsal.md` ; `docs/project/validation/RELEASE_QUALIFICATION.md`, « Avant le tag ».

## Questions ouvertes

Aucune.
