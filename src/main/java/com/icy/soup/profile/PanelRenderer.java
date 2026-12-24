package com.icy.soup.profile;

import java.util.List;

/** Draws the 5 x 3 map panel (640 x 384) into RGB pixels. */
final class PanelRenderer {

    static final int COLS = 5;
    static final int ROWS = 3;
    static final int W = COLS * 128;
    static final int H = ROWS * 128;

    /** Hover ids: -1 nothing, 0.. tabs, CLOSE the X. */
    static final int CLOSE = 100;

    private static final int TAB_X = 12;
    private static final int TAB_W = 148;
    private static final int TAB_Y = 74;
    private static final int TAB_H = 42;
    private static final int TAB_STEP = 49;
    private static final int CLOSE_X = W - 46;
    private static final int CLOSE_Y = 13;
    private static final int CLOSE_SIZE = 34;

    static final class Tab {
        final String icon;
        final String label;
        final String title;
        final String value;
        final String detail;

        Tab(String icon, String label, String title, String value, String detail) {
            this.icon = icon;
            this.label = label;
            this.title = title;
            this.value = value;
            this.detail = detail;
        }
    }

    static final class Theme {
        int header = 0x284351;
        int accent = 0x5CDBD5;
        int hover = 0x357D86;
        int background = 0x0D0D0D;
        int button = 0x232323;
    }

    private final PanelFont font;

    PanelRenderer(PanelFont font) {
        this.font = font;
    }

    /** What is under this pixel? */
    static int hit(double x, double y, int tabs) {
        if (x >= CLOSE_X && x < CLOSE_X + CLOSE_SIZE && y >= CLOSE_Y && y < CLOSE_Y + CLOSE_SIZE) return CLOSE;
        if (x < TAB_X || x >= TAB_X + TAB_W) return -1;
        for (int i = 0; i < tabs; i++) {
            int top = TAB_Y + i * TAB_STEP;
            if (y >= top && y < top + TAB_H) return i;
        }
        return -1;
    }

    int[] render(Theme t, String titleA, String titleB, String player, int[] face, List<Tab> tabs, int open, int hover) {
        int[] px = new int[W * H];
        rect(px, 0, 0, W, H, t.background);

        // header
        rect(px, 0, 0, W, 60, t.header);
        rect(px, 0, 60, W, 3, t.accent);
        icon(px, "soup", 14, 14, 2, 0xFFFFFF, t.accent);
        PanelFont.Face head = font.get("head");
        int x = 58;
        text(px, head, titleA, x, 30, 0xFFFFFF);
        text(px, head, titleB, x + head.width(titleA + " "), 30, t.accent);
        rect(px, CLOSE_X, CLOSE_Y, CLOSE_SIZE, CLOSE_SIZE, hover == CLOSE ? 0xB02E26 : t.background);
        icon(px, "close", CLOSE_X + 9, CLOSE_Y + 9, 2, 0xFFFFFF, 0);
        int faceX = CLOSE_X - 42;
        rect(px, faceX, CLOSE_Y + 1, 32, 32, t.background);
        if (face != null) for (int i = 0; i < 32 * 32; i++) px[(CLOSE_Y + 1 + i / 32) * W + faceX + i % 32] = face[(i / 32 / 4) * 8 + (i % 32) / 4];
        PanelFont.Face name = font.get("name");
        text(px, name, player, faceX - 12 - name.width(player), 30, 0xFFFFFF);

        // tabs
        PanelFont.Face label = font.get("tab");
        for (int i = 0; i < tabs.size(); i++) {
            Tab tab = tabs.get(i);
            int y = TAB_Y + i * TAB_STEP;
            boolean selected = i == open;
            rect(px, TAB_X, y, TAB_W, TAB_H, selected ? t.accent : hover == i ? t.hover : t.button);
            icon(px, tab.icon, TAB_X + 10, y + 13, 1, selected ? 0x000000 : t.accent, 0);
            text(px, label, tab.label, TAB_X + 34, y + TAB_H / 2, selected ? 0x000000 : 0xFFFFFF);
        }

        // content
        Tab tab = tabs.get(open);
        int left = TAB_X + TAB_W + 8;
        int centre = (left + W) / 2;
        icon(px, tab.icon, centre - 32, 92, 4, t.accent, 0);
        centred(px, font.get("title"), tab.title, centre, 186, t.accent);
        PanelFont.Face big = font.get("big");
        if (big.width(tab.value) > W - left - 20) big = font.get("mid");
        if (big.width(tab.value) > W - left - 20) big = font.get("small");
        centred(px, big, tab.value, centre, 236, 0xFFFFFF);
        PanelFont.Face sub = font.get("sub");
        String detail = tab.detail;
        while (sub.width(detail) > W - left - 20 && detail.length() > 4) detail = detail.substring(0, detail.length() - 4).trim() + "...";
        centred(px, sub, detail, centre, 282, 0xFFFFFF);
        int dots = centre - tabs.size() * 18 / 2;
        for (int i = 0; i < tabs.size(); i++) rect(px, dots + i * 18, 336, 14, 4, i == open ? t.accent : 0x4A4A4A);
        return px;
    }

    private static void rect(int[] px, int x, int y, int w, int h, int rgb) {
        for (int j = Math.max(0, y); j < Math.min(H, y + h); j++) {
            for (int i = Math.max(0, x); i < Math.min(W, x + w); i++) px[j * W + i] = rgb;
        }
    }

    private static void centred(int[] px, PanelFont.Face f, String s, int cx, int cy, int rgb) {
        text(px, f, s, cx - f.width(s) / 2, cy, rgb);
    }

    /** Capital letters are centred on cy. */
    private static void text(int[] px, PanelFont.Face f, String s, int x, int cy, int rgb) {
        int baseline = cy + f.capHeight / 2;
        for (int n = 0; n < s.length(); n++) {
            int c = PanelFont.Face.index(s.charAt(n));
            for (int j = 0; j < f.h[c]; j++) {
                int py = baseline + f.y[c] + j;
                if (py < 0 || py >= H) continue;
                for (int i = 0; i < f.w[c]; i++) {
                    int qx = x + f.x[c] + i;
                    int a = f.alpha[c][j * f.w[c] + i] & 255;
                    if (a == 0 || qx < 0 || qx >= W) continue;
                    px[py * W + qx] = blend(px[py * W + qx], rgb, a);
                }
            }
            x += f.advance[c];
        }
    }

    private static int blend(int under, int over, int a) {
        a = (a + 8) / 17 * 17; // 16 steps: fewer different colours to look up in the map palette
        int r = ((under >> 16 & 255) * (255 - a) + (over >> 16 & 255) * a) / 255;
        int g = ((under >> 8 & 255) * (255 - a) + (over >> 8 & 255) * a) / 255;
        int b = ((under & 255) * (255 - a) + (over & 255) * a) / 255;
        return r << 16 | g << 8 | b;
    }

    // ------------------------------------------------------------------ pixel icons (# = main colour, o = second)

    private static void icon(int[] px, String name, int x, int y, int scale, int main, int second) {
        String[] rows = art(name);
        for (int j = 0; j < rows.length; j++) {
            for (int i = 0; i < rows[j].length(); i++) {
                char c = rows[j].charAt(i);
                if (c != ' ' && c != '.') rect(px, x + i * scale, y + j * scale, scale, scale, c == 'o' ? second : main);
            }
        }
    }

    private static String[] art(String name) {
        switch (name) {
            case "star": return new String[]{
                    ".......##.......", ".......##.......", "......####......", "......####......",
                    "......####......", "################", ".##############.", "..############..",
                    "...##########...", "....########....", "....########....", "...##########...",
                    "...####..####...", "..####....####..", "..##........##..", "................"};
            case "clock": return new String[]{
                    "....########....", "..##........##..", ".#............#.", ".#.....##.....#.",
                    "#......##......#", "#......##......#", "#......##......#", "#......##......#",
                    "#......######..#", "#......######..#", "#..............#", "#..............#",
                    ".#............#.", ".#............#.", "..##........##..", "....########...."};
            case "hourglass": return new String[]{
                    ".##############.", ".##############.", "...#........#...", "...#........#...",
                    "...##########...", "....########....", ".....######.....", "......####......",
                    "......#..#......", ".....#.##.#.....", "....#..##..#....", "...#..####..#...",
                    "...#.######.#...", "...##########...", ".##############.", ".##############."};
            case "sword": return new String[]{
                    "............####", "...........#####", "..........######", ".........######.",
                    "........######..", ".......######...", "......######....", ".##..######.....",
                    ".##.######......", "..#######.......", "..######........", "...####.........",
                    "..######........", ".###..###.......", "###.............", "##.............."};
            case "gavel": return new String[]{
                    ".....######.....", "...##......##...", "..#..........#..", ".#.##......##.#.",
                    ".#.###....###.#.", "#...###..###...#", "#....######....#", "#.....####.....#",
                    "#.....####.....#", "#....######....#", "#...###..###...#", ".#.###....###.#.",
                    ".#.##......##.#.", "..#..........#..", "...##......##...", ".....######....."};
            case "crown": return new String[]{
                    "................", ".......##.......", ".......##.......", "#.....####.....#",
                    "##....####....##", "##...######...##", "###..######..###", "################",
                    "################", "################", "################", ".##############.",
                    "................", ".##############.", ".##############.", "................"};
            case "soup": return new String[]{
                    "................", "....o....o......", ".....o....o.....", "....o....o......",
                    ".....o....o.....", "................", "################", "#oooooooooooooo#",
                    "################", ".##############.", ".##############.", "..############..",
                    "...##########...", ".....######.....", "....########....", "................"};
            default: return new String[]{
                    "##....##", "###..###", ".######.", "..####..", "..####..", ".######.", "###..###", "##....##"};
        }
    }
}
