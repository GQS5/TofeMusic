/**
 * The public TofeMusic developer API, version 1.
 *
 * <p>Start at {@link com.tofemusic.api.v1.TofeMusicProvider}, which TofeMusic
 * registers with Bukkit's {@code ServicesManager}. Mode-specific services live
 * in {@link com.tofemusic.api.v1.individual}, {@link com.tofemusic.api.v1.group}
 * and {@link com.tofemusic.api.v1.defaultmusic}.</p>
 *
 * <p>This package and its sub-packages depend on the JDK only. Every data type
 * is an immutable record or enum, every collection returned is unmodifiable,
 * and no live Bukkit object (Player, World, Location) is ever passed in or out:
 * players and worlds are identified by UUID.</p>
 *
 * <p>Contract documents: {@code docs/API.md}, {@code docs/API_THREAD_SAFETY.md},
 * {@code docs/API_VERSIONING.md}.</p>
 */
package com.tofemusic.api.v1;
