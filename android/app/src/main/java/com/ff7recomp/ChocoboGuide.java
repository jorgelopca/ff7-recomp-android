package com.ff7recomp;

/**
 * Datos de cría de Chocobos (establos en vivo + guía paso a paso hasta el Chocobo Dorado)
 * y puntos de interés verificados del Mapa del Mundo (con 4 capas activables).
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

    /** Puntos de interés calibrados sobre la malla real 9x7 de wm0.map (nx, nz en 0..1). */
    static final class Poi {
        final String label;
        final float nx, nz;
        final int layer;
        Poi(String label, float nx, float nz, int layer) {
            this.label = label; this.nx = nx; this.nz = nz; this.layer = layer;
        }
    }

    static final Poi[] MAP_POIS = {
        // --- Capa 0: Ciudades ---
        new Poi("Midgar", 0.630f, 0.525f, LAYER_TOWNS),
        new Poi("Kalm", 0.680f, 0.480f, LAYER_TOWNS),
        new Poi("Junon", 0.585f, 0.638f, LAYER_TOWNS),
        new Poi("Costa del Sol", 0.478f, 0.532f, LAYER_TOWNS),
        new Poi("Corel Norte", 0.368f, 0.545f, LAYER_TOWNS),
        new Poi("Gold Saucer", 0.398f, 0.665f, LAYER_TOWNS),
        new Poi("Gongaga", 0.365f, 0.805f, LAYER_TOWNS),
        new Poi("Cañón Cosmo", 0.285f, 0.745f, LAYER_TOWNS),
        new Poi("Nibelheim", 0.305f, 0.595f, LAYER_TOWNS),
        new Poi("Ciudad Cohete", 0.270f, 0.520f, LAYER_TOWNS),
        new Poi("Wutai", 0.115f, 0.390f, LAYER_TOWNS),
        new Poi("Ciudad Huesos", 0.530f, 0.395f, LAYER_TOWNS),
        new Poi("Posada Icicle", 0.425f, 0.335f, LAYER_TOWNS),
        new Poi("Mideel", 0.758f, 0.878f, LAYER_TOWNS),

        // --- Capa 1: Mazmorras, Minas y Pantano ---
        new Poi("Pantano (Serpiente)", 0.768f, 0.635f, LAYER_DUNGEONS),
        new Poi("Mina Mitrilo (Este)", 0.742f, 0.672f, LAYER_DUNGEONS),
        new Poi("Mina Mitrilo (Oeste)", 0.695f, 0.665f, LAYER_DUNGEONS),
        new Poi("Fuerte Cóndor", 0.698f, 0.748f, LAYER_DUNGEONS),
        new Poi("Monte Corel", 0.415f, 0.565f, LAYER_DUNGEONS),
        new Poi("Monte Nibel", 0.315f, 0.555f, LAYER_DUNGEONS),
        new Poi("Templo Ancianos", 0.578f, 0.805f, LAYER_DUNGEONS),
        new Poi("Bosque / C. Olvidada", 0.542f, 0.355f, LAYER_DUNGEONS),
        new Poi("Bosque Antiguo", 0.318f, 0.700f, LAYER_DUNGEONS),
        new Poi("Cráter Norte", 0.445f, 0.155f, LAYER_DUNGEONS),

        // --- Capa 2: Chocobos (Granja, Sabio y zonas de huellas) ---
        new Poi("Granja Chocobo", 0.822f, 0.585f, LAYER_CHOCOBO),
        new Poi("Sabio Chocobo", 0.472f, 0.245f, LAYER_CHOCOBO),
        new Poi("Huellas: Granja", 0.840f, 0.575f, LAYER_CHOCOBO),
        new Poi("Huellas: Junon", 0.665f, 0.715f, LAYER_CHOCOBO),
        new Poi("Huellas: Bueno (GS)", 0.420f, 0.620f, LAYER_CHOCOBO),
        new Poi("Huellas: Cohete", 0.245f, 0.455f, LAYER_CHOCOBO),
        new Poi("Huellas: Genial (Mideel)", 0.790f, 0.855f, LAYER_CHOCOBO),
        new Poi("Huellas: Maravilloso", 0.405f, 0.365f, LAYER_CHOCOBO),

        // --- Capa 3: Secretos y Cuevas de Materia ---
        new Poi("Cueva Hombre Dormido", 0.655f, 0.625f, LAYER_SECRETS),
        new Poi("Casa Armero", 0.468f, 0.708f, LAYER_SECRETS),
        new Poi("Cueva Lucrecia", 0.348f, 0.635f, LAYER_SECRETS),
        new Poi("Avión Gelnika (Sub)", 0.485f, 0.635f, LAYER_SECRETS),
        new Poi("Cueva PG↔PM", 0.378f, 0.465f, LAYER_SECRETS),
        new Poi("Cueva Mímica", 0.178f, 0.562f, LAYER_SECRETS),
        new Poi("Cueva Magia×4", 0.927f, 0.625f, LAYER_SECRETS),
        new Poi("Isla Caballeros", 0.890f, 0.060f, LAYER_SECRETS),
        new Poi("Islas Duende (Zeio)", 0.840f, 0.360f, LAYER_SECRETS),
        new Poi("Isla Cactus", 0.260f, 0.955f, LAYER_SECRETS),
    };

    private ChocoboGuide() { }
}
