package com.ff7recomp;

/**
 * Progreso exacto de Límites (bajas y usos restantes) y ubicación del Manual Nv 4 por personaje.
 */
final class LimitGuide {
    static final class CharLimits {
        final String[] names;     // [1-1, 1-2, 2-1, 2-2, 3-1, 3-2, 4]
        final int killsLv2, killsLv3;
        final int use1, use2, use3;
        final String lv4Hint;

        CharLimits(String[] names, int killsLv2, int killsLv3, int use1, int use2, int use3, String lv4Hint) {
            this.names = names;
            this.killsLv2 = killsLv2;
            this.killsLv3 = killsLv3;
            this.use1 = use1;
            this.use2 = use2;
            this.use3 = use3;
            this.lv4Hint = lv4Hint;
        }
    }

    // Indexed by savemap character ID 0..8: Cloud, Barret, Tifa, Aeris, Red XIII, Yuffie, Cait Sith, Vincent, Cid
    static final CharLimits[] CHARS = {
        new CharLimits(new String[]{"Corte Cruzado", "Cuchillada", "Haz Espada", "Climhazzard", "Lluvia Meteoros", "Toque Final", "Omnilátigo"},
                120, 320, 8, 7, 6, "Manual Nv 4: premio en Battle Square de Gold Saucer (32.000 PB en CD2/3)."),
        new CharLimits(new String[]{"Tiro Pesado", "Lanza-Mente", "Bomba Granada", "Cabeza Martillo", "Rayo Satélite", "Ungarmax", "Catástrofe"},
                80, 160, 9, 8, 6, "Manual Nv 4: habla con la mujer en Corel del Norte tras detener el tren."),
        new CharLimits(new String[]{"Ráfaga Golpes", "Salto Mortal", "Patada Agua", "Meteo-Golpe", "Golpe Delfín", "Ataque Meteoro", "Cielo Final"},
                96, 192, 9, 7, 6, "Manual Nv 4: toca la melodía de FF7 en el piano de Tifa en Nibelheim (con Tifa líder en CD2/3)."),
        new CharLimits(new String[]{"Viento Curador", "Sello Maligno", "Aliento Tierra", "Marca Furia", "Protector Planeta", "Pulso de Vida", "Gran Evangelio"},
                80, 160, 8, 6, 5, "Manual Nv 4: lleva Mitrilo (del hombre dormido) al armero al sur de Gold Saucer."),
        new CharLimits(new String[]{"Colmillo Trineo", "Aullido Lunar", "Colmillo Sangre", "Polvo Estelar", "Aullido Rabioso", "Furia Terrestre", "Memoria Cósmica"},
                72, 144, 8, 7, 6, "Manual Nv 4: derrota al jefe de la caja fuerte en la Mansión Shinra (Nibelheim)."),
        new CharLimits(new String[]{"Avaricia", "Aguas Claras", "Paisajismo", "Bautismo Sangre", "Guantelete", "Condena Vida", "Toda Creación"},
                64, 128, 8, 7, 6, "Manual Nv 4: derrota a Godo en la cima de la Pagoda de Wutai."),
        new CharLimits(new String[]{"Dado", "", "Tragaperras", "", "", "", ""},
                40, 0, 0, 0, 0, "Cait Sith solo tiene 2 Límites (Dado y Tragaperras)."),
        new CharLimits(new String[]{"Bestia Galiana", "", "Gigante Muerte", "", "Máscara Infernal", "", "Caos"},
                40, 96, 0, 0, 0, "Manual Nv 4: visita la cueva tras la cascada (oeste de Nibelheim) con Submarino o Chocobo Verde/Negro/Dorado."),
        new CharLimits(new String[]{"Salto Impulso", "Dinamita", "Hiper Salto", "Dragón", "Inmersión Dragón", "Gran Alboroto", "Viento Fuerte"},
                60, 136, 7, 6, 5, "Manual Nv 4: cofre dentro del Avión Gelnika hundido (con Submarino).")
    };

    // Bit positions in savemap_char.learned_limit_break
    static final int[] BIT = { 0, 1, 3, 4, 6, 7, 9 };

    static boolean has(int learnedMask, int idx) {
        return idx >= 0 && idx < BIT.length && ((learnedMask >> BIT[idx]) & 1) != 0;
    }

    /** Devuelve una línea clara con el siguiente Límite a desbloquear y cuánto falta exactamente. */
    static String nextGoal(int cid, int kills, int u1, int u2, int u3, int learnedMask) {
        if (cid < 0 || cid >= CHARS.length) return "";
        CharLimits c = CHARS[cid];
        StringBuilder sb = new StringBuilder();
        if (c.use1 > 0 && !has(learnedMask, 1)) {
            int left = Math.max(0, c.use1 - u1);
            sb.append("Nv 1-2 (").append(c.names[1]).append("): usa ").append(c.names[0]).append(" ").append(left).append(" veces más. ");
        }
        if (c.killsLv2 > 0 && !has(learnedMask, 2)) {
            int left = Math.max(0, c.killsLv2 - kills);
            sb.append("Nv 2-1 (").append(c.names[2]).append("): ").append(left).append(" bajas más. ");
        } else if (c.use2 > 0 && !has(learnedMask, 3)) {
            int left = Math.max(0, c.use2 - u2);
            sb.append("Nv 2-2 (").append(c.names[3]).append("): usa ").append(c.names[2]).append(" ").append(left).append(" veces más. ");
        }
        if (c.killsLv3 > 0 && !has(learnedMask, 4)) {
            int left = Math.max(0, c.killsLv3 - kills);
            sb.append("Nv 3-1 (").append(c.names[4]).append("): ").append(left).append(" bajas más. ");
        } else if (c.use3 > 0 && !has(learnedMask, 5)) {
            int left = Math.max(0, c.use3 - u3);
            sb.append("Nv 3-2 (").append(c.names[5]).append("): usa ").append(c.names[4]).append(" ").append(left).append(" veces más. ");
        }
        if (sb.length() == 0) {
            if (c.names[6].isEmpty()) return "Todos los Límites aprendidos.";
            if (has(learnedMask, 6)) return "¡Todos los Límites aprendidos (incluido Nv 4)!";
            return "Todos los Nv 1-3 aprendidos — ya puedes usar el Manual Nv 4 (" + c.names[6] + ").";
        }
        return sb.toString().trim();
    }

    private LimitGuide() { }
}
