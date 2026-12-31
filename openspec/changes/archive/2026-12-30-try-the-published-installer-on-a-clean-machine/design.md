# Conception : essayer l'installeur publié sur une machine neuve

**Profil :** complet — un workflow de plus exécute un binaire publié et conditionne la qualification d'une release.

## Contexte

- [EXISTANT VÉRIFIÉ] Dans `release.yml`, le job `windows-release` lance `validate-m28.ps1` sous Windows PowerShell : le gate
  construit ses Setup et les fait passer par `verify-windows-setup-lifecycle.ps1` et `verify-windows-setup-mcp-smoke.ps1`.
  L'installeur publié vient ensuite de `distribution/build-release.ps1`.
- [EXISTANT VÉRIFIÉ] `nightly.yml`, job `release-rehearsal`, rejoue ce gate avant le tag : même limite.
- [EXISTANT VÉRIFIÉ] `verify-release-provenance.ps1` télécharge les assets et contrôle tag, ensemble, sommes, manifestes,
  provenance, attestations, inventaire et signature. Il n'exécute aucun asset.
- [EXISTANT VÉRIFIÉ] `verify-windows-setup-lifecycle.ps1` prend un Setup par son chemin, refuse une machine où MORPHEUS est
  enregistré, et couvre installation, version lue sans être comparée, serveur vivant trois secondes, réinstallation, fichier
  obsolète, gestionnaire des clients et désinstallation. Il ne synchronise aucun projet et n'échange aucun message MCP.
- [EXISTANT VÉRIFIÉ] `ReleaseGateRehearsalContractTest#aQualificationRecordNamesTheRehearsalOfTheTaggedCommit` exige déjà des
  lignes du relevé, à partir d'une version donnée.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `published-installer-trial` | L'essai porte sur l'installeur publié, vérifié avant d'être exécuté | D1, D2 |
| `published-installer-trial` | L'essai se fait sur une machine sans MORPHEUS | D1 |
| `published-installer-trial` | L'essai couvre les deux PowerShell | D3 |
| `published-installer-trial` | L'essai exerce un usage réel | D4 |
| `published-installer-trial` | Le relevé de qualification nomme l'essai | D5 |

## Composants et frontières

Le workflow choisit la machine et l'interpréteur ; `verify-published-windows-installer.ps1` fait tout le reste et se lance
aussi à la main. Il appelle le script de cycle de vie sans le copier. Aucun module Java de production.

## Modèle de domaine et invariants

Sans objet pour le produit. Invariant de l'essai : aucun octet téléchargé n'est exécuté avant ses deux vérifications.

## Traitements et interactions

Voir la vue d'activité, qui remplace la séquence pour un workflow.

## États et transitions

Sans objet : une exécution réussit ou échoue.

## Contrats d'interface

- Workflow `published-installer-trial.yml` : `workflow_dispatch`, entrée `tag` obligatoire.
- Script : `-Tag vX.Y.Z -ExpectedEdition Core|Desktop`. Code non nul à tout refus.
- Relevé `published-installer-trial.txt`, téléversé échec compris : tag, somme, édition et version de PowerShell, version de
  Windows, étapes passées.
- Ligne du relevé de qualification : `essai installeur    run <identifiant>`.

## Persistance et intégrité

L'essai écrit dans le profil de la machine jetable, aux emplacements par défaut, ce qu'un utilisateur obtiendrait. La somme
de la base est lue avant et après la désinstallation.

## Transactions, concurrence et idempotence

Les deux essais sont deux jobs, donc deux machines. Relancer un essai repart d'une machine neuve.

## Sécurité et isolation

- `permissions: contents: read`, aucun secret, actions pinnées par SHA. L'entrée `tag` passe par `env:` et est validée par
  une forme stricte ; aucun bloc `run:` ne la développe.
- `gh` reçoit `github.token` pour télécharger et vérifier ; la variable est retirée avant de lancer l'installeur.
- Le script refuse une machine équipée : lancé par erreur sur un poste de travail, il ne touche à rien.

## Gestion des erreurs et reprise

Un téléchargement impossible est un échec d'infrastructure : relancer et le consigner. Un échec de l'installeur ne se
relance pas pour verdir : il se consigne, la release reste non qualifiée, et la correction part dans une version suivante.
À l'échec, le script imprime la fin du journal d'Inno Setup et d'`install.log`.

## Observabilité

Relevé téléversé et journaux de l'installeur. Le relevé dit que la machine est un runner hébergé, compte administrateur.

## Performance et stratégie de mesure

Aucun budget. `timeout-minutes` se fixe après la première exécution, comme l'exige `workflow-job-time-limit` ; la mesure est
dans le commentaire de la clé.

## Compatibilité, migration et retour arrière

La première release essayée est la suivante ; un essai de `v1.2.5` sert à éprouver le workflow et ne réécrit pas son relevé.
Retour arrière : retirer le workflow, le script et la ligne exigée.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Qui exécute l'installeur, et lequel ? | Distribution et CI, Gates et preuves | L'essai porte sur l'installeur publié, vérifié avant d'être exécuté ; Le relevé de qualification nomme l'essai | page durable |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : la vue d'activité la remplace pour un workflow | | | |
| Activité ou décision | flowchart (activité) | Par quelles étapes l'installeur publié est-il jugé ? | Distribution et CI | les cinq | page durable |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type du produit | | | |
| États | stateDiagram-v2 (UML) | Non applicable : aucun cycle de vie | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : aucun format persisté | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucun module Java de production | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : un acteur, un geste | | | |
| Déploiement | flowchart (déploiement) | Sur quelles machines l'essai tourne-t-il ? | Distribution et CI | L'essai couvre les deux PowerShell ; L'essai se fait sur une machine sans MORPHEUS | page durable |
| Contexte externe | C4Context (C4) | De quels services l'essai dépend-il ? | Distribution et CI | L'essai porte sur l'installeur publié, vérifié avant d'être exécuté | page durable |

### Qui exécute l'installeur, et lequel ?

Type : flowchart (composants, adaptation UML) · Portée : existant et cible · Exigences : `published-installer-trial` › L'essai porte sur l'installeur publié, vérifié avant d'être exécuté ; Le relevé de qualification nomme l'essai

```mermaid
flowchart LR
    gate["validate-m28.ps1"]
    construit["Setup construit par le gate"]
    build["build-release.ps1"]
    publie["Setup publié"]
    prov["verify-release-provenance.ps1"]
    wf["published-installer-trial.yml"]
    essai["verify-published-windows-installer.ps1"]
    cycle["verify-windows-setup-lifecycle.ps1"]
    contrat["ReleaseGateRehearsalContractTest"]
    releve["VALIDATION_RELEASE"]
    gate -->|"installe"| construit
    build -->|"produit"| publie
    prov -->|"vérifie sans installer"| publie
    wf -.->|"lance"| essai
    essai -.->|"vérifie puis installe"| publie
    essai -.->|"réutilise"| cycle
    contrat -.->|"exige la ligne de l'essai"| releve
```

Aujourd'hui, aucune flèche n'installe le Setup publié.

### Par quelles étapes l'installeur publié est-il jugé ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : les cinq exigences de `published-installer-trial`

```mermaid
flowchart TD
    d(["Lancement avec un tag"]) --> c{"Tag, machine et interpréteur conformes ?"}
    c -->|"non"| x["Échec, rien n'est exécuté"]
    c -->|"oui"| t["Télécharger installeur, somme, attestation"]
    t --> v{"Somme et attestation valides ?"}
    v -->|"non"| x
    v -->|"oui"| l["Cycle de vie, sans jeton ni Java"]
    l --> u["Installer par défaut, synchroniser, interroger en MCP"]
    u --> r["Désinstaller, comparer la base"]
    r --> q{"Toutes les étapes réussies ?"}
    q -->|"oui"| p["Relevé cité par la qualification"]
    q -->|"non"| n["Échec consigné, release non qualifiée"]
```

Les refus de gauche ne laissent rien derrière eux ; ceux du bas gardent les journaux.

### Sur quelles machines l'essai tourne-t-il ?

Type : flowchart (déploiement, adaptation UML) · Portée : cible · Exigences : `published-installer-trial` › L'essai couvre les deux PowerShell ; L'essai se fait sur une machine sans MORPHEUS

```mermaid
flowchart LR
    rel["Release GitHub"]
    subgraph a["Runner Windows neuf, PowerShell 7"]
        ea["Essai"]
        ia["MORPHEUS installé"]
    end
    subgraph b["Runner Windows neuf, Windows PowerShell 5.1"]
        eb["Essai"]
        ib["MORPHEUS installé"]
    end
    rel -.->|"installeur publié"| ea
    rel -.->|"installeur publié"| eb
    ea -.->|"installe, utilise, désinstalle"| ia
    eb -.->|"installe, utilise, désinstalle"| ib
```

Deux machines séparées : la seconde ne profite d'aucun reste de la première.

### De quels services l'essai dépend-il ?

Type : C4Context (C4, contexte) · Portée : cible · Exigences : `published-installer-trial` › L'essai porte sur l'installeur publié, vérifié avant d'être exécuté

```mermaid
C4Context
    title Essai de l'installeur publié
    Person(m, "Mainteneur", "Qualifie une release")
    System(e, "Essai de l'installeur publié", "Workflow et script du dépôt")
    System_Ext(r, "GitHub Releases", "Installeur et somme publiés")
    System_Ext(t, "Attestations GitHub", "Provenance de l'installeur")
    Rel(m, e, "Lance avec un tag, lit le relevé")
    Rel(e, r, "Télécharge", "HTTPS")
    Rel(e, t, "Vérifie", "HTTPS")
```

Aucun service nouveau : ce sont ceux de la qualification.

## Décisions

### D1 : un workflow à la demande, sur un runner hébergé
- **Nature** : [PROPOSITION]
- **Exigences servies** : L'essai porte sur l'installeur publié, vérifié avant d'être exécuté ; L'essai se fait sur une machine sans MORPHEUS
- **Choix** : `workflow_dispatch` avec le tag, `windows-latest`.
- **Alternatives écartées** : un déclencheur `release` (la release est publiée avec `GITHUB_TOKEN`, dont les événements ne
  lancent pas d'autre workflow) ; un job à la fin de `release.yml` (relancer l'essai relancerait la release) ; une machine
  dédiée (à entretenir et à remettre à neuf) ; Windows Sandbox (absent des runners).
- **Compromis** : le lancement est un geste ; le relevé exigé le rappelle.
- **ADR** : non concerné.

### D2 : mêmes vérifications que la qualification, avant l'exécution
- **Nature** : [PROPOSITION]
- **Exigences servies** : L'essai porte sur l'installeur publié, vérifié avant d'être exécuté
- **Choix** : `.sha256` publié et `gh attestation verify`.
- **Alternatives écartées** : appeler `verify-release-provenance.ps1` en entier (ses huit contrôles demandent le tag local et
  tous les assets, et se lancent hors du runner par principe).
- **Compromis** : deux contrôles existent en deux endroits.
- **ADR** : non concerné.

### D3 : deux jobs, un par interpréteur
- **Nature** : [PROPOSITION]
- **Exigences servies** : L'essai couvre les deux PowerShell
- **Choix** : matrice `pwsh` et `powershell` ; le script compare l'édition réelle à l'édition attendue.
- **Alternatives écartées** : PowerShell 7 seul (5.1 n'aurait été exercé que sur un Setup construit) ; les deux à la suite
  (la seconde machine ne serait plus neuve).
- **Compromis** : deux runners par release.
- **ADR** : non concerné.

### D4 : le cycle de vie existant, puis un usage réel
- **Nature** : [PROPOSITION]
- **Exigences servies** : L'essai exerce un usage réel
- **Choix** : appeler `verify-windows-setup-lifecycle.ps1`, puis installer par défaut et suivre le premier parcours de la
  page utilisateur sur un projet d'exemple du dépôt.
- **Alternatives écartées** : étendre le cycle de vie (il tourne aussi pendant `validate-m28` sur des postes, où écrire dans
  le profil réel est exclu).
- **Compromis** : deux installations par essai.
- **ADR** : non concerné.

### D5 : le relevé fait foi
- **Nature** : [PROPOSITION]
- **Exigences servies** : Le relevé de qualification nomme l'essai
- **Choix** : une ligne de plus dans le bloc existant, exigée à partir de la version qui suit 1.2.5.
- **Alternatives écartées** : réécrire les relevés datés ; interroger GitHub depuis le build (il deviendrait dépendant du
  réseau).
- **Compromis** : le build prouve que la ligne existe ; le verdict et le tag de l'exécution se lisent à la revue.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| La feuille de route demande « machine ou runner dédié » | `ROADMAP.md` | runner hébergé, neuf à chaque exécution | runner hébergé retenu, limites écrites |
| La page durable de la répétition exclut l'installeur complet lancé depuis PowerShell 7, sans dire où il est prouvé | `release-gate-rehearsal.md`, « Exclus » | aucun contrôle | la page renverra vers cette capacité |
| L'inventaire des scripts classe la vérification d'une release « à la main » | `scripts/tests/test_script_inventory.py` | ce workflow | seul le nouveau script est lancé par un workflow ; les deux autres restent à la main |

## Stratégie de vérification

Cibles `.yml`, `.ps1` et `.md` : assertions textuelles pour le contrat, exécution réelle pour l'essai.

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| L'essai porte sur … | Somme différente ; Tag mal formé | tests de `scripts/tests` avec un faux `gh` | à écrire |
| L'essai porte sur … | Release publiée | exécution du workflow sur `v1.2.5` | manuel |
| … machine sans MORPHEUS | Machine déjà équipée | même module de tests, clé d'essai et profil d'essai | à écrire |
| … machine sans MORPHEUS | Runner qui fournit un JDK | exécution du workflow | manuel |
| … les deux PowerShell | Interpréteur inattendu ; Installeur lancé depuis PowerShell 7 | tests de `scripts/tests` ; exécution du workflow | à écrire et manuel |
| … un usage réel | Version différente du tag | tests de `scripts/tests` | à écrire |
| … un usage réel | Parcours complet | exécution du workflow | manuel |
| Le relevé … | les deux | `ReleaseGateRehearsalContractTest`, méthodes nouvelles | à écrire |

## Documentation durable et diagrammes à mettre à jour

Page durable à créer `docs/developer/specifications/published-installer-trial.md`, avec les quatre vues et sa ligne
d'index ; [`RELEASE_QUALIFICATION.md`](../../../../docs/project/validation/RELEASE_QUALIFICATION.md) ;
[`release-gate-rehearsal.md`](../../../../docs/developer/specifications/release-gate-rehearsal.md) ;
[`ROADMAP.md`](../../../../docs/project/governance/ROADMAP.md) ; [`scripts/README.md`](../../../../scripts/README.md).

## Questions ouvertes

Aucune.
