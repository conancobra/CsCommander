package com.cscommander;

import javafx.application.Application;

/**
 * Stable entry point for packaged JavaFX applications.
 * The launcher itself deliberately does not extend Application.
 */
public final class Launcher {
    private Launcher() {
    }

    public static void main(String[] args) {
        Application.launch(CsCommanderApp.class, args);
    }
}
