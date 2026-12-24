# Proposition : prendre et rendre le verrou de préparation SQLite dans une seule méthode

## Why

`SqliteInitializationGate.enter` prend un verrou et le rend à son appelant sous la forme d'un `Turn`. La libération dépend
alors de chaque appelant, qui doit ouvrir le `Turn` dans un `try` : rien ne l'impose. SonarQube Cloud le signale
(`java:S2222`, Critical), et la porte de qualité de `main` est rouge depuis `9edf499a` : `new_reliability_rating` vaut 4
pour un seuil de 1.

## What Changes

- La porte exécute le travail qu'on lui remet, au lieu de remettre un verrou. Elle prend et rend le verrou dans la même
  méthode, avec `try`/`finally`.
- `SqliteDatabaseSecurity` et `SqliteStoreConnection` lui remettent leur travail.
- L'ordre des connexions, la durée d'attente, les refus et leurs textes ne changent pas.

## Capabilities

### New Capabilities

### Modified Capabilities

Aucune : aucun comportement observable ne change.

## Périmètre et exclusions

**Inclus :** la classe, ses deux appelants, ses tests, `docs/developer/OPERABILITY.md` si son texte devient inexact.

**Exclus :**
- l'attente entre deux processus, tenue par le seul `busy_timeout` ;
- la durée d'attente de soixante secondes ;
- le comptage d'un refus de la porte par les métriques de contention.

## Nature des informations

| Affirmation | Nature | Source ou preuve |
|---|---|---|
| Deux signalements `java:S2222`, Critical, ligne 52 | existant vérifié | API publique de SonarQube Cloud, 24/12/2026 |
| Les appelants rendent tous le verrou aujourd'hui | existant vérifié | lecture des trois sites, tous en `try`-with-resources |
| La porte de qualité repasse au vert | à prouver après la fusion | travail « SonarQube Cloud Analysis », qui ne tourne que sur `main` |

## Impact

- `morpheus-store-sqlite`, paquet `runtime` : trois classes et leurs tests.

## Questions ouvertes

Aucune.
