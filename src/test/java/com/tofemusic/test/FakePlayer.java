package com.tofemusic.test;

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
    private final List<String> messages = new ArrayList<>();
    private final Player proxy;
    private boolean closed;

    private FakePlayer(UUID id) {
        this.id = id;
        this.proxy = (Player) Proxy.newProxyInstance(
                Player.class.getClassLoader(),
                new Class<?>[]{Player.class},
                handler());
    }

    public static FakePlayer of() {
        return new FakePlayer(UUID.randomUUID());
    }

    public static FakePlayer of(UUID id) {
        return new FakePlayer(id);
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
                case "isOnline":
                    return true;
                case "hasPermission":
                    return true;
                case "getName":
                    return "TestPlayer";
                case "sendMessage":
                    if (args != null && args.length == 1 && args[0] instanceof String text) {
                        messages.add(text);
                    }
                    return null;
                case "closeInventory":
                    closed = true;
                    return null;
                default:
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
                    if (returnType == void.class) {
                        return null;
                    }
                    return null;
            }
        };
    }
}
