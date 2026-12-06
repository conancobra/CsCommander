package com.cscommander.cscommander;

import com.cscommander.CsCommanderApp;

import javafx.application.Application;

/**
 * Stable entry point for packaged JavaFX applications.
 * The launcher itself deliberately does not extend Application.
 */
public final class Main {
    private Main() {
    }

    public static void main(String[] args) {
        Application.launch(CsCommanderApp.class, args);
    }
}
