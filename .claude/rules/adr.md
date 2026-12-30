---
paths:
  - "docs/architecture/adr/**"
  - "docs/architecture/arc42/09-decisions.md"
  - "docs/project/history/adr/**"
  - "openspec/changes/**"
---

# Règles — Quand écrire un ADR (et quand ne pas en écrire)

Le registre `docs/architecture/adr/` ne garde que des **décisions d'architecture durables, en vigueur et coûteuses à
inverser**, dont les raisons se perdraient sans lui. Tout le reste a un autre emplacement, plus adapté à son lecteur.
Le gabarit, la numérotation et l'index sont décrits dans `rules/documentation.md` ; cette page dit **quand** un ADR
est justifié et **sous quelle forme** il vit.

## Le filtre : trois questions, trois « oui »

Avant de créer un ADR, répondre aux trois. Un seul « non » suffit : ce n'est pas un ADR.

1. **Décision** : fixe-t-il un choix entre plusieurs options réelles ? Un constat, une mesure, un plan ou un état
   d'avancement n'est pas une décision.
2. **Portée et durée** : contraint-il durablement plusieurs modules, une surface publique (CLI, MCP, HTTP), un format
   persisté (schéma SQLite, JSON canonique), un modèle de confiance ou de sécurité, la toolchain ou la livraison ?
3. **Coût du retour arrière** : l'inverser casserait-il des données, des contrats, des garanties de sécurité ou une
   part importante du code ?

## Ce n'est pas un ADR

| Contenu | Où l'écrire |
|---|---|
| état d'un jalon, preuve de qualification, SHA, mesure datée | `docs/project/validation/`, `docs/project/audits/` |
| plan, backlog, ordre de travail | `docs/project/roadmap/`, changement OpenSpec (`openspec/changes/`) |
| exigence et scénarios d'un comportement | spécifications OpenSpec (`openspec/specs/`) |
| étude, comparaison, option sans décision | `docs/project/research/` |
| description d'un mécanisme, mode d'emploi | `docs/developer/` ou `docs/user/` |
| convention locale, nommage, style | `.claude/rules/`, ou un test d'architecture |
| correctif, fonctionnalité, classe | le commit et la PR |

## Avant d'écrire : modifier plutôt que créer

- **Un ADR existant couvre déjà le sujet** : le citer, ou clarifier son texte si son sens ne change pas. Jamais d'ADR
  jumeau.
- **La décision change en entier** : le nouvel ADR passe `Acceptée`, l'ancien passe `Remplacée` (champ
  « Remplacée par » du gabarit), puis part en archive.
- **La décision change en partie** : pas de section « amendement » qui cohabite avec l'original. Écrire un ADR
  consolidé qui réunit toute la décision en vigueur et remplace les précédents. À tout moment, une décision se lit
  dans **un seul** ADR actif.
- **Un ADR qui porte déjà des sections d'amendement** se consolide dans le premier changement qui modifie de nouveau
  sa décision : on n'y ajoute pas un amendement de plus.

## Cycle de vie

- `Proposée` est un état transitoire. Une proposition qu'aucun travail en cours ne porte est archivée `Rejetée`.
- Une décision exécutée une fois pour toutes (migration, renommage, déplacement) et qui n'impose plus de règle au
  code est archivée. Si elle impose encore une règle, l'ADR ne garde que cette règle.
- Un ADR qui ne passe pas le filtre est archivé `Reclassée` : son contenu utile vit dans une page de `docs/developer/`,
  que son statut nomme.
- Un ADR retiré n'est **jamais supprimé** : il va dans `docs/project/history/adr/`, hors du registre, avec un bandeau qui
  dit ce qui le remplace ou où vit son contenu, et sa ligne dans l'index de ce dossier. Son numéro reste unique, n'est
  jamais réutilisé ni renuméroté. Archgate ne lit pas l'archive.
- Déplacer un ADR suit la procédure de `rules/documentation.md` (`git mv`, recherche de l'ancien chemin dans tout le
  dépôt, liens recalculés) : des tests, des règles et d'autres ADR citent ces chemins.

## Forme d'un ADR actif

- Il part du gabarit **le plus court qui suffit** : [Light](../../docs/architecture/adr/gabarit/adr-light.md) pour un impact
  circonscrit, [Standard](../../docs/architecture/adr/gabarit/template.md) pour plusieurs modules ou plusieurs options
  sérieuses, [Extended](../../docs/architecture/adr/gabarit/adr-extended.md) pour une migration difficile à inverser ou un
  risque majeur (ADR-0190).
- `Decision` s'ouvre par `**Statut : acceptée (AAAA-MM-JJ).**` (ou `proposée`) et finit par le périmètre. Une alternative
  absente des sources de l'époque porte la date de son analyse ; elle n'est jamais inventée.
- Rédigé **au présent** : il dit ce qui est décidé aujourd'hui, sans récit du chantier, ni « auparavant »,
  « désormais » ou « mis à jour pour… ». L'historique est dans Git et dans les relevés datés de `docs/project/`.
- Ses sections `Decision` et `Do's and Don'ts` tiennent chacune en **2 000 caractères** au plus : ce sont elles
  qu'`archgate review-context` remet aux agents, et il coupe chacune à 2 000. Une section court de son titre `##` au
  titre `##` suivant, sous-sections `###` comprises, mesurée sans les blancs de bord. `Decision` garde toutes les
  règles ; les raisons, les options, les diagrammes et les exemples vont dans `Context`.
- Il porte des **Do's and Don'ts vérifiables**. Une contrainte qui se lit dans le code ou les fichiers a sa règle
  exécutable — un test sous `morpheus-architecture-tests/` (le mécanisme du dépôt, cf. `rules/architecture-enforcement.md`) ou une
  règle Archgate compagnon ; sinon, la section de conformité dit comment elle est tenue (test, revue, gate de CI).
- Un ADR sans contrainte vérifiable ni conséquence sur le code est **suspect** : c'est probablement une étude ou une
  documentation, à ranger selon le tableau ci-dessus.

## Contrôles

Tenus par `AdrIndexCoherenceTest` : numéro unique entre le registre et l'archive, une ligne
d'index par ADR du registre et réciproquement, statut de l'ADR et de sa ligne d'index concordants et pris dans le
vocabulaire que l'index déclare, aucun ADR `Remplacée`, `Rejetée` ou `Reclassée` dans le registre, rien d'autre dans
l'archive, un ADR remplacé qui nomme un successeur existant (`Statut : **Remplacée par ADR-NNNN**`) et un ADR reclassé qui
nomme une page existante (`Statut : **Reclassée dans docs/developer/PAGE.md**`).

Tenu par `AdrBriefingBudgetTest` : les sections `Decision` et `Do's and Don'ts` de chaque ADR du registre, non vides et
de 2 000 caractères au plus, mesurées quelles que soient les fins de ligne. `archgate check` signale le même dépassement
(`briefingWarnings`) sans échouer, mais ne voit aucun titre de section sur un arbre extrait en CRLF : sous Windows, il
n'est pas une preuve.

Tenu par `AdrSourceCitationTest` : chaque chemin (deux segments au moins, abrégé ou non) et chaque test (`…Test`, `…Gate`,
`…IT`, avec le membre qui le suit) cité en span de code par un ADR du registre existe dans le dépôt. Un chemin sous
`docs/project/` n'est pas jugé. Une mention légitime qui ne désigne aucune source a sa ligne et sa raison dans
`MENTIONS`, liste exacte ; une citation périmée se corrige dans l'ADR, sans toucher à sa décision.

Tenu par `GovernanceSurfaceCoherenceTest` : chaque ADR cité par une page de gouvernance IA (`AGENTS.md`, `CLAUDE.md`,
`.github/AI_GOVERNANCE.md`, règles, commandes, agents, skills) est au registre. Archiver un ADR met donc à jour, dans le même
changement, les pages qui le citent ; un ADR archivé ne s'y cite que par son chemin sous `docs/project/history/adr/`.

Tenus par la règle Archgate d'ADR-0190 (`archgate check`, hors CI) : fichier `{PRÉFIXE}-{NNNN}-{slug}.md` avec un
en-tête YAML en ligne 1 et un `id` égal, préfixe conforme au domaine, titre `#` égal au `title` et à la ligne d'index,
exactement les six sections du plan commun dans l'ordre, statut daté en tête de `Decision`, aucune section d'amendement, `.archgate/adrs/` réduit à `.gitkeep`.

Tenus par la revue : une `Proposée` qu'aucun travail ne porte, la rédaction au présent, le bandeau d'un ADR archivé.
