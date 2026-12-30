# Feuille de route — MORPHEUS

Mise à jour : 30 décembre 2026 · Version publiée : 1.2.5 (26 décembre 2026) · Version en préparation : 1.2.6

## En bref

- **But** : suivre les exigences d'un projet, leurs changements et leurs preuves, sur le poste, et y répondre par ligne de commande, API ou assistant IA.
- **Où on en est** : huit étapes sur dix sont livrées. La 1.2.5 rend l'application utilisable dès la première heure.
- **Prochaine étape** : relire les réponses enregistrées de MINOS et de NEXUS, puis fermer leur issue.
- **Ce qui bloque** : rien n'empêche de travailler. La suite du produit attend un choix du propriétaire.

## Vue d'ensemble

| Étape | Ce qu'elle apporte | État | Avancement |
|---|---|---|---|
| 1. Lire et suivre les exigences (C0 à M6) | Exigences importées, versionnées et comparées | Livré | |
| 2. Relier et analyser (M7 à M14) | Liens, impact, qualité et cycle de vie des changements | Livré | |
| 3. Première version (M15 à M20) | Installation, sauvegarde, performance, version 1.0.0 | Livré | |
| 4. Extensions et portefeuilles (M21 à M25) | Fournisseurs externes, plusieurs projets, requêtes, règles | Livré | |
| 5. Équipe et assistants IA (M26 à M28) | Serveur partagé, raisonnement assisté, connexion aux clients MCP | Livré | |
| 6. Durcissement (1.2.1 et 1.2.4) | Dépôt, sécurité et documentation consolidés | Livré | |
| 7. Premier contact (1.2.5) | Trouver, comprendre et être aidé sans connaître l'outil | Livré | 14 / 14 |
| 8. Entretien des contrôles | Essais avec de vraies réponses | En cours | 0 / 1 |
| 9. Analyser un changement par l'API HTTP (1.2.6) | La même analyse que par un assistant, pour un serveur d'équipe | Livré | 1 / 1 |
| 10. Prochain jalon | La suite du produit | À décider | |

L'avancement compte les changements OpenSpec archivés (étapes 7 et 9) et les issues fermées (étape 8).

```mermaid
flowchart LR
    acquis["Étapes 1 à 7<br/>Livrées"] --> entretien["Étape 8 : entretien des contrôles<br/>En cours"]
    acquis --> analyse["Étape 9 : analyse par l'API HTTP<br/>Livrée"]
    acquis --> suite["Étape 10 : prochain jalon<br/>À décider"]
    choix(["Décision n° 1"]) --> suite
    essais(["Relecture<br/>des enregistrements"]) --> entretien
```

## Prochaines actions

| Ordre | Action | Qui | Étape |
|---|---|---|---|
| 1 | Choisir le sujet du prochain jalon | Propriétaire | 10 |
| 2 | Relire les réponses enregistrées de MINOS et de NEXUS, puis fermer l'issue #419 | Propriétaire | 8 |
| 3 | Trancher la signature de l'installateur Windows | Propriétaire | 10 |

## Étapes en détail

Les étapes livrées sont repliées : un clic sur leur titre les ouvre.

<details>
<summary><strong>1. Lire et suivre les exigences (C0 à M6) — Livré</strong></summary>

**Pourquoi** : une exigence écrite dans un fichier se perd si personne ne suit ses versions.

- Import des exigences écrites avec OpenSpec ou en Markdown.
- Conservation locale dans une base SQLite.
- Historique des versions et comparaison entre deux états.

**Détail** : [démarrage rapide](../../user/QUICKSTART.md), [plans par jalon](../roadmap/README.md).

</details>

<details>
<summary><strong>2. Relier et analyser (M7 à M14) — Livré</strong></summary>

**Pourquoi** : savoir quel code et quelles preuves répondent à une exigence.

- Liens entre exigences, code et tests, avec leur preuve.
- Analyse d'impact, rapport de qualité et cycle de vie d'un changement.
- Connexion facultative à MINOS et à NEXUS.

**Détail** : [commandes](../../user/CLI.md), [intégrations](../../user/INTEGRATIONS.md).

</details>

<details>
<summary><strong>3. Première version (M15 à M20) — Livré</strong></summary>

**Pourquoi** : passer d'un moteur de développement à un produit installable.

- Interface de commande complète, API locale et serveur MCP.
- Installation Windows et Linux, sauvegarde et restauration.
- Budgets de performance et procédure de publication.

**Détail** : [installation](../../user/INSTALLATION.md).

</details>

<details>
<summary><strong>4. Extensions et portefeuilles (M21 à M25) — Livré</strong></summary>

**Pourquoi** : brancher d'autres sources et suivre plusieurs projets ensemble.

- Fournisseurs externes, isolés et vérifiés par empreinte.
- Portefeuilles de projets, vues enregistrées, rapports et langage de requête.
- Règles de politique appliquées aux changements.

**Repères contrôlés par la CI** (valeurs tenues par la configuration des seuils) :

```text
aggregate line ratchet           >= 92.9%
aggregate branch ratchet         >= 81.4%
per-module line ratchet          >= 91.4%
per-module branch ratchet        >= 78.3%
Surefire written ratchet         >= 3801
Surefire generated ratchet       >= 1872
architecture ratchet             >= 1141
```

**Détail** : [fournisseurs](../../user/PROVIDER_PLUGINS.md), [portefeuilles](../../user/PORTFOLIOS.md), [requêtes et rapports](../../user/QUERY_VIEWS_REPORTING.md), [règles](../../user/POLICY_PACKS.md).

</details>

<details>
<summary><strong>5. Équipe et assistants IA (M26 à M28) — Livré</strong></summary>

**Pourquoi** : partager les exigences et les rendre lisibles par un assistant.

- Serveur d'équipe chiffré, avec des droits par rôle.
- Raisonnement assisté, facultatif, dont chaque proposition reste à valider.
- Configuration des clients MCP depuis l'application.

**Limite connue** : pas de connexion par annuaire d'entreprise.

**Détail** : [serveur d'équipe](../../user/TEAM_REMOTE_SERVER.md), [raisonnement assisté](../../user/ASSISTED_REASONING.md), [clients MCP](../../user/MCP_CLIENTS.md).

</details>

<details>
<summary><strong>6. Durcissement (1.2.1 et 1.2.4) — Livré</strong></summary>

**Pourquoi** : fermer les constats d'audit et rendre les publications vérifiables.

- Constats de l'audit d'octobre traités.
- Publications attestées et chaîne de fabrication contrôlée.
- Documentation et décisions rangées dans une structure unique.

**Détail** : [audits](../audits/README.md), [mise à jour vers 1.2.4](../../user/UPGRADE_1_2_4.md).

</details>

<details>
<summary><strong>7. Premier contact (1.2.5) — Livré</strong></summary>

**Pourquoi** : un nouvel utilisateur devait connaître des identifiants et des noms internes.

- Un assistant peut lister les projets, les synchroniser et lire la qualité ou l'impact d'un changement.
- La recherche lit aussi les scénarios, ignore les accents et classe par pertinence.
- Les exigences sans scénario sont signalées, et les changements archivés deviennent un historique.
- Chaque commande a son aide, et le projet est reconnu depuis le dossier courant.
- L'installateur est essayé avant de poser le tag d'une version.

**Détail** : [mise à jour vers 1.2.5](../../user/UPGRADE_1_2_5.md), [les quatorze changements](../history/ROADMAP_2026-12-27.md).

</details>

### 8. Entretien des contrôles — En cours

**Pourquoi** : un essai qui s'appuie sur des réponses inventées rassure à tort.

**Déjà en place** : un contrôle nocturne tombé sur une panne passagère connue est relancé une fois. L'alerte du premier essai part quand même ; un essai suivant réussi la clôt ([règle](../../developer/specifications/nightly-infrastructure-retry.md)).

Les tests relisent aussi de vraies réponses de MINOS et de NEXUS, prises sur un projet neutre ([contrat](../../developer/specifications/mcp-peer-response-contract.md)).

**Reste**

- [ ] Relire les réponses enregistrées, puis fermer l'issue #419

**Terminée quand** : l'issue est fermée, avec sa preuve.

**Dépend de** : la relecture du propriétaire.

**Détail** : [risques](../../architecture/risks/register.md).

<details>
<summary><strong>9. Analyser un changement par l'API HTTP (1.2.6) — Livré</strong></summary>

**Pourquoi** : un client du serveur d'équipe ne pouvait pas demander l'impact d'un changement en cours.

- L'API locale et le serveur d'équipe rendent la même analyse que la commande et que l'assistant.
- Le serveur d'équipe la réserve aux droits d'écriture.

**Détail** : [contrat](../../developer/specifications/http-change-analysis.md).

</details>

### 10. Prochain jalon — À décider

**Pourquoi** : aucun jalon n'est ouvert, et plusieurs sujets relevés attendent leur tour.

**Reste**

- [ ] Choisir le premier sujet parmi les améliorations et les idées ci-dessous
- [ ] Le spécifier dans OpenSpec avant de coder

**Terminée quand** : un changement est ouvert et daté.

**Dépend de** : décision n° 1.

**Détail** : [sujets relevés](../history/ROADMAP_2026-12-27.md).

## Décisions attendues

| N° | Décision du propriétaire | Ce qu'elle débloque | Sans réponse |
|---|---|---|---|
| 1 | Choisir le sujet du prochain jalon | L'étape 10 | L'application reste en entretien |
| 2 | Signer ou non l'installateur Windows, selon la licence ou le coût | Une installation sans avertissement | Windows continue d'afficher « éditeur inconnu » |

## Risques

| Risque | Effet possible | Ce qui est prévu |
|---|---|---|
| Données de failles non rafraîchies (RT-13) | Si leur service public s'arrête plus de trois jours, le contrôle refuse toute fusion | Risque accepté le 27 décembre 2026 ; clé à renouveler avant le 11 novembre 2027 |
| Installateur Windows non signé (RT-14) | Avertissement au lancement | Étude faite, décision n° 2 |
| Retour arrière après une migration (RT-02) | Une ancienne version ne relit pas la base | Sauvegarde avant toute mise à jour |
| Plusieurs écritures simultanées (RT-01) | Attente ou refus sur la base locale | Une écriture à la fois, refus explicite |
| Certificat de signature Windows expiré ou révoqué (RT-15) | La version suivante ne peut pas être publiée | Échec signalé avant toute publication ; échéance suivie par le propriétaire, une fois la signature en service |

## Hors périmètre

- Remplacer OpenSpec ou l'outil où s'écrivent les exigences.
- Décider à la place d'une personne : une proposition assistée reste à valider.
- Dépendre de Docker, d'un framework ou d'un service en ligne.
- Qualifier macOS, tant qu'aucune machine ne permet de l'essayer.

## Livré

| Date | Résultat |
|---|---|
| 26 décembre 2026 | Version 1.2.5 : premier contact |
| 25 décembre 2026 | Version 1.2.4 |
| 16 octobre 2026 | Version 1.2.1 |
| 30 juillet 2026 | Versions 1.1.0 et 1.2.0 |
| 27 juillet 2026 | Version 1.0.0 |

## Améliorations envisagées

Ce qui marche déjà et pourrait marcher mieux. Rien n'est engagé ni daté.

| Amélioration | Ce qu'elle change | Condition de départ | Origine |
|---|---|---|---|
| Essayer l'installateur publié | Preuve sur une machine propre, pas seulement en répétition | Machine ou runner dédié | [Projet](../history/ROADMAP_2026-12-27.md) |
| Signer l'installateur Windows | Plus d'avertissement au lancement | Décision n° 2 | [Projet](../research/signature-authenticode-gratuite-2026-10-30.md) |

## Idées de fonctionnalités

Ce que l'application ne fait pas encore. Une idée retenue devient une étape.

| Idée | Intérêt | Condition de départ | Origine |
|---|---|---|---|
| Relier une exigence au changement qui l'a créée | Savoir d'où vient une règle | Aucune : l'historique est livré | [Projet](../history/ROADMAP_2026-12-27.md) |
| Donner un nom court à un projet | Ne plus manipuler d'identifiant | Utilité à confirmer | [Projet](../history/ROADMAP_2026-12-27.md) |
| Connexion par annuaire d'entreprise | Réutiliser les comptes existants (RT-07) | Besoin réel d'une équipe | [Projet](../../architecture/risks/register.md) |
| Bilan périodique des exigences | Voir ce qui a été ajouté, modifié ou laissé sans preuve | Accord du propriétaire | Proposition |

**Origine** : « Projet » vient d'un document du dépôt ; « Proposition » est une suggestion de l'assistant, que le propriétaire n'a pas encore examinée.
