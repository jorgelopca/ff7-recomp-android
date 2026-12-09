package com.ff7recomp;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The AYN Thor's bottom screen while the game runs (docs/ROADMAP.md M7): where the party is,
 * play time and gil; a row of tabs (Auto, Materia, Map, Items, Key items, Extras); the party
 * (HP, MP / ATB, Limit) beside the tab's panel; and a touch command deck. Auto picks the panel
 * by itself: the enemies (what Sense would tell) in battle, the map on the world map, the items
 * elsewhere. « hides the party so the panel takes the whole width.
 *
 * State comes from the game ten times a second (src/ffnx_port/companion.cpp); the buttons send
 * a short pad press or a command that the game thread runs (save / load state, boosters).
 * Nothing from the game ships here: names and the map come from the player's own copy.
 */
public class CompanionView extends View {
    private static native String nativeState();
    /** The game's snapshot (JSON), for the top screen's booster icons (GameActivity). */
    static String snapshot() { return nativeState(); }
    private static native void nativeCommand(int cmd);
    private static native void nativeTap(int buttons);
    private static native void nativeSetArea(int top, int bottom);
    private static native void nativeBattleTap(float x, float y);
    private static native void nativeBattleBack();
    private static native String nativeArtPath(String name);
    /** Where a mod replaces a game file (path relative to the game folder); null if none does. */
    static native String nativeModPath(String rel);
    private static native int[] nativeArtPixels(String path);

    private static final int CMD_SPEED = 1, CMD_SAVE = 2, CMD_LOAD = 3, CMD_BATTLES = 4, CMD_BPLUS = 5, CMD_SLOW = 6,
            CMD_OPT_ALL = 7, CMD_OPT_EQUIP = 8, CMD_OPT_MATERIA = 9,
            CMD_UNDO = 16, CMD_SAVE_B1 = 17, CMD_LOAD_B1 = 18, CMD_SAVE_B2 = 19, CMD_LOAD_B2 = 20;   // companion.cpp / boosters.cpp
    private static final int PAD_Y = 0x8000;   // Triangle: the game's main menu

    // FF7's menu colours
    private static final int WHITE = 0xFFFFFFFF, LIGHT = 0xFFDCDCF0, LABEL = 0xFF8FB4E8, DIM = 0xFF8090B0,
            GOLD = 0xFFF5C84A, LOW = 0xFFFFD040, DIVIDER = 0x30FFFFFF;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private JSONObject state = new JSONObject();
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint emoji = new Paint(Paint.ANTI_ALIAS_FLAG);
    private volatile android.graphics.Bitmap worldMap;   // WorldMap: drawn from the game files
    private volatile float[] poiCoords;                  // WorldMap: POIs snapped to real wm0.map triangles
    private final Paint mapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private volatile android.graphics.Bitmap[] portraits;   // Portraits: from the game files
    private final RectF r = new RectF();
    private final SharedPreferences prefs;

    private static final class Button {
        final String label, icon; final int cmd, pad; final RectF box = new RectF();
        Button(String label, String icon, int cmd, int pad) { this.label = label; this.icon = icon; this.cmd = cmd; this.pad = pad; }
    }
    private final Button[] buttons = {
        new Button("Menu", "☰", 0, PAD_Y),
        new Button("Save", "💾", CMD_SAVE, 0),
        new Button("Load", "📂", CMD_LOAD, 0),
        new Button("Speed", "⏩", CMD_SPEED, 0),          // game boosters (docs/ROADMAP.md M8)
        new Button("Slow", "🐢", CMD_SLOW, 0),             // slow motion (#79)
        new Button("Battles", "🛡", CMD_BATTLES, 0),
        new Button("Battle+", "✚", CMD_BPLUS, 0),
    };
    private Button pressed;
    // Settings > Screen > Second screen buttons (requested in the comments): off, the panels
    // take the deck's place and the controller does everything.
    private boolean deck = true;
    /** Side by side: the header's hide button (null: none), on the header's left or right end. */
    private Runnable onHide;
    private boolean hideAtLeft, hidePressed;
    private final RectF hideBox = new RectF();
    void setOnHide(Runnable r, boolean atLeft) { onHide = r; hideAtLeft = atLeft; if (r == null) hideBox.setEmpty(); invalidate(); }
    /** Settings > Screen > Game pictures (#79): the portraits and the world map as the game shows
     *  them, the enabled mods' versions where they have one. Loaded once a game is under way (the
     *  mods are loaded then); until then, and where nothing is found, the panels' own. */
    private boolean gameArt, artAsked;
    private volatile android.graphics.Bitmap gameMap;
    private volatile android.graphics.Bitmap[] gameFaces;
    void setGameArt(boolean on) { gameArt = on; }

    // Missable warnings (2.0, FF9Recomp parity): a gold strip on the Auto tab, its list on a tap
    private boolean missablesOn = true;
    private boolean missOpen;
    private Missables.Stretch missShown;
    private final RectF stripBox = new RectF();
    void setMissables(boolean on) { missablesOn = on; }

    /** A stretch seen for the first time opens its list once (on the Auto tab), else says where it is. */
    private void noteStretch(Missables.Stretch ms) {
        if (ms == missShown) return;
        missShown = ms;
        missOpen = false;
        if (ms == null) return;
        java.util.Set<String> seen = new java.util.HashSet<>(prefs.getStringSet("miss_seen", new java.util.HashSet<>()));
        if (!seen.add(String.valueOf(ms.from))) return;
        if (!missTest()) prefs.edit().putStringSet("miss_seen", seen).apply();   // a test moment is not remembered
        if (tab == 0) missOpen = true;
        else { flash = "Can be missed here: see Auto"; flashUntil = System.currentTimeMillis() + 3000; }
    }

    private Boolean missTest;
    /** FF7_TEST_GM in files/env.txt (companion.cpp shows that moment): nothing is marked seen. */
    private boolean missTest() {
        if (missTest == null) {
            missTest = false;
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(new java.io.File(Storage.root(getContext()), "env.txt")))) {
                for (String line; (line = r.readLine()) != null; ) if (line.trim().startsWith("FF7_TEST_GM=")) missTest = true;
            } catch (Exception ignored) { }
        }
        return missTest;
    }

    private java.util.List<String> wrap(String s, float size, float width) {
        java.util.List<String> out = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String w : s.split(" ")) {
            String t = line.length() == 0 ? w : line + " " + w;
            if (line.length() > 0 && measure(t, size) > width) { out.add(line.toString()); line = new StringBuilder(w); }
            else line = new StringBuilder(t);
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    /** The open list: the heading, then each thing (wrapped). */
    private float drawMissables(Canvas c, RectF in, float y, float u, Missables.Stretch ms) {
        float size = 29 * u, lh = 40 * u;
        y += 44 * u;
        String heading = tacticalMode ? ms.headingEs : ms.heading;
        String[] things = tacticalMode ? ms.thingsEs : ms.things;
        for (String line : wrap(heading, 31 * u, in.width())) { label(c, line, in.left, y, 31 * u, 0xFFFFD24A, Paint.Align.LEFT); y += lh; }
        y += 6 * u;
        for (String thing : things) {
            boolean first = true;
            for (String line : wrap(thing, size, in.width() - 34 * u)) {
                if (first) label(c, "•", in.left + 8 * u, y, size, 0xFFFFD24A, Paint.Align.LEFT);
                label(c, line, in.left + 34 * u, y, size, WHITE, Paint.Align.LEFT);
                y += lh;
                first = false;
            }
            y += 8 * u;
        }
        return y;
    }

    private void loadGameArt() {
        artAsked = true;
        final Context app = getContext().getApplicationContext();
        new Thread(() -> {
            java.io.File game = new java.io.File(Storage.root(app), "game");
            try {
                android.graphics.Bitmap map = null;
                for (String n : new String[] { "world/midlmap", "world/midlmap2" }) {
                    map = WorldMap.gamePart(modArt(n));
                    if (map != null) break;
                }
                if (map == null) map = WorldMap.gamePart(WorldMap.fromGame(game));
                gameMap = map;
                android.graphics.Bitmap[] faces = new android.graphics.Bitmap[Portraits.FILES.length];
                for (int i = 0; i < faces.length; i++) faces[i] = Portraits.face(modArt("menu/" + Portraits.FILES[i]));
                gameFaces = faces;
            } catch (Throwable t) {
                android.util.Log.w("FF7Companion", "game pictures: " + t);
            }
            postInvalidate();
        }, "game-art").start();
    }

    /** A mod's texture for a game picture; null without one. */
    static android.graphics.Bitmap modArt(String name) {
        String p = nativeArtPath(name);
        if (p == null) return null;
        android.graphics.Bitmap b;
        if (p.toLowerCase(java.util.Locale.US).endsWith(".png")) {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(p, o);
            o.inSampleSize = 1;
            while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > 2048) o.inSampleSize *= 2;
            o.inJustDecodeBounds = false;
            b = android.graphics.BitmapFactory.decodeFile(p, o);
        } else {
            int[] px = nativeArtPixels(p);
            if (px != null && !name.startsWith("menu/")) for (int i = 2; i < px.length; i++) px[i] |= 0xFF000000;   // the map fills its box
            b = px == null ? null : android.graphics.Bitmap.createBitmap(px, 2, px[0], px[0], px[1], android.graphics.Bitmap.Config.ARGB_8888);
        }
        android.util.Log.i("FF7Companion", name + ": " + p + (b == null ? " (unreadable)" : " " + b.getWidth() + "x" + b.getHeight()));
        return b;
    }

    void setDeck(boolean on) { deck = on; if (!on) for (Button b : buttons) b.box.setEmpty(); invalidate(); }

    // ---- tabs ---------------------------------------------------------------------------------
    private static final String[] TABS = { "Auto", "Materia", "Map", "Items", "Key items", "Extras" };
    private static final String[] TABS_ES = { "Auto", "Guía", "Materias", "Mapa", "Objetos", "Estados", "Extras" };
    private static final int V_ENEMIES = 0, V_GUIDE = 1, V_MATERIA = 2, V_MAP = 3, V_ITEMS = 4, V_KEYS = 5, V_STATUSES = 6, V_EXTRAS = 7;
    private boolean tacticalMode = true;
    void setTacticalMode(boolean on) {
        tacticalMode = on;
        if (tab >= activeTabs().length) tab = 0;
        invalidate();
    }
    private String[] activeTabs() { return tacticalMode ? TABS_ES : TABS; }

    private int tab;                                   // 0 Auto, else tab index
    private boolean wide;                              // the party column hidden («)
    private final RectF[] tabBoxes = new RectF[TABS_ES.length + 1];
    private int pressedTab = -1;
    private final RectF panelBox = new RectF();
    private final float[] scroll = new float[8];
    private final float[] contentH = new float[8];
    private int shownView = V_ITEMS;
    private float dragY0, dragScroll0;
    private boolean dragging, dragMoved;
    private float tapDownX, tapDownY;
    private boolean tapCandidate;
    // Extras: its toggle buttons, as drawn (box, command)
    private final List<RectF> toggleBoxes = new ArrayList<>();
    private final List<Integer> toggleCmds = new ArrayList<>();
    // Tactical Mode: tappable status chips (party + enemies) and floating tooltip popup
    private static final class StatusChipHit {
        final RectF box; final String key;
        StatusChipHit(RectF box, String key) { this.box = box; this.key = key; }
    }
    private final List<StatusChipHit> statusChipHits = new ArrayList<>();
    private StatusGuide.Entry statusPopup;
    // Tactical Mode: tappable compact enemy cards & live detail popup
    private static final class EnemyCardHit {
        final RectF box; final String kind;
        EnemyCardHit(RectF box, String kind) { this.box = box; this.kind = kind; }
    }
    private final List<EnemyCardHit> enemyCardHits = new ArrayList<>();
    private String enemyPopupKind;
    // Tactical Mode: Materias sub-tabs + Optimizer/Presets/Undo modal
    private static final String[] MAT_SUBS = { "Equipadas", "Activos", "Posibles", "Guía" };
    private int matSub = 0;
    private final RectF[] matSubBoxes = { new RectF(), new RectF(), new RectF(), new RectF() };
    private final RectF optBtnBox = new RectF();
    private boolean optPopupOpen;
    private int optStrat = 0;   // 0 Equilibrado, 1 Farm AP, 2 Jefes
    private int lastOptSeq = -1;
    private final RectF optModalBox = new RectF();
    private final RectF[] optStratBoxes = { new RectF(), new RectF(), new RectF() };
    private final RectF[] optChoiceBoxes = { new RectF(), new RectF(), new RectF(), new RectF() };
    private final RectF[] optPresetBoxes = { new RectF(), new RectF(), new RectF(), new RectF() };
    private final RectF optUndoBox = new RectF();
    // Tactical Mode: Guía sub-tabs (Historia / Zona / Hab. Enem. / Límites / Chocobos) & chapter browser
    private static final String[] GUIDE_SUBS = { "Historia", "Zona", "Hab. Enem.", "Límites", "Chocobos" };
    private int guideSub = 0;
    private int storyManualIdx = -1;   // -1 = follow live Game Moment
    private final RectF[] guideSubBoxes = { new RectF(), new RectF(), new RectF(), new RectF(), new RectF() };
    private final RectF storyPrevBox = new RectF(), storyNextBox = new RectF(), storyNowBox = new RectF();
    private final RectF nt2BtnBox = new RectF();
    private boolean nt2On = true;
    private final RectF goalStripBox = new RectF();
    private final RectF zoneStripBox = new RectF();
    // Tactical Mode: Items filter (Todos / Consumibles / Equipo / Clave)
    private static final String[] ITEM_FILTERS = { "Todos", "Consumibles", "Equipo", "Clave" };
    private int itemFilter = 0;
    private final RectF[] itemFilterBoxes = { new RectF(), new RectF(), new RectF(), new RectF() };
    // Tactical Mode: World Map 4 independent layers (bitmask: 0=Ciudades, 1=Mazmorras, 2=Chocobos, 3=Secretos)
    private int mapLayerMask = 0b1011;   // Ciudades + Mazmorras + Secretos ON by default
    private final RectF[] mapLayerBoxes = { new RectF(), new RectF(), new RectF(), new RectF() };
    // World Map zoom & pan (pinch, 1-finger pan, double-tap, and +/-/1x buttons)
    private float mapZoom = 1f, mapPanX = 0f, mapPanY = 0f;
    private final RectF mapViewport = new RectF();
    private final RectF mapZoomInBox = new RectF(), mapZoomOutBox = new RectF(), mapZoomResetBox = new RectF();
    private boolean mapPinching, mapPanning;
    private float mapPinchDist0, mapPinchZoom0, mapPinchMidX, mapPinchMidY;
    private float mapPanDragX0, mapPanDragY0, mapPanStartX, mapPanStartY;
    private long mapLastTapMs;
    private float mapLastTapX, mapLastTapY;

    // Pixel Guide (a game guide app, requested in the comments): a book at the top right opens
    // it here on the bottom screen; when it is not installed the book offers to install it.
    static final String GUIDE_PACKAGE = "app.nanostack.pixelguide";
    private android.content.Intent guide;          // null: not installed
    private long guideCheckedAt;

    private void refreshGuide() {
        guideCheckedAt = android.os.SystemClock.uptimeMillis();
        try { guide = getContext().getPackageManager().getLaunchIntentForPackage(GUIDE_PACKAGE); }
        catch (RuntimeException e) { guide = null; }
    }
    private final RectF bookBox = new RectF();
    private boolean bookPressed;
    private int areaTop = -1, areaBottom = -1;   // the game's battle windows (native code draws there)
    private JSONArray regions;                   // their layout: [sx0, sy0, sx1, sy1, dx, dy, dw, dh]
    private boolean battleNow;
    private String flash;            // a short note after a button ("Saving...")
    private long flashUntil;

    // Cutscenes (a movie, or a field scene that has taken the player's control; companion.cpp
    // "cine") dim the screen with a slow ease, like a theatre's lights. A state has to hold a
    // moment before the lights change, so a script that drops control for a frame does not flicker.
    private static final float DIM_MAX = 0.85f;
    private static final long DIM_HOLD_IN = 250, DIM_HOLD_OUT = 400, DIM_IN_MS = 1200, DIM_OUT_MS = 700;
    private float dim;                   // 0 lit .. 1 dimmed (drawn as DIM_MAX black)
    private boolean dimTarget, seenCine;
    private long seenSince;
    private android.animation.ValueAnimator dimAnim;

    private void updateDim(boolean cine) {
        long now = android.os.SystemClock.uptimeMillis();
        if (cine != seenCine) { seenCine = cine; seenSince = now; }
        if (cine == dimTarget || now - seenSince < (cine ? DIM_HOLD_IN : DIM_HOLD_OUT)) return;
        dimTarget = cine;
        if (dimAnim != null) dimAnim.cancel();
        dimAnim = android.animation.ValueAnimator.ofFloat(dim, cine ? 1f : 0f);
        dimAnim.setDuration((long) ((cine ? DIM_IN_MS : DIM_OUT_MS) * Math.abs((cine ? 1f : 0f) - dim)));
        dimAnim.setInterpolator(new android.view.animation.PathInterpolator(0.45f, 0f, 0.2f, 1f));
        dimAnim.addUpdateListener(a -> { dim = (float) a.getAnimatedValue(); invalidate(); });
        dimAnim.start();
    }

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            try { state = new JSONObject(nativeState()); } catch (JSONException e) { state = new JSONObject(); }
            if (gameArt && !artAsked && state.optInt("ready") == 1) loadGameArt();
            if (!modFontAsked && state.optInt("ready") == 1) {
                // a language mod's font, once the game (and so its mods) runs (#129)
                modFontAsked = true;
                new Thread(() -> {
                    GameFont f = GameFont.fromMods(new java.io.File(Storage.root(getContext().getApplicationContext()), "game"));
                    if (f != null) { gameFont = f; postInvalidate(); }
                }, "mod-font").start();
            }
            updateDim(state.optInt("cine") == 1);
            if (guide == null && android.os.SystemClock.uptimeMillis() - guideCheckedAt > 2000) refreshGuide();
            String gs = GuideInstaller.status;
            if (gs != null && System.currentTimeMillis() < GuideInstaller.statusUntil) { flash = gs; flashUntil = GuideInstaller.statusUntil; }
            int oseq = state.optInt("optseq", 0);
            if (lastOptSeq < 0) lastOptSeq = oseq;
            else if (oseq != lastOptSeq) {
                lastOptSeq = oseq;
                String om = state.optString("optmsg");
                if (!om.isEmpty()) { flash = om; flashUntil = System.currentTimeMillis() + 2600; }
            }
            invalidate();
            handler.postDelayed(this, battleNow ? 50 : 100);
        }
    };

    public CompanionView(Context c) {
        super(c);
        text.setColor(Color.WHITE);
        text.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        stroke.setStyle(Paint.Style.STROKE);
        emoji.setTextAlign(Paint.Align.CENTER);
        setBackground(null);       // battle: the game's windows show through the top band
        setWillNotDraw(false);
        refreshGuide();
        for (int i = 0; i < tabBoxes.length; i++) tabBoxes[i] = new RectF();
        prefs = c.getSharedPreferences("companion", Context.MODE_PRIVATE);
        tab = Math.max(0, Math.min(TABS_ES.length - 1, prefs.getInt("tab", 0)));
        wide = prefs.getBoolean("wide", false);
        mapLayerMask = prefs.getInt("map_layers", 0b1011);
        nt2On = prefs.getBoolean("nt2_guide", true);
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            java.io.File game = new java.io.File(Storage.root(app), "game");
            portraits = Portraits.load(game);
            GameFont gf = GameFont.load(game);  // the game's own font (FF9Recomp 0.1.17 does the same)
            if (gameFont == null) gameFont = gf;   // unless a mod's came first (#129)
            postInvalidate();
            worldMap = WorldMap.get(app.getFilesDir(), game);
            postInvalidate();
            poiCoords = WorldMap.calibratePois(app.getFilesDir(), game);
            postInvalidate();
        }, "world-map").start();
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); handler.post(poll); }
    @Override protected void onDetachedFromWindow() {
        handler.removeCallbacks(poll);
        if (dimAnim != null) dimAnim.cancel();
        super.onDetachedFromWindow();
    }

    // ---- drawing helpers ----------------------------------------------------------------------

    /** A tall, narrow area (Side by side: the panels at the game's right on one screen). The panels
     *  then stack: a two-row header, tabs and deck, the party above the details. */
    private boolean narrow() { return getWidth() < getHeight() * 0.8f; }

    private float u() {
        return narrow() ? Math.min(getHeight() / 1500f, getWidth() / 620f) : Math.min(getHeight() / 1080f, getWidth() / 1240f);
    }

    /** An FF7 menu window: blue gradient, light border, rounded corners. */
    private void window(Canvas c, float l, float t, float rr, float b) {
        r.set(l, t, rr, b);
        float u = u();
        fill.setShader(new LinearGradient(l, t, rr, b, 0xFF2B4BA8, 0xFF0B1A4E, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, 14 * u, 14 * u, fill);
        fill.setShader(null);
        stroke.setColor(0xFFDCDCF0);
        stroke.setStrokeWidth(4 * u);
        c.drawRoundRect(r, 14 * u, 14 * u, stroke);
    }

    /** A gold window: the selected tab, a lit booster, a warning banner. */
    private void goldWindow(Canvas c, RectF b, boolean solid) {
        float u = u();
        fill.setShader(solid ? new LinearGradient(b.left, b.top, b.left, b.bottom, 0xFFF0CF6A, 0xFFB98A28, Shader.TileMode.CLAMP)
                             : new LinearGradient(b.left, b.top, b.right, b.bottom, 0xFF5A4410, 0xFF2A1E06, Shader.TileMode.CLAMP));
        c.drawRoundRect(b, 14 * u, 14 * u, fill);
        fill.setShader(null);
        stroke.setColor(0xFFFFE08A);
        stroke.setStrokeWidth(4 * u);
        c.drawRoundRect(b, 14 * u, 14 * u, stroke);
    }

    private void bar(Canvas c, float l, float t, float w, float h, double frac, int color) {
        bar(c, l, t, w, h, frac, color, color);
    }

    private void bar(Canvas c, float l, float t, float w, float h, double frac, int c0, int c1) {
        frac = Math.max(0, Math.min(1, frac));
        fill.setShader(null);
        fill.setColor(0xFF0A0E1E);
        r.set(l, t, l + w, t + h);
        c.drawRoundRect(r, h / 2, h / 2, fill);
        if (frac <= 0) return;
        fill.setShader(new LinearGradient(l, t, l + w, t, c0, c1, Shader.TileMode.CLAMP));
        r.set(l, t, l + Math.max(h, (float) (w * frac)), t + h);
        c.drawRoundRect(r, h / 2, h / 2, fill);
        fill.setShader(null);
    }

    /** FF7's text font from the game files, once read (null: Android's sans-serif). */
    private volatile GameFont gameFont;
    private boolean modFontAsked;

    private void label(Canvas c, String s, float x, float y, float size, int color, Paint.Align a) {
        GameFont f = gameFont;
        if (f != null) { f.draw(c, s, x, y, size, color, a, text); return; }
        text.setTextSize(size);
        text.setColor(color);
        text.setTextAlign(a);
        c.drawText(GameFont.plain(s), x, y, text);
    }

    /** Text shrunk (to 70%) and then cut to fit maxW. */
    private void fitLabel(Canvas c, String s, float x, float y, float size, float maxW, int color, Paint.Align a) {
        float w = measure(s, size);
        if (w > maxW) {
            float sz = Math.max(size * 0.7f, size * maxW / w);
            if (measure(s, sz) > maxW) {
                int n = s.length();
                while (n > 0 && measure(s.substring(0, n) + "…", sz) > maxW) n--;
                s = s.substring(0, n) + "…";
            }
            size = sz;
        }
        label(c, s, x, y, size, color, a);
    }

    private float measure(String s, float size) {
        GameFont f = gameFont;
        if (f != null) return f.measure(s, size, text);
        text.setTextSize(size);
        return text.measureText(GameFont.plain(s));
    }

    private static String clock(long s) {
        return String.format(java.util.Locale.US, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
    }

    private static String grouped(long v) { return String.format(java.util.Locale.US, "%,d", v); }

    @Override
    protected void onDraw(Canvas c) {
        drawPanels(c);
        if (bmShown) {
            if (battleMenuHideTop && isShown()) nativeBattleMenuShown();
            postInvalidateDelayed(33);    // the hand's bob, the Limit flash (30 fps is plenty)
        }
        // the cinematic dim, over the panels and the game's battle windows below
        if (dim > 0.001f) {
            fill.setShader(null);
            fill.setColor(Color.BLACK);
            fill.setAlpha(Math.round(255 * DIM_MAX * dim));
            c.drawRect(0, 0, getWidth(), getHeight(), fill);
            fill.setAlpha(255);
        }
    }

    // ---- the screen ---------------------------------------------------------------------------

    private void drawPanels(Canvas c) {
        final float W = getWidth(), H = getHeight(), u = u(), pad = 14 * u;
        fill.setShader(null);
        bmShown = false;
        statusChipHits.clear();
        enemyCardHits.clear();
        for (RectF mb : matSubBoxes) mb.setEmpty();
        for (RectF gb : guideSubBoxes) gb.setEmpty();
        for (RectF fb : itemFilterBoxes) fb.setEmpty();
        optBtnBox.setEmpty();
        storyPrevBox.setEmpty();
        storyNextBox.setEmpty();
        storyNowBox.setEmpty();
        nt2BtnBox.setEmpty();
        goalStripBox.setEmpty();
        zoneStripBox.setEmpty();
        for (RectF lb : mapLayerBoxes) lb.setEmpty();
        mapViewport.setEmpty();
        mapZoomInBox.setEmpty();
        mapZoomOutBox.setEmpty();
        mapZoomResetBox.setEmpty();
        if (state.optInt("ready") != 1) {
            fill.setColor(Color.BLACK);
            c.drawRect(0, 0, W, H, fill);      // blank until a game is under way (companion.cpp)
            if (onHide != null) {              // the way to close them is there all the same
                float hs = (narrow() ? 56 : 72) * u, hx = hideAtLeft ? pad + 12 * u : W - pad - 12 * u - hs;
                hideBox.set(hx, pad + 12 * u, hx + hs, pad + 12 * u + hs);
                drawHideButton(c, hideBox, u);
            }
            return;
        }
        final String mode = state.optString("mode");
        final boolean battle = "battle".equals(mode);
        battleNow = battle;
        final boolean nar = narrow();
        float deckH = deck ? (nar ? 212 * u : 110 * u) : 0, deckT = deck ? H - pad - deckH : H;

        JSONArray layout = state.optJSONArray("layout");
        if (!battle) { bmMore = bmFull; enemyPopupKind = null; }   // each battle starts as Settings > Display chose
        boolean bmEnabled = battleMenuOn && !tacticalMode;
        JSONObject bmCompact = battle && bmEnabled && !bmMore && onHide == null && (layout == null || layout.length() == 0)
                ? state.optJSONObject("bm") : null;
        if (bmCompact != null) {
            // the battle on its own: the turn, the commands and More (the HP is on the top screen)
            regions = null;
            fill.setColor(Color.BLACK);
            c.drawRect(0, 0, W, H, fill);
            bookBox.setEmpty();
            hideBox.setEmpty();
            stripBox.setEmpty();
            panelBox.setEmpty();
            for (RectF tb : tabBoxes) tb.setEmpty();
            for (Button b : buttons) b.box.setEmpty();
            drawBattleMenu(c, new RectF(pad, pad, W - pad, H - pad), u, bmCompact, true);
            if (flash != null && System.currentTimeMillis() < flashUntil) {
                float fw = measure(flash, 36 * u) + 40 * u, fy = H - 40 * u;
                fill.setShader(null);
                fill.setColor(0xD0000000);
                r.set(W / 2 - fw / 2, fy - 44 * u, W / 2 + fw / 2, fy + 14 * u);
                c.drawRoundRect(r, 12 * u, 12 * u, fill);
                label(c, flash, W / 2, fy, 36 * u, 0xFFFFE060, Paint.Align.CENTER);
            }
            return;
        }
        if (battle && layout != null && layout.length() > 0) {
            drawBattleWindows(c, W, u, 24 * u, deckT);   // the game's windows on this screen (testing)
        } else {
            regions = null;
            fill.setColor(Color.BLACK);
            c.drawRect(0, 0, W, H, fill);
            float top = pad, headH = nar ? 150 * u : 96 * u;
            drawHeader(c, pad, top, W - pad, top + headH, u);
            float tabT = top + headH + 12 * u, tabH = nar ? 134 * u : 62 * u;
            drawTabs(c, pad, tabT, W - pad, tabT + tabH, u);
            float bodyT = tabT + tabH + 12 * u, bodyB = deckT - (deck ? 12 * u : pad);
            int view = resolveView(mode);
            JSONObject bm = battle && bmEnabled && tab == 0 ? state.optJSONObject("bm") : null;
            if (bm != null) {
                drawBattleMenu(c, new RectF(pad, bodyT, W - pad, bodyB), u, bm, false);
            } else {
            bmEnemy = -1;
            boolean party = !wide;
            float panelL = pad, panelT = bodyT;
            if (party && nar) {              // the party across the top, the details below
                // as many cards as the party has (empty slots would only shrink them)
                JSONArray members = state.optJSONArray("party");
                int slots = Math.max(1, Math.min(3, members == null ? 0 : members.length()));
                float partyH = Math.min(slots * 180 * u + (slots - 1) * 12 * u, (bodyB - bodyT) * 0.5f);
                drawParty(c, pad, bodyT, W - pad, bodyT + partyH, u, battle, slots);
                panelT = bodyT + partyH + 12 * u;
            } else if (party) {
                float colW = Math.min(420 * u, W * 0.36f);
                drawParty(c, pad, bodyT, pad + colW, bodyB, u, battle, 3);
                panelL = pad + colW + 12 * u;
            }
            panelBox.set(panelL, panelT, W - pad, bodyB);
            window(c, panelBox.left, panelBox.top, panelBox.right, panelBox.bottom);
            if (view != shownView) { shownView = view; }
            float in = 20 * u;
            RectF inner = new RectF(panelBox.left + in, panelBox.top + 12 * u, panelBox.right - in, panelBox.bottom - 12 * u);
            // missable warnings: the strip on the Auto tab (not in battle); its list in place of the view
            Missables.Stretch ms = missablesOn && !battle ? Missables.at(state.optInt("gm", -1)) : null;
            noteStretch(ms);
            stripBox.setEmpty();
            boolean missList = false;
            if (ms != null && tab == 0) {
                float sh = (nar ? 76 : 58) * u;
                stripBox.set(inner.left, inner.top, inner.right, inner.top + sh);
                fill.setShader(null);
                fill.setColor(0xFF5A4410);
                c.drawRoundRect(stripBox, 10 * u, 10 * u, fill);
                stroke.setColor(0xFFFFD24A);
                stroke.setStrokeWidth(2 * u);
                c.drawRoundRect(stripBox, 10 * u, 10 * u, stroke);
                int n = ms.things.length;
                String missTxt = tacticalMode ? "Perdibles aquí: " + n : "Can be missed here: " + n;
                label(c, missTxt + (missOpen ? "  \u25B4" : "  \u25BE"), stripBox.left + 20 * u,
                        stripBox.centerY() + 11 * u, 30 * u, 0xFFFFD24A, Paint.Align.LEFT);
                inner.top += sh + 10 * u;
                missList = missOpen;
            }
            if (tacticalMode && !battle && tab == 0 && !missList && view == V_ITEMS) {
                // Quick objective strip on Auto (tap jumps to Guía -> Historia)
                StoryGuide.Chapter curCh = StoryGuide.at(state.optInt("gm", -1));
                float gh = (nar ? 56 : 46) * u;
                goalStripBox.set(inner.left, inner.top, inner.right, inner.top + gh);
                fill.setShader(null);
                fill.setColor(0xFF162A58);
                c.drawRoundRect(goalStripBox, 10 * u, 10 * u, fill);
                stroke.setColor(0x807FC8FF);
                stroke.setStrokeWidth(2 * u);
                c.drawRoundRect(goalStripBox, 10 * u, 10 * u, stroke);
                fitLabel(c, "Objetivo: " + curCh.title + "  ▸", goalStripBox.left + 16 * u,
                        goalStripBox.centerY() + 9 * u, 24 * u, goalStripBox.width() - 32 * u, 0xFFB8E0FF, Paint.Align.LEFT);
                inner.top += gh + 8 * u;
                // Live zone collectibles strip (detects current field_id & pending flyers/soldiers/weapons/materias!)
                ZoneCollectibles.Zone curZone = ZoneCollectibles.find(state);
                int pend = ZoneCollectibles.pendingCount(curZone, state);
                if (curZone != null && pend > 0) {
                    float zh = (nar ? 52 : 44) * u;
                    zoneStripBox.set(inner.left, inner.top, inner.right, inner.top + zh);
                    fill.setShader(null);
                    fill.setColor(0xFF143E32);
                    c.drawRoundRect(zoneStripBox, 10 * u, 10 * u, fill);
                    stroke.setColor(0x907CE8A8);
                    stroke.setStrokeWidth(2 * u);
                    c.drawRoundRect(zoneStripBox, 10 * u, 10 * u, stroke);
                    String zt = "★ " + curZone.name + ": " + pend + (pend == 1 ? " coleccionable/objeto aquí  ▸" : " coleccionables/objetos aquí  ▸");
                    fitLabel(c, zt, zoneStripBox.left + 16 * u, zoneStripBox.centerY() + 8 * u, 23 * u,
                            zoneStripBox.width() - 32 * u, 0xFFA8FFD0, Paint.Align.LEFT);
                    inner.top += zh + 10 * u;
                } else {
                    inner.top += 2 * u;
                }
            }
            if (tacticalMode && !missList && view == V_GUIDE) {
                float sh = (nar ? 62 : 52) * u, gap = 8 * u;
                float bw = (inner.width() - gap * (GUIDE_SUBS.length - 1)) / GUIDE_SUBS.length;
                for (int i = 0; i < GUIDE_SUBS.length; i++) {
                    float bx = inner.left + i * (bw + gap);
                    guideSubBoxes[i].set(bx, inner.top, bx + bw, inner.top + sh);
                    boolean sel = (i == guideSub);
                    if (sel) goldWindow(c, guideSubBoxes[i], true);
                    else {
                        fill.setShader(null);
                        fill.setColor(0xFF1A2858);
                        c.drawRoundRect(guideSubBoxes[i], 10 * u, 10 * u, fill);
                        stroke.setColor(0x60FFFFFF);
                        stroke.setStrokeWidth(2 * u);
                        c.drawRoundRect(guideSubBoxes[i], 10 * u, 10 * u, stroke);
                    }
                    fitLabel(c, GUIDE_SUBS[i], guideSubBoxes[i].centerX(), guideSubBoxes[i].centerY() + 9 * u, 24 * u, bw - 10 * u,
                            sel ? 0xFF2A1A00 : WHITE, Paint.Align.CENTER);
                }
                inner.top += sh + 10 * u;
            }
            if (tacticalMode && !missList && view == V_ITEMS) {
                float sh = (nar ? 56 : 48) * u, gap = 8 * u;
                float bw = (inner.width() - gap * (ITEM_FILTERS.length - 1)) / ITEM_FILTERS.length;
                for (int i = 0; i < ITEM_FILTERS.length; i++) {
                    float bx = inner.left + i * (bw + gap);
                    itemFilterBoxes[i].set(bx, inner.top, bx + bw, inner.top + sh);
                    boolean sel = (i == itemFilter);
                    if (sel) goldWindow(c, itemFilterBoxes[i], true);
                    else {
                        fill.setShader(null);
                        fill.setColor(0xFF1A2858);
                        c.drawRoundRect(itemFilterBoxes[i], 10 * u, 10 * u, fill);
                        stroke.setColor(0x60FFFFFF);
                        stroke.setStrokeWidth(2 * u);
                        c.drawRoundRect(itemFilterBoxes[i], 10 * u, 10 * u, stroke);
                    }
                    fitLabel(c, ITEM_FILTERS[i], itemFilterBoxes[i].centerX(), itemFilterBoxes[i].centerY() + 9 * u, 23 * u, bw - 10 * u,
                            sel ? 0xFF2A1A00 : WHITE, Paint.Align.CENTER);
                }
                inner.top += sh + 10 * u;
            }
            if (tacticalMode && !missList && view == V_MATERIA) {
                float sh = (nar ? 62 : 52) * u, gap = 8 * u;
                int totalBtns = MAT_SUBS.length + 1;
                float bw = (inner.width() - gap * (totalBtns - 1)) / totalBtns;
                for (int i = 0; i < MAT_SUBS.length; i++) {
                    float bx = inner.left + i * (bw + gap);
                    matSubBoxes[i].set(bx, inner.top, bx + bw, inner.top + sh);
                    boolean sel = (i == matSub);
                    if (sel) goldWindow(c, matSubBoxes[i], true);
                    else {
                        fill.setShader(null);
                        fill.setColor(0xFF1A2858);
                        c.drawRoundRect(matSubBoxes[i], 10 * u, 10 * u, fill);
                        stroke.setColor(0x60FFFFFF);
                        stroke.setStrokeWidth(2 * u);
                        c.drawRoundRect(matSubBoxes[i], 10 * u, 10 * u, stroke);
                    }
                    fitLabel(c, MAT_SUBS[i], matSubBoxes[i].centerX(), matSubBoxes[i].centerY() + 9 * u, 24 * u, bw - 10 * u,
                            sel ? 0xFF2A1A00 : WHITE, Paint.Align.CENTER);
                }
                float ox = inner.left + MAT_SUBS.length * (bw + gap);
                optBtnBox.set(ox, inner.top, inner.right, inner.top + sh);
                boolean canOpt = "field".equals(mode) || "world".equals(mode);
                fill.setShader(null);
                fill.setColor(canOpt ? 0xFF144A34 : 0xFF222838);
                c.drawRoundRect(optBtnBox, 10 * u, 10 * u, fill);
                stroke.setColor(canOpt ? 0xFF7CE8A8 : 0x50FFFFFF);
                stroke.setStrokeWidth(2.5f * u);
                c.drawRoundRect(optBtnBox, 10 * u, 10 * u, stroke);
                fitLabel(c, "Optimizar", optBtnBox.centerX(), optBtnBox.centerY() + 9 * u, 24 * u, optBtnBox.width() - 10 * u,
                        canOpt ? 0xFFA8FFD0 : DIM, Paint.Align.CENTER);
                inner.top += sh + 10 * u;
            }
            c.save();
            c.clipRect(panelBox.left + 4 * u, inner.top, panelBox.right - 4 * u, panelBox.bottom - 4 * u);
            float maxScroll = Math.max(0, contentH[view] - inner.height());
            scroll[view] = Math.max(0, Math.min(maxScroll, scroll[view]));
            float y0 = inner.top - scroll[view];
            toggleBoxes.clear();
            toggleCmds.clear();
            float end;
            if (missList) end = drawMissables(c, inner, y0, u, ms);
            else switch (view) {
            case V_ENEMIES: end = drawEnemies(c, inner, y0, u); break;
            case V_GUIDE: end = drawGuidePanel(c, inner, y0, u); break;
            case V_MATERIA: end = drawMateria(c, inner, y0, u); break;
            case V_MAP: drawMap(c, inner, u); end = y0 + inner.height(); scroll[view] = 0; break;
            case V_KEYS: end = drawList(c, inner, y0, u, state.optJSONArray("keys"), false); break;
            case V_STATUSES: end = drawStatusGuide(c, inner, y0, u); break;
            case V_EXTRAS: end = drawExtras(c, inner, y0, u); break;
            default:
                if (tacticalMode && itemFilter == 3) end = drawList(c, inner, y0, u, state.optJSONArray("keys"), false);
                else end = drawList(c, inner, y0, u, state.optJSONArray("inv"), true);
                break;
            }
            contentH[view] = end - y0;
            c.restore();
            if (contentH[view] > inner.height() + 1) {     // a scroll thumb
                float trackH = panelBox.height() - 40 * u, th = Math.max(40 * u, trackH * inner.height() / contentH[view]);
                float ty = panelBox.top + 20 * u + (trackH - th) * (scroll[view] / Math.max(1, contentH[view] - inner.height()));
                fill.setColor(0x60FFFFFF);
                r.set(panelBox.right - 12 * u, ty, panelBox.right - 7 * u, ty + th);
                c.drawRoundRect(r, 3 * u, 3 * u, fill);
            }
            }
        }
        drawDeck(c, W, u, pad, deckT, deckH, battle);
        if (optPopupOpen) drawOptPopup(c, W, H, u);
        else if (statusPopup != null) drawStatusPopup(c, W, H, u, statusPopup);
        else if (enemyPopupKind != null) drawEnemyPopup(c, W, H, u);
        if (flash != null && System.currentTimeMillis() < flashUntil) {
            float fy = deckT - 22 * u;
            float fw = measure(flash, 36 * u) + 40 * u;
            fill.setShader(null);
            fill.setColor(0xD0000000);
            r.set(W / 2 - fw / 2, fy - 44 * u, W / 2 + fw / 2, fy + 14 * u);
            c.drawRoundRect(r, 12 * u, 12 * u, fill);
            label(c, flash, W / 2, fy, 36 * u, 0xFFFFE060, Paint.Align.CENTER);
        }
    }

    private int resolveView(String mode) {
        if (tab > 0) {
            if (tacticalMode) {
                // TABS_ES: 0=Auto, 1=Guía, 2=Materias, 3=Mapa, 4=Objetos, 5=Estados, 6=Extras
                switch (tab) {
                case 1: return V_GUIDE;
                case 2: return V_MATERIA;
                case 3: return V_MAP;
                case 4: return V_ITEMS;
                case 5: return V_STATUSES;
                case 6: return V_EXTRAS;
                default: return V_ITEMS;
                }
            } else {
                // TABS: 0=Auto, 1=Materia, 2=Map, 3=Items, 4=Key items, 5=Extras
                switch (tab) {
                case 1: return V_MATERIA;
                case 2: return V_MAP;
                case 3: return V_ITEMS;
                case 4: return V_KEYS;
                case 5: return V_EXTRAS;
                default: return V_ITEMS;
                }
            }
        }
        if ("battle".equals(mode)) return V_ENEMIES;
        if ("world".equals(mode)) return V_MAP;
        return V_ITEMS;
    }

    private void drawHeader(Canvas c, float l, float t, float rr, float b, float u) {
        window(c, l, t, rr, b);
        float h = b - t;
        final boolean nar = narrow();
        final float l0 = l, r0 = rr;   // the second row (narrow) keeps the whole width
        if (onHide != null) {          // Side by side: hide the panels, on the edge next to the game
            float hs = nar ? 56 * u : Math.min(h - 24 * u, 72 * u);
            float hx = hideAtLeft ? l + 12 * u : rr - 12 * u - hs;
            hideBox.set(hx, t + 12 * u, hx + hs, t + 12 * u + hs);
            drawHideButton(c, hideBox, u);
            if (hideAtLeft) l = hideBox.right - 6 * u; else rr = hideBox.left - 6 * u;
        } else hideBox.setEmpty();
        {                              // the book, top right: Pixel Guide on this screen
            float s = (nar ? 72 * u : h) - 24 * u, bw = s * 1.25f;
            bookBox.set(rr - 14 * u - bw, t + 12 * u, rr - 14 * u, t + 12 * u + s);
            if (bookPressed) {
                fill.setShader(null);
                fill.setColor(0x55FFFFFF);
                c.drawRoundRect(bookBox, 12 * u, 12 * u, fill);
            }
            drawBook(c, bookBox, u);
            if (guide == null) {       // not installed: a download badge (tap to install)
                float br = 14 * u, bx = bookBox.right - br, by = bookBox.bottom - br;
                fill.setColor(GuideInstaller.busy ? 0xFFE0B020 : 0xFF40B060);
                c.drawCircle(bx, by, br, fill);
                stroke.setColor(Color.WHITE);
                stroke.setStrokeWidth(3.5f * u);
                c.drawLine(bx, by - br * 0.55f, bx, by + br * 0.45f, stroke);
                c.drawLine(bx - br * 0.45f, by, bx, by + br * 0.45f, stroke);
                c.drawLine(bx + br * 0.45f, by, bx, by + br * 0.45f, stroke);
            }
        }
        String gil = grouped(state.optLong("gil")) + " G", time = clock(state.optLong("time"));
        String timeLbl = tacticalMode ? "Tiempo" : "Time";
        String gilLbl = tacticalMode ? "Guiles" : "Gil";
        if (nar) {                     // the location beside the book; time and gil below it
            String where = state.optString("loc");
            fitLabel(c, where.isEmpty() ? "-" : where, l + 24 * u, t + 56 * u, 40 * u, bookBox.left - l - 40 * u, WHITE, Paint.Align.LEFT);
            float y = t + h - 26 * u;
            label(c, timeLbl, l0 + 24 * u, y, 24 * u, LABEL, Paint.Align.LEFT);
            label(c, time, l0 + 24 * u + measure(timeLbl + " ", 24 * u), y, 34 * u, WHITE, Paint.Align.LEFT);
            label(c, gil, r0 - 24 * u, y, 34 * u, GOLD, Paint.Align.RIGHT);
            label(c, gilLbl, r0 - 24 * u - measure(gil + " ", 34 * u), y, 24 * u, LABEL, Paint.Align.RIGHT);
            return;
        }
        float gx = bookBox.left - 34 * u, gw = Math.max(measure(gil, 36 * u), measure(gilLbl, 24 * u));
        label(c, gilLbl, gx - gw, t + 36 * u, 24 * u, LABEL, Paint.Align.LEFT);
        label(c, gil, gx - gw, t + 76 * u, 36 * u, GOLD, Paint.Align.LEFT);
        float tx = gx - gw - 34 * u, tw = Math.max(measure(time, 36 * u), measure(timeLbl, 24 * u));
        label(c, timeLbl, tx - tw, t + 36 * u, 24 * u, LABEL, Paint.Align.LEFT);
        label(c, time, tx - tw, t + 76 * u, 36 * u, WHITE, Paint.Align.LEFT);
        String where = state.optString("loc");
        fitLabel(c, where.isEmpty() ? "-" : where, l + 24 * u, t + h / 2 + 15 * u, 44 * u, tx - tw - l - 50 * u, WHITE, Paint.Align.LEFT);
    }

    private void drawTabs(Canvas c, float l, float t, float rr, float b, float u) {
        String[] tabs = activeTabs();
        for (RectF tb : tabBoxes) tb.setEmpty();
        float gap = 10 * u, small = 70 * u;
        int rows = narrow() ? 2 : 1, first = rows == 1 ? tabs.length + 1 : 4;   // narrow: 4 tabs, then the rest and «
        float rowH = (b - t - gap * (rows - 1)) / rows;
        for (int i = 0; i <= tabs.length; i++) {
            int row = i < first ? 0 : 1, from = row == 0 ? 0 : first, to = row == 0 ? first : tabs.length + 1;
            boolean last = to == tabs.length + 1;       // the row with « at its end
            int n = to - from - (last ? 1 : 0);
            float w = (rr - l - (last ? small + gap * n : gap * (n - 1))) / n;
            float x0 = l + (i - from) * (w + gap), x1 = i < tabs.length ? x0 + w : rr, y0 = t + row * (rowH + gap);
            RectF box = tabBoxes[i];
            box.set(x0, y0, x1, y0 + rowH);
            boolean sel = i < tabs.length && i == tab;
            if (sel) goldWindow(c, box, true);
            else window(c, box.left, box.top, box.right, box.bottom);
            if (i == pressedTab) {
                fill.setColor(0x40FFFFFF);
                c.drawRoundRect(box, 14 * u, 14 * u, fill);
            }
            String s = i < tabs.length ? tabs[i] : (wide ? "»" : "«");
            fitLabel(c, s, box.centerX(), box.centerY() + 11 * u, 30 * u, box.width() - 14 * u, sel ? 0xFF2A1A00 : WHITE, Paint.Align.CENTER);
        }
    }

    private static final int[] PORTRAIT = { 0xFF7A6430, 0xFF5A4636, 0xFF7A3446, 0xFF8A3A6A, 0xFF8A4020,
                                            0xFF3A6A3A, 0xFF4A4A7A, 0xFF6A1A22, 0xFF3A5A7A };

    /** The party: a card each (portrait letter, name, Lv, HP, MP or ATB, Limit). */
    private void drawParty(Canvas c, float l, float t, float rr, float b, float u, boolean battle, int slots) {
        JSONArray party = state.optJSONArray("party");
        int n = party == null ? 0 : party.length();
        float gap = 12 * u, cardH = Math.min(260 * u, (b - t - (slots - 1) * gap) / slots);
        for (int i = 0; i < slots; i++) {
            float ct = t + i * (cardH + gap), cb = ct + cardH;
            window(c, l, ct, rr, cb);
            JSONObject m = i < n ? party.optJSONObject(i) : null;
            if (m == null) continue;
            String name = m.optString("name");
            int id = m.optInt("id");
            android.graphics.Bitmap[] faces = portraits;
            android.graphics.Bitmap[] modded = gameFaces;
            android.graphics.Bitmap face = modded != null && id >= 0 && id < modded.length && modded[id] != null ? modded[id] : faces != null && id >= 0 && id < faces.length ? faces[id] : null;
            // the game's own face (84 x 96) where the files have it, else a letter tile
            float ph = Math.min(cardH - 36 * u, 120 * u);
            float ps = face != null ? Math.min(ph, ph * face.getWidth() / face.getHeight()) : Math.min(92 * u, ph);
            float px = l + 18 * u, py = ct + (cardH - (face != null ? ph : ps)) / 2;
            fill.setShader(null);
            r.set(px, py, px + ps, py + (face != null ? ph : ps));
            if (face != null) {
                c.save();
                android.graphics.Path clip = new android.graphics.Path();
                clip.addRoundRect(r, 8 * u, 8 * u, android.graphics.Path.Direction.CW);
                c.clipPath(clip);
                fill.setColor(0xFF101830);   // behind a picture with see-through parts
                c.drawRect(r, fill);
                c.drawBitmap(face, null, r, mapPaint);
                c.restore();
            } else {
                fill.setColor(PORTRAIT[Math.max(0, Math.min(8, id))]);
                c.drawRoundRect(r, 8 * u, 8 * u, fill);
                label(c, name.isEmpty() ? "?" : name.substring(0, 1), px + ps / 2, py + ps / 2 + ps * 0.2f, ps * 0.58f, WHITE, Paint.Align.CENTER);
            }
            stroke.setColor(0xFFDCDCF0);
            stroke.setStrokeWidth(3 * u);
            c.drawRoundRect(r, 8 * u, 8 * u, stroke);
            float x = px + ps + 18 * u, xr = rr - 18 * u;
            String lvText = (tacticalMode ? "Nv " : "Lv ") + m.optInt("lv");
            label(c, lvText, xr, ct + 48 * u, 25 * u, LABEL, Paint.Align.RIGHT);
            float rightUsed = measure(lvText, 25 * u) + 10 * u;
            JSONArray bloot = state.optJSONArray("bloot");
            int battleExp = bloot != null ? bloot.optInt(0) : 0;
            int expn = m.optInt("expn", 0);
            int curHp = m.optInt("hp");
            if (tacticalMode && battle && battleExp > 0 && expn > 0 && battleExp >= expn && curHp > 0) {
                String lvlUp = "¡NIVEL+!";
                float lw2 = measure(lvlUp, 19 * u) + 14 * u;
                float lbx = xr - rightUsed - lw2;
                r.set(lbx, ct + 24 * u, lbx + lw2, ct + 50 * u);
                fill.setShader(null);
                fill.setColor(0xFF144A34);
                c.drawRoundRect(r, 8 * u, 8 * u, fill);
                stroke.setColor(0xFF7CE8A8);
                stroke.setStrokeWidth(1.5f * u);
                c.drawRoundRect(r, 8 * u, 8 * u, stroke);
                label(c, lvlUp, r.centerX(), ct + 43 * u, 19 * u, 0xFFA8FFD0, Paint.Align.CENTER);
                rightUsed += lw2 + 6 * u;
            }
            if (tacticalMode && m.optInt("back", 0) == 1) {
                String rowBadge = "ATRÁS";
                float rw = measure(rowBadge, 19 * u) + 14 * u;
                float rbx = xr - rightUsed - rw;
                r.set(rbx, ct + 24 * u, rbx + rw, ct + 50 * u);
                fill.setShader(null);
                fill.setColor(0xFF4A3A14);
                c.drawRoundRect(r, 8 * u, 8 * u, fill);
                stroke.setColor(0xFFFFD060);
                stroke.setStrokeWidth(1.5f * u);
                c.drawRoundRect(r, 8 * u, 8 * u, stroke);
                label(c, rowBadge, r.centerX(), ct + 43 * u, 19 * u, 0xFFFFE08A, Paint.Align.CENTER);
                rightUsed += rw + 6 * u;
            }
            fitLabel(c, name, x, ct + 48 * u, 34 * u, xr - x - rightUsed - 8 * u, WHITE, Paint.Align.LEFT);
            List<String> pStatuses = tacticalMode ? strings(m.optJSONArray("status")) : java.util.Collections.emptyList();
            List<String> pDefs = new ArrayList<>();
            if (tacticalMode && battle) {
                for (String d : strings(m.optJSONArray("defabs"))) pDefs.add("Abs:" + StatusGuide.elementEs(d));
                for (String d : strings(m.optJSONArray("defnull"))) pDefs.add("Anu:" + StatusGuide.elementEs(d));
                for (String d : strings(m.optJSONArray("defst"))) {
                    pDefs.add("Ribbon".equals(d) ? "Cinta" : "Inm:" + StatusGuide.statusNameEs(d));
                }
            }
            boolean hasBottomChips = !pStatuses.isEmpty() || !pDefs.isEmpty();
            int hp = curHp, mhp = Math.max(1, m.optInt("mhp"));
            double hf = (double) hp / mhp;
            float stSpace = hasBottomChips ? 38 * u : 0;
            float lw = 58 * u, bx = x + lw, bw = xr - bx - 98 * u;
            float rowH = Math.min(hasBottomChips ? 34 * u : 42 * u, (cb - ct - 68 * u - stSpace) / 3f);
            float y = ct + 58 * u + rowH * 0.72f;
            label(c, tacticalMode ? "PG" : "HP", x, y, 23 * u, LABEL, Paint.Align.LEFT);
            bar(c, bx, y - 13 * u, bw, 11 * u, hf, hf <= 0.25 ? 0xFFE0B020 : 0xFF5EC8F0, hf <= 0.25 ? 0xFFF0D060 : 0xFF2F6FD8);
            String hpDisp = (tacticalMode && battle) ? (hpPct(hp, mhp) + "%") : String.valueOf(hp);
            int hpCol = hp <= 0 ? 0xFFFF6868 : (hf <= 0.25 ? LOW : WHITE);
            label(c, hpDisp, xr, y, 25 * u, hpCol, Paint.Align.RIGHT);
            y += rowH;
            int atb = m.optInt("atb", -1);
            int mp = m.optInt("mp"), mmp = Math.max(1, m.optInt("mmp"));
            if (battle && atb >= 0) {
                boolean ready = atb >= 65000;
                label(c, tacticalMode ? "BTC" : "ATB", x, y, 23 * u, LABEL, Paint.Align.LEFT);
                bar(c, bx, y - 13 * u, bw, 11 * u, atb / 65535.0, 0xFFF0E070, 0xFFC09020);
                if (ready) label(c, tacticalMode ? "LISTO" : "READY", xr, y, 23 * u, GOLD, Paint.Align.RIGHT);
                else if (tacticalMode) label(c, "PM " + mp, xr, y, 22 * u, 0xFF8CE89C, Paint.Align.RIGHT);
            } else {
                label(c, tacticalMode ? "PM" : "MP", x, y, 23 * u, LABEL, Paint.Align.LEFT);
                bar(c, bx, y - 13 * u, bw, 11 * u, (double) mp / mmp, 0xFF7CE07C, 0xFF2E9E4E);
                label(c, String.valueOf(mp), xr, y, 25 * u, WHITE, Paint.Align.RIGHT);
            }
            y += rowH;
            if (y < cb - (hasBottomChips ? 38 * u : 8 * u)) {
                int lim = m.optInt("limit");
                label(c, "LMT", x, y, 23 * u, LABEL, Paint.Align.LEFT);
                bar(c, bx, y - 13 * u, bw, 11 * u, lim / 255.0, 0xFFF07FB0, 0xFFC0306E);
                String ltxt = lim >= 255 ? (tacticalMode ? "LÍMITE" : "LIMIT") : (tacticalMode ? "Nv " : "Lv ") + m.optInt("limlv");
                label(c, ltxt, xr, y, 23 * u, lim >= 255 ? 0xFFFF90C8 : DIM, Paint.Align.RIGHT);
            }
            if (hasBottomChips) {
                float cx = x, cy = cb - 36 * u, ch = 28 * u, csize = 19 * u;
                for (String sk : pStatuses) {
                    String sname = StatusGuide.statusNameEs(sk);
                    boolean pos = StatusGuide.isPositive(sk);
                    float cw = measure(sname, csize) + 16 * u;
                    if (cx + cw > xr + 2 * u) break;
                    RectF box = new RectF(cx, cy, cx + cw, cy + ch);
                    fill.setShader(null);
                    fill.setColor(pos ? 0xFF0E4A50 : 0xFF6A1E1E);
                    c.drawRoundRect(box, 14 * u, 14 * u, fill);
                    int tc = pos ? 0xFF8AF0F0 : 0xFFFFD080;
                    stroke.setColor(tc & 0x90FFFFFF);
                    stroke.setStrokeWidth(1.5f * u);
                    c.drawRoundRect(box, 14 * u, 14 * u, stroke);
                    label(c, sname, box.centerX(), cy + 20 * u, csize, tc, Paint.Align.CENTER);
                    statusChipHits.add(new StatusChipHit(box, sk));
                    cx += cw + 5 * u;
                }
                for (String df : pDefs) {
                    float cw = measure(df, csize) + 14 * u;
                    if (cx + cw > xr + 2 * u) break;
                    RectF box = new RectF(cx, cy, cx + cw, cy + ch);
                    fill.setShader(null);
                    fill.setColor(0xFF1A3058);
                    c.drawRoundRect(box, 14 * u, 14 * u, fill);
                    stroke.setColor(0x8090C8FF);
                    stroke.setStrokeWidth(1.5f * u);
                    c.drawRoundRect(box, 14 * u, 14 * u, stroke);
                    label(c, df, box.centerX(), cy + 20 * u, csize, 0xFFA8D8FF, Paint.Align.CENTER);
                    cx += cw + 5 * u;
                }
            }
        }
    }

    // ---- panels -------------------------------------------------------------------------------

    private void divider(Canvas c, RectF in, float y, float u) {
        fill.setShader(null);
        fill.setColor(DIVIDER);
        c.drawRect(in.left, y, in.right, y + 2 * u, fill);
    }

    private static List<String> strings(JSONArray a) {
        List<String> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) {
            String s = a.optString(i);
            if (!s.isEmpty() && !out.contains(s)) out.add(s);   // two drop slots can hold the same item
        }
        return out;
    }

    /** A row: a label on the left and chips (or plain text) packed from the right, wrapping. */
    private float chipRow(Canvas c, RectF in, float y, float u, String name, List<String> items, int chipFill,
                          int chipText, boolean chips) {
        float rowH = 54 * u, size = 28 * u, chipPad = 14 * u, gap = 10 * u;
        float labelW = measure(name, 30 * u) + 30 * u;
        label(c, name, in.left, y + 37 * u, 30 * u, LABEL, Paint.Align.LEFT);
        if (items.isEmpty()) {
            label(c, "-", in.right, y + 37 * u, 30 * u, DIM, Paint.Align.RIGHT);
            divider(c, in, y + rowH, u);
            return y + rowH + 2 * u;
        }
        float x = in.right, line = 0, minX = in.left + labelW;
        if (!chips) {
            fitLabel(c, android.text.TextUtils.join(" · ", items), in.right, y + 37 * u, 30 * u, in.right - minX, chipText, Paint.Align.RIGHT);
            divider(c, in, y + rowH, u);
            return y + rowH + 2 * u;
        }
        for (String s : items) {
            float w = measure(s, size) + 2 * chipPad;
            if (x - w < minX && x < in.right) { line++; x = in.right; }
            float cy = y + 8 * u + line * (rowH - 6 * u);
            r.set(x - w, cy, x, cy + 40 * u);
            fill.setShader(null);
            fill.setColor(chipFill);
            c.drawRoundRect(r, 20 * u, 20 * u, fill);
            stroke.setColor(chipText & 0x90FFFFFF);
            stroke.setStrokeWidth(2 * u);
            c.drawRoundRect(r, 20 * u, 20 * u, stroke);
            label(c, s, x - w / 2, cy + 29 * u, size, chipText, Paint.Align.CENTER);
            x -= w + gap;
        }
        float h = rowH + line * (rowH - 6 * u);
        divider(c, in, y + h, u);
        return y + h + 2 * u;
    }

    private List<String> translateElements(List<String> raw) {
        if (!tacticalMode) return raw;
        List<String> out = new ArrayList<>(raw.size());
        for (String s : raw) out.add(StatusGuide.elementEs(s));
        return out;
    }

    /** Status chips with clickable hitboxes for the Spanish Status Guide tooltip. */
    private float statusChipRow(Canvas c, RectF in, float y, float u, String name, List<String> keys,
                                boolean colorByPolarity, int defaultFill, int defaultText) {
        float rowH = 54 * u, size = 26 * u, chipPad = 14 * u, gap = 10 * u;
        float labelW = measure(name, 30 * u) + 26 * u;
        label(c, name, in.left, y + 37 * u, 30 * u, LABEL, Paint.Align.LEFT);
        if (keys.isEmpty()) {
            label(c, "-", in.right, y + 37 * u, 30 * u, DIM, Paint.Align.RIGHT);
            divider(c, in, y + rowH, u);
            return y + rowH + 2 * u;
        }
        float x = in.right, line = 0, minX = in.left + labelW;
        for (String k : keys) {
            String disp = tacticalMode ? StatusGuide.statusNameEs(k) : k;
            float w = measure(disp, size) + 2 * chipPad;
            if (x - w < minX && x < in.right) { line++; x = in.right; }
            float cy = y + 8 * u + line * (rowH - 6 * u);
            RectF box = new RectF(x - w, cy, x, cy + 40 * u);
            boolean pos = colorByPolarity && StatusGuide.isPositive(k);
            int bg = colorByPolarity ? (pos ? 0xFF0E4A50 : 0xFF5A2A0A) : defaultFill;
            int fg = colorByPolarity ? (pos ? 0xFF8AF0F0 : 0xFFFFE080) : defaultText;
            fill.setShader(null);
            fill.setColor(bg);
            c.drawRoundRect(box, 20 * u, 20 * u, fill);
            stroke.setColor(fg & 0x90FFFFFF);
            stroke.setStrokeWidth(2 * u);
            c.drawRoundRect(box, 20 * u, 20 * u, stroke);
            label(c, disp, box.centerX(), cy + 29 * u, size, fg, Paint.Align.CENTER);
            if (tacticalMode && box.bottom > panelBox.top && box.top < panelBox.bottom) {
                statusChipHits.add(new StatusChipHit(box, k));
            }
            x -= w + gap;
        }
        float h = rowH + line * (rowH - 6 * u);
        divider(c, in, y + h, u);
        return y + h + 2 * u;
    }

    private static int hpPct(int hp, int mhp) {
        if (hp <= 0 || mhp <= 0) return 0;
        int p = (int) Math.round(100.0 * hp / mhp);
        return Math.max(1, Math.min(100, p));
    }

    private static int enemyBarHi(double f) {
        if (f <= 0.20) return 0xFFFF6860;
        if (f <= 0.50) return 0xFFF5C84A;
        return 0xFF60D070;
    }

    private static int enemyBarLo(double f) {
        if (f <= 0.20) return 0xFFC02828;
        if (f <= 0.50) return 0xFFC88818;
        return 0xFF2E9E4E;
    }

    /** Battle: each kind of enemy once (HP of each), then what Sense would tell about it. */
    private float drawEnemies(Canvas c, RectF in, float y, float u) {
        JSONArray en = state.optJSONArray("enemies");
        if (en == null || en.length() == 0) {
            String empty = "battle".equals(state.optString("mode"))
                    ? (tacticalMode ? "No quedan enemigos" : "No enemies left")
                    : (tacticalMode ? "Los detalles de enemigos aparecen en combate" : "Enemy details show here in battle");
            label(c, empty, in.centerX(), in.top + 70 * u, 30 * u, DIM, Paint.Align.CENTER);
            return y + 100 * u;
        }
        Map<String, List<JSONObject>> kinds = new LinkedHashMap<>();
        for (int i = 0; i < en.length(); i++) {
            JSONObject e = en.optJSONObject(i);
            if (e == null) continue;
            String k = e.optString("name");
            if (k.isEmpty()) k = "#" + e.optInt("slot");
            List<JSONObject> l = kinds.get(k);
            if (l == null) kinds.put(k, l = new ArrayList<>());
            l.add(e);
        }
        if (tacticalMode) {
            return drawEnemiesCompact(c, in, y, u, kinds);
        }
        boolean firstKind = true;
        for (Map.Entry<String, List<JSONObject>> k : kinds.entrySet()) {
            JSONObject e = k.getValue().get(0);
            if (!firstKind) y += 18 * u;
            firstKind = false;
            float nameW = measure(k.getKey(), 38 * u);
            label(c, k.getKey(), in.left, y + 42 * u, 38 * u, WHITE, Paint.Align.LEFT);
            label(c, (tacticalMode ? "Nv " : "Lv ") + e.optInt("lv"), in.left + nameW + 14 * u, y + 42 * u, 30 * u, LABEL, Paint.Align.LEFT);
            boolean many = k.getValue().size() > 1;
            if (many) y += 56 * u;
            int nth = 0;
            for (JSONObject one : k.getValue()) {
                int hp = one.optInt("hp"), mhp = Math.max(1, one.optInt("mhp"));
                String hpText = grouped(hp) + " / " + grouped(mhp);
                if (many) {                           // one line each: A, B, C ... and HP
                    label(c, String.valueOf((char) ('A' + nth++)), in.left, y + 30 * u, 26 * u, LABEL, Paint.Align.LEFT);
                    label(c, hpText, in.right, y + 30 * u, 28 * u, hp > 0 ? WHITE : DIM, Paint.Align.RIGHT);
                    bar(c, in.left + 40 * u, y + 18 * u, in.width() - 40 * u - measure("99,999 / 99,999", 28 * u) - 20 * u, 14 * u,
                        (double) hp / mhp, 0xFF60D070, 0xFF9AE88A);
                    y += 42 * u;
                    if (tacticalMode) {
                        List<String> ost = strings(one.optJSONArray("status"));
                        if (!ost.isEmpty()) {
                            float cx = in.left + 40 * u, ch = 30 * u, csz = 21 * u;
                            for (String sk : ost) {
                                String sn = StatusGuide.statusNameEs(sk);
                                boolean pos = StatusGuide.isPositive(sk);
                                float cw = measure(sn, csz) + 18 * u;
                                if (cx + cw > in.right) break;
                                RectF box = new RectF(cx, y, cx + cw, y + ch);
                                fill.setShader(null);
                                fill.setColor(pos ? 0xFF0E4A50 : 0xFF5A2A0A);
                                c.drawRoundRect(box, 15 * u, 15 * u, fill);
                                int fg = pos ? 0xFF8AF0F0 : 0xFFFFE080;
                                stroke.setColor(fg & 0x90FFFFFF);
                                stroke.setStrokeWidth(1.5f * u);
                                c.drawRoundRect(box, 15 * u, 15 * u, stroke);
                                label(c, sn, box.centerX(), y + 22 * u, csz, fg, Paint.Align.CENTER);
                                if (box.bottom > panelBox.top && box.top < panelBox.bottom) statusChipHits.add(new StatusChipHit(box, sk));
                                cx += cw + 6 * u;
                            }
                            y += 38 * u;
                        }
                    }
                } else {
                    label(c, hpText, in.right, y + 42 * u, 34 * u, WHITE, Paint.Align.RIGHT);
                    bar(c, in.left, y + 60 * u, in.width(), 18 * u, (double) hp / mhp, 0xFF60D070, 0xFF9AE88A);
                    y += 92 * u;
                }
            }
            y = chipRow(c, in, y, u, tacticalMode ? "Débil" : "Weak", translateElements(strings(e.optJSONArray("weak"))), 0xFF6A1E1E, 0xFFFF9A8A, true);
            List<String> abs = translateElements(strings(e.optJSONArray("absorb")));
            if (!abs.isEmpty()) y = chipRow(c, in, y, u, tacticalMode ? "Absorbe" : "Absorbs", abs, 0xFF0E4A50, 0xFF8AF0F0, true);
            List<String> vd = translateElements(strings(e.optJSONArray("void")));
            if (!vd.isEmpty()) y = chipRow(c, in, y, u, tacticalMode ? "Anula" : "Void", vd, 0xFF2A2E3E, 0xFFD0D4E0, true);
            List<String> hv = translateElements(strings(e.optJSONArray("half")));
            if (!hv.isEmpty()) y = chipRow(c, in, y, u, tacticalMode ? "Mitad" : "Halves", hv, 0xFF1E3060, 0xFFA8C4FF, true);
            List<String> stealList = strings(e.optJSONArray("steal"));
            boolean rareSteal = false;
            if (tacticalMode) {
                List<String> marked = new ArrayList<>(stealList.size());
                for (String s : stealList) {
                    if (EnemySkillGuide.isRareLoot(s)) { marked.add("★ " + s); rareSteal = true; }
                    else marked.add(s);
                }
                stealList = marked;
            }
            y = chipRow(c, in, y, u, tacticalMode ? (rareSteal ? "★ Robar" : "Robar") : "Steal",
                    stealList, rareSteal ? 0xFF5A4208 : 0, rareSteal ? 0xFFFFE860 : GOLD, rareSteal);
            y = chipRow(c, in, y, u, tacticalMode ? "Botín" : "Drops", strings(e.optJSONArray("drop")), 0, WHITE, false);
            String morph = e.optString("morph");
            if (!morph.isEmpty()) {
                boolean rareMorph = tacticalMode && EnemySkillGuide.isRareLoot(morph);
                y = chipRow(c, in, y, u, tacticalMode ? (rareMorph ? "★ Morfo" : "Morfo") : "Morph",
                        java.util.Collections.singletonList(rareMorph ? "★ " + morph : morph),
                        rareMorph ? 0xFF42185A : 0, rareMorph ? 0xFFF0C0FF : 0xFFE0B0FF, rareMorph);
            }
            List<String> imm = strings(e.optJSONArray("immune"));
            if (!imm.isEmpty()) y = statusChipRow(c, in, y, u, tacticalMode ? "Inmune" : "Immune", imm, false, 0xFF2A2E3E, 0xFFC0C4D0);
            if (!many || !tacticalMode) {
                List<String> st = strings(e.optJSONArray("status"));
                if (!st.isEmpty()) y = statusChipRow(c, in, y, u, tacticalMode ? "Estados" : "Status", st, tacticalMode, 0xFF4A3A0A, 0xFFFFE080);
            }
        }
        return y + 10 * u;
    }

    /** Compact tactical grid view for enemies: real bestiary renders, % HP, zero-scroll cards + tap for detail sheet. */
    private float drawEnemiesCompact(Canvas c, RectF in, float y, float u, Map<String, List<JSONObject>> kinds) {
        // 1. Slim live loot + hint strip
        JSONArray bloot = state.optJSONArray("bloot");
        boolean hasLoot = bloot != null && (bloot.optInt(0) > 0 || bloot.optInt(1) > 0 || bloot.optInt(2) > 0);
        if (hasLoot) {
            RectF lb = new RectF(in.left, y + 2 * u, in.right, y + 38 * u);
            fill.setShader(null);
            fill.setColor(0xFF14244C);
            c.drawRoundRect(lb, 8 * u, 8 * u, fill);
            stroke.setColor(0x558FB4E8);
            stroke.setStrokeWidth(1.5f * u);
            c.drawRoundRect(lb, 8 * u, 8 * u, stroke);
            String lt = "+" + grouped(bloot.optLong(0)) + " EXP · +" + grouped(bloot.optLong(1)) + " AP · +" + grouped(bloot.optLong(2)) + " G";
            String hint = "Toca tarjeta → Ficha ▸";
            float hintW = measure(hint, 19 * u) + 14 * u;
            if (lb.width() > 480 * u) {
                label(c, hint, lb.right - 12 * u, lb.centerY() + 7 * u, 19 * u, 0xFF90B8E8, Paint.Align.RIGHT);
                fitLabel(c, lt, lb.left + 12 * u, lb.centerY() + 7 * u, 21 * u, lb.width() - hintW - 22 * u, 0xFFB8E0FF, Paint.Align.LEFT);
            } else {
                fitLabel(c, lt, lb.centerX(), lb.centerY() + 7 * u, 20 * u, lb.width() - 16 * u, 0xFFB8E0FF, Paint.Align.CENTER);
            }
            y += 44 * u;
        }
        // 2. Learnable Enemy Skill banner (only when relevant)
        int esMask = state.optInt("eskill", 0);
        int esEq = state.optInt("eskill_eq", -1);
        List<String> esAlerts = new ArrayList<>();
        for (String enemyName : kinds.keySet()) {
            for (EnemySkillGuide.Skill sk : EnemySkillGuide.unlearnedFromEnemy(enemyName, esMask)) {
                String note = sk.name + " (" + enemyName + (sk.manip ? " · Manip." : "") + ")";
                if (!esAlerts.contains(note)) esAlerts.add(note);
            }
        }
        if (!esAlerts.isEmpty()) {
            String txt = "¡Hab. Enemiga!: " + android.text.TextUtils.join(" | ", esAlerts)
                    + (esEq < 0 ? " [Sin equipar]" : "");
            List<String> alines = wrap(txt, 20 * u, in.width() - 24 * u);
            float ah = 14 * u + alines.size() * 25 * u;
            RectF ab = new RectF(in.left, y, in.right, y + ah);
            fill.setShader(null);
            fill.setColor(0xFF4A3808);
            c.drawRoundRect(ab, 8 * u, 8 * u, fill);
            stroke.setColor(0xFFFFD24A);
            stroke.setStrokeWidth(2 * u);
            c.drawRoundRect(ab, 8 * u, 8 * u, stroke);
            float ay = ab.top + 22 * u;
            for (String al : alines) {
                label(c, al, ab.left + 12 * u, ay, 20 * u, 0xFFFFE880, Paint.Align.LEFT);
                ay += 25 * u;
            }
            y += ah + 8 * u;
        }

        // 3. Adaptive compact card grid (1 col if single kind or narrow; 2 cols when 2-3 kinds)
        List<Map.Entry<String, List<JSONObject>>> entries = new ArrayList<>(kinds.entrySet());
        int total = entries.size();
        boolean twoCol = total >= 2 && in.width() >= 520 * u;
        float gap = 10 * u;
        int idx = 0;
        while (idx < total) {
            boolean pair = twoCol && (idx + 1 < total);
            if (pair) {
                float cw = (in.width() - gap) / 2f;
                Map.Entry<String, List<JSONObject>> eL = entries.get(idx);
                Map.Entry<String, List<JSONObject>> eR = entries.get(idx + 1);
                float hL = measureEnemyCardH(eL.getValue(), cw, true, u);
                float hR = measureEnemyCardH(eR.getValue(), cw, true, u);
                float rowH = Math.max(hL, hR);
                drawEnemyCard(c, new RectF(in.left, y, in.left + cw, y + rowH), eL.getKey(), eL.getValue(), true, u);
                drawEnemyCard(c, new RectF(in.left + cw + gap, y, in.right, y + rowH), eR.getKey(), eR.getValue(), true, u);
                y += rowH + gap;
                idx += 2;
            } else {
                Map.Entry<String, List<JSONObject>> eOne = entries.get(idx);
                float rowH = measureEnemyCardH(eOne.getValue(), in.width(), false, u);
                drawEnemyCard(c, new RectF(in.left, y, in.right, y + rowH), eOne.getKey(), eOne.getValue(), false, u);
                y += rowH + gap;
                idx += 1;
            }
        }
        return y + 4 * u;
    }

    private static final class MiniTag {
        final String text; final int bg, fg; final String statusKey;
        MiniTag(String text, int bg, int fg, String statusKey) {
            this.text = text; this.bg = bg; this.fg = fg; this.statusKey = statusKey;
        }
    }

    private List<MiniTag> buildEnemyMiniTags(JSONObject e, List<JSONObject> list) {
        List<MiniTag> tags = new ArrayList<>();
        for (String w : translateElements(strings(e.optJSONArray("weak"))))
            tags.add(new MiniTag("Déb:" + w, 0xFF6A1E1E, 0xFFFF9A8A, null));
        for (String a : translateElements(strings(e.optJSONArray("absorb"))))
            tags.add(new MiniTag("Abs:" + a, 0xFF0E4A50, 0xFF8AF0F0, null));
        for (String v : translateElements(strings(e.optJSONArray("void"))))
            tags.add(new MiniTag("Anu:" + v, 0xFF2A2E3E, 0xFFD0D4E0, null));
        for (String h : translateElements(strings(e.optJSONArray("half"))))
            tags.add(new MiniTag("½:" + h, 0xFF1E3060, 0xFFA8C4FF, null));
        // Active statuses across instances (unique)
        List<String> stSeen = new ArrayList<>();
        for (JSONObject one : list) {
            for (String sk : strings(one.optJSONArray("status"))) {
                if (!stSeen.contains(sk)) {
                    stSeen.add(sk);
                    boolean pos = StatusGuide.isPositive(sk);
                    tags.add(new MiniTag(StatusGuide.statusNameEs(sk),
                            pos ? 0xFF0E4A50 : 0xFF5A2A0A, pos ? 0xFF8AF0F0 : 0xFFFFE080, sk));
                }
            }
        }
        return tags;
    }

    private String buildEnemyLootLine(JSONObject e, boolean[] rareOut) {
        StringBuilder sb = new StringBuilder();
        List<String> steals = strings(e.optJSONArray("steal"));
        if (!steals.isEmpty()) {
            boolean rare = false;
            for (String s : steals) if (EnemySkillGuide.isRareLoot(s)) rare = true;
            if (rare && rareOut != null) rareOut[0] = true;
            sb.append(rare ? "★Robar: " : "Robar: ").append(steals.get(0));
            if (steals.size() > 1) sb.append("+");
        }
        String morph = e.optString("morph");
        if (!morph.isEmpty()) {
            boolean rareM = EnemySkillGuide.isRareLoot(morph);
            if (rareM && rareOut != null) rareOut[0] = true;
            if (sb.length() > 0) sb.append(" · ");
            sb.append(rareM ? "★Morfo: " : "Morfo: ").append(morph);
        }
        if (sb.length() == 0) {
            List<String> drops = strings(e.optJSONArray("drop"));
            if (!drops.isEmpty()) sb.append("Botín: ").append(drops.get(0));
        }
        return sb.toString();
    }

    private float measureEnemyCardH(List<JSONObject> list, float cardW, boolean compact, float u) {
        JSONObject e = list.get(0);
        float pad = (compact ? 10 : 12) * u;
        float artS = (compact ? 70 : 96) * u;
        int nInst = list.size();
        float hpH = nInst == 1 ? (compact ? 42 : 48) * u : ((nInst + 1) / 2) * (compact ? 28 : 30) * u + 4 * u;
        float topH = Math.max(artS, (compact ? 30 : 34) * u + hpH);

        List<MiniTag> tags = buildEnemyMiniTags(e, list);
        float tagH = 0;
        if (!tags.isEmpty()) {
            float tx = 0, avail = cardW - 2 * pad, tsz = (compact ? 17 : 19) * u, gap = 5 * u;
            int rows = 1;
            for (MiniTag mt : tags) {
                float tw = measure(mt.text, tsz) + 14 * u;
                if (tx > 0 && tx + tw > avail) {
                    rows++;
                    tx = 0;
                    if (rows > 2) break;
                }
                tx += tw + gap;
            }
            tagH = Math.min(2, rows) * ((compact ? 25 : 28) * u + 4 * u) + 4 * u;
        }
        String loot = buildEnemyLootLine(e, null);
        float lootH = loot.isEmpty() ? 0 : (compact ? 24 : 26) * u;
        return pad + topH + (tagH > 0 ? 6 * u + tagH : 0) + (lootH > 0 ? 4 * u + lootH : 0) + pad;
    }

    private void drawEnemyCard(Canvas c, RectF box, String kindName, List<JSONObject> list, boolean compact, float u) {
        JSONObject e = list.get(0);
        int eid = e.optInt("eid", 0);
        int maxHp = Math.max(1, e.optInt("mhp"));
        boolean boss = EnemyArt.isBoss(eid, kindName, maxHp);
        boolean allDead = true;
        for (JSONObject one : list) if (one.optInt("hp") > 0) { allDead = false; break; }

        fill.setShader(new LinearGradient(box.left, box.top, box.left, box.bottom,
                boss ? 0xFF281C10 : 0xFF14224E, boss ? 0xFF160E08 : 0xFF0C1432, Shader.TileMode.CLAMP));
        c.drawRoundRect(box, 12 * u, 12 * u, fill);
        fill.setShader(null);
        stroke.setColor(allDead ? 0x458090B0 : (boss ? 0xFFE5B840 : 0x6590B8F0));
        stroke.setStrokeWidth((boss ? 2.4f : 1.6f) * u);
        c.drawRoundRect(box, 12 * u, 12 * u, stroke);

        float pad = (compact ? 10 : 12) * u;
        float artS = (compact ? 70 : 96) * u;
        RectF artBox = new RectF(box.left + pad, box.top + pad, box.left + pad + artS, box.top + pad + artS);
        android.graphics.Bitmap art = EnemyArt.get(getContext(), eid, kindName, this::postInvalidate);
        EnemyArt.drawPortrait(c, artBox, art, eid, kindName, boss, fill, stroke, text, mapPaint, u);

        // Right of portrait: Name + Lv + Boss pill + % HP bar(s)
        float rx = artBox.right + 10 * u, rr = box.right - pad;
        String lvTxt = "Nv " + e.optInt("lv");
        float lvSz = (compact ? 19 : 22) * u;
        float rightUsed = measure(lvTxt, lvSz) + 6 * u;
        label(c, lvTxt, rr, box.top + pad + (compact ? 21 : 25) * u, lvSz, LABEL, Paint.Align.RIGHT);
        if (boss) {
            String bt = "JEFE";
            float bw = measure(bt, 16 * u) + 12 * u;
            RectF bb = new RectF(rr - rightUsed - bw, box.top + pad + 2 * u, rr - rightUsed, box.top + pad + (compact ? 23 : 27) * u);
            fill.setColor(0xFF6A4808);
            c.drawRoundRect(bb, 6 * u, 6 * u, fill);
            stroke.setColor(GOLD);
            stroke.setStrokeWidth(1.2f * u);
            c.drawRoundRect(bb, 6 * u, 6 * u, stroke);
            label(c, bt, bb.centerX(), bb.bottom - 5 * u, 16 * u, 0xFFFFE878, Paint.Align.CENTER);
            rightUsed += bw + 6 * u;
        }
        float nameSz = (compact ? 23 : 28) * u;
        fitLabel(c, kindName, rx, box.top + pad + (compact ? 22 : 26) * u, nameSz, rr - rx - rightUsed - 4 * u,
                allDead ? DIM : WHITE, Paint.Align.LEFT);

        float hy = box.top + pad + (compact ? 32 : 38) * u;
        if (list.size() == 1) {
            int hp = e.optInt("hp");
            double f = (double) hp / maxHp;
            String hpTxt = grouped(hp) + " / " + grouped(maxHp);
            float psz = (compact ? 19 : 23) * u;
            float maxTxtW = (rr - rx) * 0.62f;
            float pw = Math.min(maxTxtW, measure(hpTxt, psz)) + 8 * u;
            bar(c, rx, hy + 6 * u, Math.max(20 * u, rr - rx - pw), (compact ? 12 : 14) * u, f, enemyBarHi(f), enemyBarLo(f));
            int pcol = hp <= 0 ? DIM : (f <= 0.20 ? 0xFFFF7870 : (f <= 0.50 ? LOW : WHITE));
            fitLabel(c, hpTxt, rr, hy + (compact ? 18 : 21) * u, psz, maxTxtW, pcol, Paint.Align.RIGHT);
        } else {
            // Compact 2-column mini HP bars with exact numeric HP: A [===] 1,250 | B [== ] 420
            float colGap = 8 * u;
            float colW = (rr - rx - colGap) / 2f;
            float rowStep = (compact ? 28 : 30) * u;
            float psz = (compact ? 17 : 19) * u;
            float letW = (compact ? 16 : 18) * u;
            for (int i = 0; i < list.size(); i++) {
                JSONObject one = list.get(i);
                int hp = one.optInt("hp"), mhp = Math.max(1, one.optInt("mhp"));
                double f = (double) hp / mhp;
                String htxt = grouped(hp);
                float maxNumW = colW * 0.52f;
                float numW = Math.min(maxNumW, measure(htxt, psz)) + 5 * u;
                int col = i % 2, row = i / 2;
                float cx0 = rx + col * (colW + colGap);
                float cx1 = cx0 + colW;
                float cy = hy + row * rowStep;
                label(c, String.valueOf((char) ('A' + i)), cx0, cy + 17 * u, psz, hp > 0 ? LABEL : DIM, Paint.Align.LEFT);
                float barL = cx0 + letW, barW = Math.max(14 * u, cx1 - barL - numW);
                bar(c, barL, cy + 6 * u, barW, 9 * u, f, enemyBarHi(f), enemyBarLo(f));
                int pcol = hp <= 0 ? DIM : (f <= 0.20 ? 0xFFFF7870 : (f <= 0.50 ? LOW : WHITE));
                fitLabel(c, htxt, cx1, cy + 17 * u, psz, maxNumW, pcol, Paint.Align.RIGHT);
            }
        }

        // Bottom inside card: compact elemental/status pills (max 2 tight rows) + loot line
        float topH = Math.max(artS, (compact ? 30 : 34) * u
                + (list.size() == 1 ? (compact ? 42 : 48) * u : ((list.size() + 1) / 2) * (compact ? 28 : 30) * u + 4 * u));
        float curY = box.top + pad + topH + 4 * u;

        List<MiniTag> tags = buildEnemyMiniTags(e, list);
        if (!tags.isEmpty()) {
            float tx = box.left + pad, maxX = box.right - pad;
            float th = (compact ? 24 : 27) * u, tsz = (compact ? 17 : 19) * u, tgap = 5 * u;
            int rows = 1;
            for (MiniTag mt : tags) {
                float tw = measure(mt.text, tsz) + 14 * u;
                if (tx > box.left + pad && tx + tw > maxX) {
                    rows++;
                    if (rows > 2) break;
                    tx = box.left + pad;
                    curY += th + 4 * u;
                }
                RectF tb = new RectF(tx, curY, Math.min(maxX, tx + tw), curY + th);
                fill.setColor(mt.bg);
                c.drawRoundRect(tb, th / 2f, th / 2f, fill);
                stroke.setColor(mt.fg & 0x90FFFFFF);
                stroke.setStrokeWidth(1.3f * u);
                c.drawRoundRect(tb, th / 2f, th / 2f, stroke);
                label(c, mt.text, tb.centerX(), tb.bottom - (compact ? 6 : 7) * u, tsz, mt.fg, Paint.Align.CENTER);
                if (mt.statusKey != null && tb.bottom > panelBox.top && tb.top < panelBox.bottom) {
                    statusChipHits.add(new StatusChipHit(tb, mt.statusKey));
                }
                tx += tw + tgap;
            }
            curY += th + 6 * u;
        }

        boolean[] isRare = { false };
        String lootLine = buildEnemyLootLine(e, isRare);
        if (!lootLine.isEmpty()) {
            fitLabel(c, lootLine, box.left + pad, box.bottom - pad - 2 * u, (compact ? 18 : 20) * u,
                    box.width() - 2 * pad - 24 * u, isRare[0] ? GOLD : 0xFFC8D8F4, Paint.Align.LEFT);
        }
        label(c, "▸", box.right - pad, box.bottom - pad - 2 * u, 19 * u, 0x8090B8F0, Paint.Align.RIGHT);

        if (box.bottom > panelBox.top && box.top < panelBox.bottom) {
            enemyCardHits.add(new EnemyCardHit(new RectF(box), kindName));
        }
    }

    /** Full live enemy detail popup (shown when tapping any compact enemy card in battle). */
    private void drawEnemyPopup(Canvas c, float W, float H, float u) {
        JSONArray en = state.optJSONArray("enemies");
        List<JSONObject> list = new ArrayList<>();
        if (en != null) {
            for (int i = 0; i < en.length(); i++) {
                JSONObject e = en.optJSONObject(i);
                if (e == null) continue;
                String k = e.optString("name");
                if (k.isEmpty()) k = "#" + e.optInt("slot");
                if (k.equals(enemyPopupKind)) list.add(e);
            }
        }
        if (list.isEmpty()) { enemyPopupKind = null; return; }
        JSONObject e = list.get(0);
        int eid = e.optInt("eid", 0);
        int mhp0 = Math.max(1, e.optInt("mhp"));
        boolean boss = EnemyArt.isBoss(eid, enemyPopupKind, mhp0);

        fill.setShader(null);
        fill.setColor(0xCC000000);
        c.drawRect(0, 0, W, H, fill);

        float pw = Math.min(W - 40 * u, 860 * u);
        float innerW = pw - 48 * u;
        float artS = 116 * u;

        // Gather detail rows (label, text, color)
        List<String[]> rows = new ArrayList<>();
        List<Integer> rowCols = new ArrayList<>();
        List<String> wk = translateElements(strings(e.optJSONArray("weak")));
        rows.add(new String[]{ "Débil", wk.isEmpty() ? "Ninguna" : android.text.TextUtils.join(" · ", wk) });
        rowCols.add(wk.isEmpty() ? DIM : 0xFFFF9A8A);
        List<String> ab = translateElements(strings(e.optJSONArray("absorb")));
        if (!ab.isEmpty()) { rows.add(new String[]{ "Absorbe", android.text.TextUtils.join(" · ", ab) }); rowCols.add(0xFF8AF0F0); }
        List<String> vd = translateElements(strings(e.optJSONArray("void")));
        if (!vd.isEmpty()) { rows.add(new String[]{ "Anula", android.text.TextUtils.join(" · ", vd) }); rowCols.add(0xFFD0D4E0); }
        List<String> hv = translateElements(strings(e.optJSONArray("half")));
        if (!hv.isEmpty()) { rows.add(new String[]{ "Mitad", android.text.TextUtils.join(" · ", hv) }); rowCols.add(0xFFA8C4FF); }

        List<String> steals = strings(e.optJSONArray("steal"));
        if (!steals.isEmpty()) {
            List<String> mk = new ArrayList<>();
            boolean rare = false;
            for (String s : steals) {
                if (EnemySkillGuide.isRareLoot(s)) { mk.add("★ " + s); rare = true; } else mk.add(s);
            }
            rows.add(new String[]{ rare ? "★ Robar" : "Robar", android.text.TextUtils.join(" · ", mk) });
            rowCols.add(GOLD);
        }
        List<String> drops = strings(e.optJSONArray("drop"));
        if (!drops.isEmpty()) { rows.add(new String[]{ "Botín", android.text.TextUtils.join(" · ", drops) }); rowCols.add(WHITE); }
        String morph = e.optString("morph");
        if (!morph.isEmpty()) {
            boolean rareM = EnemySkillGuide.isRareLoot(morph);
            rows.add(new String[]{ rareM ? "★ Morfo" : "Morfo", (rareM ? "★ " : "") + morph });
            rowCols.add(0xFFE8B4FF);
        }
        List<String> actSt = new ArrayList<>();
        for (JSONObject one : list) {
            for (String sk : strings(one.optJSONArray("status"))) {
                String sn = StatusGuide.statusNameEs(sk);
                if (!actSt.contains(sn)) actSt.add(sn);
            }
        }
        if (!actSt.isEmpty()) { rows.add(new String[]{ "Estados", android.text.TextUtils.join(" · ", actSt) }); rowCols.add(0xFFFFE080); }
        List<String> immRaw = strings(e.optJSONArray("immune"));
        if (!immRaw.isEmpty()) {
            List<String> immEs = new ArrayList<>();
            for (String sk : immRaw) immEs.add(StatusGuide.statusNameEs(sk));
            rows.add(new String[]{ "Inmune", android.text.TextUtils.join(", ", immEs) });
            rowCols.add(0xFFB8C4DC);
        }

        // Measure dynamic height
        float hpBlockH = list.size() == 1 ? 54 * u : ((list.size() + 1) / 2) * 32 * u + 8 * u;
        float headH = Math.max(artS, 44 * u + hpBlockH);
        float lblW = 135 * u;
        List<List<String>> wrappedVals = new ArrayList<>(rows.size());
        float bodyH = 0;
        for (String[] row : rows) {
            List<String> wl = wrap(row[1], 23 * u, innerW - lblW);
            wrappedVals.add(wl);
            bodyH += Math.max(1, wl.size()) * 30 * u + 12 * u;
        }
        float ph = Math.min(H - 36 * u, 24 * u + headH + 18 * u + bodyH + 44 * u);
        float pl = (W - pw) / 2f, pt = (H - ph) / 2f;
        window(c, pl, pt, pl + pw, pt + ph);

        // Header: Portrait + Name + Lv + % HP
        float pad = 24 * u;
        RectF artBox = new RectF(pl + pad, pt + 20 * u, pl + pad + artS, pt + 20 * u + artS);
        android.graphics.Bitmap art = EnemyArt.get(getContext(), eid, enemyPopupKind, this::postInvalidate);
        EnemyArt.drawPortrait(c, artBox, art, eid, enemyPopupKind, boss, fill, stroke, text, mapPaint, u);

        float rx = artBox.right + 16 * u, rr = pl + pw - pad;
        String lvTxt = "Nv " + e.optInt("lv");
        float rightW = measure(lvTxt, 25 * u) + 8 * u;
        label(c, lvTxt, rr, pt + 48 * u, 25 * u, LABEL, Paint.Align.RIGHT);
        if (boss) {
            String bt = "JEFE";
            float bw = measure(bt, 19 * u) + 16 * u;
            RectF bb = new RectF(rr - rightW - bw, pt + 24 * u, rr - rightW, pt + 52 * u);
            fill.setColor(0xFF6A4808);
            c.drawRoundRect(bb, 8 * u, 8 * u, fill);
            stroke.setColor(GOLD);
            stroke.setStrokeWidth(1.5f * u);
            c.drawRoundRect(bb, 8 * u, 8 * u, stroke);
            label(c, bt, bb.centerX(), bb.bottom - 6 * u, 19 * u, 0xFFFFE878, Paint.Align.CENTER);
            rightW += bw + 8 * u;
        }
        fitLabel(c, enemyPopupKind, rx, pt + 50 * u, 34 * u, rr - rx - rightW - 6 * u, WHITE, Paint.Align.LEFT);

        float hy = pt + 66 * u;
        if (list.size() == 1) {
            int hp = e.optInt("hp");
            double f = (double) hp / mhp0;
            String hpTxt = grouped(hp) + " / " + grouped(mhp0);
            float maxTxtW = (rr - rx) * 0.58f;
            float pwTxt = Math.min(maxTxtW, measure(hpTxt, 25 * u)) + 10 * u;
            bar(c, rx, hy + 10 * u, Math.max(40 * u, rr - rx - pwTxt), 16 * u, f, enemyBarHi(f), enemyBarLo(f));
            fitLabel(c, hpTxt, rr, hy + 25 * u, 25 * u, maxTxtW, hp <= 0 ? DIM : (f <= 0.20 ? 0xFFFF7870 : WHITE), Paint.Align.RIGHT);
        } else {
            float colGap = 12 * u, colW = (rr - rx - colGap) / 2f;
            for (int i = 0; i < list.size(); i++) {
                JSONObject one = list.get(i);
                int hp = one.optInt("hp"), mhp = Math.max(1, one.optInt("mhp"));
                double f = (double) hp / mhp;
                String hpTxt = grouped(hp) + "/" + grouped(mhp);
                float maxTxtW = colW * 0.60f;
                float txtW = Math.min(maxTxtW, measure(hpTxt, 19 * u)) + 6 * u;
                int col = i % 2, row = i / 2;
                float cx0 = rx + col * (colW + colGap), cx1 = cx0 + colW, cy = hy + row * 32 * u;
                label(c, String.valueOf((char) ('A' + i)), cx0, cy + 20 * u, 21 * u, hp > 0 ? LABEL : DIM, Paint.Align.LEFT);
                bar(c, cx0 + 22 * u, cy + 8 * u, Math.max(20 * u, cx1 - cx0 - 22 * u - txtW), 11 * u, f, enemyBarHi(f), enemyBarLo(f));
                fitLabel(c, hpTxt, cx1, cy + 20 * u, 19 * u, maxTxtW, hp <= 0 ? DIM : WHITE, Paint.Align.RIGHT);
            }
        }

        // Body rows (clipped safely inside modal)
        float ry = pt + 20 * u + headH + 14 * u;
        RectF modalIn = new RectF(pl + pad, ry, pl + pw - pad, pt + ph - 44 * u);
        divider(c, modalIn, ry - 6 * u, u);
        c.save();
        c.clipRect(pl + 8 * u, ry, pl + pw - 8 * u, pt + ph - 40 * u);
        for (int i = 0; i < rows.size(); i++) {
            String[] row = rows.get(i);
            List<String> wl = wrappedVals.get(i);
            label(c, row[0], pl + pad, ry + 24 * u, 23 * u, LABEL, Paint.Align.LEFT);
            int vc = rowCols.get(i);
            float vy = ry + 24 * u;
            for (String line : wl) {
                label(c, line, pl + pad + lblW, vy, 23 * u, vc, Paint.Align.LEFT);
                vy += 30 * u;
            }
            ry += Math.max(1, wl.size()) * 30 * u + 10 * u;
            if (i < rows.size() - 1) divider(c, modalIn, ry - 4 * u, u);
        }
        c.restore();
        label(c, "Toca en cualquier lugar para cerrar", pl + pw / 2f, pt + ph - 16 * u, 21 * u, DIM, Paint.Align.CENTER);
    }

    /** Draw a list of MateriaCombos.ComboItem cards. */
    private float drawComboCards(Canvas c, RectF in, float y, float u, List<MateriaCombos.ComboItem> items, String emptyMsg) {
        if (items.isEmpty()) {
            for (String line : wrap(emptyMsg, 27 * u, in.width() - 20 * u)) {
                label(c, line, in.centerX(), y + 48 * u, 27 * u, DIM, Paint.Align.CENTER);
                y += 38 * u;
            }
            return y + 40 * u;
        }
        for (MateriaCombos.ComboItem ci : items) {
            List<String> dlines = wrap(ci.detail, 24 * u, in.width() - 28 * u);
            float cardH = 54 * u + dlines.size() * 32 * u + 12 * u;
            RectF box = new RectF(in.left, y + 4 * u, in.right, y + 4 * u + cardH);
            fill.setShader(null);
            fill.setColor(0x38102050);
            c.drawRoundRect(box, 12 * u, 12 * u, fill);
            stroke.setColor(ci.badgeColor & 0x80FFFFFF);
            stroke.setStrokeWidth(2 * u);
            c.drawRoundRect(box, 12 * u, 12 * u, stroke);
            float bw = measure(ci.badge, 21 * u) + 18 * u;
            RectF bg = new RectF(box.right - 12 * u - bw, box.top + 10 * u, box.right - 12 * u, box.top + 38 * u);
            fill.setColor(0xFF182448);
            c.drawRoundRect(bg, 10 * u, 10 * u, fill);
            label(c, ci.badge, bg.centerX(), bg.top + 21 * u, 21 * u, ci.badgeColor, Paint.Align.CENTER);
            fitLabel(c, ci.title, box.left + 14 * u, box.top + 36 * u, 28 * u, bg.left - box.left - 24 * u, WHITE, Paint.Align.LEFT);
            float dy = box.top + 70 * u;
            for (String dl : dlines) {
                label(c, dl, box.left + 14 * u, dy, 24 * u, LIGHT, Paint.Align.LEFT);
                dy += 32 * u;
            }
            y += cardH + 12 * u;
        }
        return y + 10 * u;
    }

    /** Equipped materia per party member, or Materia Combos in Tactical Mode. */
    private float drawMateria(Canvas c, RectF in, float y, float u) {
        if (tacticalMode && matSub == 1) {
            return drawComboCards(c, in, y, u, MateriaCombos.activeCombos(state.optJSONArray("party")),
                    "No hay combinaciones activas ahora mismo. Enlaza una materia de apoyo (azul) con otra compatible en ranuras unidas.");
        }
        if (tacticalMode && matSub == 2) {
            return drawComboCards(c, in, y, u, MateriaCombos.possibleCombos(state.optJSONArray("omat")),
                    "Todavía no tienes materias de apoyo (azules) con parejas compatibles en tu inventario.");
        }
        if (tacticalMode && matSub == 3) {
            return drawComboCards(c, in, y, u, java.util.Arrays.asList(MateriaCombos.CLASSIC_GUIDE), "");
        }
        JSONArray party = state.optJSONArray("party");
        for (int i = 0; party != null && i < party.length(); i++) {
            JSONObject m = party.optJSONObject(i);
            if (m == null) continue;
            if (i > 0) y += 16 * u;
            String name = m.optString("name");
            String roleTag = tacticalMode ? StoryGuide.roleName(m.optInt("id", -1)) : "";
            String heading = roleTag.isEmpty() ? name : name + " · " + roleTag;
            float nw = measure(heading, 30 * u);
            label(c, heading, in.left, y + 40 * u, tacticalMode ? 30 * u : 36 * u, WHITE, Paint.Align.LEFT);
            List<String> eq = new ArrayList<>();
            for (String k : new String[] { "wpn", "arm", "acc" }) if (!m.optString(k).isEmpty()) eq.add(m.optString(k));
            fitLabel(c, android.text.TextUtils.join(" · ", eq), in.right, y + 38 * u, 23 * u, Math.max(80 * u, in.width() - nw - 20 * u), LABEL, Paint.Align.RIGHT);
            y += 54 * u;
            JSONArray mats = m.optJSONArray("mat");
            if (mats == null || mats.length() == 0) {
                label(c, tacticalMode ? "Sin materia" : "No materia", in.left, y + 34 * u, 28 * u, DIM, Paint.Align.LEFT);
                y += 50 * u;
                continue;
            }
            int wlink = m.optInt("wlink", 0), alink = m.optInt("alink", 0);
            for (int k = 0; k < mats.length(); k++) {
                JSONObject t = mats.optJSONObject(k);
                if (t == null) continue;
                long ap = t.optLong("ap"), nx = t.optLong("nx");
                String right;
                int rc = WHITE;
                double frac;
                if (nx == -1) { right = tacticalMode ? "Maestra" : "mastered"; rc = GOLD; frac = 1; }
                else if (nx < 0) { right = "-"; rc = DIM; frac = 0; }
                else { right = grouped(ap) + " / " + grouped(nx) + " AP"; frac = (double) ap / Math.max(1, nx); }
                int slot = t.optInt("s", -1);
                boolean linked = false;
                if (tacticalMode && slot >= 0 && slot < 16) {
                    int pair = (slot % 8) / 2;
                    linked = (((slot >= 8 ? alink : wlink) >> pair) & 1) != 0;
                }
                String lv = t.optInt("lvs") > 1 ? (tacticalMode ? "  Nv " : "  Lv ") + t.optInt("lv") : "";
                String prefix = linked ? "◊ " : "";
                float rw = measure(right, 28 * u);
                fitLabel(c, prefix + t.optString("n") + lv, in.left, y + 32 * u, 30 * u, in.width() - rw - 20 * u, linked ? 0xFFCCF0FF : WHITE, Paint.Align.LEFT);
                label(c, right, in.right, y + 32 * u, 28 * u, rc, Paint.Align.RIGHT);
                if (nx == -1) bar(c, in.left, y + 44 * u, in.width(), 9 * u, 1, 0xFFC09020, 0xFFF5D86A);
                else bar(c, in.left, y + 44 * u, in.width(), 9 * u, frac, 0xFF2F6FD8, 0xFF7FC8FF);
                y += 64 * u;
            }
        }
        return y + 10 * u;
    }

    /** Items (with counts & descriptions in Tactical Mode) or key items. */
    private float drawList(Canvas c, RectF in, float y, float u, JSONArray a, boolean counts) {
        int n = a == null ? 0 : a.length();
        if (n == 0) {
            String empty = counts ? (tacticalMode ? "Sin objetos" : "No items")
                                  : (tacticalMode ? "Sin objetos clave" : "No key items");
            label(c, empty, in.centerX(), in.top + 70 * u, 32 * u, DIM, Paint.Align.CENTER);
            return y + 100 * u;
        }
        if (tacticalMode) {
            JSONArray src = a;
            if (counts && (itemFilter == 1 || itemFilter == 2)) {
                JSONArray filtered = new JSONArray();
                int wantType = itemFilter == 1 ? 0 : 1;
                for (int i = 0; i < n; i++) {
                    JSONArray it = a.optJSONArray(i);
                    if (it != null && it.optInt(2) == wantType) filtered.put(it);
                }
                src = filtered;
                n = src.length();
                if (n == 0) {
                    label(c, itemFilter == 1 ? "Sin consumibles" : "Sin equipo en inventario",
                          in.centerX(), in.top + 70 * u, 30 * u, DIM, Paint.Align.CENTER);
                    return y + 100 * u;
                }
            }
            JSONArray kdesc = counts ? null : state.optJSONArray("kdesc");
            int cols = in.width() > 720 * u ? 2 : 1;
            float gap = 28 * u, cw = (in.width() - gap * (cols - 1)) / cols;
            float nameSz = 28 * u, descSz = 22 * u, descLh = 28 * u;
            for (int i = 0; i < n; i += cols) {
                float rowH = 0;
                int countInRow = Math.min(cols, n - i);
                String[] names = new String[countInRow];
                int[] qtys = new int[countInRow];
                int[] colors = new int[countInRow];
                List<String>[] dlines = new List[countInRow];
                for (int col = 0; col < countInRow; col++) {
                    int idx = i + col;
                    String desc = "";
                    if (counts) {
                        JSONArray it = src.optJSONArray(idx);
                        if (it == null) { names[col] = ""; qtys[col] = -1; colors[col] = WHITE; dlines[col] = java.util.Collections.emptyList(); continue; }
                        names[col] = it.optString(0);
                        qtys[col] = it.optInt(1);
                        colors[col] = it.optInt(2) == 1 ? 0xFFB8D0FF : WHITE;
                        desc = it.optString(3);
                    } else {
                        names[col] = src.optString(idx);
                        qtys[col] = -1;
                        colors[col] = GOLD;
                        desc = kdesc != null ? kdesc.optString(idx) : "";
                    }
                    List<String> lines = desc.isEmpty() ? java.util.Collections.emptyList() : wrap(desc, descSz, cw - 6 * u);
                    if (lines.size() > 2) lines = lines.subList(0, 2);
                    dlines[col] = lines;
                    float h = 44 * u + lines.size() * descLh + 10 * u;
                    if (h > rowH) rowH = h;
                }
                for (int col = 0; col < countInRow; col++) {
                    float x = in.left + col * (cw + gap);
                    String qStr = qtys[col] >= 0 ? "×" + qtys[col] : "";
                    float qw = qtys[col] >= 0 ? measure(qStr, 26 * u) + 12 * u : 0;
                    fitLabel(c, names[col], x, y + 34 * u, nameSz, cw - qw, colors[col], Paint.Align.LEFT);
                    if (qtys[col] >= 0) label(c, qStr, x + cw, y + 34 * u, 26 * u, GOLD, Paint.Align.RIGHT);
                    float dy = y + 64 * u;
                    for (String dl : dlines[col]) {
                        label(c, dl, x + 2 * u, dy, descSz, 0xFFA8B8D8, Paint.Align.LEFT);
                        dy += descLh;
                    }
                    fill.setShader(null);
                    fill.setColor(0x20FFFFFF);
                    c.drawRect(x, y + rowH - 2 * u, x + cw, y + rowH, fill);
                }
                y += rowH;
            }
            return y + 12 * u;
        }
        int cols = in.width() > 560 * u ? 2 : 1;
        float gap = 36 * u, cw = (in.width() - gap * (cols - 1)) / cols, rowH = 52 * u;
        int rows = (n + cols - 1) / cols;
        for (int i = 0; i < n; i++) {
            int col = i / rows, row = i % rows;       // down the first column, then the next
            float x = in.left + col * (cw + gap), ry = y + row * rowH;
            String name;
            int qty = -1, color = WHITE;
            if (counts) {
                JSONArray it = a.optJSONArray(i);
                if (it == null) continue;
                name = it.optString(0);
                qty = it.optInt(1);
                if (it.optInt(2) == 1) color = 0xFFB8D0FF;    // weapons, armor, accessories
            } else name = a.optString(i);
            float qw = qty >= 0 ? measure(String.valueOf(qty), 28 * u) + 12 * u : 0;
            fitLabel(c, name, x, ry + 36 * u, 29 * u, cw - qw, color, Paint.Align.LEFT);
            if (qty >= 0) label(c, String.valueOf(qty), x + cw, ry + 36 * u, 28 * u, LIGHT, Paint.Align.RIGHT);
            fill.setShader(null);
            fill.setColor(0x18FFFFFF);
            c.drawRect(x, ry + rowH - 2 * u, x + cw, ry + rowH, fill);
        }
        return y + rows * rowH + 10 * u;
    }

    /** Mini-guía completa de estados alterados (Negativos y Positivos) en español. */
    private float drawStatusGuide(Canvas c, RectF in, float y, float u) {
        y = drawStatusSection(c, in, y, u, "Estados negativos", StatusGuide.NEGATIVE, 0xFF6A1E1E, 0xFFFFB088, "Cura: ");
        y += 14 * u;
        y = drawStatusSection(c, in, y, u, "Estados positivos", StatusGuide.POSITIVE, 0xFF0E4A50, 0xFF8AF0F0, "Origen / Contra: ");
        return y + 12 * u;
    }

    private float drawStatusSection(Canvas c, RectF in, float y, float u, String heading,
                                    List<StatusGuide.Entry> list, int badgeBg, int badgeFg, String cureLabel) {
        label(c, heading, in.left, y + 36 * u, 32 * u, badgeFg, Paint.Align.LEFT);
        divider(c, in, y + 48 * u, u);
        y += 58 * u;
        for (StatusGuide.Entry e : list) {
            float pw = measure(e.name, 24 * u) + 24 * u;
            RectF pill = new RectF(in.left, y, in.left + pw, y + 36 * u);
            fill.setShader(null);
            fill.setColor(badgeBg);
            c.drawRoundRect(pill, 18 * u, 18 * u, fill);
            stroke.setColor(badgeFg & 0x90FFFFFF);
            stroke.setStrokeWidth(2 * u);
            c.drawRoundRect(pill, 18 * u, 18 * u, stroke);
            label(c, e.name, pill.centerX(), y + 26 * u, 24 * u, badgeFg, Paint.Align.CENTER);
            y += 46 * u;
            for (String line : wrap(e.effect, 24 * u, in.width() - 12 * u)) {
                label(c, line, in.left + 8 * u, y + 20 * u, 24 * u, WHITE, Paint.Align.LEFT);
                y += 30 * u;
            }
            for (String line : wrap(cureLabel + e.cure, 22 * u, in.width() - 12 * u)) {
                label(c, line, in.left + 8 * u, y + 18 * u, 22 * u, 0xFF9AE8B0, Paint.Align.LEFT);
                y += 28 * u;
            }
            divider(c, in, y + 8 * u, u);
            y += 18 * u;
        }
        return y;
    }

    /** Tarjeta flotante con la explicación de un estado al tocar su chip. */
    private void drawStatusPopup(Canvas c, float W, float H, float u, StatusGuide.Entry e) {
        fill.setShader(null);
        fill.setColor(0xAA000000);
        c.drawRect(0, 0, W, H, fill);
        float pw = Math.min(W - 60 * u, 760 * u);
        List<String> effLines = wrap(e.effect, 28 * u, pw - 56 * u);
        List<String> cureLines = wrap((e.positive ? "Origen / Contra: " : "Cura: ") + e.cure, 26 * u, pw - 56 * u);
        float ph = 110 * u + effLines.size() * 36 * u + 16 * u + cureLines.size() * 34 * u + 56 * u;
        float pl = (W - pw) / 2f, pt = (H - ph) / 2f;
        window(c, pl, pt, pl + pw, pt + ph);
        int bg = e.positive ? 0xFF0E4A50 : 0xFF6A1E1E;
        int fg = e.positive ? 0xFF8AF0F0 : 0xFFFFB088;
        String tag = e.positive ? "POSITIVO" : "NEGATIVO";
        float tw = measure(tag, 22 * u) + 22 * u;
        RectF tb = new RectF(pl + pw - 26 * u - tw, pt + 22 * u, pl + pw - 26 * u, pt + 56 * u);
        fill.setColor(bg);
        c.drawRoundRect(tb, 16 * u, 16 * u, fill);
        label(c, tag, tb.centerX(), tb.top + 24 * u, 22 * u, fg, Paint.Align.CENTER);
        label(c, e.name, pl + 28 * u, pt + 54 * u, 38 * u, WHITE, Paint.Align.LEFT);
        float y = pt + 98 * u;
        for (String line : effLines) {
            label(c, line, pl + 28 * u, y, 28 * u, LIGHT, Paint.Align.LEFT);
            y += 36 * u;
        }
        y += 14 * u;
        for (String line : cureLines) {
            label(c, line, pl + 28 * u, y, 26 * u, 0xFF9AE8B0, Paint.Align.LEFT);
            y += 34 * u;
        }
        label(c, "Toca en cualquier lugar para cerrar", pl + pw / 2f, pt + ph - 20 * u, 22 * u, DIM, Paint.Align.CENTER);
    }

    /** Panel Guía (Modo Táctico): Historia / Zona / Habilidades Enemigas / Límites / Chocobos. */
    private float drawGuidePanel(Canvas c, RectF in, float y, float u) {
        switch (guideSub) {
        case 1: return drawZoneCollectibles(c, in, y, u);
        case 2: return drawEnemySkillsGuide(c, in, y, u);
        case 3: return drawLimitsGuide(c, in, y, u);
        case 4: return drawChocoboGuide(c, in, y, u);
        default: return drawStoryGuide(c, in, y, u);
        }
    }

    /** Zona actual detectada en vivo + coleccionables/armas/carteles aquí + checklist global. */
    private float drawZoneCollectibles(Canvas c, RectF in, float y, float u) {
        java.util.Set<Integer> mats = ZoneCollectibles.ownedSet(state, "omat", true);
        java.util.Set<Integer> items = ZoneCollectibles.ownedSet(state, "oitems", false);
        int soldiers = state.optInt("soldiers", 0);
        int turtles = state.optInt("turtles", 0);
        ZoneCollectibles.Zone z = ZoneCollectibles.find(state);

        // 1. Live Current Zone Section
        String zHeader = z != null ? ("Zona actual: " + z.name)
                : ("world".equals(state.optString("mode")) ? "Zona actual: Mapa del Mundo" : "Zona actual: " + state.optString("loc", "-"));
        label(c, zHeader, in.left, y + 32 * u, 27 * u, 0xFFA8FFD0, Paint.Align.LEFT);
        divider(c, in, y + 44 * u, u);
        y += 54 * u;

        if (z == null) {
            String msg = "world".equals(state.optString("mode"))
                    ? "Al entrar en cualquier ciudad, edificio o mazmorra aparecerán aquí automáticamente sus carteles, soldados, materias y armas clave."
                    : "No hay coleccionables únicos registrados en esta sala concreta. Revisa abajo tu progreso global de Carteles y Soldados.";
            for (String ln : wrap(msg, 23 * u, in.width() - 12 * u)) {
                label(c, ln, in.left + 6 * u, y + 22 * u, 23 * u, LIGHT, Paint.Align.LEFT);
                y += 30 * u;
            }
            y += 14 * u;
        } else {
            for (ZoneCollectibles.Collectible col : z.items) {
                int st = ZoneCollectibles.status(col, state, mats, items);
                y = drawCollectibleRow(c, in, y, u, col, st, soldiers);
            }
            y += 12 * u;
        }

        // 2. Global Turtle's Paradise Flyers (6/6 exact live bitmask from savemap 0x0D66)
        int tGot = Integer.bitCount(turtles & 0x3F);
        label(c, "Carteles El Paraíso de las Tortugas", in.left, y + 32 * u, 27 * u, GOLD, Paint.Align.LEFT);
        label(c, tGot + " / 6", in.right, y + 32 * u, 27 * u, tGot >= 6 ? 0xFF7CE8A8 : GOLD, Paint.Align.RIGHT);
        divider(c, in, y + 44 * u, u);
        y += 54 * u;
        for (ZoneCollectibles.Collectible tf : ZoneCollectibles.TURTLE_FLYERS) {
            int st = ZoneCollectibles.status(tf, state, mats, items);
            y = drawCollectibleRow(c, in, y, u, tf, st, soldiers);
        }
        y += 12 * u;

        // 3. Global 1/35 Soldiers & Gold Saucer Curios
        label(c, "Soldados 1/35 y coleccionables de vitrina", in.left, y + 32 * u, 27 * u, 0xFF80C8FF, Paint.Align.LEFT);
        divider(c, in, y + 44 * u, u);
        y += 54 * u;
        y = drawGuideCard(c, in, y, u, "Tu progreso de figuras y premios", new String[]{
            "Soldados 1/35 en inventario: " + soldiers + "  (Edificio Shinra P64, Junon Superior y Speed Square en Gold Saucer)",
            "Súper Barredora: " + (items.contains(96) ? "✓ Conseguida" : "Pendiente (Speed Square, Gold Saucer)"),
            "Hoja Masamune: " + (items.contains(97) ? "✓ Conseguida" : "Pendiente (Speed Square, Gold Saucer)")
        }, 0xFF14244C, 0xFF80C8FF, true);
        return y + 10 * u;
    }

    private float drawCollectibleRow(Canvas c, RectF in, float y, float u, ZoneCollectibles.Collectible col, int st, int soldiers) {
        List<String> wLines = wrap(col.where, 21 * u, in.width() - 48 * u);
        float rowH = 38 * u + wLines.size() * 27 * u + 12 * u;
        RectF card = new RectF(in.left, y, in.right, y + rowH);
        fill.setShader(null);
        fill.setColor(st == 1 ? 0xFF102A24 : (col.missable ? 0xFF341E14 : 0xFF142248));
        c.drawRoundRect(card, 10 * u, 10 * u, fill);
        stroke.setColor(st == 1 ? 0x607CE8A8 : (col.missable ? 0x80FFB050 : 0x558FB4E8));
        stroke.setStrokeWidth(1.5f * u);
        c.drawRoundRect(card, 10 * u, 10 * u, stroke);

        String badge;
        int bCol;
        if (st == 1) { badge = "✓ Obtenido"; bCol = 0xFF7CE8A8; }
        else if (col.kind == ZoneCollectibles.K_SOLDIER) { badge = "Tienes: " + soldiers; bCol = 0xFF80D0FF; }
        else if (col.missable) { badge = "¡PERDIBLE!"; bCol = 0xFFFFB060; }
        else if (st == 0) { badge = "★ Pendiente"; bCol = GOLD; }
        else { badge = "• Destacado"; bCol = 0xFFB8D8FF; }

        float bw = measure(badge, 19 * u) + 14 * u;
        label(c, badge, card.right - 12 * u, card.top + 29 * u, 19 * u, bCol, Paint.Align.RIGHT);
        String icon = st == 1 ? "✓ " : "★ ";
        fitLabel(c, icon + col.name, card.left + 12 * u, card.top + 30 * u, 24 * u, card.width() - bw - 28 * u,
                st == 1 ? 0xFF98E8B8 : WHITE, Paint.Align.LEFT);
        float wy = card.top + 56 * u;
        for (String wl : wLines) {
            label(c, wl, card.left + 26 * u, wy, 21 * u, st == 1 ? DIM : LIGHT, Paint.Align.LEFT);
            wy += 27 * u;
        }
        return y + rowH + 8 * u;
    }

    private float drawStoryGuide(Canvas c, RectF in, float y, float u) {
        int gm = state.optInt("gm", 0);
        int curIdx = StoryGuide.indexFor(gm);
        int idx = storyManualIdx >= 0 ? Math.max(0, Math.min(StoryGuide.CHAPTERS.length - 1, storyManualIdx)) : curIdx;
        StoryGuide.Chapter ch = StoryGuide.CHAPTERS[idx];

        // Chapter navigation header: [◀] Title (X/N) [Actual] [▶]
        float bh = 46 * u, nw = 54 * u, gap = 8 * u;
        storyPrevBox.set(in.left, y + 4 * u, in.left + nw, y + 4 * u + bh);
        storyNextBox.set(in.right - nw, y + 4 * u, in.right, y + 4 * u + bh);
        fill.setShader(null);
        fill.setColor(idx > 0 ? 0xFF1D3264 : 0xFF182038);
        c.drawRoundRect(storyPrevBox, 10 * u, 10 * u, fill);
        label(c, "◀", storyPrevBox.centerX(), storyPrevBox.centerY() + 9 * u, 24 * u, idx > 0 ? WHITE : DIM, Paint.Align.CENTER);
        fill.setColor(idx < StoryGuide.CHAPTERS.length - 1 ? 0xFF1D3264 : 0xFF182038);
        c.drawRoundRect(storyNextBox, 10 * u, 10 * u, fill);
        label(c, "▶", storyNextBox.centerX(), storyNextBox.centerY() + 9 * u, 24 * u,
                idx < StoryGuide.CHAPTERS.length - 1 ? WHITE : DIM, Paint.Align.CENTER);
        float midL = storyPrevBox.right + gap, midR = storyNextBox.left - gap;
        // Toggle pill for New Threat 2.0 notes
        String ntTxt = nt2On ? "NT 2.0: ON" : "NT 2.0: OFF";
        float ntw = measure(ntTxt, 20 * u) + 20 * u;
        nt2BtnBox.set(midR - ntw, y + 4 * u, midR, y + 4 * u + bh);
        fill.setColor(nt2On ? 0xFF3E1C5A : 0xFF1A2038);
        c.drawRoundRect(nt2BtnBox, 10 * u, 10 * u, fill);
        stroke.setColor(nt2On ? 0xFFE09EFF : 0x50FFFFFF);
        stroke.setStrokeWidth(1.5f * u);
        c.drawRoundRect(nt2BtnBox, 10 * u, 10 * u, stroke);
        label(c, ntTxt, nt2BtnBox.centerX(), nt2BtnBox.centerY() + 7 * u, 20 * u, nt2On ? 0xFFF0C8FF : DIM, Paint.Align.CENTER);
        midR = nt2BtnBox.left - gap;
        if (storyManualIdx >= 0 && storyManualIdx != curIdx) {
            float aw = 96 * u;
            storyNowBox.set(midR - aw, y + 4 * u, midR, y + 4 * u + bh);
            fill.setColor(0xFF4A3A10);
            c.drawRoundRect(storyNowBox, 10 * u, 10 * u, fill);
            stroke.setColor(GOLD);
            stroke.setStrokeWidth(1.5f * u);
            c.drawRoundRect(storyNowBox, 10 * u, 10 * u, stroke);
            label(c, "Actual", storyNowBox.centerX(), storyNowBox.centerY() + 8 * u, 20 * u, GOLD, Paint.Align.CENTER);
            midR = storyNowBox.left - gap;
        }
        String chTitle = (idx + 1) + "/" + StoryGuide.CHAPTERS.length + " · " + ch.title;
        fitLabel(c, chTitle, (midL + midR) / 2f, y + 34 * u, 25 * u, midR - midL, GOLD, Paint.Align.CENTER);
        y += bh + 16 * u;

        // Card 1: Objetivo y ruta clara
        y = drawGuideCard(c, in, y, u, "Objetivo y ruta", new String[]{ ch.where }, 0xFF183060, 0xFF80C8FF, false);
        // Card 2: Equipo recomendado para esta zona
        y = drawGuideCard(c, in, y, u, "Equipo recomendado en esta zona", new String[]{ ch.team }, 0xFF123A30, 0xFF80F0B8, false);
        // Card 3: Claves de la zona y preparación
        y = drawGuideCard(c, in, y, u, "Claves y orientación de la zona", ch.hints, 0xFF14244C, 0xFF9AE8B0, true);
        // Card 4: Notas específicas de New Threat 2.0
        if (nt2On && ch.ntNotes != null && ch.ntNotes.length > 0) {
            y = drawGuideCard(c, in, y, u, "New Threat 2.0 (Cambios y avisos del mod)", ch.ntNotes, 0xFF2E1644, 0xFFE6A8FF, true);
        }
        // Card 5: Exploración y secundarias disponibles aquí
        y = drawGuideCard(c, in, y, u, "Exploración y secundarias", ch.sidequests, 0xFF1A2048, 0xFFB8D8FF, true);
        // Card 6: Perdibles en este tramo (if viewing current chapter)
        if (idx == curIdx) {
            Missables.Stretch ms = Missables.at(gm);
            if (ms != null) {
                y = drawGuideCard(c, in, y, u, ms.headingEs, ms.thingsEs, 0xFF3E2E0C, 0xFFFFD24A, true);
            }
        }
        return y + 10 * u;
    }

    private float drawGuideCard(Canvas c, RectF in, float y, float u, String heading, String[] bullets,
                                int bg, int accent, boolean showBullets) {
        if (bullets == null || bullets.length == 0) return y;
        float textSz = 24 * u, lh = 31 * u;
        float totalH = 48 * u;
        List<List<String>> wrapped = new ArrayList<>();
        for (String b : bullets) {
            List<String> lines = wrap(b, textSz, in.width() - (showBullets ? 52 : 30) * u);
            wrapped.add(lines);
            totalH += lines.size() * lh + 8 * u;
        }
        totalH += 8 * u;
        RectF box = new RectF(in.left, y, in.right, y + totalH);
        fill.setShader(null);
        fill.setColor(bg);
        c.drawRoundRect(box, 12 * u, 12 * u, fill);
        stroke.setColor(accent & 0x80FFFFFF);
        stroke.setStrokeWidth(2 * u);
        c.drawRoundRect(box, 12 * u, 12 * u, stroke);
        label(c, heading, box.left + 14 * u, box.top + 34 * u, 27 * u, accent, Paint.Align.LEFT);
        float cy = box.top + 66 * u;
        for (List<String> lines : wrapped) {
            boolean first = true;
            for (String line : lines) {
                if (showBullets && first) label(c, "•", box.left + 16 * u, cy, textSz, accent, Paint.Align.LEFT);
                label(c, line, box.left + (showBullets ? 36 : 14) * u, cy, textSz, WHITE, Paint.Align.LEFT);
                cy += lh;
                first = false;
            }
            cy += 8 * u;
        }
        return y + totalH + 12 * u;
    }

    private float drawEnemySkillsGuide(Canvas c, RectF in, float y, float u) {
        int mask = state.optInt("eskill", 0);
        int learned = Integer.bitCount(mask & 0xFFFFFF);
        label(c, "Habilidades Enemigas aprendidas", in.left, y + 32 * u, 27 * u, GOLD, Paint.Align.LEFT);
        label(c, learned + " / 24", in.right, y + 32 * u, 27 * u, learned == 24 ? 0xFF7CE8A8 : WHITE, Paint.Align.RIGHT);
        bar(c, in.left, y + 44 * u, in.width(), 12 * u, learned / 24.0, 0xFF2F6FD8, 0xFF7CE8A8);
        y += 68 * u;
        for (EnemySkillGuide.Skill sk : EnemySkillGuide.ALL) {
            boolean ok = ((mask >> sk.bit) & 1) != 0;
            String mark = ok ? "✓ " : "○ ";
            int nc = ok ? 0xFF8CE8A0 : WHITE;
            float rx = in.right;
            if (sk.missable && !ok) {
                String tag = "PERDIBLE";
                float tw = measure(tag, 19 * u) + 14 * u;
                RectF tb = new RectF(rx - tw, y + 4 * u, rx, y + 32 * u);
                fill.setShader(null);
                fill.setColor(0xFF6A1E1E);
                c.drawRoundRect(tb, 8 * u, 8 * u, fill);
                label(c, tag, tb.centerX(), y + 24 * u, 19 * u, 0xFFFFB088, Paint.Align.CENTER);
                rx -= tw + 6 * u;
            }
            if (sk.manip && !ok) {
                String tag = "Manipular";
                float tw = measure(tag, 19 * u) + 14 * u;
                RectF tb = new RectF(rx - tw, y + 4 * u, rx, y + 32 * u);
                fill.setShader(null);
                fill.setColor(0xFF143C54);
                c.drawRoundRect(tb, 8 * u, 8 * u, fill);
                label(c, tag, tb.centerX(), y + 24 * u, 19 * u, 0xFF8AF0F0, Paint.Align.CENTER);
                rx -= tw + 6 * u;
            }
            fitLabel(c, mark + sk.name, in.left, y + 28 * u, 26 * u, rx - in.left - 8 * u, nc, Paint.Align.LEFT);
            String info = sk.enemies + " — " + sk.where;
            fitLabel(c, info, in.left + 26 * u, y + 54 * u, 21 * u, in.width() - 26 * u, ok ? DIM : 0xFFA8B8D8, Paint.Align.LEFT);
            divider(c, in, y + 66 * u, u);
            y += 70 * u;
        }
        return y + 10 * u;
    }

    private float drawLimitsGuide(Canvas c, RectF in, float y, float u) {
        JSONArray party = state.optJSONArray("party");
        if (party == null || party.length() == 0) {
            label(c, "Sin personajes activos", in.centerX(), in.top + 70 * u, 30 * u, DIM, Paint.Align.CENTER);
            return y + 100 * u;
        }
        for (int i = 0; i < party.length(); i++) {
            JSONObject m = party.optJSONObject(i);
            if (m == null) continue;
            int cid = m.optInt("id", -1);
            if (cid < 0 || cid >= LimitGuide.CHARS.length) continue;
            LimitGuide.CharLimits cl = LimitGuide.CHARS[cid];
            int kills = m.optInt("kills", 0);
            int liml = m.optInt("liml", 1);
            JSONArray limu = m.optJSONArray("limu");
            int u1 = limu != null ? limu.optInt(0) : 0;
            int u2 = limu != null ? limu.optInt(1) : 0;
            int u3 = limu != null ? limu.optInt(2) : 0;
            String goal = LimitGuide.nextGoal(cid, kills, u1, u2, u3, liml);
            List<String> gLines = wrap(goal, 23 * u, in.width() - 28 * u);
            List<String> hLines = wrap(cl.lv4Hint, 21 * u, in.width() - 28 * u);
            float cardH = 98 * u + gLines.size() * 30 * u + hLines.size() * 27 * u + 16 * u;
            RectF box = new RectF(in.left, y, in.right, y + cardH);
            fill.setShader(null);
            fill.setColor(0x38102050);
            c.drawRoundRect(box, 12 * u, 12 * u, fill);
            stroke.setColor(0x608FB4E8);
            stroke.setStrokeWidth(2 * u);
            c.drawRoundRect(box, 12 * u, 12 * u, stroke);
            label(c, m.optString("name"), box.left + 14 * u, box.top + 36 * u, 30 * u, WHITE, Paint.Align.LEFT);
            label(c, "Bajas: " + grouped(kills), box.right - 14 * u, box.top + 34 * u, 24 * u, LABEL, Paint.Align.RIGHT);
            // Limit unlock pills: 1-1, 1-2, 2-1, 2-2, 3-1, 3-2, 4
            String[] tags = { "1-1", "1-2", "2-1", "2-2", "3-1", "3-2", "Nv4" };
            float px = box.left + 14 * u, py = box.top + 48 * u, ph = 32 * u;
            for (int k = 0; k < tags.length; k++) {
                if (cl.names[k].isEmpty()) continue;
                boolean has = LimitGuide.has(liml, k);
                float pw = measure(tags[k], 20 * u) + 18 * u;
                RectF pb = new RectF(px, py, px + pw, py + ph);
                fill.setColor(has ? 0xFF4A3A10 : 0xFF182038);
                c.drawRoundRect(pb, 8 * u, 8 * u, fill);
                stroke.setColor(has ? GOLD : 0x40FFFFFF);
                stroke.setStrokeWidth(1.5f * u);
                c.drawRoundRect(pb, 8 * u, 8 * u, stroke);
                label(c, tags[k], pb.centerX(), py + 23 * u, 20 * u, has ? GOLD : DIM, Paint.Align.CENTER);
                px += pw + 8 * u;
            }
            float cy = box.top + 106 * u;
            for (String gl : gLines) {
                label(c, gl, box.left + 14 * u, cy, 23 * u, 0xFFA8FFD0, Paint.Align.LEFT);
                cy += 30 * u;
            }
            cy += 4 * u;
            for (String hl : hLines) {
                label(c, hl, box.left + 14 * u, cy, 21 * u, 0xFFA8B8D8, Paint.Align.LEFT);
                cy += 27 * u;
            }
            y += cardH + 12 * u;
        }
        return y + 10 * u;
    }

    private float drawChocoboGuide(Canvas c, RectF in, float y, float u) {
        label(c, "Tus establos de Chocobos", in.left, y + 32 * u, 28 * u, GOLD, Paint.Align.LEFT);
        divider(c, in, y + 44 * u, u);
        y += 54 * u;
        JSONArray ch = state.optJSONArray("choco");
        if (ch == null || ch.length() == 0) {
            label(c, "Aún no tienes chocobos en los establos de la Granja.", in.left, y + 28 * u, 24 * u, DIM, Paint.Align.LEFT);
            y += 50 * u;
        } else {
            for (int i = 0; i < ch.length(); i++) {
                JSONArray e = ch.optJSONArray(i);
                if (e == null || e.length() < 6) continue;
                int slot = e.optInt(0), type = e.optInt(1), fem = e.optInt(2);
                int spd = e.optInt(3), mspd = e.optInt(4), races = e.optInt(5);
                String tName = ChocoboGuide.typeName(type);
                int tc = ChocoboGuide.typeColor(type);
                label(c, "#" + slot + " " + tName + " (" + (fem == 1 ? "Hembra" : "Macho") + ")", in.left, y + 30 * u, 25 * u, tc, Paint.Align.LEFT);
                label(c, "Vel " + spd + "/" + mspd + " · " + races + " vict.", in.right, y + 30 * u, 22 * u, LIGHT, Paint.Align.RIGHT);
                divider(c, in, y + 42 * u, u);
                y += 46 * u;
            }
            y += 10 * u;
        }
        label(c, "Guía rápida hasta el Chocobo Dorado", in.left, y + 32 * u, 28 * u, 0xFF80C8FF, Paint.Align.LEFT);
        divider(c, in, y + 44 * u, u);
        y += 54 * u;
        for (String[] step : ChocoboGuide.STEPS) {
            y = drawGuideCard(c, in, y, u, step[0], new String[]{ step[1] }, 0xFF14244C, GOLD, false);
        }
        return y + 10 * u;
    }

    /** Diálogo de confirmación para optimizar equipo/materias, estrategias, builds y deshacer. */
    private void drawOptPopup(Canvas c, float W, float H, float u) {
        fill.setShader(null);
        fill.setColor(0xC0000000);
        c.drawRect(0, 0, W, H, fill);
        float pw = Math.min(W - 40 * u, 820 * u);
        float stratH = 50 * u, btnH = 70 * u, preH = 52 * u, botH = 56 * u, gap = 10 * u;
        float ph = 86 * u + stratH + gap + 3 * (btnH + gap) + 34 * u + preH + gap + botH + 22 * u;
        float pl = (W - pw) / 2f, pt = Math.max(14 * u, (H - ph) / 2f);
        optModalBox.set(pl, pt, pl + pw, pt + ph);
        window(c, pl, pt, pl + pw, pt + ph);
        label(c, "Optimizar y Builds (Roles de Lore)", pl + pw / 2f, pt + 42 * u, 30 * u, GOLD, Paint.Align.CENTER);
        fitLabel(c, "Aeris Supp · Barret Tanque · Tifa/Cloud/Cid DPS · Yuffie Morfo (Morfo siempre equipado)", pl + pw / 2f, pt + 72 * u, 19 * u, pw - 36 * u, LIGHT, Paint.Align.CENTER);

        // Strategy selector row: Equilibrado / Farm AP / Jefes
        float y = pt + 86 * u;
        String[] strats = { "Equilibrado", "Farm AP", "Jefes" };
        float sw = (pw - 48 * u - 2 * gap) / 3f;
        for (int i = 0; i < 3; i++) {
            float sx = pl + 24 * u + i * (sw + gap);
            optStratBoxes[i].set(sx, y, sx + sw, y + stratH);
            boolean sel = (i == optStrat);
            if (sel) goldWindow(c, optStratBoxes[i], true);
            else {
                fill.setShader(null);
                fill.setColor(0xFF1A2858);
                c.drawRoundRect(optStratBoxes[i], 10 * u, 10 * u, fill);
                stroke.setColor(0x70FFFFFF);
                stroke.setStrokeWidth(2 * u);
                c.drawRoundRect(optStratBoxes[i], 10 * u, 10 * u, stroke);
            }
            fitLabel(c, strats[i], optStratBoxes[i].centerX(), optStratBoxes[i].centerY() + 9 * u, 23 * u, sw - 12 * u,
                    sel ? 0xFF2A1A00 : WHITE, Paint.Align.CENTER);
        }
        y += stratH + gap;

        String[] titles = { "Equipo + Materias", "Solo Equipo", "Solo Materias" };
        String[] subs = {
            optStrat == 1 ? "Prioriza armas/armaduras Doble/Triple AP y materias sin dominar"
                : optStrat == 2 ? "Prioriza Cinta, defensas, Ataque Final+Fénix y Barrera/Cura"
                : "Mejores armas, armaduras, accesorios y combos enlazados",
            "Armas, armaduras y accesorios (mantiene tus materias)",
            "Combos y mejores materias en las ranuras actuales"
        };
        int[] bgs = { 0xFF144A34, 0xFF1D3566, 0xFF282468 };
        int[] bds = { 0xFF7CE8A8, 0xFF8FB4E8, 0xFFC0A0FF };
        for (int i = 0; i < 3; i++) {
            optChoiceBoxes[i].set(pl + 24 * u, y, pl + pw - 24 * u, y + btnH);
            fill.setShader(null);
            fill.setColor(bgs[i]);
            c.drawRoundRect(optChoiceBoxes[i], 12 * u, 12 * u, fill);
            stroke.setColor(bds[i]);
            stroke.setStrokeWidth(2 * u);
            c.drawRoundRect(optChoiceBoxes[i], 12 * u, 12 * u, stroke);
            label(c, titles[i], optChoiceBoxes[i].centerX(), y + 31 * u, 26 * u, WHITE, Paint.Align.CENTER);
            fitLabel(c, subs[i], optChoiceBoxes[i].centerX(), y + 57 * u, 19 * u, optChoiceBoxes[i].width() - 22 * u, LIGHT, Paint.Align.CENTER);
            y += btnH + gap;
        }

        // Presets row (Build 1 & Build 2)
        label(c, "Builds guardadas (se conservan al reiniciar)", pl + pw / 2f, y + 22 * u, 20 * u, LABEL, Paint.Align.CENTER);
        y += 32 * u;
        int builds = state.optInt("builds", 0);
        String[] pLbl = { "Guardar B1", "Cargar B1", "Guardar B2", "Cargar B2" };
        boolean[] pOn = { true, (builds & 1) != 0, true, (builds & 2) != 0 };
        float bw4 = (pw - 48 * u - 3 * gap) / 4f;
        for (int i = 0; i < 4; i++) {
            float bx = pl + 24 * u + i * (bw4 + gap);
            optPresetBoxes[i].set(bx, y, bx + bw4, y + preH);
            fill.setShader(null);
            fill.setColor(pOn[i] ? (i % 2 == 0 ? 0xFF1E325C : 0xFF14424A) : 0xFF1C2030);
            c.drawRoundRect(optPresetBoxes[i], 10 * u, 10 * u, fill);
            stroke.setColor(pOn[i] ? (i % 2 == 0 ? 0xFF8FB4E8 : 0xFF80E8E8) : 0x40FFFFFF);
            stroke.setStrokeWidth(1.5f * u);
            c.drawRoundRect(optPresetBoxes[i], 10 * u, 10 * u, stroke);
            fitLabel(c, pLbl[i], optPresetBoxes[i].centerX(), optPresetBoxes[i].centerY() + 8 * u, 21 * u, bw4 - 10 * u,
                    pOn[i] ? WHITE : DIM, Paint.Align.CENTER);
        }
        y += preH + gap;

        // Bottom row: Deshacer + Cancelar
        boolean canUndo = state.optInt("undo", 0) == 1;
        float halfW = (pw - 48 * u - gap) / 2f;
        optUndoBox.set(pl + 24 * u, y, pl + 24 * u + halfW, y + botH);
        fill.setShader(null);
        fill.setColor(canUndo ? 0xFF4A3A10 : 0xFF1C2030);
        c.drawRoundRect(optUndoBox, 12 * u, 12 * u, fill);
        stroke.setColor(canUndo ? GOLD : 0x40FFFFFF);
        stroke.setStrokeWidth(2 * u);
        c.drawRoundRect(optUndoBox, 12 * u, 12 * u, stroke);
        label(c, "Deshacer último", optUndoBox.centerX(), optUndoBox.centerY() + 9 * u, 24 * u, canUndo ? GOLD : DIM, Paint.Align.CENTER);

        optChoiceBoxes[3].set(optUndoBox.right + gap, y, pl + pw - 24 * u, y + botH);
        fill.setColor(0xFF3A2430);
        c.drawRoundRect(optChoiceBoxes[3], 12 * u, 12 * u, fill);
        stroke.setColor(0x90FFFFFF);
        stroke.setStrokeWidth(2 * u);
        c.drawRoundRect(optChoiceBoxes[3], 12 * u, 12 * u, stroke);
        label(c, "Cancelar", optChoiceBoxes[3].centerX(), optChoiceBoxes[3].centerY() + 9 * u, 24 * u, WHITE, Paint.Align.CENTER);
    }

    /** The world map with where the party and its vehicles are (from the savemap when the party
     *  is not on the world map now). */
    private float drawMap(Canvas c, RectF in, float u) {
        android.graphics.Bitmap map = gameMap != null ? gameMap : worldMap;
        if (map == null) {
            label(c, "The world map appears after the game files are found", in.centerX(), in.top + 70 * u, 28 * u, DIM, Paint.Align.CENTER);
            return in.top + 100 * u;
        }
        // Docked 4-layer toggle bar above the map (never overlaps northern islands)
        RectF mapArea = new RectF(in);
        if (tacticalMode) {
            float bh = 40 * u, gap = 8 * u;
            int nl = ChocoboGuide.LAYER_NAMES.length;
            float bw = (in.width() - gap * (nl - 1)) / nl;
            for (int i = 0; i < nl; i++) {
                float bx = in.left + i * (bw + gap);
                mapLayerBoxes[i].set(bx, in.top + 2 * u, bx + bw, in.top + 2 * u + bh);
                boolean on = (mapLayerMask & (1 << i)) != 0;
                int lc = ChocoboGuide.LAYER_COLORS[i];
                fill.setShader(null);
                fill.setColor(on ? ((lc & 0x00FFFFFF) | 0x35000000) : 0xFF141A30);
                c.drawRoundRect(mapLayerBoxes[i], 10 * u, 10 * u, fill);
                stroke.setColor(on ? lc : 0x45FFFFFF);
                stroke.setStrokeWidth((on ? 2f : 1.3f) * u);
                c.drawRoundRect(mapLayerBoxes[i], 10 * u, 10 * u, stroke);
                String lbl = (on ? "● " : "○ ") + ChocoboGuide.LAYER_NAMES[i];
                fitLabel(c, lbl, mapLayerBoxes[i].centerX(), mapLayerBoxes[i].centerY() + 7 * u, 20 * u, bw - 10 * u,
                        on ? lc : DIM, Paint.Align.CENTER);
            }
            mapArea.top += bh + 10 * u;
        }
        // Full land bounds with margin for Round Island (top-right), Wutai (west), Quadra Magic (east), Cactus (south)
        final float cx0 = 0.04f, cx1 = 0.965f, cz0 = 0.02f, cz1 = 0.985f;
        float cw = (cx1 - cx0) * WorldMap.WORLD_W, ch = (cz1 - cz0) * WorldMap.WORLD_H;
        float mw = mapArea.width(), mh = mw * ch / cw;
        if (mh > mapArea.height()) { mh = mapArea.height(); mw = mh * cw / ch; }
        RectF frame = new RectF(mapArea.centerX() - mw / 2, mapArea.centerY() - mh / 2,
                mapArea.centerX() + mw / 2, mapArea.centerY() + mh / 2);
        mapViewport.set(frame);

        // Apply zoom (1.0x .. 4.0x) and clamped pan inside frame
        mapZoom = Math.max(1f, Math.min(4f, mapZoom));
        float zw = frame.width() * mapZoom, zh = frame.height() * mapZoom;
        float maxPanX = Math.max(0f, (zw - frame.width()) / 2f);
        float maxPanY = Math.max(0f, (zh - frame.height()) / 2f);
        mapPanX = Math.max(-maxPanX, Math.min(maxPanX, mapPanX));
        mapPanY = Math.max(-maxPanY, Math.min(maxPanY, mapPanY));
        RectF dst = new RectF(frame.centerX() - zw / 2f + mapPanX, frame.centerY() - zh / 2f + mapPanY,
                frame.centerX() + zw / 2f + mapPanX, frame.centerY() + zh / 2f + mapPanY);

        android.graphics.Rect src = new android.graphics.Rect(Math.round(cx0 * map.getWidth()), Math.round(cz0 * map.getHeight()),
                Math.round(cx1 * map.getWidth()), Math.round(cz1 * map.getHeight()));
        c.save();
        c.clipRect(frame);
        c.drawBitmap(map, src, dst, mapPaint);
        if (tacticalMode && mapLayerMask != 0) {
            // Draw visible POI pins with smart collision-avoiding labels (snapped to real wm0.map)
            List<RectF> placed = new ArrayList<>();
            float lsz = (mapZoom > 1.5f ? 17f : 15.5f) * u, lh = (mapZoom > 1.5f ? 21f : 19f) * u;
            float[] pc = poiCoords;
            for (int pi = 0; pi < ChocoboGuide.MAP_POIS.length; pi++) {
                ChocoboGuide.Poi p = ChocoboGuide.MAP_POIS[pi];
                if ((mapLayerMask & (1 << p.layer)) == 0) continue;
                float pnx = (pc != null && pi * 2 + 1 < pc.length) ? pc[pi * 2] : p.nx;
                float pnz = (pc != null && pi * 2 + 1 < pc.length) ? pc[pi * 2 + 1] : p.nz;
                float px = mapX(dst, Math.round(pnx * WorldMap.WORLD_W), cx0, cx1);
                float py = mapY(dst, Math.round(pnz * WorldMap.WORLD_H), cz0, cz1);
                if (px < frame.left - 8 * u || px > frame.right + 8 * u || py < frame.top - 8 * u || py > frame.bottom + 8 * u) continue;
                int lc = ChocoboGuide.LAYER_COLORS[p.layer];
                // Pin dot
                fill.setShader(null);
                fill.setColor(lc);
                float rad = (p.layer == ChocoboGuide.LAYER_SECRETS ? 5.2f : 4.5f) * u;
                c.drawCircle(px, py, rad, fill);
                stroke.setColor(0xFF060C1A);
                stroke.setStrokeWidth(1.8f * u);
                c.drawCircle(px, py, rad, stroke);

                // Pick a non-overlapping label candidate (above, below, right, left) clamped to frame
                float lw = measure(p.label, lsz) + 9 * u;
                float[][] cands = {
                    { px - lw / 2f, py - lh - 6 * u },
                    { px - lw / 2f, py + 7 * u },
                    { px + 7 * u, py - lh / 2f },
                    { px - lw - 7 * u, py - lh / 2f }
                };
                RectF best = null;
                for (float[] cd : cands) {
                    float lx = Math.max(frame.left + 3 * u, Math.min(frame.right - lw - 3 * u, cd[0]));
                    float ly = Math.max(frame.top + 3 * u, Math.min(frame.bottom - lh - 3 * u, cd[1]));
                    RectF cand = new RectF(lx, ly, lx + lw, ly + lh);
                    boolean hit = false;
                    for (RectF prev : placed) {
                        if (RectF.intersects(cand, prev)) { hit = true; break; }
                    }
                    if (!hit) { best = cand; break; }
                    if (best == null) best = cand;
                }
                placed.add(best);
                fill.setColor(0xD8081024);
                c.drawRoundRect(best, 5 * u, 5 * u, fill);
                stroke.setColor((lc & 0x00FFFFFF) | 0x70000000);
                stroke.setStrokeWidth(1f * u);
                c.drawRoundRect(best, 5 * u, 5 * u, stroke);
                label(c, p.label, best.centerX(), best.bottom - 4.5f * u, lsz, lc, Paint.Align.CENTER);
            }
        }
        List<String> legend = new ArrayList<>();
        JSONArray veh = state.optJSONArray("veh");
        for (int i = 0; veh != null && i < veh.length(); i++) {
            JSONArray v = veh.optJSONArray(i);
            if (v == null) continue;
            String kind = v.optString(0);
            String e = vehicleEmoji(kind);
            float px = mapX(dst, v.optInt(1), cx0, cx1), py = mapY(dst, v.optInt(2), cz0, cz1);
            fill.setShader(null);
            fill.setColor(0xB0101830);
            c.drawCircle(px, py, 22 * u, fill);
            emoji.setTextSize(28 * u);
            c.drawText(e, px, py + 10 * u, emoji);
            String n = vehicleName(kind);
            if (!legend.contains(e + " " + n)) legend.add(e + " " + n);
        }
        int wx = -1, wz = -1;
        if (state.has("wx")) { wx = state.optInt("wx"); wz = state.optInt("wz"); }
        else {
            JSONArray wl = state.optJSONArray("wlead");
            if (wl != null) { wx = wl.optInt(0); wz = wl.optInt(1); }
        }
        if (wx >= 0) {
            float px = mapX(dst, wx, cx0, cx1), py = mapY(dst, wz, cz0, cz1);
            float pulse = (float) (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 180.0));
            fill.setShader(null);
            fill.setColor(0x60FF3030);
            c.drawCircle(px, py, (14 + 10 * pulse) * u, fill);
            fill.setColor(Color.WHITE);
            c.drawCircle(px, py, 9 * u, fill);
            fill.setColor(0xFFE02828);
            c.drawCircle(px, py, 6.5f * u, fill);
            if (state.has("wx")) postInvalidateDelayed(50);   // keep the marker pulsing
            legend.add(0, "● You" + (state.has("wx") ? "" : " (last visit)"));
        }
        c.restore();
        stroke.setColor(0x80FFFFFF);
        stroke.setStrokeWidth(2 * u);
        c.drawRect(frame, stroke);
        // Floating zoom controls (+ / - / 1x) at bottom-right of map frame
        float zb = 44 * u, zgap = 6 * u, zr = frame.right - 10 * u, zbot = frame.bottom - 10 * u;
        mapZoomInBox.set(zr - zb, zbot - zb, zr, zbot);
        mapZoomOutBox.set(mapZoomInBox.left - zgap - zb, zbot - zb, mapZoomInBox.left - zgap, zbot);
        fill.setShader(null);
        fill.setColor(0xCC101C38);
        c.drawRoundRect(mapZoomInBox, 10 * u, 10 * u, fill);
        c.drawRoundRect(mapZoomOutBox, 10 * u, 10 * u, fill);
        stroke.setColor(0x9090B8F0);
        stroke.setStrokeWidth(1.8f * u);
        c.drawRoundRect(mapZoomInBox, 10 * u, 10 * u, stroke);
        c.drawRoundRect(mapZoomOutBox, 10 * u, 10 * u, stroke);
        label(c, "+", mapZoomInBox.centerX(), mapZoomInBox.centerY() + 10 * u, 30 * u, mapZoom < 3.99f ? WHITE : DIM, Paint.Align.CENTER);
        label(c, "−", mapZoomOutBox.centerX(), mapZoomOutBox.centerY() + 10 * u, 30 * u, mapZoom > 1.01f ? WHITE : DIM, Paint.Align.CENTER);
        if (mapZoom > 1.01f) {
            String ztxt = String.format(java.util.Locale.US, "%.1f×", mapZoom);
            float zwb = measure(ztxt, 20 * u) + 18 * u;
            mapZoomResetBox.set(mapZoomOutBox.left - zgap - zwb, zbot - zb, mapZoomOutBox.left - zgap, zbot);
            fill.setColor(0xCC3A2E10);
            c.drawRoundRect(mapZoomResetBox, 10 * u, 10 * u, fill);
            stroke.setColor(GOLD);
            stroke.setStrokeWidth(1.8f * u);
            c.drawRoundRect(mapZoomResetBox, 10 * u, 10 * u, stroke);
            label(c, ztxt, mapZoomResetBox.centerX(), mapZoomResetBox.centerY() + 7 * u, 20 * u, GOLD, Paint.Align.CENTER);
        }
        if (!legend.isEmpty()) {
            float lw = 16 * u;                         // the legend's width, to size its backing
            for (String s : legend) {
                int sp = s.indexOf(' ');
                lw += (s.startsWith("●") ? 26 * u : 34 * u) + measure(s.substring(sp + 1), 26 * u) + 24 * u;
            }
            RectF box = new RectF(frame.left + 10 * u, frame.bottom - 54 * u, frame.left + 10 * u + lw, frame.bottom - 10 * u);
            fill.setShader(null);
            fill.setColor(0xB0101830);
            c.drawRoundRect(box, 12 * u, 12 * u, fill);
            float lx = box.left + 12 * u, ly = box.bottom - 13 * u;
            for (String s : legend) {
                boolean you = s.startsWith("●");
                if (you) {
                    fill.setColor(0xFFE02828);
                    c.drawCircle(lx + 9 * u, ly - 10 * u, 9 * u, fill);
                    label(c, s.substring(2), lx + 26 * u, ly, 26 * u, LIGHT, Paint.Align.LEFT);
                    lx += 26 * u + measure(s.substring(2), 26 * u) + 24 * u;
                } else {
                    int sp = s.indexOf(' ');
                    emoji.setTextSize(26 * u);
                    c.drawText(s.substring(0, sp), lx + 14 * u, ly, emoji);
                    label(c, s.substring(sp + 1), lx + 34 * u, ly, 26 * u, LIGHT, Paint.Align.LEFT);
                    lx += 34 * u + measure(s.substring(sp + 1), 26 * u) + 24 * u;
                }
            }
        }
        return in.bottom;
    }

    /** World x / z to the trimmed map drawn in dst. */
    private static float mapX(RectF dst, int x, float c0, float c1) {
        return dst.left + dst.width() * ((float) x / WorldMap.WORLD_W - c0) / (c1 - c0);
    }

    private static float mapY(RectF dst, int z, float c0, float c1) {
        return dst.top + dst.height() * ((float) z / WorldMap.WORLD_H - c0) / (c1 - c0);
    }

    private static String vehicleEmoji(String k) {
        switch (k) {
        case "highwind": return "✈️";
        case "buggy": return "🚙";
        case "bronco": return "🛩️";
        case "chocobo": return "🐤";
        case "submarine": return "🚢";
        case "ultima": return "🐉";
        default: return "•";
        }
    }

    private static String vehicleName(String k) {
        switch (k) {
        case "highwind": return "Highwind";
        case "buggy": return "Buggy";
        case "bronco": return "Tiny Bronco";
        case "chocobo": return "Chocobo";
        case "submarine": return "Submarine";
        case "ultima": return "Ultimate Weapon";
        default: return k;
        }
    }

    private static String slowText(int percent) { return percent == 50 ? "½×" : percent == 25 ? "¼×" : percent + "%"; }

    /** The boosters as big buttons, a countdown banner when one runs, and the save's counters. */
    private float drawExtras(Canvas c, RectF in, float y, float u) {
        JSONObject st = state.optJSONObject("stats");
        if (st == null) st = new JSONObject();
        long cd = st.optLong("countdown");
        if (cd > 0) {
            RectF bn = new RectF(in.left, y + 4 * u, in.right, y + 64 * u);
            goldWindow(c, bn, false);
            label(c, "Countdown", bn.left + 20 * u, bn.centerY() + 11 * u, 30 * u, 0xFFFFE08A, Paint.Align.LEFT);
            label(c, String.format(java.util.Locale.US, "%d:%02d left", cd / 60, cd % 60), bn.right - 20 * u, bn.centerY() + 11 * u, 30 * u,
                  0xFFFFE08A, Paint.Align.RIGHT);
            y += 80 * u;
        }
        int speed = Math.max(1, state.optInt("speed", 1)), slow = state.optInt("slow");
        String[] names = tacticalMode
                ? new String[] { "Velocidad", "Lento", "Sin combates", "Combate+" }
                : new String[] { "Speed", "Slow", "No battles", "Battle+" };
        int[] cmds = { CMD_SPEED, CMD_SLOW, CMD_BATTLES, CMD_BPLUS };
        boolean[] on = { speed > 1, slow > 0, state.optInt("noenc") == 1, state.optInt("bplus") == 1 };
        String[] val = { speed > 1 ? state.optString("speedx", String.valueOf(speed)) + "×" : "OFF", slow > 0 ? slowText(slow) : "OFF", on[2] ? "ON" : "OFF", on[3] ? "ON" : "OFF" };
        float gap = 12 * u, bh = 74 * u;
        int cols = in.width() >= 4 * 250 * u + 3 * gap ? 4 : in.width() >= 2 * 250 * u + gap ? 2 : 1;   // narrow: one under another
        float bw = (in.width() - (cols - 1) * gap) / cols;
        for (int i = 0; i < names.length; i++) {
            float bx = in.left + (i % cols) * (bw + gap), by = y + 4 * u + (i / cols) * (bh + gap);
            RectF b = new RectF(bx, by, bx + bw, by + bh);
            if (on[i]) {
                fill.setShader(new LinearGradient(b.left, b.top, b.left, b.bottom, 0xFF22306A, 0xFF101A44, Shader.TileMode.CLAMP));
                c.drawRoundRect(b, 12 * u, 12 * u, fill);
                fill.setShader(null);
                stroke.setColor(GOLD);
                stroke.setStrokeWidth(4 * u);
                c.drawRoundRect(b, 12 * u, 12 * u, stroke);
            } else window(c, b.left, b.top, b.right, b.bottom);
            float tw = measure(names[i] + "  ", 30 * u), vw = measure(val[i], 28 * u);
            float sx = b.centerX() - (tw + vw) / 2;
            label(c, names[i] + "  ", sx, b.centerY() + 11 * u, 30 * u, on[i] ? GOLD : WHITE, Paint.Align.LEFT);
            label(c, val[i], sx + tw, b.centerY() + 11 * u, 28 * u, on[i] ? GOLD : LIGHT, Paint.Align.LEFT);
            toggleBoxes.add(b);
            toggleCmds.add(cmds[i]);
        }
        int trows = (names.length + cols - 1) / cols;
        y += trows * bh + (trows - 1) * gap + 24 * u;
        String[][] rows = tacticalMode ? new String[][] {
            { "Combates librados", grouped(st.optLong("battles")) },
            { "Huidas", grouped(st.optLong("escapes")) },
            { "Enemigos derrotados", grouped(st.optLong("kills")) },
            { "Carreras chocobo", grouped(st.optLong("races")) },
            { "Objetos clave", String.valueOf(strings(state.optJSONArray("keys")).size()) },
        } : new String[][] {
            { "Battles fought", grouped(st.optLong("battles")) },
            { "Escapes", grouped(st.optLong("escapes")) },
            { "Enemies defeated", grouped(st.optLong("kills")) },
            { "Chocobo races won", grouped(st.optLong("races")) },
            { "Key items", String.valueOf(strings(state.optJSONArray("keys")).size()) },
        };
        for (String[] row : rows) {
            label(c, row[0], in.left, y + 36 * u, 30 * u, LABEL, Paint.Align.LEFT);
            label(c, row[1], in.right, y + 36 * u, 30 * u, WHITE, Paint.Align.RIGHT);
            divider(c, in, y + 52 * u, u);
            y += 54 * u;
        }
        // Date points (#71): who Cloud is closest to; the highest goes on the Gold Saucer date.
        JSONArray love = state.optJSONArray("love");
        if (love != null && love.length() > 0) {
            y += 20 * u;
            label(c, tacticalMode ? "Puntos de cita" : "Date points", in.left, y + 36 * u, 30 * u, GOLD, Paint.Align.LEFT);
            label(c, tacticalMode ? "mayor = cita Gold Saucer" : "highest = Gold Saucer date", in.right, y + 36 * u, 24 * u, DIM, Paint.Align.RIGHT);
            y += 50 * u;
            int best = -1, top = -1;
            for (int i = 0; i < love.length(); i++) {
                JSONArray e = love.optJSONArray(i);
                int v = e == null ? 0 : e.optInt(1);
                if (v > top) { top = v; best = i; }
            }
            String[] fallback = { "Aerith", "Tifa", "Yuffie", "Barret" };
            for (int i = 0; i < love.length(); i++) {
                JSONArray e = love.optJSONArray(i);
                if (e == null) continue;
                String nm = e.optString(0);
                if (nm.isEmpty() && i < fallback.length) nm = fallback[i];
                int v = e.optInt(1);
                boolean lead = i == best && v > 0;
                label(c, (lead ? "♥ " : "") + nm, in.left, y + 36 * u, 30 * u, lead ? 0xFFFF8FB0 : LABEL, Paint.Align.LEFT);
                float bx = in.left + in.width() * 0.42f, bwid = in.width() * 0.40f;
                bar(c, bx, y + 22 * u, bwid, 10 * u, Math.min(1.0, v / 255.0), lead ? 0xFFFF8FB0 : 0xFF6F8FD0);
                label(c, String.valueOf(v), in.right, y + 36 * u, 30 * u, WHITE, Paint.Align.RIGHT);
                divider(c, in, y + 52 * u, u);
                y += 54 * u;
            }
        }
        return y + 10 * u;
    }

    // ---- the deck -----------------------------------------------------------------------------

    private void drawDeck(Canvas c, float W, float u, float pad, float deckT, float deckH, boolean battle) {
        if (!deck) return;
        float gap = 12 * u;
        int rows = narrow() ? 2 : 1, per = (buttons.length + rows - 1) / rows;
        float bw = (W - 2 * pad - gap * (per - 1)) / per, bh = (deckH - gap * (rows - 1)) / rows;
        for (int i = 0; i < buttons.length; i++) {
            Button b = buttons[i];
            float l = pad + (i % per) * (bw + gap), top = deckT + (i / per) * (bh + gap);
            b.box.set(l, top, l + bw, top + bh);
            boolean on = (b.cmd == CMD_SPEED && state.optInt("speed", 1) > 1)
                    || (b.cmd == CMD_SLOW && state.optInt("slow") > 0)
                    || (b.cmd == CMD_BATTLES && state.optInt("noenc") == 1)
                    || (b.cmd == CMD_BPLUS && state.optInt("bplus") == 1);
            window(c, b.box.left, b.box.top, b.box.right, b.box.bottom);
            if (on) {
                stroke.setColor(GOLD);
                stroke.setStrokeWidth(5 * u);
                c.drawRoundRect(b.box, 14 * u, 14 * u, stroke);
            }
            if (b == pressed) {
                fill.setColor(0x55FFFFFF);
                c.drawRoundRect(b.box, 14 * u, 14 * u, fill);
            }
            String t;
            if (tacticalMode) {
                if (b.pad == PAD_Y) t = battle ? "Atrás" : "Menú";
                else if (b.cmd == CMD_SAVE) t = "Guardar";
                else if (b.cmd == CMD_LOAD) t = "Cargar";
                else if (b.cmd == CMD_SPEED) t = state.optInt("speed", 1) > 1 ? "Vel. " + state.optString("speedx", String.valueOf(state.optInt("speed", 1))) + "×" : "Vel.";
                else if (b.cmd == CMD_SLOW) t = state.optInt("slow") > 0 ? "Lento " + slowText(state.optInt("slow")) : "Lento";
                else if (b.cmd == CMD_BATTLES) t = state.optInt("noenc") == 1 ? "Sin comb." : "Combates";
                else if (b.cmd == CMD_BPLUS) t = "Combate+";
                else t = b.label;
            } else {
                t = (battle && b.pad == PAD_Y) ? "Back" : b.label;
                if (b.cmd == CMD_SPEED && state.optInt("speed", 1) > 1) t = "Speed " + state.optString("speedx", String.valueOf(state.optInt("speed", 1))) + "×";
                else if (b.cmd == CMD_SLOW && state.optInt("slow") > 0) t = "Slow " + slowText(state.optInt("slow"));
                else if (b.cmd == CMD_BATTLES && state.optInt("noenc") == 1) t = "No battles";
            }
            emoji.setTextSize(30 * u);
            emoji.setColor(on ? GOLD : WHITE);
            c.drawText(b.icon, b.box.centerX(), b.box.top + bh * 0.40f, emoji);
            fitLabel(c, t, b.box.centerX(), b.box.top + bh * 0.80f, 30 * u, bw - 12 * u, on ? GOLD : WHITE, Paint.Align.CENTER);
        }
    }

    // ---- battle windows on this screen (Settings: off by default; companion_render.cpp) -------

    private void drawBattleWindows(Canvas c, float W, float u, float pad, float deckT) {
        JSONArray en = state.optJSONArray("enemies");
        int ne = en == null ? 0 : en.length();
        int rows = Math.max(1, (ne + 1) / 2);
        float rowH = 50 * u, enT = pad, enB = enT + 16 * u + rows * rowH;
        fill.setShader(null);
        fill.setColor(Color.BLACK);
        c.drawRect(0, 0, W, enB + pad, fill);
        window(c, pad, enT, W - pad, enB);
        float colW = (W - pad * 2 - 80 * u) / 2f;   // 20 margins, 40 between the columns
        for (int i = 0; i < ne; i++) {
            JSONObject e = en.optJSONObject(i);
            int hp = e.optInt("hp"), mhp = Math.max(1, e.optInt("mhp"));
            float x = pad + 20 * u + (i % 2) * (colW + 40 * u), y = enT + 8 * u + (i / 2) * rowH;
            String nm = e.optString("name");
            label(c, nm.isEmpty() ? "#" + e.optInt("slot") : nm, x, y + 28 * u, 28 * u, hp > 0 ? Color.WHITE : 0xFF8090B0, Paint.Align.LEFT);
            label(c, hp + "/" + mhp, x + colW, y + 28 * u, 26 * u, 0xFFDCDCF0, Paint.Align.RIGHT);
            bar(c, x, y + 36 * u, colW, 8 * u, (double) hp / mhp, 0xFFE05050);
        }
        // the game's windows in between (native code draws them; leave the area clear)
        int areaTop = (int) (enB + pad), areaBottom = (int) (deckT - pad);
        if (areaTop != this.areaTop || areaBottom != this.areaBottom) {
            this.areaTop = areaTop; this.areaBottom = areaBottom;
            nativeSetArea(areaTop, areaBottom);
        }
        fill.setColor(Color.BLACK);
        c.drawRect(0, areaBottom, W, getHeight(), fill);
        regions = state.optJSONArray("layout");
    }

    /** The hide button: a small window with a chevron pointing toward the panels' outer edge. */
    private void drawHideButton(Canvas c, RectF b, float u) {
        window(c, b.left, b.top, b.right, b.bottom);
        if (hidePressed) {
            fill.setShader(null);
            fill.setColor(0x55FFFFFF);
            c.drawRoundRect(b, 14 * u, 14 * u, fill);
        }
        stroke.setColor(WHITE);
        stroke.setStrokeWidth(5 * u);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        float cx = b.centerX(), cy = b.centerY(), dx = b.width() * 0.13f, dy = b.height() * 0.22f;
        // panels at the game's right hide to the right: the chevron points right (away from the game)
        float tip = hideAtLeft ? cx + dx : cx - dx, back = hideAtLeft ? cx - dx : cx + dx;
        c.drawLine(back, cy - dy, tip, cy, stroke);
        c.drawLine(tip, cy, back, cy + dy, stroke);
        stroke.setStrokeCap(Paint.Cap.BUTT);
    }

    /** An open book: two pages with a few lines, on the window's colours. */
    private void drawBook(Canvas c, RectF b, float u) {
        float cx = b.centerX(), w = b.width() * 0.42f, top = b.top + b.height() * 0.2f, bot = b.bottom - b.height() * 0.16f;
        float sag = b.height() * 0.08f;
        fill.setShader(null);
        for (int side = -1; side <= 1; side += 2) {
            android.graphics.Path p = new android.graphics.Path();
            p.moveTo(cx, top + sag);
            p.quadTo(cx + side * w * 0.5f, top - sag, cx + side * w, top);
            p.lineTo(cx + side * w, bot);
            p.quadTo(cx + side * w * 0.5f, bot - sag * 2, cx, bot);
            p.close();
            fill.setColor(0xFFF2EEDC);
            c.drawPath(p, fill);
            stroke.setColor(0xFF2A3A80);
            stroke.setStrokeWidth(3 * u);
            c.drawPath(p, stroke);
            stroke.setStrokeWidth(2 * u);
            stroke.setColor(0xFF8090B0);
            for (int k = 1; k <= 3; k++) {
                float y = top + sag + (bot - top - sag) * k / 4.5f;
                c.drawLine(cx + side * w * 0.18f, y, cx + side * w * 0.82f, y - sag * 0.6f, stroke);
            }
        }
    }

    /** Pixel Guide on this (the bottom) screen: the panels step aside, and its back button
     *  brings them back. Started straight from here, with no activity of ours on this screen:
     *  the Thor gives an app with an activity on the bottom screen that screen's volume (0 out
     *  of the box), which muted the game while the guide was open. Its launcher intent brings a
     *  guide that is already running back to the front, on the page it was left on. */
    private void openGuide() {
        try {
            android.content.Intent i = new android.content.Intent(guide);
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION);
            android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
            if (getDisplay() != null) o.setLaunchDisplayId(getDisplay().getDisplayId());
            getContext().startActivity(i, o.toBundle());
            GameActivity.guideOpened(getDisplay() != null ? getDisplay().getDisplayId() : -1);
        } catch (RuntimeException e) {
            flash = "Pixel Guide could not open";
            flashUntil = System.currentTimeMillis() + 2500;
            invalidate();
        }
    }

    // ---- the touch battle menu (battle_menu.cpp "bm") -----------------------------------------
    // In battle the Auto tab is the game's battle menu drawn for touch: the enemies across the
    // top (tap one for what Sense would tell), whose turn it is with the party's portraits and
    // ATB, then the commands as big buttons. A tap steers the game's own cursor there and
    // presses OK (native code, one D-pad step at a time); the game's cursor, moved by either,
    // is drawn as the gold outline and the hand.

    private static native void nativeBattleMenu(int kind, int a, int b);
    private static native void nativeBattleMenuShown();
    private static native void nativeBattleMenuLayout(int per);   // the D-pad follows this list's layout
    private static final int BM_CMD = 1, BM_CHANGE = 2, BM_DEFEND = 3, BM_LIST = 4, BM_TARGET = 5, BM_BACK = 6, BM_ALL = 7,
            BM_ENEMY = 100, BM_ENEMY_BACK = 101, BM_GUIDE = 102, BM_MORE = 103;
    private static final String[] ELEMENTS = { "Fire", "Ice", "Lightning", "Earth", "Poison", "Gravity", "Water", "Wind",
                                               "Holy", "Restorative", "Cut", "Hit", "Punch", "Shoot", "Shout", "Hidden" };
    private boolean battleMenuOn = true;
    void setBattleMenu(boolean on) { battleMenuOn = on; }
    /** Settings > Screen: the game's own battle windows left off the top screen while the menu is here. */
    private boolean battleMenuHideTop = true;
    void setBattleMenuHideTop(boolean on) { battleMenuHideTop = on; }
    /** When the battle menu (with the game's windows off the top screen) was last drawn: the top
     *  screen's BattleHud shows the HP while it is recent. */
    private static volatile long bmDrawnAt;
    static boolean battleMenuActive() { return android.os.SystemClock.uptimeMillis() - bmDrawnAt < 700; }
    /** More: the header, tabs, enemy tiles and touch deck around the battle menu (Close hides them). */
    private boolean bmMore;
    /** Settings > Display > Battle menu "Always the full view" (Reddit): battles start with the
     *  header, tabs, enemy tiles and touch deck around the commands; Close still closes them. */
    private boolean bmFull;
    void setBattleMenuFull(boolean on) { bmFull = on; if (!battleNow) bmMore = on; }
    private boolean bmCompact;               // the battle menu drawn on its own (no header, tabs or deck)

    private static final class Hit {
        final RectF box; final int kind, a, b;
        Hit(RectF box, int kind, int a, int b) { this.box = box; this.kind = kind; this.a = a; this.b = b; }
    }
    private final List<Hit> bmHits = new ArrayList<>();
    private final RectF bmArea = new RectF(), bmListBox = new RectF();
    private boolean bmShown;                 // drawn this frame
    private int bmEnemy = -1;                // the enemy whose details are open (its slot), or -1
    private float bmScroll, bmScrollMax;     // the open list's scroll (pixels)
    private int bmScrollFor = -99;           // the window it belongs to
    private int bmLastCursor = -1;           // the list cursor last drawn (scroll follows it)
    private String bmPicked = "";            // the list entry the cursor was on (shown while targeting)
    private int bmPickedElem;
    private boolean bmDragging, bmDragMoved;
    private float bmDragY0, bmScroll0;
    private Hit bmPressed;

    private static final int DEFEND = 0xFFA83232, SMALL_CMD = 0xFF242C55;

    private static int cmdColor(int id) {
        switch (id) {
        case 1: case 0x18: case 0x19: case 0x1a: case 0x1b: return 0xFF2A3E9E;   // Attack, Cloud's 2x-Cut etc.
        case 2: case 0x15: return 0xFF2E8A4A;                                       // Magic, W-Magic (magic materia green)
        case 3: case 0x16: return 0xFF6C45C2;                                       // Summon, W-Summon
        case 4: case 0x17: return 0xFFC7841B;                                       // Item, W-Item
        case 0xd: return 0xFF1F7FA8;                                                // E.Skill
        case 5: case 0x11: return 0xFF2E6E7A;                                       // Steal, Mug
        case 6: return 0xFF3A6FB0;                                                  // Sense
        default: return 0xFF4A5578;
        }
    }

    /** A hue-cycling colour (the game's Limit flash), at this moment. */
    private static int flashColor(float speed, float sat, float val) {
        float h = (android.os.SystemClock.uptimeMillis() * speed / 1000f * 360f) % 360f;
        return Color.HSVToColor(new float[] { h, sat, val });
    }

    private void bmButton(Canvas c, RectF b, int color, boolean flash, String label, float size, float u, boolean lit) {
        fill.setShader(null);
        fill.setColor(flash ? flashColor(0.8f, 0.65f, 0.85f) : color);
        float rad = Math.min(b.height(), b.width()) * 0.22f;
        c.drawRoundRect(b, rad, rad, fill);
        stroke.setColor(flash ? 0xFFFFFFFF : 0x90FFFFFF);
        stroke.setStrokeWidth((flash ? 5 : 3) * u);
        c.drawRoundRect(b, rad, rad, stroke);
        fitLabel(c, label, b.centerX(), b.centerY() + size * 0.36f, size, b.width() - 24 * u, WHITE, Paint.Align.CENTER);
        if (lit) bmCursor(c, b, u);
    }

    /** A command place this character doesn't have: a faint outline, so the others stay put. */
    private void emptySlot(Canvas c, RectF b, float u) {
        stroke.setColor(0x30FFFFFF);
        stroke.setStrokeWidth(2 * u);
        float rad = Math.min(b.height(), b.width()) * 0.22f;
        c.drawRoundRect(b, rad, rad, stroke);
    }

    /** The game's cursor: a gold outline and the hand, bobbing at the left. */
    private void bmCursor(Canvas c, RectF b, float u) {
        stroke.setColor(0xFFFFD24A);
        stroke.setStrokeWidth(6 * u);
        float rad = Math.min(b.height(), b.width()) * 0.22f;
        r.set(b.left - 5 * u, b.top - 5 * u, b.right + 5 * u, b.bottom + 5 * u);
        c.drawRoundRect(r, rad + 5 * u, rad + 5 * u, stroke);
        float bob = (float) Math.sin(android.os.SystemClock.uptimeMillis() / 160.0) * 5 * u;
        emoji.setTextSize(44 * u);
        emoji.setColor(WHITE);
        c.drawText("👉", b.left - 6 * u + bob, b.centerY() + 16 * u, emoji);
    }

    private android.graphics.Bitmap face(int id) {
        android.graphics.Bitmap[] faces = portraits, modded = gameFaces;
        if (modded != null && id >= 0 && id < modded.length && modded[id] != null) return modded[id];
        return faces != null && id >= 0 && id < faces.length ? faces[id] : null;
    }

    /** A party member's portrait in a frame; the frame flashes when their Limit is ready. */
    private void bmFace(Canvas c, JSONObject m, RectF b, float u) {
        int id = m.optInt("id");
        android.graphics.Bitmap f = face(id);
        fill.setShader(null);
        c.save();
        android.graphics.Path clip = new android.graphics.Path();
        clip.addRoundRect(b, 8 * u, 8 * u, android.graphics.Path.Direction.CW);
        c.clipPath(clip);
        fill.setColor(f != null ? 0xFF101830 : PORTRAIT[Math.max(0, Math.min(8, id))]);
        c.drawRect(b, fill);
        if (f != null) {
            float s = Math.max(b.width() / f.getWidth(), b.height() / f.getHeight());
            float w = f.getWidth() * s, h = f.getHeight() * s;
            r.set(b.centerX() - w / 2, b.top, b.centerX() + w / 2, b.top + h);
            c.drawBitmap(f, null, r, mapPaint);
        } else {
            String n = m.optString("name");
            label(c, n.isEmpty() ? "?" : n.substring(0, 1), b.centerX(), b.centerY() + b.height() * 0.2f, b.height() * 0.58f, WHITE, Paint.Align.CENTER);
        }
        c.restore();
        boolean ready = m.optInt("limit") >= 255;
        stroke.setColor(ready ? flashColor(1.2f, 0.7f, 1f) : 0xFFDCDCF0);
        stroke.setStrokeWidth((ready ? 5 : 3) * u);
        c.drawRoundRect(b, 8 * u, 8 * u, stroke);
    }

    private JSONObject partyAt(int slot) {
        JSONArray p = state.optJSONArray("party");
        return p != null && slot >= 0 && slot < p.length() ? p.optJSONObject(slot) : null;
    }

    private JSONObject enemyAt(int actor) {
        JSONArray en = state.optJSONArray("enemies");
        for (int i = 0; en != null && i < en.length(); i++) {
            JSONObject e = en.optJSONObject(i);
            if (e != null && e.optInt("slot") + 3 == actor) return e;
        }
        return null;
    }

    private static List<String> elementNames(int mask) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < 9; i++) if ((mask & (1 << i)) != 0) out.add(ELEMENTS[i]);
        return out;
    }

    /** What an element mask does to an enemy: "Absorbs", "Immune", "Weak ×2", "Half", or null. */
    private static String elementEffect(JSONObject e, int mask) {
        if (e == null || mask == 0) return null;
        List<String> el = elementNames(mask);
        if (el.isEmpty()) return null;
        for (String s : el) if (strings(e.optJSONArray("absorb")).contains(s)) return "Absorbs";
        for (String s : el) if (strings(e.optJSONArray("void")).contains(s)) return "Immune";
        for (String s : el) if (strings(e.optJSONArray("weak")).contains(s)) return "Weak ×2";
        for (String s : el) if (strings(e.optJSONArray("half")).contains(s)) return "Half";
        return null;
    }

    private float chip(Canvas c, String s, float right, float cy, float u, int bg, int fg) {
        float size = 22 * u, w = measure(s, size) + 18 * u;
        r.set(right - w, cy - 16 * u, right, cy + 16 * u);
        fill.setShader(null);
        fill.setColor(bg);
        c.drawRoundRect(r, 8 * u, 8 * u, fill);
        label(c, s, right - w / 2, cy + 8 * u, size, fg, Paint.Align.CENTER);
        return right - w - 6 * u;
    }

    private static int elementColor(String el) {
        switch (el) {
        case "Fire": return 0xFFE8643A;
        case "Ice": return 0xFF5BB8E8;
        case "Lightning": return 0xFFE8CF3A;
        case "Earth": return 0xFFA5793E;
        case "Poison": return 0xFF8FC44A;
        case "Gravity": return 0xFF9A7AD6;
        case "Water": return 0xFF3A8FE8;
        case "Wind": return 0xFF7ED6B0;
        case "Holy": return 0xFFF0F0C0;
        default: return 0xFFB0B0B0;
        }
    }

    /** The whole battle screen in the area below the tabs. */
    private void drawBattleMenu(Canvas c, RectF area, float u, JSONObject bm, boolean compact) {
        bmShown = true;
        if (battleMenuHideTop) bmDrawnAt = android.os.SystemClock.uptimeMillis();
        bmCompact = compact;
        bmArea.set(area);
        bmHits.clear();
        bmListBox.setEmpty();
        fill.setShader(null);
        final boolean nar = narrow();
        float y = area.top, gap = 10 * u;

        // the enemies: a tile each (name, HP, weaknesses); tap for details (More only: the
        // compact screen leaves the HP to the top screen)
        JSONArray en = state.optJSONArray("enemies");
        int ne = en == null || compact ? 0 : en.length();
        if (ne > 0) {
            int per = nar ? 2 : 3, rows = (ne + per - 1) / per;
            float th = rows > 1 ? 92 * u : 112 * u, tw = (area.width() - gap * (per - 1)) / per;
            for (int i = 0; i < ne; i++) {
                JSONObject e = en.optJSONObject(i);
                if (e == null) continue;
                float tx = area.left + (i % per) * (tw + gap), ty = y + (i / per) * (th + gap);
                RectF b = new RectF(tx, ty, tx + tw, ty + th);
                fill.setColor(bmEnemy == e.optInt("slot") ? 0xFF5A2030 : 0xFF3A1620);
                c.drawRoundRect(b, 12 * u, 12 * u, fill);
                stroke.setColor(0x80FF8C96);
                stroke.setStrokeWidth(2 * u);
                c.drawRoundRect(b, 12 * u, 12 * u, stroke);
                int hp = e.optInt("hp"), mhp = Math.max(1, e.optInt("mhp"));
                String nm = e.optString("name");
                fitLabel(c, nm.isEmpty() ? "Enemy " + e.optInt("slot") : nm, b.left + 14 * u, b.top + 32 * u, 26 * u, tw - 60 * u, WHITE, Paint.Align.LEFT);
                label(c, "ⓘ", b.right - 14 * u, b.top + 32 * u, 26 * u, 0xFFFFB3BB, Paint.Align.RIGHT);
                double f = (double) hp / mhp;
                bar(c, b.left + 14 * u, b.top + th * 0.48f, tw - 28 * u, 10 * u, f, f < 0.5 ? 0xFFFFB03A : 0xFF5AD17A);
                label(c, grouped(hp) + "/" + grouped(mhp), b.left + 14 * u, b.bottom - 14 * u, 22 * u, 0xFFDDDDDD, Paint.Align.LEFT);
                float cx = b.right - 12 * u;
                for (String w : strings(e.optJSONArray("weak"))) {
                    if (cx < b.left + tw * 0.55f) break;
                    cx = chip(c, w.equals("Lightning") ? "Bolt" : w, cx, b.bottom - 22 * u, u, elementColor(w), 0xFF111111);
                }
                bmHits.add(new Hit(b, BM_ENEMY, e.optInt("slot"), 0));
            }
            y += rows * th + (rows - 1) * gap + gap;
        }

        int st = bm.optInt("st", -1), who = bm.optInt("who", -1);
        // the battle's Limit gauges and "ready" bits (the party's own are the last battle's)
        JSONArray lims = bm.optJSONArray("lim");
        int readyBits = bm.optInt("ready");
        for (int i = 0; lims != null && i < 3; i++) {
            JSONObject m = partyAt(i);
            if (m == null) continue;
            try { m.put("limit", (readyBits & (1 << i)) != 0 ? 255 : Math.min(254, lims.optInt(i))); } catch (JSONException ignored) { }
        }
        JSONObject me = partyAt(who);
        // whose turn, with the others' ATB
        float sh = (nar ? 110 : 120) * u;
        RectF strip = new RectF(area.left, y, area.right, y + sh);
        window(c, strip.left, strip.top, strip.right, strip.bottom);
        JSONArray party = state.optJSONArray("party");
        int np = party == null || compact ? 0 : party.length();
        float othersW = compact ? 0 : Math.min(300 * u, strip.width() * 0.34f);
        if (compact) {                       // the guide's book at the strip's right: one tap in battle
            float bs = sh - 36 * u, bw = bs * 1.25f;
            RectF book = new RectF(strip.right - 18 * u - bw, strip.top + 18 * u, strip.right - 18 * u, strip.bottom - 18 * u);
            if (bmPressed != null && bmPressed.kind == BM_GUIDE) {
                fill.setColor(0x55FFFFFF);
                c.drawRoundRect(book, 12 * u, 12 * u, fill);
            }
            drawBook(c, book, u);
            if (guide == null) {
                float br = 12 * u;
                fill.setColor(GuideInstaller.busy ? 0xFFE0B020 : 0xFF40B060);
                c.drawCircle(book.right - br, book.bottom - br, br, fill);
            }
            bmHits.add(new Hit(new RectF(book.left - 12 * u, strip.top, strip.right, strip.bottom), BM_GUIDE, 0, 0));
            othersW = bw + 30 * u;
        }
        if (me != null && st >= 0) {
            RectF fb = new RectF(strip.left + 14 * u, strip.top + 12 * u, strip.left + 14 * u + (sh - 24 * u) * 0.875f, strip.bottom - 12 * u);
            bmFace(c, me, fb, u);
            float x = fb.right + 18 * u, xr = strip.right - othersW - 20 * u;
            fitLabel(c, me.optString("name") + "'s turn", x, strip.top + 44 * u, 32 * u, xr - x - 200 * u, WHITE, Paint.Align.LEFT);
            label(c, compact ? "MP " + me.optInt("mp") : "HP " + me.optInt("hp") + "  MP " + me.optInt("mp"), xr, strip.top + 44 * u, 24 * u, LABEL, Paint.Align.RIGHT);
            int lim = me.optInt("limit");
            boolean ready = lim >= 255;
            label(c, ready ? "LIMIT!" : "Limit", x, strip.top + 88 * u, 24 * u, ready ? 0xFFFFD24A : LABEL, Paint.Align.LEFT);
            float lx = x + 90 * u;
            if (ready) {
                int col = flashColor(1.4f, 0.75f, 1f);
                bar(c, lx, strip.top + 74 * u, xr - lx, 16 * u, 1, col, flashColor(1.4f, 0.4f, 1f));
            } else bar(c, lx, strip.top + 76 * u, xr - lx, 12 * u, lim / 255.0, 0xFFF07FB0, 0xFFC0306E);
        } else {
            label(c, "Waiting…", strip.left + 30 * u, strip.centerY() + 12 * u, 34 * u, LABEL, Paint.Align.LEFT);
        }
        // the others (or everyone, while nobody's turn)
        float oy = strip.top + 14 * u, oh = (sh - 28 * u) / Math.max(1, np - (me != null && st >= 0 ? 1 : 0));
        for (int i = 0; i < np; i++) {
            if (me != null && st >= 0 && i == who) continue;
            JSONObject m = party.optJSONObject(i);
            if (m == null) continue;
            float fs = Math.min(oh - 6 * u, 44 * u);
            RectF fb = new RectF(strip.right - othersW, oy, strip.right - othersW + fs * 0.875f, oy + fs);
            bmFace(c, m, fb, u);
            float bx = fb.right + 12 * u;
            label(c, m.optString("name"), bx, oy + fs * 0.45f, 20 * u, LABEL, Paint.Align.LEFT);
            int ohp = m.optInt("hp"), omhp = Math.max(1, m.optInt("mhp"));
            label(c, "HP " + ohp, strip.right - 18 * u, oy + fs * 0.45f, 20 * u, ohp * 4 <= omhp ? LOW : WHITE, Paint.Align.RIGHT);
            int atb = m.optInt("atb", 0);
            bar(c, bx, oy + fs * 0.62f, strip.right - 18 * u - bx, 8 * u, Math.max(0, atb) / 65535.0, 0xFFF0E070, 0xFFC09020);
            oy += oh;
        }
        y = strip.bottom + gap;
        RectF body = new RectF(area.left, y, area.right, area.bottom);

        if (bmEnemy >= 0) { drawEnemyDetail(c, body, u, enemyAt(bmEnemy + 3)); return; }
        if (me == null || st < 0) return;
        try { nativeBattleMenuLayout(listPer(bm, st)); } catch (UnsatisfiedLinkError ignored) {}   // as drawBmList lays it out
        switch (st) {
        case 1: case 2: case 3: drawCommands(c, body, u, bm, st); break;
        case 0: drawTargets(c, body, u, bm); break;
        case 4: case 5: case 6: case 7: case 0x18: drawBmList(c, body, u, bm, st); break;
        default:
            backRow(c, body, u, "Choose on the top screen");
            break;
        }
    }

    private float backRow(Canvas c, RectF body, float u, String title) {
        float h = 64 * u;
        RectF b = new RectF(body.left, body.top, body.left + 190 * u, body.top + h);
        bmButton(c, b, 0xFF3A3F5C, false, "↩ Back", 28 * u, u, false);
        bmHits.add(new Hit(b, BM_BACK, 0, 0));
        fitLabel(c, title, body.right - 10 * u, body.top + h / 2 + 10 * u, 28 * u, body.width() - 230 * u, LABEL, Paint.Align.RIGHT);
        return body.top + h + 10 * u;
    }

    private void drawCommands(Canvas c, RectF body, float u, JSONObject bm, int st) {
        JSONArray cmds = bm.optJSONArray("cmds");
        JSONArray cc = bm.optJSONArray("cc");
        int cc0 = cc != null ? cc.optInt(0) : 0, cc1 = cc != null ? cc.optInt(1) : 0;
        if (cmds == null || cmds.length() == 0) return;
        float gap = 12 * u;
        // The game's own command window (Reddit: the stick and D-pad move the game's cursor, so the
        // buttons are where it goes): columns of 4 rows, column 0 Attack (or Limit), Magic, Summon,
        // Item; the other columns the materia's commands (Steal, Sense, W-Item ...). Up/Down moves
        // within a column, Left/Right across them; Left past the first column is Change row, Right
        // past the last is Defend: the side buttons. A command a character lacks stays an empty
        // place, and there are as many columns as the party member with the most needs, so
        // nothing moves when the turn passes.
        JSONObject[][] grid = new JSONObject[4][4];
        int cols = 1 + (Math.max(0, bm.optInt("xmax", 0)) + 3) / 4;
        for (int i = 0; i < cmds.length(); i++) {
            JSONObject o = cmds.optJSONObject(i);
            if (o == null) continue;
            int oc = o.optInt("c"), orow = o.optInt("r");
            if (oc < 0 || oc > 3 || orow < 0 || orow > 3) continue;
            grid[oc][orow] = o;
            cols = Math.max(cols, oc + 1);
        }
        cols = Math.min(4, cols);
        if (st == 1) for (int i = 0; i < cmds.length(); i++) {      // what targeting will say it is for
            JSONObject o = cmds.optJSONObject(i);
            if (o != null && o.optInt("c") == cc0 && o.optInt("r") == cc1) { bmPicked = o.optString("n"); bmPickedElem = 0; }
        }
        float smallH = 76 * u;
        float areaT = body.top, areaB = body.bottom - smallH - gap;
        float rowH = Math.max(64 * u, Math.min(170 * u, (areaB - areaT - 3 * gap) / 4));
        float gridH = 4 * rowH + 3 * gap;
        float top = areaT + Math.max(0, (areaB - areaT - gridH) / 2);
        float sideW = Math.min(170 * u, body.width() * (cols > 2 ? 0.13f : 0.17f));
        float gl = body.left + sideW + gap, gr = body.right - sideW - gap;
        float colW = (gr - gl - gap * (cols - 1)) / cols;
        float size = cols > 2 ? 30 * u : 36 * u;
        // Change row (the game's Left past the commands) and Defend (its Right), the grid's height
        RectF ch = new RectF(body.left, top, body.left + sideW, top + gridH);
        RectF df = new RectF(body.right - sideW, top, body.right, top + gridH);
        bmButton(c, ch, SMALL_CMD, false, "\u2039 Change", 28 * u, u, st == 2);
        bmButton(c, df, DEFEND, false, "Defend \u203A", 28 * u, u, st == 3);
        bmHits.add(new Hit(ch, BM_CHANGE, 0, 0));
        bmHits.add(new Hit(df, BM_DEFEND, 0, 0));
        for (int col = 0; col < cols; col++)
            for (int row = 0; row < 4; row++) {
                float x = gl + col * (colW + gap), y = top + row * (rowH + gap);
                RectF b = new RectF(x, y, x + colW, y + rowH);
                JSONObject o = grid[col][row];
                if (o == null) { emptySlot(c, b, u); continue; }   // a place this character doesn't have
                int id = o.optInt("id");
                bmButton(c, b, cmdColor(id), id == 0x14, o.optString("n"), size, u, st == 1 && cc0 == col && cc1 == row);
                bmHits.add(new Hit(b, BM_CMD, col, row));
            }
        // Back (Cancel) and More / Close
        float by = body.bottom - smallH, sw = (body.width() - gap) / 2;
        RectF bk = new RectF(body.left, by, body.left + sw, body.bottom);
        RectF mo = new RectF(bk.right + gap, by, body.right, body.bottom);
        bmButton(c, bk, SMALL_CMD, false, "Back", 28 * u, u, false);
        bmButton(c, mo, SMALL_CMD, false, bmCompact ? "More" : "Close", 28 * u, u, false);
        bmHits.add(new Hit(bk, BM_BACK, 0, 0));
        bmHits.add(new Hit(mo, BM_MORE, 0, 0));
    }

    /** A list's entries per row: two, or one on a narrow screen. The Limits keep the game's own
     *  columns (its Limit window is one column, so Up / Down move through them as there; KnaLL_DuR). */
    private int listPer(JSONObject bm, int st) {
        if (narrow()) return 1;
        JSONObject list = bm != null ? bm.optJSONObject("list") : null;
        if (st == 0x18 && list != null) return Math.max(1, Math.min(2, list.optInt("cols", 1)));
        return 2;
    }

    private void drawBmList(Canvas c, RectF body, float u, JSONObject bm, int st) {
        JSONObject list = bm.optJSONObject("list");
        String title = st == 4 ? "E.Skill" : st == 5 ? "Item" : st == 6 ? "Magic" : st == 7 ? "Summon" : "Limit Break";
        float top = backRow(c, body, u, title);
        if (list == null) return;
        JSONArray items = list.optJSONArray("items");
        int cols = Math.max(1, list.optInt("cols", 1));
        int cursor = (list.optInt("top") + list.optInt("row")) * cols + list.optInt("col");
        // the entries that exist, two per row (the game's own places keep their index)
        List<Integer> shown = new ArrayList<>();
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o != null && !o.optString("n").isEmpty()) shown.add(i);
        }
        if (items != null && cursor >= 0 && cursor < items.length()) {
            JSONObject o = items.optJSONObject(cursor);
            if (o != null && !o.optString("n").isEmpty()) { bmPicked = o.optString("n"); bmPickedElem = o.optInt("e"); }
        }
        boolean limit = st == 0x18;
        int per = listPer(bm, st);
        float gap = 10 * u, rowH = (limit ? 96 : 76) * u, w = (body.width() - gap * (per - 1)) / per;
        bmListBox.set(body.left, top, body.right, body.bottom);
        int n = shown.size(), rows = (n + per - 1) / per;
        float contentH = rows * (rowH + gap);
        bmScrollMax = Math.max(0, contentH - bmListBox.height());
        if (bmScrollFor != st) { bmScrollFor = st; bmScroll = 0; bmLastCursor = -1; }
        // keep the game's cursor in view when it moves
        int at = shown.indexOf(cursor);
        if (at >= 0 && cursor != bmLastCursor && !bmDragging) {
            float cy = (at / per) * (rowH + gap);
            if (cy < bmScroll) bmScroll = cy;
            if (cy + rowH > bmScroll + bmListBox.height()) bmScroll = cy + rowH - bmListBox.height();
        }
        bmLastCursor = cursor;
        bmScroll = Math.max(0, Math.min(bmScrollMax, bmScroll));
        if (n == 0) { label(c, "Nothing here", body.centerX(), top + 60 * u, 30 * u, DIM, Paint.Align.CENTER); return; }
        c.save();
        c.clipRect(bmListBox.left - 60 * u, bmListBox.top - 8 * u, bmListBox.right + 8 * u, bmListBox.bottom);
        for (int k = 0; k < n; k++) {
            int idx = shown.get(k);
            JSONObject o = items.optJSONObject(idx);
            float x = body.left + (k % per) * (w + gap), ty = top + (k / per) * (rowH + gap) - bmScroll;
            if (ty + rowH < top - 10 * u || ty > body.bottom) continue;
            RectF b = new RectF(x, ty, x + w, ty + rowH);
            boolean grey = o.optInt("g") == 1;
            fill.setShader(null);
            fill.setColor(limit ? flashColor(0.5f, 0.6f, 0.75f) : grey ? 0xFF1A2040 : 0xFF1D2C78);
            c.drawRoundRect(b, 12 * u, 12 * u, fill);
            stroke.setColor(0x70FFFFFF);
            stroke.setStrokeWidth(2 * u);
            c.drawRoundRect(b, 12 * u, 12 * u, stroke);
            String cost = o.optString("c");
            String costText = cost.isEmpty() ? "" : st == 5 ? "×" + cost : cost + " MP";
            float costW = costText.isEmpty() ? 0 : measure(costText, 24 * u) + 16 * u;
            float nx = b.left + 22 * u;
            int el = o.optInt("e");
            if (el != 0) {
                List<String> names = elementNames(el);
                if (!names.isEmpty()) {
                    fill.setColor(elementColor(names.get(0)));
                    c.drawCircle(nx + 7 * u, b.centerY(), 7 * u, fill);
                    nx += 24 * u;
                }
            }
            fitLabel(c, o.optString("n"), nx, b.centerY() + 11 * u, (limit ? 36 : 30) * u, b.right - nx - costW - 16 * u,
                     grey ? DIM : WHITE, Paint.Align.LEFT);
            if (!costText.isEmpty()) label(c, costText, b.right - 16 * u, b.centerY() + 9 * u, 24 * u, grey ? DIM : 0xFFFFD24A, Paint.Align.RIGHT);
            if (idx == cursor) bmCursor(c, b, u);
            if (ty >= top - rowH / 2 && ty + rowH <= body.bottom + rowH / 2) bmHits.add(new Hit(b, BM_LIST, idx, st));
        }
        c.restore();
        if (bmScrollMax > 0) {                       // a scroll thumb
            float trackH = bmListBox.height(), th = Math.max(40 * u, trackH * trackH / contentH);
            float tyy = bmListBox.top + (trackH - th) * (bmScroll / bmScrollMax);
            fill.setColor(0x60FFFFFF);
            r.set(body.right + 2 * u, tyy, body.right + 7 * u, tyy + th);
            c.drawRoundRect(r, 3 * u, 3 * u, fill);
        }
    }

    private void drawTargets(Canvas c, RectF body, float u, JSONObject bm) {
        JSONObject t = bm.optJSONObject("tgt");
        int cur = t != null ? t.optInt("cur", -1) : -1, mask = t != null ? t.optInt("mask") : 0;
        float top = backRow(c, body, u, (bmPicked.isEmpty() ? "" : bmPicked + " → ") + "choose a target");
        List<int[]> rows = new ArrayList<>();          // {actor}
        for (int a = 4; a < 10; a++) if ((mask & (1 << a)) != 0 && enemyAt(a) != null) rows.add(new int[] { a });
        for (int a = 0; a < 3; a++) if ((mask & (1 << a)) != 0 && partyAt(a) != null) rows.add(new int[] { a });
        if (rows.isEmpty()) return;
        java.util.Map<Integer, String> labels = BattleHud.enemyLabels(state.optJSONArray("enemies"));
        float gap = 8 * u;
        // an action that can switch to everyone on a side (All materia; the game's L1 / R1)
        int flags = t != null ? t.optInt("flags") : 0, mode = t != null ? t.optInt("mode") : 0;
        if ((flags & 8) != 0) {
            boolean enemies = (mode & 3) != 0 ? (mode & 2) != 0 : cur >= 4;   // the side the hand is on
            RectF b = new RectF(body.left, top, body.right, top + 72 * u);
            bmButton(c, b, enemies ? 0xFF7A2838 : 0xFF1F5A45, false, enemies ? "All enemies" : "All allies", 32 * u, u, (mode & 3) != 0);
            bmHits.add(new Hit(b, BM_ALL, 0, 0));
            top = b.bottom + gap + 6 * u;
        }
        // The side the action is meant for gets the big buttons: the game's targeting flags say
        // whether the hand starts on the enemies (0x02: Attack, attack magic) or on the party
        // (Cure, Potion...); the other side stays smaller but still there to pick.
        boolean forEnemies = (flags & 2) != 0;
        int nBig = 0, nSmall = 0;
        for (int[] row : rows) if ((row[0] >= 4) == forEnemies) nBig++; else nSmall++;
        float avail = body.bottom - top - gap * (rows.size() - 1);
        float smallH = 0, bigH;
        if (nBig == 0 || nSmall == 0) bigH = Math.min(nSmall == 0 ? 130 * u : 84 * u, avail / rows.size());
        else {
            smallH = Math.min(60 * u, avail / rows.size());
            bigH = Math.max(smallH, Math.min(150 * u, (avail - nSmall * smallH) / nBig));
        }
        float y = top;
        for (int[] row : rows) {
            int a = row[0];
            boolean enemy = a >= 4;
            boolean big = enemy == forEnemies || nBig == 0;
            float rowH = big || nSmall == 0 || nBig == 0 ? bigH : smallH;
            float nameSz = Math.max(26 * u, Math.min(42 * u, rowH * 0.36f));
            RectF b = new RectF(body.left, y, body.right, y + rowH);
            fill.setShader(null);
            fill.setColor(enemy ? 0xFF5A1F2A : 0xFF1F5A45);
            c.drawRoundRect(b, 12 * u, 12 * u, fill);
            stroke.setColor(0x70FFFFFF);
            stroke.setStrokeWidth(2 * u);
            c.drawRoundRect(b, 12 * u, 12 * u, stroke);
            float x = b.left + 22 * u;
            JSONObject o = enemy ? enemyAt(a) : partyAt(a);
            if (!enemy) {
                RectF fb = new RectF(x, b.top + 8 * u, x + (rowH - 16 * u) * 0.875f, b.bottom - 8 * u);
                bmFace(c, o, fb, u);
                x = fb.right + 16 * u;
            }
            String nm = enemy ? labels.get(o.optInt("slot")) : o.optString("name");
            if (nm == null || nm.isEmpty()) nm = "Enemy " + o.optInt("slot");
            int hp = o.optInt("hp"), mhp = Math.max(1, o.optInt("mhp"));
            double hf = (double) hp / mhp;
            // the HP: a bar for an enemy (as on the top screen), the number too for the party
            float barW = Math.min(260 * u, b.width() * 0.3f), barR = b.right - 22 * u;
            if (!enemy) {
                String hpText = "HP " + grouped(hp);
                label(c, hpText, barR, b.centerY() + 9 * u, 24 * u, hf <= 0.25 ? LOW : 0xFFDDDDDD, Paint.Align.RIGHT);
                barR -= measure(hpText, 24 * u) + 16 * u;
            }
            bar(c, barR - barW, b.centerY() - 5 * u, barW, 10 * u, hf, hf > 0.5 ? 0xFF7AD07A : hf > 0.25 ? 0xFFE0B040 : 0xFFE05050);
            float rx = barR - barW - 14 * u;
            String eff = enemy ? elementEffect(o, bmPickedElem) : null;
            if (eff != null) {
                int bg = eff.startsWith("Weak") ? 0xFFFFD24A : eff.equals("Absorbs") ? 0xFF5AD17A : 0xFF9AA0A8;
                rx = chip(c, eff, rx, b.centerY(), u, bg, 0xFF1A1A1A);
            }
            fitLabel(c, nm, x, b.centerY() + nameSz * 0.34f, nameSz, rx - x - 10 * u, WHITE, Paint.Align.LEFT);
            if (a == cur) bmCursor(c, b, u);
            bmHits.add(new Hit(b, BM_TARGET, a, 0));
            y += rowH + gap;
        }
    }

    private void drawEnemyDetail(Canvas c, RectF body, float u, JSONObject e) {
        RectF b = new RectF(body.left, body.top, body.left + 190 * u, body.top + 64 * u);
        bmButton(c, b, 0xFF3A3F5C, false, "↩ Back", 28 * u, u, false);
        bmHits.add(new Hit(b, BM_ENEMY_BACK, 0, 0));
        if (e == null) { bmEnemy = -1; return; }
        RectF in = new RectF(body.left, b.bottom + 10 * u, body.right, body.bottom);
        fill.setShader(null);
        fill.setColor(0xFF2A1018);
        c.drawRoundRect(in, 14 * u, 14 * u, fill);
        c.save();
        c.clipRect(in);
        RectF inner = new RectF(in.left + 20 * u, in.top, in.right - 20 * u, in.bottom);
        // the Auto tab's enemy panel, for this one enemy
        JSONArray all = state.optJSONArray("enemies");
        try {
            JSONArray one = new JSONArray();
            one.put(e);
            state.put("enemies", one);
            drawEnemies(c, inner, inner.top + 4 * u, u);
        } catch (JSONException ignored) {
        } finally {
            try { state.put("enemies", all); } catch (JSONException ignored) { }
        }
        c.restore();
    }

    /** A tap on the battle menu (or a drag of its list). */
    private boolean battleMenuTouch(MotionEvent e) {
        if (!bmShown) return false;
        float x = e.getX(), y = e.getY(), u = u();
        switch (e.getActionMasked()) {
        case MotionEvent.ACTION_DOWN:
            if (!bmArea.contains(x, y)) return false;
            bmPressed = null;
            for (Hit h : bmHits) if (h.box.contains(x, y)) bmPressed = h;
            bmDragging = !bmListBox.isEmpty() && bmListBox.contains(x, y);
            bmDragMoved = false;
            bmDragY0 = y;
            bmScroll0 = bmScroll;
            return true;
        case MotionEvent.ACTION_MOVE:
            if (bmDragging) {
                float dy = y - bmDragY0;
                if (Math.abs(dy) > 14 * u) bmDragMoved = true;
                if (bmDragMoved) { bmScroll = bmScroll0 - dy; invalidate(); }
            }
            return bmPressed != null || bmDragging;
        case MotionEvent.ACTION_UP: {
            Hit h = bmPressed;
            boolean moved = bmDragMoved;
            bmPressed = null; bmDragging = false; bmDragMoved = false;
            if (h == null || moved || !h.box.contains(x, y)) { invalidate(); return h != null || moved; }
            Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            if (h.kind == BM_ENEMY) bmEnemy = bmEnemy == h.a ? -1 : h.a;
            else if (h.kind == BM_ENEMY_BACK) bmEnemy = -1;
            else if (h.kind == BM_MORE) { bmMore = !bmMore; bmEnemy = -1; if (bmMore) tab = 0; }
            else if (h.kind == BM_GUIDE) {
                refreshGuide();              // installed or removed meanwhile
                if (guide != null) openGuide();
                else GuideInstaller.start(getContext(), getDisplay() != null ? getDisplay().getDisplayId() : -1);
            }
            else nativeBattleMenu(h.kind, h.a, h.b);
            invalidate();
            return true;
        }
        case MotionEvent.ACTION_CANCEL:
            bmPressed = null; bmDragging = false;
            return false;
        default:
            return false;
        }
    }

    // ---- touch --------------------------------------------------------------------------------

    private boolean legacyBattle() { return battleNow && regions != null && regions.length() > 0; }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY(), u = u();
        if (state.optInt("ready") != 1) {                   // blank: no buttons but the hide arrow
            pressed = null;
            boolean on = onHide != null && hideBox.contains(x, y);
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) hidePressed = on;
            else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                boolean act = hidePressed && on && e.getActionMasked() == MotionEvent.ACTION_UP;
                hidePressed = false;
                if (act) {
                    Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    onHide.run();
                }
            }
            invalidate();
            return true;
        }
        if (optPopupOpen) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                for (int i = 0; i < optStratBoxes.length; i++) {
                    if (optStratBoxes[i].contains(x, y)) {
                        Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                        optStrat = i;
                        invalidate();
                        return true;
                    }
                }
                optPopupOpen = false;
                int base = CMD_OPT_ALL + optStrat * 3;
                if (optChoiceBoxes[0].contains(x, y)) triggerOptimize(base, "Optimizando equipo y materias...");
                else if (optChoiceBoxes[1].contains(x, y)) triggerOptimize(base + 1, "Optimizando equipo...");
                else if (optChoiceBoxes[2].contains(x, y)) triggerOptimize(base + 2, "Optimizando materias...");
                else if (optPresetBoxes[0].contains(x, y)) triggerOptimize(CMD_SAVE_B1, "Guardando Build 1...");
                else if (optPresetBoxes[1].contains(x, y)) triggerOptimize(CMD_LOAD_B1, "Cargando Build 1...");
                else if (optPresetBoxes[2].contains(x, y)) triggerOptimize(CMD_SAVE_B2, "Guardando Build 2...");
                else if (optPresetBoxes[3].contains(x, y)) triggerOptimize(CMD_LOAD_B2, "Cargando Build 2...");
                else if (optUndoBox.contains(x, y) && state.optInt("undo", 0) == 1) triggerOptimize(CMD_UNDO, "Deshaciendo cambio...");
                else Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                invalidate();
            }
            return true;
        }
        if (statusPopup != null) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                statusPopup = null;
                invalidate();
            }
            return true;
        }
        if (enemyPopupKind != null) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                enemyPopupKind = null;
                invalidate();
            }
            return true;
        }
        if (battleMenuTouch(e)) return true;
        switch (e.getActionMasked()) {
        case MotionEvent.ACTION_DOWN:
            pressed = null;
            pressedTab = -1;
            dragging = false;
            tapCandidate = false;
            tapDownX = x; tapDownY = y;
            bookPressed = !legacyBattle() && !bookBox.isEmpty() && bookBox.contains(x, y);
            if (bookPressed) { invalidate(); return true; }
            hidePressed = onHide != null && !legacyBattle() && !hideBox.isEmpty() && hideBox.contains(x, y);
            if (hidePressed) { invalidate(); return true; }
            for (Button b : buttons) if (b.box.contains(x, y)) pressed = b;
            if (pressed == null && legacyBattle()) {
                if (y >= areaTop && y < areaBottom) battleTap(x, y);
            } else if (pressed == null) {
                int tabCount = activeTabs().length + 1;
                for (int i = 0; i < tabCount; i++) if (tabBoxes[i].contains(x, y)) pressedTab = i;
                if (pressedTab < 0 && panelBox.contains(x, y)) {
                    dragging = true;
                    dragMoved = false;
                    dragY0 = y;
                    dragScroll0 = scroll[shownView];
                    mapPanning = shownView == V_MAP && mapZoom > 1.01f && mapViewport.contains(x, y)
                            && !mapZoomInBox.contains(x, y) && !mapZoomOutBox.contains(x, y) && !mapZoomResetBox.contains(x, y);
                    if (mapPanning) {
                        mapPanDragX0 = x; mapPanDragY0 = y;
                        mapPanStartX = mapPanX; mapPanStartY = mapPanY;
                    }
                } else if (pressedTab < 0) {
                    tapCandidate = true;
                }
            }
            invalidate();
            return true;
        case MotionEvent.ACTION_POINTER_DOWN:
            if (shownView == V_MAP && e.getPointerCount() >= 2 && !mapViewport.isEmpty()
                    && (mapViewport.contains(e.getX(0), e.getY(0)) || mapViewport.contains(e.getX(1), e.getY(1)))) {
                float dx = e.getX(1) - e.getX(0), dy = e.getY(1) - e.getY(0);
                mapPinchDist0 = Math.max(20f * u, (float) Math.hypot(dx, dy));
                mapPinchZoom0 = mapZoom;
                mapPinchMidX = (e.getX(0) + e.getX(1)) / 2f;
                mapPinchMidY = (e.getY(0) + e.getY(1)) / 2f;
                mapPanStartX = mapPanX;
                mapPanStartY = mapPanY;
                mapPinching = true;
                mapPanning = false;
                dragging = false;
                dragMoved = true;
                return true;
            }
            return true;
        case MotionEvent.ACTION_POINTER_UP:
            if (mapPinching) {
                mapPinching = false;
                if (e.getPointerCount() == 2 && mapZoom > 1.01f) {
                    int rem = e.getActionIndex() == 0 ? 1 : 0;
                    mapPanning = true;
                    dragging = true;
                    dragMoved = true;
                    mapPanDragX0 = e.getX(rem);
                    mapPanDragY0 = e.getY(rem);
                    mapPanStartX = mapPanX;
                    mapPanStartY = mapPanY;
                }
                invalidate();
                return true;
            }
            return true;
        case MotionEvent.ACTION_MOVE:
            if (mapPinching && e.getPointerCount() >= 2) {
                float dx = e.getX(1) - e.getX(0), dy = e.getY(1) - e.getY(0);
                float dist = Math.max(10f, (float) Math.hypot(dx, dy));
                float newZoom = Math.max(1f, Math.min(4f, mapPinchZoom0 * (dist / mapPinchDist0)));
                float ratio = newZoom / Math.max(0.01f, mapPinchZoom0);
                float midX = (e.getX(0) + e.getX(1)) / 2f;
                float midY = (e.getY(0) + e.getY(1)) / 2f;
                float fx = mapPinchMidX - mapViewport.centerX();
                float fy = mapPinchMidY - mapViewport.centerY();
                mapZoom = newZoom;
                mapPanX = (mapPanStartX - fx) * ratio + (midX - mapViewport.centerX());
                mapPanY = (mapPanStartY - fy) * ratio + (midY - mapViewport.centerY());
                invalidate();
                return true;
            }
            if (mapPanning) {
                float dx = x - mapPanDragX0, dy = y - mapPanDragY0;
                if (Math.hypot(dx, dy) > 10 * u) dragMoved = true;
                if (dragMoved) {
                    mapPanX = mapPanStartX + dx;
                    mapPanY = mapPanStartY + dy;
                    invalidate();
                }
                return true;
            }
            if (dragging) {
                float dy = y - dragY0;
                if (Math.abs(dy) > 22 * u) dragMoved = true;
                if (dragMoved) { scroll[shownView] = dragScroll0 - dy; invalidate(); }
            }
            return true;
        case MotionEvent.ACTION_UP:
            mapPinching = false;
            mapPanning = false;
            if (hidePressed) {
                hidePressed = false;
                invalidate();
                if (hideBox.contains(x, y) && onHide != null) {
                    Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    onHide.run();
                }
                return true;
            }
            if (bookPressed) {
                bookPressed = false;
                if (bookBox.contains(x, y)) {
                    refreshGuide();          // installed or removed meanwhile
                    if (guide != null) openGuide();   // new, or in front again where it was left (#30)
                    else GuideInstaller.start(getContext(), getDisplay() != null ? getDisplay().getDisplayId() : -1);
                }
                invalidate();
                return true;
            }
            if (pressedTab >= 0) {
                int t = pressedTab;
                pressedTab = -1;
                if (tabBoxes[t].contains(x, y)) selectTab(t);
                invalidate();
                return true;
            }
            if (dragging) {
                dragging = false;
                if (!dragMoved && !stripBox.isEmpty() && stripBox.contains(x, y)) {
                    Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    missOpen = !missOpen;
                    scroll[shownView] = 0;
                } else if (!dragMoved && tacticalMode && !goalStripBox.isEmpty() && goalStripBox.contains(x, y)) {
                    Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    tab = 1; guideSub = 0; storyManualIdx = -1; scroll[V_GUIDE] = 0;
                    prefs.edit().putInt("tab", tab).apply();
                } else if (!dragMoved && tacticalMode && !zoneStripBox.isEmpty() && zoneStripBox.contains(x, y)) {
                    Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    tab = 1; guideSub = 1; scroll[V_GUIDE] = 0;
                    prefs.edit().putInt("tab", tab).apply();
                } else if (!dragMoved && tacticalMode && shownView == V_GUIDE && checkGuideSubTap(x, y)) {
                    // handled
                } else if (!dragMoved && tacticalMode && shownView == V_ITEMS && checkItemFilterTap(x, y)) {
                    // handled
                } else if (!dragMoved && shownView == V_MAP && checkMapTap(x, y, u)) {
                    // handled
                } else if (!dragMoved && tacticalMode && shownView == V_MATERIA && checkMatSubTap(x, y)) {
                    // handled
                } else if (!dragMoved && tacticalMode && checkStatusChipTap(x, y)) {
                    // handled
                } else if (!dragMoved && tacticalMode && checkEnemyCardTap(x, y)) {
                    // handled
                } else if (!dragMoved) {
                    for (int i = 0; i < toggleBoxes.size(); i++) {
                        if (toggleBoxes.get(i).contains(x, y)) {
                            Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                            nativeCommand(toggleCmds.get(i));
                        }
                    }
                }
                invalidate();
                return true;
            }
            if (tapCandidate) {
                tapCandidate = false;
                if (tacticalMode && Math.hypot(x - tapDownX, y - tapDownY) < 20 * u) {
                    checkStatusChipTap(x, y);
                }
                invalidate();
                return true;
            }
            Button b = pressed;
            pressed = null;
            if (b != null && b.box.contains(x, y)) fire(b);
            invalidate();
            return true;
        case MotionEvent.ACTION_CANCEL:
            pressed = null;
            pressedTab = -1;
            bookPressed = false;
            hidePressed = false;
            dragging = false;
            mapPinching = false;
            mapPanning = false;
            tapCandidate = false;
            invalidate();
            return true;
        default:
            return true;
        }
    }

    private boolean checkGuideSubTap(float x, float y) {
        for (int i = 0; i < guideSubBoxes.length; i++) {
            if (guideSubBoxes[i].contains(x, y)) {
                Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                guideSub = i;
                scroll[V_GUIDE] = 0;
                return true;
            }
        }
        int curIdx = StoryGuide.indexFor(state.optInt("gm", 0));
        int idx = storyManualIdx >= 0 ? storyManualIdx : curIdx;
        if (!storyPrevBox.isEmpty() && storyPrevBox.contains(x, y) && idx > 0) {
            Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            storyManualIdx = idx - 1;
            scroll[V_GUIDE] = 0;
            return true;
        }
        if (!storyNextBox.isEmpty() && storyNextBox.contains(x, y) && idx < StoryGuide.CHAPTERS.length - 1) {
            Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            storyManualIdx = idx + 1;
            scroll[V_GUIDE] = 0;
            return true;
        }
        if (!storyNowBox.isEmpty() && storyNowBox.contains(x, y)) {
            Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            storyManualIdx = -1;
            scroll[V_GUIDE] = 0;
            return true;
        }
        if (!nt2BtnBox.isEmpty() && nt2BtnBox.contains(x, y)) {
            Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            nt2On = !nt2On;
            prefs.edit().putBoolean("nt2_guide", nt2On).apply();
            return true;
        }
        return false;
    }

    private void setMapZoomCentered(float target) {
        float old = Math.max(1f, mapZoom);
        float nz = Math.max(1f, Math.min(4f, target));
        if (nz <= 1.02f) {
            mapZoom = 1f;
            mapPanX = 0f;
            mapPanY = 0f;
        } else {
            float ratio = nz / old;
            mapZoom = nz;
            mapPanX *= ratio;
            mapPanY *= ratio;
        }
    }

    private boolean checkMapTap(float x, float y, float u) {
        if (!mapZoomInBox.isEmpty() && mapZoomInBox.contains(x, y)) {
            Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            setMapZoomCentered(mapZoom * 1.5f);
            return true;
        }
        if (!mapZoomOutBox.isEmpty() && mapZoomOutBox.contains(x, y)) {
            Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            setMapZoomCentered(mapZoom / 1.5f);
            return true;
        }
        if (!mapZoomResetBox.isEmpty() && mapZoomResetBox.contains(x, y)) {
            Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            setMapZoomCentered(1f);
            return true;
        }
        if (tacticalMode) {
            for (int i = 0; i < mapLayerBoxes.length; i++) {
                if (!mapLayerBoxes[i].isEmpty() && mapLayerBoxes[i].contains(x, y)) {
                    Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    mapLayerMask ^= (1 << i);
                    prefs.edit().putInt("map_layers", mapLayerMask).apply();
                    return true;
                }
            }
        }
        if (!mapViewport.isEmpty() && mapViewport.contains(x, y)) {
            long now = android.os.SystemClock.uptimeMillis();
            if (now - mapLastTapMs < 320 && Math.hypot(x - mapLastTapX, y - mapLastTapY) < 48 * u) {
                Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                mapLastTapMs = 0;
                if (mapZoom > 1.25f) {
                    setMapZoomCentered(1f);
                } else {
                    float nz = 2.5f;
                    float fx = x - mapViewport.centerX(), fy = y - mapViewport.centerY();
                    mapZoom = nz;
                    mapPanX = -fx * (nz - 1f);
                    mapPanY = -fy * (nz - 1f);
                }
                return true;
            }
            mapLastTapMs = now;
            mapLastTapX = x;
            mapLastTapY = y;
            return true;
        }
        return false;
    }

    private boolean checkItemFilterTap(float x, float y) {
        for (int i = 0; i < itemFilterBoxes.length; i++) {
            if (itemFilterBoxes[i].contains(x, y)) {
                Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                itemFilter = i;
                scroll[V_ITEMS] = 0;
                return true;
            }
        }
        return false;
    }

    private void triggerOptimize(int cmd, String msg) {
        Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
        nativeCommand(cmd);
        flash = msg;
        flashUntil = System.currentTimeMillis() + 2000;
    }

    private boolean checkMatSubTap(float x, float y) {
        if (!optBtnBox.isEmpty() && optBtnBox.contains(x, y)) {
            Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            String m = state.optString("mode");
            if ("field".equals(m) || "world".equals(m)) {
                optPopupOpen = true;
            } else {
                flash = "Solo disponible en campo o mapa";
                flashUntil = System.currentTimeMillis() + 2200;
            }
            return true;
        }
        for (int i = 0; i < matSubBoxes.length; i++) {
            if (matSubBoxes[i].contains(x, y)) {
                Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                matSub = i;
                scroll[V_MATERIA] = 0;
                return true;
            }
        }
        return false;
    }

    private boolean checkStatusChipTap(float x, float y) {
        for (StatusChipHit h : statusChipHits) {
            if (h.box.contains(x, y)) {
                StatusGuide.Entry entry = StatusGuide.find(h.key);
                if (entry != null) {
                    Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    statusPopup = entry;
                    return true;
                }
            }
        }
        return false;
    }

    private boolean checkEnemyCardTap(float x, float y) {
        for (EnemyCardHit h : enemyCardHits) {
            if (h.box.contains(x, y)) {
                Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                enemyPopupKind = h.kind;
                return true;
            }
        }
        return false;
    }

    private void selectTab(int t) {
        Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
        int n = activeTabs().length;
        if (t == n) wide = !wide;          // « / »: the party column
        else if (t == 0 && tab == 0 && bmMore && battleNow) bmMore = false;   // Auto again: back to the battle on its own
        else tab = t;
        prefs.edit().putInt("tab", tab).putBoolean("wide", wide).apply();
    }

    /** A tap on the game's battle windows: back to the game's 2D coordinates through the
     *  layout native code drew them with; the game thread steers the cursor there. A tap
     *  outside them (choosing a target on the top screen) confirms. */
    private void battleTap(float x, float y) {
        Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
        for (int i = 0; regions != null && i < regions.length(); i++) {
            JSONArray r = regions.optJSONArray(i);
            if (r == null || r.length() < 8) continue;
            float dx = (float) r.optDouble(4), dy = (float) r.optDouble(5), dw = (float) r.optDouble(6), dh = (float) r.optDouble(7);
            if (x < dx || x >= dx + dw || y < dy || y >= dy + dh) continue;
            float sx0 = (float) r.optDouble(0), sy0 = (float) r.optDouble(1), sx1 = (float) r.optDouble(2), sy1 = (float) r.optDouble(3);
            nativeBattleTap(sx0 + (x - dx) / dw * (sx1 - sx0), sy0 + (y - dy) / dh * (sy1 - sy0));
            return;
        }
        nativeBattleTap(-1, -1);
    }

    private void fire(Button b) {
        Haptics.tap(CompanionView.this, android.view.HapticFeedbackConstants.VIRTUAL_KEY);
        if (battleNow && b.pad == PAD_Y) { nativeBattleBack(); return; }
        if (b.pad != 0) {
            // held long enough for the game to see it (it reads the pad once per frame)
            nativeTap(b.pad);
            handler.postDelayed(() -> nativeTap(0), 150);
            return;
        }
        nativeCommand(b.cmd);
        if (tacticalMode) {
            flash = b.cmd == CMD_SAVE ? "Guardando estado..." : b.cmd == CMD_LOAD ? "Cargando estado..." : null;
        } else {
            flash = b.cmd == CMD_SAVE ? "Saving state..." : b.cmd == CMD_LOAD ? "Loading state..." : null;
        }
        flashUntil = System.currentTimeMillis() + 1500;
    }
}
