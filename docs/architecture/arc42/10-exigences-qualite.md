# §10 — Exigences de qualité

> **Sources actives** : ADR, `morpheus-architecture-tests/`, tests de modules,
> `.github/workflows/ci.yml`, preuves `docs/project/validation/` et scénarios détaillés
> [`../quality/scenarios.md`](../quality/scenarios.md).

---

## 10.1 Arbre de qualité

```mermaid
mindmap
  root((Qualité MORPHEUS))
    Exactitude
      faits vérifiables
      faits et inférences distingués
      états temporels séparés
      activation atomique
    Sécurité
      inputs bornés
      workspace confinement
      supply-chain contrôlée
      mutations contrôlées
    Maintenabilité
      ports et adapters
      ArchUnit
      ADR et preuves
      dependency hygiene
    Portabilité
      Java 21
      runtime embarqué
      Windows + Linux
      local-first
    Extensibilité
      Provider SDK
      capability negotiation
      stores derrière ports
      intégrations optionnelles
    Résilience
      une panne d'adaptateur ne perd aucun fait
      concurrence bornée
      backups / restore explicites
      résultats dégradés explicites
```

---

## 10.2 Scénarios prioritaires

Chaque scénario est décrit une seule fois, avec son stimulus, sa mesure, son seuil et sa preuve, dans
[`../quality/scenarios.md`](../quality/scenarios.md). Les identifiants sont ceux de cette page.

| Identifiant | Ce que MORPHEUS garantit |
|---|---|
| Q-AC-01 | aucune donnée PROPOSED dans une lecture CURRENT |
| Q-AC-02 | un fait et une inférence restent distingués |
| Q-AC-03 | un écart entre CLI, MCP et HTTP est toujours déclaré |
| Q-AC-04 | la même lecture du même snapshot rend le même résultat |
| Q-SE-01 | aucun fichier lu hors des racines autorisées |
| Q-SE-02 | une ingestion hors budget est refusée |
| Q-SE-03 | un JSON hostile ou trop profond est refusé |
| Q-SE-04 | un JAR de plugin non conforme à son empreinte est refusé |
| Q-SE-05 | un client distant qui cesse de lire ne retient pas le serveur |
| Q-SE-06 | un audit d'identités illisible ne bloque pas une révocation |
| Q-SE-07 | une query HTTP hors budget est refusée avant décodage |
| Q-SE-08 | le transport MCP ne démarre jamais deux pairs |
| Q-MA-01 | une dépendance interdite entre couches fait échouer le build |
| Q-MA-02 | une dépendance Maven incohérente fait échouer le build |
| Q-MA-03 | une pull request est qualifiée sur son commit exact |
| Q-PO-01 | la distribution démarre sans JDK installé |
| Q-PO-02 | les artefacts publiés sont ceux qui ont été qualifiés |
| Q-PO-03 | macOS est observé, pas supporté |
| Q-EX-01 | un provider externe reste derrière le SDK |
| Q-EX-02 | une configuration MCP étrangère n'est jamais écrasée |
| Q-RE-01 | l'absence de MINOS ou de NEXUS laisse les faits locaux accessibles |
| Q-RE-02 | un échec ou un accès concurrent ne laisse aucune publication partielle |

---

## 10.3 Performance

Les budgets de performance introduits au milestone M19 sont des preuves
exécutables et doivent rester reliés à leurs fixtures/tests. Cette documentation
n'invente pas de seuil de latence ou de démarrage non présent dans une preuve.

Un budget mesuré, porté par un test et sa fixture, prime sur toute estimation écrite.

Si un nouveau SLO produit est requis, il doit être mesurable, versionné et
qualifié avant d'être présenté comme garanti.

### Où lire la preuve qui fait autorité

Conformément à §10.5, le scénario de performance pointe vers ses gates plutôt
que vers une valeur recopiée ici. Les budgets sont **portés par les gates
eux-mêmes**, sous forme de constantes, dans
`morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m19/` :

| Gate | Couvre |
|---|---|
| `M19PerformanceGate` | scan d'inventaire, plan incrémental, empreinte mémoire |
| `M19QueryPerformanceGate` | exécution du Query DSL |
| `M19CompositionPerformanceGate` | composition multi-provider |
| `M19TraceabilityPerformanceGate` | traversée de traçabilité |
| `M19FullPublishPerformanceGate` | cycle de publication complet, état d'orchestration, rapport qualité, évaluation d'un pack de gouvernance |
| `M19PortfolioPerformanceGate` | page de références d'un portfolio |

Le contrat de fixture qu'ils partagent est `M19LargeFixtureContractTest`, outillé
par `M19LargeFixtureSupport` ; les jeux de données déterministes vivent dans
`experiments/m0/fixtures/`. La déclaration gelée des budgets et le protocole de
mesure sont [`../../project/roadmap/M19_PERFORMANCE_BUDGETS.md`](../../project/roadmap/M19_PERFORMANCE_BUDGETS.md)
(document daté M19-S1, `FROZEN BEFORE OPTIMIZATION` — c'est une preuve
historique, pas un état courant). La décision qui institue ces budgets
pré-déclarés sur fixtures larges déterministes est
[`docs/developer/QUALITY_BUDGETS.md`](../../developer/QUALITY_BUDGETS.md).

**Cette page ne reproduit aucun seuil.** Un budget se lit dans la constante du
gate qui l'applique — une valeur recopiée ici deviendrait périmée sans que rien
ne le signale, et un gate qui change resterait vrai pendant que la page mentirait.

---

## 10.4 Portabilité

Plateformes qualifiées par la baseline actuelle :

```text
Windows
Linux
```

macOS n'est pas déclaré supporté par simple analogie avec Linux. Son ajout doit
être une décision produit accompagnée de packaging et de qualification dédiés.

Depuis la passe post-audit A-09, une lane `macos-smoke` **advisory**
(`continue-on-error: true`) exécute le reactor complet sur `macos-latest` et
publie les faits système observés. Elle transforme « macOS inconnu » en « macOS
observé ». Elle vit dans `nightly.yml` et tourne sur une **cadence bornée**
quotidienne, plus par pull request : le constat qu'elle produit est une propriété
de la plateforme et de l'invariant de lien symbolique, pas du changement examiné —
il ne varie donc pas d'une pull request à l'autre.

**Observation n'est pas qualification** : cette lane ne produit aucun artefact de
distribution, et la liste des plateformes qualifiées ci-dessus est inchangée.

---

## 10.5 Traçabilité de la qualité

Chaque exigence de qualité significative doit pointer vers au moins une preuve
exécutable ou une validation de release :

```text
quality scenario
  -> ADR / invariant
  -> test / architecture test / gate
  -> validation exact-head
  -> release evidence when applicable
```

Le nombre de tests, de classes ou d'ADR est une métrique d'inventaire, pas un
objectif qualité en soi.
