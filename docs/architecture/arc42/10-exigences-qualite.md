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
      facts != inference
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
      adapter failure != fact loss
      concurrence bornée
      backups / restore explicites
      résultats dégradés explicites
```

---

## 10.2 Scénarios prioritaires

### Q-AC-01 — Exactitude des faits publiés

| Champ | Valeur |
|-------|--------|
| Stimulus | Une requête lit un snapshot publié |
| Environnement | Même projet, même snapshot, mêmes paramètres |
| Réponse attendue | Résultat déterministe construit uniquement à partir des faits et preuves applicables |
| Mesure | Écart avec la fixture / projection attendue |
| Seuil | 0 divergence sémantique |
| Vérification | Tests domaine/application/store et contrats de surfaces |

### Q-AC-02 — Isolation CURRENT / PROPOSED

| Champ | Valeur |
|-------|--------|
| Stimulus | Un candidat PROPOSED est construit pendant qu'un snapshot CURRENT est servi |
| Réponse attendue | Aucun fait PROPOSED ne fuit dans la lecture CURRENT |
| Mesure | Nombre de fuites observées |
| Seuil | 0 |
| Vérification | Tests temporal/snapshot et stores |

### Q-SE-01 — Confinement filesystem

| Champ | Valeur |
|-------|--------|
| Stimulus | Une entrée tente de résoudre un fichier hors des racines autorisées |
| Réponse attendue | Refus avant lecture du contenu |
| Mesure | Accès hors racine |
| Seuil | 0 |
| Vérification | `AllowedWorkspaceRootsTest`, `SafeWorkspaceFileResolverTest`, `ScanWorkspaceBoundaryTest` et régressions providers |

### Q-SE-02 — Entrées externes bornées

| Champ | Valeur |
|-------|--------|
| Stimulus | Un provider ou payload externe dépasse un budget défini |
| Réponse attendue | Rejet explicite et borné, sans épuisement non contrôlé des ressources |
| Mesure | Acceptation au-delà de la limite |
| Seuil | 0 |
| Vérification | `ProviderIngestionBudgetTest`, tests JSON et providers |

### Q-SE-03 — Écriture de réponse remote bornée en temps

| Champ | Valeur |
|-------|--------|
| Stimulus | Un client TLS authentifié cesse de lire une réponse remote (lecture lente, arrêt après en-têtes, disparition brutale) |
| Réponse attendue | Deadline stall (15 s réarmée par bloc écrit) ou totale (120 s), écriture interrompue, connexion libérée |
| Mesure | Thread/slot de réponse retenu au-delà des budgets |
| Seuil | 0 |
| Vérification | `TimedBoundedResponseWriterTest`, `MorpheusRemoteAdversarialClientTest` |

### Q-SE-04 — Budgets de query HTTP bornés avant décodage

| Champ | Valeur |
|-------|--------|
| Stimulus | Une query string ou l'un de ses paramètres dépasse `HttpQueryBudget` |
| Réponse attendue | Rejet déterministe `400 BAD_REQUEST`, jamais `500` |
| Mesure | Dépassement accepté ou provoquant une erreur non contrôlée |
| Seuil | 0 |
| Vérification | `MorpheusHttpQueryTest`, `LocalHttpQueryArchitectureTest` |

### Q-MA-01 — Isolation des couches

| Champ | Valeur |
|-------|--------|
| Stimulus | Une modification introduit une dépendance interdite |
| Environnement | Build / tests d'architecture |
| Réponse attendue | La qualification échoue |
| Mesure | Violations d'architecture |
| Seuil | 0 |
| Vérification | `morpheus-architecture-tests` / ArchUnit |

### Q-MA-02 — Qualification exact-head

| Champ | Valeur |
|-------|--------|
| Stimulus | Une pull request déclenche `MORPHEUS CI` |
| Environnement | Ubuntu + Windows |
| Réponse attendue | Le même head de PR est qualifié par le gate public d'intégrité |
| Mesure | Jobs en échec / head différent |
| Seuil | 0 |
| Vérification | `.github/workflows/ci.yml` et metadata du run |

Le workflow actuel appelle le gate **M21** avec la version **1.2.2**. Ce nom est
intentionnel et ne doit pas être remplacé automatiquement par le dernier numéro
de milestone fonctionnel.

### Q-PO-01 — Distribution sans JDK utilisateur

| Champ | Valeur |
|-------|--------|
| Stimulus | Lancement d'une distribution publiée sur une machine sans JDK utilisateur |
| Réponse attendue | MORPHEUS démarre avec son runtime embarqué |
| Mesure | Smoke test de l'artefact |
| Seuil | PASS pour les plateformes publiées |
| Vérification | Preuves R3 / scripts de distribution |

### Q-EX-01 — Provider externe sans contamination du cœur

| Champ | Valeur |
|-------|--------|
| Stimulus | Un provider compatible est développé avec le Provider SDK |
| Réponse attendue | Il s'intègre derrière les contrats SDK sans introduire de types spécifiques dans domain/application |
| Mesure | Violations de frontière |
| Seuil | 0 |
| Vérification | Provider testkit + tests d'architecture |

### Q-RE-01 — Intégration optionnelle indisponible

| Champ | Valeur |
|-------|--------|
| Stimulus | MINOS ou NEXUS est indisponible |
| Réponse attendue | Les faits locaux restent accessibles ; l'absence d'enrichissement est explicite |
| Mesure | Perte de disponibilité des faits locaux |
| Seuil | 0 |
| Vérification | Tests des intégrations et services consommateurs |

---

## 10.3 Performance

Les budgets de performance introduits au milestone M19 sont des preuves
exécutables et doivent rester reliés à leurs fixtures/tests. Cette documentation
n'invente pas de seuil de latence ou de démarrage non présent dans une preuve.

Règle :

```text
measured budget > undocumented expectation
fixture + threshold + test > prose estimate
```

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
[ADR-0085](../adr/GEN-0085-predeclared-performance-budgets-and-deterministic-large-fixtures.md).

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
