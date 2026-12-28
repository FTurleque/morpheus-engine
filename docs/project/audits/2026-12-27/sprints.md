# Audit MORPHEUS du 27 décembre 2026 : ordre de correction

Les 40 constats actionnables, en 6 sprints. Un sprint est un lot pour lequel un prompt d'implémentation unique a du sens. [`plan-action.md`](plan-action.md) classe par urgence, ce document par **ordre d'exécution** ; quand les deux divergent, c'est lui qui s'applique.

## Vue d'ensemble

| Sprint | Titre | Constats | Élevée | Moyenne | Faible | Charge (j) |
|---|---|---|---|---|---|---|
| 1 | Ne rien perdre, ne rien laisser passer | 5 | 2 | 2 | 1 | 1,25 à 5 |
| 2 | Les gates disent vrai | 5 | 0 | 1 | 4 | 1,25 à 5 |
| 3 | Fichiers privés et frontières de confiance | 5 | 0 | 2 | 3 | 1,25 à 5 |
| 4 | Une seule réponse par cas sur les trois surfaces | 5 | 0 | 1 | 4 | 2 à 7 |
| 5 | Synchronisation et archive : la borne et le coût | 6 | 0 | 3 | 3 | 3,75 à 12 |
| 6 | La documentation décrit le code livré | 14 | 0 | 1 | 13 | 4,25 à 16 |

Charge totale : **13,75 à 50 jours**. C'est une enveloppe (S 0,25 à 1 j, M 1 à 3 j, L 3 à 8 j), pas une estimation : elle ne couvre ni la revue, ni les allers-retours de CI, ni les décisions écrites que demandent les sprints 4 et 5.

## Chemin critique

Le graphe est clairsemé : trois arêtes pour 40 constats. La relecture en a retiré une de confort et ajouté une réelle.

- **AUD-QUA-42** (S, sprint 1) : crée le résultat « changement absent ou archivé » qu'emploie AUD-ARC-37.
- **AUD-DEP-45** (S, sprint 1) : sans la mémoire des racines, réparer les clients en ligne de commande (AUD-DEP-46) étendrait le rebranchement sur la mauvaise base.
- **AUD-PRF-33** (M, sprint 5) : la borne choisie pour l'archive dicte ce que CLI.md doit conseiller (AUD-DOC-13). C'est aussi le seul constat qui a une échéance.

L'ordre est contrôlé par script sur `findings.json` et `sprints-meta.json` : chaque constat actionnable dans exactement un sprint, aucun Info affecté, arêtes réciproques, aucun prérequis placé après celui qui en dépend. Le contrôle a refusé une inversion plantée.

## Sprint 1 : Ne rien perdre, ne rien laisser passer

**Pourquoi ici.** Les deux Élevées, et le reste de l'installeur dans les mêmes fichiers. En tête malgré la règle « le dispositif avant ce qu'il mesure » : aucun gate du sprint 2 ne porte sur l'installeur ni sur cette garde, et l'une des deux efface des données. AUD-QUA-42 est ici pour sa gravité et parce qu'il conditionne AUD-ARC-37.

**Critère de sortie.** Aucune mise à jour ni désinstallation n'efface un fichier d'état, où que soit le répertoire de données ; une mise à jour conserve les racines choisies ; une garde de contraintes dont le changement est absent ou archivé rend UNKNOWN. Chaque point est tenu par un scénario ou un test qui échouait avant.

**Charge.** 1,25 à 5 j.

**Ordre interne.** AUD-DEP-45 avant AUD-DEP-46.

**Prérequis des sprints antérieurs.** aucun.

| Constat | Sévérité | Effort | Statut | Titre |
|---|---|---|---|---|
| AUD-DEP-44 | Élevée | S | Ouvert | Un répertoire de données choisi sous le répertoire du programme est effacé par la mise à jour Windows, puis par la désinstallation, sans refus ni avertissement |
| AUD-QUA-42 | Élevée | S | Ouvert | Une règle CONSTRAINT\_GUARD rend PASS quand son changement est absent du snapshot ou archivé |
| AUD-DEP-45 | Moyenne | S | Ouvert | L'installeur oublie les répertoires personnalisés à la mise à jour et rebranche par défaut les clients MCP JSON sur la base par défaut, même en silencieux |
| AUD-DEP-46 | Moyenne | S | Ouvert | La réparation annoncée pour Copilot CLI, Claude Code et Codex ne fait rien : Install-CliClient sort sans agir, sans avertir et sans journaliser |
| AUD-DEP-48 | Faible | S | Ouvert | Les répertoires choisis en mode Avancé ne sont transmis qu'aux clients MCP : la CLI lancée au terminal reste sur la base par défaut |

## Sprint 2 : Les gates disent vrai

**Pourquoi ici.** Les planchers de présence, deux règles d'architecture et deux tests ne voient plus ce qu'ils annoncent. À remettre d'aplomb avant les sprints 3 à 5, qui touchent beaucoup de code. Les planchers se relèvent en dernier, une fois les tests de ce sprint ajoutés.

**Critère de sortie.** Le retrait de onze tests déclarés fait échouer le gate de présence ; les règles d'archive refusent aussi une référence de méthode ; aucun test ne passe sans assertion sur une plateforme sans le dire ; un enregistrement perdu échoue en secondes ; une répétition de release en attente ne peut plus être annulée.

**Charge.** 1,25 à 5 j.

**Ordre interne.** aucune dépendance ; l'ordre du tableau est celui conseillé.

**Prérequis des sprints antérieurs.** aucun.

| Constat | Sévérité | Effort | Statut | Titre |
|---|---|---|---|---|
| AUD-TST-39 | Faible | S | Ouvert | Le test des écrivains du journal bloque le build au lieu d’échouer si un enregistrement manque : readLine attend sans borne sur un tube nommé |
| AUD-TST-38 | Faible | S | Ouvert | La règle qui réserve la lecture des changements archivés à trois classes, et celle des lectures non bornées d’exigences, ne voient pas un appel écrit en référence de méthode |
| AUD-TST-40 | Faible | S | Ouvert | Deux des quatre tests des hooks passent au vert sous Linux sans rien vérifier, par un retour anticipé que le gate des tests sautés ne voit pas |
| AUD-DEP-47 | Faible | S | Ouvert | Une répétition de release en attente peut être annulée par un autre lancement de la lane nocturne : toutes ses exécutions partagent un seul groupe de concurrence |
| AUD-TST-37 | Moyenne | S | Ouvert | Les ratchets de présence sont restés à la mesure du 15/12 : 558 tests déclarés, dont 206 d’architecture, peuvent disparaître sans refus, contre une marge annoncée de 10 |

## Sprint 3 : Fichiers privés et frontières de confiance

**Pourquoi ici.** Cinq corrections courtes de la même famille : protéger avant d'écrire, ne pas sortir du workspace, ne pas approuver plus que voulu. Avant le sprint 5, qui retouche le store et le provider.

**Critère de sortie.** Tout fichier d'état ou de journal naît avec les droits du seul compte, vérifiés dès la création ; l'énumération d'un workspace refuse un lien qui en sort ; aucune permission partagée n'a de joker avant le nom du script.

**Charge.** 1,25 à 5 j.

**Ordre interne.** aucune dépendance ; l'ordre du tableau est celui conseillé.

**Prérequis des sprints antérieurs.** aucun.

| Constat | Sévérité | Effort | Statut | Titre |
|---|---|---|---|---|
| AUD-SEC-27 | Moyenne | S | Ouvert | La copie avant migration et la sauvegarde SQLite sont lisibles selon l'umask pendant toute leur écriture, et la base neuve l'est entre sa création et son durcissement |
| AUD-SEC-28 | Faible | S | Ouvert | Le journal d'accès distant et le journal opérationnel naissent lisibles à chaque rotation, et un fichier déjà présent en 0644 n'est jamais durci |
| AUD-SEC-29 | Faible | S | Ouvert | Un lien symbolique à la place de openspec/changes/archive fait énumérer un répertoire hors de l'espace de travail, et ses noms de dossiers reviennent dans le refus |
| AUD-SEC-30 | Moyenne | S | Ouvert | Deux règles allow partagées de .claude/settings.json approuvent sans question toute commande PowerShell dont le texte contient un chemin de la forme scripts/….ps1 ou .claude/hooks/….ps1 |
| AUD-SEC-31 | Faible | S | Ouvert | Les deux marketplaces de plugins Claude Code activés par le dépôt suivent une branche mobile, alors que les actions GitHub sont épinglées par SHA |

## Sprint 4 : Une seule réponse par cas sur les trois surfaces

**Pourquoi ici.** CLI, MCP et HTTP répondent encore différemment au même cas. Un lot unique, parce que ces constats touchent les mêmes classes de transport et les mêmes notes de version.

**Critère de sortie.** Un projet, un changement ou un répertoire absent reçoit la même nature de réponse sur chaque commande, outil et route, tenue par un test de table ; aucune des trois projections n'est écrite deux fois.

**Charge.** 2 à 7 j.

**Ordre interne.** aucune dépendance ; l'ordre du tableau est celui conseillé.

**Prérequis des sprints antérieurs.** AUD-QUA-42 (sprint 1) pour AUD-ARC-37.

| Constat | Sévérité | Effort | Statut | Titre |
|---|---|---|---|---|
| AUD-ARC-35 | Moyenne | M | Ouvert | Un projet ou un changement absent reçoit une réponse différente selon la commande ou la route : sept classes CLI rendent 4 au lieu de 3, six commandes rendent 0, cinq routes HTTP rendent 409 au lieu de 404 |
| AUD-ARC-40 | Faible | S | Ouvert | L’accès au répertoire d’un projet enregistré est écrit dans les trois transports, et la CLI rend USAGE (2) quand le répertoire a disparu, au lieu d’un refus d’état |
| AUD-ARC-38 | Faible | S | Ouvert | Les refus nommés d’une synchronisation sont énumérés par chaque transport, et HTTP en omet trois : il rend 500 là où la CLI rend STATE\_ERROR et MCP un refus lisible |
| AUD-ARC-37 | Faible | S | Ouvert | Un changement archivé reçoit trois réponses selon la lecture : rendu par get\_change, « change not found » par get\_change\_status et get\_blocking\_conditions, page vide en succès par constraints evaluate |
| AUD-ARC-39 | Faible | S | Ouvert | L’état de synchronisation, le statut d’un changement et ses conditions bloquantes sont projetés deux fois, en HTTP et en MCP, sans classe partagée ni test de convergence |

## Sprint 5 : Synchronisation et archive : la borne et le coût

**Pourquoi ici.** AUD-PRF-33 passe en tête : il a une échéance, la synchronisation de ce dépôt sera refusée entre sept semaines et quatre mois. S'il faut couper le lot, AUD-ARC-36 et AUD-QUA-44 d'un côté, les quatre constats de performance de l'autre : aucune dépendance entre les deux.

**Critère de sortie.** Une archive qui grandit ne peut plus empêcher la publication des exigences courantes ; une première synchronisation tient dans un nombre borné de transactions, tenu par un test de coût ; aucun transport ne publie un snapshot hors d'un cas d'usage de l'application.

**Charge.** 3,75 à 12 j.

**Ordre interne.** aucune dépendance ; l'ordre du tableau est celui conseillé.

**Prérequis des sprints antérieurs.** aucun.

| Constat | Sévérité | Effort | Statut | Titre |
|---|---|---|---|---|
| AUD-PRF-33 | Moyenne | M | Ouvert | L'archive OpenSpec consomme une borne de 100 000 lignes que rien ne permet de régler : ce dépôt en occupe environ 60 000, et environ 340 changements archivés suffisent à faire refuser toute la synchronisation |
| AUD-ARC-36 | Moyenne | M | Ouvert | L’unification de la synchronisation laisse composition sync hors du cas d’usage : la commande publie depuis la classe CLI sans toucher l’état de synchronisation, et le sync suivant remplace le snapshot composé sans le dire |
| AUD-QUA-44 | Faible | S | Ouvert | sync --revision sans source modifiée change la révision de l'état de synchronisation mais pas celle du snapshot ACTIVE |
| AUD-PRF-32 | Moyenne | M | Ouvert | Une première synchronisation valide chaque identité neuve dans sa propre transaction : 10 264 validations sur ce dépôt, 5 à 8 s mesurées contre moins de 0,1 s en une seule transaction |
| AUD-PRF-34 | Faible | S | Ouvert | Les lectures qui écartent les archives les chargent d'abord toutes depuis SQLite : 10 406 lignes lues pour 4 226 utiles sur ce dépôt |
| AUD-PRF-35 | Faible | S | Ouvert | analyze\_change relit toutes les archives du workspace pour un changement qui ne peut pas être archivé : environ 300 ms contre 65 à 83 ms, et 10 264 lectures d'identité au lieu de 4 084 |

## Sprint 6 : La documentation décrit le code livré

**Pourquoi ici.** En dernier, pour ne pas réécrire deux fois. Une page rendue fausse par un correctif des sprints 1 à 5 se corrige dans la PR de ce correctif, pas ici. Le lot dépasse neuf constats parce que presque tous sont des corrections de texte.

**Critère de sortie.** La documentation utilisateur, développeur, projet et architecture décrit le code au HEAD de fin de sprint et ne se contredit pas ; chaque exemple de requête et chaque méthode de test citée est vérifié par un test.

**Charge.** 4,25 à 16 j.

**Ordre interne.** aucune dépendance ; l'ordre du tableau est celui conseillé.

**Prérequis des sprints antérieurs.** AUD-PRF-33 (sprint 5) pour AUD-DOC-13.

| Constat | Sévérité | Effort | Statut | Titre |
|---|---|---|---|---|
| AUD-DOC-01 | Moyenne | S | Ouvert | Le guide des requêtes filtre et projette les exigences sur un champ « status » qui n'existe pas : cinq commandes d'exemple sont refusées |
| AUD-DOC-13 | Faible | S | Ouvert | CLI.md conseille d'archiver des changements pour repasser sous la borne de lecture, alors que la 1.2.5 lit et compte les archives |
| AUD-DOC-02 | Faible | S | Ouvert | La page du provider OpenSpec donne pour connus et non corrigés trois écarts de lecture des blocs de code que le lecteur de deltas ne présente plus |
| AUD-DOC-06 | Faible | S | Ouvert | Trois pages réduisent ce que retire --tools core à l'administration des portefeuilles, vues et packs, alors que le profil retire 35 outils sur 62 |
| AUD-DOC-03 | Faible | S | Ouvert | Deux pages disent que la CI exécute le gate M21 sur Windows, alors que la jambe Windows exécute M28 ou un simple clean verify ; deux autres taisent la différence |
| AUD-DOC-04 | Faible | S | Ouvert | La page des surfaces publiques affirme qu'aucune garde ne vérifie la colonne cli du manifeste, alors qu'un test la compare dans les deux sens |
| AUD-DOC-05 | Faible | S | Ouvert | La page développeur du serveur distant admet le mot de passe TLS par propriété JVM, que le lancement refuse, et oublie six des 23 champs du statut |
| AUD-DOC-07 | Faible | S | Ouvert | L'aide et deux phrases sur la ligne de commande ne suivent plus le parseur : pagination de policy audit, place des options globales, aide par commande |
| AUD-DOC-08 | Faible | S | Ouvert | Des consignes d'agent font chercher des chaînes dans des fichiers qui ne les portent plus et concluent sur un gate de couverture qui n'exécute rien |
| AUD-DOC-09 | Faible | M | Ouvert | Les index vivants présentent comme référence du modèle et des ports quatre brouillons de cadrage du 22 juillet dont des types n'existent pas |
| AUD-DOC-10 | Faible | S | Ouvert | Six énoncés isolés de pages actives décrivent un état dépassé : suivi NVD, clé NVD, section du README, version 1.2.1, découverte par MCP, constante absente |
| AUD-DOC-11 | Faible | S | Ouvert | Des pages de spécification citent comme preuve quatre méthodes de test inexistantes et gardent « changement actif » pour des changements archivés |
| AUD-DOC-12 | Faible | S | Ouvert | Le compteur source-watch reste documenté pour l’exploitant alors qu’aucun code ne l’incrémente ; l’écart est noté comme question ouverte dans une page de spécification |
| AUD-DOC-14 | Faible | S | Ouvert | Deux pages durables disent que le refus d'un provider non embarqué nomme les providers disponibles, le message ne nomme que le provider enregistré |

## Hors sprint

- **AUD-PRF-36** (Info) : la croissance de la base à chaque publication est voulue par ADR-0176, qui garde tout l'historique publié. À ne pas « corriger » ; la mesure sert si la rétention est rediscutée.
