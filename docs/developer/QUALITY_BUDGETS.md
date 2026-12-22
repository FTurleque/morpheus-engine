# Budgets de qualité : couverture et performance

Cette page explique comment MORPHEUS borne sa couverture de tests et ses performances, et pourquoi. Elle ne recopie
aucune valeur : les seuils se lisent dans les fichiers qui les portent.

| Budget | Source des valeurs |
|---|---|
| Ratchets de couverture par échelle, maxima du crédit emprunté | [`config/m21-quality-ratchets.properties`](../../config/m21-quality-ratchets.properties) |
| Seuils de couverture de chaque module | [`config/m21-per-module-coverage-floors.properties`](../../config/m21-per-module-coverage-floors.properties) |
| Mesures qui qualifient plafonds et seuils | [`config/coverage-qualification/`](../../config/coverage-qualification/) |
| Budgets de performance, fixture et protocole | [`M19_PERFORMANCE_BUDGETS.md`](../project/roadmap/M19_PERFORMANCE_BUDGETS.md) |

Un numéro de règle se cite avec sa partie : « couverture, décision 5 », « performance, décision 9 ».

## Couverture

### Trois grandeurs, trois gates

| Grandeur | Gate | Ce qui est lu | Ce qui crédite une ligne |
|---|---|---|---|
| Par module | `CoverageQualityGateTest` (`morpheus-architecture-tests`, paquet `m21`) | le `*/target/site/jacoco/jacoco.xml` de chaque module | les tests du module qui porte la ligne, et eux seuls |
| Agrégée, mesure canonique | `AggregateCoverageGateTest` (`morpheus-coverage-report`) | `target/site/jacoco-aggregate/jacoco.xml` | toute exécution du réacteur, tests d'architecture compris |
| Crédit emprunté | `BorrowedCoverageGateTest` (`morpheus-coverage-report`) | les deux rapports, module par module | la différence : ce que l'agrégé couvre et que le module ne couvre pas |

Un service de `morpheus-application` exercé seulement par les tests de `morpheus-api` est non couvert sur la première
échelle et couvert sur la seconde. Les deux lectures sont justes : l'une dit ce que chaque module couvre par lui-même,
l'autre ce que le produit couvre.

### Décisions

1. **Une échelle, ses clés, un plafond, une preuve qui se nomme.** Les clés `perModule*` et `aggregate*` sont séparées
   dans `config/m21-quality-ratchets.properties`. Chaque gate porte le plafond de son échelle, applique
   `max(plancher D2, ratchet)` et écrit sa preuve avec `coverageScope=` en première ligne.
2. **Un seuil par module, sur l'échelle par module seulement.** `config/m21-per-module-coverage-floors.properties`
   déclare les deux seuils, lignes et branches, de chaque module de la population. Ils sont comparés au rapport propre
   du module.
3. **Une population commune, dérivée** du POM racine, outillage de vérification compris. Un module absent, étranger ou
   au rapport périmé est refusé en se nommant.
4. **Un plafond ou un seuil se qualifie sur la plus basse mesure exact-head Windows et Linux**, gardée dans
   `config/coverage-qualification/`, les deux échelles à une seule tête. Un ratchet reste sous son plafond d'au moins
   trois fois la plus large de deux dispersions : celle des runs gardés et la référence de l'échelle.
5. **Le seuil d'un module tient dans une bande sous sa mesure.** Sa dispersion retenue est la plus large de deux
   valeurs : l'écart de ses runs gardés, et la référence de l'échelle multipliée par la part du module dans la
   population, arrondie à l'unité supérieure. Le seuil laisse sous la plus basse mesure du module au moins trois et au
   plus neuf dispersions retenues, lignes et branches séparément. Le plancher D2 est admis quand aucun seuil plus haut ne
   tient dans la bande ; un module absent de la preuve reste au plancher.
6. **Le crédit emprunté est une troisième grandeur, pas une échelle.** Il ne fait que décroître : liste exacte des
   classes entièrement empruntées, et maximum qualifié sur la plus **haute** mesure.
7. **Aucune grandeur n'en gouverne une autre.** Un gate ne lit ni la clé, ni le rapport, ni la preuve, ni le fichier de
   seuils d'une autre grandeur.

### Pourquoi ces choix

**Séparer les échelles.** Une clé commune ferait gouverner une grandeur par un seuil qualifié sur l'autre, et une preuve
commune ne dirait pas laquelle elle porte. Un ratio par module ne se compare donc jamais à un seuil agrégé.

**Dériver la population.** Si elle venait des dépendances de `morpheus-coverage-report/pom.xml`, un module retiré de ce
POM sortirait de la mesure en silence, et le plafond bornerait une population sur laquelle il n'a pas été mesuré.

**Garder la preuve.** Un plafond est saisi d'après des artefacts de CI qui expirent. Sans mesure conservée dans le
dépôt, un plafond saisi trop haut passerait tous les gates et personne ne pourrait le prouver.

**Un seuil par module.** Le ratchet par module juge une somme : les lignes couvertes des autres modules compensent celui
qui cesse de se tester. Trois formes ont été écartées :

- le total seul, qui laisse ce trou ;
- des seuils dérivés de la preuve, sans clé : une requalification faite après la régression d'un module les baisserait
  sans que personne ne le décide ;
- un seuil en nombre de lignes, qui échouerait quand du code couvert est retiré et ne se compare pas aux ratchets.

Les seuils ont leur propre fichier, car une simple recherche de texte les confondrait avec la clé totale dans un fichier
que lisent les validateurs.

**Une marge à la taille du module.** La dispersion de référence (`REFERENCE_LINE_SPREAD`, `REFERENCE_BRANCH_SPREAD` de
`CoverageQualificationVerifier`) mesure la variation de toute la population. Imposée entière à un petit module, elle
dépasserait sa taille : la bande serait vide, et le seuil resterait à un plancher où il ne mord pas. La part du module,
lue dans le même résumé conservé que sa mesure, règle ce cas. Ont été écartés un plancher de marge sous une taille
choisie sans source, une marge en pourcentage du module, qui resserrerait sans raison les gros modules, et le retrait des
petits modules de la population.

**Une borne basse à neuf dispersions.** Un seuil posé très loin sous sa mesure passe les gates et se lit comme un seuil
juste, alors que le module peut perdre l'essentiel de sa couverture avant qu'il ne morde. À six dispersions, la bande
n'aurait qu'une marge de large et chaque hausse de couverture en ferait sortir le seuil. À neuf, elle en a deux.

**Mesurer le crédit emprunté à part.** Exprimé comme une différence de deux ratios, il ne nommerait aucun module et se
lirait comme la comparaison que la séparation interdit. Il est concentré sur `morpheus-application`, dont les suites
comportementales vivent dans `morpheus-architecture-tests`.

### En pratique

- Lancer un `./mvnw clean verify` complet avant de conclure sur une échelle ou sur le crédit emprunté : chaque gate
  refuse un réacteur à moitié construit.
- Nommer l'échelle de tout seuil cité : `aggregate*`, `perModule*` ou le seuil d'un module.
- **Module ajouté** : déclarer ses deux seuils au plancher D2 dans le même changement. **Module retiré** : retirer ses
  clés. Aucun seuil par défaut ne s'applique à un module sans clé.
- **Module en défaut** : écrire un test dans ce module. Un test écrit ailleurs augmente le crédit emprunté.
- **Refus de la bande d'un module** : nommer la référence de l'échelle et la part du module, dont la marge est tirée.
- **Tests de `morpheus-application`** : écrire à la main les doubles des ports. `morpheus-store-memory` et
  `morpheus-provider-synthetic` dépendent de ce module ; les ajouter à ses tests ferait un cycle du réacteur.
- **Requalification** : remplacer la preuve des deux échelles dans le même changement, à partir de runs Windows et Linux,
  et relever chaque seuil de module qu'elle fait sortir de sa bande par le bas. Ne pas saisir une dispersion à la main,
  ni rapporter à la part d'un module la marge d'un ratchet ou d'un plafond d'échelle.
- Ne jamais baisser un ratchet ou un seuil pour faire passer un build, ni relever le maximum du crédit emprunté.

### Limites connues

- Au plus haut millième admis, la marge d'un ratchet ou d'un seuil est nulle : la hausse suivante attend une
  requalification.
- La référence proportionnelle suppose qu'un module ne varie pas plus que sa part de la population. L'écart observé ne
  peut la contredire que si la preuve conservée porte des runs des deux plateformes.
- Pour un petit module, la marge est de quelques unités : un test retiré, ou qui ne tourne que sur une plateforme, fait
  échouer le build sous le nom du module.
- Dans sa bande, un seuil peut baisser de six dispersions sans qu'un gate le dise. La baisse se voit dans le diff d'un
  fichier de gouvernance et se justifie dans la pull request.

### Contrôles

| Contrôle | Ce qu'il tient |
|---|---|
| `CoverageScaleSeparationTest` | décision 7, et refus par les validateurs d'une preuve d'une autre portée ou absente |
| `CoverageQualityGateTest` | échelle par module, population, plancher D2, plafond, rapport périmé (`stale`), seuil de chaque module |
| `AggregateCoverageGateTest` | échelle agrégée, population nommée dans la preuve, module absent ou étranger, rapport périmé |
| `BorrowedCoverageGateTest` | crédit par module, liste exacte, maximum entre la mesure qualifiée et trois fois la dispersion de référence au-dessus |
| `CoverageQualificationEvidenceTest` | plafonds égaux au plus bas ratio conservé, marge des ratchets, bande des modules (`MAXIMUM_HEADROOM_SPREADS`), compteurs des modules égaux aux totaux |
| `scripts/lib/Require-AggregateCoverageEvidence.ps1`, `scripts/lib/require-aggregate-coverage-evidence.sh` | portée de la preuve lue par les validateurs |

Détail par capacité : [crédit emprunté](specifications/coverage-attribution-gap.md),
[preuve de qualification](specifications/coverage-qualification-evidence.md),
[seuil par module](specifications/per-module-coverage-floor.md),
[fraîcheur des rapports](specifications/gate-verdict-currency.md).

## Performance

Une bonne couverture ne dit rien de la capacité. Un seuil fixé après une optimisation mesure la correction, pas le
besoin, et ne distingue pas une régression d'une variation de machine. Les budgets sont donc écrits d'abord, sur une
fixture que l'on sait reconstruire.

```text
budget defined before optimization
same seed -> same logical fixture
same baseline + same query -> same ordering
Windows proof != Linux proof
performance failure != permission to move threshold
```

### Décisions

1. Volumes et seuils sont versionnés avant toute optimisation, dans
   [`M19_PERFORMANCE_BUDGETS.md`](../project/roadmap/M19_PERFORMANCE_BUDGETS.md).
2. Les fixtures de volume sont générées de façon déterministe, depuis un seed et un manifeste stable.
3. Les gates mesurent le profil `M19-LARGE-GATE-1`, sur Windows et sur Linux quand une preuve de plateforme existe.
4. Les latences se mesurent après warmup, sur cinq itérations, au p95 nearest-rank.
5. Les budgets de temps, de mémoire et de taille SQLite ne bloquent que sur l'environnement de référence minimal
   documenté. En dessous, le validateur refuse au lieu de rendre un verdict.
6. Les résultats de chaque phase s'observent localement, sans télémétrie externe obligatoire.
7. Relever un seuil après un échec est un changement de contrat : il exige une justification explicite et une nouvelle
   décision.
8. **Exécution.** Les classes `M19*PerformanceGate` restent hors des motifs Surefire et de `clean verify`. La lane
   `M19 performance budgets` de `.github/workflows/nightly.yml` les lance chaque nuit, Linux et Windows, par
   `scripts/validate-m19.sh` et `scripts/validate-m19.ps1`, et échoue sur un budget manqué. C'est un signal de
   régression, ni la preuve de qualification de M19, ni un remplacement des validateurs locaux. Tout gate déclaré est
   atteignable par un validateur qu'un workflow lance.
9. **Budget ajouté après le gel.** Il entre dans la section 4 bis du document des budgets, aux conditions suivantes :
   - il est daté et déclaré avant toute modification du code qu'il juge ;
   - sa valeur vient de l'usage de l'opération, pas d'une exécution ;
   - sa première mesure porte sur le code non corrigé. Un échec en est la reproduction ; un succès est consigné, et la
     correction se justifie alors par sa preuve de comptage ;
   - aucune ligne existante ne change : seuil, fixture, protocole, tas. S'il faut d'autres lignes, il a sa propre base ;
   - la correction qu'il juge porte aussi une preuve déterministe dans la suite ordinaire.

### Pourquoi ces choix

- La lane nocturne prouve tard par construction. La preuve immédiate, dans la suite ordinaire, est un compte
  d'opérations qui ne croît pas avec les données.
- Un déclencheur `schedule` exécute le workflow tel qu'il existe sur la branche par défaut. Ailleurs, la lane se lance
  par `workflow_dispatch`.
- Une assertion trop proche du bruit d'ordonnancement rend un gate instable ; un budget garde ses distances.
- Le résultat d'une machine sous l'environnement de référence n'est pas une preuve de conformité.

### Contrôles

- Budgets, dans `morpheus-architecture-tests/src/test/java/com/morpheus/architecture/m19/` : `M19PerformanceGate`,
  `M19QueryPerformanceGate`, `M19CompositionPerformanceGate`, `M19TraceabilityPerformanceGate`,
  `M19FullPublishPerformanceGate`, `M19PortfolioPerformanceGate`.
- `M19LargeFixtureContractTest` : fixture déterministe.
- `GateReachabilityArchitectureTest` : refuse une classe de test hors sélection Surefire qu'aucun validateur lancé par un
  workflow ne nomme.
- Revue : un budget ajouté précède sa correction dans l'historique, et aucune ligne existante du document ne bouge.

Lancer les budgets en local : `scripts\validate.cmd m19` sous Windows, `bash ./scripts/validate-m19.sh` sous Linux.
Détail par capacité : [couverture des budgets](specifications/performance-budget-coverage.md),
[atteignabilité des gates](specifications/gate-reachability.md).

## Voir aussi

- [Build et tests](BUILD_AND_TEST.md) et [intégrité de production](PRODUCTION_INTEGRITY.md).
- [ADR-0089](../architecture/adr/GEN-0089-production-integrity-surface-convergence.md) : gates durables de production.
- Preuves : [VALIDATION_M21](../project/validation/VALIDATION_M21.md),
  [VALIDATION_M19](../project/validation/VALIDATION_M19.md).
