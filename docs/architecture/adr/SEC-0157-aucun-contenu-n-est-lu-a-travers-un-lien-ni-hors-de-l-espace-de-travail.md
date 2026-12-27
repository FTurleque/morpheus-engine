---
id: SEC-0157
title: "Aucun contenu de l'espace de travail n'est lu à travers un lien symbolique ni hors de sa frontière"
domain: security
rules: false
---

# Aucun contenu de l'espace de travail n'est lu à travers un lien symbolique ni hors de sa frontière

## Context

`morpheus-application` lit l'espace de travail local par deux frontières :

- `files.SafeWorkspaceFileResolver` sert les lectures des providers et les fichiers du serveur distant. Il refuse tout
  segment symbolique (`rejectSymbolicComponents`), lit en `NOFOLLOW_LINKS`, puis revalide identité et contenu. Il ne
  garde en mémoire que la racine physique (`realRoot`).
- `sync.ScanWorkspaceBoundary` sert le scan d'inventaire (`LocalSourceInventoryScanner`). Pour que le coût d'un scan
  suive le nombre d'entrées et non leur profondeur, il mémorise les répertoires validés et la racine
  `physicalWorkspace`.

Si le scan n'interrogeait que le segment de l'entrée, un ancêtre déjà validé et remplacé par un lien passerait : le
refus viendrait après l'ouverture, la lecture et l'empreinte du fichier, et le parcours continuerait à travers le
lien. ADR-0189 dit que le scan ne suit pas les liens ; il reste à fixer **quand** le refus a lieu (constats AUD-SEC-17
et AUD-SEC-18 de l'audit du 2026-10-09).

Java NIO n'offre pas d'ouverture relative à un descripteur de répertoire (`openat`) : entre le dernier test et
l'ouverture, un remplacement reste possible. La lecture en `NOFOLLOW_LINKS` et la revalidation complète après lecture
traitent cette fenêtre en refusant l'entrée.

### Critères de décision

1. Un contenu refusé n'est pas lu, quel que soit le chemin d'entrée. Ce critère prime.
2. Le coût du scan reste proche du nombre d'entrées.

### Alternatives

Étudiées à l'époque, le 2026-11-03 :

- **Propriété faible : « rien hors frontière n'entre dans l'inventaire »** — le refus peut suivre la lecture ; sur un
  espace partagé ou monté, un fichier refusé a déjà été lu et empreinté.
- **Marche complète avant chaque lecture** — quatre requêtes par segment et par entrée. Résoudre à nouveau les
  segments au-dessus d'une entrée n'apprend rien de plus que le test de lien.

L'option retenue coûte une requête par segment au-dessus de l'entrée, en plus des quatre de son propre segment.

## Decision

**Statut : acceptée (2026-11-03).** Responsable : mainteneur du dépôt.

Toute lecture de l'espace de travail local tient la propriété forte, la seule qui empêche la lecture au lieu de la
constater : **avant qu'un contenu soit lu, chaque segment de son chemin, racine comprise, a été interrogé sur le
système de fichiers, et aucun n'est un lien symbolique ni ne se résout hors de la racine physique**.

1. Une réponse mémorisée ne remplace jamais le test de lien. Le scan peut se dispenser de **résoudre** à nouveau un
   répertoire validé pendant le même scan ; il teste encore la racine et chaque segment au-dessus de l'entrée, une
   requête chacun, avant de la lire.
2. La racine physique peut être mémorisée — à la construction pour le resolver, à chaque marche complète pour le
   scan — parce que la racine lexicale est testée avant chaque lecture et qu'un changement au-dessus d'elle place
   toute entrée résolue ensuite hors de la valeur mémorisée, ce qui la refuse.
3. Après lecture, la revalidation reste une marche complète, répondue par le système de fichiers.
4. Un refus du scan à la frontière, avant ou après lecture, porte le code `WORKSPACE_BOUNDARY_ESCAPED`, levé par
   `WorkspaceBoundaryEscapeException`, et arrête le scan. Il n'est jamais rapporté `SOURCE_UNREADABLE`.
5. Ce qu'un scan mémorise ne lui survit pas ; une surveillance des sources,
   si elle est livrée un jour (ADR-0175), interroge le système de fichiers à chaque appel.

Périmètre : `SafeWorkspaceFileResolver` et `ScanWorkspaceBoundary`. Hors périmètre : les autres accès fichier de
l'application (ADR-0150).

## Do's and Don'ts

### Do

- Lire un fichier de l'espace de travail en `NOFOLLOW_LINKS` et le revalider en entier après lecture.
- Lever `WorkspaceBoundaryEscapeException` pour tout refus de `ScanWorkspaceBoundary`.
- Prouver toute optimisation par un test qui remplace un segment déjà validé par un lien pointant dans l'espace de
  travail, et constate le refus avant lecture.

### Don't

- Ne pas répondre au test de lien d'un segment depuis un cache, même pendant un seul scan.
- Ne pas lever une `IOException` nue depuis `ScanWorkspaceBoundary` : son refus deviendrait `SOURCE_UNREADABLE`.
- Ne pas continuer un scan après un refus de frontière.
- Ne pas présenter la revalidation comme le contrôle de frontière : elle refuse l'entrée, elle n'empêche pas la
  lecture.

## Consequences

### Positive

- L'espace de travail a une seule garantie, que l'entrée soit un provider ou un scan.
- Une évasion se lit sous son nom dans le résultat du scan et dans sa vue publique.

### Negative

- Avant lecture, le coût par entrée croît d'une requête par segment au-dessus d'elle ; la résolution reste une par
  répertoire. La revalidation après lecture coûte quatre requêtes par segment.

### Risks

- La fenêtre entre le dernier test et l'ouverture subsiste faute d'`openat` : la revalidation refuse l'entrée après
  coup.
- Les deux tests qui remplacent un ancêtre pendant la lecture ne tournent que hors Windows, qui garde ouvert un
  répertoire en cours de parcours ; ceux du chemin rapide tournent sur les deux plateformes.

### Réversibilité

Aucune donnée persistée n'en dépend : revenir à la propriété faible ne touche que les deux frontières et leurs tests,
au prix de la garantie.

## Compliance and Enforcement

### Automated Enforcement

- `ScanWorkspaceBoundaryTest` (`morpheus-application`) : ancêtre validé ou racine remplacés par un lien, refusés avant
  la lecture suivante ; aucun autre fichier lu, scan arrêté sous `WORKSPACE_BOUNDARY_ESCAPED` ; une requête de test de
  lien par segment avant lecture.
- `SafeWorkspaceFileResolverTest` (`morpheus-application`) : segments symboliques refusés avant lecture, revalidation
  après.
- `WorkspaceBoundaryRefusalArchitectureTest` (`morpheus-architecture-tests`) : `ScanWorkspaceBoundary` ne construit
  aucune `IOException` nue, et le scan rapporte une évasion sous son code.

### Manual Enforcement

- La revue vérifie qu'une optimisation de l'une des deux frontières garde le test de lien de chaque segment avant
  lecture.

## References

- Changement OpenSpec : [frontière vérifiée une fois par répertoire](../../../openspec/changes/archive/2026-10-21-check-the-workspace-boundary-once-per-directory/proposal.md),
  spécification `workspace-boundary-scan-cost`.
- Vues arc42 : [§8.3, sécurité des entrées et du filesystem](../arc42/08-concepts-transverses.md).
- Étude ou PR : aucun.
- Décisions liées : [ADR-0028](BE-0028-unified-provider-read-contract.md) (lecture des providers),
  [ADR-0150](ARCH-0150-ce-que-le-coeur-applicatif-peut-toucher.md) (accès au disque),
  [ADR-0189](SEC-0189-rester-local-first-sans-llm-avec-des-diagnostics-expurges.md) (scan sans suivi des liens).
- Remplace : — · Remplacé par : —
