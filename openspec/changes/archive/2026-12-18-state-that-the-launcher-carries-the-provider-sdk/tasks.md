# Tâches : écrire que le launcher porte le SDK provider, et le tenir par une règle

## 1. Décision du mainteneur

- [x] 1.1 Trancher D1 de design.md : clarification de `SEC-0129` §1 (proposée) ou ADR consolidé qui le remplace, seul
  ou avec `AUD-ARC-30` — vérification : décision consignée dans la PR ; aucun ADR déclaré accepté par l'agent
  Décision du mainteneur : un seul ADR consolidé pour AUD-ARC-26 et AUD-ARC-30, `SEC-0173` `Proposée`, qui remplace
  `SEC-0129` (laissé intact, `Acceptée`, jusqu'à l'acceptation).

## 2. Règle sur les consommateurs du SDK

- [x] 2.1 Écrire dans `ProviderPluginPlatformContractTest` la méthode qui compare les modules déclarant
  `morpheus-provider-sdk` en compilation à une liste exacte, et refuse `domain`, `application` et les providers
  intégrés — exigence : `provider-sdk-dependency-boundary` › Les modules qui compilent contre le SDK provider DOIVENT
  être exactement ceux que le build nomme ; vérification : violations plantées (SDK ajouté au POM de
  `morpheus-store-sqlite`, module nommé sans SDK, provider intégré nommé) chacune refusée en nommant le module, puis
  retirées ; justification de PR (test d'architecture ajouté)
  Fait : violation plantée réelle sur `morpheus-store-sqlite/pom.xml` refusée en nommant le module, retirée ; les
  trois autres scénarios sont des tests permanents sur des POM synthétiques.
- [x] 2.2 Garder le contrôle existant du plugin de référence absent de `morpheus-cli/pom.xml` — vérification :
  `#referenceProviderIsNotEmbeddedAndExecutableSurfacesAreFailClosed` inchangé sur ce point et vert

## 3. Décision écrite et documentation durable

- [x] 3.1 Appliquer la décision de 1.1 : réécrire `SEC-0129` §1 (et la ligne de conformité qui cite la nouvelle
  méthode), ou rédiger l'ADR consolidé `Proposée` avec la ligne d'index et `09-decisions.md` — vérification :
  `AdrIndexCoherenceTest`, `AdrBriefingBudgetTest` verts ; `archgate check` sans erreur
  Fait : `SEC-0173` rédigé `Proposée` (section Decision sous 2 000 caractères), ligne d'index et `09-decisions.md` ;
  `archgate check` vert, sa règle compagnon (copie de celle de `SEC-0129`) vue en échec sur `--strip-native-commands`
  planté. L'ADR est complété par AUD-ARC-30 dans le même lot.
- [x] 3.2 Préciser `docs/developer/PROVIDER_SDK.md:5` (sans recompiler le launcher) et corriger le libellé du lien de la
  ligne 385 — vérification : `RepositoryDocumentationCoherenceTest` vert
- [x] 3.3 Ajouter l'exigence et sa matrice à `docs/developer/specifications/provider-sdk-dependency-boundary.md` —
  vérification : page relue, lien vers la méthode résolu

## 4. Vérification d'ensemble

- [x] 4.1 Lancer `openspec validate state-that-the-launcher-carries-the-provider-sdk --strict` — vérification : aucun
  avertissement
- [x] 4.2 Compléter la matrice exigence → scénario → D2 → tâche 2.1 → test — vérification : chaque scénario a sa preuve
- [x] 4.3 Lancer `./mvnw test -pl morpheus-architecture-tests -Dtest=ProviderPluginPlatformContractTest,AdrIndexCoherenceTest,AdrBriefingBudgetTest`
  puis `./mvnw clean verify` — vérification : verts
  Preuve (`313be060`) : `scripts/validate-m21.ps1 -Version 1.2.2` (un `clean verify` de tout le réacteur, build portable et smokes compris) puis `scripts/validate-m22.ps1 -Version 1.2.2`, verts ; 3863 exécutions déclarées, 1882 générées, 1187 d'architecture ; couverture du diff 83,33 % en lignes et 75 % en branches.

## Workflow follow-up

- Appliquer ensuite `separate-the-provider-plugin-spi-from-the-plugin-host` (`AUD-ARC-30`).
- Archiver le changement après la revue, sur demande explicite.
