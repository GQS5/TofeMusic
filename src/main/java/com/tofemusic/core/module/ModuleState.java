package com.tofemusic.core.module;

/**
 * Lifecycle state of one module.
 *
 * <pre>
 *   register ──▶ LOADED ──enable──▶ ENABLED ──disable──▶ DISABLED
 *                   ▲                  │                   │
 *                   │                  │ failure           │ enable
 *                   │                  ▼                   │
 *                   └── shutdown ── FAILED ◀───────────────┘
 * </pre>
 *
 * {@code LOADED} = registered, never active. {@code DISABLED} = was active and
 * released cleanly (or was never enabled after a shutdown). {@code FAILED} =
 * an error was recorded; the module was cleaned up and may be retried.
 */
public enum ModuleState {

    LOADED,
    ENABLED,
    DISABLED,
    FAILED;

    public boolean isActive() {
        return this == ENABLED;
    }
}
