package com.icy.soup.profile;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Pre-rendered Montserrat glyphs. Java's own font code needs system font libraries that most
 * Minecraft Docker images don't have, so the panel never touches it.
 */
final class PanelFont {

    static final class Face {
        int capHeight;
        final int[] advance = new int[95];
        final int[] x = new int[95];
        final int[] y = new int[95];
        final int[] w = new int[95];
        final int[] h = new int[95];
        final byte[][] alpha = new byte[95][];

        int width(String s) {
            int n = 0;
            for (int i = 0; i < s.length(); i++) n += advance[index(s.charAt(i))];
            return n;
        }

        static int index(char c) {
            return c < 32 || c > 126 ? '?' - 32 : c - 32;
        }
    }

    private final Map<String, Face> faces = new HashMap<>();

    PanelFont(InputStream raw) throws IOException {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(raw))) {
            int count = in.readUnsignedByte();
            for (int f = 0; f < count; f++) {
                byte[] name = new byte[in.readUnsignedByte()];
                in.readFully(name);
                Face face = new Face();
                face.capHeight = in.readShort();
                for (int i = 0; i < 95; i++) {
                    face.advance[i] = in.readShort();
                    face.x[i] = in.readShort();
                    face.y[i] = in.readShort();
                    face.w[i] = in.readUnsignedByte();
                    face.h[i] = in.readUnsignedByte();
                    face.alpha[i] = new byte[face.w[i] * face.h[i]];
                    in.readFully(face.alpha[i]);
                }
                faces.put(new String(name, "US-ASCII"), face);
            }
        }
    }

    Face get(String name) {
        return faces.get(name);
    }
}
