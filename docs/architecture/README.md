# Documentation d'architecture — MORPHEUS ENGINE

> Documentation structurée selon **arc42**, complétée par des vues **C4**, des
> diagrammes Mermaid et des références vers les ADR du projet.
>
> Ce dossier décrit `main`. Les versions publiées sont dans les [notes de version](../user/release-notes/), leurs preuves
> dans les [validations](../project/validation/README.md).

---

## Par où commencer

1. [§1](arc42/01-introduction-objectifs.md) dit ce que fait MORPHEUS et pour qui.
2. [§3](arc42/03-contexte-perimetre.md) montre ce qui l'entoure.
3. [§5](arc42/05-vue-blocs.md) montre les modules ; §5.8 dit quelle classe ouvrir en premier dans chacun.
4. [§8.1](arc42/08-concepts-transverses.md) présente le modèle du domaine.
5. [§6](arc42/06-vue-execution.md) suit une synchronisation et un appel MCP de bout en bout.
6. [§12](arc42/12-glossaire.md) définit les termes et les repères (M21, D2, RT-xx).

La décision derrière un choix se cherche en [§9](arc42/09-decisions.md).

---

## Structure

```text
docs/architecture/
├── README.md
├── overview.md                      (cadrage de juillet 2026, historique)
├── arc42/
│   ├── 01-introduction-objectifs.md
│   ├── 02-contraintes.md
│   ├── 03-contexte-perimetre.md
│   ├── 04-strategie-solution.md
│   ├── 05-vue-blocs.md
│   ├── 06-vue-execution.md
│   ├── 07-vue-deploiement.md
│   ├── 08-concepts-transverses.md
│   ├── 09-decisions.md
│   ├── 10-exigences-qualite.md
│   ├── 11-risques-dette.md
│   └── 12-glossaire.md
├── adr/
│   ├── README.md
│   ├── {PRÉFIXE}-{NNNN}-{slug}.md   (ADR en vigueur, lus par Archgate)
│   ├── {PRÉFIXE}-{NNNN}-{slug}.rules.ts  (règles Archgate de certains ADR)
│   └── gabarit/                     (Light, Standard, Extended)
├── quality/
│   └── scenarios.md
└── risks/
    └── register.md
```

---

## Navigation rapide

| Section | Contenu | Diagrammes |
|---------|---------|-----------|
| [§1 Introduction](arc42/01-introduction-objectifs.md) | Objectifs, parties prenantes | — |
| [§2 Contraintes](arc42/02-contraintes.md) | Contraintes métier, techniques et organisationnelles | — |
| [§3 Contexte](arc42/03-contexte-perimetre.md) | Frontière système, acteurs et systèmes externes | C4 Context |
| [§4 Stratégie](arc42/04-strategie-solution.md) | Principes et technologies structurantes | — |
| [§5 Vue blocs](arc42/05-vue-blocs.md) | Modules, couches, interfaces et points d'entrée du code | Modules, couches, flux |
| [§6 Vue exécution](arc42/06-vue-execution.md) | Scénarios runtime | Séquences |
| [§7 Vue déploiement](arc42/07-vue-deploiement.md) | Nœuds, artefacts et distribution | Déploiement |
| [§8 Concepts transverses](arc42/08-concepts-transverses.md) | Modèle du domaine, sécurité, données, observabilité | Classes |
| [§9 Décisions](arc42/09-decisions.md) | Décisions structurantes et registre ADR | — |
| [§10 Qualité](arc42/10-exigences-qualite.md) | Arbre de qualité et scénarios | Arbre |
| [§11 Risques et dette](arc42/11-risques-dette.md) | Risques et dette technique | — |
| [§12 Glossaire](arc42/12-glossaire.md) | Termes et acronymes | — |

### Registre ADR principal

Les décisions architecturales du produit sont conservées dans [`adr/`](adr/README.md) :
c'est le seul registre d'ADR du dépôt, et il porte aussi leurs [gabarits](adr/README.md). Les décisions
retirées sont dans l'[historique du projet](../project/history/adr/README.md).

---

## Sources de vérité utilisées

| Source | Chemin | Rôle |
|--------|--------|------|
| Build et versions | `pom.xml`, `morpheus-*/pom.xml` | Modules, Java et versions de dépendances |
| ADR produit | `docs/architecture/adr/` | Décisions architecturales acceptées |
| Roadmap / validations | `docs/project/governance/`, `docs/project/roadmap/`, `docs/project/validation/` | État des milestones et preuves |
| Contrats HTTP | `docs/developer/reference/openapi/` | Surface HTTP `/api/v1` |
| Contrats de surfaces | `contracts/public-surfaces.tsv` | Convergence CLI / MCP / HTTP |
| Spécifications | `openspec/specs/`, `docs/developer/specifications/` | Exigences en vigueur et leur vue consolidée par capacité |
| Migrations SQLite | `morpheus-store-sqlite/src/main/resources/db/migration/` | Schéma persistant |
| Tests d'architecture | `morpheus-architecture-tests/` | Invariants exécutables |
| Pipelines | `.github/workflows/` | Qualification publique exact-head |
| Distribution | `distribution/` | Packaging et installation |

`docs/architecture/overview.md` et certains documents historiques restent des
sources de conception antérieures. Lorsqu'ils divergent du code, des ADR ou des
preuves de validation plus récentes, ces dernières priment.
