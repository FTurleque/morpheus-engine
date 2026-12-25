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

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `documentation-only-change-lane` | Une pull request de documentation seule exécute la voie courte | D1, D2 |
| `documentation-only-change-lane` | Le classement d'une pull request échoue fermé | D3 |
| `documentation-only-change-lane` | La liste des chemins documentaires est déclarée une fois et gardée | D4 |

## Composants et frontières

`.github/workflows/ci.yml` ; un fichier de liste sous `config/` [PROPOSITION d'emplacement] ; un test de contrat. Aucun
module de production.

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
interpolés dans une commande. La liste et le workflow lus sont ceux de la branche de base, pas ceux de la pull request,
pour qu'une PR ne puisse pas s'accorder elle-même la voie courte. [QUESTION] l'événement `pull_request` donne-t-il au job
la liste de la base sans extraction supplémentaire ? À vérifier dans la documentation de GitHub Actions avant 2.2.

## Gestion des erreurs et reprise

Toute erreur du classement donne la voie complète.

## Observabilité

Le journal du job dit la voie retenue et, pour la voie complète, le premier fichier hors liste.

## Performance et stratégie de mesure

Consigner la durée de la voie courte sur les premières PR. Aucun seuil.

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
    pr -->|"oui"| diff{"Liste des fichiers modifiés établie ?"}
    diff -->|"non"| full
    diff -->|"oui"| tous{"Tous dans la liste documentaire de la base ?"}
    tous -->|"non"| full
    tous -->|"oui"| court["Voie courte : suite d'architecture sur Linux"]
    court --> verdict(["Contrôles exact-head : verdict rendu"])
    full --> verdict
```

Trois des quatre branches mènent à la voie complète : c'est le sens de « échoue fermé ».

## Décisions

### D1 : la voie courte exécute la suite d'architecture entière
- **Nature** : [DÉCISION]
- **Exigences servies** : Une pull request de documentation seule exécute la voie courte
- **Choix** : `./mvnw test -pl morpheus-architecture-tests -am`, sans sélection de tests.
- **Alternatives écartées** : ne lancer que les tests « documentaires » par motif de nom (une règle sur un texte porte
  n'importe quel nom ; la sélection serait un gate affaibli).
- **Compromis** : la compilation du réacteur reste payée.
- **ADR** : non concerné.

### D2 : mêmes jobs, étapes conditionnelles
- **Nature** : [DÉCISION]
- **Exigences servies** : Une pull request de documentation seule exécute la voie courte
- **Choix** : le job `verify` garde son nom et sa matrice ; ses étapes lourdes portent une condition.
- **Alternatives écartées** : filtre `paths` au niveau du déclencheur (un contrôle requis qui ne démarre pas reste « en
  attente » et bloque la fusion) ; second workflow (deux jeux de noms de contrôles).
- **Compromis** : la jambe Windows démarre pour ne presque rien faire.
- **ADR** : non concerné.

### D3 : classement par exclusion, liste lue de la base
- **Nature** : [DÉCISION]
- **Exigences servies** : Le classement d'une pull request échoue fermé
- **Choix** : la voie courte n'est accordée que si chaque fichier est reconnu ; toute incertitude donne la voie complète.
- **Alternatives écartées** : liste de chemins « de code » qui déclenchent la voie complète (un chemin oublié allège la
  preuve en silence).
- **Compromis** : une PR mixte paie toujours le plein tarif.
- **ADR** : à proposer si le mainteneur le juge nécessaire (voir proposition).

### D4 : la liste est gardée par une assertion textuelle
- **Nature** : [DÉCISION]
- **Exigences servies** : La liste des chemins documentaires est déclarée une fois et gardée
- **Choix** : test qui refuse dans la liste tout motif recouvrant un module du réacteur, `scripts/`, `config/`, `.github/`,
  `.mvn/`, `contracts/`, un POM ou le wrapper ; intention : la voie courte ne s'étend jamais à ce qui s'exécute (skill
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
| … exécute la voie courte | les deux | deux PR d'essai (page conforme, page fautive), exécutions consignées | manuel, par le mainteneur |
| Le classement … échoue fermé | les quatre | test du script de classement (`scripts/tests/`) ; PR d'essai mixte | à écrire ; manuel |
| La liste … déclarée une fois et gardée | les deux | test de contrat, violation plantée | à écrire |

## Documentation durable et diagrammes à mettre à jour

Page durable `documentation-only-change-lane.md` ; `docs/developer/BUILD_AND_TEST.md` ; `scripts/README.md` si un script de
classement est ajouté (versions `.ps1` et `.sh` seulement s'il tourne sur les deux systèmes ; ici Linux suffit, à écrire).

## Questions ouvertes

Aucune au-delà de celles de la proposition et de la rubrique Sécurité.
