package com.tofemusic.test;

import com.tofemusic.engine.sound.NotePlayer;
import com.tofemusic.model.Layer;
import com.tofemusic.model.Note;
import com.tofemusic.model.Song;
import com.tofemusic.model.SongMetadata;
import com.tofemusic.model.TempoMap;
import com.tofemusic.platform.PlatformScheduler;
import org.bukkit.entity.Entity;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class TestSongs {

    private TestSongs() {
    }

    public static Song syntheticSong(String id, int lengthTicks, double tempo) {
        return syntheticSong(id, lengthTicks, tempo, false, 0, 0);
    }

    public static Song syntheticSong(String id, int lengthTicks, double tempo,
                                     boolean loop, int maxLoopCount, int loopStartTick) {
        List<Note> notes = new ArrayList<>();
        for (int t = 0; t < lengthTicks; t++) {
            notes.add(new Note(0, 45, 0, 1.0f, 0.0f, t));
        }
        Layer layer = new Layer("melody", 1.0f, 0.0f, notes);
        SongMetadata meta = new SongMetadata("test", "smoke", "", "", tempo, 4, loop, maxLoopCount, loopStartTick, 5);
        return new Song(id, meta, TempoMap.constant(tempo), lengthTicks, List.of(layer), List.of());
    }

    public static final class FakePlatform implements PlatformScheduler {

        public volatile Runnable repeating;

        @Override
        public Task runRepeating(Runnable task, long periodTicks) {
            this.repeating = task;
            return () -> {
            };
        }

        @Override
        public void runOnMain(Runnable task) {
            task.run();
        }

        @Override
        public void runOnEntity(Entity entity, Runnable task) {
            task.run();
        }
    }

    public static final class CountingNotePlayer implements NotePlayer {

        public final Map<UUID, Integer> count = new HashMap<>();
        public final List<Note> lastBatch = new ArrayList<>();
        public final List<Note> allNotes = new ArrayList<>();
        public final List<UUID> cancelled = new ArrayList<>();

        @Override
        public void playBatch(UUID playerId, List<Note> notes) {
            count.merge(playerId, notes.size(), Integer::sum);
            lastBatch.clear();
            lastBatch.addAll(notes);
            allNotes.addAll(notes);
        }

        @Override
        public void cancel(UUID playerId) {
            cancelled.add(playerId);
        }
    }

    public record NbsSpec(int lengthTicks, int layerCount, double tempo, String name, String author,
                          String originalAuthor, String description,
                          boolean loop, int maxLoopCount, int loopStartTick,
                          List<int[]> notes) {

        public NbsSpec {
            notes = List.copyOf(notes);
        }
    }

    public static void writeNbs(OutputStream out, NbsSpec spec) throws IOException {
        writeByte(out, 0);
        writeByte(out, 0);
        writeByte(out, 5);
        writeByte(out, 16);
        writeShort(out, spec.lengthTicks);
        writeShort(out, spec.layerCount);
        writeString(out, spec.name);
        writeString(out, spec.author);
        writeString(out, spec.originalAuthor());
        writeString(out, spec.description());
        writeShort(out, (int) Math.round(spec.tempo * 100));
        writeByte(out, 0);
        writeByte(out, 0);
        writeByte(out, 4);
        writeInt(out, 0);
        writeInt(out, 0);
        writeInt(out, 0);
        writeInt(out, 0);
        writeInt(out, 0);
        writeString(out, "");
        writeByte(out, spec.loop ? 1 : 0);
        writeByte(out, spec.maxLoopCount);
        writeShort(out, spec.loopStartTick);

        List<int[]> sorted = new ArrayList<>(spec.notes);
        sorted.sort(Comparator.comparingInt(n -> n[0]));
        int previousTick = -1;
        int i = 0;
        while (i < sorted.size()) {
            int tick = sorted.get(i)[0];
            writeShort(out, tick - previousTick);
            previousTick = tick;
            int previousLayer = -1;
            while (i < sorted.size() && sorted.get(i)[0] == tick) {
                int layer = sorted.get(i)[1];
                writeShort(out, layer - previousLayer);
                previousLayer = layer;
                writeByte(out, sorted.get(i)[2]);
                writeByte(out, sorted.get(i)[3]);
                writeByte(out, 100);
                writeByte(out, 100);
                writeShort(out, 0);
                i++;
            }
            writeShort(out, 0);
        }
        writeShort(out, 0);

        for (int l = 0; l < spec.layerCount; l++) {
            writeString(out, "layer " + l);
            writeByte(out, 0);
            writeByte(out, 100);
            writeByte(out, 100);
        }

        writeByte(out, 0);
        out.flush();
    }

    private static void writeByte(OutputStream out, int value) throws IOException {
        out.write(value & 0xFF);
    }

    private static void writeShort(OutputStream out, int value) throws IOException {
        out.write(value & 0xFF);
        out.write((value >>> 8) & 0xFF);
    }

    private static void writeInt(OutputStream out, int value) throws IOException {
        out.write(value & 0xFF);
        out.write((value >>> 8) & 0xFF);
        out.write((value >>> 16) & 0xFF);
        out.write((value >>> 24) & 0xFF);
    }

    private static void writeString(OutputStream out, String value) throws IOException {
        byte[] bytes = value == null ? new byte[0] : value.getBytes(StandardCharsets.UTF_8);
        writeInt(out, bytes.length);
        out.write(bytes);
    }
}
