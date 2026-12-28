# Tâches : réparer par l'installeur les clients MCP en ligne de commande

## Précisions de réalisation

- Configuration d'essai : `CLAUDE_CONFIG_DIR` et `COPILOT_HOME` vers un répertoire jetable ; confirmer que chaque client les respecte avant toute écriture, et comparer l'empreinte de la configuration réelle avant et après.
- Un client dont le comportement n'a pas été relevé n'est jamais réparé : son entrée est conservée et signalée. C'est le cas de Codex.
- La suite complète (Windows et Linux), les validateurs de jalon et `archgate check` sur un arbre LF sont lancés par la campagne, pas par ce changement.

## 1. Reproduire

- [ ] 1.1 Relever sur Copilot CLI et Claude Code réels, avec une configuration d'essai isolée ; Codex, absent du poste, est dit non relevé : sortie de `mcp get`, ajout en double, retrait absent, codes de sortie, commande de mise à jour éventuelle — exigence : `installer-mcp-client-repair` › Une entrée complétée par l'utilisateur est conservée ; vérification : versions et sorties consignées dans la page durable, une par client ; un client indisponible est dit non relevé
- [ ] 1.2 Rendre `New-FakeMcpCli` fidèle à ce relevé : refus d'un doublon s'il est réel, sortie de `mcp get` par client, échec à la demande — vérification : les scénarios existants de `scripts/verify-m28-mcp-client-integration.ps1` restent verts
- [ ] 1.3 Écrire le scénario d'une entrée périmée pour chaque client relevé, et celui de Codex dont l'entrée périmée est conservée et signalée — exigence : `installer-mcp-client-repair` › Une entrée périmée écrite par MORPHEUS est réparée ; vérification : rouge sous Windows sur le gestionnaire actuel (l'entrée ne change pas)

## 2. Gestionnaire

- [ ] 2.1 Remplacer la recherche de sous-chaînes par une comparaison exacte de la commande, des arguments et des variables, partagée par la détection, l'installation et la désinstallation — exigence : `installer-mcp-client-repair` › Une entrée complétée par l'utilisateur est conservée ; vérification : scénarios `--tools core`, racine au nom proche, variable ajoutée et sortie inconnue, appariés à une entrée intacte jugée conforme
- [ ] 2.2 Écrire la réparation : retrait, ajout, relecture, registre, journal — exigence : `installer-mcp-client-repair` › Une entrée périmée écrite par MORPHEUS est réparée ; vérification : 1.3 vert pour chaque client relevé ; entrée à jour, aucune commande de retrait ni d'ajout relevée par le faux client
- [ ] 2.3 Écrire le rétablissement et ses messages — exigence : `installer-mcp-client-repair` › Une réparation qui échoue rétablit l'entrée précédente ; vérification : scénarios ajout refusé, rétablissement refusé, retrait refusé, délai dépassé ; registre comparé à l'entrée en place

## 3. Installeur

- [ ] 3.1 Comparer dans `configure-mcp-clients-setup.ps1` la commande et les racines de chaque client choisi, et nommer les écarts — exigence : `installer-mcp-client-repair` › Un client n'est annoncé configuré que s'il porte les valeurs demandées ; vérification : fumée avec un client resté périmé, journal qui le nomme ; ancienne vérification par identifiant replantée et vue en échec
- [ ] 3.2 Nommer ces clients sur la page de fin — exigence : même titre ; vérification : assertion textuelle sur le `.iss`
- [ ] 3.3 Réparer un Claude Code réel, avec une configuration d'essai — exigence : `installer-mcp-client-repair` › Une entrée périmée écrite par MORPHEUS est réparée ; vérification : `claude mcp get morpheus` avant et après, dans la configuration d'essai ; empreinte de la configuration réelle identique

## 4. Contrat et documentation

- [ ] 4.1 Étendre `McpClientIntegrationArchitectureTest` : réparation avec relecture, comparaison des valeurs par l'installeur — vérification : assertion textuelle (cibles `.ps1`) ; `return` nu replanté et vu en échec
- [ ] 4.2 Créer `docs/developer/specifications/installer-mcp-client-repair.md` et sa ligne d'index — vérification : `RepositoryDocumentationCoherenceTest` vert
- [ ] 4.3 Reporter la vue de séquence dans la page durable — vérification : rendu relu
- [ ] 4.4 Reporter la vue d'activité dans la page durable — vérification : rendu relu
- [ ] 4.5 Reporter la vue de déploiement dans la page durable — vérification : rendu relu
- [ ] 4.6 Accorder `docs/user/MCP_CLIENTS.md` (réparation, entrée complétée conservée pour les deux sortes de client), `docs/developer/MCP.md` et `integration/README.md` — vérification : `UserDocumentationSpeaksOfTheInstalledProductTest` et `RepositoryDocumentationCoherenceTest` verts

## 5. Vérification d'ensemble

- [ ] 5.1 Lancer `openspec validate repair-command-line-mcp-clients-through-the-installer --strict` — vérification : aucun avertissement
- [ ] 5.2 Compléter la matrice de traçabilité de la page durable — vérification : chaque scénario a sa preuve ou la mention « manuel »
- [ ] 5.3 Comparer les vues dessinées au code livré — vérification : noms de scripts et de commandes égaux
- [ ] 5.7 Lancer les tests des modules touchés, puis `./mvnw test -pl morpheus-architecture-tests -am` — vérification : `BUILD SUCCESS`, avec l'état de l'arbre, la date et les décomptes de tests, sautés compris
- [ ] 5.8 Construire le Setup de fumée (`distribution\build-installer.ps1 -Version <version courante> -OutputDirectory validation-output\m28\dist -SkipPortable -SmokeMode`), lancer `scripts/verify-windows-setup-mcp-smoke.ps1` dessus, puis `scripts/validate-m28.ps1 -Version <version courante> -BaseRef origin/main -SkipInstaller` — vérification : les deux verdicts et leur relevé ; l'installation MORPHEUS du poste et les configurations réelles des clients sont inchangées

## Workflow follow-up

- Appliquer après `remember-the-chosen-roots-across-installer-updates`.
- Archiver le changement après la revue, sur demande explicite.
- Après l'archivage, relire la spec principale consolidée et la page durable.
