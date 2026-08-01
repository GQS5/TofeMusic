package com.tofemusic.parser.nbs;

import com.tofemusic.model.Instrument;
import com.tofemusic.model.Layer;
import com.tofemusic.model.Note;
import com.tofemusic.model.Song;
import com.tofemusic.model.SongMetadata;
import com.tofemusic.model.TempoMap;
import com.tofemusic.parser.ParserException;
import com.tofemusic.parser.ParserLimits;
import com.tofemusic.parser.SongParser;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class NbsSongParser implements SongParser {

    private static final int MIN_VERSION = 1;
    private static final int MAX_VERSION = 5;
    private static final int VANILLA_CENTER_KEY = 45;

    private final ParserLimits limits;

    public NbsSongParser() {
        this(ParserLimits.DEFAULT);
    }

    public NbsSongParser(ParserLimits limits) {
        this.limits = limits == null ? ParserLimits.DEFAULT : limits;
    }

    @Override
    public String format() {
        return "nbs";
    }

    @Override
    public Set<String> extensions() {
        return Set.of("nbs");
    }

    @Override
    public Song parse(String songId, InputStream input) throws ParserException {
        try (NbsBinaryReader in = new NbsBinaryReader(new LimitedInputStream(input, limits.maxFileBytes()))) {
            Header header = readHeader(in);
            List<List<RawNote>> rawNotes = readNotes(in, header.version());
            List<LayerMeta> layerMeta = readLayers(in, header.layerCount(), header.version());
            Map<Integer, Instrument> customInstruments = readCustomInstruments(in, header.defaultInstruments());
            return buildSong(songId, header, rawNotes, layerMeta, customInstruments);
        } catch (IOException e) {
            throw new ParserException("Failed to read NBS data for song '" + songId + "': " + e.getMessage(), e);
        }
    }

    private Header readHeader(NbsBinaryReader in) throws IOException {
        int first = in.readUnsignedShort();
        if (first != 0) {
            throw new IOException("classic (v0) files are not supported");
        }
        int version = in.readUnsignedByte();
        if (version < MIN_VERSION || version > MAX_VERSION) {
            throw new IOException("unsupported NBS version: " + version);
        }
        int defaultInstruments = in.readUnsignedByte();
        int songLength = version >= 3 ? in.readUnsignedShort() : 0;
        int layerCount = in.readUnsignedShort();
        if (layerCount > limits.maxLayers()) {
            throw new IOException("layer count " + layerCount + " exceeds limit " + limits.maxLayers());
        }
        String name = in.readString();
        String author = in.readString();
        String originalAuthor = in.readString();
        String description = in.readString();
        int tempoX100 = in.readUnsignedShort();
        in.readUnsignedByte();
        in.readUnsignedByte();
        int timeSignature = in.readUnsignedByte();
        in.readInt();
        in.readInt();
        in.readInt();
        in.readInt();
        in.readInt();
        in.readString();
        boolean loop = version >= 4 && in.readUnsignedByte() != 0;
        int maxLoopCount = version >= 4 ? in.readUnsignedByte() : 0;
        int loopStartTick = version >= 4 ? in.readUnsignedShort() : 0;
        double tempo = tempoX100 > 0 ? tempoX100 / 100.0 : 10.0;
        return new Header(version, defaultInstruments, songLength, layerCount, name, author, originalAuthor,
                description, tempo, timeSignature, loop, maxLoopCount, loopStartTick);
    }

    private List<List<RawNote>> readNotes(NbsBinaryReader in, int version) throws IOException {
        List<List<RawNote>> notesByLayer = new ArrayList<>();
        int tick = -1;
        int totalNotes = 0;
        while (true) {
            int tickJumps = in.readUnsignedShort();
            if (tickJumps == 0) {
                break;
            }
            tick += tickJumps;
            if (tick > limits.maxTicks()) {
                throw new IOException("song exceeds maximum length of " + limits.maxTicks() + " ticks");
            }
            int layer = -1;
            while (true) {
                int layerJumps = in.readUnsignedShort();
                if (layerJumps == 0) {
                    break;
                }
                layer += layerJumps;
                if (layer >= limits.maxLayers()) {
                    throw new IOException("note references layer " + layer + " beyond limit " + limits.maxLayers());
                }
                int instrument = in.readUnsignedByte();
                int key = in.readUnsignedByte();
                int velocity = version >= 4 ? in.readUnsignedByte() : 100;
                int panning = version >= 4 ? in.readUnsignedByte() : 100;
                int pitch = version >= 4 ? in.readSignedShort() : 0;
                while (notesByLayer.size() <= layer) {
                    notesByLayer.add(new ArrayList<>());
                }
                notesByLayer.get(layer).add(new RawNote(tick, instrument, key, velocity, panning, pitch));
                if (++totalNotes > limits.maxNotes()) {
                    throw new IOException("song exceeds maximum note count of " + limits.maxNotes());
                }
            }
        }
        return notesByLayer;
    }

    private List<LayerMeta> readLayers(NbsBinaryReader in, int layerCount, int version) throws IOException {
        List<LayerMeta> layers = new ArrayList<>(Math.max(0, layerCount));
        for (int i = 0; i < layerCount; i++) {
            String name = in.readString();
            if (version >= 4) {
                in.readUnsignedByte();
            }
            int volume = in.readUnsignedByte();
            int stereo = version >= 2 ? in.readUnsignedByte() : 100;
            layers.add(new LayerMeta(name, volume, stereo));
        }
        return layers;
    }

    private Map<Integer, Instrument> readCustomInstruments(NbsBinaryReader in, int defaultInstruments) throws IOException {
        int count = in.readUnsignedByte();
        Map<Integer, Instrument> instruments = new HashMap<>(count);
        for (int i = 0; i < count; i++) {
            String name = in.readString();
            String soundFile = in.readString();
            int key = in.readUnsignedByte();
            in.readUnsignedByte();
            instruments.put(defaultInstruments + i, new Instrument(defaultInstruments + i, name, soundFile, key));
        }
        return instruments;
    }

    private Song buildSong(String songId, Header header, List<List<RawNote>> rawNotes,
                           List<LayerMeta> layerMeta, Map<Integer, Instrument> customInstruments) {
        int maxTick = 0;
        for (List<RawNote> notes : rawNotes) {
            for (RawNote note : notes) {
                maxTick = Math.max(maxTick, note.tick());
            }
        }
        int lengthTicks = Math.max(header.songLength(), maxTick + 1);
        if (lengthTicks <= 0) {
            lengthTicks = 1;
        }

        List<Layer> layers = new ArrayList<>(rawNotes.size());
        for (int i = 0; i < rawNotes.size(); i++) {
            List<RawNote> raw = rawNotes.get(i);
            LayerMeta meta = i < layerMeta.size() ? layerMeta.get(i) : LayerMeta.DEFAULT;
            List<Note> notes = new ArrayList<>(raw.size());
            for (RawNote rawNote : raw) {
                float volume = clamp01((meta.volume() * rawNote.velocity()) / 10000.0f);
                float panning = computePanning(meta.stereo(), rawNote.panning());
                int key = resolveKey(rawNote, customInstruments);
                notes.add(new Note(rawNote.instrument(), key, rawNote.pitch(), volume, panning, rawNote.tick()));
            }
            notes.sort(Comparator.comparingInt(Note::tick));
            layers.add(new Layer(meta.name(), clamp01(meta.volume() / 100.0f), computePanning(meta.stereo(), 100), notes));
        }

        SongMetadata metadata = new SongMetadata(header.name(), header.author(), header.originalAuthor(),
                header.description(), header.tempo(), header.timeSignature(), header.loop(),
                header.maxLoopCount(), header.loopStartTick(), header.version());
        TempoMap tempoMap = TempoMap.constant(header.tempo());
        return new Song(songId, metadata, tempoMap, lengthTicks, layers, List.copyOf(customInstruments.values()));
    }

    private int resolveKey(RawNote note, Map<Integer, Instrument> customInstruments) {
        Instrument custom = customInstruments.get(note.instrument());
        int baseKey = custom != null ? custom.baseKey() : VANILLA_CENTER_KEY;
        return note.key() + baseKey - VANILLA_CENTER_KEY;
    }

    private float computePanning(int layerStereo, int notePanning) {
        int effective = layerStereo == 100 ? notePanning : (layerStereo + notePanning) / 2;
        return (effective - 100) / 100.0f;
    }

    private float clamp01(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    private record Header(int version, int defaultInstruments, int songLength, int layerCount, String name,
                          String author, String originalAuthor, String description, double tempo, int timeSignature,
                          boolean loop, int maxLoopCount, int loopStartTick) {
    }

    private record RawNote(int tick, int instrument, int key, int velocity, int panning, int pitch) {
    }

    private record LayerMeta(String name, int volume, int stereo) {

        static final LayerMeta DEFAULT = new LayerMeta("", 100, 100);
    }
}
