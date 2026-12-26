# Conception : signaler les exigences sans scénario dans le rapport qualité

**Profil :** complet — le contenu d'une lecture publique change sur deux surfaces.

## Contexte

- [EXISTANT VÉRIFIÉ] `QualityReportService` compose `RequirementQualityService`, `TaskQualityService`,
  `AcceptanceQualityService`, `ChangeCompletenessService` et `DecisionReferenceQualityService`.
- [EXISTANT VÉRIFIÉ] `QualityFindingCode` : dix-sept codes, aucun sur les scénarios.
- [EXISTANT VÉRIFIÉ] `MorpheusQualityCli` imprime `requirementCoverage`, `taskCoverage` et `acceptance` par
  `CoverageRatioStatus` : un ratio sur une population vide n'est pas imprimé comme un nombre.
- [EXISTANT VÉRIFIÉ] `quality-report-traceability-cost` et `QualityReportReadCostTest` bornent les lectures du rapport.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `requirement-scenario-coverage` | Une exigence courante sans scénario est un constat du rapport qualité | D1, D2 |
| `requirement-scenario-coverage` | La couverture par les scénarios est mesurée ou dite non mesurée | D3 |
| `requirement-scenario-coverage` | Un scénario n'est jamais compté comme critère d'acceptation | D4 |

## Composants et frontières

`morpheus-application`, paquet `quality` : un service de couverture par les scénarios, composé par `QualityReportService` ;
une valeur de plus dans `QualityFindingCode` ; un champ de plus dans `QualityReportMetrics`. Les trois assembleurs du
rapport (`MorpheusQualityCli`, `MorpheusDiagnosticsApiService`, `PolicyRuntimeServices`) passent le nouveau service.
Frontière : `LayerDependencyTest`.

## Modèle de domaine et invariants

Sans objet pour le domaine. Invariant du rapport : statut non mesuré implique aucun constat de ce code.

## Traitements et interactions

Voir la séquence.

## États et transitions

Sans objet.

## Contrats d'interface

`quality` : un champ `scenarioCoverage` dans la ligne texte et dans le JSON [PROPOSITION de nom]. Route de diagnostics :
même champ, même code de constat, énumération d'OpenAPI complétée. Manifeste : inchangé.

## Persistance et intégrité

Sans objet : lecture de `snapshot_scenarios` par le port de contenu existant.

## Transactions, concurrence et idempotence

Lecture seule sur un snapshot publié.

## Sécurité et isolation

Le constat nomme une exigence par son identifiant et son titre, déjà publics dans les mêmes réponses.

## Gestion des erreurs et reprise

Sans objet.

## Observabilité

Sans objet.

## Performance et stratégie de mesure

Une lecture des scénarios du snapshot de plus, une fois (`quality-report-traceability-cost`). Stratégie :
`QualityReportReadCostTest` étendu compte cette lecture ; budget M19 du rapport rejoué, sans seuil modifié.

## Compatibilité, migration et retour arrière

Un lecteur strict de l'énumération des codes voit une valeur nouvelle : à signaler dans les notes de version. Retour
arrière sans perte.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Où le nouveau service s'insère-t-il ? | Requêtes et analyse, surfaces | les trois | page durable |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : le parcours du rapport ne change pas, un service de plus est composé ; la vue d'activité porte la règle | | | |
| Activité ou décision | flowchart (activité) | Quand le constat est-il émis, et quand la mesure est-elle refusée ? | Requêtes et analyse | les trois | page durable |
| Domaine et ports | classDiagram (UML) | Non applicable : une valeur d'énumération et un champ, sans relation nouvelle | | | |
| États | stateDiagram-v2 (UML) | Non applicable | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun schéma | | | |
| Paquets et modules | flowchart (paquets) | Non applicable | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune commande nouvelle | | | |
| Déploiement | flowchart (déploiement) | Non applicable | | | |
| Contexte externe | C4Context (C4) | Non applicable | | | |

### Où le nouveau service s'insère-t-il ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : les trois exigences de `requirement-scenario-coverage`

```mermaid
flowchart TB
    subgraph surfaces["Surfaces"]
        cli["MorpheusQualityCli"]
        api["MorpheusDiagnosticsApiService"]
        policy["PolicyRuntimeServices"]
    end
    subgraph quality["Requêtes et analyse : paquet quality"]
        report["QualityReportService"]
        req["RequirementQualityService"]
        acc["AcceptanceQualityService"]
        scen["Service de couverture par les scénarios (cible)"]
    end
    content{{"port du contenu publié"}}
    cli --> report
    api --> report
    policy --> report
    report --> req
    report --> acc
    report -.->|"cible"| scen
    scen -.-> content
    acc --> content
```

Aucune flèche ne relie le nouveau service à `AcceptanceQualityService` : les deux mesures ne se lisent pas l'une l'autre.

### Quand le constat est-il émis, et quand la mesure est-elle refusée ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : les trois exigences de `requirement-scenario-coverage`

```mermaid
flowchart TD
    d(["Snapshot publié"]) --> lus{"Catégorie des scénarios lue ?"}
    lus -->|"non"| nd["Statut : mesure non disponible, aucun constat"]
    lus -->|"oui"| pop{"Au moins une exigence courante ?"}
    pop -->|"non"| vide["Statut : population vide"]
    pop -->|"oui"| each["Pour chaque exigence : un scénario la référence ?"]
    each -->|"non"| f["Constat REQUIREMENT_WITHOUT_SCENARIO"]
    each -->|"oui"| ok["Comptée couverte"]
    f --> m(["Ratio mesuré"])
    ok --> m
```

## Décisions

### D1 : un service distinct dans le paquet `quality`
- **Nature** : [DÉCISION]
- **Exigences servies** : Une exigence courante sans scénario est un constat du rapport qualité
- **Choix** : service propre, composé comme ses voisins.
- **Alternatives écartées** : l'ajouter à `AcceptanceQualityService` (mêlerait deux notions que l'exigence 3 sépare).
- **Compromis** : un sixième collaborateur du rapport, à passer par trois assembleurs.
- **ADR** : non concerné.

### D2 : constat informatif
- **Nature** : [DÉCISION]
- **Exigences servies** : Une exigence courante sans scénario est un constat du rapport qualité
- **Choix** : constat d'information, comme `ORPHAN_REQUIREMENT`, hors de toute décision de transition.
- **Alternatives écartées** : constat bloquant (une absence d'information deviendrait un verdict).
- **Compromis** : un projet peut l'ignorer.
- **ADR** : non concerné.

### D3 : « non lue » se distingue de « zéro »
- **Nature** : [DÉCISION]
- **Exigences servies** : La couverture par les scénarios est mesurée ou dite non mesurée
- **Choix** : une valeur nouvelle de `CoverageRatioStatus` dit qu'aucun scénario n'est observé dans le snapshot ; elle vaut
  dès que le snapshot a des exigences et aucun scénario, et aucun constat n'est alors émis. [EXISTANT VÉRIFIÉ] aucun store
  ne garde le `ReadCategoryReport` : `ProjectContentIngestion` s'en sert pour refuser une lecture incomplète, puis l'oublie.
- **Alternatives écartées** : persister le rapport de catégories (migration pour une seule mesure) ; afficher 0 % (faux pour
  un provider qui ne lit pas les scénarios).
- **Compromis** : un projet OpenSpec dont aucune exigence n'a de scénario lit « non mesuré » au lieu de zéro ; le libellé dit
  que l'absence et la non-lecture ne se distinguent pas.
- **ADR** : ADR-0124, points 4 et 9.

### D4 : aucune lecture croisée avec l'acceptation
- **Nature** : [DÉCISION]
- **Exigences servies** : Un scénario n'est jamais compté comme critère d'acceptation
- **Choix** : tenu par un test de comportement (scénarios présents, `NO_CRITERIA` inchangé).
- **Alternatives écartées** : règle ArchUnit entre deux classes d'un même paquet (trop fine pour valoir son coût).
- **Compromis** : aucun.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Le rapport qualité est assemblé à trois endroits | `MorpheusQualityCli`, `MorpheusDiagnosticsApiService` | `PolicyRuntimeServices` | traité par `serve-the-quality-report-and-change-analysis-to-mcp-clients` ; ici, les trois sont mis à jour |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Une exigence courante sans scénario … | les trois | tests du service ; `MorpheusCliTest` ; test d'API des diagnostics | à écrire |
| La couverture … mesurée ou dite non mesurée | les trois | tests du service | à écrire |
| Un scénario n'est jamais compté … | Scénarios présents, aucun critère | test de `QualityReportService` | à écrire |
| coût | — | `QualityReportReadCostTest` étendu | existant, à compléter |

## Documentation durable et diagrammes à mettre à jour

Page durable `requirement-scenario-coverage.md` ; `docs/user/CLI.md` ; OpenAPI ; notes de version.

## Questions ouvertes

Tranchées par le mainteneur le 2026-12-25, à la préparation de la campagne PREMIER-CONTACT :

- Champ de la mesure : le provider Markdown lit les scénarios. Un snapshot qui n'en porte aucun vaut « non mesuré », sans
  persistance nouvelle (D3).
