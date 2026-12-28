# Tâches : nommer les providers embarqués quand celui du projet ne l'est pas

## 1. Tests qui échouent d'abord

- [ ] 1.1 Compléter `PublishableProviderCatalogTest` : liste ordonnée, puis `none` pour un catalogue vide — exigence : A refusal of a provider the launcher does not package SHALL name the packaged providers ;
  vérification : les deux cas échouent sur le message actuel
- [ ] 1.2 Adapter `RegisteredProjectWriteCapabilityResolverTest` au texte attendu — exigence : la même ; vérification : échoue
- [ ] 1.3 Ajouter à `MorpheusProjectSyncDisclosureTest` et aux tests de l'outil `sync_project` un projet au provider non embarqué —
  exigence : la même ; vérification : liste présente, racine du projet absente du message, statut `409` inchangé

## 2. Implémentation

- [ ] 2.1 Déplacer la mise en texte de `ProjectRegistration` vers `PublishableProviderCatalog` et l'utiliser aux trois endroits —
  exigence : la même ; vérification : 1.1 à 1.3 passent, le message d'enregistrement est identique (test existant)

## 3. Documentation

- [ ] 3.1 Reporter exigence, matrice et vues dans `project-provider-binding.md` ; relire `mcp-project-bootstrap.md` et
  `mcp-quality-and-analysis.md` — exigence : la même ; vérification : diagrammes rendus, pages conformes au message

## 4. Vérification finale

- [ ] 4.1 `openspec validate name-the-embedded-providers-in-a-refusal --strict`
- [ ] 4.2 `./mvnw clean verify`
- [ ] 4.3 `archgate check`

## Workflow follow-up

- [ ] Aucun ordre imposé envers un autre change
