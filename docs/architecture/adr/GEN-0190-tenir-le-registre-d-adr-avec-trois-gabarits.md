---
id: GEN-0190
title: "Tenir le registre d'ADR au format Archgate, avec trois gabarits et l'archive dans l'historique du projet"
domain: general
rules: true
files: ["docs/architecture/adr/**", "docs/project/history/adr/**", ".archgate/**"]
---

# Tenir le registre d'ADR au format Archgate, avec trois gabarits et l'archive dans l'historique du projet

## Context

Un ADR a trois publics : une personne qui cherche pourquoi un choix a été fait, l'index arc42 (section 9) et les agents,
à qui `archgate review-context` remet les seules sections `Decision` et `Do's and Don'ts`, coupées chacune à
2 000 caractères. Le registre donne aux trois un texte court, au plan prévisible, sans second fichier à synchroniser.

Archgate impose un en-tête YAML en ligne 1 (`id`, `title`, `domain`, `rules`, `files` facultatif) et nomme un ADR
`{ID}-{slug}.md`. Il lit les fichiers du dossier configuré, pas ses sous-dossiers. Les numéros sont cités par le code,
les tests, les règles de `.claude/` et la documentation : les changer casserait ces citations.

### Critères de décision

1. Un lecteur ou un agent trouve dans le registre la règle en vigueur, et elle seule. Ce critère prime.
2. La longueur d'un ADR suit l'enjeu de la décision.
3. Les numéros et le sens des décisions acceptées restent stables.

### Alternatives

- **Un gabarit unique** — une décision locale y prend la longueur d'une migration risquée, ou une décision risquée y
  perd sa réversibilité. Analyse du 2026-12-22.
- **Statut et date en liste sous le titre** — hors des sections remises aux agents, qui ne voient pas si la règle est
  proposée ou acceptée. Format d'ADR-0132, écarté le 2026-12-22.
- **Archive dans un sous-dossier du registre** — mêle des textes sans autorité aux décisions en vigueur, alors que
  `docs/project/` garde déjà les relevés datés. Emplacement d'ADR-0132, écarté par le mainteneur le 2026-12-22.
- **`ADR-NNNN` pour tous, ou numérotation par domaine (`ARCH-001`)** — le premier sort de la convention d'Archgate, la
  seconde renumérote tout le registre. Étudiées à l'époque d'ADR-0132.

## Decision

**Statut : acceptée (2026-12-22).** Responsable : mainteneur du dépôt.

Un plan commun, trois gabarits, et seulement des décisions proposées ou acceptées : les agents lisent le statut avec la
règle, et aucun texte sans autorité.

1. **Registre** : `docs/architecture/adr/`, unique, désigné par `.archgate/config.json` (`paths.adrs`), qui déclare le
   domaine `security` (`SEC`). `.archgate/adrs/` ne contient que `.gitkeep`.
2. **Identité** : fichier `{PRÉFIXE}-{NNNN}-{slug}.md`, `id` égal à `{PRÉFIXE}-{NNNN}`, préfixe du domaine (`ARCH`,
   `BE`, `DATA`, `GEN`, `SEC`). Le numéro suit le plus haut attribué, archive comprise ; il n'est ni changé ni
   réutilisé. Le titre `#` et la ligne d'index reprennent le `title`. Le texte cite `ADR-NNNN`.
3. **Plan** : `Context`, `Decision`, `Do's and Don'ts`, `Consequences`, `Compliance and Enforcement`, `References`, dans
   cet ordre, en français et au présent. `Decision` s'ouvre par `**Statut : <proposée | acceptée> (<AAAA-MM-JJ>).**`.
4. **Niveau** : le gabarit le plus court qui suffit — Light (impact circonscrit), Standard (plusieurs modules ou options
   sérieuses), Extended (migration difficile à inverser, risque majeur).
5. **Stabilité** : le sens d'un ADR accepté ne change pas. Une décision modifiée, même en partie, donne un ADR consolidé
   qui remplace l'ancien. Seule une personne accepte un ADR.
6. **Honnêteté** : une alternative absente des sources de l'époque porte la date de son analyse.
7. **Archive** : un ADR remplacé, rejeté ou reclassé (dont une décision exécutée une fois pour toutes) part dans
   `docs/project/history/adr/` avec un bandeau ; il n'est jamais supprimé.
8. **Règle Archgate** : identifiant en kebab-case anglais, à côté de son ADR, pour une contrainte qu'aucun test ne
   tient, et vue en échec.

Périmètre : `docs/architecture/adr/`, `docs/project/history/adr/`, `.archgate/`. Hors périmètre : le texte des archives.

## Do's and Don'ts

### Do

- Passer le filtre de `.claude/rules/adr.md` avant d'écrire.
- Copier le gabarit du niveau choisi et garder l'en-tête YAML en ligne 1.
- Ajouter la ligne d'index et la ligne d'arc42 §9 dans le même changement.
- Remplacer par un ADR consolidé une décision modifiée, et archiver l'ancienne avec son bandeau.
- Nommer le test ou la règle qui tient chaque contrainte vérifiable.

### Don't

- Ne pas renuméroter un ADR ni réutiliser un numéro.
- Ne pas ajouter de section d'amendement, ni laisser un ADR archivé dans le registre.
- Ne pas inventer une alternative, un critère ou une mesure.
- Ne pas utiliser `archgate adr create`, ni écrire dans `.archgate/adrs/`.
- Ne pas déclarer `rules: true` sans règle compagnon vue en échec.

## Consequences

### Positive

- Le registre ne contient que des décisions qui font autorité ou attendent un arbitrage.
- Un agent reçoit le statut avec la règle ; un lecteur trouve chaque information à la même place.

### Negative

- Les titres de section sont en anglais dans des documents en français.
- `README.md` n'a pas d'en-tête : Archgate le signale comme non lu, ce qui interdit le mode `--strict`.

### Risks

- Une version d'Archgate change le schéma des en-têtes : relire `archgate adr list` à chaque montée de version.
- Une clarification déforme une décision : la relire contre la version précédente ; dans le doute, écrire un ADR de
  remplacement.

### Réversibilité

Le registre n'est que de la documentation : un retour se fait par Git, au prix d'une remise en forme des ADR et d'une
correction des liens.

## Compliance and Enforcement

### Automated Enforcement

- `AdrIndexCoherenceTest` (`morpheus-architecture-tests`) : index et registre en bijection, numéro unique archive
  comprise, statuts concordants et pris dans le vocabulaire de l'index, archive réduite aux ADR remplacés, rejetés ou
  reclassés, remplaçant existant.
- `AdrBriefingBudgetTest` : `Decision` et `Do's and Don'ts` non vides, 2 000 caractères au plus chacune.
- `OpenSpecDecisionRecordCitationTest` : un document OpenSpec vivant ne cite un ADR archivé que marqué « (archivé) ».
- `AdrSourceCitationTest` : un fichier ou un test qu'un ADR du registre cite entre accents graves existe dans le dépôt,
  hors chemins de `docs/project/` et mentions nommées avec leur raison.
- Règle Archgate `GEN-0190-tenir-le-registre-d-adr-avec-trois-gabarits.rules.ts`, lancée par `archgate check` :
  `adr-id-matches-file-name`, `adr-heading-matches-title`, `adr-index-row-names-the-title`,
  `adr-has-template-sections`, `adr-status-opens-decision`, `adr-has-no-amendment-section`,
  `archgate-adrs-holds-only-gitkeep`. Bornée par `files`, elle s'exécute sur un arbre propre par
  `archgate check --base HEAD`.

### Manual Enforcement

- La revue vérifie le filtre, le niveau du gabarit, l'origine des alternatives, la rédaction au présent et le sens
  inchangé d'un ADR clarifié.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 9, décisions](../arc42/09-decisions.md).
- Étude ou PR : gabarits [Light](gabarit/adr-light.md), [Standard](gabarit/template.md) et
  [Extended](gabarit/adr-extended.md), [index du registre](README.md), [fiche Archgate](../../developer/ARCHGATE.md) ;
  conventions des dépôts NEXUS (GEN-0095) et MINOS (GEN-0088).
- Remplace : [ADR-0132](../../project/history/adr/GEN-0132-tenir-le-registre-d-adr-au-format-archgate.md) · Remplacé par : —
