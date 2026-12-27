# Plugins de provider MORPHEUS

Statut : **M22 livré et intégré** — ce document décrit le comportement actuel ; la preuve de qualification du jalon reste `docs/project/validation/VALIDATION_M22.md` (historique).

## Modèle de confiance

```text
plugin discovery != plugin activation
provider metadata != executable trust
classloader isolation != security sandbox
```

`discover` lit uniquement les métadonnées de JAR non symboliques. Il n'active jamais du code tiers.

`probe` exécute du code tiers. MORPHEUS exige un SHA-256 de confiance avant toute activation. Le JAR épinglé est copié dans un staging privé, vérifié, puis seule cette copie est chargée.

## CLI

```text
provider-plugins discover --directory <path>
provider-plugins probe --directory <path> --plugin <id> --workspace <path> --sha256 <64-hex>
```

Un probe non épinglé échoue avant tout classloading.

Côté serveur remote, le répertoire de plugins vient de la configuration de lancement du serveur, jamais du client :
voir l'ordre de résolution dans [TEAM_REMOTE_SERVER.md](TEAM_REMOTE_SERVER.md) (`--provider-plugin-dir`,
`MORPHEUS_SERVER_PROVIDER_PLUGIN_DIR`).

## MCP

Le serveur MCP ne propose aucun outil de plugin : ni le probe, qui exécute du code tiers, ni la découverte de
métadonnées. Un assistant branché sur le serveur MCP ne peut ni choisir un répertoire de plugins ni lancer un plugin ;
la découverte et le probe passent par la CLI et, côté serveur remote, par l'API HTTP décrite ci-dessous.

## HTTP

L'API HTTP locale n'exécute jamais un provider plugin : elle répond `404` à une demande de probe. La découverte de métadonnées reste disponible en `GET /api/v1/provider-plugins/discover`.

Le probe HTTP n'existe que sur le serveur distant : `POST /api/v1/provider-plugins/probe`, authentification Bearer, rôle `ADMIN`, répertoire de plugins configuré côté serveur, workspace limité par `AllowedWorkspaceRoots` et SHA-256 obligatoire. Le proxy distant conserve la méthode `POST` jusqu'à l'API loopback interne.

## Règle opérationnelle

Ne considérez jamais un JAR découvert comme approuvé. L'activation nécessite une empreinte obtenue depuis une source de confiance.
