package com.tofemusic.parser;

import com.tofemusic.model.Song;

import java.io.InputStream;
import java.util.Set;

public interface SongParser {

    String format();

    Set<String> extensions();

    Song parse(String songId, InputStream input) throws ParserException;
}
