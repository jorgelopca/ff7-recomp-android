package com.ff7recomp;

/**
 * Datos de cría de Chocobos (establos en vivo + guía paso a paso hasta el Chocobo Dorado)
 * y puntos de interés del Mapa del Mundo (con 4 capas activables y autocalibrado exacto
 * contra los triángulos reales de data/wm/wm0.map en WorldMap.java).
 */
final class ChocoboGuide {
    static String typeName(int t) {
        switch (t) {
            case 0: return "Amarillo";
            case 1: return "Verde (Montaña)";
            case 2: return "Azul (Río)";
            case 3: return "Negro (Montaña+Río)";
            case 4: return "Dorado (Todo terreno)";
            default: return "Chocobo";
        }
    }

    static int typeColor(int t) {
        switch (t) {
            case 0: return 0xFFF5D86A;
            case 1: return 0xFF7CE88A;
            case 2: return 0xFF7FC8FF;
            case 3: return 0xFFC8C8E0;
            case 4: return 0xFFFFD040;
            default: return 0xFFFFFFFF;
        }
    }

    static final String[][] STEPS = {
        { "1. Captura 2 Amarillos (Bueno + Genial)",
          "Captura un Chocobo 'Bueno' (zona Gold Saucer, sale junto a Spencers) y otro 'Genial' (zona Mideel, sale junto a Spirals), de distinto sexo." },
        { "2. Carreras y Nuez Algarrobo → Verde + Azul",
          "Aliméntalos con Verduras Sylkis, gana al menos 4 carreras entre ambos en Gold Saucer y críalos usando Nuez Algarrobo (robada a Vlakorados al sur de Ciudad Huesos). Repite hasta tener 1 Verde y 1 Azul de distinto sexo." },
        { "3. Verde + Azul + Nuez Algarrobo → Negro",
          "Sube al Verde y al Azul ganando carreras en Gold Saucer (clase A/S) y críalos con Nuez Algarrobo para obtener un Chocobo Negro." },
        { "4. Captura un Amarillo 'Maravilloso'",
          "Captura un Chocobo 'Maravilloso' en las huellas nevadas de la zona de Icicle (sale junto a Jumping), de sexo opuesto a tu Chocobo Negro." },
        { "5. Negro + Maravilloso + Nuez Zeio → ¡DORADO!",
          "Gana carreras con ambos (clase S) y críalos usando Nuez Zeio (robada a Duende en las Islas Duende del noreste). El Chocobo Dorado cruza océanos y montañas hasta la Isla de los Caballeros." }
    };

    // Capas del mapa del mundo
    static final int LAYER_TOWNS = 0;      // Ciudades y asentamientos
    static final int LAYER_DUNGEONS = 1;   // Mazmorras, entradas de mina, pantano, templos
    static final int LAYER_CHOCOBO = 2;    // Granja, Sabio y zonas de huellas de chocobo
    static final int LAYER_SECRETS = 3;    // Cuevas de Materia, Gelnika, Lucrecia, islas secretas

    static final String[] LAYER_NAMES = { "Ciudades", "Mazmorras", "Chocobos", "Secretos" };
    static final int[] LAYER_COLORS = { 0xFF7FC8FF, 0xFFFFA858, 0xFFFFE060, 0xFFE0A8FF };

    // Modo de autocalibrado exacto sobre data/wm/wm0.map
    static final int SNAP_NONE = 0;        // Coordenada fija (p.ej. submarino)
    static final int SNAP_SCRIPT = 1;      // Entrada real de ciudad/mina/cueva (script >= 3 en wm0.map)
    static final int SNAP_SWAMP = 2;       // Centroide exacto del pantano (type == 7)
    static final int SNAP_DESERT = 3;      // Centroide exacto del desierto de Gold Saucer (type == 24)
    static final int SNAP_CRATER = 4;      // Centroide exacto del Cráter Norte (type == 27)
    static final int SNAP_CHOCOBO = 5;     // Parche exacto de huellas de chocobo (isChocobo == 1)
    static final int SNAP_REG_CACTUS = 6;  // Isla Cactus (locationId == 14)
    static final int SNAP_REG_GOBLIN = 7;  // Islas Duende (locationId == 15)
    static final int SNAP_REG_ROUND = 8;   // Isla Caballeros (locationId == 16)

    /** Punto de interés en el Mapa del Mundo: coordenadas base calibradas con midlmap + snap a wm0.map. */
    static final class Poi {
        final String label;
        final float nx, nz;
        final int layer;
        final int snap;
        Poi(String label, float nx, float nz, int layer, int snap) {
            this.label = label; this.nx = nx; this.nz = nz; this.layer = layer; this.snap = snap;
        }
    }

    static final Poi[] MAP_POIS = {
        // --- Capa 0: Ciudades ---
        new Poi("Midgar", 0.627f, 0.517f, LAYER_TOWNS, SNAP_SCRIPT),
        new Poi("Kalm", 0.689f, 0.485f, LAYER_TOWNS, SNAP_SCRIPT),
        new Poi("Junon", 0.582f, 0.667f, LAYER_TOWNS, SNAP_SCRIPT),
        new Poi("Costa del Sol", 0.462f, 0.541f, LAYER_TOWNS, SNAP_SCRIPT),
        new Poi("Corel Norte", 0.357f, 0.555f, LAYER_TOWNS, SNAP_SCRIPT),
        new Poi("Gold Saucer", 0.398f, 0.691f, LAYER_TOWNS, SNAP_DESERT),
        new Poi("Gongaga", 0.345f, 0.834f, LAYER_TOWNS, SNAP_SCRIPT),
        new Poi("Cañón Cosmo", 0.283f, 0.776f, LAYER_TOWNS, SNAP_SCRIPT),
        new Poi("Nibelheim", 0.293f, 0.573f, LAYER_TOWNS, SNAP_SCRIPT),
        new Poi("Ciudad Cohete", 0.250f, 0.523f, LAYER_TOWNS, SNAP_SCRIPT),
        new Poi("Wutai", 0.076f, 0.438f, LAYER_TOWNS, SNAP_SCRIPT),
        new Poi("Ciudad Huesos", 0.524f, 0.363f, LAYER_TOWNS, SNAP_SCRIPT),
        new Poi("Posada Icicle", 0.420f, 0.271f, LAYER_TOWNS, SNAP_SCRIPT),
        new Poi("Mideel", 0.755f, 0.927f, LAYER_TOWNS, SNAP_SCRIPT),

        // --- Capa 1: Mazmorras, Minas y Pantano ---
        new Poi("Pantano (Serpiente)", 0.778f, 0.640f, LAYER_DUNGEONS, SNAP_SWAMP),
        new Poi("Mina Mitrilo (Este)", 0.752f, 0.685f, LAYER_DUNGEONS, SNAP_SCRIPT),
        new Poi("Mina Mitrilo (Oeste)", 0.700f, 0.678f, LAYER_DUNGEONS, SNAP_SCRIPT),
        new Poi("Fuerte Cóndor", 0.693f, 0.771f, LAYER_DUNGEONS, SNAP_SCRIPT),
        new Poi("Monte Corel", 0.415f, 0.565f, LAYER_DUNGEONS, SNAP_SCRIPT),
        new Poi("Monte Nibel", 0.312f, 0.540f, LAYER_DUNGEONS, SNAP_SCRIPT),
        new Poi("Templo Ancianos", 0.575f, 0.841f, LAYER_DUNGEONS, SNAP_SCRIPT),
        new Poi("Bosque / C. Olvidada", 0.519f, 0.310f, LAYER_DUNGEONS, SNAP_SCRIPT),
        new Poi("Bosque Antiguo", 0.315f, 0.742f, LAYER_DUNGEONS, SNAP_SCRIPT),
        new Poi("Cráter Norte", 0.436f, 0.086f, LAYER_DUNGEONS, SNAP_CRATER),

        // --- Capa 2: Chocobos (Granja, Sabio y zonas de huellas) ---
        new Poi("Granja Chocobo", 0.828f, 0.574f, LAYER_CHOCOBO, SNAP_SCRIPT),
        new Poi("Sabio Chocobo", 0.483f, 0.251f, LAYER_CHOCOBO, SNAP_SCRIPT),
        new Poi("Huellas: Granja", 0.842f, 0.580f, LAYER_CHOCOBO, SNAP_CHOCOBO),
        new Poi("Huellas: Junon", 0.665f, 0.730f, LAYER_CHOCOBO, SNAP_CHOCOBO),
        new Poi("Huellas: Bueno (GS)", 0.415f, 0.640f, LAYER_CHOCOBO, SNAP_CHOCOBO),
        new Poi("Huellas: Cohete", 0.235f, 0.470f, LAYER_CHOCOBO, SNAP_CHOCOBO),
        new Poi("Huellas: Genial (Mideel)", 0.790f, 0.895f, LAYER_CHOCOBO, SNAP_CHOCOBO),
        new Poi("Huellas: Maravilloso", 0.400f, 0.310f, LAYER_CHOCOBO, SNAP_CHOCOBO),

        // --- Capa 3: Secretos y Cuevas de Materia ---
        new Poi("Cueva Hombre Dormido", 0.674f, 0.587f, LAYER_SECRETS, SNAP_SCRIPT),
        new Poi("Casa Armero", 0.450f, 0.662f, LAYER_SECRETS, SNAP_SCRIPT),
        new Poi("Cueva Lucrecia", 0.327f, 0.635f, LAYER_SECRETS, SNAP_SCRIPT),
        new Poi("Avión Gelnika (Sub)", 0.478f, 0.645f, LAYER_SECRETS, SNAP_NONE),
        new Poi("Cueva PG↔PM", 0.370f, 0.455f, LAYER_SECRETS, SNAP_SCRIPT),
        new Poi("Cueva Mímica", 0.156f, 0.550f, LAYER_SECRETS, SNAP_SCRIPT),
        new Poi("Cueva Magia×4", 0.943f, 0.642f, LAYER_SECRETS, SNAP_SCRIPT),
        new Poi("Isla Caballeros", 0.860f, 0.055f, LAYER_SECRETS, SNAP_REG_ROUND),
        new Poi("Islas Duende (Zeio)", 0.855f, 0.365f, LAYER_SECRETS, SNAP_REG_GOBLIN),
        new Poi("Isla Cactus", 0.148f, 0.915f, LAYER_SECRETS, SNAP_REG_CACTUS),
    };

    private ChocoboGuide() { }
}
