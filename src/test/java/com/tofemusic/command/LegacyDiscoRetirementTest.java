package com.tofemusic.command;

import com.tofemusic.messages.Messages;
import com.tofemusic.modules.group.RegionMovementListener;
import org.bukkit.command.CommandSender;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R-02 regression: the legacy Music Disco is gone. Exactly one region system
 * (the Group module's movement listener) reacts to player movement, and
 * {@code /musicdisco} is a stateless pointer to {@code /music disco}.
 */
class LegacyDiscoRetirementTest {

    @Test
    void theLegacyDiscoClassesNoLongerExist() {
        for (String name : List.of("DiscoManager", "DiscoStore", "DiscoCommand", "DiscoRegion")) {
            assertThrows(ClassNotFoundException.class,
                    () -> Class.forName("com.tofemusic.disco." + name, false, getClass().getClassLoader()));
        }
    }

    @Test
    void onlyTheGroupModuleTracksRegionMovement() throws IOException, URISyntaxException {
        Path classes = Path.of(RegionMovementListener.class.getProtectionDomain().getCodeSource()
                .getLocation().toURI());
        Set<String> movementHandlers = new TreeSet<>();
        List<String> unloadable = new ArrayList<>();
        try (Stream<Path> files = Files.walk(classes)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".class")).toList()) {
                String name = classes.relativize(file).toString().replace('\\', '/')
                        .replace('/', '.').replaceAll("\\.class$", "");
                Class<?> type;
                try {
                    type = Class.forName(name, false, getClass().getClassLoader());
                    for (Method method : type.getDeclaredMethods()) {
                        if (!method.isAnnotationPresent(EventHandler.class) || method.getParameterCount() != 1) {
                            continue;
                        }
                        Class<?> event = method.getParameterTypes()[0];
                        if (PlayerMoveEvent.class.isAssignableFrom(event)
                                || PlayerTeleportEvent.class.isAssignableFrom(event)) {
                            movementHandlers.add(type.getName());
                        }
                    }
                } catch (LinkageError | ClassNotFoundException e) {
                    unloadable.add(name);
                }
            }
        }
        assertEquals(List.of(), unloadable, "every main class must be inspectable");
        assertEquals(Set.of(RegionMovementListener.class.getName()), movementHandlers);
    }

    @Test
    void musicdiscoOnlyPointsToTheGroupCommand() {
        List<String> sent = new ArrayList<>();
        CommandSender sender = (CommandSender) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{CommandSender.class}, (proxy, method, args) -> {
                    if (method.getName().equals("sendMessage") && args != null && args[0] instanceof String text) {
                        sent.add(text);
                    }
                    return method.getReturnType() == boolean.class ? Boolean.TRUE : null;
                });
        Messages messages = Messages.defaults();

        boolean[] groupEnabled = {true};
        LegacyDiscoCommand command = new LegacyDiscoCommand(messages, () -> groupEnabled[0]);
        assertTrue(command.onCommand(sender, null, "musicdisco", new String[]{"create", "hall"}));
        groupEnabled[0] = false;
        assertTrue(command.onCommand(sender, null, "musicdisco", new String[0]));

        assertEquals(2, sent.size());
        assertTrue(sent.get(0).contains("/music disco"), sent.get(0));
        assertTrue(sent.get(1).contains("not enabled"), sent.get(1));
        assertEquals(List.of(), command.onTabComplete(sender, null, "musicdisco", new String[]{""}));
    }

    @Test
    void noMessageAdvertisesTheRetiredCommandUsage() throws IOException {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("messages.yml")) {
            String yaml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertFalse(yaml.contains("/musicdisco <"), "messages still advertise /musicdisco usage");
            assertFalse(yaml.contains("/musicdisco pos"), "messages still advertise /musicdisco usage");
        }
    }
}
