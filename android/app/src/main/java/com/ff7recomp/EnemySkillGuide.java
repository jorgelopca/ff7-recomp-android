package com.ff7recomp;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Guía y detector en vivo de las 24 Habilidades Enemigas (Enemy Skill, id 44) y detector de
 * objetos valiosos para Robar / Morfo en combate.
 */
final class EnemySkillGuide {
    static final class Skill {
        final int bit;
        final String name;
        final String enemies;
        final String where;
        final boolean manip;
        final boolean missable;
        final String[] matchTokens;

        Skill(int bit, String name, String enemies, String where, boolean manip, boolean missable, String... matchTokens) {
            this.bit = bit;
            this.name = name;
            this.enemies = enemies;
            this.where = where;
            this.manip = manip;
            this.missable = missable;
            this.matchTokens = matchTokens;
        }
    }

    static final Skill[] ALL = {
        new Skill(0, "Canción Rana", "Touch Me / Rana Tóxica", "Bosques de Gongaga / Templo Ancianos", false, false, "touch me", "tocame", "toxic frog", "rana tox"),
        new Skill(1, "Suicidio Nv4", "Mu / Trickplay", "Granja Chocobo / Glaciar", false, false, "mu", "trickplay", "broma"),
        new Skill(2, "Martillo Mágico", "Hierba Afilada (Razor Weed)", "Zona de Wutai", true, false, "razor weed", "hierba afil"),
        new Skill(3, "Viento Blanco", "Zemzelett / Wind Wing", "Zona de Junon / Cráter Norte", true, false, "zemzelett", "wind wing", "ala viento"),
        new Skill(4, "Gran Guardia", "Playa-Tapón (Beachplug)", "Playas cerca de Costa del Sol", true, false, "beachplug", "playa", "tapon"),
        new Skill(5, "Susurro de Ángel", "Pollensalta", "Cráter del Norte", true, false, "pollensalta"),
        new Skill(6, "Fuerza Dragón", "Dragón Oscuro (Dark Dragon)", "Cráter del Norte", true, false, "dark dragon", "dragon oscuro"),
        new Skill(7, "Fuerza Mortal", "Adamantaimai", "Playas de Wutai", true, false, "adamantaimai"),
        new Skill(8, "Lanzallamas", "Ark Dragon / Dragón", "Mina de Mitrilo / Monte Nibel", false, false, "ark dragon", "dragon arca", "dragon"),
        new Skill(9, "Láser", "Garra Mortal / Dragón Oscuro", "Prisión de Corel / Cráter Norte", true, false, "death claw", "garra mortal", "dark dragon", "dragon oscuro"),
        new Skill(10, "Magia Matra", "Barredora / Bullmotor", "Alrededores de Midgar / Corel", false, false, "custom sweeper", "barredora", "bullmotor", "death machine"),
        new Skill(11, "Aliento Fétido", "Molbol (Malboro)", "Acantilado de Gaea / Cráter Norte", false, false, "malboro", "molbol"),
        new Skill(12, "Beta", "Serpiente Midgar (Midgar Zolom)", "Pantano junto a Granja Chocobo", false, false, "midgar zolom", "serpiente midgar", "zolom"),
        new Skill(13, "Aqualung", "Arpía / Jenova·VIDA / Serpiente", "Desierto de Corel / Avión Gelnika", false, false, "harpy", "arpia", "jenova", "serpent"),
        new Skill(14, "Trine", "Guarda Materia / Stilva / Godo", "Monte Nibel / Acantilado Gaea / Wutai", false, true, "materia keeper", "guarda materia", "stilva", "godo"),
        new Skill(15, "Aliento Mágico", "Stilva / Parásito", "Acantilado de Gaea / Cráter Norte", false, false, "stilva", "parasite", "parasito"),
        new Skill(16, "????", "Jersey / Behemoth", "Mansión Shinra / Túneles Midgar", false, false, "jersey", "behemoth", "bégimo", "begimo"),
        new Skill(17, "Puño Duende", "Duende (Goblin)", "Islas Duende (noreste del mapa)", false, false, "goblin", "duende"),
        new Skill(18, "Chocobuckle", "Chocobo (Verdura Mimett + Suicidio Nv4)", "Huellas de Chocobo", false, false, "chocobo"),
        new Skill(19, "Muerte Nv5", "Parásito (Parasite)", "Cráter del Norte", false, false, "parasite", "parasito"),
        new Skill(20, "Condena", "Espectro Gi / Paso Furtivo", "Cueva de los Gi / Templo Ancianos", false, false, "gi spector", "espectro gi", "sneaky step", "paso furt", "boundfat"),
        new Skill(21, "Ruleta", "Repartidor Muerte (Death Dealer)", "Cráter del Norte", false, false, "death dealer", "repartidor"),
        new Skill(22, "Sombra de Llamas", "Arma Última / Dragón Zombi", "Arma Última / Cráter Norte", false, false, "ultima weapon", "arma ultima", "dragon zombie", "dragon zombi"),
        new Skill(23, "Caja de Pandora", "Dragón Zombi (¡solo 1 vez por partida!)", "Cráter del Norte", false, true, "dragon zombie", "dragon zombi"),
    };

    private static String norm(String s) {
        if (s == null) return "";
        String d = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return d.toLowerCase(Locale.US).trim();
    }

    /** Devuelve las Habilidades Enemigas que enseña este enemigo y aún NO están en learnedMask. */
    static List<Skill> unlearnedFromEnemy(String enemyName, int learnedMask) {
        List<Skill> out = new ArrayList<>();
        String n = norm(enemyName);
        if (n.isEmpty()) return out;
        for (Skill sk : ALL) {
            if (((learnedMask >> sk.bit) & 1) != 0) continue;
            for (String tok : sk.matchTokens) {
                if (tok.length() <= 2 ? n.equals(tok) : n.contains(tok)) {
                    out.add(sk);
                    break;
                }
            }
        }
        return out;
    }

    /** Detecta si un objeto de Robar o Morfo es especialmente raro o valioso. */
    static boolean isRareLoot(String itemName) {
        if (itemName == null || itemName.isEmpty()) return false;
        String n = norm(itemName);
        String[] keys = {
            "cinta", "ribbon", "ziedrich", "touph", "fuente", "source", "megalixir", "elixir",
            "brazalete", "armlet", "anillo", "ring", "aro", "bangle", "escudo", "shield",
            "guardia", "espada", "sword", "sable", "baston", "staff", "lanza", "lance",
            "guante", "glove", "arma", "gun", "fusil", "amuleto", "pendiente", "imperio",
            "mazo", "mallet", "vagabundo", "estelar", "estrella", "star", "vagyrisk", "vagy"
        };
        for (String k : keys) if (n.contains(k)) return true;
        return false;
    }

    private EnemySkillGuide() { }
}
