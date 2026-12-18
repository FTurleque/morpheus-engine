package com.morpheus.sdk.provider.host;

import java.util.function.Supplier;

/**
 * The classpath a test hands the child JVM of a real probe.
 *
 * <p>Under Surefire the JVM's own {@code java.class.path} can shrink to the booter JAR, and the full test classpath is
 * in {@code surefire.test.class.path}. Main code never reads that property: the test passes it in.</p>
 */
final class ProbeTestClasspath {
    private ProbeTestClasspath() {
    }

    static Supplier<String> supplier() {
        return () -> {
            String surefire = System.getProperty("surefire.test.class.path");
            return surefire == null || surefire.isBlank() ? System.getProperty("java.class.path") : surefire;
        };
    }
}
