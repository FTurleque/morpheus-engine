package com.morpheus.application.security;

import java.nio.file.Path;

/** Child-process fixture that stages a JAR under a pin it does not have, prints the refusal, its cause and exits at once. */
public final class RefusedStagedCopy {
    private RefusedStagedCopy() {
    }

    public static void main(String[] args) {
        try {
            ExternalJarIntegrity.stageVerifiedCopy(Path.of(args[0]), "0".repeat(ExternalJarIntegrity.SHA256_HEX_LENGTH));
            System.out.println("staged");
        } catch (RuntimeException refused) {
            System.out.println(refused.getMessage());
            System.out.println("cause=" + refused.getCause());
            Runtime.getRuntime().halt(0);
        }
    }
}
