# Conception : rejouer des réponses réelles de MINOS et de NEXUS

**Profil :** complet — le build gagne deux gates et un outil d'enregistrement.

## Contexte

- [EXISTANT VÉRIFIÉ] `MinosMcpCodeGateway` et `NexusMcpContextGateway` ont un constructeur de paquet qui reçoit une commande : les tests
  lancent déjà `FixtureMinosMcpServer` et `FixtureNexusMcpServer` dans un processus Java séparé.
- [EXISTANT VÉRIFIÉ] Leur `JsonMapper` ignore un champ inconnu ; un champ de record absent devient `null` ou zéro. MINOS vérifie
  seulement que `count` égale la taille de la liste.
- [EXISTANT VÉRIFIÉ] `McpPeerSession` refuse un pair dont un outil requis manque et les nomme.
- [EXISTANT VÉRIFIÉ] `ServerLocationDisclosure` (`morpheus-application`) sait dire qu'un texte nomme un emplacement ; les deux modules
  dépendent déjà de `morpheus-application`.
- [EXISTANT VÉRIFIÉ] Relevé du 2026-10-08 (change archivé `2026-10-09-strengthen-test-evidence`, tâche 3.3) : MINOS 1.2.0 avec un `MINOS_HOME`
  isolé échoue à indexer, faute de base (MINOS 1.3.0 garde son stockage dans son répertoire de données) ; NEXUS n'a pas été tenté car il aurait écrit dans son vrai répertoire.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `mcp-peer-response-contract` | Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée | §Composants, §Persistance, D1, D2 |
| `mcp-peer-response-contract` | Un écart de forme entre l'enregistrement et la passerelle fait échouer le build | §Traitements, D3 |
| `mcp-peer-response-contract` | Un enregistrement ne provient que d'un projet neutre et ne divulgue rien | §Sécurité, D4 |

## Composants et frontières

Tout est en source de test, dans chaque module d'intégration.

- `RecordedPeerServer` (à écrire) : serveur MCP STDIO qui rend la liste d'outils et les réponses enregistrées, sans les interpréter.
- `RecordedPeerResponsesTest` (à écrire) : passe ces réponses à la passerelle de production et compare les valeurs.
- `RecordedPeerShapeTest` (à écrire) : contrôle de forme et de confidentialité, avec copies altérées.
- `PeerResponseRecorder` (à écrire) : programme lancé à la main, qui interroge le vrai pair par le client du SDK. Il n'est ni un test ni
  une classe livrée.

Les deux modules portent chacun leur copie de ces petites classes : un module partagé de support de test ajouterait une frontière au
reactor. `PeerRecording` et `RecordedPeerServer`, environ 340 lignes, y sont égales au paquet près : `RecordedPeerCopiesStayInStepTest`
(`morpheus-architecture-tests`) refuse un écart.

## Modèle de domaine et invariants

Sans objet : aucun type de production. Invariant tenu : un champ lu par la passerelle existe dans l'enregistrement.

## Traitements et interactions

Le contrôle de forme parcourt une liste écrite des champs rendus par outil et vérifie leur présence dans la réponse brute, avant toute
lecture par Jackson. La comparaison des valeurs couvre le type et la position. Une réponse qui contient une liste vide pour une famille
lue (symboles, éléments, projets) est refusée : elle ne prouverait rien.

## États et transitions

Sans objet.

## Contrats d'interface

Contrats lus, ceux d'ARCH-0181 : deux outils MINOS, trois outils NEXUS. Les arguments envoyés à l'enregistrement sont ceux que
construit la passerelle ; ils sont écrits dans la fiche, pour qu'un argument renommé par la passerelle se voie au rejeu.

## Persistance et intégrité

Fichiers versionnés sous `src/test/resources/recorded/<pair>/` de chaque module :

| Fichier | Contenu |
|---|---|
| `peer.properties` | nom, version, commit et sa source (`manifest` ou `deduced`), SHA-256 du JAR, date, empreinte du projet neutre, remplacement déclaré |
| `tools-list.json` | réponse de `tools/list` |
| `<outil>.request.json`, `<outil>.response.json` | arguments envoyés et texte rendu |

Le projet neutre est un petit projet Maven d'une classe et de son test, versionné dans les ressources de test du module MINOS et indexé par
les deux pairs. Ses fichiers y portent un suffixe `.txt` : les contrôles du dépôt prendraient un `pom.xml` pour un module.

## Transactions, concurrence et idempotence

L'outil prépare toutes les réponses en mémoire, les contrôle, puis écrit. Un refus ne laisse aucun fichier partiel. Le relancer sur la
même version remplace les fichiers ; Git montre l'écart.

## Sécurité et isolation

- Le répertoire de données est obligatoire et comparé à celui du pair par défaut, liens résolus.
- NEXUS liste ses projets : un projet en trop est refusé. MINOS 1.3.0 ne les liste pas : une réponse qui porte un autre projet l'est.
- La racine du projet neutre est remplacée par un marqueur ; tout autre emplacement refuse l'écriture.
- Un enregistrement est une donnée : le rejeu ne l'exécute pas.
- Aucun secret n'entre dans la fiche.

## Gestion des erreurs et reprise

| Situation | Réponse |
|---|---|
| pair absent, muet ou incompatible à l'enregistrement | échec nommé, rien d'écrit |
| index non prêt | échec : l'état rendu par le pair est affiché, rien d'écrit |
| fichier absent ou altéré au rejeu | échec de test nommé, jamais un test ignoré |

## Observabilité

Sans objet : la preuve est le test.

## Performance et stratégie de mesure

Le rejeu lance un processus par ouverture de passerelle, comme les tests d'intégration actuels. Aucun budget n'est fixé.

## Compatibilité, migration et retour arrière

Aucun effet sur le produit. Adopter une version de pair qui change une charge fait échouer le test après réenregistrement : c'est le but.
Retour arrière : retirer les ressources et les tests.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Quelles pièces enregistrent, lesquelles rejouent ? | Intégrations MINOS et NEXUS ; Gates et preuves | `mcp-peer-response-contract` › Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée | `docs/developer/specifications/mcp-peer-response-contract.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Comment la passerelle de production relit-elle un enregistrement ? | Intégrations MINOS et NEXUS ; Serveur MCP (transport) | `mcp-peer-response-contract` › Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée, Un écart de forme entre l'enregistrement et la passerelle fait échouer le build | `docs/developer/specifications/mcp-peer-response-contract.md` |
| Activité ou décision | flowchart (activité) | Quand l'outil refuse-t-il d'écrire ? | Intégrations MINOS et NEXUS | `mcp-peer-response-contract` › Un enregistrement ne provient que d'un projet neutre et ne divulgue rien | `docs/developer/specifications/mcp-peer-response-contract.md` |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type de production ne change | | | |
| États | stateDiagram-v2 (UML) | Non applicable : un enregistrement est un fichier versionné, sans transition | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucune table | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucune arête nouvelle, sources de test des deux modules existants | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : aucune commande du produit ; le geste du mainteneur est dans la vue d'activité | | | |
| Déploiement | flowchart (déploiement) | Où tournent les pairs pendant l'enregistrement, et où tourne le rejeu ? | Intégrations MINOS et NEXUS | `mcp-peer-response-contract` › Un enregistrement ne provient que d'un projet neutre et ne divulgue rien | `docs/developer/specifications/mcp-peer-response-contract.md` |
| Contexte externe | C4Context (C4) | Non applicable : MINOS et NEXUS sont déjà dans la vue de contexte ; aucun système ne s'ajoute | | | |

### Quelles pièces enregistrent, lesquelles rejouent ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : `mcp-peer-response-contract` › Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée

```mermaid
flowchart LR
    subgraph manuel["Geste du mainteneur"]
        pair["Pair réel, version épinglée"]
        outil["PeerResponseRecorder (cible)"]
    end
    fichiers[("recorded/PAIR (cible)")]
    subgraph build["Build, sans pair ni réseau"]
        serveur["RecordedPeerServer (cible)"]
        passerelle["Passerelle de production"]
        rejeu["RecordedPeerResponsesTest (cible)"]
        forme["RecordedPeerShapeTest (cible)"]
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

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `mcp-peer-response-contract` › Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée, Un écart de forme entre l'enregistrement et la passerelle fait échouer le build

```mermaid
sequenceDiagram
    autonumber
    participant T as RecordedPeerResponsesTest
    participant G as MinosMcpCodeGateway
    participant S as RecordedPeerServer
    participant F as recorded/minos
    T->>G: ouverture sur la commande du rejeu
    G->>S: initialize, tools/list
    S->>F: tools-list.json
    alt outil requis absent
        S-->>G: liste incomplète
        G-->>T: refus, outils manquants nommés
    else liste complète
        G->>S: tools/call minos_find_symbols
        S->>F: requête attendue et réponse
        S-->>G: texte enregistré
        G-->>T: symboles lus, comparés aux valeurs écrites
    end
```

Le serveur refuse aussi un appel dont les arguments diffèrent de la requête enregistrée.

### Quand l'outil refuse-t-il d'écrire ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `mcp-peer-response-contract` › Un enregistrement ne provient que d'un projet neutre et ne divulgue rien

```mermaid
flowchart TD
    debut(["Lancer l'enregistrement"]) --> home{"Répertoire de données dédié ?"}
    home -->|"non"| r1["Refus avant lancement"]
    home -->|"oui"| pret{"Pair prêt, projet neutre indexé ?"}
    pret -->|"non"| r2["Refus, état affiché"]
    pret -->|"oui"| seul{"Projet neutre seul connu ?"}
    seul -->|"non"| r3["Refus, nombre de projets en trop"]
    seul -->|"oui"| remplace["Remplacer la racine du projet neutre"]
    remplace --> lieu{"Autre emplacement nommé ?"}
    lieu -->|"oui"| r4["Refus, outil nommé sans le chemin"]
    lieu -->|"non"| ecrit(["Écrire fiche, liste et réponses"])
```

Tous les refus précèdent la première écriture.

### Où tournent les pairs pendant l'enregistrement, et où tourne le rejeu ?

Type : flowchart (vue de déploiement, adaptation UML) · Portée : cible · Exigences : `mcp-peer-response-contract` › Un enregistrement ne provient que d'un projet neutre et ne divulgue rien

```mermaid
flowchart TB
    subgraph poste["Poste du mainteneur"]
        rec["PeerResponseRecorder"]
        subgraph isole["Environnement jetable"]
            minos["MINOS"]
            base[("Répertoire de données dédié de MINOS")]
            nexus["NEXUS"]
            data[("Répertoire de données dédié de NEXUS")]
        end
        vrai[("Données habituelles des pairs, jamais ouvertes")]
    end
    subgraph ci["CI Windows et Linux"]
        tests["Tests des deux modules"]
    end
    rec -.->|"MCP STDIO"| minos
    rec -.->|"MCP STDIO"| nexus
    minos -.-> base
    nexus -.-> data
    rec -.->|"fichiers versionnés"| tests
```

L'environnement jetable est à préparer par la personne qui enregistre ; la CI n'en a pas besoin.

## Décisions

### D1 : rejouer par un vrai processus MCP

- Nature : [PROPOSITION]
- Exigences servies : Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée
- Choix : un serveur STDIO rend les fichiers, la passerelle entière est exercée.
- Alternatives écartées : lire le JSON avec les records privés de la passerelle, ce qui demanderait de les ouvrir et ne passerait pas par
  la vérification des outils ; lancer les vrais pairs en CI, faute de JAR et d'index publiés.
- Compromis : un processus par test, comme aujourd'hui.
- ADR : aucun.

### D2 : garder les serveurs factices

- Nature : [PROPOSITION]
- Exigences servies : Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée
- Choix : les enregistrements s'ajoutent ; les factices restent pour les pannes (pair muet, lent, tué).
- Alternatives écartées : les remplacer, ce qu'un enregistrement ne sait pas faire.
- Compromis : deux familles de fixtures.
- ADR : aucun.

### D3 : contrôler la présence des champs avant la lecture

- Nature : [PROPOSITION]
- Exigences servies : Un écart de forme entre l'enregistrement et la passerelle fait échouer le build
- Choix : une liste écrite des champs lus, comparée à la réponse brute, et une violation plantée par famille.
- Alternatives écartées : rendre la passerelle stricte, ce qui casserait la compatibilité avec un pair plus récent.
- Compromis : une liste à tenir quand la passerelle lit un champ de plus.
- ADR : aucun.

### D4 : projet neutre et données dédiées

- Nature : [DÉCISION] mainteneur, 2026-10-08, pour le projet neutre ; [PROPOSITION] pour le refus du répertoire par défaut
- Exigences servies : Un enregistrement ne provient que d'un projet neutre et ne divulgue rien
- Choix : l'outil refuse tout ce qui n'est pas isolé.
- Alternatives écartées : épurer un enregistrement d'un projet réel, dont on ne prouve pas qu'il ne reste rien.
- Compromis : un environnement à préparer.
- ADR : aucun.

## Écarts constatés

| Source | Dit | Fait constaté | Traitement |
|---|---|---|---|
| Issue #419 | « assert the gateways parse them » suffit à voir un changement de schéma | un champ renommé est lu `null` sans échec | D3 |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée | Les réponses de MINOS sont relues | `RecordedPeerResponsesTest` du module MINOS | à écrire |
| Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée | Les réponses de NEXUS sont relues | `RecordedPeerResponsesTest` du module NEXUS | à écrire |
| Chaque passerelle de pair relit des réponses enregistrées d'une version épinglée | Un outil requis n'est pas enregistré ; Un enregistrement sans version | `RecordedPeerShapeTest` | à écrire |
| Un écart de forme entre l'enregistrement et la passerelle fait échouer le build | Les quatre scénarios | `RecordedPeerShapeTest`, copies altérées | à écrire |
| Un enregistrement ne provient que d'un projet neutre et ne divulgue rien | Les refus de l'outil | test de `PeerResponseRecorder` face au serveur factice | à écrire |
| Un enregistrement ne provient que d'un projet neutre et ne divulgue rien | Un enregistrement modifié à la main divulgue un chemin | `RecordedPeerShapeTest` | à écrire |

## Documentation durable et diagrammes à mettre à jour

- `docs/developer/specifications/mcp-peer-response-contract.md` (à créer) : exigences, matrice, quatre vues.
- `docs/developer/INTEGRATIONS.md` : comment réenregistrer ; `docs/project/governance/ROADMAP.md` : issue #419.

## Questions ouvertes

Aucune.
