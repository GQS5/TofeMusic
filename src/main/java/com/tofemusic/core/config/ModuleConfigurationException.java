package com.tofemusic.core.config;

/**
 * An invalid core configuration (for example both music modes enabled). The
 * plugin must refuse to start with a clear message instead of picking a mode.
 */
public class ModuleConfigurationException extends Exception {

    public ModuleConfigurationException(String message) {
        super(message);
    }
}
