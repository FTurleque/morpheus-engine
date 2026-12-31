# Tâches : dire exactement ce que le profil d'outils core ne sert pas

## Précisions de réalisation

- La liste suit le catalogue livré : `get_requirement_history` est au profil `core`.
- ADR-0179 : seule la phrase de Context qui énumère les absences renvoie à la liste.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Tests qui échouent d'abord

- [x] 1.1 Écrire `CoreProfileAbsencesAreDocumentedTest` dans `morpheus-architecture-tests` — exigence : Le guide des clients liste exactement ce que le profil core ne sert pas ; vérification : échoue sur le
  guide actuel en disant que la liste est introuvable
- [x] 1.2 Planter un oubli, un nom en trop, un doublon et une section vide — exigence : Le guide des clients liste exactement ce que le profil core ne sert pas ; vérification : chaque cas échoue en
  nommant l'outil
- [x] 1.3 Ajouter à `MorpheusMcpServerToolProfileTest` les familles attendues dans les instructions `core` et leur absence sous `all` —
  exigence : Les instructions du profil core nomment chaque famille absente ; vérification : échoue sur « requêtes et exports »

## 2. Serveur

- [x] 2.1 Compléter le paragraphe de profil des instructions `core` — exigence : Les instructions du profil core nomment chaque famille absente ; vérification : 1.3 et
  `ServedCatalogueDescribesItselfTest` passent, borne comprise
- [x] 2.2 Corriger la Javadoc de `McpToolProfile` — exigence : Le guide des clients liste exactement ce que le profil core ne sert pas ; vérification : relecture

## 3. Documentation

- [x] 3.1 Écrire la liste par famille dans `MCP_CLIENTS.md` et faire renvoyer `CLI.md` et `MCP.md` à elle — exigence : Le guide des clients liste exactement ce que le profil core ne sert pas ;
  vérification : 1.1 passe
- [x] 3.2 Faire renvoyer arc42 §6.3 et le contexte d'ARCH-0179 à la liste, sans toucher la décision — exigence : Le guide des clients liste exactement ce que le profil core ne sert pas ; vérification : (`archgate check` sur un clone LF le 2026-12-30 : 38 contrôles, 38 passés)
  `archgate check`
- [x] 3.3 Reporter exigences, matrice et vues dans `mcp-tool-profile.md` — exigence : Le guide des clients liste exactement ce que le profil core ne sert pas, Les instructions du profil core nomment chaque famille absente ; vérification : diagrammes rendus

## 4. Vérification finale

- [x] 4.1 `openspec validate say-what-the-core-tool-profile-leaves-out --strict`
- [x] 4.4 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris. Relevé du 2026-12-30 sous Windows 10, arbre de `0931ee261` avec ce changement : `BUILD SUCCESS`, 7 407 tests, 0 échec, 30 sautés (`CoverageQualityGateTest` et `ProviderPluginPlatformContractTest` écartés)

## Workflow follow-up

- Appliquer et archiver après `remove-the-update-stub-from-the-mcp-catalogue`
