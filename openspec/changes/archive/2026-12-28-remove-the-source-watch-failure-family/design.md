# Conception : retirer la famille d'échecs `source-watch`

**Profil :** complet — une règle d'architecture est ajoutée ; aucun comportement du produit ne change, donc chaque rubrique est brève.

## Contexte

- [EXISTANT VÉRIFIÉ] `SuppressedFailureFamily` déclare `SOURCE_WATCH`, qu'aucune autre source ne nomme. Toutes les autres constantes sont
  passées à `OperationalRecorder#suppressed` ou `#suppressing` par une source principale.
- [EXISTANT VÉRIFIÉ] `SuppressedFailureTraceTest` et `SuppressedFailureCountersServedTest` parcourent `values()` : ils prouvent qu'une famille
  peut compter, pas que le produit la compte.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `suppressed-failure-trace` | Toute famille déclarée a un émetteur et une ligne d'exploitation | §Traitements, D1, D2 |

## Composants et frontières

- **Socle applicatif** : `com.morpheus.application.operability.SuppressedFailureFamily`.
- **Gates et preuves** : `SuppressedFailureFamilyEmitterArchitectureTest` (à créer), dans `com.morpheus.architecture`.

## Modèle de domaine et invariants

Sans objet : aucun type du domaine.

## Traitements et interactions

Le test lit les constantes de l'énumération. Pour chacune, il cherche dans le bytecode de production un accès au champ depuis une classe
autre que l'énumération, dans une méthode qui appelle aussi `OperationalRecorder#suppressed` ou `#suppressing`. Il lit ensuite la table
d'`OPERABILITY.md`, compare les clés dans les deux sens et vérifie le compteur de chaque ligne.

## États et transitions

Sans objet : aucun état.

## Contrats d'interface

Aucune ligne de manifeste ni d'OpenAPI. Le nom de compteur retiré n'a jamais été servi.

## Persistance et intégrité

Sans objet : les compteurs vivent en mémoire.

## Transactions, concurrence et idempotence

Sans objet : aucune écriture.

## Sécurité et isolation

Sans objet : aucune donnée exposée ne change.

## Gestion des erreurs et reprise

Le test nomme la famille ou la ligne en cause.

## Observabilité

Un compteur annoncé et jamais émis disparaît de la page. Les autres ne changent pas.

## Performance et stratégie de mesure

Sans objet : une constante de moins.

## Compatibilité, migration et retour arrière

Un tableau de bord qui citerait `failure.suppressed.source-watch` n'a jamais reçu de valeur de la version courante. Retour arrière : code
précédent.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Non applicable : les émetteurs sont déjà dessinés dans la page durable, et `source-watch` n'y figure pas | | | |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : pour un gate, la vue d'activité la remplace | | | |
| Activité ou décision | flowchart (activité) | Quand une famille déclarée ou décrite est-elle refusée ? | Socle applicatif ; Gates et preuves | `suppressed-failure-trace` › Toute famille déclarée a un émetteur et une ligne d'exploitation | `docs/developer/specifications/suppressed-failure-trace.md` |
| Domaine et ports | classDiagram (UML) | Non applicable : une constante retirée | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun état | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucune table | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune dépendance ne change | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune action | | | |
| Déploiement | flowchart (déploiement) | Non applicable : aucun processus | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### Quand une famille déclarée ou décrite est-elle refusée ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `suppressed-failure-trace` › Toute famille déclarée a un émetteur et une ligne d'exploitation

```mermaid
flowchart TD
    famille["Famille de SuppressedFailureFamily"] --> emise{"Enregistrée par une classe de production ?"}
    emise -->|"non"| refus(["Build rouge, famille nommée"])
    emise -->|"oui"| decrite{"Une seule ligne, avec son compteur, dans OPERABILITY.md ?"}
    decrite -->|"non"| refus
    decrite -->|"oui"| admise(["Admise"])
    ligne["Ligne de la table d'OPERABILITY.md"] --> declaree{"Famille déclarée ?"}
    declaree -->|"non"| refus
    declaree -->|"oui"| admise
```

`source-watch` échoue aujourd'hui à la première question.

## Décisions

### D1 : retirer la famille
- **Nature** : [PROPOSITION], conséquence d'ADR-0175
- **Exigences servies** : l'exigence couverte
- **Choix** : retirer la constante, sa Javadoc et sa ligne.
- **Alternatives écartées** : compter de nouveau (rien n'est surveillé) ; garder la ligne avec la mention « jamais émis » (un compteur sans
  usage).
- **Compromis** : aucun.
- **ADR** : ADR-0175, appliqué.

### D2 : une règle qui ferme la famille de fautes
- **Nature** : [PROPOSITION]
- **Exigences servies** : l'exigence couverte
- **Choix** : bytecode pour l'émetteur, texte pour la page. Intention : une famille annoncée est une famille que le produit émet. Une constante
  d'énumération n'est pas inlinée : son usage reste visible dans le bytecode. Une famille comparée ou nommée dans un `switch` n'est pas émise : l'appel à
  l'enregistreur est exigé dans la même méthode.
- **Alternatives écartées** : la seule suppression (l'écart est resté une question ouverte dans une page que personne ne tranchait) ; étendre
  `dead-code-refusal` à toutes les énumérations (beaucoup de constantes sont lues par `valueOf` ou par une table).
- **Compromis** : une méthode qui enregistre une famille et en cite une autre compte pour les deux ; rien ne prouve que l'appel est atteint à
  l'exécution.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Famille décrite et jamais émise | `docs/developer/OPERABILITY.md` | sources principales | D1 |
| Les notes 1.2.1 citent le compteur | `docs/user/release-notes/RELEASE_NOTES_1.2.1.md` | état cible | laissées : relevé daté |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Toute famille déclarée a un émetteur et une ligne d'exploitation | Une famille sans émetteur ; Une famille seulement citée ; Une ligne de la page sans famille ; Une famille absente de la page ; Un compteur faux dans la page | `SuppressedFailureFamilyEmitterArchitectureTest`, rouge avant la suppression, puis violations plantées | fait |
| idem | Les familles livrées | même classe, ensemble non vide | fait |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/OPERABILITY.md` : ligne retirée.
- `docs/developer/specifications/suppressed-failure-trace.md` : exigence, vue, question close, traçabilité.

## Questions ouvertes

Aucune.
