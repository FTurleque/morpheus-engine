# Tâches : construire le classpath du worker du probe depuis le seul classpath de l'hôte

## 1. Reproduction

- [x] 1.1 Écrire la méthode de test d'architecture qui refuse `"surefire.` dans les sources principales (D2) —
  exigence : `provider-plugin-pinned-entry` › Aucune source principale NE DOIT lire une propriété de l'outillage de
  test ; vérification : rouge sur l'arbre courant, nomme `ProviderPluginProbeProcess.java:253` ; justification de PR
  (test d'architecture ajouté)
  Fait : `MainSourcesReadNoTestHarnessPropertyArchitectureTest`, rouge avant le correctif sur `ProviderPluginProbeProcess.java:260`
  (la ligne était 253 avant le déplacement et les autres changements du lot).
- [x] 1.2 Écrire dans `morpheus-provider-sdk` le test de la commande construite (classpath du fournisseur de production,
  propriété `surefire.test.class.path` ignorée) et celui du classpath vide — exigence : `provider-plugin-pinned-entry` ›
  Le worker du probe DOIT être lancé avec le classpath de la JVM hôte seulement ; vérification : le premier est rouge
  avant 2.1 ; le second asserte le message `current JVM classpath is unavailable` et l'absence de processus
  Fait : `ProviderPluginProbeCommandTest`. Le test de la propriété ignorée n'est pas posé par un test (la propriété est lue
  par d'autres tests du module, une pose serait en course) : rouges avant le correctif, le fournisseur et le classpath vide
  (le message obtenu était « exited with code 1 ») ; le refus de la lecture elle-même est tenu par la règle de 1.1.

## 2. Correctif

- [x] 2.1 Ajouter le fournisseur de classpath au constructeur package-private de `ProviderPluginProbeProcess`, la
  production sur `java.class.path`, et retirer la lecture de `surefire.test.class.path` (D1) — vérification : tests de
  1.1 et 1.2 verts
  Fait : constructeur package-private à fournisseur ; la production lit `java.class.path` seul ; `command` est devenue
  package-private pour être testée.
- [x] 2.2 Faire passer à `ProviderPluginProcessRoundTripTest`, `ProviderPluginProcessIsolationTest` et
  `ProviderPluginProbeCleanupTraceTest` un fournisseur qui lit `surefire.test.class.path` — vérification :
  `./mvnw -pl morpheus-provider-sdk -am verify` vert, seuil propre du module
  (`config/m21-per-module-coverage-floors.properties`) tenu
  Fait pour `ProviderPluginProcessRoundTripTest` et `ProviderPluginProcessIsolationTest` (`ProbeTestClasspath`) ;
  `ProviderPluginProbeCleanupTraceTest` ne lance aucun processus et n'en a pas besoin. `-pl morpheus-provider-sdk -am verify`
  non lancé (vérification d'ensemble du lot) : tests du module verts, seuil de couverture non mesuré ici.

## 3. Documentation durable

- [x] 3.1 Ajouter les deux exigences, leur matrice et le diagramme de séquence à
  `docs/developer/specifications/provider-plugin-pinned-entry.md` — vérification : `RepositoryDocumentationCoherenceTest`
  vert

## 4. Vérification d'ensemble

- [x] 4.1 Lancer `openspec validate build-the-probe-worker-classpath-from-the-launcher-classpath-only --strict` —
  vérification : aucun avertissement
- [x] 4.2 Compléter la matrice exigence → scénario → D1/D2 → tâche → test — vérification : chaque scénario a sa preuve
- [x] 4.3 Lancer `./mvnw clean verify` puis `scripts\validate.cmd m22 -Version <version de ProductMetadata>` (probe du
  launcher packagé) — vérification : verts, statut `SUPPORTED`
  Preuve (`313be060`) : `scripts/validate-m21.ps1 -Version 1.2.2` (un `clean verify` de tout le réacteur, build portable et smokes compris) puis `scripts/validate-m22.ps1 -Version 1.2.2`, verts ; 3863 exécutions déclarées, 1882 générées, 1187 d'architecture ; couverture du diff 83,33 % en lignes et 75 % en branches. Le validateur M22 exige le statut `SUPPORTED` du probe du plugin de référence.

## Workflow follow-up

- Archiver le changement après la revue, sur demande explicite.
