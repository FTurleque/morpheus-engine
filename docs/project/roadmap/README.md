# Plans d’exécution MORPHEUS

Ce répertoire conserve les plans des jalons, consolidations et releases MORPHEUS.

## Autorité

L'état courant du projet (dernière version publiée, priorité active, suivis ouverts) est dans [`../governance/ROADMAP.md`](../governance/ROADMAP.md). Les pages de ce répertoire sont des relevés datés : elles disent ce qui était prévu et réalisé à leur date. Aucun jalon n'est en cours ; le dernier livré est M28.

La preuve de sortie de chaque plan est dans [`../validation/`](../validation/README.md).

## Plans

### Consolidations

- [`D0_EXECUTION.md`](D0_EXECUTION.md) — réconciliation documentaire après M14
- [`D1_EXECUTION.md`](D1_EXECUTION.md) — consolidation après M20 et roadmap 1.x
- [`D2_EXECUTION.md`](D2_EXECUTION.md) — durcissement du dépôt après R3

### Cycle initial, jusqu’à 1.0

- [`M2_EXECUTION.md`](M2_EXECUTION.md) — ingestion et modèle normalisé
- [`M3_EXECUTION.md`](M3_EXECUTION.md) — état temporel, cycle de vie, snapshots et versions
- [`M4_EXECUTION.md`](M4_EXECUTION.md) — traçabilité typée et traversable
- [`M5_EXECUTION.md`](M5_EXECUTION.md) — requêtes déterministes et contexte compact
- [`M6_EXECUTION.md`](M6_EXECUTION.md) — qualité, couverture et diagnostics
- [`M7_EXECUTION.md`](M7_EXECUTION.md) — synchronisation incrémentale et fraîcheur
- [`M7_INTEGRATION.md`](M7_INTEGRATION.md) — reçu d’intégration de M7
- [`M8_EXECUTION.md`](M8_EXECUTION.md) — analyse des changements
- [`M8_INTEGRATION.md`](M8_INTEGRATION.md) — reçu d’intégration de M8
- [`M9_EXECUTION.md`](M9_EXECUTION.md) — CLI et distribution locale
- [`M10_EXECUTION.md`](M10_EXECUTION.md) — serveur MCP STDIO natif
- [`M11_EXECUTION.md`](M11_EXECUTION.md) — API HTTP locale
- [`M12_EXECUTION.md`](M12_EXECUTION.md) — intégration optionnelle de MINOS
- [`M13_EXECUTION.md`](M13_EXECUTION.md) — intégration optionnelle de NEXUS
- [`M14_EXECUTION.md`](M14_EXECUTION.md) — contrat d’orchestration JARVIS, en lecture seule
- [`POST_M14_EXECUTION.md`](POST_M14_EXECUTION.md) — roadmap de D0 et de M15 à M20
- [`M15_EXECUTION.md`](M15_EXECUTION.md) — critères d’acceptation, vérification et preuves
- [`M16_EXECUTION.md`](M16_EXECUTION.md) — sémantique des contraintes
- [`M17_EXECUTION.md`](M17_EXECUTION.md) — cycle de vie contrôlé et écritures
- [`M18_EXECUTION.md`](M18_EXECUTION.md) — providers réels et composition
- [`M19_EXECUTION.md`](M19_EXECUTION.md) — durcissement, charge et exploitation
- [`M19_PERFORMANCE_BUDGETS.md`](M19_PERFORMANCE_BUDGETS.md) — budgets de performance et de capacité de M19
- [`M20_EXECUTION.md`](M20_EXECUTION.md) — release, installation et MORPHEUS 1.0
- [`DEPLOYMENT.md`](DEPLOYMENT.md) — roadmap de distribution et de déploiement

### Évolutions 1.x

- [`POST_M20_EVOLUTION.md`](POST_M20_EVOLUTION.md) — roadmap de M21 à la suite
- [`M21_EXECUTION.md`](M21_EXECUTION.md) — intégrité de production et convergence des surfaces
- [`M22_EXECUTION.md`](M22_EXECUTION.md) — Provider SDK et plugins
- [`M23_EXECUTION.md`](M23_EXECUTION.md) — portfolios
- [`M24_EXECUTION.md`](M24_EXECUTION.md) — Query DSL, vues enregistrées et exports
- [`M25_EXECUTION.md`](M25_EXECUTION.md) — Policy Packs
- [`M26_EXECUTION.md`](M26_EXECUTION.md) — serveur distant
- [`M27_EXECUTION.md`](M27_EXECUTION.md) — analyse assistée
- [`M28_EXECUTION.md`](M28_EXECUTION.md) — intégration des clients MCP

### Releases

R1 (MORPHEUS 1.0.0) n’a pas de plan séparé : voir M20.

- [`R2_EXECUTION.md`](R2_EXECUTION.md) — MORPHEUS 1.1.0
- [`R3_EXECUTION.md`](R3_EXECUTION.md) — MORPHEUS 1.2.0

À partir de 1.2.1, une release n’a plus de plan ici : elle suit la [procédure de qualification](../validation/RELEASE_QUALIFICATION.md) et laisse un relevé `VALIDATION_RELEASE_<version>.md`.

## Qualification D2 (historique)

Ces commandes sont celles de la preuve d'origine. La branche `develop` qu'elles citent n'existe plus : elles ne se rejouent pas telles quelles.

Windows :

```powershell
.\scripts\validate.cmd d2 -Version 1.2.1 -BaseRef origin/develop
```

Linux/WSL :

```bash
MORPHEUS_D2_BASE_REF=origin/develop bash ./scripts/validate-d2.sh 1.2.1
```

Les deux sorties doivent qualifier le même SHA. D2 interdit tout delta `.github/workflows/**` et n’utilise aucun résultat CI.
