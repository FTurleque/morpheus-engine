# Glossaire

Les termes employés dans les guides utilisateur, une phrase chacun. Le terme technique est celui que montrent les commandes et les réponses JSON.

## Les spécifications

| Terme | Sens |
|---|---|
| **workspace** | le dossier d'un projet, là où MORPHEUS lit les spécifications |
| **spécification** | un ensemble d'exigences sur un même sujet |
| **exigence** (*requirement*) | ce que le logiciel doit faire |
| **scénario** | un exemple de comportement attendu : une situation, une action, un résultat |
| **critère d'acceptation** | une condition écrite qui dit quand le travail est accepté ; un scénario n'en est pas un |
| **contrainte** | une limite que la solution doit respecter |
| **décision** | un choix de conception et sa raison |
| **changement** (*change*) | une modification proposée des spécifications, avec sa raison et ses tâches |
| **tâche** | une étape de réalisation d'un changement |
| **cycle de vie** (*lifecycle*) | les états successifs d'un changement, de `DRAFT` à `COMPLETED`, `ARCHIVED` ou `ABANDONED` |
| **transition** | le passage d'un changement d'un état à un autre |

## Ce que MORPHEUS en fait

| Terme | Sens |
|---|---|
| **provider** | le lecteur d'un format de spécification ; MORPHEUS en embarque deux, OpenSpec et Structured Markdown |
| **plugin de provider** | un provider livré à part, dans un fichier JAR, pour lire un autre format |
| **probe** | l'essai d'un plugin sur un workspace pour savoir s'il sait le lire ; il exécute le code du plugin |
| **enregistrer** un projet | dire à MORPHEUS quel dossier lire ; rien n'est encore publié |
| **synchroniser** (*sync*) | relire les spécifications d'un projet et publier le résultat |
| **snapshot** | l'image complète des spécifications d'un projet à un moment donné |
| **`ACTIVE`** | le snapshot en service, celui que lisent les commandes |
| **fraîcheur** (*freshness*) | ce qui dit si le dernier snapshot est encore récent |
| **identifiant** (`projectId`, `changeId`…) | le nom technique et stable que MORPHEUS donne à un projet ou à une entité |
| **provenance** | le fichier et la source d'où vient une information |
| **composition** | la réunion de plusieurs providers dans un même projet |
| **conflit** | deux sources qui se contredisent ; MORPHEUS montre les deux |
| **priorité** (*precedence*) | l'ordre qui dit quelle source est retenue quand plusieurs décrivent la même chose |
| **traçabilité** | les liens entre exigences, changements, décisions, contraintes et tâches |
| **`UNKNOWN`** | l'information manque ; ce n'est ni un succès ni un échec |
| **`UNAVAILABLE`** | un service optionnel n'a pas répondu |

## Interroger et gouverner

| Terme | Sens |
|---|---|
| **portfolio** | un groupe de projets interrogés ensemble |
| **Query DSL** | le petit langage de filtre de `query`, `views` et `export` |
| **vue enregistrée** (*saved view*) | une requête gardée sous un nom et rejouée à chaque appel |
| **scope** | ce sur quoi porte une requête ou une règle : un projet ou un portfolio |
| **Policy Pack** | un ensemble de règles de gouvernance, avec ses versions |
| **override** | une exception déclarée à une règle, pour un projet ou un portfolio |
| **dry-run** | une évaluation à blanc, qui ne modifie rien |
| **révision attendue** (*expected revision*) | le numéro que l'on croit être le dernier ; s'il ne l'est plus, l'écriture est refusée (contrôle appelé *CAS*) |
| **clé d'idempotence** | un nom donné à une écriture pour que la répéter ne l'applique pas deux fois |
| **preuve** (*evidence*) | un fait fourni à l'analyse assistée, auquel ses réponses renvoient |

## Se connecter

| Terme | Sens |
|---|---|
| **CLI** | la commande `morpheus`, dans un terminal |
| **MCP** | le protocole par lequel un assistant IA appelle les outils de MORPHEUS |
| **STDIO** | l'échange par l'entrée et la sortie du programme, sans réseau |
| **boucle locale** (*loopback*) | l'adresse `127.0.0.1`, joignable depuis la machine seulement |
| **capacité locale** | le secret que l'API locale crée à chaque démarrage et que ses clients doivent présenter |
| **serveur distant** (*remote*) | le mode HTTPS destiné à une équipe, qui ne démarre que sur demande |
| **principal** | le nom d'une identité autorisée sur le serveur distant |
| **`READ`, `WRITE`, `ADMIN`** | les trois rôles du serveur distant, du plus limité au plus étendu |
| **`WRITE_CHANGE`** | le droit de modifier l'état d'un changement, distinct du droit de le lire |
| **MINOS, NEXUS, JARVIS** | trois outils séparés et optionnels : connaissance du code, contexte technique, enchaînement des actions |
