# Gouvernance IA — Morpheus Engine

Ce document cartographie **tout le paramétrage IA du dépôt** : où vit chaque artefact, ce
qui le charge, et où vit la vérité. Il ne duplique aucune règle métier — pour le contenu
réel, suivre les renvois.

## Principe fondamental

**Chaque texte existe une fois.** Deux pages sont à la racine : `AGENTS.md` porte ce que tout agent doit savoir, et
`CLAUDE.md`, qui l'importe, ce qui n'a de sens que pour Claude Code. Les règles détaillées (exemples réels, invariants
complets) sont dans `.claude/rules/*.md` et nulle part ailleurs. Une règle se modifie à un seul endroit.

**Aucun chiffre périssable n'est recopié tel quel** dans un artefact IA — seuils de
coverage, nombre de tests, nombre d'ADR, version produit. Chaque artefact renvoie vers sa
source vivante (`config/m21-quality-ratchets.properties`, `pom.xml`, `docs/architecture/adr/` compté
par `glob`, les tests sous `morpheus-architecture-tests/`). Voir `.claude/rules/meta.md`.

## Pourquoi deux fichiers d'entrée

`AGENTS.md` est la convention que lisent Codex, Copilot, Cursor et d'autres agents. Claude Code lit `CLAUDE.md`, et ne
lit `AGENTS.md` de lui-même que dans un dépôt sans `CLAUDE.md`. Les deux fichiers servent donc deux lecteurs :

- `AGENTS.md` porte le texte commun : identité, principe directeur, architecture, interdits permanents, commandes, et la
  table qui dit quelle page de `.claude/rules/` lire avant de toucher à un domaine ;
- `CLAUDE.md` l'importe (`@AGENTS.md`) et n'ajoute que Claude Code : règles à la demande, skills, hooks.

Un import, pas un lien symbolique : Windows n'en crée pas sans privilège, et Git l'y extrait en fichier texte.

`AiConfigurationLoadingTest` refuse une page d'entrée de plus (un second `AGENTS.md` ou `CLAUDE.md`, un
`copilot-instructions.md`), un `CLAUDE.md` qui n'importe pas `AGENTS.md`, et une ligne écrite dans les deux.

## Ce qui est chargé, et quand

Une session ne charge au démarrage que ces deux pages, chacune sous la longueur que recommande Claude Code et que le test
borne. Chaque page de `.claude/rules/` porte un en-tête `paths` et se charge quand un fichier de son domaine est lu ou
édité. Trois erreurs annulent ce tri sans rien signaler, et le test les refuse : une page sans en-tête, une page importée
par `@`, un motif qui ne désigne aucun fichier suivi par Git. Il refuse aussi une page que la table d'`AGENTS.md` ne nomme
pas : un agent qui ne connaît pas `paths` ne la trouverait jamais.

## Le dépôt n'a plus de configuration Copilot — ne pas la reconstruire

Jusqu'au 15/09/2026, `.github/` portait une configuration Copilot complète
(`copilot-instructions.md`, `instructions/*.instructions.md`, `prompts/*.prompt.md`,
`skills/morpheus-engine/SKILL.md`, `hooks/rtk-rewrite.json`) présentée comme le pendant de
`.claude/`. Elle a été **retirée**, pour une raison mesurée et non de préférence :

- les six `instructions/*.instructions.md` doublaient `.claude/rules/*.md`, et **aucun test ne
  vérifiait que les deux copies disaient la même chose** — chaque changement de règle se
  payait deux fois, à la main, sans filet ;
- la dérive s'était déjà produite dans les deux sens : les prompts Copilot avaient été
  purgés de leurs chiffres codés en dur alors que les commandes `.claude/commands/` citaient
  encore un ratchet de couverture périmé ; à l'inverse `copilot-instructions.md` portait des
  consignes absentes de `.claude/rules/`, dont deux contredisaient les règles Claude.

Avant la suppression, les consignes normatives propres à la surface Copilot ont été
reportées dans `.claude/` (secrets, justification des fichiers de gouvernance en PR, style
de test, formulations sans chiffre des commandes). Celles qui contredisaient `.claude/rules/`
n'ont pas été reportées : un commentaire de code qui cite un ticket. Ce qui justifie un ADR,
et la consolidation d'une décision en un seul ADR actif, sont dans `.claude/rules/adr.md`.

**Ne pas réintroduire** de miroir `.github/instructions/`, `.github/prompts/`, ni de
`copilot-instructions.md`. Un second outil IA lit `AGENTS.md`, qui le renvoie à `.claude/rules/`. `AGENTS.md` n'est pas le
retour de ce miroir : son texte n'a pas d'autre exemplaire, et un test refuse d'en créer un.

L'intégration MCP de MORPHEUS avec Copilot (M28 : `integration/configure-mcp-clients.ps1`,
installeur, `docs/user/MCP_CLIENTS.md`) est une **fonctionnalité produit**, sans rapport avec
ce paramétrage : elle reste entière.

## Matrice des artefacts

| Type | Emplacement | Chargé par | Versionné | Rôle |
|---|---|---|---|---|
| Consignes communes | `AGENTS.md` | Codex et les agents qui suivent cette convention, directement ; Claude Code, par l'import de `CLAUDE.md` | ✅ | Source unique de ce que tout agent sait avant d'agir |
| Entrée de Claude Code | `CLAUDE.md` | Claude Code, à chaque session | ✅ | Importe `AGENTS.md`, ajoute ce qui est propre à Claude Code |
| Règles | `.claude/rules/*.md` | Claude Code, quand un fichier de leur en-tête `paths` est lu ou édité ; un autre agent, par la table d'`AGENTS.md` | ✅ | Source détaillée unique, une page par domaine |
| Skills | `.claude/skills/<nom>/SKILL.md` | Claude Code, à la demande quand la description correspond à la tâche | ✅ | Procédures (« comment faire »), là où une règle dit « ce qui est interdit » |
| Agents | `.claude/agents/*.md` | Invocables comme sub-agents (`architect`, `bug-investigator`, `contract-guardian`, `security-reviewer`) | ✅ | Revue spécialisée avec procédure et format de réponse stricts |
| Mémoire d'agent | `.claude/agent-memory/<agent>/` (`MEMORY.md` et une fiche par constat) | l'agent `archgate:developer` du plugin Archgate, qui lit son index à chaque invocation | ✅ | Pièges et procédures que l'agent a constatés sur ce dépôt ; une fiche ne porte ni règle ni chiffre périssable : une contrainte qui doit tenir pour tous va dans `.claude/rules/` ou un test |
| Commandes | `.claude/commands/*.md` | Invocables (`/governance`, `/security-audit`, `/test-gate`, `/validate`, `/milestone`, `/health`, `/bug-fix`) | ✅ | Workflows pas-à-pas |
| Hooks | `.claude/hooks/pre-bash.ps1`, `.claude/hooks/post-edit.ps1` | `PreToolUse`/`PostToolUse`, déclarés dans `.claude/settings.json` | ✅ | Garde-fous fail-open (avertir/bloquer sans jamais bloquer tous les outils par bug interne) |
| Permissions | `.claude/settings.json` | Claude Code | ✅ | Allow/deny partagés : Maven et des scripts nommés un par un autorisés ; force-push sur la branche principale et `rm -rf` de la racine ou du profil refusés |
| Permissions locales | `.claude/settings.local.json` | Claude Code, machine du mainteneur | ❌ | Allow additionnel (commandes `rtk`) ; toute permission utile à tous va dans `settings.json` |
| Superviseur de code | `.claude/supervisor.config.json` | plugin `code-supervisor`, installé dans le profil Claude Code de l'utilisateur, en fin de tour (`Stop`, `SubagentStop`) | ✅ | Surcharges de projet : dossier des rapports (`log_subdir`, sous `docs/project/rapport-supervisor/`, non versionné), relevés datés non relus (`quiet_paths`), fichiers de conventions du relecteur, et faux positifs acceptés, chacun avec la raison qui prouve le code correct (`accepted_findings`) |
| Filtres RTK | `.rtk/filters.toml` | `rtk`, une fois la confiance accordée localement (`rtk trust`) | ❌ (ignoré par Git) | Filtre local de sortie des validateurs, avec ses propres tests inline ; non publié |

## Ce que les tests vérifient

`AiConfigurationLoadingTest` tient le chargement décrit ci-dessus. `ClaudeHooksContractTest` tient les hooks : le lanceur que
nomme `.claude/settings.json`, la lecture de l'entrée là où Claude Code la place (`tool_input`), l'ASCII des scripts, et sous
Windows leur verdict réel sur des commandes à bloquer et des commandes à laisser passer.

`AgentConfigurationTrustTest` tient les règles `allow` partagées : un joker seulement en dernier mot, juste après le nom d'un
script présent dans le dépôt. Il ne prouve pas ce que Claude Code en fait, et ces règles laissent ouvert ceci :

- `Bash(./mvnw *)` approuve tout but Maven, y compris un plugin qui exécute un programme ;
- un script autorisé exécute ce que contient l'arbre de travail, qu'un agent peut modifier ;
- les réglages propres à un poste s'ajoutent à ceux du dépôt et peuvent les élargir ;
- sur un poste où `rtk` réécrit les commandes, `./mvnw …` devient `rtk mvn …`, que ces règles ne nomment pas.

La frontière reste la confirmation humaine et le bac à sable de l'outil. Détail :
`docs/developer/specifications/agent-configuration-trust.md`.

`GovernanceSurfaceCoherenceTest` scanne `AGENTS.md`, `CLAUDE.md`, ce document,
`.claude/commands/`, `.claude/agents/`, `.claude/rules/` et `.claude/skills/` à la recherche
de chiffres périssables (version de schéma SQLite, totaux d'ADR ou de modules) et de numéros d'ADR absents du registre
en vigueur. La liste de ces
surfaces **refuse** une surface absente au lieu de scanner moins : une surface se retire en
la retirant de la liste déclarée, dans le même changement. Les skills vivent un niveau plus
bas que les autres répertoires (`<nom>/SKILL.md`), donc la collecte descend d'un cran — une
skill posée hors de ce schéma ne serait pas scannée, ce qu'un test refuse explicitement.
`D2RepositoryHardeningArchitectureTest` vérifie que la commande CVE documentée par
`.claude/commands/security-audit.md`, `.claude/agents/security-reviewer.md` et
`.claude/rules/build.md` est bien celle qui lance le scan. `SecurityAuditCommandAnchorsTest` compare les tables de la
première aux sources qu'elles nomment.

## RTK

La **réécriture** des commandes shell par `rtk` reste configurée **hors du dépôt**, dans le
profil Claude Code de l'utilisateur ; `.claude/settings.local.json` porte les autorisations
correspondantes sur la machine du mainteneur. Le dépôt ne porte toujours aucun hook RTK et
n'en dépend pas : sans `rtk` installé, chaque commande s'exécute telle quelle.

Le mainteneur garde en revanche un **filtre projet local**, `.rtk/filters.toml`, ignoré par Git
depuis le 10/10/2026 et donc non publié ; la connaissance qu'il encode est celle du dépôt : quelles lignes d'un
validateur MORPHEUS sont un verdict et lesquelles sont du bruit Maven. Un filtre qui coupe une
ligne d'échec est pire que pas de filtre, donc il porte ses propres tests inline
(`rtk verify --filter morpheus-validators`), au même titre qu'un gate porte les siens. La
confiance (`rtk trust`) est accordée **par machine** et n'est pas versionnée ; un filtre
modifié la perd, donc n'est plus chargé du tout tant qu'elle n'est pas réaccordée.

`.claude/rules/tooling.md` dit ce qui est couvert, ce qui ne l'est pas, et pourquoi le relevé
écrit par un validateur dans `validation-output/` reste la lecture la moins chère.

Les règles `deny` de `.claude/settings.json` existent en double, avec et sans le préfixe
`rtk` : une commande réécrite ne doit pas échapper à une interdiction écrite pour sa forme
d'origine.

## Procédure de changement

Toute modification d'un artefact de gouvernance IA (`AGENTS.md`, `CLAUDE.md`, `.claude/rules/`, `.claude/skills/`,
`.claude/agents/`, `.claude/commands/`, `.claude/hooks/`, `.claude/settings.json`,
ce document) doit :

1. Éviter tout chiffre périssable — renvoyer vers la source vivante
2. Être mentionnée dans la description de la PR (ce sont des fichiers de gouvernance, pas
   de simples fichiers de config)
3. Écrire un texte commun dans `AGENTS.md`, un détail dans la page de son domaine, et donner à une nouvelle page son
   en-tête `paths` et sa ligne dans la table d'`AGENTS.md`
4. Si elle touche un `.ps1` : rester ASCII et être **exécutée une fois** avant de conclure —
   une erreur d'analyse rend un hook muet sans rien casser de visible (`.claude/rules/tooling.md`)
5. Si elle touche le filtre local `.rtk/filters.toml` (non versionné) : rejouer ses tests inline,
   puis réaccorder la confiance locale
