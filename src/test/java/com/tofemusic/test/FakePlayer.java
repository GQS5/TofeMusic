package com.tofemusic.test;

import org.bukkit.World;
import org.bukkit.entity.Player;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Minimal headless {@link Player} backed by a dynamic proxy, for controller
 * tests. Only the handful of methods the GUI controller touches are stubbed;
 * everything else returns benign defaults (null / 0 / false / empty). Sent
 * messages are recorded so tests can assert feedback.
 */
public final class FakePlayer {

    private final UUID id;
    private final UUID worldId;
    private final World world;
    private final List<String> messages = new ArrayList<>();
    private final Player proxy;
    private boolean closed;

    private FakePlayer(UUID id) {
        this(id, UUID.randomUUID());
    }

    private FakePlayer(UUID id, UUID worldId) {
        this.id = id;
        this.worldId = worldId;
        this.world = (World) Proxy.newProxyInstance(
                World.class.getClassLoader(),
                new Class<?>[]{World.class},
                (target, method, args) -> switch (method.getName()) {
                    case "getUID" -> worldId;
                    default -> defaultValue(method);
                });
        this.proxy = (Player) Proxy.newProxyInstance(
                Player.class.getClassLoader(),
                new Class<?>[]{Player.class},
                handler());
    }

    public UUID worldId() {
        return worldId;
    }

    public static FakePlayer of() {
        return new FakePlayer(UUID.randomUUID());
    }

    public static FakePlayer of(UUID id) {
        return new FakePlayer(id);
    }

    /** A fake player living in a chosen world UUID. */
    public static FakePlayer of(UUID id, UUID worldId) {
        return new FakePlayer(id, worldId);
    }

    public Player player() {
        return proxy;
    }

    public UUID id() {
        return id;
    }

    public List<String> sentMessages() {
        return messages;
    }

    /** True once {@code closeInventory()} was called on the proxy. */
    public boolean closed() {
        return closed;
    }

    private InvocationHandler handler() {
        return (target, method, args) -> {
            switch (method.getName()) {
                case "getUniqueId":
                    return id;
                case "getWorld":
                    return world;
                case "isOnline":
                    return true;
                case "hasPermission":
                    return true;
                case "getName":
                    return "TestPlayer";
                case "sendMessage":
                    if (args != null && args.length == 1 && args[0] instanceof String text) {
                        messages.add(text);
                    } else if (args != null && args.length == 1 && args[0] instanceof String[] lines) {
                        messages.addAll(List.of(lines));
                    }
                    return null;
                case "closeInventory":
                    closed = true;
                    return null;
                default:
                    return defaultValue(method);
            }
        };
    }

    private static Object defaultValue(Method method) {
        Class<?> returnType = method.getReturnType();
        if (returnType == boolean.class) {
            return false;
        }
        if (returnType == int.class || returnType == short.class
                || returnType == byte.class || returnType == long.class) {
            return 0;
        }
        if (returnType == double.class || returnType == float.class) {
            return 0.0;
        }
        return null;
    }
}
