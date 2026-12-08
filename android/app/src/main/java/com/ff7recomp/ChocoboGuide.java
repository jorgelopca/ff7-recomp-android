package com.ff7recomp;

/**
 * Datos de cría de Chocobos (establos en vivo + guía paso a paso hasta el Chocobo Dorado)
 * y puntos de interés del Mapa del Mundo.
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

    /** Puntos de interés en el Mapa del Mundo: { nombre, x_norm (0..1), z_norm (0..1), tipo (0 ciudad, 1 cueva/secreto) }. */
    static final class Poi {
        final String label;
        final float nx, nz;
        final boolean secret;
        Poi(String label, float nx, float nz, boolean secret) {
            this.label = label; this.nx = nx; this.nz = nz; this.secret = secret;
        }
    }

    static final Poi[] MAP_POIS = {
        new Poi("Midgar", 0.655f, 0.505f, false),
        new Poi("Granja Chocobo", 0.745f, 0.515f, false),
        new Poi("Fuerte Cóndor", 0.650f, 0.665f, false),
        new Poi("Junon", 0.575f, 0.560f, false),
        new Poi("Costa del Sol", 0.480f, 0.490f, false),
        new Poi("Gold Saucer", 0.365f, 0.565f, false),
        new Poi("Cañón Cosmo", 0.255f, 0.610f, false),
        new Poi("Bosque Antiguo", 0.275f, 0.565f, true),
        new Poi("Nibelheim", 0.295f, 0.440f, false),
        new Poi("Ciudad Cohete", 0.270f, 0.340f, false),
        new Poi("Wutai", 0.115f, 0.255f, false),
        new Poi("Mideel", 0.790f, 0.805f, false),
        new Poi("Templo Ancianos", 0.670f, 0.780f, false),
        new Poi("Cráter Norte", 0.490f, 0.175f, false),
        new Poi("Isla Caballeros", 0.905f, 0.085f, true),
        new Poi("Cueva Mímica", 0.105f, 0.165f, true),
        new Poi("Cueva Magia×4", 0.855f, 0.445f, true),
        new Poi("Cueva PG↔PM", 0.345f, 0.490f, true),
        new Poi("Avión Gelnika", 0.475f, 0.595f, true),
        new Poi("Islas Duende", 0.855f, 0.210f, true),
    };

    private ChocoboGuide() { }
}
