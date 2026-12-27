# Audit MORPHEUS du 27 décembre 2026 : plan d'action

Classement par **urgence**. L'ordre d'exécution est dans [`sprints.md`](sprints.md) et prime en cas de divergence ; les actions complètes sont dans [`findings.md`](findings.md).

## Immédiat

Les deux Élevées, chacune d'effort S.

| Constat | Effort | Sprint | Dépend de | Action résumée |
|---|---|---|---|---|
| AUD-DEP-44 | S | 1 | aucune | Un répertoire de données choisi sous le répertoire du programme est effacé par la mise à jour Windows, puis par la désinstallation, sans refus ni avertissement |
| AUD-QUA-42 | S | 1 | aucune | Une règle CONSTRAINT\_GUARD rend PASS quand son changement est absent du snapshot ou archivé |

## Court terme (un mois)

Les Moyennes rapides, et la borne de l'archive, qui a une échéance.

| Constat | Effort | Sprint | Dépend de | Action résumée |
|---|---|---|---|---|
| AUD-DEP-45 | S | 1 | aucune | L'installeur oublie les répertoires personnalisés à la mise à jour et rebranche par défaut les clients MCP JSON sur la base par défaut, même en silencieux |
| AUD-DEP-46 | S | 1 | AUD-DEP-45 | La réparation annoncée pour Copilot CLI, Claude Code et Codex ne fait rien : Install-CliClient sort sans agir, sans avertir et sans journaliser |
| AUD-TST-37 | S | 2 | aucune | Les ratchets de présence sont restés à la mesure du 15/12 : 558 tests déclarés, dont 206 d’architecture, peuvent disparaître sans refus, contre une marge annoncée de 10 |
| AUD-SEC-27 | S | 3 | aucune | La copie avant migration et la sauvegarde SQLite sont lisibles selon l'umask pendant toute leur écriture, et la base neuve l'est entre sa création et son durcissement |
| AUD-SEC-30 | S | 3 | aucune | Deux règles allow partagées de .claude/settings.json approuvent sans question toute commande PowerShell dont le texte contient un chemin de la forme scripts/….ps1 ou .claude/hooks/….ps1 |
| AUD-PRF-33 | M | 5 | aucune | L'archive OpenSpec consomme une borne de 100 000 lignes que rien ne permet de régler : ce dépôt en occupe environ 60 000, et environ 340 changements archivés suffisent à faire refuser toute la synchronisation |
| AUD-DOC-01 | S | 6 | aucune | Le guide des requêtes filtre et projette les exigences sur un champ « status » qui n'existe pas : cinq commandes d'exemple sont refusées |

## Fond

Les chantiers de convergence et de coût, puis l'hygiène et la documentation.

| Constat | Effort | Sprint | Dépend de | Action résumée |
|---|---|---|---|---|
| AUD-ARC-35 | M | 4 | aucune | Un projet ou un changement absent reçoit une réponse différente selon la commande ou la route : sept classes CLI rendent 4 au lieu de 3, six commandes rendent 0, cinq routes HTTP rendent 409 au lieu de 404 |
| AUD-ARC-36 | M | 5 | aucune | L’unification de la synchronisation laisse composition sync hors du cas d’usage : la commande publie depuis la classe CLI sans toucher l’état de synchronisation, et le sync suivant remplace le snapshot composé sans le dire |
| AUD-PRF-32 | M | 5 | aucune | Une première synchronisation valide chaque identité neuve dans sa propre transaction : 10 264 validations sur ce dépôt, 5 à 8 s mesurées contre moins de 0,1 s en une seule transaction |
| AUD-ARC-37 | S | 4 | AUD-QUA-42 | Un changement archivé reçoit trois réponses selon la lecture : rendu par get\_change, « change not found » par get\_change\_status et get\_blocking\_conditions, page vide en succès par constraints evaluate |
| AUD-ARC-38 | S | 4 | aucune | Les refus nommés d’une synchronisation sont énumérés par chaque transport, et HTTP en omet trois : il rend 500 là où la CLI rend STATE\_ERROR et MCP un refus lisible |
| AUD-ARC-39 | S | 4 | aucune | L’état de synchronisation, le statut d’un changement et ses conditions bloquantes sont projetés deux fois, en HTTP et en MCP, sans classe partagée ni test de convergence |
| AUD-ARC-40 | S | 4 | aucune | L’accès au répertoire d’un projet enregistré est écrit dans les trois transports, et la CLI rend USAGE (2) quand le répertoire a disparu, au lieu d’un refus d’état |
| AUD-QUA-44 | S | 5 | aucune | sync --revision sans source modifiée change la révision de l'état de synchronisation mais pas celle du snapshot ACTIVE |
| AUD-SEC-28 | S | 3 | aucune | Le journal d'accès distant et le journal opérationnel naissent lisibles à chaque rotation, et un fichier déjà présent en 0644 n'est jamais durci |
| AUD-SEC-29 | S | 3 | aucune | Un lien symbolique à la place de openspec/changes/archive fait énumérer un répertoire hors de l'espace de travail, et ses noms de dossiers reviennent dans le refus |
| AUD-SEC-31 | S | 3 | aucune | Les deux marketplaces de plugins Claude Code activés par le dépôt suivent une branche mobile, alors que les actions GitHub sont épinglées par SHA |
| AUD-TST-38 | S | 2 | aucune | La règle qui réserve la lecture des changements archivés à trois classes, et celle des lectures non bornées d’exigences, ne voient pas un appel écrit en référence de méthode |
| AUD-TST-39 | S | 2 | aucune | Le test des écrivains du journal bloque le build au lieu d’échouer si un enregistrement manque : readLine attend sans borne sur un tube nommé |
| AUD-TST-40 | S | 2 | aucune | Deux des quatre tests des hooks passent au vert sous Linux sans rien vérifier, par un retour anticipé que le gate des tests sautés ne voit pas |
| AUD-PRF-34 | S | 5 | aucune | Les lectures qui écartent les archives les chargent d'abord toutes depuis SQLite : 10 406 lignes lues pour 4 226 utiles sur ce dépôt |
| AUD-PRF-35 | S | 5 | aucune | analyze\_change relit toutes les archives du workspace pour un changement qui ne peut pas être archivé : environ 300 ms contre 65 à 83 ms, et 10 264 lectures d'identité au lieu de 4 084 |
| AUD-DEP-47 | S | 2 | aucune | Une répétition de release en attente peut être annulée par un autre lancement de la lane nocturne : toutes ses exécutions partagent un seul groupe de concurrence |
| AUD-DEP-48 | S | 1 | aucune | Les répertoires choisis en mode Avancé ne sont transmis qu'aux clients MCP : la CLI lancée au terminal reste sur la base par défaut |
| AUD-DOC-02 | S | 6 | aucune | La page du provider OpenSpec donne pour connus et non corrigés trois écarts de lecture des blocs de code que le lecteur de deltas ne présente plus |
| AUD-DOC-03 | S | 6 | aucune | Deux pages disent que la CI exécute le gate M21 sur Windows, alors que la jambe Windows exécute M28 ou un simple clean verify ; deux autres taisent la différence |
| AUD-DOC-04 | S | 6 | aucune | La page des surfaces publiques affirme qu'aucune garde ne vérifie la colonne cli du manifeste, alors qu'un test la compare dans les deux sens |
| AUD-DOC-05 | S | 6 | aucune | La page développeur du serveur distant admet le mot de passe TLS par propriété JVM, que le lancement refuse, et oublie six des 23 champs du statut |
| AUD-DOC-06 | S | 6 | aucune | Trois pages réduisent ce que retire --tools core à l'administration des portefeuilles, vues et packs, alors que le profil retire 35 outils sur 62 |
| AUD-DOC-07 | S | 6 | aucune | L'aide et deux phrases sur la ligne de commande ne suivent plus le parseur : pagination de policy audit, place des options globales, aide par commande |
| AUD-DOC-08 | S | 6 | aucune | Des consignes d'agent font chercher des chaînes dans des fichiers qui ne les portent plus et concluent sur un gate de couverture qui n'exécute rien |
| AUD-DOC-09 | M | 6 | aucune | Les index vivants présentent comme référence du modèle et des ports quatre brouillons de cadrage du 22 juillet dont des types n'existent pas |
| AUD-DOC-10 | S | 6 | aucune | Six énoncés isolés de pages actives décrivent un état dépassé : suivi NVD, clé NVD, section du README, version 1.2.1, découverte par MCP, constante absente |
| AUD-DOC-11 | S | 6 | aucune | Des pages de spécification citent comme preuve quatre méthodes de test inexistantes et gardent « changement actif » pour des changements archivés |
| AUD-DOC-12 | S | 6 | aucune | Le compteur source-watch reste documenté pour l’exploitant alors qu’aucun code ne l’incrémente ; l’écart est noté comme question ouverte dans une page de spécification |
| AUD-DOC-13 | S | 6 | AUD-PRF-33 | CLI.md conseille d'archiver des changements pour repasser sous la borne de lecture, alors que la 1.2.5 lit et compte les archives |
| AUD-DOC-14 | S | 6 | aucune | Deux pages durables disent que le refus d'un provider non embarqué nomme les providers disponibles, le message ne nomme que le provider enregistré |
