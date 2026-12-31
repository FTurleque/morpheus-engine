# Conception : réparer par l'installeur les clients MCP en ligne de commande

**Profil :** complet — l'installeur modifie la configuration de programmes tiers.

## Contexte

- [EXISTANT VÉRIFIÉ] `Install-CliClient` (`configure-mcp-clients.ps1`) sonde l'entrée par `mcp get`. Si elle est gérée,
  conforme au registre et différente des valeurs demandées, la fonction se termine par un `return` nu.
  `Install-JsonClient` réécrit l'entrée dans le même cas, après une sauvegarde.
- [EXISTANT VÉRIFIÉ] `Get-CliClientState` annonce `NeedsRepair` dans ce cas : la page des clients propose la réparation.
- [EXISTANT VÉRIFIÉ] `Test-ManagedCliProbeMatches` cherche quatre sous-chaînes. Une option ajoutée à la fin et un chemin
  prolongé (`D:\donnees` dans `D:\donnees-2`) passent pour conformes.
- [EXISTANT VÉRIFIÉ] `Uninstall-CliClient` montre le retrait : commande du registre, code de sortie contrôlé.
- [EXISTANT VÉRIFIÉ] `configure-mcp-clients-setup.ps1` cherche le seul identifiant de chaque client choisi au registre.

## Exigences couvertes

| Capacité | Exigence (titre exact) | Rubriques de conception qui y répondent |
|---|---|---|
| `installer-mcp-client-repair` | Une entrée périmée écrite par MORPHEUS est réparée | D1 |
| `installer-mcp-client-repair` | Une réparation qui échoue rétablit l'entrée précédente | D2 |
| `installer-mcp-client-repair` | Une entrée complétée par l'utilisateur est conservée | D3 |
| `installer-mcp-client-repair` | Un client n'est annoncé configuré que s'il porte les valeurs demandées | D4 |
| `installer-chosen-roots` | Un changement de racine est annoncé avant d'atteindre un client | D1, client non relevé |

## Composants et frontières

Le gestionnaire reste le seul à parler aux clients ; `configure-mcp-clients-setup.ps1` juge son résultat ; `MORPHEUS.iss`
l'affiche. Aucun code Java ne change.

## Modèle de domaine et invariants

Sans objet pour le produit. Invariant : le registre décrit une entrée en place, jamais une intention.

## Traitements et interactions

Voir la séquence et la vue d'activité. La détection et l'installation jugent la conformité par la même fonction : la page ne
peut pas proposer une réparation que l'installation refuserait.

## États et transitions

Les états de client affichés (`Available`, `AlreadyManaged`, `NeedsRepair`, `Conflict`) ne changent pas. Une entrée
complétée passe de `NeedsRepair` à `Conflict`, dont le texte dit « modifiée manuellement ».

## Contrats d'interface

Le registre garde sa version de format et ses champs. Les commandes sont celles des clients : `mcp get`, `mcp remove`,
`mcp add`. Une réparation journalise `REPAIR client=<id>`, un rétablissement `RESTORE client=<id>`.

## Persistance et intégrité

Le registre s'écrit après la relecture de l'entrée. Un arrêt entre le retrait et l'ajout laisse un registre qui décrit une
entrée absente : la sonde suivante échoue, et le chemin d'ajout existant la recrée si le client est choisi. Une installation silencieuse
qui ne nomme pas le client ne la recrée pas.

## Transactions, concurrence et idempotence

Les clients n'offrent pas de remplacement atomique : l'entrée manque pendant quelques secondes. Un client ouvert garde son
serveur en cours et lit la nouvelle entrée à sa prochaine session. Relancer une réparation réussie ne fait rien.

## Sécurité et isolation

Seule une entrée du registre est retirée. La commande affichée en cas d'échec ne contient que des chemins, déjà montrés
dans le résumé. La sortie d'un client n'est pas recopiée en entier dans le journal : elle peut porter une variable que
l'utilisateur a ajoutée.

## Gestion des erreurs et reprise

Le délai par commande reste `-NativeCommandTimeoutSeconds`. Un délai dépassé vaut échec, puis relecture : la commande a pu
aboutir, et l'entrée lue décide de la suite.

## Observabilité

`mcp-clients.log` porte chaque réparation, chaque rétablissement et chaque entrée conservée, avec sa raison.

## Performance et stratégie de mesure

Une réparation lance trois commandes après la première lecture : retrait, ajout, relecture. Au pire, sept en tout : lecture,
retrait, ajout, relecture, retrait, ajout, relecture. Chacune est bornée à 20 s, soit 140 s par client, après la recherche du
programme (`--version`, bornée de même). Aucun budget.

## Compatibilité, migration et retour arrière

Les registres existants sont lus sans conversion. Une entrée laissée périmée par une version antérieure est réparée à la
première installation où l'utilisateur la choisit. Retour arrière : revenir au `return`, sans donnée à convertir.

## Diagrammes

### Vues du changement

| Vue | Type réel | Question traitée | Parties montrées | Exigences (`capacité` › titre) | Destination durable |
|---|---|---|---|---|---|
| Composants | flowchart (composants) | Non applicable : la vue de déploiement montre les trois scripts, le client et le registre | | | |
| Séquence nominale et refus | sequenceDiagram (UML) | Comment une entrée périmée est-elle remplacée sans être perdue ? | Distribution et CI | Une entrée périmée écrite par MORPHEUS est réparée ; Une réparation qui échoue rétablit l'entrée précédente | page durable |
| Activité ou décision | flowchart (activité) | Quand une entrée est-elle réparée, conservée ou laissée ? | Distribution et CI | Une entrée complétée par l'utilisateur est conservée | page durable |
| Domaine et ports | classDiagram (UML) | Non applicable : aucun type du produit | | | |
| États | stateDiagram-v2 (UML) | Non applicable : les états affichés ne changent pas | | | |
| Persistance | erDiagram (entité-relation) | Non applicable : le format du registre ne change pas | | | |
| Paquets et modules | flowchart (paquets) | Non applicable : aucun module Java | | | |
| Cas d'utilisation | flowchart (cas d'utilisation) | Non applicable : même acteur, même geste | | | |
| Déploiement | flowchart (déploiement) | Qui écrit l'entrée d'un client en ligne de commande ? | Distribution et CI, Serveur MCP | Un client n'est annoncé configuré que s'il porte les valeurs demandées | page durable |
| Contexte externe | C4Context (C4) | Non applicable : clients déjà raccordés, aucun système nouveau | | | |

### Comment une entrée périmée est-elle remplacée sans être perdue ?

Type : sequenceDiagram (UML, séquence) · Portée : cible · Exigences : `installer-mcp-client-repair` › Une entrée périmée écrite par MORPHEUS est réparée ; Une réparation qui échoue rétablit l'entrée précédente

```mermaid
sequenceDiagram
    autonumber
    participant S as configure-mcp-clients-setup.ps1
    participant G as configure-mcp-clients.ps1
    participant C as Client en ligne de commande
    participant R as mcp-client-integrations.json
    S->>G: configurer les clients choisis
    G->>C: mcp get morpheus
    C-->>G: entrée périmée, conforme au registre
    G->>C: mcp remove morpheus
    alt retrait refusé
        G-->>S: échec, entrée inchangée
    else retrait fait
        G->>C: mcp add, valeurs demandées
        G->>C: mcp get morpheus
        alt valeurs demandées en place
            G->>R: nouvelle commande, nouvelles racines
        else ajout refusé
            G->>C: mcp add, valeurs du registre
            G-->>S: échec, entrée rétablie ou commande à lancer
        end
    end
    S->>R: comparer aux valeurs demandées
```

L'entrée relue décide, pas le code de sortie de l'ajout.

### Quand une entrée est-elle réparée, conservée ou laissée ?

Type : flowchart (activité, adaptation UML) · Portée : cible · Exigences : `installer-mcp-client-repair` › Une entrée complétée par l'utilisateur est conservée

```mermaid
flowchart TD
    d(["Client choisi, entrée morpheus présente"]) --> v{"Valeurs demandées en place ?"}
    v -->|"oui"| ok["Ne rien lancer"]
    v -->|"non"| g{"Écrite par MORPHEUS ?"}
    g -->|"non"| laisse["Laisser et signaler"]
    g -->|"oui"| f{"Forme reconnue et égale au registre ?"}
    f -->|"non"| garde["Conserver, donner la commande"]
    f -->|"oui"| rep["Retirer, ajouter, relire"]
```

Le doute conserve : une entrée illisible n'est jamais retirée.

### Qui écrit l'entrée d'un client en ligne de commande ?

Type : flowchart (déploiement, adaptation UML) · Portée : existant et cible · Exigences : `installer-mcp-client-repair` › Un client n'est annoncé configuré que s'il porte les valeurs demandées

```mermaid
flowchart LR
    subgraph poste["Poste Windows de l'utilisateur"]
        iss["MORPHEUS.iss"]
        setup["configure-mcp-clients-setup.ps1"]
        gest["configure-mcp-clients.ps1"]
        reg["mcp-client-integrations.json"]
        cli["copilot, claude, codex"]
        conf["Configuration du client"]
    end
    iss -->|"lance"| setup
    setup -->|"lance"| gest
    gest -->|"mcp get, mcp add"| cli
    gest -.->|"mcp remove puis mcp add"| cli
    cli -->|"écrit"| conf
    gest -->|"décrit l'entrée"| reg
    setup -.->|"compare commande et racines"| reg
```

MORPHEUS n'écrit jamais le fichier du client.

## Décisions

### D1 : retirer puis ajouter
- **Nature** : [PROPOSITION]
- **Exigences servies** : Une entrée périmée écrite par MORPHEUS est réparée
- **Choix** : `mcp remove` avec les arguments du registre, `mcp add`, puis `mcp get`.
- **Alternatives écartées** : ajouter par-dessus (le refus ou le remplacement d'un doublon dépend du client) ; écrire dans
  le fichier du client (format non documenté pour nous). Aucune commande de mise à jour n'existe dans `claude mcp` ni dans
  `copilot mcp`. Codex n'est pas relevé : son entrée est conservée et signalée.
- **Compromis** : l'entrée manque pendant l'opération.
- **ADR** : GEN-0096 respecté.

### D2 : rétablir avec les valeurs du registre
- **Nature** : [PROPOSITION]
- **Exigences servies** : Une réparation qui échoue rétablit l'entrée précédente
- **Choix** : la conformité exacte ayant été vérifiée, le registre suffit à reconstruire l'entrée.
- **Alternatives écartées** : sauvegarder le fichier du client (il porte d'autres réglages, parfois des secrets).
- **Compromis** : un rétablissement refusé laisse le client sans entrée ; la commande est donnée.
- **ADR** : GEN-0096 respecté.

### D3 : conformité exacte, le doute conserve
- **Nature** : [PROPOSITION]
- **Exigences servies** : Une entrée complétée par l'utilisateur est conservée
- **Choix** : lire commande, arguments et variables dans la sortie de `mcp get`, par client, et les comparer un à un. Une
  forme inconnue vaut « modifiée ».
- **Alternatives écartées** : garder les sous-chaînes (la réparation effacerait `--tools core`, que la page utilisateur
  promet de garder) ; réinjecter les options trouvées (deviner ce que l'utilisateur a voulu).
- **Compromis** : un client qui change sa sortie rend la réparation impossible jusqu'à une correction ; le message le dit.
- **ADR** : GEN-0096 respecté.

### D4 : juger ce qui a été lu, pas l'intention
- **Nature** : [PROPOSITION]
- **Exigences servies** : Un client n'est annoncé configuré que s'il porte les valeurs demandées
- **Choix** : exiger que cette exécution ait trouvé les valeurs demandées dans le client, et comparer commande et racines de son
  entrée du registre, écrite après relecture.
- **Alternatives écartées** : juger le registre seul (il survit à une entrée que l'utilisateur a retirée) ; sonder une fois de plus
  chaque client (même information, plus lente).
- **Compromis** : un échec de client reste un avertissement ; le programme est installé.
- **ADR** : non concerné.

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| La page développeur dit que `Install-CliClient` réécrit l'entrée | `docs/developer/MCP.md` | `Install-CliClient` | rendu vrai par ce change |
| La page utilisateur promet une réparation pour tout client | `docs/user/MCP_CLIENTS.md` | même fonction | rendu vrai, exception des entrées complétées écrite |
| L'audit propose de retirer puis ajouter sans relever que la conformité par sous-chaînes effacerait une option ajoutée | AUD-DEP-46 | `Test-ManagedCliProbeMatches` | troisième exigence |
| Le faux client accepte un ajout en double | `New-FakeMcpCli` | comportement réel à relever | tâches 1.1 et 1.2 |

## Stratégie de vérification

Cibles `.ps1` et `.iss` : assertions textuelles pour le contrat, scénarios exécutés sous Windows pour le comportement.

| Exigence | Scénario | Preuve | État |
|---|---|---|---|
| Une entrée périmée … | tous, pour Copilot CLI et Claude Code ; Codex conservé | `scripts/verify-m28-mcp-client-integration.ps1`, scénarios 15, 17 et 18 | écrit |
| Une entrée périmée … | Programme déplacé, client réel | essai sur Claude Code et Copilot CLI installés, configuration d'essai | manuel |
| Une réparation qui échoue … | les trois | même script, scénarios 20 à 22, faux client qui échoue à la demande | écrit |
| Une entrée complétée … | les trois | même script, scénario 19, sorties relevées sur les clients réels | écrit |
| Un client n'est annoncé … | Client resté périmé | même script, scénario 23 ; `scripts/verify-windows-setup-mcp-smoke.ps1`, journal ; page de fin relue | écrit et manuel |

## Documentation durable et diagrammes à mettre à jour

Page durable à créer `docs/developer/specifications/installer-mcp-client-repair.md`, avec les trois vues et sa ligne
d'index ; [`MCP_CLIENTS.md`](../../../../docs/user/MCP_CLIENTS.md) ; [`MCP.md`](../../../../docs/developer/MCP.md) ;
[`integration/README.md`](../../../../integration/README.md).

## Questions ouvertes

Aucune.
