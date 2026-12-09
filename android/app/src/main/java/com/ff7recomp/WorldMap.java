package com.ff7recomp;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;

/**
 * The world map picture for the bottom screen's map panel (CompanionView), drawn once from the
 * player's own game files and cached: data/wm/wm0.map holds the world as 9 x 7 blocks of
 * 4 x 4 LZS-compressed meshes; each triangle carries a walkmap type (grass, sea, mountain...).
 * Seen from above and coloured by that type, the triangles make the map. Nothing from the game
 * ships with the app; the picture is made on the device.
 *
 * World coordinates: x 0..WORLD_W east, z 0..WORLD_H south (a mesh is 8192 units, a block 4).
 */
final class WorldMap {
    private static final String TAG = "FF7WorldMap";
    static final int WORLD_W = 9 * 4 * 8192, WORLD_H = 7 * 4 * 8192;
    private static final int PX = 16;                           // pixels per mesh
    private static final int W = 9 * 4 * PX, H = 7 * 4 * PX;    // 576 x 448
    private static final int BLOCK = 0xB800;
    private static final int VERSION = 1;                       // bump to redraw cached maps
    private static final int POI_VERSION = 1;

    private static volatile Bitmap cached;
    private static volatile float[] cachedPois;

    private WorldMap() {}

    // The game's own world map picture (world_us.lgp midlmap.tex, what Select shows): the top-left
    // 216 x 168 of 256 x 256, the same 9 x 7 blocks as the map above.
    private static final int GAME_W = 216, GAME_H = 168;

    /** The game's picture from its files; null without it. */
    static Bitmap fromGame(File gameDir) {
        File lgp = new File(gameDir, "data/wm/world_us.lgp");
        return lgp.isFile() ? Portraits.tex(lgp, "midlmap.tex", 256, 256) : null;
    }

    /** The map in the game's picture or in a mod's texture for it (any size). */
    static Bitmap gamePart(Bitmap tex) {
        if (tex == null) return null;
        int w = Math.round(tex.getWidth() * GAME_W / 256f), h = Math.round(tex.getHeight() * GAME_H / 256f);
        return w < 1 || h < 1 ? null : Bitmap.createBitmap(tex, 0, 0, w, h);
    }

    /** The map, drawn on first use (a second or two) and kept in files/worldmap-<v>.png. Null
     *  when the game files have no world map. Call off the UI thread. */
    static Bitmap get(File filesDir, File gameDir) {
        Bitmap b = cached;
        if (b != null) return b;
        synchronized (WorldMap.class) {
            if (cached != null) return cached;
            File png = new File(filesDir, "worldmap-" + VERSION + ".png");
            if (png.isFile()) cached = BitmapFactory.decodeFile(png.getAbsolutePath());
            if (cached == null) {
                File map = new File(gameDir, "data/wm/wm0.map");
                if (!map.isFile()) return null;
                try {
                    long t0 = System.currentTimeMillis();
                    cached = draw(map);
                    try (FileOutputStream o = new FileOutputStream(png)) {
                        cached.compress(Bitmap.CompressFormat.PNG, 100, o);
                    }
                    Log.i(TAG, "world map drawn in " + (System.currentTimeMillis() - t0) + " ms");
                } catch (Exception e) {
                    Log.w(TAG, "world map: " + e);
                    cached = null;
                }
            }
            return cached;
        }
    }

    // walkmap type -> colour
    private static int colour(int type) {
        switch (type) {
            case 0: return 0xFF588C3C;   // grass
            case 1: return 0xFF2E602C;   // forest
            case 2: return 0xFF786854;   // mountain
            case 3: case 26: return 0xFF204078;   // sea
            case 4: return 0xFF466E96;   // river crossing
            case 5: return 0xFF3C6EAA;   // river
            case 6: return 0xFF325AA0;   // water
            case 7: return 0xFF50643C;   // swamp
            case 8: return 0xFFC8B478;   // desert
            case 9: return 0xFF968264;   // wasteland
            case 10: return 0xFFE6EBF0;  // snow
            case 11: return 0xFF6E966E;  // riverside
            case 12: return 0xFF645A50;  // cliff
            case 16: return 0xFF6E7850;  // hillside
            case 17: return 0xFFD2C896;  // beach
            case 18: return 0xFF284678;  // sub pen
            case 19: return 0xFFAA7850;  // canyon
            case 20: return 0xFF827864;  // mountain pass
            case 22: return 0xFF78AADC;  // waterfall
            case 24: return 0xFFD2B46E;  // Gold Saucer desert
            case 25: return 0xFF286E32;  // jungle
            case 28: return 0xFFBEAA78;  // desert edge
            default: return 0xFF8C786E;  // bridges, towns' ground, the crater...
        }
    }

    private static Bitmap draw(File mapFile) throws Exception {
        int[] px = new int[W * H];
        java.util.Arrays.fill(px, 0xFF204078);
        byte[] blk = new byte[BLOCK];
        try (RandomAccessFile f = new RandomAccessFile(mapFile, "r")) {
            for (int b = 0; b < 63; b++) {
                f.seek((long) b * BLOCK);
                f.readFully(blk);
                int bx = b % 9, bz = b / 9;
                for (int m = 0; m < 16; m++) {
                    int off = le32(blk, 4 * m), size = le32(blk, off);
                    byte[] mesh = lzs(blk, off + 4, Math.min(size, BLOCK - off - 4));
                    drawMesh(px, mesh, (bx * 4 + m % 4) * PX, (bz * 4 + m / 4) * PX);
                }
            }
        }
        return Bitmap.createBitmap(px, W, H, Bitmap.Config.ARGB_8888);
    }

    private static void drawMesh(int[] px, byte[] m, int ox, int oz) {
        if (m.length < 4) return;
        int nt = le16(m, 0), nv = le16(m, 2), vo = 4 + nt * 12;
        if (vo + nv * 8 > m.length) return;
        float s = PX / 8192f;
        for (int t = 0; t < nt; t++) {
            int p = 4 + 12 * t;
            int a = m[p] & 0xFF, b = m[p + 1] & 0xFF, c = m[p + 2] & 0xFF, type = m[p + 3] & 31;
            if (a >= nv || b >= nv || c >= nv) continue;
            fill(px, colour(type),
                 ox + s16(m, vo + 8 * a) * s, oz + s16(m, vo + 8 * a + 4) * s,
                 ox + s16(m, vo + 8 * b) * s, oz + s16(m, vo + 8 * b + 4) * s,
                 ox + s16(m, vo + 8 * c) * s, oz + s16(m, vo + 8 * c + 4) * s);
        }
    }

    private static void fill(int[] px, int col, float ax, float ay, float bx, float by, float cx, float cy) {
        float den = (by - cy) * (ax - cx) + (cx - bx) * (ay - cy);
        if (den == 0) return;
        int x0 = Math.max(0, (int) Math.min(ax, Math.min(bx, cx))), x1 = Math.min(W - 1, (int) Math.max(ax, Math.max(bx, cx)));
        int y0 = Math.max(0, (int) Math.min(ay, Math.min(by, cy))), y1 = Math.min(H - 1, (int) Math.max(ay, Math.max(by, cy)));
        for (int y = y0; y <= y1; y++)
            for (int x = x0; x <= x1; x++) {
                float qx = x + 0.5f, qy = y + 0.5f;
                float l1 = ((by - cy) * (qx - cx) + (cx - bx) * (qy - cy)) / den;
                float l2 = ((cy - ay) * (qx - cx) + (ax - cx) * (qy - cy)) / den;
                if (l1 >= -0.01f && l2 >= -0.01f && 1 - l1 - l2 >= -0.01f) px[y * W + x] = col;
            }
    }

    /** FF7's LZS (Okumura LZSS, N 4096, F 18, threshold 2), as src/mods/lzs.c. */
    private static byte[] lzs(byte[] in, int start, int n) {
        final int N = 4096, F = 18;
        byte[] ring = new byte[N];
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(4096);
        int r = N - F, flags = 0, ip = start, end = start + Math.max(0, n);
        while (true) {
            flags >>= 1;
            if ((flags & 256) == 0) {
                if (ip >= end) break;
                flags = (in[ip++] & 0xFF) | 0xFF00;
            }
            if ((flags & 1) != 0) {
                if (ip >= end) break;
                byte c = in[ip++];
                out.write(c); ring[r] = c; r = (r + 1) & (N - 1);
            } else {
                if (ip + 1 >= end) break;
                int i = (in[ip] & 0xFF) | ((in[ip + 1] & 0xF0) << 4), j = (in[ip + 1] & 0x0F) + 2;
                ip += 2;
                for (int k = 0; k <= j; k++) {
                    byte c = ring[(i + k) & (N - 1)];
                    out.write(c); ring[r] = c; r = (r + 1) & (N - 1);
                }
            }
        }
        return out.toByteArray();
    }

    /**
     * Autocalibra cada POI de ChocoboGuide contra los triángulos reales de data/wm/wm0.map
     * (entradas con script>=3, pantano type==7, desierto type==24, cráter type==27, huellas
     * isChocobo==1 e islas por locationId) para que coincidan al píxel con el marcador del jugador.
     */
    static float[] calibratePois(File filesDir, File gameDir) {
        if (cachedPois != null) return cachedPois;
        synchronized (WorldMap.class) {
            if (cachedPois != null) return cachedPois;
            ChocoboGuide.Poi[] pois = ChocoboGuide.MAP_POIS;
            int n = pois.length;
            File cache = new File(filesDir, "worldmap-pois-v" + POI_VERSION + "-" + n + ".txt");
            if (cache.isFile()) {
                try (java.io.BufferedReader br = new java.io.BufferedReader(new java.io.FileReader(cache))) {
                    float[] loaded = new float[n * 2];
                    int got = 0;
                    for (String line; (line = br.readLine()) != null && got < n; ) {
                        String[] sp = line.trim().split(",");
                        if (sp.length == 2) {
                            loaded[got * 2] = Float.parseFloat(sp[0]);
                            loaded[got * 2 + 1] = Float.parseFloat(sp[1]);
                            got++;
                        }
                    }
                    if (got == n) { cachedPois = loaded; return cachedPois; }
                } catch (Exception ignored) { }
            }
            float[] out = new float[n * 2];
            for (int i = 0; i < n; i++) { out[i * 2] = pois[i].nx; out[i * 2 + 1] = pois[i].nz; }
            File mapFile = new File(gameDir, "data/wm/wm0.map");
            if (!mapFile.isFile()) { cachedPois = out; return out; }
            try {
                double[] swamp = new double[3], desert = new double[3], crater = new double[3];
                double[] cactus = new double[3], goblin = new double[3], round = new double[3];
                java.util.ArrayList<double[]> scripts = new java.util.ArrayList<>();
                java.util.ArrayList<double[]> chocos = new java.util.ArrayList<>();
                byte[] blk = new byte[BLOCK];
                try (RandomAccessFile f = new RandomAccessFile(mapFile, "r")) {
                    for (int b = 0; b < 63; b++) {
                        f.seek((long) b * BLOCK);
                        f.readFully(blk);
                        int bx = b % 9, bz = b / 9;
                        for (int mi = 0; mi < 16; mi++) {
                            int off = le32(blk, 4 * mi), size = le32(blk, off);
                            byte[] m = lzs(blk, off + 4, Math.min(size, BLOCK - off - 4));
                            if (m.length < 4) continue;
                            int nt = le16(m, 0), nv = le16(m, 2), vo = 4 + nt * 12;
                            if (vo + nv * 8 > m.length) continue;
                            float ox = (bx * 4 + (mi % 4)) * 8192f;
                            float oz = (bz * 4 + (mi / 4)) * 8192f;
                            for (int t = 0; t < nt; t++) {
                                int p = 4 + 12 * t;
                                int a = m[p] & 0xFF, bv = m[p + 1] & 0xFF, cv = m[p + 2] & 0xFF;
                                if (a >= nv || bv >= nv || cv >= nv) continue;
                                int flag = m[p + 3] & 0xFF;
                                int type = flag & 31;
                                int script = (flag >> 5) & 7;
                                int ids = le16(m, p + 10);
                                int locId = (ids >> 9) & 0x1F;
                                boolean isChoco = (ids & 0x8000) != 0;
                                double cx = (ox + (s16(m, vo + 8 * a) + s16(m, vo + 8 * bv) + s16(m, vo + 8 * cv)) / 3.0) / WORLD_W;
                                double cz = (oz + (s16(m, vo + 8 * a + 4) + s16(m, vo + 8 * bv + 4) + s16(m, vo + 8 * cv + 4)) / 3.0) / WORLD_H;
                                if (type == 7) { swamp[0] += cx; swamp[1] += cz; swamp[2]++; }
                                else if (type == 24) { desert[0] += cx; desert[1] += cz; desert[2]++; }
                                else if (type == 27) { crater[0] += cx; crater[1] += cz; crater[2]++; }
                                if (type != 3 && type != 26) {
                                    if (locId == 14) { cactus[0] += cx; cactus[1] += cz; cactus[2]++; }
                                    else if (locId == 15) { goblin[0] += cx; goblin[1] += cz; goblin[2]++; }
                                    else if (locId == 16) { round[0] += cx; round[1] += cz; round[2]++; }
                                }
                                if (isChoco) addCluster(chocos, cx, cz, 0.035);
                                if (script >= 3) addCluster(scripts, cx, cz, 0.018);
                            }
                        }
                    }
                }
                // Direct single-feature snaps
                for (int i = 0; i < n; i++) {
                    double[] src = null;
                    switch (pois[i].snap) {
                        case ChocoboGuide.SNAP_SWAMP: src = swamp; break;
                        case ChocoboGuide.SNAP_DESERT: src = desert; break;
                        case ChocoboGuide.SNAP_CRATER: src = crater; break;
                        case ChocoboGuide.SNAP_REG_CACTUS: src = cactus; break;
                        case ChocoboGuide.SNAP_REG_GOBLIN: src = goblin; break;
                        case ChocoboGuide.SNAP_REG_ROUND: src = round; break;
                        default: break;
                    }
                    if (src != null && src[2] > 0) {
                        out[i * 2] = (float) (src[0] / src[2]);
                        out[i * 2 + 1] = (float) (src[1] / src[2]);
                    }
                }
                // Greedy closest-pair 1-to-1 snap for entrance triggers (script>=3) and Chocobo tracks
                snapClusters(pois, out, scripts, ChocoboGuide.SNAP_SCRIPT, 0.065);
                snapClusters(pois, out, chocos, ChocoboGuide.SNAP_CHOCOBO, 0.090);

                try (java.io.FileWriter fw = new java.io.FileWriter(cache)) {
                    for (int i = 0; i < n; i++) fw.write(out[i * 2] + "," + out[i * 2 + 1] + "\n");
                } catch (Exception ignored) { }
                Log.i(TAG, "Calibrated " + n + " POIs against wm0.map (" + scripts.size() + " entrances, " + chocos.size() + " chocobo tracks)");
            } catch (Exception e) {
                Log.w(TAG, "calibratePois: " + e);
            }
            cachedPois = out;
            return out;
        }
    }

    private static void addCluster(java.util.ArrayList<double[]> list, double cx, double cz, double rad) {
        double r2 = rad * rad;
        for (double[] cl : list) {
            double dx = cl[0] / cl[2] - cx, dz = cl[1] / cl[2] - cz;
            if (dx * dx + dz * dz <= r2) { cl[0] += cx; cl[1] += cz; cl[2] += 1.0; return; }
        }
        list.add(new double[]{ cx, cz, 1.0 });
    }

    private static void snapClusters(ChocoboGuide.Poi[] pois, float[] out, java.util.ArrayList<double[]> clusters,
                                     int snapMode, double maxDist) {
        if (clusters.isEmpty()) return;
        boolean[] poiDone = new boolean[pois.length];
        boolean[] clUsed = new boolean[clusters.size()];
        double maxD2 = maxDist * maxDist;
        while (true) {
            int bestP = -1, bestC = -1;
            double bestD2 = maxD2;
            for (int i = 0; i < pois.length; i++) {
                if (poiDone[i] || pois[i].snap != snapMode) continue;
                for (int j = 0; j < clusters.size(); j++) {
                    if (clUsed[j]) continue;
                    double[] cl = clusters.get(j);
                    double dx = cl[0] / cl[2] - pois[i].nx;
                    double dz = cl[1] / cl[2] - pois[i].nz;
                    double d2 = dx * dx + dz * dz;
                    if (d2 < bestD2) { bestD2 = d2; bestP = i; bestC = j; }
                }
            }
            if (bestP < 0) break;
            double[] cl = clusters.get(bestC);
            out[bestP * 2] = (float) (cl[0] / cl[2]);
            out[bestP * 2 + 1] = (float) (cl[1] / cl[2]);
            poiDone[bestP] = true;
            clUsed[bestC] = true;
        }
    }

    private static int le32(byte[] b, int o) {
        return (b[o] & 0xFF) | (b[o + 1] & 0xFF) << 8 | (b[o + 2] & 0xFF) << 16 | (b[o + 3] & 0xFF) << 24;
    }
    private static int le16(byte[] b, int o) { return (b[o] & 0xFF) | (b[o + 1] & 0xFF) << 8; }
    private static int s16(byte[] b, int o) { return (short) le16(b, o); }
}
