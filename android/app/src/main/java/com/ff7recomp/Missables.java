package com.ff7recomp;

/**
 * Alertas de perdibles (en inglés para modo clásico y traducidas al español para Modo Táctico),
 * sincronizadas con el Game Moment de la historia (savemap +0xBA4, companion.cpp "gm").
 */
final class Missables {
    static final class Stretch {
        final int from, to;
        final String heading;
        final String[] things;
        final String headingEs;
        final String[] thingsEs;

        Stretch(int from, int to, String heading, String[] things, String headingEs, String[] thingsEs) {
            this.from = from;
            this.to = to;
            this.heading = heading;
            this.things = things;
            this.headingEs = headingEs;
            this.thingsEs = thingsEs;
        }
    }

    static final Stretch[] ALL = {
        new Stretch(260, 332,
                "Before you leave the Shinra Building:",
                new String[]{
                    "Elemental materia, 62nd floor (after the password puzzle)",
                    "Coupons A, B and C on the 63rd floor: trade them in on the same floor",
                    "Enemy Skill materia, in the lab upstairs"
                },
                "Antes de salir del Edificio Shinra:",
                new String[]{
                    "Materia Elemento en el piso 62 (acertando la contraseña del alcalde a la primera)",
                    "Cupones A, B y C en el piso 63: canjéalos en el ordenador de esa misma planta (Aro estrella, Todos, Cuatro ranuras)",
                    "Materia Habilidad Enemiga en el laboratorio de Hojo (piso 68)"
                }),
        new Stretch(403, 409,
                "Before you leave Junon:",
                new String[]{
                    "The prizes for the parade and for the send-off drill (one try each)"
                },
                "Antes de salir de Junon:",
                new String[]{
                    "Premios del desfile de televisión y del saludo a Rufus (solo un intento cada uno: Granadas, Pociones, Éter o Sable/HP+)"
                }),
        new Stretch(409, 422,
                "Before you leave the ship:",
                new String[]{
                    "Ifrit materia: pick it up on the deck right after the fight there"
                },
                "Antes de bajar del barco de carga:",
                new String[]{
                    "Materia Ifrit: recógela del suelo justo tras derrotar al jefe antes de bajar la escalera"
                }),
        new Stretch(463, 469,
                "Before the race at the Gold Saucer:",
                new String[]{
                    "Ramuh materia, in the jockeys' waiting room at Chocobo Square"
                },
                "Antes de la carrera de chocobos en Gold Saucer:",
                new String[]{
                    "Materia Ramuh en la sala de espera de los jinetes (Chocobo Square), antes de correr"
                }),
        new Stretch(502, 523,
                "Before you leave Cosmo Canyon:",
                new String[]{
                    "Added Effect materia, in the cave below the canyon"
                },
                "Antes de salir de Cañón Cosmo:",
                new String[]{
                    "Materia Efecto Añadido dentro de la Cueva de los Gi (cerca del final, en un pasillo lateral)"
                }),
        new Stretch(604, 630,
                "Before you leave the Temple of the Ancients:",
                new String[]{
                    "Morph materia, Luck Plus and the Princess Guard inside the temple",
                    "Bahamut materia, guarded deep inside"
                },
                "Antes de completar el Templo de los Ancianos:",
                new String[]{
                    "Materias Morfo y Suerte Plus, además de Guardia de Princesa y Armadura de Trabajo dentro del templo",
                    "Materia Bahamut tras derrotar al Dragón Rojo en la sala del mural"
                }),
        new Stretch(677, 770,
                "On your way north:",
                new String[]{
                    "In the crater ahead: MP Turbo and Neo Bahamut materia and the Poison Ring",
                    "The Earth Mallet, dropped by an enemy in the crater"
                },
                "Camino al norte (Acantilado de Gaea y Cráter):",
                new String[]{
                    "En el laberinto del cráter: materias Turbo PM y Neo Bahamut, y el Anillo Veneno",
                    "Cinta (Ribbon) en el Acantilado de Gaea y Mazo de Tierra soltado por Gigas en el cráter",
                    "Aprende Trine (Habilidad Enemiga) de Stilva en el Acantilado de Gaea si aún no la tienes"
                }),
        new Stretch(1102, 1118,
                "Before you leave Mideel:",
                new String[]{
                    "Ultima materia, from the event at North Corel",
                    "The Huge Materia at North Corel and at Fort Condor",
                    "Curse Ring: an errand in Mideel"
                },
                "Antes de avanzar en Mideel (Materias Enormes):",
                new String[]{
                    "Materia Artema en Corel del Norte (deteniendo el tren o comprándola al niño si fallas)",
                    "Materias Enormes de Corel del Norte y Fuerte Cóndor (y materia Fénix en la cima de Fuerte Cóndor)",
                    "Anillo Maldito: evento de la llave vieja en la tienda de Mideel (y aprende Muerte Nv 4/etc.)"
                }),
        new Stretch(1250, 1299,
                "Before you leave Junon:",
                new String[]{
                    "In the underwater reactor: Battle Trumpet, Scimitar and Leviathan Scales",
                    "The Huge Materia aboard the submarine"
                },
                "Antes de terminar el Reactor Submarino de Junon:",
                new String[]{
                    "En el reactor: Trompeta de Batalla, Cimitarra (crecimiento Triple) y Escamas de Leviatán",
                    "Materia Enorme del submarino (hunde el submarino rojo en el minijuego)"
                }),
        new Stretch(1308, 1318,
                "Before you leave the rocket:",
                new String[]{
                    "The Huge Materia aboard the rocket"
                },
                "Antes de abandonar el cohete (Ciudad Cohete):",
                new String[]{
                    "Materia Enorme del cohete (código: Círculo, Cuadrado, X, X en versión PSX / Confirmar, Menú, Cancelar, Cancelar)"
                }),
        new Stretch(1598, 1610,
                "Before you leave Midgar:",
                new String[]{
                    "In the Shinra Building: HP Shout, Grow Lance, a Mind Source and a Speed Source",
                    "Along the way: Aegis Armlet, Starlight Phone and Max Ray",
                    "Missing Score, on the stairs (with Barret in the party)",
                    "The last Turtle's Paradise flyer"
                },
                "Antes de completar el Regreso a Midgar:",
                new String[]{
                    "En el Edificio Shinra: Grito PG (taquilla piso 64), Lanza Creciente, Fuente Espíritu y Fuente Velocidad",
                    "En los túneles/Sector 8: Brazalete Aegis, Teléfono Luz Estelar, Rayo Máx. y Materia Doble Objetos",
                    "Arma definitiva de Barret (Punto Errado) en las escaleras hacia el cañón (¡lleva a Barret en el grupo!)",
                    "Roba Armadura Ziedrich / Anillo Touph a los Turcos si luchas contra ellos"
                }),
        new Stretch(1620, 1997,
                "Before the bottom of the Northern Crater:",
                new String[]{
                    "Anything else in the world you still want to do or find"
                },
                "Antes de bajar al fondo del Cráter del Norte:",
                new String[]{
                    "Recoge todas las materias del cráter (Muro/Escudo, Contraataque, Mega Todos, Corte Añadido, Robo Simultáneo, Turbo PM)",
                    "Aprende Caja de Pandora (Habilidad Enemiga) del Dragón Zombi: ¡solo la usa UNA vez en toda la partida!",
                    "Completa cualquier misión secundaria (Armas Esmeralda/Rubí, Chocobo Dorado, Wutai, Bosque Antiguo) antes del punto de no retorno"
                }),
    };

    static Stretch at(int gameMoment) {
        if (gameMoment < 0) return null;
        for (Stretch s : ALL) if (gameMoment >= s.from && gameMoment < s.to) return s;
        return null;
    }

    private Missables() { }
}
