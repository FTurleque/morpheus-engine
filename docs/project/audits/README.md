# Audits MORPHEUS

Les documents de ce répertoire sont des **relevés datés** : chacun dit ce qui a été constaté, sur quel SHA ou à
quelle date, et n'est jamais réécrit après coup. Aucun n'est réputé courant — pour l'état actuel du dépôt,
consulter [`../governance/ROADMAP.md`](../governance/ROADMAP.md) et
[`../governance/DOCUMENTATION_STATUS.md`](../governance/DOCUMENTATION_STATUS.md).

## Index

- [`2026-12-27/`](2026-12-27/README.md) — audit sept axes de `b808fef3`, 27 décembre 2026, documentation comprise :
  41 constats dont 40 à traiter (`findings.md`, `findings.json`), architecture observée, plan d'action, découpage en six
  sprints et tableau de bord autonome (`tableau-de-bord.html`) ;
- [`2026-11-17/`](2026-11-17/README.md) — nouvel audit six axes de `a04f32bd`, 17 novembre 2026 : 62 constats
  (`findings.md`, `findings.json`), architecture observée, plan d'action et découpage en dix sprints ; revérifié le
  19 décembre 2026 sur `be16d585` ([`reverification-2026-12-19.md`](2026-11-17/reverification-2026-12-19.md)) et le
  22 décembre 2026 sur `a8b7530b` ([`reverification-2026-12-22.md`](2026-11-17/reverification-2026-12-22.md)), puis le
  23 décembre 2026 sur `b2f32d14` ([`reverification-2026-12-23.md`](2026-11-17/reverification-2026-12-23.md)), et le
  24 décembre 2026 sur `3d805c9f`, campagne soldée ([`reverification-2026-12-24.md`](2026-11-17/reverification-2026-12-24.md)) ;
- [`AUDIT_SPECIFICATIONS_OPENSPEC_2026-11-03.md`](AUDIT_SPECIFICATIONS_OPENSPEC_2026-11-03.md) — inventaire des
  specs et changements OpenSpec à la mise en place du schéma `detailed-uml`, `836fffa5`, 3 novembre 2026 : mesures,
  incohérences, plan de lots, revue sémantique des lots « frontière HTTP » et « surfaces publiques » ;
- [`AUDIT_ADR_2026-10-24.md`](AUDIT_ADR_2026-10-24.md) — revue et tri des 117 ADR avant leur passage au format
  Archgate, `develop` @ `df101e46`, 24 octobre 2026 : recommandation par ADR, consolidations, écarts à trancher ;
- [`2026-10-09/`](2026-10-09/README.md) — audit six axes de `20cf2e0`, 9 octobre 2026 : synthèse, constats
  (`findings.md`, `findings.json`), plan d'action et découpage en sprints ;
- [`AUDIT_OUTILLE_2026-10-08.md`](AUDIT_OUTILLE_2026-10-08.md) — audit outillé (SpotBugs, PIT, ArchUnit,
  Dependency-Check, Gitleaks) et revue ciblée de `develop` @ `3ec3ea46`, 8 octobre 2026 ;
- [`AUDIT_DEVELOP_2026-09-10.md`](AUDIT_DEVELOP_2026-09-10.md) — audit de la branche `develop`, 10 septembre 2026,
  révision 5 du 11 septembre (`d95549e2`) ;
- [`AUDIT_COHERENCE_C0.md`](AUDIT_COHERENCE_C0.md) — audit de cohérence du cadrage C0, 22 juillet 2026.
