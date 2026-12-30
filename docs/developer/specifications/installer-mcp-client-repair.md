# Réparation des clients MCP en ligne de commande par l'installeur (`installer-mcp-client-repair`)

Spec de référence : [`openspec/specs/installer-mcp-client-repair/spec.md`](../../../openspec/specs/installer-mcp-client-repair/spec.md) · Changement
`2026-12-30-repair-command-line-mcp-clients-through-the-installer` · Relevé du 2026-12-29 sur `44f633525` et ce changement.

## Objet et périmètre

Une réparation annoncée par l'installeur Windows pour GitHub Copilot CLI, Claude Code ou OpenAI Codex est faite, ou son échec
est dit. L'entrée que l'utilisateur a complétée reste la sienne.

- **Acteurs** : utilisateur de l'installeur ; déploiement silencieux ; désinstalleur.
- **Inclus** : `integration/configure-mcp-clients.ps1`, `integration/configure-mcp-clients-setup.ps1` et la page de fin de
  `distribution/windows/MORPHEUS.iss`.
- **Exclus** : les clients configurés par un fichier JSON ; l'écriture directe dans le fichier d'un client en ligne de commande ;
  Linux ; le choix de proposer ou non la réparation ([racines retenues](installer-chosen-roots.md)).

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Une entrée périmée écrite par MORPHEUS est réparée | retrait, ajout, relecture, registre ; jamais pour un client non relevé | `[EXIGENCE]` |
| R2 | Une réparation qui échoue rétablit l'entrée précédente | l'entrée relue décide ; le registre dit ce qui est en place | `[EXIGENCE]` |
| R3 | Une entrée complétée par l'utilisateur est conservée | comparaison exacte ; le doute conserve | `[EXIGENCE]` |
| R4 | Un client n'est annoncé configuré que s'il porte les valeurs demandées | commande et racines comparées, client par client | `[EXIGENCE]` |

## Comportement relevé sur les clients réels

`[EXISTANT VÉRIFIÉ]` Relevé du 2026-12-29 sous Windows, avec une configuration d'essai (`CLAUDE_CONFIG_DIR`, `COPILOT_HOME`) et
un programme inoffensif à la place de `morpheus.exe`.

| Question | Claude Code 2.1.337 | GitHub Copilot CLI 1.0.77 |
|---|---|---|
| Forme de `mcp get` | texte : `Scope`, `Status`, `Issue` éventuel, `Type`, `Command`, `Args`, `Timeout` éventuel, `Environment` et une variable par ligne | JSON avec `--json` : `tools`, `type`, `command`, `args`, `env`, `source`, `enabled`, `timeout` éventuel ; valeurs non masquées, alors que la forme en texte les masque |
| Arguments | joints par une espace : deux arguments et un seul qui contient l'espace se lisent pareil | liste |
| Encodage | UTF-8, quelle que soit la page de codes | UTF-8 |
| Entrée absente | code 1, `No MCP server named "morpheus"` | code 1, `Server "morpheus" not found` |
| Ajout en double | refusé, code 1 | refusé, code 1 ; le message dit de retirer d'abord |
| Retrait d'une entrée absente | code 1 | code 1 |
| Entrée présente dans deux périmètres | `mcp get` montre celle du projet ; `mcp remove` sans périmètre refuse, code 1 | non relevé |
| Commande de mise à jour | aucune | aucune |
| Démarrage du serveur déclaré | `mcp get` le lance dans un dossier approuvé, pas ailleurs (`Not checked`) | non constaté |
| Configuration illisible | non relevé | code 1, autre message |
| `--` tapé sans apostrophes dans PowerShell | transmis (programme) | retiré par PowerShell, car npm installe un script : l'entrée est écrite sans `--stdio` |

**OpenAI Codex : non relevé**, absent du poste. Ce qui suit vient de la lecture de son code public
(`codex-rs/cli/src/mcp_cmd.rs`, le 2026-12-30), pas d'un essai :

- `codex mcp get` écrit un champ par ligne, et toutes les variables sur une seule, triées. Chaque valeur est remplacée par `*****` ;
  la version 0.40 la montrait ;
- une entrée absente rend le code 1 ; `codex mcp add` remplace une entrée du même nom sans refuser.

Le faux client des scénarios suit cette lecture : valeurs masquées, ou montrées quand un fichier `codex.values` l'accompagne.

## Comportement détaillé

`[EXISTANT VÉRIFIÉ]` :

- **Démarrage du client** : dans le répertoire système de Windows, jamais dans celui d'où l'installeur est ouvert. Un client lit la
  configuration du répertoire où il démarre. La détection lance `mcp get`, et Claude Code peut alors lancer le serveur
  déclaré quand il tient ce répertoire pour approuvé.
- **Lecture** (`Read-CliEntry`) : `read` ; `unreadable`, réponse dont une ligne ou un champ n'est pas connu ; `absent`, dit par le
  client ; `unanswered`, sans réponse ou refus d'une autre nature. La sortie est lue en UTF-8 : dans la page de codes de la console,
  un accent change le chemin.
- **Comparaison** (`Test-CliEntryCarries`), la même pour la détection, l'installation et la désinstallation : commande, arguments
  `mcp --stdio` et les deux variables, une à une, sans aucune autre. Seule la casse d'un chemin est ignorée. Une entrée de Claude Code hors
  du périmètre utilisateur, une entrée de Copilot désactivée ou dont les outils sont filtrés, un délai ajouté : forme inconnue.
- **Client non relevé** (Codex, `Compare-UnobservedEntry`) : jamais réparé. Ce qu'il montre est comparé champ par champ, d'après
  son code public :
  - valeurs montrées et égales : l'entrée est à jour, et la désinstallation la retire ;
  - une valeur montrée, un argument ou un nom de variable diffère : l'utilisateur a modifié l'entrée, elle est conservée ;
  - **valeurs masquées**, ou champ inconnu : l'entrée est non relisible (`Test-CliEntryHidden`). Un ajout réussi est dit accepté, pas
    configuré, sans échec, `-Strict` compris. À l'exécution suivante, l'entrée est laissée en place et n'est pas dite modifiée. **MORPHEUS
    ne la retire pas à la désinstallation**, faute de savoir si elle est encore la sienne : il donne `codex mcp remove morpheus`, et
    le registre garde sa ligne ;
  - un `mcp get` refusé ne dit pas pourquoi. À l'installation, un ajout est tenté et le registre garde sa ligne. À la
    désinstallation, l'entrée compte pour absente et le registre l'oublie : une configuration illisible lui fait perdre une
    entrée encore là, contre le point 5 de GEN-0096. La décision revient au mainteneur.
- **Premier ajout** : relu comme une réparation. L'entrée demandée est lue : le client est configuré. Autre chose est là après un ajout
  réussi ou arrêté au délai : l'entrée est enregistrée comme écrite par MORPHEUS, et le client est dit non vérifié. Pour Codex, un
  ajout réussi dont la relecture est refusée a la même suite.
- **Réparation** (`Repair-CliClient`) : `mcp remove`, `mcp add`, `mcp get`. L'entrée relue décide, pas un code de sortie : une
  commande arrêtée au délai a pu aboutir. Le registre s'écrit après la relecture.
- **Échec** : retrait refusé, rien d'autre n'est lancé. Ajout refusé ou entrée relue différente, l'entrée précédente est écrite de
  nouveau avec les valeurs du registre. Si elle ne peut pas l'être et que le client répond qu'il n'a plus d'entrée, le registre
  l'oublie ; le message conseille de relancer l'installeur et de cocher le client, puis donne la commande d'ajout, dont l'entrée
  n'est ni mise à jour ni retirée par MORPHEUS. Si le client ne répond plus, ou d'une façon inconnue, son entrée est laissée, le
  registre garde sa ligne et le message dit que l'entrée n'a pas pu être vérifiée.
- **Entrée absente** d'un client relevé : le registre l'oublie avant l'ajout.
  Seul un client qui dit l'entrée absente en reçoit une : un refus d'une autre
  nature n'ajoute rien.
- **Interruption** : avant l'ajout, l'entrée manque ; le client est proposé comme disponible et l'ajout la recrée. Une installation
  silencieuse ne la recrée que si elle nomme ce client. Après
  l'ajout, l'entrée demandée est en place et le registre porte encore l'ancienne : la détection la reconnaît, et l'installation
  suivante corrige le registre sans toucher au client. `BEGIN-REPAIR` dans le journal marque le début.
- **Client lancé par un fichier `.cmd`** : l'interpréteur relit `%`, `&`, `|`, `<`, `>` et `^`. Quand une valeur à écrire ou à
  rétablir en contient un, rien n'est retiré.
- **Désinstallation** : un client qui ne répond pas garde son entrée et sa ligne au registre. Un retrait arrêté au délai est relu.
- **Commande donnée à l'utilisateur** (`Format-CliUpdate`, `Format-CliAdd`) : écrite pour PowerShell, valeurs et `'--'` entre
  apostrophes, apostrophes typographiques doublées comme la droite. Quand le `PATH` donne d'abord une autre commande du même nom,
  elle nomme le client par son chemin. Quand le nom du client mène à un fichier `.cmd` qui changerait
  une valeur, elle nomme le programme ou le script `.ps1` par son chemin ; s'il n'y en a pas, aucune commande n'est donnée et le
  message demande de choisir d'autres répertoires.
- **Commande donnée pour Codex** : le retrait seul, puis relancer le setup et cocher le client. Une entrée ajoutée à la main ne
  pourrait pas être relue, et le registre décrirait encore la précédente.
- **Journal** (`mcp-clients.log`) : `ACCEPTED`, `BEGIN-REPAIR`, `REPAIR`, `RESTORE`, `LOST`, `UNVERIFIED`, `FAILED`, `PRESERVE` avec sa raison
  (`managed-entry-modified`, `entry-not-readable`, `entry-not-answered`, `entry-values-hidden`, `outdated-entry-not-updated`,
  `arguments-not-passable`) et `NOT-CURRENT`, écrit par `configure-mcp-clients-setup.ps1`. La réponse de `mcp get` n'y est
  jamais copiée : elle peut porter une variable de l'utilisateur.
- **Verdict de l'installeur** : le gestionnaire rend ce que chaque client porte à la fin de cette exécution (`-PassThru` : `current`,
  `kept`, `absent`, `unverified`, `hidden`). `configure-mcp-clients-setup.ps1` exige `current`, compare aussi la commande et les racines du
  registre aux valeurs demandées, et écrit le verdict par client (`-ResultPath`) avec sa raison : `command`, `roots`, `modified`,
  `absent`, `unverified`, `registry`, `hidden`. `hidden` n'est pas un échec : la page de fin et `install.log` disent à part que le
  client a accepté l'entrée et n'en montre pas les valeurs. Le registre seul ne suffit pas : il survit à une entrée retirée par l'utilisateur. La page de fin nomme les clients configurés et, à part, ceux qui ne portent pas
  ces valeurs ; `install.log` nomme ces derniers. L'installation du programme n'échoue pas, et aucun message ne s'ouvre.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Séquence | sequenceDiagram (UML) | Comment une entrée périmée est-elle remplacée sans être perdue ? | Distribution et CI | R1, R2 | [ci-dessous](#comment-une-entrée-périmée-est-elle-remplacée-sans-être-perdue-) |
| Activité | flowchart (activité, adaptation UML) | Quand une entrée est-elle réparée, conservée ou laissée ? | Distribution et CI | R1, R3 | [ci-dessous](#quand-une-entrée-est-elle-réparée-conservée-ou-laissée-) |
| Déploiement | flowchart (déploiement, adaptation UML) | Qui écrit l'entrée d'un client en ligne de commande ? | Distribution et CI, Serveur MCP | R4 | [ci-dessous](#qui-écrit-lentrée-dun-client-en-ligne-de-commande-) |

Non applicables : composants (la vue de déploiement montre les scripts) ; classes et paquets (aucun type ni module du produit) ;
états (ceux de la page des clients ne changent pas) ; persistance (le format du registre ne change pas) ; cas d'utilisation
(même acteur, même geste) ; contexte (aucun système nouveau).

### Comment une entrée périmée est-elle remplacée sans être perdue ?

Type : séquence (UML) · Existant vérifié · Exigences R1 et R2.

```mermaid
sequenceDiagram
    autonumber
    participant S as configure-mcp-clients-setup.ps1
    participant G as configure-mcp-clients.ps1
    participant C as Client en ligne de commande
    participant R as mcp-client-integrations.json
    S->>G: configurer les clients choisis
    G->>C: mcp get morpheus
    C-->>G: entrée périmée, égale au registre
    G->>C: mcp remove morpheus
    alt retrait refusé, entrée encore là
        G-->>S: avertissement, entrée inchangée
    else entrée retirée
        G->>C: mcp add, valeurs demandées
        G->>C: mcp get morpheus
        alt valeurs demandées en place
            G->>R: nouvelle commande, nouvelles racines
        else autre réponse
            G->>C: mcp add, valeurs du registre
            G->>C: mcp get morpheus
            alt entrée précédente en place
                G-->>S: avertissement, entrée rétablie
            else plus d'entrée
                G->>R: oublier le client
                G-->>S: avertissement, commande à lancer
            end
        end
    end
    S->>R: comparer aux valeurs demandées
```

Deux cas ne sont pas dessinés : une entrée différente laissée par l'ajout est retirée avant le rétablissement ; un client qui ne
répond plus, ou d'une façon inconnue, garde son entrée et sa ligne au registre.

### Quand une entrée est-elle réparée, conservée ou laissée ?

Type : activité (organigramme, adaptation UML) · Existant vérifié · Exigences R1 et R3.

```mermaid
flowchart TD
    d(["Client choisi, mcp get a répondu"]) --> v{"Valeurs demandées en place ?"}
    v -->|"oui"| ok["Ne rien lancer, tenir le registre"]
    v -->|"non"| g{"Entrée gérée au registre ?"}
    g -->|"non"| laisse["Laisser et signaler"]
    g -->|"oui"| f{"Forme connue et égale au registre ?"}
    f -->|"non"| garde["Conserver, donner la commande"]
    f -->|"valeurs masquées, registre à jour"| cache["Laisser, dire non relisible"]
    f -->|"oui"| o{"Client relevé ?"}
    o -->|"non"| garde
    o -->|"oui"| a{"Valeurs transmissibles au client ?"}
    a -->|"non"| garde
    a -->|"oui"| rep["Retirer, ajouter, relire"]
```

Le doute conserve. Un client qui ne répond pas dans le délai est laissé tel quel.

### Qui écrit l'entrée d'un client en ligne de commande ?

Type : déploiement (organigramme, adaptation UML) · Existant vérifié · Exigence R4.

```mermaid
flowchart LR
    subgraph poste["Poste Windows de l'utilisateur"]
        iss["MORPHEUS.iss"]
        setup["configure-mcp-clients-setup.ps1"]
        gest["configure-mcp-clients.ps1"]
        reg["mcp-client-integrations.json"]
        res["morpheus-mcp-result.ini"]
        cli["copilot, claude, codex"]
        conf["Configuration du client"]
    end
    iss -->|"lance"| setup
    setup -->|"lance"| gest
    gest -->|"mcp get, mcp add, mcp remove"| cli
    cli -->|"écrit"| conf
    gest -->|"décrit l'entrée"| reg
    setup -->|"compare commande et racines"| reg
    setup -->|"verdict par client"| res
    iss -->|"lit pour la page de fin"| res
```

MORPHEUS n'écrit jamais le fichier du client. Codex ne reçoit pas `mcp remove` à l'installation.

## Écarts et questions ouvertes

- **Preuve manquante** : le rendu de la page de fin n'est pas prouvé ; un test lit son texte dans le `.iss`.
- **Preuve manquante** : le comportement de Codex, connu par son seul code public. Le relever sur un poste qui le porte, puis l'ajouter à
  `Test-ObservedClient`.
- **Piste, décision du mainteneur** : le code public montre que `codex mcp get --json` rend les valeurs non masquées. MORPHEUS ne
  l'emploie pas tant que Codex n'est pas relevé ; l'entrée pourrait alors être relue, réparée et retirée comme les autres.
- `[EXISTANT VÉRIFIÉ]` Un client qui change la forme de sa réponse n'est plus réparé, ni désinstallé, tant que la lecture n'est pas mise
  à jour : son entrée est conservée et signalée.
- `[EXISTANT VÉRIFIÉ]` L'entrée manque pendant la réparation, quelques secondes. Un client ouvert garde son serveur et lit la
  nouvelle entrée à sa prochaine session.
- `[EXISTANT VÉRIFIÉ]` Un réglage que `mcp get` n'affiche pas serait perdu par une réparation. Aucun n'a été constaté : les champs
  `timeout` de Claude Code et de Copilot CLI sont affichés, donc reconnus comme un ajout.
- `[EXISTANT VÉRIFIÉ]` À la détection, un client qui met plus de 5 s à répondre est classé disponible ; à l'installation, il a 20 s,
  puis il est laissé tel quel.

## Traçabilité

Gestionnaire : `scripts/verify-m28-mcp-client-integration.ps1`, par numéro de scénario, avec les faux clients de
`scripts/lib/New-FakeMcpCli.ps1`. Fumée : `scripts/verify-windows-setup-mcp-smoke.ps1`, exécutée par `validate-m28.ps1` en CI.
Contrat : `McpClientIntegrationArchitectureTest`. Changement : `2026-12-30-repair-command-line-mcp-clients-through-the-installer`.

| Exigence | Scénario | Conception ou diagramme | Changement ou tâche | Preuve |
|---|---|---|---|---|
| R1 | Programme déplacé | séquence | 1.3, 2.2, 3.3 | gestionnaire 18 ; Claude Code et Copilot CLI réels, configuration d'essai, le 2026-12-29 : manuel ; contrat `#theManagerRepairsOnlyAnEntryItReadsWholeAndReadsItAgain` |
| R1 | Racines changées | séquence | 2.2 | gestionnaire 18, chemins avec espace, accent, `%`, `&` et apostrophe |
| R1 | Client non relevé | activité | 1.3 | gestionnaire 17 et 15 (`RepairSupported`) |
| R1 | Entrée à jour | activité | 2.2 | gestionnaire 18, commandes reçues par le client |
| R2 | Ajout refusé | séquence | 2.3 | gestionnaire 20 (`add-refused-once`, `add-altered`, délais dépassés) |
| R2 | Rétablissement refusé | séquence | 2.3 | gestionnaire 20 (`add-always-refused`), commande donnée comprise |
| R2 | Retrait refusé | séquence | 2.3 | gestionnaire 20 (`remove-refused`) ; interruption : 21 |
| R2 | Entrée illisible après l'ajout | séquence | 2.3 | gestionnaire 20 (`strange-after`, `unreadable-after`) ; premier ajout : 20 (`first-*`, `unobserved-*`) |
| R3 | Option ajoutée | activité | 2.1 | gestionnaire 19 (`option`, `variable`, `timeout`) ; clients réels, `--tools core`, le 2026-12-29 : manuel |
| R3 | Racine au nom proche | activité | 2.1 | gestionnaire 19 (`near-root`, `near-program`) |
| R3 | Sortie inconnue | activité | 2.1 | gestionnaire 19 (`unknown-output`, `other-scope`, `two-scopes`) et 20 (`read-timeout`, `read-refused`) |
| R3 | Valeurs masquées par le client | activité | 2.1 | gestionnaire 20 (`hidden-accepted`, `hidden-field`) ; nom ajouté ou programme changé : 20 (`hidden-variable`, `hidden-program`) ; valeurs montrées : 20 (`values-shown`) ; client réel : non relevé |
| R4 | Client resté périmé | déploiement | 3.1, 3.2 | gestionnaire 23, client muet compris ; fumée `[cli-outdated]` ; contrat `#theInstallerNamesTheClientsThatDoNotCarryTheRequestedValues` ; affichage : manuel |
| R4 | Entrée retirée par l'utilisateur | déploiement | 3.1 | gestionnaire 23, registre à jour et registre périmé |
| R4 | Entrée acceptée, non relisible | déploiement | 3.1, 3.2 | gestionnaire 23 et 20 (`hidden-accepted`, `-Strict`) ; fumée `[cli-client]` ; contrat `#theInstallerNamesTheClientsThatDoNotCarryTheRequestedValues` ; affichage : manuel |

## Sources

- [ADR-0096](../../architecture/adr/GEN-0096-conservative-native-mcp-client-integration.md) (commandes officielles, registre de
  propriété, entrée modifiée conservée) et
  [ADR-0185](../../architecture/adr/GEN-0185-livrer-une-distribution-native-autonome-a-launcher-unique.md) (distribution native).
- [Racines retenues par l'installeur](installer-chosen-roots.md) ; [`MCP.md`](../MCP.md), sections 8 à 12 ;
  [`MCP_CLIENTS.md`](../../user/MCP_CLIENTS.md) (vue de l'utilisateur).
