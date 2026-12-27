---
paths:
  - "config/*.properties"
  - "config/coverage-qualification/**"
  - "contracts/**"
  - ".claude/**"
  - "AGENTS.md"
  - "CLAUDE.md"
  - ".github/AI_GOVERNANCE.md"
  - "docs/**"
  - "scripts/**"
---

# Règles — Fraîcheur des chiffres et des règles

**Tout chiffre présent dans une page est une copie, jamais l'original.** Les règles décrivent ce qui est *stable* (ce qui
est interdit, ce qui est obligatoire, où chercher). Un nombre qui évolue avec le projet — seuil de couverture, nombre de
tests, d'ADR ou de gates, version, compteurs — est périssable : il se relit à sa source.

## Sources vivantes

| Valeur | Source |
|---|---|
| tests et architecture minimums, couverture (**une paire de clés par échelle** : `aggregate*`, `perModule*`) | `config/m21-quality-ratchets.properties` |
| plafond qualifié par module / agrégé | `morpheus-architecture-tests/.../m21/CoverageQualityGateTest.java` / `morpheus-coverage-report/.../AggregateCoverageGateTest.java` |
| planchers D2 | `morpheus-architecture-tests/.../d2/D2RepositoryHardeningArchitectureTest.java` |
| version produit, versions pinnées, modules | `pom.xml` racine |
| nombre d'ADR, plus haut numéro attribué | un `glob` sur `docs/architecture/adr/*-[0-9][0-9][0-9][0-9]-*.md` **et** l'archive `docs/project/history/adr/` ; chaque dossier contient aussi un `README.md`, et un doublon de numérotation a déjà existé |
| capacités et sentinelles | `contracts/public-surfaces.tsv`, à compter |

La skill `live-numbers` les lit en une commande.

## TOUJOURS

- Relire la source avant toute réponse qui cite un seuil ou un compte et pèse sur une décision (passer ou casser un gate,
  autoriser une PR, juger une régression) ; nommer l'échelle d'un seuil de couverture
- Signaler explicitement un chiffre qui diverge de sa source et corriger la page dans la même session, sans trancher en
  silence
- Répercuter un ratchet modifié **dans le même changement** partout où il est copié. Ne se fier à aucune liste écrite à la
  main : lancer `RepositoryDocumentationCoherenceTest`, `ProductionIntegrityContractTest` et
  `GovernanceSurfaceCoherenceTest`, et laisser les échecs énumérer les destinations. Destinations déjà constatées :

  ```text
  config/m21-quality-ratchets.properties        (source normative, deux paires de clés)
  CONTRIBUTING.md                               (phrase « Le ratchet agrégé est … »)
  docs/README.md
  docs/developer/BUILD_AND_TEST.md              (tableau + « verrouillée à » + règle de baisse)
  docs/developer/PRODUCTION_INTEGRITY.md
  docs/developer/README.md
  docs/project/governance/DOCUMENTATION_STATUS.md
  docs/project/governance/ROADMAP.md
  docs/architecture/arc42/11-risques-dette.md
  docs/architecture/risks/register.md           (état CI actif + DT-10)
  scripts/README.md
  distribution/README.md
  .claude/rules/coverage.md                     (table clé / valeur, comparée par GovernanceSurfaceCoherenceTest)
  RepositoryDocumentationCoherenceTest          (valeurs épinglées, hausse délibérée)
  AggregateCoverageGateTest                     (plafond qualifié agrégé)
  CoverageQualityGateTest                       (plafond qualifié par module)
  ```

- Ne toucher qu'à l'échelle de couverture réellement mesurée, sans jamais aligner les deux sur une valeur moyenne
- Laisser telles quelles les **mesures historiques** datées : seule une valeur active se met à jour
- Traiter le hook `post-edit.ps1` comme un filet : il avertit qu'un fichier de gouvernance change, il ne compare aucune
  valeur

## JAMAIS

- Jamais citer de mémoire un seuil, un nombre de tests ou un nombre d'ADR dans une réponse qui a un impact décisionnel
- Jamais supposer qu'une règle est plus récente que le code : dans le doute, le code et les scripts de validation font foi
- Jamais écrire dans une règle un relevé daté, une requalification ou le récit d'un incident : il va dans
  `docs/project/`, la règle ne garde que ce qu'il impose
