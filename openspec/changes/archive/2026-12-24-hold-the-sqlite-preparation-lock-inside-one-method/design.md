# Conception : prendre et rendre le verrou de préparation SQLite dans une seule méthode

Conception allégée : aucun comportement spécifié ne change.

## Contexte

- [EXISTANT VÉRIFIÉ] `toVerify()` et `toPrepare()` rendent un `Turn` dont `close()` rend le verrou.
- [EXISTANT VÉRIFIÉ] Trois sites l'emploient : la configuration d'une connexion, la création du journal, la mise à jour du
  schéma. Une connexion rend sa vérification avant de demander la préparation : un verrou de lecture ne se promeut pas en
  verrou d'écriture.

## Exigences couvertes

Sans objet : `skip_specs`.

## Décisions

### D1 : la porte exécute le travail au lieu de remettre un verrou
- **Nature** : [DÉCISION]
- **Exigences servies** : aucune modifiée
- **Choix** : deux méthodes, l'une pour vérifier, l'autre pour préparer, reçoivent le travail et rendent son résultat. La
  prise du verrou et sa libération sont dans une même méthode, avec `try`/`finally`. Le type `Turn` disparaît.
- **Alternatives écartées** : supprimer l'alerte par `@SuppressWarnings` ou l'accepter dans SonarQube, ce qui laisse la
  libération à la charge de chaque appelant.
- **Compromis** : une interface fonctionnelle qui déclare `SQLException`.
- **ADR** : non concerné.

```mermaid
sequenceDiagram
    participant C as Connexion
    participant G as SqliteInitializationGate
    participant B as Base SQLite
    C->>G: vérifier(travail)
    G->>G: prend le verrou partagé
    G->>B: travail de vérification
    G->>G: rend le verrou (finally)
    alt base à préparer
        C->>G: préparer(travail)
        G->>G: prend le verrou exclusif, 60 s au plus
        G->>B: journal, copie, migrations
        G->>G: rend le verrou (finally)
    end
```

## Écarts constatés

| Constat | Source A | Source B | Traitement proposé |
|---|---|---|---|
| La libération dépend des appelants | `SqliteInitializationGate.enter` | règle `java:S2222` | corrigé par ce changement |

## Stratégie de vérification

| Objet | Preuve | État |
|---|---|---|
| Un travail qui échoue rend le verrou | `SqliteInitializationGateTest`, cas à écrire | à écrire |
| Attente bornée, partage, exclusion, interruption | `SqliteInitializationGateTest` | existant, à adapter à la nouvelle forme |
| Ouvertures simultanées d'une base neuve ou à migrer | `SqliteConcurrentFirstOpenTest` | existant, inchangé |

## Documentation durable et diagrammes à mettre à jour

`docs/developer/OPERABILITY.md` : à relire, elle décrit l'ordre et la durée, pas la forme de la classe.

## Questions ouvertes

Aucune.
