---
paths:
  - "**/*.ps1"
  - "**/*.sh"
  - "**/*.cmd"
  - ".claude/hooks/**"
  - ".claude/settings.json"
---

# Règles — Outillage de session (RTK, PowerShell, sorties longues)

Ces règles portent sur la manière d'exécuter les commandes du dépôt, pas sur ce que le code
doit contenir. Elles existent parce que deux défauts réels ont coûté cher : un garde-fou muet
pendant toute une révision, et des validateurs dont le verdict se noie sous des milliers de
lignes Maven.

## RTK — proxy de sortie

`rtk` filtre la sortie des commandes avant qu'elle n'atteigne le contexte. Il est **configuré
hors du dépôt**, dans le profil Claude Code du mainteneur, qui réécrit les commandes Bash à la
volée. Le dépôt n'ajoute ni hook ni filtre versionné : le filtre projet ci-dessous est **local**.

### Ce qui est déjà couvert sans rien faire

`./mvnw` (le wrapper est bien résolu, ce n'est pas le `mvn` du PATH), `git`, `gh`, `grep`,
`cat`, `ls`, `find`. Aucune action à prendre : écrire la commande normalement.

### Le filtre projet local — `.rtk/filters.toml` (non versionné)

Le répertoire `.rtk/` est dans `.gitignore` depuis le 10/10/2026 (décision du mainteneur) : le filtre vit sur la machine
du mainteneur et n'est plus publié ; un contributeur qui n'en a pas lit la sortie non filtrée, ce qui est sans danger.
Son historique reste dans Git.

Un filtre `morpheus-validators` garde les verdicts, les écarts et les échecs des validateurs
`scripts/validate-*` et `scripts/verify-*`, et coupe la sortie Maven qu'ils produisent en
interne. C'est une **allowlist** : un motif d'échec absent de la liste est un échec invisible,
donc le filtre porte ses propres tests inline, au même titre qu'un gate porte les siens.

```bash
rtk verify --filter morpheus-validators   # rejoue les tests inline du filtre
rtk trust -y                              # accorde la confiance, machine par machine
```

**Un filtre modifié n'est plus de confiance, donc plus chargé du tout.** Après toute édition de
`.rtk/filters.toml` : rejouer `rtk verify`, puis `rtk trust -y`.

### Ce qui n'est pas couvert

La réécriture ne s'applique qu'aux formes que `rtk` sait reconnaître (`rtk rewrite "<commande>"` le dit) : `./mvnw …` devient
`rtk mvn …` ; `powershell … -File scripts/validate-*.ps1` et `bash scripts/validate-*.sh` ne changent pas. Pour ces deux-là, ne
pas chercher à filtrer la sortie : les validateurs écrivent déjà leur relevé dans
`validation-output/<cible>/validation-summary.txt`. Un run refusé n'en laisse aucun et retire celui du run précédent, sauf
`validate-m19.ps1`, `validate-m19.sh` et `validate-m20.ps1` : leur verdict est la ligne `Result:`, à rapprocher de l'horodatage
et du SHA du run lancé. Seuls `m19` et `m20` écrivent leur échec dans `failure-summary.txt`. **Lire le relevé plutôt que la
sortie.**

### Ne pas contourner

`rtk proxy <cmd>` exécute sans filtrer. C'est un outil de diagnostic quand une sortie semble
tronquée à tort — pas un mode par défaut. Si un filtre coupe une information utile, c'est le
filtre qu'il faut corriger et re-tester.

## PowerShell — ASCII obligatoire dans les scripts

`.claude/settings.json` lance les hooks avec `powershell`, c'est-à-dire **Windows PowerShell
5.1**, qui décode un fichier sans BOM dans la page de codes ANSI et non en UTF-8. Un tiret cadratin
UTF-8 y devient une paire d'octets dont l'un correspond à un guillemet typographique, que
PowerShell traite comme un **délimiteur de chaîne** : le script entier cesse de parser.

Un hook muet ne se signale pas : le fail-open protège d'une exception, ni d'une erreur d'analyse, ni d'un lanceur
introuvable, ni d'un champ lu au mauvais endroit. Claude Code enveloppe les arguments de l'outil dans `tool_input` : un
hook qui lit `command` ou `file_path` à la racine reçoit toujours `null` et laisse tout passer.

- Tout `.ps1` du dépôt reste **ASCII pur** — c'est déjà la convention de `scripts/`.
- `post-edit.ps1` signale un `.ps1` qui acquiert un octet non-ASCII sans BOM.
- `.claude/settings.json` nomme `powershell.exe` par son chemin sous `SYSTEMROOT` : Git Bash, qui lance les hooks, ne le
  trouve pas toujours dans son `PATH`. Hors Windows, la commande ne fait rien.
- Après avoir édité un hook, le tester sur la **forme réelle** de l'entrée, en cherchant un **refus** ; un `exit 0` sur une
  commande anodine ne prouve rien. `ClaudeHooksContractTest` le fait sous Windows ; à la main :

```bash
echo '{"tool_input":{"command":"git push --force origin main"}}' | "$SYSTEMROOT/System32/WindowsPowerShell/v1.0/powershell.exe" -NoProfile -File .claude/hooks/pre-bash.ps1; echo $?   # 2
```

## Codes de sortie des hooks

| Code | Effet |
|---|---|
| `0` | autorise ; `stdout` est consultatif et n'atteint que la transcription |
| `2` | **bloque** ; `stderr` est renvoyé au modèle, qui peut choisir une autre commande |
| autre | erreur non bloquante — la commande passe quand même |

Un blocage écrit en `exit 1` ne bloque rien. Un avertissement destiné au modèle qui sort sur
`stdout` en `PreToolUse` ou `PostToolUse` ne lui parvient pas : utiliser le `additionalContext` JSON.

## Lancer les validateurs

Toujours passer la version courante, lue dans `ProductMetadata` : chaque validateur a une
valeur par défaut datée de son milestone et échoue sur la version du lanceur sans cet argument.
Le hook `pre-bash` avertit quand l'argument manque. **Exception : `m19`**, dont les budgets ne dépendent pas de la version —
`validate-m19.ps1` n'a pas de paramètre `-Version` et le refuse (`NamedParameterNotFound`) ; il se lance sans argument.

`.claude/settings.json` autorise, pour `d2`, `m19` et `m21` à `m27`, ces deux écritures et aucune autre. Sans réglage local, selon
la documentation de Claude Code, elles s'exécutent sans confirmation :

```bash
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/validate-m21.ps1 -Version <version>
bash scripts/validate-m21.sh <version>
```

- Ces règles visent l'outil `Bash`, pas l'outil `PowerShell`. Git Bash ne trouve pas toujours `powershell` dans son `PATH` : la
  commande échoue alors sans rien lancer.
- Une écriture voisine (`bash ./scripts/…`, `.\scripts\…`), `m20`, `m28`, `r2`, `r3` et le répartiteur `scripts/validate.cmd`
  demandent une confirmation : c'est voulu, ne pas reformuler la commande pour l'éviter.
- Un validateur ajouté aux règles y a une ligne par script, son nom en entier et le joker juste après
  (`AgentConfigurationTrustTest`).
