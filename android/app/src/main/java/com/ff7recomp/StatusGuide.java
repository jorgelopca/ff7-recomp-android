package com.ff7recomp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Guía de estados alterados y traducciones al español para el Modo Táctico de la pantalla secundaria.
 */
final class StatusGuide {
    static final class Entry {
        final String key;
        final String name;
        final boolean positive;
        final String effect;
        final String cure;

        Entry(String key, String name, boolean positive, String effect, String cure) {
            this.key = key;
            this.name = name;
            this.positive = positive;
            this.effect = effect;
            this.cure = cure;
        }
    }

    private static final Map<String, Entry> BY_KEY = new LinkedHashMap<>();
    static final List<Entry> NEGATIVE = new ArrayList<>();
    static final List<Entry> POSITIVE = new ArrayList<>();

    private static void add(String key, String name, boolean positive, String effect, String cure) {
        Entry e = new Entry(key, name, positive, effect, cure);
        BY_KEY.put(key, e);
        if (positive) POSITIVE.add(e);
        else NEGATIVE.add(e);
    }

    static {
        // ---- Estados negativos ----
        add("Death", "K.O.", false,
                "El personaje queda fuera de combate y no puede actuar.",
                "Cola de fénix, Lázaro / Lázaro+ o Fénix.");
        add("Poison", "Veneno", false,
                "Pierde PG periódicamente durante el combate.",
                "Antídoto, Panacea, Esna o accesorio Anillo estrella / Cinta.");
        add("Sadness", "Tristeza", false,
                "Recibe un 30% menos de daño, pero la barra de Límite sube a la mitad de velocidad.",
                "Hiper (quita Tristeza; un segundo Hiper aplica Furia).");
        add("Fury", "Furia", false,
                "La barra de Límite sube el doble de rápido, pero baja la precisión física/mágica.",
                "Tranquilizante (quita Furia; un segundo aplica Tristeza).");
        add("Sleep", "Sueño", false,
                "No puede actuar ni carga BTC hasta despertar o recibir un ataque físico.",
                "Golpe físico, Panacea, Esna o Cinta.");
        add("Confu", "Confusión", false,
                "Ataca aleatoriamente a aliados o a sí mismo y puede usar objetos/magia.",
                "Golpe físico, Panacea, Esna o Cinta.");
        add("Silence", "Mudo", false,
                "Impide lanzar Magia, Invocaciones y Habilidades enemigas.",
                "Pantalla de eco, Panacea, Esna o Cinta.");
        add("Darkness", "Oscuridad", false,
                "Reduce a la mitad la precisión de los ataques físicos.",
                "Colirio, Panacea, Esna o Cinta.");
        add("Slow", "Freno", false,
                "La barra BTC se llena a la mitad de velocidad.",
                "Prisa, Panacea, Esna o Cinta.");
        add("Stop", "Paro", false,
                "Congela totalmente la barra BTC: no puede actuar ni esquivar.",
                "Esna, Antimagia o esperar a que termine.");
        add("Paralyzed", "Parálisis", false,
                "Inmoviliza temporalmente al objetivo y detiene su BTC.",
                "Esna, Panacea o esperar unos turnos.");
        add("Frog", "Rana", false,
                "Reduce drásticamente el ataque y solo permite atacar o usar Rana.",
                "Beso de doncella, magia Rana, Panacea, Esna o Cinta.");
        add("Mini", "Mini", false,
                "Los ataques físicos solo hacen 1 de daño y se recibe mucho más daño físico.",
                "Cuerno de maíz, magia Mini, Panacea, Esna o Cinta.");
        add("Slow-numb", "Petrif. lenta", false,
                "Cuenta atrás de 30 s tras la cual el objetivo queda petrificado.",
                "Aguja de oro, Panacea, Esna o Cinta.");
        add("Petrify", "Piedra", false,
                "Inmóvil e incapaz de actuar; si todos quedan en Piedra es Fin de partida.",
                "Aguja de oro, Panacea, Esna o Cinta.");
        add("D.Sentence", "Condena", false,
                "Cuenta atrás de 60 s tras la cual el objetivo cae K.O. al instante.",
                "No se cura con Esna; proteger con Fuerza mortal o acabar el combate.");
        add("Berserk", "Locura", false,
                "Ataca automáticamente con golpes físicos más fuertes sin control del jugador.",
                "Panacea, Esna o Cinta.");
        add("Manipulate", "Manipular", false,
                "El enemigo queda bajo control del jugador hasta recibir un golpe físico.",
                "Se rompe al recibir un ataque físico.");
        add("Near-death", "Crítico", false,
                "PG por debajo del 25% del máximo (estado de peligro).",
                "Curar PG con Poción, Cura o habilidades curativas.");

        // ---- Estados positivos ----
        add("Haste", "Prisa", true,
                "Duplica la velocidad de llenado de la barra BTC.",
                "Se aplica con Prisa, Gran Guardia o Zapatillas. Se elimina con Antimagia / Freno.");
        add("Regen", "Regen", true,
                "Recupera PG de forma continua a lo largo del combate.",
                "Se aplica con Regeneración o Viento blanco. Se elimina con Antimagia.");
        add("Barrier", "Barrera", true,
                "Reduce a la mitad el daño de los ataques físicos recibidos.",
                "Se aplica con Barrera, Muro o Gran Guardia. Se elimina con Antimagia.");
        add("MBarrier", "Barrera M.", true,
                "Reduce a la mitad el daño de los ataques mágicos recibidos.",
                "Se aplica con Barrera M., Muro o Gran Guardia. Se elimina con Antimagia.");
        add("Reflect", "Espejo", true,
                "Rebota hasta 4 hechizos lanzados sobre el objetivo hacia el bando contrario.",
                "Se aplica con Espejo o Anillo de espejo. Se elimina con Antimagia.");
        add("Shield", "Escudo", true,
                "Anula ataques físicos y absorbe todos los elementos durante un tiempo.",
                "Se aplica con la magia Escudo.");
        add("Resist", "Resistir", true,
                "Impide que cambien los estados alterados actuales (buenos o malos).",
                "Se aplica con la magia Resistir. Se elimina con Antimagia.");
        add("Peerless", "Invulnerable", true,
                "Inmunidad total a cualquier daño físico o mágico temporalmente.",
                "Límites especiales (p. ej. Gran Evangelio de Aeris).");
    }

    static Entry find(String key) {
        if (key == null) return null;
        return BY_KEY.get(key);
    }

    static String statusNameEs(String key) {
        Entry e = find(key);
        return e != null ? e.name : key;
    }

    static boolean isPositive(String key) {
        Entry e = find(key);
        return e != null && e.positive;
    }

    static String elementEs(String en) {
        if (en == null) return "";
        boolean ko = en.endsWith(" (KO)");
        String base = ko ? en.substring(0, en.length() - 5) : en;
        String es;
        switch (base) {
            case "Fire": es = "Fuego"; break;
            case "Ice": es = "Hielo"; break;
            case "Lightning": es = "Rayo"; break;
            case "Earth": es = "Tierra"; break;
            case "Poison": es = "Veneno"; break;
            case "Gravity": es = "Gravedad"; break;
            case "Water": es = "Agua"; break;
            case "Wind": es = "Viento"; break;
            case "Holy": es = "Sacro"; break;
            case "Restorative": es = "Curativo"; break;
            case "Cut": es = "Corte"; break;
            case "Hit": es = "Golpe"; break;
            case "Punch": es = "Puño"; break;
            case "Shoot": es = "Disparo"; break;
            case "Shout": es = "Grito"; break;
            case "Hidden": es = "Oculto"; break;
            default: es = base; break;
        }
        return ko ? es + " (KO)" : es;
    }
}
