# Conception : ne compter que les avertissements et les erreurs dans la métrique de règle FINDINGS

**Profil :** complet — le verdict d'une règle existante peut changer.

## Contexte

- [EXISTANT VÉRIFIÉ] `DefaultPolicyFactResolver#quality` rend `metrics.totalFindings()` pour `FINDINGS`.
- [EXISTANT VÉRIFIÉ] `QualityReportMetrics` porte `findingsBySeverity`, et refuse une répartition dont la somme n'est pas
  `totalFindings`.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `policy-findings-metric` | La métrique FINDINGS ne compte que les avertissements et les erreurs | D1, D2 |

## Composants et frontières

`morpheus-application` : `quality.QualityReportMetrics` gagne une lecture dérivée ; `policy.DefaultPolicyFactResolver` la lit.
Aucune arête nouvelle entre paquets.

## Modèle de domaine et invariants

Sans objet pour le domaine : `DiagnosticSeverity` ne change pas. `FINDINGS` est au plus égal à `totalFindings`.

## Traitements et interactions

Voir la vue d'activité.

## États et transitions

Sans objet : aucun cycle de vie.

## Contrats d'interface

Aucun champ, argument ni code nouveau. OpenAPI M25 décrit ce que `FINDINGS` compte.

## Persistance et intégrité

Sans objet : la valeur est calculée à l'évaluation. Un audit enregistré garde la sienne.

## Transactions, concurrence et idempotence

Lecture seule sur un snapshot publié.

## Sécurité et isolation

Sans objet : aucune entrée ni réponse nouvelle.

## Gestion des erreurs et reprise

Sans objet : les cas `UNKNOWN` et `NOT_APPLICABLE` ne changent pas.

## Observabilité

La raison du fait garde sa forme, `quality metric FINDINGS=<valeur> …`.

## Performance et stratégie de mesure

Aucune lecture de plus : la répartition est déjà calculée avec le rapport.

## Compatibilité, migration et retour arrière

Une règle `FINDINGS LTE n` peut passer de `BLOCK` à `PASS` ; une règle `FINDINGS GTE n` peut faire l'inverse. Le guide de
mise à niveau 1.2.5 le dit. Retour arrière sans perte de données.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui compte les constats qu'une règle juge ? | Gouvernance et portefeuille, Requêtes et analyse | `policy-findings-metric` › La métrique FINDINGS ne compte que les avertissements et les erreurs | page durable |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : les appels sont ceux de `policy-evaluation-cost`, inchangés ; la vue d'activité porte la règle | | | |
| Activité ou décision | flowchart (activité) | Quel constat une règle FINDINGS compte-t-elle ? | Gouvernance et portefeuille | la même | page durable |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type ni relation nouvelle | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun cycle de vie | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune dépendance nouvelle | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune commande nouvelle | | | |
| Déploiement | flowchart (déploiement) | Non applicable | | | |
| Contexte externe | C4Context (C4) | Non applicable | | | |

### Qui compte les constats qu'une règle juge ?

Type : flowchart (composants, adaptation UML) · Portée : existant et cible · Exigence : La métrique FINDINGS ne compte que les
avertissements et les erreurs

```mermaid
flowchart LR
    subgraph gouvernance["Gouvernance et portefeuille"]
        evaluation["PolicyEvaluationService"]
        resolver["DefaultPolicyFactResolver"]
    end
    subgraph analyse["Requêtes et analyse"]
        report["QualityReportService"]
        metrics["QualityReportMetrics"]
    end
    evaluation --> resolver
    resolver -->|"assess"| report
    report --> metrics
    resolver -->|"findingsAboveInformation"| metrics
```

`QualityReportMetrics` déduit le compte de sa répartition par gravité. Le résolveur le lit et ne connaît aucune gravité.

### Quel constat une règle FINDINGS compte-t-elle ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigence : La métrique FINDINGS ne compte que les
avertissements et les erreurs

```mermaid
flowchart TD
    snapshot{"snapshot ACTIVE ?"} -- "non" --> inconnu["UNKNOWN"]
    snapshot -- "oui" --> constat["constat du rapport qualité"]
    constat --> total["compté dans totalFindings"]
    total --> gravite{"gravité INFO ?"}
    gravite -- "oui" --> ignore["absent de FINDINGS"]
    gravite -- "non : WARNING et au-delà" --> compte["compté dans FINDINGS"]
    compte --> seuil{"seuil de la règle tenu ?"}
    ignore --> seuil
    seuil -- "oui" --> passe["PASS"]
    seuil -- "non" --> echec["FAIL"]
```

Un compte de zéro est une mesure : seule l'absence de snapshot `ACTIVE` rend le fait inconnu.

## Décisions

### D1 : une information ne compte dans aucune règle FINDINGS
- **Nature** : [DÉCISION] du mainteneur, 2026-12-26.
- **Exigences servies** : La métrique FINDINGS ne compte que les avertissements et les erreurs
- **Choix** : tout constat `INFO` est écarté, quel que soit son code.
- **Alternatives écartées** : tout compter (un code informatif ajouté au rapport bloque un projet conforme) ; n'écarter que
  `REQUIREMENT_WITHOUT_SCENARIO` (une exception par code, à revoir à chaque ajout).
- **Compromis** : un critère d'acceptation à l'état inconnu ou une complétude partiellement observable ne se voit plus par
  `FINDINGS`. Il reste dans le rapport.
- **ADR** : non concerné.

### D2 : le compte appartient à `QualityReportMetrics`
- **Nature** : [DÉCISION]
- **Exigences servies** : la même
- **Choix** : `findingsAboveInformation()` retire du total les constats `INFO` de la répartition.
- **Alternatives écartées** : filtrer les constats dans le résolveur (second propriétaire de la répartition) ; ajouter un
  composant au record (il se déduit, et changerait la forme publique du rapport).
- **Compromis** : aucun.
- **ADR** : non concerné.

## Écarts constatés

Aucun ADR ni spec consolidée ne fixait l'ancien comportement ; il était décrit par `POLICY_PACKS.md`,
`POLICY_PLATFORM.md` et `requirement-scenario-coverage.md`, corrigés ici.

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| La métrique FINDINGS … | Le seul constat est une information | `QualityThresholdFactTest#aSnapshotWhoseOnlyFindingIsInformationalPassesTheNoFindingsRule` | écrit |
| La métrique FINDINGS … | Un avertissement compte | `QualityThresholdFactTest#aRequirementWithoutAScenarioIsReportedAndCountsInNoMetric` | écrit |
| La métrique FINDINGS … | Aucun constat | `QualityThresholdFactTest#everyCountMetricIsMeasuredOnAnEmptySnapshot` | écrit |

## Documentation durable et diagrammes à mettre à jour

Page durable `policy-findings-metric.md` et son index ; `requirement-scenario-coverage.md` ; `docs/developer/POLICY_PLATFORM.md` ;
`docs/user/POLICY_PACKS.md` ; `docs/user/UPGRADE_1_2_5.md` ; OpenAPI M25.

## Questions ouvertes

Aucune.
