# Conception : refuser un répertoire de changements OpenSpec qui est un lien

**Profil :** complet — le refus d'une lecture change de cause, de moment et de texte.

## Contexte

- [EXISTANT VÉRIFIÉ] `OpenSpecWorkspaceListing#changeDirectories` teste et liste le répertoire en suivant les liens. Le lecteur prend
  ensuite chaque sous-dossier pour un changement et le refuse : par « OpenSpec change has no proposal.md: nom » si sa cible n'a pas de
  proposition, par le refus du lien si elle en a une. Le texte dit donc aussi ce que contient la cible.
- [EXISTANT VÉRIFIÉ] `SafeWorkspaceFileResolver#requireDirectory` refuse tout segment lié, jonctions comprises (il compare le chemin réel
  suivi et non suivi), par `symbolic workspace path is not allowed: <chemin relatif>`. Sur un lien rompu, il lève une
  `NoSuchFileException` au chemin absolu.
- [EXISTANT VÉRIFIÉ] `OpenSpecSpecificationContentReader#readAvailableGroups` énumère hors de tout `try` : une exception de
  l'énumération sortirait de `read`.
- [EXISTANT VÉRIFIÉ] `ProjectContentIngestion` refuse de publier une catégorie `FAILED`, ou `PARTIAL` avec `INVALID_SOURCE`.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `openspec-provider-reading` | Un répertoire OpenSpec atteint par un lien est refusé par son nom sans être énuméré | §Traitements, D1, D2, D3 |
| `openspec-provider-reading` | Un document OpenSpec atteint par un lien est refusé par son nom, quelle que soit sa cible | §Traitements, points 7 et 8, D4 |

## Composants et frontières

- **Providers et plugins**, paquet `com.morpheus.provider.openspec` : `OpenSpecWorkspaceListing` contrôle, énumère, et rend un
  `OpenSpecChangeListing` (record à créer) : les racines lues et les refus.
- **Ingestion et publication**, paquet `com.morpheus.application.files` : `SafeWorkspaceFileResolver`, réutilisé sans modification. Le
  provider en dépend déjà.

## Modèle de domaine et invariants

Sans objet : aucun type du domaine. Invariant du lecteur : un nom vu derrière un lien n'entre dans aucune valeur rendue.

## Traitements et interactions

1. La sonde compte `openspec/specs`, `openspec/changes` et `openspec/changes/archive` comme présents dès qu'un répertoire ou un lien s'y
   trouve : la lecture est tentée, donc refusée. Un fichier ordinaire reste une absence, comme aujourd'hui.
2. L'énumération contrôle `openspec/changes`, puis `openspec/changes/archive` s'il est demandé. Le premier refus arrête cet emplacement ;
   les deux emplacements derrière un même `openspec/changes` lié donnent le même diagnostic, que `addDistinct` garde une fois.
3. Chaque enfant est contrôlé de la même façon. Un enfant lié est un refus ; un enfant qui n'est pas un répertoire est ignoré, comme
   aujourd'hui.
4. Chaque contrôle passe par `OpenSpecSourceAttribution#attribute`, qui donne au refus sa source relative et remplace un texte de la
   plateforme par le type de l'échec.
5. Un refus compte comme un changement rejeté : les statuts `FAILED`, `PARTIAL` et la raison des archives suivent les règles
   existantes.
6. Le refus de `OpenSpecBoundedTraversal` sur `openspec/specs` et sur le `specs` d'un changement est attribué de même au lien rencontré.
   Le parcours contrôle chaque entrée avant de l'ouvrir : `Files.walk` ouvre une jonction avant de la rendre.
7. La sonde cherche un lien sur le chemin de `openspec/config.yaml`, puis de la définition d'un schéma, avant tout test de présence ou
   de type. Elle rend `INVALID` et `INVALID_SOURCE` sous le nom du premier lien.
8. `proposal.md`, `design.md` et `tasks.md` d'un changement, actif ou archivé, passent le même test : le changement est rejeté. Un
   `spec.md` lié est refusé par le parcours du point 6.

## États et transitions

Sans objet : les statuts de catégorie et leurs règles ne changent pas.

## Contrats d'interface

Aucune ligne de `contracts/public-surfaces.tsv` ni d'OpenAPI. Le code, `INVALID_SOURCE`, et la forme du refus de publication restent.

## Persistance et intégrité

Sans objet : la lecture précède toute écriture.

## Transactions, concurrence et idempotence

Un lien placé entre le contrôle et la liste reste possible, faute d'ouverture relative à un répertoire en Java. Le contrôle est donc
refait après la liste, avant de rendre un nom : un répertoire devenu un lien est refusé et sa liste jetée. Il l'est pour le répertoire
énuméré, ses parents, et chaque sous-répertoire de `specs`. La fenêtre qui reste est celle qu'ADR-0157 décrit : un lien posé puis
retiré entre deux contrôles.

Un document n'a pas de second contrôle (`holdsDocument`, sonde) : un lien posé entre la recherche du lien et le test de type laisse
la cible décider de la présence du document. La lecture du contenu garde son propre contrôle et refuse le lien.

## Sécurité et isolation

Fuite fermée : noms de dossiers, présence d'un `proposal.md` dans la cible, existence de la cible. Le lien lui-même est du contenu du
dépôt : le nommer ne révèle rien que son auteur ne sache.

## Gestion des erreurs et reprise

| Cas | Diagnostic | Statut |
|---|---|---|
| lien à l'archive | source `openspec/changes/archive` | ARCHIVES FAILED ; CHANGES PARTIAL, ou FAILED sans changement actif |
| lien à `openspec/changes` | source `openspec/changes` | CHANGES FAILED |
| dossier de changement lié | source `openspec/changes/<nom du lien>` | PARTIAL ou FAILED selon les autres |
| lien à `openspec/specs` | source `openspec/specs` | CURRENT_SPECIFICATIONS FAILED |

L'auteur du dépôt remplace le lien par un répertoire et relance la synchronisation.

## Observabilité

Sans objet : le refus de synchronisation est déjà journalisé.

## Performance et stratégie de mesure

Le contrôle coûte quelques requêtes de système de fichiers par segment et par dossier de changement, là où chaque fichier lu en coûte
déjà autant. Les budgets M19 de publication mesurent cette lecture ; aucun seuil n'est ajouté.

## Compatibilité, migration et retour arrière

Un espace qui comptait sur un lien n'était déjà pas publiable, sauf un lien vide, sans sous-dossier, ou rompu : il l'était et ne
l'est plus. Retour arrière : code précédent, aucune donnée touchée.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Non applicable : la dépendance vers `SafeWorkspaceFileResolver` existe déjà et est dessinée dans la page durable | | | |
| Séquence nominale et refus | sequenceDiagram (UML) | À quel moment un lien est-il refusé, et que voit l'appelant ? | Ingestion et publication ; Providers et plugins | `openspec-provider-reading` › Un répertoire OpenSpec atteint par un lien est refusé par son nom sans être énuméré | `docs/developer/specifications/openspec-provider-reading.md` |
| Activité ou décision | flowchart (activité) | Que devient chaque entrée rencontrée pendant l'énumération ? | Providers et plugins | idem | `docs/developer/specifications/openspec-provider-reading.md` |
| Domaine et ports | classDiagram (UML) | Non applicable : un record interne au provider, aucun port | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun état ajouté | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucune table | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucun paquet ni dépendance ajoutés | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune action nouvelle | | | |
| Déploiement | flowchart (déploiement) | Non applicable : un seul processus | | | |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | | | |

### À quel moment un lien est-il refusé, et que voit l'appelant ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `openspec-provider-reading` › Un répertoire OpenSpec atteint par un lien est refusé par son nom sans être énuméré

```mermaid
sequenceDiagram
    autonumber
    participant I as ProjectContentIngestion
    participant R as OpenSpecSpecificationContentReader
    participant L as OpenSpecWorkspaceListing
    participant S as SafeWorkspaceFileResolver
    participant F as Système de fichiers
    I->>R: read(espace)
    R->>L: archivedChangeRoots
    L->>S: requireDirectory(openspec/changes)
    S-->>L: répertoire réel
    L->>S: requireDirectory(openspec/changes/archive)
    alt lien, rompu ou non
        S-->>L: refus, chemin relatif du lien
        Note over L,F: la cible n'est pas listée
        L-->>R: aucun changement, un refus attribué
        R-->>I: ARCHIVES FAILED, INVALID_SOURCE
        I-->>I: IncompleteProjectReadException, rien n'est publié
    else répertoire réel
        S-->>L: chemin contenu
        L->>F: liste des enfants
        L->>S: contrôle du répertoire, puis de chaque enfant
        L-->>R: racines et refus par enfant
        R-->>I: catégories lues
    end
```

Aujourd'hui la liste a lieu en premier, et le refus vient de la lecture de chaque enfant.

### Que devient chaque entrée rencontrée pendant l'énumération ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `openspec-provider-reading` › Un répertoire OpenSpec atteint par un lien est refusé par son nom sans être énuméré

```mermaid
flowchart TD
    debut(["Emplacement à énumérer"]) --> present{"Quelque chose à ce nom ?"}
    present -->|"rien, ou un fichier"| absent(["Aucun changement"])
    present -->|"lien ou jonction"| refus(["Refus : INVALID_SOURCE, nom du lien"])
    present -->|"répertoire"| lister["Lister, puis contrôler de nouveau le répertoire"]
    lister -->|"devenu un lien"| refus
    lister --> enfant{"Chaque enfant"}
    enfant -->|"fichier, ou archive vue depuis changes"| ignorer["Ignoré"]
    enfant -->|"lien ou jonction"| refus
    enfant -->|"répertoire"| lire["Lu comme un changement"]
```

Un lien n'est jamais dans la branche « ignoré » : il donne un refus, pour que le changement manquant se voie.

## Décisions

### D1 : contrôler par `SafeWorkspaceFileResolver` avant d'énumérer
- **Nature** : [PROPOSITION], action de l'audit
- **Exigences servies** : l'exigence couverte
- **Choix** : `requireDirectory` sur l'emplacement et sur chaque enfant.
- **Alternatives écartées** : `NOFOLLOW_LINKS` seul (ne voit pas un lien plus haut dans le chemin ni une jonction) ; ne changer que le texte
  du refus (le répertoire extérieur serait encore lu).
- **Compromis** : quelques requêtes de plus par changement.
- **ADR** : ADR-0157, appliqué.

### D2 : refuser un dossier de changement lié, ne pas l'ignorer
- **Nature** : [PROPOSITION] ; l'audit proposait de filtrer les enfants
- **Exigences servies** : l'exigence couverte
- **Choix** : un refus par lien, comme aujourd'hui, avec un texte qui ne dépend plus de la cible.
- **Alternatives écartées** : filtrer (un espace refusé aujourd'hui serait publié avec un changement en moins, sans le dire).
- **Compromis** : la lecture et le scan d'inventaire ne traitent pas un lien de la même façon ; le scan ne publie aucun contenu.
- **ADR** : non concerné.

### D3 : contenir le refus de `openspec/specs` dans le même changement
- **Nature** : [PROPOSITION]
- **Exigences servies** : l'exigence couverte ; « Failures are attributed and contained » est respectée de nouveau
- **Choix** : attribuer le refus du parcours borné au lien.
- **Alternatives écartées** : un changement séparé (même classe, même test, même famille de faute).
- **Compromis** : aucun.
- **ADR** : non concerné.

### D4 : refuser un document lié avant de tester son type
- **Nature** : [PROPOSITION], constat de la relecture
- **Exigences servies** : « Un document OpenSpec atteint par un lien est refusé par son nom, quelle que soit sa cible »
- **Choix** : `OpenSpecDirectoryBoundary` cherche le premier lien du chemin sans le suivre, puis le type est testé.
- **Alternatives écartées** : tester le type en `NOFOLLOW_LINKS` seul (un document lié se lirait comme absent, donc un `design.md`
  manquerait sans rien dire) ; laisser le refus à la lecture (elle n'a lieu que si la cible est un fichier).
- **Compromis** : un espace dont `openspec` est un lien rompu, ou sans `config.yaml` derrière lui, est `INVALID` et non plus
  `UNSUPPORTED`.
- **ADR** : ADR-0157, appliqué.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Un lien à `openspec/specs` ou sous lui fait sortir une exception non attribuée, au chemin absolu | `OpenSpecBoundedTraversal#walk` | exigence « Failures are attributed and contained » | D3, reproduit par un test avant correction |
| Un lien rompu à `openspec/changes` se lit ABSENT | `OpenSpecSpecificationProvider#detectCapabilities` | règle « pas de dégradation silencieuse » | §Traitements, point 1 |
| Le texte du refus d'un enfant lié révèle si sa cible contient `proposal.md` ; absent du constat | `OpenSpecChangeMetadataReader#normalizeChange` | AUD-SEC-29 | §Traitements, point 3 |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Un répertoire OpenSpec atteint par un lien est refusé par son nom sans être énuméré | les cinq scénarios de lien | `OpenSpecLinkedDirectoryRefusalTest`, par `OpenSpecSpecificationContentReader#read` et par `ProjectContentIngestion` | écrit |
| idem | Une jonction Windows | même classe, jonction créée par `mklink /J`, Windows seulement | écrit |
| idem | Un espace sans lien | suites existantes du module, dont `OpenSpecSpecificationContentReaderTest` et `OpenSpecBoundedTraversalTest`, sans assertion modifiée | existant |
| Un document OpenSpec atteint par un lien est refusé par son nom, quelle que soit sa cible | les cinq scénarios | `OpenSpecLinkedDirectoryRefusalTest` | écrit |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/openspec-provider-reading.md` : exigence, comportement, deux vues, traçabilité.
- `docs/developer/OPENSPEC_PROVIDER.md` : un répertoire OpenSpec ne peut pas être un lien.

## Questions ouvertes

Aucune.
