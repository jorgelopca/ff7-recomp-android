package com.ff7recomp;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Análisis y guía en español de combinaciones de Materias enlazadas:
 *  1) Combos activos actualmente en ranuras enlazadas de Arma y Armadura de cada aliado.
 *  2) Combinaciones sugeridas según las materias que el jugador ya posee (omat).
 *  3) Guía de referencia rápida de combos clásicos de FF7.
 */
final class MateriaCombos {

    // Support (Blue) materia IDs in FF7 KERNEL.BIN
    private static final int M_ALL = 23;
    private static final int M_COUNTER = 24;
    private static final int M_MAGIC_COUNTER = 25;
    private static final int M_MP_TURBO = 26;
    private static final int M_MP_ABSORB = 27;
    private static final int M_HP_ABSORB = 28;
    private static final int M_ELEMENTAL = 29;
    private static final int M_ADDED_EFFECT = 30;
    private static final int M_SNEAK_ATTACK = 31;
    private static final int M_FINAL_ATTACK = 32;
    private static final int M_ADDED_CUT = 33;
    private static final int M_STEAL_AS_WELL = 34;
    private static final int M_QUADRA_MAGIC = 35;

    static final class ComboItem {
        final String title;
        final String badge;
        final String detail;
        final int badgeColor;

        ComboItem(String title, String badge, String detail, int badgeColor) {
            this.title = title;
            this.badge = badge;
            this.detail = detail;
            this.badgeColor = badgeColor;
        }
    }

    private static boolean isSupport(int id) { return id >= 23 && id <= 35; }
    private static boolean isCommand(int id) { return (id >= 36 && id <= 48) || id == 14 || id == 15; }
    private static boolean isMagic(int id) { return id >= 49 && id <= 73; }
    private static boolean isSummon(int id) { return id >= 74 && id <= 90; }

    /** Elemento asociado a una materia para el enlace con Elemento (29). */
    private static String materiaElement(int id) {
        switch (id) {
            case 49: return "Fuego";
            case 50: return "Hielo";
            case 51: return "Tierra";
            case 52: return "Rayo";
            case 60: return "Veneno";
            case 61: return "Gravedad";
            case 69: return "Fuego/Hielo/Rayo/Viento";
            case 74: return "Viento";
            case 75: return "Hielo";
            case 76: return "Fuego";
            case 77: return "Rayo";
            case 78: return "Tierra";
            case 80: return "Agua";
            case 82: return "Fuego/Hielo/Rayo";
            case 83: return "Sacro";
            case 84: return "Fuego";
            case 87: return "Fuego/Hielo/Rayo/Tierra/Viento";
            default: return null;
        }
    }

    /** Estados asociados a una materia para el enlace con Efecto añadido (30). */
    private static String materiaStatus(int id) {
        switch (id) {
            case 56: return "Sueño y Mudo";
            case 57: return "Confusión y Locura";
            case 58: return "Mini y Rana";
            case 60: return "Veneno";
            case 65: return "Freno y Paro";
            case 68: return "Muerte súbita";
            case 69: return "Piedra, Confusión y Paro";
            case 74: return "Paro";
            case 79: return "Muerte súbita";
            case 86: return "Sueño, Veneno, Confu, Mudo, Rana y Mini";
            default: return null;
        }
    }

    private static boolean worksWithAll(int id) {
        switch (id) {
            case 49: case 50: case 51: case 52: case 53: case 54: case 56:
            case 57: case 58: case 60: case 61: case 62: case 65: case 68:
            case 73:
                return true;
            default:
                return false;
        }
    }

    /** Describe el efecto de enlazar una materia de apoyo con otra materia. Null si no tienen sinergia. */
    private static String describeLink(int supId, int supLv, int otherId, String otherName, boolean armor) {
        if (isSupport(otherId)) return null;
        switch (supId) {
            case M_ELEMENTAL: {
                String el = materiaElement(otherId);
                if (el == null) return null;
                if (armor) {
                    String tier = supLv >= 3 ? "Absorbe" : supLv == 2 ? "Anula" : "Reduce a la mitad";
                    return "Armadura (Nv " + supLv + "): " + tier + " daño de " + el + ".";
                }
                return "Arma: añade elemento " + el + " al ataque físico.";
            }
            case M_ADDED_EFFECT: {
                String st = materiaStatus(otherId);
                if (st == null) return null;
                return armor
                        ? "Armadura: otorga inmunidad contra " + st + "."
                        : "Arma: probabilidad de infligir " + st + " al atacar.";
            }
            case M_ALL:
                if (!worksWithAll(otherId)) return null;
                return "Permite lanzar " + otherName + " sobre todos los aliados o enemigos (" + supLv + " usos por combate).";
            case M_HP_ABSORB:
                if (!isMagic(otherId) && !isSummon(otherId) && !isCommand(otherId)) return null;
                return "Recupera PG (10% del daño) cada vez que usas " + otherName + ".";
            case M_MP_ABSORB:
                if (!isMagic(otherId) && !isSummon(otherId) && !isCommand(otherId)) return null;
                return "Recupera PM (1% del daño) cada vez que usas " + otherName + ".";
            case M_MP_TURBO:
                if (!isMagic(otherId) && !isSummon(otherId)) return null;
                int pct = supLv * 10;
                return "Aumenta potencia y coste de PM de " + otherName + " en +" + pct + "%.";
            case M_ADDED_CUT:
                if (!isMagic(otherId) && !isSummon(otherId) && !isCommand(otherId)) return null;
                return "Tras usar " + otherName + ", ejecuta automáticamente un ataque físico extra.";
            case M_STEAL_AS_WELL:
                if (!isMagic(otherId) && !isSummon(otherId) && !isCommand(otherId)) return null;
                return "Intenta robar al objetivo automáticamente al usar " + otherName + ".";
            case M_COUNTER:
                if (!isCommand(otherId)) return null;
                return "Contraataca automáticamente con " + otherName + " al recibir daño.";
            case M_MAGIC_COUNTER:
                if (!isMagic(otherId) && !isSummon(otherId)) return null;
                return "Contraataca automáticamente lanzando " + otherName + " al recibir daño.";
            case M_SNEAK_ATTACK:
                if (!isMagic(otherId) && !isSummon(otherId) && !isCommand(otherId)) return null;
                return "Probabilidad de abrir el combate lanzando " + otherName + " al instante.";
            case M_FINAL_ATTACK:
                if (!isMagic(otherId) && !isSummon(otherId) && !isCommand(otherId)) return null;
                if (otherId == 84) return "¡Combo inmortal! Si caes K.O., invoca Fénix y revive a todo el grupo.";
                return "Si el personaje cae K.O., lanza " + otherName + " automáticamente.";
            case M_QUADRA_MAGIC:
                if ((!isMagic(otherId) && !isSummon(otherId)) || otherId == 89) return null;
                return "Lanza " + otherName + " 4 veces seguidas por el coste de PM de una sola.";
            default:
                return null;
        }
    }

    /** Combos activos actualmente en el grupo (leyendo ranuras enlazadas wlink/alink). */
    static List<ComboItem> activeCombos(JSONArray party) {
        List<ComboItem> out = new ArrayList<>();
        if (party == null) return out;
        for (int i = 0; i < party.length(); i++) {
            JSONObject m = party.optJSONObject(i);
            if (m == null) continue;
            String who = m.optString("name");
            int wlink = m.optInt("wlink", 0);
            int alink = m.optInt("alink", 0);
            JSONArray mats = m.optJSONArray("mat");
            if (mats == null || mats.length() == 0) continue;

            JSONObject[] slots = new JSONObject[16];
            for (int k = 0; k < mats.length(); k++) {
                JSONObject t = mats.optJSONObject(k);
                if (t == null) continue;
                int s = t.optInt("s", -1);
                if (s >= 0 && s < 16) slots[s] = t;
            }
            for (int p = 0; p < 8; p++) {
                boolean arm = p >= 4;
                int bit = arm ? (p - 4) : p;
                int mask = arm ? alink : wlink;
                if (((mask >> bit) & 1) == 0) continue;
                JSONObject a = slots[p * 2], b = slots[p * 2 + 1];
                if (a == null || b == null) continue;
                int idA = a.optInt("id", -1), idB = b.optInt("id", -1);
                String desc = null;
                if (isSupport(idA)) desc = describeLink(idA, a.optInt("lv", 1), idB, b.optString("n"), arm);
                else if (isSupport(idB)) desc = describeLink(idB, b.optInt("lv", 1), idA, a.optString("n"), arm);
                if (desc != null) {
                    String title = a.optString("n") + " + " + b.optString("n");
                    String badge = who + (arm ? " · Armadura" : " · Arma");
                    out.add(new ComboItem(title, badge, desc, arm ? 0xFF7FC8FF : 0xFFFFB070));
                }
            }
        }
        return out;
    }

    private static final class Owned {
        final int id; final String name; final int lv;
        Owned(int id, String name, int lv) { this.id = id; this.name = name; this.lv = lv; }
    }

    /** Sugerencias de combinaciones que el jugador puede montar ya mismo con sus materias (omat). */
    static List<ComboItem> possibleCombos(JSONArray omat) {
        List<ComboItem> out = new ArrayList<>();
        if (omat == null || omat.length() == 0) return out;
        Map<Integer, Owned> owned = new HashMap<>();
        for (int i = 0; i < omat.length(); i++) {
            JSONArray e = omat.optJSONArray(i);
            if (e == null || e.length() < 3) continue;
            int id = e.optInt(0, -1);
            String name = e.optString(1);
            int lv = e.optInt(2, 1);
            if (id >= 0 && !name.isEmpty()) owned.put(id, new Owned(id, name, lv));
        }

        // Prioritized high-value synergy checks based on owned support + partner materia
        // 1. Final Attack + Phoenix / Revive
        suggest(out, owned, M_FINAL_ATTACK, new int[]{84, 55, 70, 53}, false, "Supervivencia", 0xFF60E090);
        // 2. Added Effect + Hades / Time / Seal / Transform / Poison / Destruct / Choco-Mog / Contain
        suggest(out, owned, M_ADDED_EFFECT, new int[]{86, 65, 56, 58, 60, 68, 74, 69, 57}, true, "Inmunidad / Estado", 0xFFE0B0FF);
        // 3. Elemental + highest-value elemental materia
        suggest(out, owned, M_ELEMENTAL, new int[]{87, 82, 69, 84, 83, 80, 76, 75, 77, 78, 49, 50, 52, 51, 60, 74}, true, "Defensa / Ataque elem.", 0xFF7FC8FF);
        // 4. All + Restore / Barrier / Time / Heal / Fire / Ice / Lightning / Earth / Poison
        suggest(out, owned, M_ALL, new int[]{53, 62, 65, 54, 49, 50, 52, 51, 60}, false, "Área", 0xFF9AE88A);
        // 5. Quadra Magic + Bahamut ZERO / Ultima / Comet / Contain / Gravity / Fire / Ice / Lightning
        suggest(out, owned, M_QUADRA_MAGIC, new int[]{88, 72, 64, 69, 85, 81, 61, 49, 50, 52}, false, "Daño ×4", 0xFFFF9A8A);
        // 6. HP Absorb + Knights of Round / Master Command / Master Summon / Ultima / Comet / Deathblow / Fire
        suggest(out, owned, M_HP_ABSORB, new int[]{89, 48, 90, 72, 64, 41, 88, 81, 49, 52}, false, "Robo de vida", 0xFF60E090);
        // 7. MP Absorb + Knights of Round / Ultima / Comet / Master Magic / Fire / Ice / Lightning
        suggest(out, owned, M_MP_ABSORB, new int[]{89, 72, 64, 73, 88, 49, 50, 52}, false, "Recarga PM", 0xFF7CE0C0);
        // 8. Added Cut + Deathblow / Morph / Steal / Slash-All / Double Cut / Comet
        suggest(out, owned, M_ADDED_CUT, new int[]{41, 40, 36, 15, 14, 64, 49}, false, "Golpe extra", 0xFFFFB070);
        // 9. Steal as Well + Slash-All / Double Cut / Deathblow / Comet / Fire
        suggest(out, owned, M_STEAL_AS_WELL, new int[]{14, 15, 41, 64, 49, 50, 52}, false, "Robar + Atacar", 0xFFF5C84A);
        // 10. MP Turbo + Knights of Round / Bahamut ZERO / Ultima / Comet / Contain / Summons
        suggest(out, owned, M_MP_TURBO, new int[]{89, 88, 72, 64, 69, 85, 81, 76, 75, 77}, false, "Potencia+", 0xFFFF9A8A);
        // 11. Magic Counter + Ultima / Knights of Round / Comet / Restore / Full Cure / Revive
        suggest(out, owned, M_MAGIC_COUNTER, new int[]{89, 72, 64, 70, 53, 55, 49}, false, "Contraataque", 0xFFFFD040);
        // 12. Counter + Mime / Deathblow / Steal / Morph
        suggest(out, owned, M_COUNTER, new int[]{43, 41, 36, 40}, false, "Contraataque", 0xFFFFD040);
        // 13. Sneak Attack + Hades / Knights of Round / Barrier / Time / Steal / Morph
        suggest(out, owned, M_SNEAK_ATTACK, new int[]{86, 89, 62, 65, 36, 40, 56}, false, "Inicio rápido", 0xFFA8C4FF);

        return out;
    }

    private static void suggest(List<ComboItem> out, Map<Integer, Owned> owned, int supId, int[] partners,
                                boolean preferArmor, String badge, int color) {
        Owned sup = owned.get(supId);
        if (sup == null) return;
        int added = 0;
        for (int pid : partners) {
            Owned p = owned.get(pid);
            if (p == null) continue;
            String d = describeLink(sup.id, sup.lv, p.id, p.name, preferArmor);
            if (d == null) continue;
            if (preferArmor && (supId == M_ELEMENTAL || supId == M_ADDED_EFFECT)) {
                String wDesc = describeLink(sup.id, sup.lv, p.id, p.name, false);
                if (wDesc != null) d = d + " / " + wDesc;
            }
            out.add(new ComboItem(sup.name + " + " + p.name, badge, d, color));
            if (++added >= 2) break;   // hasta 2 mejores parejas por cada materia de apoyo
        }
    }

    /** Guía de referencia rápida de las combinaciones clásicas más útiles de FF7. */
    static final ComboItem[] CLASSIC_GUIDE = {
        new ComboItem("Todos + Cura / Barrera / Tiempo", "Esencial",
                "Cura, protege o acelera a todo el grupo de golpe. Con magia elemental ataca a todos los enemigos.", 0xFF9AE88A),
        new ComboItem("Elemento + Fuego / Hielo / Rayo / Invoc.", "Defensa / Ataque",
                "En Armadura: Nv1 reduce 50%, Nv2 anula, Nv3+ absorbe ese elemento. En Arma: añade el elemento al ataque físico.", 0xFF7FC8FF),
        new ComboItem("Efecto añadido + Hades / Tiempo / Sellar", "Estados",
                "En Armadura: inmunidad a los estados de esa materia (Hades protege contra 6 estados). En Arma: los inflige al golpear.", 0xFFE0B0FF),
        new ComboItem("Ataque final + Fénix", "Inmortal",
                "Si el personaje cae K.O., invoca Fénix automáticamente y revive a todo el grupo al instante.", 0xFF60E090),
        new ComboItem("Corte añadido + Golpe mortal / Morfo", "Físico",
                "Ejecuta un ataque físico extra justo después de usar el comando enlazado (ideal con Golpe mortal o Morfo).", 0xFFFFB070),
        new ComboItem("Absorción PG / PM + Cometa / Artema / Caballeros", "Sostenibilidad",
                "Recupera PG o PM proporcionalmente al daño causado por la magia o invocación enlazada.", 0xFF7CE0C0),
        new ComboItem("Magia cuádruple + Cometa / Contener / Bahamut", "Daño ×4",
                "Lanza la magia o invocación 4 veces seguidas pagando el coste de PM una sola vez (no funciona con Caballeros).", 0xFFFF9A8A),
        new ComboItem("Contraataque + Gesto (Mime) / Contra. mágico", "Contraataque",
                "Responde automáticamente al recibir un golpe repitiendo la última acción o lanzando la magia enlazada.", 0xFFFFD040),
        new ComboItem("Robo simultáneo + Corte doble / Tajo múltiple", "Botín",
                "Roba automáticamente al atacar a uno o varios enemigos sin perder el turno de daño.", 0xFFF5C84A),
    };
}
