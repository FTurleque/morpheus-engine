# Tâches : relayer le délai d'un refus du serveur local

## 1. Le relais

- [x] 1.1 Compléter `RemoteRequestWaitsForALocalWorkerTest` : le refus reçu à travers la façade porte `Retry-After` (exigence « The local ceiling SHALL follow the database and not the setting of the facade », `morpheus-api`) — vérification : rouge avant 1.2, en-tête vide au lieu de `1`
- [x] 1.2 Recopier l'en-tête dans `MorpheusRemoteProxyTransport.relay` (D1) — vérification : le même test vert

## 2. Documentation

- [x] 2.1 Mettre à jour la page durable et la note de version 1.2.2 — vérification : tests de cohérence documentaire verts

## 3. Vérification d'ensemble

- [x] 3.1 Lancer `./mvnw clean verify` — vérification : par `scripts/validate-m21.ps1 -Version 1.2.2 -SkipPortable`, vert à `ad8f18bf` le 2026-12-24 sous Windows, 6 002 tests, 22 sautés
- [x] 3.2 Lancer `archgate check` — vérification : 5 règles, aucune violation
