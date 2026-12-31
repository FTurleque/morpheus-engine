# Conception : contrôler les tests que citent les pages de spécification

**Profil :** complet, un gate de build est ajouté.

## Contexte

- [EXISTANT VÉRIFIÉ] `AdrSourceCitationTest` juge les chemins et les tests cités par les ADR en vigueur. Il ne relie une
  méthode à sa classe que dans un même span de code.
- [EXISTANT VÉRIFIÉ] Les pages de spécification emploient trois formes : `Classe#méthode` ; un lien dont le libellé est la
  classe, ou un alias d'une lettre, suivi de `#méthode` ; `#méthode` seule, dans une suite de preuves ou une ligne « même
  classe ». Une méthode seule n'appartient pas toujours à la dernière classe nommée au-dessus.
- [EXISTANT VÉRIFIÉ] Plusieurs preuves sont des tests Python de `scripts/tests/`.
- [EXISTANT VÉRIFIÉ] Un relevé du 27 décembre 2026 cherche chaque `#méthode` seule dans tous les tests : trois n'y sont pas
  déclarées, et ce sont trois des quatre du constat. La quatrième est accolée à une classe qui ne la déclare pas.
- [EXISTANT VÉRIFIÉ] Tous les noms de changement datés de ces pages désignent un dossier d'archive existant.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `stated-fact-currency` | Un test cité par une page de spécification DOIT exister avec la méthode nommée | D1, D2, D3 |
| `stated-fact-currency` | Une page de spécification DOIT nommer un changement qui existe | D4 |

## Composants et frontières

Un test et un lecteur partagé dans `morpheus-architecture-tests`. Aucun module de production ne change. Voir la vue de composants.

## Modèle de domaine et invariants

Sans objet : aucun type de production ne change.

## Traitements et interactions

Le contrôle lit chaque page hors blocs clôturés, classe ses spans, puis cherche chaque classe et chaque méthode dans les tests Java et Python. Voir la vue d'activité.

## États et transitions

Sans objet : aucun cycle de vie.

## Contrats d'interface

Sans objet : aucune surface publique ne change.

## Persistance et intégrité

Sans objet : aucune donnée persistée.

## Transactions, concurrence et idempotence

Sans objet : aucun traitement concurrent.

## Sécurité et isolation

Sans objet : lecture de fichiers suivis du dépôt, sans donnée externe.

## Gestion des erreurs et reprise

Toutes les citations fautives sont rendues en une fois. Quand la méthode existe dans une autre classe, le message la nomme.

## Observabilité

Sans objet : aucun journal ni compteur du produit.

## Performance et stratégie de mesure

Les tests du dépôt sont lus une fois et leurs déclarations indexées. La durée de la classe est relevée dans le rapport Surefire ; aucun seuil n'est posé.

## Compatibilité, migration et retour arrière

Sans effet sur le produit. L'archivage d'un changement cité comme actif demande de mettre la page à jour, ce que prévoit déjà la consigne d'archivage.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Quels éléments jugent une citation ? | Gates et preuves | `stated-fact-currency` › Un test cité par une page de spécification DOIT exister avec la méthode nommée ; `stated-fact-currency` › Une page de spécification DOIT nommer un changement qui existe | `docs/developer/specifications/stated-fact-currency.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : pour un gate, la vue d'activité remplace la séquence | — | — | — |
| Activité ou décision | flowchart (activité, adaptation UML) | Quand une citation est-elle refusée ? | Gates et preuves | `stated-fact-currency` › Un test cité par une page de spécification DOIT exister avec la méthode nommée ; `stated-fact-currency` › Une page de spécification DOIT nommer un changement qui existe | `docs/developer/specifications/stated-fact-currency.md` |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type de production ne change | — | — | — |
| États | stateDiagram-v2 (UML) | Non applicable : aucun cycle de vie | — | — | — |
| Persistance | erDiagram (entité-relation) | Non applicable : aucune donnée persistée | — | — | — |
| Paquets et modules | flowchart (paquets, adaptation UML) | Non applicable : aucune dépendance entre modules ni paquets ne change | — | — | — |
| Cas d'utilisation | flowchart (cas d'utilisation, adaptation UML) | Non applicable : aucune commande, aucun outil, aucune route n'est ajouté | — | — | — |
| Déploiement | flowchart (déploiement, adaptation UML) | Non applicable : aucun processus ni installeur ne change | — | — | — |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | — | — | — |

### Quels éléments jugent une citation ?

Type : flowchart (composants, adaptation UML) · Portée : existant (plein) et cible (pointillé) · Exigences : `stated-fact-currency` › Un test cité par une page de spécification DOIT exister avec la méthode nommée ; `stated-fact-currency` › Une page de spécification DOIT nommer un changement qui existe

```mermaid
flowchart LR
    subgraph docs["Documentation"]
        adr["docs/architecture/adr"]
        spec["docs/developer/specifications"]
    end
    subgraph gates["Gates et preuves"]
        a["AdrSourceCitationTest"]
        s["SpecificationPageCitationTest (à écrire)"]
        l["Lecteur de citations partagé (à créer)"]
    end
    subgraph src["Sources"]
        j["src/test/java des modules"]
        p["scripts/tests"]
        o["openspec/changes"]
    end
    a -->|"lit"| adr
    a -.-> l
    s -.->|"lit"| spec
    s -.-> l
    l -.-> j
    s -.-> p
    s -.-> o
```

Le lecteur partagé vient d'une extraction de `AdrSourceCitationTest` : spans de code, forme d'un nom de test, déclaration
d'un membre. Chaque test garde son périmètre et sa liste de mentions.

### Quand une citation est-elle refusée ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `stated-fact-currency` › Un test cité par une page de spécification DOIT exister avec la méthode nommée ; `stated-fact-currency` › Une page de spécification DOIT nommer un changement qui existe

```mermaid
flowchart TD
    a(["Citation hors bloc clôturé"]) --> b{"Quelle forme ?"}
    b -->|"classe, avec ou sans méthode accolée"| c{"Classe de test connue ?"}
    c -->|"non"| m{"Mention avec sa raison ?"}
    m -->|"oui"| ok["Admise"]
    m -->|"non"| ko["Échec : page, ligne, citation"]
    c -->|"oui"| d{"Méthode accolée déclarée par cette classe ?"}
    d -->|"oui, ou aucune méthode"| ok
    d -->|"non"| ko
    b -->|"méthode seule"| e{"Déclarée par un test du dépôt ?"}
    e -->|"oui"| ok
    e -->|"non"| ko
    b -->|"changement"| f{"Nommé, et dossier présent ?"}
    f -->|"oui"| ok
    f -->|"non"| ko
```

Une méthode seule est admise dès qu'un test la déclare. La comparer à la classe écrite au-dessus refuserait des pages
justes, dont la suite de preuves change de classe par un alias.

## Décisions

### D1 : partager le lecteur d'`AdrSourceCitationTest`

- **Nature** : [PROPOSITION]
- **Exigences servies** : Un test cité par une page de spécification DOIT exister avec la méthode nommée
- **Choix** : extraire du test existant la lecture des spans et la recherche d'une déclaration dans une classe de support du même module, sans changer ses cas ni ses messages. Le contrôle est textuel, Markdown n'étant pas du bytecode ; intention : une preuve citée se retrouve.
- **Alternatives écartées** : copier le lecteur (deux analyseurs qui divergeraient) ; élargir `AdrSourceCitationTest` aux deux dossiers (il porte l'exigence des ADR et ses propres mentions).
- **Compromis** : l'extraction touche un gate existant : ses cas passent inchangés avant et après.
- **ADR** : non concerné.

### D2 : chercher une méthode seule dans tous les tests

- **Nature** : [PROPOSITION]
- **Exigences servies** : Un test cité par une page de spécification DOIT exister avec la méthode nommée
- **Choix** : une méthode accolée à sa classe, ou à un lien vers elle, est jugée dans cette classe ; une méthode seule l'est dans tout le dépôt, tests Python compris.
- **Alternatives écartées** : la rattacher à la dernière classe citée (des dizaines de lignes justes seraient refusées) ; récrire toutes les pages au format `Classe#méthode` (gros diff sans gain pour le lecteur).
- **Compromis** : une méthode seule qui change de classe en gardant son nom n'est pas signalée.
- **ADR** : non concerné.

### D3 : placer l'exigence dans `stated-fact-currency`

- **Nature** : [PROPOSITION]
- **Exigences servies** : Un test cité par une page de spécification DOIT exister avec la méthode nommée ; Une page de spécification DOIT nommer un changement qui existe
- **Choix** : cette capacité tient déjà les faits qu'un document vivant recopie, dont les paquets cités par un changement.
- **Alternatives écartées** : `decision-record-source-citations` (son objet et ses titres se limitent aux ADR) ; une capacité nouvelle (même propriété, même public).
- **Compromis** : la capacité grossit ; ses exigences restent indépendantes.
- **ADR** : non concerné.

### D4 : juger le changement dans la colonne de traçabilité

- **Nature** : [PROPOSITION]
- **Exigences servies** : Une page de spécification DOIT nommer un changement qui existe
- **Choix** : « changement actif » n'est refusé que dans la colonne du changement. Les noms datés sont jugés partout, un nom daté n'ayant qu'un sens.
- **Alternatives écartées** : interdire l'expression dans la prose (plusieurs pages l'emploient pour parler d'OpenSpec lui-même).
- **Compromis** : un changement cité sans date et sans le mot « actif » n'est pas jugé.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| R4 cite `aLevelTwoLineInsideACodeFenceNeitherEndsTheSectionNorWarns` | `openspec-provider-reading.md` | `OpenSpecRequirementDeltaReaderTest#aLevelTwoLineInsideACodeFenceNeitherEndsTheSectionNorTheRequirementNorWarns` | corrigé ici |
| R6 cite une méthode `aSyncRefused…` de l'API | `openspec-provider-reading.md` | `MorpheusApiProjectSyncIntegrationTest#aRegistrationRefusedForAnUnsupportedSchemaSaysWhatWouldMakeItReadable` | corrigé ici |
| R1 cite `aWholeDocumentIsCheckedForItsEncodedBytesAndItsLines` | `provider-ingestion-budget.md` | méthode retirée ; `ProviderIngestionBudgetPrecisionTest#aDocumentReadIsNeverAttributedToTheEvidenceBudget`, déjà citée, porte le scénario | remplacée ici par `ProviderIngestionBudgetTest#sessionRejectsOversizedDocumentWithoutAdvancingCounters`, qui porte le refus du document |
| `aRequirementWithoutAScenarioCountsAmongTheFindingsAndInNoOtherMetric` | `requirement-scenario-coverage.md` | `QualityThresholdFactTest#aRequirementWithoutAScenarioIsReportedAndCountsInNoMetric`, dont le sens diffère : le constat ne compte dans aucune mesure | corrigé ici, phrase voisine relue |
| « changement actif » pour un travail archivé | quatre pages | dossiers `2026-12-26-…` de l'archive, nommés en tête de ces pages | corrigé ici |
| La Javadoc de `PublicSurfaceManifestCoversEveryServedCliCommandTest` cite `CliCommandPathsAreRoutedTest`, inexistante | `public-surface-convergence.md`, qui le signale | dépôt | Javadoc et page corrigées ici ; absent du constat d'audit |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Un test cité par une page de spécification DOIT exister avec la méthode nommée | Les pages de la révision courante citent des tests qui existent | `SpecificationPageCitationTest`, sur le dépôt | à écrire |
| Un test cité par une page de spécification DOIT exister avec la méthode nommée | les six autres | même classe, arbres plantés | à écrire |
| Une page de spécification DOIT nommer un changement qui existe | les quatre | même classe, sur le dépôt et arbres plantés | à écrire |
| `decision-record-source-citations`, inchangée | les siens | `AdrSourceCitationTest`, cas inchangés | existant |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/specifications/stated-fact-currency.md` (objet, deux exigences, deux vues, traçabilité) ; `docs/developer/specifications/README.md` (conventions : la preuve et le changement sont contrôlés) ; les pages corrigées.

## Questions ouvertes

Aucune.
