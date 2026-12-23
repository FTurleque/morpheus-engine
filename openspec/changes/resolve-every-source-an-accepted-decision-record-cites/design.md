# Conception : résoudre chaque source que cite un ADR en vigueur

Conception allégée : un contrôle de cohérence ajouté, aucun code de production touché.

## Contexte

- [EXISTANT VÉRIFIÉ] Mesuré le 23/12/2026 sur `b2f32d14` : hors `docs/project/`, quatre chemins cités ne se résolvent pas,
  un exemple (`a/b/spec.md`) et trois entrées d'archive JAR (`….class`). Tous les tests cités existent, méthode comprise.
- [EXISTANT VÉRIFIÉ] Deux ADR citent `docs/project/audits/2026-11-17/findings.md`, un relevé daté : son contenu décrit la date qu'il porte, et il peut être déplacé ou retiré sans que la décision change.
- [EXISTANT VÉRIFIÉ] `RepositoryTree.files(root)` est le seul parcours admis de l'arbre (`RepositoryTreeOwnershipTest`).

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `decision-record-source-citations` | Un chemin cité par un ADR en vigueur existe dans le dépôt | D1, D2 |
| `decision-record-source-citations` | Un test cité par un ADR en vigueur existe avec la méthode nommée | D1 |
| `decision-record-source-citations` | Une mention qui ne désigne pas une source est listée avec sa raison | D3 |

## Composants et frontières

`AdrSourceCitationTest` (à écrire), paquet racine de `morpheus-architecture-tests`, à côté d'`AdrIndexCoherenceTest`. Le
marqueur `@CoherenceCheck` suit la propriété que dérive `CoherenceCheckMarkerTest` : la classe lit des noms de fichiers et
des sources de test, aucune source de production.

## Décisions

### D1 : ne juger que des formes reconnaissables
- **Nature** : [DÉCISION]
- **Exigences servies** : les deux premières
- **Choix** : un span est un chemin s'il ne contient que des segments de nom séparés par `/` et finit par une extension ou
  s'ouvre par un dossier de la racine ; il est un test si son nom de classe finit par `Test`, `Gate` ou `IT`. Un chemin abrégé
  se résout par suffixe exact de segments. Tout autre span est ignoré.
- **Alternatives écartées** : résoudre tout nom de type en majuscule, qui refuserait les options écartées et les constantes ;
  se limiter aux chemins `src/`, qui raterait les scripts et la configuration.
- **Compromis** : une classe de production citée sans chemin n'est pas jugée.
- **ADR** : non concerné.

### D2 : les relevés datés ne sont pas jugés
- **Nature** : [DÉCISION]
- **Exigences servies** : Un chemin cité par un ADR en vigueur existe dans le dépôt
- **Choix** : un chemin sous `docs/project/` est ignoré ; les liens Markdown y restent contrôlés ailleurs.
- **Alternatives écartées** : l'exiger, ce qui ferait échouer un clone tant que le mainteneur n'a pas versionné son audit.
- **Compromis** : une faute de frappe dans un tel chemin n'est pas vue.
- **ADR** : non concerné.

### D3 : une liste exacte des mentions
- **Nature** : [DÉCISION]
- **Exigences servies** : Une mention qui ne désigne pas une source est listée avec sa raison
- **Choix** : table « ADR et citation » vers raison, exacte dans les deux sens. Aucune ne nomme une classe de production du
  dépôt par son type ; si `ProductionClassListsArchitectureTest` la voit pourtant, la déclarer table de faits.
- **Alternatives écartées** : exempter toute extension `.class`, plus large que les trois cas connus.
- **Compromis** : une nouvelle mention légitime demande une ligne et une raison.
- **ADR** : non concerné.

## Écarts constatés

Aucun écart constaté dans le registre à `b2f32d14`.

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Un chemin cité… | Le registre de la révision courante est admis | `AdrSourceCitationTest` sur le registre | à écrire |
| Un chemin cité… | Un fichier renommé sans l'ADR | cas de forme sur un registre fabriqué | à écrire |
| Un test cité… | Une classe de test supprimée ; Une méthode de test renommée | cas de forme | à écrire |
| Une mention… | Une entrée périmée ; Une entrée sans raison | cas de forme | à écrire |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/specifications/decision-record-source-citations.md` (à créer) et l'index de ce dossier ;
`.claude/rules/adr.md`, section « Contrôles ».

## Questions ouvertes

Aucune.
