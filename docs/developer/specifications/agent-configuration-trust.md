# Autorisations d'agent partagées (`agent-configuration-trust`)

Spec de référence : [`openspec/specs/agent-configuration-trust/spec.md`](../../../openspec/specs/agent-configuration-trust/spec.md)
· Relevé du 2026-12-29, changement `2026-12-30-narrow-the-shared-agent-permissions`.

## Objet et périmètre

[`.claude/settings.json`](../../../.claude/settings.json) est versionné : tout contributeur qui accorde sa confiance au dossier reçoit
ses autorisations. Une règle `allow` y approuve une commande sans question ; elle nomme donc exactement ce qu'elle approuve.

- **Acteurs** : le contributeur et son agent ; l'auteur d'un contenu que l'agent lit, non fiable.
- **Inclus** : les règles `permissions.allow` des outils shell (`Bash`, `PowerShell`).
- **Exclus** : les règles `deny` et les hooks ; `.claude/settings.local.json`, non versionné ; les plugins et leurs marketplaces.

## Exigences

| Alias | Exigence (titre exact) | En bref | Nature |
|---|---|---|---|
| R1 | Une autorisation partagée nomme exactement la commande qu'elle approuve | un joker n'est admis qu'en dernier mot, après une espace et le nom d'un script du dépôt ; un script nommé est un fichier du dépôt ; sinon le build échoue et cite la règle | `[EXIGENCE]` |

## Comportement détaillé

Un joker vaut n'importe quel texte, options comprises (documentation de Claude Code, « Permissions »). Placé avant le nom d'un script,
il approuve toute commande qui cite ce script ; après un interpréteur seul (`bash *`), il approuve tout. Juste après le nom du script,
il n'approuve que des arguments.

### Ce que les règles approuvent

`[EXISTANT VÉRIFIÉ]` : les autorisations de `.claude/settings.json`.

| Forme | Portée |
|---|---|
| `./mvnw *`, `mvnw.cmd *` | tout but Maven |
| `powershell -NoProfile -ExecutionPolicy Bypass -File scripts/<nom>.ps1 *` | `validate-d2`, `validate-m19`, `validate-m21` à `validate-m27` |
| `bash scripts/<nom>.sh *` | les mêmes |
| `powershell -NoProfile -File .claude/skills/live-numbers/numbers.ps1`, `bash .claude/skills/live-numbers/numbers.sh` | sans argument |

- **Argument de version** : `-Version <version>` sous PowerShell, `<version>` sous Bash. **`validate-m19` n'en prend pas** : ses
  budgets ne dépendent pas de la version et `validate-m19.ps1` refuse `-Version`. Il se lance sans argument, ce que sa règle approuve.
- **Avec une confirmation** : `validate-m20`, qui peut créer un certificat de test ; `validate-m28`, qui installe un vrai Setup sous
  Windows ; `validate-r2` et `validate-r3` ; le répartiteur `scripts/validate.cmd`, qui les atteint tous ; les scripts `verify-*` et `write-*`.
- **Une autre écriture demande aussi une confirmation**, même équivalente : `bash ./scripts/…` n'est pas `bash scripts/…`.

### Ce que le build refuse

`[EXISTANT VÉRIFIÉ]` : `AgentConfigurationTrustTest` juge chaque règle shell par sa forme, sans liste d'exceptions.

| Règle | Motif du refus |
|---|---|
| un `*` ailleurs qu'en dernier mot, ou collé au mot qui précède | `a wildcard is admitted only as the last word, after a space` |
| un `*` qui ne suit pas le nom d'un script : `bash *`, `git *`, `powershell -Command <script> *` | `a wildcard is admitted only after the name of a script of the repository` |
| un script absent | `<script> is not a file of the repository` |
| un chemin qui remonte, même vers un fichier du dépôt | `<script> climbs with ..` |
| un outil shell sans commande | `it approves every command` |
| une règle shell mal formée, sans parenthèse fermante par exemple | `it is malformed` |
| `permissions.allow` absent, vide ou autre chose qu'une liste de textes | `permissions.allow must be a non-empty list of rules` |

Avant un joker, un script est lancé seul, par `bash`, ou par `powershell` avec `-File` et, au choix, `-NoProfile` et
`-ExecutionPolicy Bypass`. Un fichier qui n'est pas du JSON échoue à la lecture. Une règle d'un autre outil n'est pas jugée.

### Ce que ces règles ne ferment pas

- `./mvnw *` approuve tout but Maven, y compris un plugin qui exécute un programme.
- Un script autorisé exécute ce que contient l'arbre de travail, qu'un agent peut modifier.
- Les réglages propres à un poste s'ajoutent à ceux du dépôt et peuvent les élargir.
- Sur un poste où `rtk` réécrit les commandes, `./mvnw …` et `mvnw.cmd …` deviennent `rtk mvn …`, que ces règles ne nomment pas :
  sans réglage local qui l'approuve, une confirmation est à attendre.
- Le hook `pre-bash.ps1` ne compense pas : il laisse passer en cas de défaut interne.

La frontière reste la confirmation humaine et le bac à sable de l'outil ; ces règles réduisent ce qui l'évite.

## Diagrammes

| Vue | Type réel | Question | Parties | Exigences | Emplacement |
|---|---|---|---|---|---|
| Activité | flowchart (activité, adaptation UML) | Quand une commande d'agent s'exécute-t-elle sans question, et quand le build refuse-t-il la règle qui l'approuverait ? | Configuration d'agent ; Gates et preuves | R1 | [ci-dessous](#quand-une-commande-sexécute-t-elle-sans-question-) |

Non applicables : composants (un fichier et un test) ; séquence (l'activité la remplace pour un gate) ; classes, états, persistance,
paquets (aucun code de production) ; cas d'utilisation, déploiement et contexte (aucune surface du produit).

### Quand une commande s'exécute-t-elle sans question ?

Type : flowchart (activité, adaptation UML) · Build : existant vérifié (`AgentConfigurationTrustTest`) ; poste : selon la documentation de
Claude Code, à constater après la fusion · Exigence R1.

```mermaid
flowchart TD
    subgraph poste["Poste d'un contributeur, sans réglage local"]
        commande(["Commande demandée par l'agent"]) --> interdite{"Une règle deny, ou le hook, la refuse ?"}
        interdite -->|"oui"| bloquee(["Refusée"])
        interdite -->|"non"| exacte{"Une règle allow approuve cette écriture ?"}
        exacte -->|"oui"| execution(["Exécutée sans question"])
        exacte -->|"non"| question(["Confirmation demandée"])
    end
    subgraph build["AgentConfigurationTrustTest"]
        liste{"Liste allow lisible et non vide ?"}
        liste -->|"non"| rouge(["Build rouge, motif cité"])
        liste -->|"oui"| commandeNommee{"Chaque règle shell est bien formée et nomme une commande ?"}
        commandeNommee -->|"non"| rouge
        commandeNommee -->|"oui"| joker{"Un joker ailleurs qu'en dernier mot ?"}
        joker -->|"oui"| rouge
        joker -->|"non"| script{"Un script absent, ou un chemin qui remonte ?"}
        script -->|"oui"| rouge
        script -->|"non"| suit{"Un joker qui ne suit pas le nom d'un script ?"}
        suit -->|"oui"| rouge
        suit -->|"non"| vert(["Vert"])
    end
```

Le build juge la forme des règles ; Claude Code décide de l'exécution.

## Écarts et questions ouvertes

- **Preuve manquante (R1)** : le comportement de Claude Code se constate à la main, après la fusion, dans une session sans réglage local.
- **PowerShell dans Git Bash** : une session dont le `PATH` n'a pas le dossier de Windows PowerShell ne trouve pas `powershell`. La
  règle approuve la commande, qui échoue alors sans rien lancer ; nommer le programme par son chemin demande une confirmation.
- **Pages destinées à une personne** : `scripts/README.md` et plusieurs pages de `docs/developer/` écrivent `bash ./scripts/…` ou passent
  par `scripts/validate.cmd`. Un agent emploie les formes ci-dessus.

## Traçabilité

Changement : `2026-12-30-narrow-the-shared-agent-permissions`. ACT :
[`AgentConfigurationTrustTest`](../../../morpheus-architecture-tests/src/test/java/com/morpheus/architecture/AgentConfigurationTrustTest.java).

| Exigence | Scénario | Conception ou diagramme | Preuve |
|---|---|---|---|
| R1 | Un joker placé avant le nom du script | activité ; D2 | ACT `#aWildcardBeforeTheNameOfTheScriptIsRefusedAndTheRuleIsCited` ; configuration réelle : `#everySharedShellRuleNamesExactlyTheCommandItApproves` |
| R1 | Un joker collé au nom du script | activité ; D2 | ACT `#aWildcardJoinedToTheNameOfTheScriptIsRefusedAndTheRuleIsCited` |
| R1 | Un joker qui ne suit pas un script | activité ; D2 | ACT `#aWildcardThatDoesNotFollowAScriptOfTheRepositoryIsRefusedAndTheRuleIsCited` |
| R1 | Un script retiré du dépôt | activité ; D2 | ACT `#aScriptAbsentFromTheRepositoryIsRefusedWithTheRuleAndTheScript`, `#aPathThatClimbsIsRefusedEvenWhenItReachesAFileOfTheRepository` |
| R1 | Une commande arbitraire qui cite un script autorisé | activité ; D1 | Preuve manquante : essai **manuel**, après la fusion, par le mainteneur |
| R1 | Un validateur lancé sous sa forme documentée | activité ; D1 | Preuve manquante : essai **manuel**, après la fusion, par le mainteneur |

## Sources

- Règles de dépôt : `.claude/rules/tooling.md` (« Lancer les validateurs »), `.claude/rules/security.md` (« Autorisations d'agent partagées »),
  `.github/AI_GOVERNANCE.md`.
- Pages liées : [`gate-reachability.md`](gate-reachability.md), [`repository-credential-hygiene.md`](repository-credential-hygiene.md).
