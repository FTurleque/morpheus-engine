# Tâches : relayer le délai d'un refus du serveur local

## 1. Le relais

- [x] 1.1 Compléter `RemoteRequestWaitsForALocalWorkerTest` : le refus reçu à travers la façade porte `Retry-After` (exigence « The local ceiling SHALL follow the database and not the setting of the facade », `morpheus-api`) — vérification : rouge avant 1.2, en-tête vide au lieu de `1`
- [x] 1.2 Recopier l'en-tête dans `MorpheusRemoteProxyTransport.relay` (D1) — vérification : le même test vert

## 2. Documentation

- [x] 2.1 Mettre à jour la page durable et la note de version 1.2.2 — vérification : tests de cohérence documentaire verts

## 3. Vérification d'ensemble

- [ ] 3.1 Lancer `./mvnw clean verify` — vérification : À COMPLÉTER
- [ ] 3.2 Lancer `archgate check` — vérification : À COMPLÉTER
