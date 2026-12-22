---
id: BE-0191
title: "Déclarer les capacités d'un provider à la sonde, sans en faire un critère de choix"
domain: backend
rules: false
---

# Déclarer les capacités d'un provider à la sonde, sans en faire un critère de choix

## Context

Deux providers qui reconnaissent la même famille de sources n'offrent pas forcément les mêmes garanties : l'un lit les
tâches mais pas les critères d'acceptation, l'autre est en lecture seule. Un appelant doit donc savoir ce qu'un provider
sait faire sur une source, et une lecture insuffisante doit se voir.

Savoir ce qu'un provider sait faire ne dit pas qui lit un projet. Ce choix a lieu une fois, à l'enregistrement : le
projet garde ensuite son provider (ADR-0178). Un choix rejoué à chaque opération selon les capacités pourrait lire un
même projet par deux providers, donc sous deux jeux d'identités, puisque l'identité externe est scopée par provider.

### Critères de décision

1. Un projet est toujours lu par le même provider, et une capacité absente se voit au lieu de changer de lecteur. Ce
   critère prime.
2. Un provider s'ajoute sans modifier les services métier.
3. Le contrat ne porte que des règles que le produit applique.

### Alternatives

- **Sélection par format seul, sans capacités** — trop grossière pour représenter une dégradation fonctionnelle. Étudiée
  à l'époque d'ADR-0011.
- **Provider unique codé en dur** — contredit l'indépendance de format. Étudiée à l'époque d'ADR-0011.
- **Sélection à chaque opération par capacités requises et préférées** — décision d'ADR-0011, qu'aucun cas d'usage
  n'emploie. Elle contredit le provider fixe d'un projet et tranche une égalité par l'ordre des identifiants, avec un
  simple avertissement. Écartée par le mainteneur le 2026-12-22.
- **Brancher cette sélection sur l'enregistrement** — la priorité du catalogue y répond déjà et refuse une égalité ; un
  second classement donnerait deux réponses à la même question. Analyse du 2026-12-22.

### Ce que devient une capacité

| Consommateur | Usage | Capacité absente |
|---|---|---|
| Lecteur d'un provider | ne lit que ce que sa sonde annonce | statut de catégorie (ADR-0028) |
| `RegisteredProjectWriteCapabilityResolver` | exige `WRITE_CHANGE` du provider du projet | mutation refusée (ADR-0187) |
| Vues d'un plugin sondé | publient les capacités et l'indicateur `remote` | liste sans la capacité |

## Decision

**Statut : acceptée (2026-12-22).** Responsable : mainteneur du dépôt.

Une capacité dit ce qu'un provider sait faire sur une source ; elle ne dit jamais quel provider lit un projet. Un projet
garde ainsi un seul lecteur, et ce qui lui manque se voit.

1. **Sonde** : `SpecificationProvider.probe` rend un statut, les capacités effectives pour cette source et cette version
   (`ProviderCapabilitySet`) et ses diagnostics. Une source non supportée ou invalide n'annonce aucune capacité.
2. **Choix du provider** : fait une fois, à l'enregistrement, sur le support de la source puis la priorité du catalogue ;
   le projet garde ce provider (ADR-0178). Les capacités n'entrent pas dans ce choix.
3. **Emploi** : une opération qui exige une capacité la demande au provider du projet. Absente, l'opération est refusée ;
   elle n'est jamais confiée à un autre provider embarqué.
4. **Dégradation** : une catégorie non lue est rapportée par son statut, jamais par une collection vide (ADR-0028).
5. **Taxonomie** : `ProviderCapability` est stable, faite de catégories génériques, étendue par évolution du contrat.
   Lire et écrire sont des capacités distinctes ; un provider read-only est valide (ADR-0187).
6. **Registre** : `SpecificationProviderRegistry` sonde les providers dans l'ordre de leurs identifiants et refuse deux
   providers de même identifiant. Cet ordre rend la réponse stable ; il ne désigne aucun gagnant.
7. **Codes publiés** : `MISSING_REQUIRED_CAPABILITY`, `UNSUPPORTED_FORMAT_VERSION`, `EXPLICIT_PROVIDER_INCOMPATIBLE` et
   `REMOTE_PROVIDER_REQUIRES_OPT_IN` restent dans le contrat OpenAPI ; aucun code de MORPHEUS ne les émet.

Périmètre : `morpheus-domain` et `morpheus-application` (paquets `provider`), tout provider, plugins compris. Hors
périmètre : la composition de plusieurs providers (ADR-0084) ; un provider distant, dont l'admission au catalogue
demande sa propre décision.

## Do's and Don'ts

### Do

- Calculer les capacités effectives pour la source et la version détectées.
- Demander une capacité au provider avec lequel le projet est enregistré.
- Refuser l'opération, en nommant le provider, quand la capacité qu'elle exige manque.
- Ajouter une capacité comme catégorie générique, avec sa valeur dans le contrat OpenAPI.

### Don't

- Ne pas choisir ni départager des providers sur leurs capacités.
- Ne pas passer à un autre provider embarqué parce que celui du projet n'annonce pas une capacité.
- Ne pas déduire une capacité d'écriture d'une capacité de lecture.
- Ne pas annoncer une capacité pour une source non supportée ou invalide.
- Ne pas laisser l'ordre des identifiants désigner un provider.

## Consequences

### Positive

- Une seule règle dit qui lit un projet, et le code ne porte pas de seconde politique sans appelant.
- Un provider ou une version de format s'ajoute sans modifier les services métier.
- Une capacité absente se voit dans le statut d'une catégorie ou dans un refus nommé.

### Negative

- Un projet enregistré avec un provider moins capable le garde, même si un autre provider embarqué lirait davantage.
- La taxonomie des capacités est à gouverner, et chaque provider demande des tests de compatibilité.
- Quatre codes de diagnostic publiés n'ont pas d'émetteur.

### Risks

- **Explosion du nombre de capacités** : s'en tenir à des catégories génériques.
- **Provider qui ment sur ses capacités** : tests de contrat et sondes réelles sur fixtures.
- **Besoin réel d'un choix par capacités**, par exemple deux providers du même format aux garanties différentes : il
  rouvre cette décision et celle d'ADR-0178.

### Réversibilité

Rétablir une sélection par capacités est un ajout de code dans l'application. Retirer la taxonomie serait une rupture du
contrat provider : les sondes de tous les providers, plugins compris, la publient.

## Compliance and Enforcement

### Automated Enforcement

- `ProjectRegistrationTest` (`morpheus-application`) : `theHighestPriorityDecidesNotTheCapabilitiesAProviderDeclares`,
  `theHighestPriorityDecidesNotTheOrderOfTheIdentifiers`, égalité refusée (décision 2).
- `RegisteredProjectWriteCapabilityResolverTest` : capacité absente refusée, autre provider embarqué jamais sondé
  (décision 3).
- `OpenSpecSpecificationProviderTest` (`morpheus-provider-openspec`) : capacités effectives sur fixtures, aucune
  capacité d'écriture inventée, schéma inconnu refusé (décisions 1 et 5).
- `PublishableProviderCatalogTest` : ordre des identifiants, identifiant en double refusé (décision 6).
- `ProviderCapabilitySetTest` (`morpheus-domain`) : ordre d'itération stable des capacités.
- `PublishedEnumsMatchJavaEnumsTest` (`morpheus-architecture-tests`) : énumérations Java et OpenAPI égales (décision 7).
- `ProviderAntiLockInTest` (`morpheus-architecture-tests`) : plusieurs providers derrière le même port.

### Manual Enforcement

- La revue vérifie qu'une nouvelle capacité est générique, et qu'une opération qui exige une capacité la demande au
  provider du projet.

## References

- Changement OpenSpec : aucun.
- Vues arc42 : [section 5, providers](../arc42/05-vue-blocs.md).
- Étude ou PR : [VALIDATION_M0](../../project/validation/VALIDATION_M0.md) ;
  [ADR-0028](BE-0028-unified-provider-read-contract.md), contrat de lecture ;
  [ADR-0084](ARCH-0084-provider-neutral-multi-provider-composition.md), composition ;
  [ADR-0178](ARCH-0178-un-projet-porte-le-provider-avec-lequel-il-est-enregistre-et-seul-le-cablage-du-processus-construit-un-provider.md),
  provider d'un projet ; [ADR-0187](SEC-0187-separer-la-lecture-de-l-ecriture-controlee.md), écriture contrôlée.
- Remplace : [ADR-0011](../../project/history/adr/BE-0011-provider-capability-negotiation.md) · Remplacé par : —
