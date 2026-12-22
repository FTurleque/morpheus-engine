/// <reference path="../rules.d.ts" />

// Règles d'ADR-0185 : l'ajout au PATH est un choix de l'utilisateur, l'image portable vérifie les classes du launcher
// unique, et MORPHEUS ne publie aucune image de conteneur.

export default {
  rules: {
    "path-task-is-opt-in": {
      description: "La tâche addtopath de l'installeur est décochée par défaut",
      severity: "error",
      async check(ctx) {
        const file = "distribution/windows/MORPHEUS.iss";
        const pattern = /^Name:\s*"addtopath";.*Flags:\s*unchecked/m;
        if (!pattern.test(await ctx.readFile(file))) {
          ctx.report.violation({
            message: "La tâche addtopath n'est plus décochée par défaut",
            file,
            fix: "Rétablir Flags: unchecked (ADR-0185).",
          });
        }
      },
    },

    "portable-image-checks-launcher-classes": {
      description: "Les deux scripts vérifient MorpheusMcpServer et MorpheusHttpServer",
      severity: "error",
      async check(ctx) {
        const required = ["com/morpheus/mcp/server/MorpheusMcpServer.class", "com/morpheus/api/local/MorpheusHttpServer.class"];
        for (const file of ["distribution/build-portable.ps1", "distribution/build-portable.sh"]) {
          const script = await ctx.readFile(file);
          for (const entry of required.filter((name) => !script.includes(name))) {
            ctx.report.violation({
              message: `${file} ne vérifie plus ${entry} dans le JAR du launcher.`,
              file,
              fix: "Rétablir la classe dans la liste des entrées exigées (ADR-0185).",
            });
          }
        }
      },
    },

    "no-container-image-definition": {
      description: "Aucun Dockerfile ni fichier compose dans le dépôt",
      severity: "error",
      async check(ctx) {
        const files = [
          ...(await ctx.glob("**/Dockerfile*")),
          ...(await ctx.glob("**/*compose*.y*ml")),
        ];
        for (const file of files.sort()) {
          ctx.report.violation({
            message: `${file} définit une image ou un déploiement de conteneur.`,
            file,
            fix: "Retirer le fichier : la distribution est native, sans image Docker (ADR-0185).",
          });
        }
      },
    },

    "no-container-build-in-pipelines": {
      description: "Ni workflow ni script de distribution ne construit d'image Docker",
      severity: "error",
      async check(ctx) {
        const pattern = /docker\s+(build|push|buildx)|uses:\s*docker\//i;
        const scope = "{.github/workflows/*.yml,distribution/**/*}";
        for (const match of await ctx.grepFiles(pattern, scope)) {
          ctx.report.violation({
            message: `Construction ou publication d'image Docker : ${match.content.trim()}`,
            file: match.file,
            line: match.line,
            fix: "Retirer l'étape : la distribution est native (ADR-0185).",
          });
        }
      },
    },
  },
} satisfies RuleSet;
