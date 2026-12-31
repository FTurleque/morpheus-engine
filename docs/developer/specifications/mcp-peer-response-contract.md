# Réponses réelles des pairs MCP rejouées (`mcp-peer-response-contract`)

Spec de référence : [`openspec/specs/mcp-peer-response-contract/spec.md`](../../../openspec/specs/mcp-peer-response-contract/spec.md)
· Relevé du 2026-12-29 sur `5dd7431a6`, changement `2026-12-29-replay-recorded-minos-and-nexus-responses`.

## Objet et périmètre

Les tests des passerelles MINOS et NEXUS relisent des réponses que les vrais pairs ont données sur un projet neutre. Un serveur
factice et sa passerelle partagent la même idée de la réponse ; un enregistrement, lui, montre un écart de forme.

- **Acteurs** : le mainteneur, qui enregistre et relit ; le contributeur et la CI, qui rejouent sans pair ni réseau.
- **Inclus** : `tools/list` des deux pairs ; `minos_index_status` et `minos_find_symbols` ; `list_projects`, `build_context` et
  `explain_context`.
- **Exclus** : le lancement des vrais pairs en CI ; la compatibilité sur l'image construite
  ([INTEGRATIONS](../INTEGRATIONS.md#2-minos)) ; le rejet, en production, d'un champ devenu absent.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée | la passerelle de production lit les fichiers par un vrai processus MCP ; valeurs comparées une à une | `[EXIGENCE]` |
| R2 | Un écart de forme entre l'enregistrement et la passerelle fait échouer le build | chaque champ lu est présent et du bon type ; l'outil et le champ sont nommés | `[EXIGENCE]` |
| R3 | Un enregistrement ne provient que d'un projet neutre et ne divulgue rien | répertoire de données dédié, aucun emplacement, aucun compte, aucun autre projet | `[EXIGENCE]` |

## Comportement détaillé

Les classes vivent dans les sources de test de chaque module d'intégration, en deux copies : un module partagé ajouterait une
frontière au réacteur. `RecordedPeerCopiesStayInStepTest` garde `PeerRecording` et `RecordedPeerServer` égales au paquet près.

- **R1** `[EXISTANT VÉRIFIÉ]` : `RecordedPeerServer` sert le dossier `recorded/<pair>/`. Il rend les outils enregistrés, leurs
  schémas d'entrée compris, puis le texte d'un outil appelé avec les arguments enregistrés. Tout autre appel est une erreur qui
  dit ce qui diffère : un argument renommé par la passerelle se voit donc au rejeu.
- **R1, fiche** `[EXISTANT VÉRIFIÉ]` : `peer.properties` porte la version lue dans le JAR, son SHA-256, son commit et sa
  source (`peer.commit.source` : `manifest` ou `deduced`), la date, l'empreinte
  du projet neutre, le marqueur qui remplace sa racine et le nombre de remplacements.
- **R2** `[EXISTANT VÉRIFIÉ]` : `RecordedMinos` et `RecordedNexus` listent les champs lus, avec leur type. `PeerRecording.problems`
  les cherche dans la réponse brute, avant toute lecture par Jackson, qui rendrait `null` ou zéro pour un champ absent. Une liste vide de
  symboles, d'éléments ou de projets est refusée. Un champ que la passerelle ne lit pas est admis.
- **R3** `[EXISTANT VÉRIFIÉ]` : `ServerLocationDisclosure` juge chaque valeur et chaque clé JSON décodées, et un motif ajoute les racines
  POSIX qui suivent un autre séparateur qu'une espace. L'adresse d'un site et une barre isolée entre deux mots ne sont pas des
  emplacements.
- **R3, outil** `[EXISTANT VÉRIFIÉ]` : `PeerResponseRecorder` refuse un répertoire de données absent, habituel, ou placé dans ou autour du
  répertoire habituel. Il garde tout en mémoire et n'écrit qu'après le dernier contrôle. La racine du projet neutre
  n'est remplacée que comme nom entier : un répertoire voisin de même préfixe reste un emplacement, donc un refus. Le processus du
  pair est terminé quand l'outil rend la main.

### Les enregistrements en place

| Pair | Version | Commit | Comment le commit est connu |
|---|---|---|---|
| MINOS | `1.3.0-SNAPSHOT` | `d3eeb95aedb13271b3b017105ecb9cafc3837d2a` | déduit : dernier commit avant la date du JAR ; le code livré y est identique à celui du tag `v1.3.0` |
| NEXUS | `0.3.1` | `3ddccc5b4db67de0027683bfd71d36748311ad0f` | déduit : commit qui pose la version `0.3.1`, à la minute où le JAR est construit |

Aucun des deux JAR n'écrit son commit dans son manifeste : les deux fiches portent `peer.commit.source=deduced`. Le SHA-256 est la
seule identité prouvée. Cette clé est la seule ligne ajoutée à la main à un enregistrement : elle qualifie le commit donné à l'outil
et ne décrit aucune réponse du pair. L'outil l'exige et l'écrit.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Quelles pièces enregistrent, lesquelles rejouent ? | Intégrations MINOS et NEXUS ; Gates et preuves | R1, R2 | [ci-dessous](#quelles-pièces-enregistrent-lesquelles-rejouent-) |
| Séquence | sequenceDiagram (UML) | Comment la passerelle de production relit-elle un enregistrement ? | Intégrations MINOS et NEXUS ; Serveur MCP (transport) | R1, R2 | [ci-dessous](#comment-la-passerelle-de-production-relit-elle-un-enregistrement-) |
| Activité | flowchart (activité, adaptation UML) | Quand l'outil refuse-t-il d'écrire ? | Intégrations MINOS et NEXUS | R3 | [ci-dessous](#quand-loutil-refuse-t-il-décrire-) |
| Déploiement | flowchart (déploiement, adaptation UML) | Où tournent les pairs pendant l'enregistrement, et où tourne le rejeu ? | Intégrations MINOS et NEXUS | R3 | [ci-dessous](#où-tournent-les-pairs-pendant-lenregistrement-et-où-tourne-le-rejeu-) |

Non applicables : classes (aucun type de production) ; états (un enregistrement est un fichier versionné) ; persistance (aucune table) ;
paquets (aucune arête nouvelle) ; cas d'utilisation (aucune commande du produit) ; contexte (aucun système nouveau).

### Quelles pièces enregistrent, lesquelles rejouent ?

Type : composants (organigramme, adaptation UML) · Existant vérifié · Exigences R1, R2.

```mermaid
flowchart LR
    subgraph manuel["Geste du mainteneur"]
        pair["Pair réel, version épinglée"]
        outil["PeerResponseRecorder"]
    end
    fichiers[("recorded/PAIR")]
    subgraph build["Build, sans pair ni réseau"]
        serveur["RecordedPeerServer"]
        passerelle["Passerelle de production"]
        rejeu["RecordedPeerResponsesTest"]
        forme["RecordedPeerShapeTest"]
    end
    pair -.-> outil
    outil -.->|"écrit après contrôle"| fichiers
    fichiers -.-> serveur
    serveur -.->|"MCP STDIO"| passerelle
    rejeu -.->|"compare les valeurs"| passerelle
    forme -.->|"champs lus, emplacements"| fichiers
```

La passerelle est la seule pièce de production ; elle ne sait pas que son pair rejoue.

### Comment la passerelle de production relit-elle un enregistrement ?

Type : séquence UML · Existant vérifié · Exigences R1, R2.

```mermaid
sequenceDiagram
    autonumber
    participant T as RecordedPeerResponsesTest
    participant G as Passerelle de production
    participant S as RecordedPeerServer
    participant F as recorded/PAIR
    T->>G: ouverture sur la commande du rejeu
    S->>F: lire tous les fichiers au démarrage
    G->>S: initialize, tools/list
    alt outil requis absent
        S-->>G: liste incomplète
        G-->>T: refus, outils manquants nommés
    else liste complète
        S-->>G: outils enregistrés
        T->>G: opération de la passerelle
        G->>S: tools/call
        alt arguments enregistrés
            S-->>G: texte enregistré
            G-->>T: valeurs lues, comparées aux valeurs écrites
        else arguments différents ou réponse absente
            S-->>G: erreur qui nomme l'outil
            G-->>T: exception de l'intégration
        end
    end
```

### Quand l'outil refuse-t-il d'écrire ?

Type : activité (organigramme, adaptation UML) · Existant vérifié · Exigence R3.

```mermaid
flowchart TD
    debut(["Lancer l'enregistrement"]) --> home{"Répertoire de données dédié ?"}
    home -->|"non"| r1["Refus avant lancement"]
    home -->|"oui"| appel["Interroger le pair, réponses en mémoire<br/>Remplacer la racine du projet neutre"]
    appel --> seul{"Réponses du seul projet neutre ?"}
    seul -->|"non"| r2["Refus, nombre de projets en trop"]
    seul -->|"oui"| pret{"Index prêt ?"}
    pret -->|"non"| r3["Refus, état affiché"]
    pret -->|"oui"| compte{"Compte nommé ?"}
    compte -->|"oui"| r4["Refus, fichier nommé"]
    compte -->|"non"| lieu{"Forme complète, aucun emplacement ?"}
    lieu -->|"non"| r5["Refus, outil nommé sans le chemin"]
    lieu -->|"oui"| ecrit(["Écrire fiche, liste et réponses"])
```

NEXUS contrôle les projets et l'état de l'index avant les autres appels ; MINOS les lit dans ses réponses, l'état d'abord. Tous les
refus précèdent la première écriture.

### Où tournent les pairs pendant l'enregistrement, et où tourne le rejeu ?

Type : déploiement (organigramme, adaptation UML) · Existant vérifié · Exigence R3.

```mermaid
flowchart TB
    subgraph poste["Poste qui enregistre"]
        rec["PeerResponseRecorder"]
        subgraph isole["Environnement jetable"]
            minos["MINOS"]
            dminos[("Répertoire de données dédié de MINOS")]
            nexus["NEXUS"]
            dnexus[("Répertoire de données dédié de NEXUS")]
        end
        vrai[("Données habituelles des pairs, jamais ouvertes")]
    end
    subgraph ci["CI Windows et Linux"]
        tests["Tests des deux modules"]
    end
    rec -.->|"MCP STDIO"| minos
    rec -.->|"MCP STDIO"| nexus
    minos -.-> dminos
    nexus -.-> dnexus
    rec -.->|"fichiers versionnés"| tests
```

MINOS 1.3.0 garde son stockage dans son répertoire de données : aucune base n'est à préparer.

## Écarts et questions ouvertes

- **`tools/list` relu par le SDK** : le client MCP décode la liste avant qu'elle soit écrite, clés triées. Un champ que le SDK ne
  connaît pas n'y figure pas. Le texte des outils, lui, est celui du pair, à la racine remplacée près.
- **MINOS ne liste pas ses projets** : la version enregistrée n'a pas d'outil pour cela. L'outil refuse une réponse qui porte un autre
  projet ; que le projet neutre soit le seul enregistré se vérifie par `minos project list`.
- **`constraints`** : NEXUS refuse toute contrainte non vide. L'enregistrement n'en porte donc aucune, et cet argument de la passerelle
  n'est pas prouvé.
- **Projet neutre gardé comme donnée** : ses fichiers portent un suffixe `.txt`, et ses classes sont sous `main/` et `test/` au lieu de
  `src/main/java/` et `src/test/java/`, sans quoi les contrôles du dépôt compteraient son `pom.xml` parmi les modules et sa classe
  parmi les sources du produit. Son empreinte se calcule sur les chemins du vrai projet, que citent les réponses
  enregistrées. L'outil, lui, prend les chemins de la copie tels quels : une copie mal rangée porte une autre empreinte.
- **Empreinte du projet neutre** : elle est comparée au projet versionné dans le module MINOS, qui le porte. `RecordedPeerCopiesStayInStepTest`
  exige la même dans la fiche de NEXUS ; les deux pairs s'enregistrent donc ensemble quand le projet change.
- **Durées** : `durationMs` de NEXUS change à chaque enregistrement, et les valeurs attendues avec lui.

## Traçabilité

Changement : `2026-12-29-replay-recorded-minos-and-nexus-responses`. Chaque classe existe dans
`morpheus-integration-minos/src/test/java/com/morpheus/integration/minos/` et dans
`morpheus-integration-nexus/src/test/java/com/morpheus/integration/nexus/`.

| Exigence | Scénario | Conception ou diagramme | Preuve |
|---|---|---|---|
| R1 | Les réponses de MINOS sont relues | séquence ; D1 | `RecordedPeerResponsesTest#theGatewayReadsTheRecordedIndexStatusAndSymbols` |
| R1 | Les réponses de NEXUS sont relues | séquence ; D1 | `RecordedPeerResponsesTest#theGatewayReadsTheRecordedProjectAndBothContexts` |
| R1 | Un outil requis n'est pas enregistré | séquence | `RecordedPeerShapeTest#aRequiredToolWithoutARecordedAnswerOrAbsentFromTheListIsNamed`, `RecordedPeerResponsesTest#aRequiredToolWithoutARecordedAnswerIsNamedWithItsPeer` |
| R1 | Un enregistrement sans version | composants | `RecordedPeerShapeTest#aSheetWithoutOneOfItsValuesIsNamedWithTheValue` |
| R2 | Un champ lu est renommé | D3 | `RecordedPeerShapeTest#eachReadFieldThatIsRenamedOrChangesTypeIsNamedWithItsTool` |
| R2 | Un champ change de type | D3 | la même ; `RecordedPeerResponsesTest#anAnswerWhoseListBecomesAnObjectIsRefusedByTheGatewayAndNamedByTheShapeCheck` (NEXUS), `RecordedPeerResponsesTest#anAnswerWhoseListBecomesAnObjectIsRefusedByTheGateway` (MINOS) |
| R2 | Le pair ajoute un champ | D3 | `RecordedPeerShapeTest#aFieldThePeerAddsIsAccepted`, `RecordedPeerResponsesTest#aFieldThePeerAddsChangesNothingForTheGateway` |
| R2 | Un outil requis disparaît du pair | séquence | `RecordedPeerResponsesTest#aPeerThatLostARequiredToolIsIncompatible` |
| R3 | Le répertoire de données du mainteneur est protégé | activité ; D4 | `PeerResponseRecorderTest#aMissingDataDirectoryIsRefusedBeforeThePeerIsLaunched`, `PeerResponseRecorderTest#theDataDirectoryThePeerUsesByDefaultIsRefusedBeforeThePeerIsLaunched` |
| R3 | Une racine de projet est remplacée | activité ; D4 | `PeerResponseRecorderTest#theRootOfTheNeutralProjectIsReplacedAndTheSheetSaysSo` |
| R3 | Un autre emplacement apparaît | activité ; D4 | `PeerResponseRecorderTest#anotherLocationIsRefusedByItsToolWithoutBeingCopied`, `PeerResponseRecorderTest#aDirectoryWhoseNameOnlyBeginsOrEndsLikeTheRootIsRefusedWithoutBeingCopied` |
| R3 | Un enregistrement modifié à la main divulgue un chemin | activité ; D4 | `RecordedPeerShapeTest#aLocationOfAnySystemIsNamedByItsFileInADecodedValueAKeyOrTheSheet` |
| R3 | Le pair connaît d'autres projets | activité ; D4 | `PeerResponseRecorderTest#aPeerThatKnowsOtherProjectsIsRefusedWithTheirNumberAlone` (NEXUS), `PeerResponseRecorderTest#anAnswerAboutAnotherProjectIsRefusedWithTheirNumberAlone` (MINOS) |

## Sources

- [ADR-0181](../../architecture/adr/ARCH-0181-lancer-minos-et-nexus-a-la-demande-par-mcp-stdio.md) : outils requis de chaque pair.
- [SEC-0189](../../architecture/adr/SEC-0189-rester-local-first-sans-llm-avec-des-diagnostics-expurges.md) : ce qui est expurgé.
- Pages liées : [cycle de vie d'un client de pair MCP](mcp-peer-gateway-lifecycle.md),
  [procédure de réenregistrement](../INTEGRATIONS.md#réenregistrer-les-réponses-des-pairs).
