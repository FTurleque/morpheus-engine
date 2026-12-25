# Conception : répéter avant le tag le gate d'installeur que le tag exécute

**Profil :** complet — un workflow et un gate de build changent.

## Contexte

- [EXISTANT VÉRIFIÉ] `release.yml`, job `windows-release` : étape « Run full M28 gate before release », qui lit la version
  du nom du tag et appelle `./scripts/validate-m28.ps1 -Version $Matches.version -BaseRef origin/main`.
- [EXISTANT VÉRIFIÉ] `nightly.yml`, job `release-rehearsal` : `validate-m20.sh` et `validate-m20.ps1 -Version $version
  -TestSigning`, version lue du POM ; lancé sur planification ou par `workflow_dispatch`, sur la référence demandée.
- [EXISTANT VÉRIFIÉ] `ci.yml` : `.\scripts\validate-m28.ps1 -Version 1.2.4`, sans `-BaseRef`.
- [EXISTANT VÉRIFIÉ] `WorkflowText` (suite d'architecture) lit déjà le texte des workflows pour d'autres contrats ;
  `ReleaseQualificationContractTest` tient ceux de la release.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `release-gate-rehearsal` | La répétition de release exécute le gate d'installeur du tag | D1 |
| `release-gate-rehearsal` | L'invocation du gate ne diverge pas entre la répétition et la release | D2 |
| `release-gate-rehearsal` | Un tag de release suit une répétition verte du même commit | D3 |

## Composants et frontières

`.github/workflows/nightly.yml` ; un test de contrat ; `docs/project/validation/RELEASE_QUALIFICATION.md`. Aucun module
de production.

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

La répétition ne reçoit aucun secret de publication ni d'attestation (`release-attestation-isolation`) : elle construit et
vérifie, elle ne publie pas. Actions épinglées par SHA, comme les autres étapes.

## Gestion des erreurs et reprise

Un échec d'infrastructure se distingue d'un refus du gate par le relevé du validateur ; la relance sans changement de code
reste permise et se consigne, comme dans la validation 1.2.4.

## Observabilité

Le relevé du validateur est téléversé comme preuve de la répétition, comme pour `validate-m20`.

## Performance et stratégie de mesure

Durée du job à consigner après les premières exécutions ; plafond de `workflow-job-time-limit` à relever seulement avec sa
justification, jamais pour faire passer.

## Compatibilité, migration et retour arrière

Sans effet sur les utilisateurs. Retour arrière : retirer l'étape et le contrat.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Quel workflow exécute quel gate, avant et après ? | Distribution et CI | les deux premières | page durable ; `docs/developer/BUILD_AND_TEST.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : pour un workflow, la vue d'activité remplace la séquence | | | |
| Activité ou décision | flowchart (activité) | Par quelles étapes un commit devient-il une release ? | Distribution et CI | les trois | `RELEASE_QUALIFICATION.md` |
| Domaine et ports | classDiagram (UML) | Non applicable | | | |
| États | stateDiagram-v2 (UML) | Non applicable | | | |
| Persistance | erDiagram (entité-relation) | Non applicable | | | |
| Paquets et modules | flowchart (paquets) | Non applicable | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable | | | |
| Déploiement | flowchart (déploiement) | Non applicable : mêmes runners | | | |
| Contexte externe | C4Context (C4) | Non applicable | | | |

### Quel workflow exécute quel gate, avant et après ?

Type : flowchart (vue de composants, adaptation UML) · Portée : existant et cible · Exigences : les deux premières de `release-gate-rehearsal`

```mermaid
flowchart LR
    subgraph wf["Workflows"]
        ci["ci.yml : verify (Windows)"]
        night["nightly.yml : release-rehearsal"]
        rel["release.yml : windows-release"]
    end
    subgraph gates["Validateurs"]
        m28["validate-m28.ps1"]
        m28b["validate-m28.ps1 -BaseRef origin/main"]
        m20["validate-m20"]
    end
    contrat["Contrat de build (cible)"]
    ci --> m28
    night --> m20
    rel --> m28b
    night -.->|"cible"| m28b
    contrat -.->|"compare"| night
    contrat -.->|"compare"| rel
```

### Par quelles étapes un commit devient-il une release ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : les trois exigences de `release-gate-rehearsal`

```mermaid
flowchart TD
    c(["Commit candidat sur main"]) --> r["Répétition par workflow_dispatch sur ce commit"]
    r --> v{"Gate du tag accepté ?"}
    v -->|"non"| fix["Corriger sur main, aucun tag créé"]
    fix --> c
    v -->|"oui"| tag["Créer le tag vX.Y.Z sur ce commit"]
    tag --> rel["Workflow de release : même gate, puis build, attestation, publication"]
    rel --> q["Relevé de qualification : exécution de la répétition et commit nommés"]
```

La boucle de correction ne consomme plus de numéro de version.

## Décisions

### D1 : la répétition appelle le validateur, pas une copie de ses étapes
- **Nature** : [DÉCISION]
- **Exigences servies** : La répétition de release exécute le gate d'installeur du tag
- **Choix** : même script, mêmes arguments ; la version vient du POM, comme pour `validate-m20`.
- **Alternatives écartées** : ajouter `-BaseRef` à la CI de chaque PR (coût payé par toute PR pour un risque de release) ;
  un tag de pré-version `-rc` (crée des tags jetables, contre « un tag stable est immuable »).
- **Compromis** : lane nocturne Windows plus longue.
- **ADR** : non concerné.

### D2 : contrat textuel sur les deux workflows
- **Nature** : [DÉCISION]
- **Exigences servies** : L'invocation du gate ne diverge pas entre la répétition et la release
- **Choix** : assertion textuelle par `WorkflowText`, appariée à l'assertion que l'invocation est trouvée dans chaque
  fichier ; intention : la commande qui décide d'une publication est celle qu'on a répétée (skill `enforcement-choice` :
  un YAML n'offre pas d'autre prise).
- **Alternatives écartées** : une action composite partagée (déplacerait la commande hors des deux fichiers, et les
  actions locales compliquent l'épinglage).
- **Compromis** : sensible à la mise en forme ; le test normalise les blancs.
- **ADR** : non concerné.

### D3 : l'ordre « répétition puis tag » est une règle de procédure consignée
- **Nature** : [DÉCISION]
- **Exigences servies** : Un tag de release suit une répétition verte du même commit
- **Choix** : ligne obligatoire du relevé de qualification, tenue par le contrat qui juge déjà ces relevés si sa forme le
  permet ; sinon par la revue.
- **Alternatives écartées** : faire vérifier par `release.yml` qu'une répétition verte existe (appel d'API au moment du
  tag : le tag est déjà consommé si la vérification échoue).
- **Compromis** : règle en partie manuelle.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| Le commentaire de `release.yml` dit que le gate « a normalement déjà passé sur ce commit exact » en CI | `release.yml`, job `windows-release` | `ci.yml` : arguments différents | corriger le commentaire avec ce changement |
| `ci.yml` porte la version en dur (`1.2.4`) alors que la lane nocturne la lit du POM | `ci.yml` | `nightly.yml` | hors périmètre ; à signaler |
| « La commande qui décide d'une publication n'est jamais exécutée avant que le tag existe » : la cible `r3` de la lane nocturne Windows lance déjà ce gate, par le dispatcher et `validate-r3.ps1`, avec la même base | `proposal.md` | `nightly.yml`, job `windows-validators` ; `scripts/validate-r3.ps1` | la répétition reste utile : `r3` n'est pas tenue égale à la release (interpréteur, arguments) et refuse une branche qui modifie un workflow ; le coût nocturne en double est à arbitrer par le mainteneur |
| La limite de 45 minutes de `windows-release` laissait 4 minutes au pire cas estimé (gate 29,4 min, scénarios de mise à jour interrompue 10 min, reste du job 1,1 min) | `release.yml` | durées des exécutions de la CI | portée à 90 minutes, justification dans le commentaire ; un tag ne doit pas être perdu par un délai |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| La répétition … gate d'installeur du tag | les deux | exécution par `workflow_dispatch` sur une branche d'essai, relevé téléversé | manuel, par le mainteneur |
| L'invocation … ne diverge pas | les deux | test de contrat, violation plantée | à écrire |
| Un tag de release suit … | les deux | relevé de la prochaine release | manuel |

## Documentation durable et diagrammes à mettre à jour

Page durable `release-gate-rehearsal.md` ; `docs/project/validation/RELEASE_QUALIFICATION.md` ;
`docs/developer/BUILD_AND_TEST.md` ; `scripts/README.md` si l'usage de `-BaseRef` y est décrit.

## Questions ouvertes

Tranchées par le mainteneur le 2026-12-25, à la préparation de la campagne PREMIER-CONTACT :

- `-BaseRef` : un commit de `main` non tagué exerce le gate à l'identique, la valeur par défaut étant celle du tag. Le contrat
  compare aussi le `shell` de l'étape.
- Coût : le gate s'exécute chaque nuit et sur `workflow_dispatch`.
