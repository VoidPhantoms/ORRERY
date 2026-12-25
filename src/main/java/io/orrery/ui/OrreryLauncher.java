package io.orrery.ui;

import javafx.application.Application;

/**
 * Classpath-safe entry point for the non-modular, shaded desktop distribution.
 *
 * JavaFX's launcher expects a main class that does not itself extend
 * {@link Application}. The application lifecycle remains in OrreryApp.
 */
public final class OrreryLauncher {
    private OrreryLauncher() {
    }

    public static void main(String[] args) {
        Application.launch(OrreryApp.class, args);
    }
}
