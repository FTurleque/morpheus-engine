# Conception : tenir l'aide d'une commande égale à ses options

**Profil :** complet, l'aide change et un gate est étendu.

## Contexte

- [EXISTANT VÉRIFIÉ] `MorpheusCli` écrit `morpheus [--json] policy audit --id ID`. `MorpheusPolicyCli` déclare pour `audit`
  les options `id`, `offset` et `limit`, et `docs/user/POLICY_PACKS.md` documente la pagination.
- [EXISTANT VÉRIFIÉ] `MorpheusHelpInvocationsParseTest` développe chaque ligne d'usage en commandes et les lance chacune
  sur un store vide. Les groupes facultatifs sont retirés.
- [EXISTANT VÉRIFIÉ] Comparaison à la main de toutes les familles avec l'aide : `policy audit` est la seule ligne
  incomplète. `views create` et `views update` renvoient aux options de requête par `[query options]`.
- [EXISTANT VÉRIFIÉ] Certaines familles déclarent une union d'options puis en refusent une partie selon l'action
  (`change-orchestration`, `augmented-context`, `provider-plugins`). Lire leurs déclarations ne suffit pas à connaître les
  options d'une action.
- [EXISTANT VÉRIFIÉ] `GlobalArgs#parse` lit une option globale à toute position ; les lanceurs `api` et `mcp` refusent
  `--json`.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `cli-command-help` | Une option acceptée par une commande figure sur sa ligne d'usage | D1, D2, D3 |
| `cli-command-help` | Une option facultative d'une ligne d'usage est acceptée par sa commande | D1, D2 |

## Composants et frontières

Le texte vit dans `MorpheusCli`, la garde dans les tests de `morpheus-cli`, module dont elle lit les tables internes. Aucune frontière ne bouge. Voir la vue de composants.

## Modèle de domaine et invariants

Sans objet : aucun type de production ne change.

## Traitements et interactions

Pour chaque commande documentée, la garde essaie une option à la fois et lit le code de sortie. Voir la vue d'activité.

## États et transitions

Sans objet : aucun cycle de vie.

## Contrats d'interface

L'aide de `policy audit` devient `morpheus [--json] policy audit --id ID [--offset N] [--limit N]`. Aucune option, aucun code, aucune sortie JSON ne change.

## Persistance et intégrité

Sans objet : aucune donnée persistée.

## Transactions, concurrence et idempotence

Sans objet : aucun traitement concurrent.

## Sécurité et isolation

Sans objet : lecture de fichiers suivis du dépôt, sans donnée externe.

## Gestion des erreurs et reprise

Le refus d'une option non reconnue garde son message et son code `2`. La garde rend toutes les divergences en une fois.

## Observabilité

Sans objet : aucun journal ni compteur du produit.

## Performance et stratégie de mesure

La garde lance au plus une commande par couple ligne et option. Un refus d'usage précède l'ouverture du store. La durée de la classe est relevée avant et après dans le rapport Surefire ; aucun seuil n'est posé.

## Compatibilité, migration et retour arrière

Aucune rupture. Un script qui compare le texte de l'aide voit une ligne plus longue.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants, adaptation UML) | Quels éléments relient l'aide aux options ? | CLI et câblage ; Gates et preuves | `cli-command-help` › Une option acceptée par une commande figure sur sa ligne d'usage ; `cli-command-help` › Une option facultative d'une ligne d'usage est acceptée par sa commande | `docs/developer/specifications/cli-command-help.md` |
| Séquence nominale et refus | sequenceDiagram (UML) | Non applicable : pour un gate, la vue d'activité remplace la séquence | — | — | — |
| Activité ou décision | flowchart (activité, adaptation UML) | Comment une option est-elle jugée ? | Gates et preuves | `cli-command-help` › Une option acceptée par une commande figure sur sa ligne d'usage ; `cli-command-help` › Une option facultative d'une ligne d'usage est acceptée par sa commande | `docs/developer/specifications/cli-command-help.md` |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type de production ne change | — | — | — |
| États | stateDiagram-v2 (UML) | Non applicable : aucun cycle de vie | — | — | — |
| Persistance | erDiagram (entité-relation) | Non applicable : aucune donnée persistée | — | — | — |
| Paquets et modules | flowchart (paquets, adaptation UML) | Non applicable : aucune dépendance entre modules ni paquets ne change | — | — | — |
| Cas d'utilisation | flowchart (cas d'utilisation, adaptation UML) | Non applicable : aucune commande, aucun outil, aucune route n'est ajouté | — | — | — |
| Déploiement | flowchart (déploiement, adaptation UML) | Non applicable : aucun processus ni installeur ne change | — | — | — |
| Contexte externe | C4Context (C4) | Non applicable : aucun système externe | — | — | — |

### Quels éléments relient l'aide aux options ?

Type : flowchart (composants, adaptation UML) · Portée : existant (plein) et cible (pointillé) · Exigences : `cli-command-help` › Une option acceptée par une commande figure sur sa ligne d'usage ; `cli-command-help` › Une option facultative d'une ligne d'usage est acceptée par sa commande

```mermaid
flowchart LR
    subgraph cli["CLI et câblage"]
        aide["MorpheusCli : texte d'aide"]
        opt["CommandOptions"]
        fam["Classes de capacité : tables d'options"]
        lan["Parseurs des lanceurs api et mcp"]
    end
    subgraph gates["Gates et preuves"]
        g["MorpheusHelpInvocationsParseTest"]
        tr["CliCommandTranscriptTest"]
    end
    fam --> opt
    g -->|"lit"| aide
    g -->|"lance"| fam
    g -->|"lance"| lan
    g -.->|"complète le vocabulaire"| fam
    tr -->|"fige"| aide
```

Le lien pointillé est le seul ajout : les tables d'options par action nourrissent le vocabulaire essayé. Le verdict vient de
la commande lancée, pas de la table.

### Comment une option est-elle jugée ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `cli-command-help` › Une option acceptée par une commande figure sur sa ligne d'usage ; `cli-command-help` › Une option facultative d'une ligne d'usage est acceptée par sa commande

```mermaid
flowchart TD
    a(["Commande documentée et option"]) --> b{"Option globale, ou commande help ?"}
    b -->|"oui"| c["Non jugée"]
    b -->|"non"| d{"Où l'option est-elle écrite ?"}
    d -->|"obligatoire sur la ligne"| e["Déjà exercée par la garde actuelle"]
    d -->|"entre crochets"| f["Lancer avec l'option"]
    d -->|"absente de la ligne"| g["Lancer avec l'option"]
    f --> h{"Code 2 ?"}
    h -->|"oui"| i["Échec : option documentée et refusée"]
    h -->|"non"| j["Conforme"]
    g --> k{"Code 2 ?"}
    k -->|"oui"| j
    k -->|"non"| l["Échec : option acceptée et non documentée"]
```

Le code `2` appartient au seul analyseur d'options, ce que la garde actuelle établit déjà. Tout autre code signifie que
l'option a été acceptée.

## Décisions

### D1 : juger en lançant la commande

- **Nature** : [PROPOSITION]
- **Exigences servies** : Une option acceptée par une commande figure sur sa ligne d'usage ; Une option facultative d'une ligne d'usage est acceptée par sa commande
- **Choix** : étendre `MorpheusHelpInvocationsParseTest`, qui sait déjà développer une ligne et la lancer. Le résultat observé vaut pour toutes les familles, y compris celles qui refusent après leur déclaration.
- **Alternatives écartées** : comparer l'aide aux seules tables `ACTION_OPTIONS` (la plupart des familles n'en ont pas) ; produire l'aide depuis les déclarations (réécriture de chaque famille, ordre et libellés perdus).
- **Compromis** : une option déclarée hors table et absente de toute l'aide n'est pas essayée, donc pas vue ; la limite est écrite dans la Javadoc.
- **ADR** : non concerné.

### D2 : résoudre `[query options]` vers `query execute`

- **Nature** : [PROPOSITION]
- **Exigences servies** : Une option acceptée par une commande figure sur sa ligne d'usage ; Une option facultative d'une ligne d'usage est acceptée par sa commande
- **Choix** : le renvoi vaut les options de requête de la ligne `query execute`, hors scope. Un renvoi inconnu fait échouer la garde.
- **Alternatives écartées** : développer les options sur les lignes `views` (lignes trop longues pour l'aide générale).
- **Compromis** : un nouveau renvoi demande une entrée dans la garde.
- **ADR** : non concerné.

### D3 : clarifier l'ADR-0186 sans le remplacer

- **Nature** : [PROPOSITION]
- **Exigences servies** : Une option acceptée par une commande figure sur sa ligne d'usage
- **Choix** : compléter la phrase du contexte sur les formes d'aide (`help <commande>`, `--help`, `-h`) et le compromis qui dit que la garde ne passe pas les options facultatives. La décision ne change pas ; `.claude/rules/adr.md` permet cette clarification.
- **Alternatives écartées** : un nouvel ADR (aucune décision structurelle) ; laisser le texte (il deviendrait faux avec ce change).
- **Compromis** : l'ADR peut être édité aussi par le lot qui traite les codes 3 et 4 : sections distinctes, à relire à l'intégration.
- **ADR** : ADR-0186, clarifié.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| L'aide de `policy audit` omet deux options | `MorpheusCli` | `MorpheusPolicyCli` | corrigé ici |
| « Les options globales doivent précéder la commande » | `docs/user/CLI.md`, §2 | `GlobalArgs#parse` | corrigé ici |
| L'ADR ne cite que deux formes d'aide | ADR-0186, contexte | `GlobalArgs`, `cli-command-help` | clarifié ici |

## Stratégie de vérification

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Une option acceptée par une commande figure sur sa ligne d'usage | L'aide de la révision courante est complète ; Une option acceptée manque à la ligne ; Aucune option n'est essayée | `MorpheusHelpInvocationsParseTest`, méthodes nouvelles | à écrire |
| Une option acceptée par une commande figure sur sa ligne d'usage | L'aide de la lecture du journal des politiques montre sa pagination | `CliCommandTranscriptTest`, transcriptions `help` et `help-policy` | à mettre à jour |
| Une option facultative d'une ligne d'usage est acceptée par sa commande | les trois | `MorpheusHelpInvocationsParseTest`, méthodes nouvelles | à écrire |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/specifications/cli-command-help.md` (exclusion à préciser, deux exigences, deux vues, traçabilité) ; `docs/user/CLI.md` ; `docs/architecture/adr/GEN-0186-tenir-un-contrat-cli-scriptable-valide-avant-tout-effet.md`.

## Questions ouvertes

Aucune.
