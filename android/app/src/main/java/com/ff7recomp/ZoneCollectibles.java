package com.ff7recomp;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Detector en vivo de la zona actual (por field_id de FF7 + respaldo por nombre de ubicación)
 * con lista de coleccionables, carteles de la Tortuga, Soldados 1/35, armas definitivas,
 * materias únicas y manuales de Límite Nv 4, comprobando en tiempo real si ya los tienes.
 */
final class ZoneCollectibles {
    static final int K_TURTLE = 1;    // bit 0..5 en state.turtles (0x0D66)
    static final int K_MAT = 2;       // materia ID en state.omat
    static final int K_ITEM = 3;      // item/weapon/armor/acc ID en state.oitems
    static final int K_LIM4 = 4;      // manual item ID (id) o lim4 bit (extra = charId 0..8)
    static final int K_SOLDIER = 5;   // Soldado 1/35 (muestra contador total)
    static final int K_TIP = 6;       // Aviso/tesoro notable sin ID único

    static final class Collectible {
        final String name;
        final String where;
        final int kind;
        final int id;
        final int extra;
        final boolean missable;

        Collectible(String name, String where, int kind, int id, int extra, boolean missable) {
            this.name = name; this.where = where; this.kind = kind;
            this.id = id; this.extra = extra; this.missable = missable;
        }
        Collectible(String name, String where, int kind, int id, boolean missable) {
            this(name, where, kind, id, -1, missable);
        }
    }

    static final class Zone {
        final String name;
        final int[] ranges;          // pares [from, to] inclusivos de field_id
        final String[] locHints;     // respaldo por texto de loc
        final Collectible[] items;

        Zone(String name, int[] ranges, String[] locHints, Collectible[] items) {
            this.name = name; this.ranges = ranges; this.locHints = locHints; this.items = items;
        }

        boolean matches(int fid, String locLow) {
            if (fid > 0 && ranges != null) {
                for (int i = 0; i + 1 < ranges.length; i += 2) {
                    if (fid >= ranges[i] && fid <= ranges[i + 1]) return true;
                }
            }
            if (fid == 0 && locHints != null && locLow != null && !locLow.isEmpty()) {
                for (String h : locHints) if (locLow.contains(h)) return true;
            }
            return false;
        }
    }

    static final Collectible[] TURTLE_FLYERS = {
        new Collectible("Cartel Tortuga #1", "Suburbios Sector 5 — Casa del niño (2º piso, pared)", K_TURTLE, 0, false),
        new Collectible("Cartel Tortuga #2", "Edificio Shinra — Planta baja (tablón de anuncios)", K_TURTLE, 1, true),
        new Collectible("Cartel Tortuga #3", "Gold Saucer — Hotel Encantado / Ghost Square (entrada)", K_TURTLE, 2, false),
        new Collectible("Cartel Tortuga #4", "Cañón Cosmo — Posada (2º piso)", K_TURTLE, 3, false),
        new Collectible("Cartel Tortuga #5", "Cañón Cosmo — Junto a la tienda de armas", K_TURTLE, 4, false),
        new Collectible("Cartel Tortuga #6", "Wutai — Casa de Yuffie (junto a la sala de trampas)", K_TURTLE, 5, false),
    };

    static final Zone[] ZONES = {
        new Zone("Midgar: Reactor Nº 1 y Sector 8",
                new int[]{ 116, 125, 133, 137 },
                new String[]{ "reactor 1", "reactor nº 1", "sector 8" },
                new Collectible[]{
                    new Collectible("Materia Restaurar", "Suelo del núcleo del Reactor Nº 1 antes del jefe", K_MAT, 53, false),
                    new Collectible("Poción y Cola de Fénix", "Cofre en el puente superior del reactor", K_TIP, 0, false),
                }),
        new Zone("Midgar: Suburbios del Sector 7",
                new int[]{ 144, 160 },
                new String[]{ "sector 7", "séptimo cielo", "seventh heaven", "pilar" },
                new Collectible[]{
                    new Collectible("Materia Todos", "Sala de Principiantes (2º piso sobre la tienda de armas)", K_MAT, 23, true),
                    new Collectible("Éter", "Cofre en la Sala de Principiantes del Sector 7", K_TIP, 0, true),
                }),
        new Zone("Midgar: Suburbios Sector 5, Iglesia y Casa de Aeris",
                new int[]{ 170, 190 },
                new String[]{ "sector 5", "iglesia", "church", "aeris", "aerith" },
                new Collectible[]{
                    TURTLE_FLYERS[0],
                    new Collectible("Materia Cubrir", "Jardín de la casa de Aeris (junto a las flores)", K_MAT, 16, false),
                    new Collectible("Éter y Cola de Fénix", "Jardín de Aeris + cofre del Sector 5", K_TIP, 0, false),
                }),
        new Zone("Midgar: Mercado Muro y Alcantarillas",
                new int[]{ 191, 226 },
                new String[]{ "mercado muro", "wall market", "corneo", "alcantarill", "sewer" },
                new Collectible[]{
                    new Collectible("Materia Robar", "Alcantarillas (suelo en el pasillo inferior tras el jefe)", K_MAT, 36, false),
                    new Collectible("Corazón Premium (Tifa)", "Tienda de objetos de Mercado Muro (solo Disco 2-3 con Llave Sector 5)", K_ITEM, 159, false),
                    new Collectible("Éter / Objetos del disfraz", "Sastrería, gimnasio (peluca), restaurante y farmacia", K_TIP, 0, true),
                }),
        new Zone("Midgar: Cementerio de Trenes",
                new int[]{ 138, 142 },
                new String[]{ "cementerio de trenes", "train graveyard" },
                new Collectible[]{
                    new Collectible("Bastón Golpeador (Aeris)", "Robar a Eligor en combate (muy buen bastón temprano)", K_ITEM, 193, true),
                    new Collectible("Éteres (robar)", "Robar a Deenglow + barriles escondidos entre vagones", K_TIP, 0, true),
                }),
        new Zone("Midgar: Edificio Shinra",
                new int[]{ 227, 269 },
                new String[]{ "shinra", "piso 6", "floor 6" },
                new Collectible[]{
                    TURTLE_FLYERS[1],
                    new Collectible("Soldado 1/35 (#1)", "Piso 64 — Revisa las taquillas del vestuario (en Disco 2-3 ahí está Grito PG)", K_SOLDIER, 95, true),
                    new Collectible("Materia Elemento", "Piso 62 — Acierta la contraseña del alcalde en las bibliotecas", K_MAT, 29, true),
                    new Collectible("Materia Habilidad Enemiga (#1)", "Piso 68 — Cápsula de cristal tras rescatar a Aeris y Red XIII", K_MAT, 44, true),
                    new Collectible("Cupones A, B y C (Materia Todos)", "Piso 63 — Conductos de ventilación y terminal de canje", K_TIP, 0, true),
                    new Collectible("Elixir", "Escaleras de emergencia si subes a pie", K_TIP, 0, true),
                }),
        new Zone("Kalm",
                new int[]{ 328, 342 },
                new String[]{ "kalm" },
                new Collectible[]{
                    new Collectible("Éteres y Pacificador", "Revisa todos los armarios y cofres de las casas del pueblo", K_TIP, 0, false),
                    new Collectible("Materia Submarina / Maestras", "Viajero de Kalm (Disco 2-3: entrega Guía, Arpa Tierra y Rosa Desierto)", K_MAT, 17, false),
                }),
        new Zone("Granja Chocobo",
                new int[]{ 343, 347 },
                new String[]{ "granja chocobo", "chocobo farm", "chocobo ranch" },
                new Collectible[]{
                    new Collectible("Invocación Chocobo/Mog", "Habla con el chocobo del cercado tras ver su baile", K_MAT, 74, false),
                    new Collectible("Materia Atracción Chocobo", "Cómprala a Choco Billy (necesaria para capturar chocobos)", K_MAT, 18, false),
                }),
        new Zone("Mina de Mitrilo",
                new int[]{ 349, 352 },
                new String[]{ "mina de mitrilo", "mythril mine" },
                new Collectible[]{
                    new Collectible("Materia Largo Alcance", "Sube por la enredadera en la sala derecha superior", K_MAT, 11, false),
                    new Collectible("Fuente Mente y Tienda", "Cofres en los caminos laterales de la mina", K_TIP, 0, false),
                }),
        new Zone("Fuerte Cóndor",
                new int[]{ 353, 358 },
                new String[]{ "cóndor", "condor" },
                new Collectible[]{
                    new Collectible("Invocación Fénix", "Cima del fuerte tras la batalla final de Materia Enorme (Disco 2)", K_MAT, 84, true),
                    new Collectible("Peine Mágico / Megalixir", "Recompensas de las batallas tácticas de defensa", K_TIP, 0, true),
                }),
        new Zone("Junon (Bajo, Superior y Reactor Submarino)",
                new int[]{ 359, 435, 773, 773 },
                new String[]{ "junon" },
                new Collectible[]{
                    new Collectible("Soldado 1/35 (#2)", "Junon Superior — Edificio de barracas / planta de entrenamiento", K_SOLDIER, 95, false),
                    new Collectible("Materia Habilidad Enemiga (#2)", "Sala de Principiantes de Junon (sótano de la calle principal)", K_MAT, 44, false),
                    new Collectible("Invocación Shiva", "Habla con Priscilla en Bajo Junon tras salvarla", K_MAT, 75, false),
                    new Collectible("Roba-Fuerza (Cloud)", "Premio de Rufus en el muelle si superas 100 pts en el saludo", K_ITEM, 135, true),
                    new Collectible("Fuentes (Poder/Guardia/Suerte/Mente)", "Barracas de Junon Superior (habitaciones y pasillos)", K_TIP, 0, false),
                }),
        new Zone("Barco de Carga",
                new int[]{ 436, 440 },
                new String[]{ "barco", "cargo ship" },
                new Collectible[]{
                    new Collectible("Invocación Ifrit", "Recógela del suelo de la bodega tras derrotar al jefe (¡no salgas sin ella!)", K_MAT, 76, true),
                    new Collectible("Materia Todos", "Cofre en la bodega del barco", K_MAT, 23, true),
                    new Collectible("Beta Shinra (robar)", "Robar a Marine en la bodega (gran armadura temprana)", K_ITEM, 275, true),
                }),
        new Zone("Costa del Sol",
                new int[]{ 441, 449 },
                new String[]{ "costa del sol" },
                new Collectible[]{
                    new Collectible("Brazalete Motor y Fuente Poder", "Sótano de la villa de Hojo/Shinra (puerta bajo la casa)", K_TIP, 0, false),
                    new Collectible("Habilidad Enemiga 'Gran Guardia'", "En las playas cercanas manipulando a Playa-Tapón (Beachplug)", K_TIP, 0, false),
                }),
        new Zone("Monte Corel, Corel Norte y Prisión",
                new int[]{ 450, 483 },
                new String[]{ "corel", "prisión", "prison" },
                new Collectible[]{
                    new Collectible("Invocación Ramuh", "Sala de espera de jinetes antes de la carrera de chocobos (¡PERDIBLE!)", K_MAT, 77, true),
                    new Collectible("Materia Transformar", "Monte Corel (cerca de las vías del tren / desvío)", K_MAT, 58, false),
                    new Collectible("Catástrofe (Límite Nv 4 Barret)", "Habla con la mujer en Corel Norte tras salvar el pueblo del tren (Disco 2)", K_LIM4, 88, 1, true),
                }),
        new Zone("Gold Saucer",
                new int[]{ 484, 513 },
                new String[]{ "gold saucer", "ghost", "wonder", "battle square", "speed square" },
                new Collectible[]{
                    TURTLE_FLYERS[2],
                    new Collectible("Soldado 1/35 / Súper Barredora / Hoja Masamune", "Premios de puntuación en Speed Square (montaña rusa)", K_SOLDIER, 95, false),
                    new Collectible("Omnilátigo (Límite Nv 4 Cloud)", "Premio en Battle Square (32.000 BP en Disco 2-3)", K_LIM4, 87, 0, false),
                    new Collectible("Materia Doble Invocación", "Premio en Battle Square (64.000 BP en Disco 2-3)", K_MAT, 46, false),
                    new Collectible("Materia Ataque Final", "Supera la Batalla Especial de Battle Square (Disco 2-3)", K_MAT, 32, false),
                }),
        new Zone("Gongaga",
                new int[]{ 514, 524 },
                new String[]{ "gongaga" },
                new Collectible[]{
                    new Collectible("Invocación Titán", "Examina el núcleo destruido del Reactor de Gongaga", K_MAT, 78, false),
                    new Collectible("Materia Golpe Mortal", "Camino del bosque al sur del reactor (escondida junto a la bifurcación)", K_MAT, 37, false),
                }),
        new Zone("Cañón Cosmo y Cueva de los Gi",
                new int[]{ 525, 550 },
                new String[]{ "cosmo", "cueva de los gi", "cave of the gi" },
                new Collectible[]{
                    TURTLE_FLYERS[3],
                    TURTLE_FLYERS[4],
                    new Collectible("Materia Efecto Añadido", "Cueva de los Gi — Pasillo lateral junto a las rocas", K_MAT, 30, true),
                    new Collectible("Materia Gravedad", "Suelo tras derrotar a Gi Nattak", K_MAT, 61, true),
                    new Collectible("Luna Limitada (Red XIII)", "Habla con Bugenhagen en Disco 3 llevando a Red XIII", K_ITEM, 189, false),
                }),
        new Zone("Nibelheim y Mansión Shinra",
                new int[]{ 270, 310, 784, 785 },
                new String[]{ "nibelheim", "mansión shinra", "shinra mansion" },
                new Collectible[]{
                    new Collectible("Invocación Odín", "Caja fuerte 2º piso Mansión Shinra (Der 36, Izq 10, Der 59, Der 97)", K_MAT, 79, false),
                    new Collectible("Memoria Cosmo (Límite Nv 4 Red XIII)", "Misma caja fuerte de la Mansión Shinra tras vencer a Número Perdido", K_LIM4, 91, 4, false),
                    new Collectible("Materia Destrucción", "Sótano de la Mansión Shinra (habla con Sefirot)", K_MAT, 68, false),
                    new Collectible("Cielo Final (Límite Nv 4 Tifa)", "Toca el piano de la casa de Tifa en Disco 2-3 con Tifa en el grupo", K_LIM4, 89, 2, false),
                }),
        new Zone("Monte Nibel",
                new int[]{ 311, 327 },
                new String[]{ "monte nibel", "mt. nibel", "mt nibel" },
                new Collectible[]{
                    new Collectible("Materia Elemento", "Zona de tubos numerados del reactor (tubo nº 4)", K_MAT, 29, false),
                    new Collectible("Materia Contraataque", "Suelo del puente tras derrotar al Guardián de Materia", K_MAT, 24, false),
                    new Collectible("Sable Rúnico y Plus Barret", "Cofres en los senderos superiores de Monte Nibel", K_TIP, 0, false),
                }),
        new Zone("Ciudad Cohete",
                new int[]{ 551, 570, 774, 774 },
                new String[]{ "ciudad cohete", "rocket town" },
                new Collectible[]{
                    new Collectible("Yoshiyuki (Cloud)", "Habla 2 veces con el anciano mirando el cohete en Disco 1", K_ITEM, 139, true),
                    new Collectible("Evangelio de Venus (Cid)", "Habla con el mismo anciano tras el lanzamiento del cohete (Disco 2-3)", K_ITEM, 214, false),
                    new Collectible("Brazo Taladro y Fuente Poder", "Cofres en las casas de Ciudad Cohete", K_ITEM, 169, false),
                }),
        new Zone("Wutai, Pagoda y Montaña Da-Chao",
                new int[]{ 571, 599 },
                new String[]{ "wutai", "pagoda", "da-chao", "tortuga" },
                new Collectible[]{
                    TURTLE_FLYERS[5],
                    new Collectible("Invocación Leviatán", "Supera los 5 pisos de la Pagoda con Yuffie", K_MAT, 80, false),
                    new Collectible("Toda Creación (Límite Nv 4 Yuffie)", "Recompensa final de la Pagoda de Wutai", K_LIM4, 92, 5, false),
                    new Collectible("Materia Absorción PM", "Cofre de la tienda de materias tras el evento de Wutai", K_MAT, 27, false),
                    new Collectible("Materia Absorción PG", "Casa de los gatos (2º piso, tras rescatar a Yuffie)", K_MAT, 28, false),
                    new Collectible("Recompensa 6/6 Carteles Tortuga", "Habla con el dueño del bar El Paraíso de las Tortugas al leer los 6 carteles (6 Fuentes + Megalixir)", K_TIP, 0, false),
                }),
        new Zone("Templo de los Ancianos",
                new int[]{ 600, 616, 775, 775 },
                new String[]{ "templo", "temple" },
                new Collectible[]{
                    new Collectible("Materia Morfo", "Sala del laberinto de escaleras (¡NO la dejes atrás!)", K_MAT, 40, true),
                    new Collectible("Materia Suerte Plus", "Laberinto de escaleras (zona inferior)", K_MAT, 10, true),
                    new Collectible("Invocación Bahamut", "Suelo tras vencer al Dragón Rojo", K_MAT, 81, true),
                    new Collectible("Guardia Princesa (Aeris)", "Sala IV del reloj gigante", K_ITEM, 200, true),
                    new Collectible("Cinta", "Sala V del reloj gigante (¡accesorio imprescindible!)", K_ITEM, 306, true),
                }),
        new Zone("Ciudad Huesos y Bosque Dormido",
                new int[]{ 617, 619, 772, 772 },
                new String[]{ "ciudad huesos", "bone village", "bosque dormido", "sleeping forest" },
                new Collectible[]{
                    new Collectible("Invocación Kujata", "Materia roja flotando en el Bosque Dormido", K_MAT, 82, false),
                    new Collectible("Arpa Lunar / Llave Sector 5", "Excava 'tesoro normal' en Ciudad Huesos (Llave Sector 5 disponible en Disco 2-3)", K_TIP, 0, false),
                }),
        new Zone("Bosque Antiguo",
                new int[]{ 620, 624 },
                new String[]{ "bosque antiguo", "ancient forest" },
                new Collectible[]{
                    new Collectible("Invocación Tifón", "Rama alta de la 2ª pantalla (usa insectos y ranas)", K_MAT, 87, false),
                    new Collectible("Materia Corte Añadido", "3ª pantalla del Bosque Antiguo (tras la planta trampa)", K_MAT, 33, false),
                    new Collectible("Apocalipsis (Cloud — Triple AP)", "Sala final del Bosque Antiguo (junto a Elixir)", K_TIP, 0, false),
                }),
        new Zone("Ciudad Olvidada y Valle del Coral",
                new int[]{ 625, 649 },
                new String[]{ "olvidada", "forgotten", "coral", "corral" },
                new Collectible[]{
                    new Collectible("Materia Cometa", "Casa del camino derecho en Ciudad Olvidada", K_MAT, 64, false),
                    new Collectible("Anillo de Agua", "Cofre del camino derecho (clave contra Jenova·VIDA)", K_ITEM, 317, false),
                    new Collectible("Materia Habilidad Enemiga (#3)", "Casa-concha del camino izquierdo (detrás de las camas)", K_MAT, 44, false),
                }),
        new Zone("Posada Icicle, Gran Glaciar y Acantilado de Gaea",
                new int[]{ 650, 711 },
                new String[]{ "icicle", "glaciar", "glacier", "gaea", "torbellino", "whirlwind" },
                new Collectible[]{
                    new Collectible("Invocación Alejandro", "Gran Glaciar — Toca las aguas termales y visita la cueva de la mujer de nieve", K_MAT, 83, false),
                    new Collectible("Materia Corte Añadido", "Gran Glaciar — Sendero nevado oculto", K_MAT, 33, false),
                    new Collectible("Cinta", "Acantilado de Gaea — Cofre en pasillo oculto de la cueva interior", K_ITEM, 306, true),
                    new Collectible("Invocación Neo Bahamut", "Cráter / Laberinto del Torbellino (camino principal, ¡PERDIBLE!)", K_MAT, 85, true),
                    new Collectible("Materia Turbo PM", "Laberinto del Torbellino (tras el primer viento)", K_MAT, 26, true),
                }),
        new Zone("Mideel",
                new int[]{ 712, 724 },
                new String[]{ "mideel" },
                new Collectible[]{
                    new Collectible("Materia Contener", "Da Verduras Mimett al chocobo blanco y ráscale detrás de las orejas", K_MAT, 69, false),
                    new Collectible("Anillo Maldito / Elixir", "Examina el brillo del suelo y la puerta trasera de la tienda de armas", K_TIP, 0, true),
                }),
        new Zone("Cueva de Lucrecia",
                new int[]{ 80, 80 },
                new String[]{ "lucrecia" },
                new Collectible[]{
                    new Collectible("Pena de Muerte (Vincent)", "Entra con Vincent en Disco 2 y regresa tras varios combates", K_ITEM, 254, false),
                    new Collectible("Caos (Límite Nv 4 Vincent)", "Junto a Pena de Muerte en la segunda visita con Vincent", K_LIM4, 93, 7, false),
                }),
        new Zone("Avión Gelnika (Hundido)",
                new int[]{ 81, 85 },
                new String[]{ "gelnika" },
                new Collectible[]{
                    new Collectible("Invocación Hades", "Sala de carga junto al helicóptero estrellado", K_MAT, 86, false),
                    new Collectible("Materia Corte Doble", "Pasillo principal del Gelnika", K_MAT, 41, false),
                    new Collectible("Conformador (Yuffie)", "Sala de carga — ¡Morfo hace daño completo con esta arma!", K_ITEM, 228, false),
                    new Collectible("Viento Fuerte (Límite Nv 4 Cid)", "Cofre en la sala de investigación del Gelnika", K_LIM4, 94, 8, false),
                    new Collectible("Guardia Escolta y Megalixir", "Cofres de la sala de carga + enemigos morfeables en Fuentes", K_ITEM, 283, false),
                }),
        new Zone("Regreso a Midgar (Túneles y Sister Ray)",
                new int[]{ 725, 742, 778, 782 },
                new String[]{ "sister ray", "cañón", "túnel", "sector 8" },
                new Collectible[]{
                    new Collectible("Materia Doble Objetos", "Extremo sur del túnel del Sector 8 antes de subir (¡PERDIBLE!)", K_MAT, 45, true),
                    new Collectible("Punto Errado (Barret)", "Escaleras hacia Hojo — ¡SOLO aparece si Barret está en el grupo!", K_ITEM, 175, true),
                    new Collectible("Grito PG (Cait Sith)", "Taquilla del piso 64 del Edificio Shinra", K_ITEM, 241, true),
                    new Collectible("Mystile", "Cofre en los túneles del Sector 8 (¡una de las mejores armaduras!)", K_ITEM, 284, true),
                }),
        new Zone("Cráter del Norte (Mazmorra Final)",
                new int[]{ 744, 777 },
                new String[]{ "cráter", "crater", "cueva del norte", "northern cave" },
                new Collectible[]{
                    new Collectible("Materia Mega Todos", "Salta en la plataforma de la zona del pantano interior", K_MAT, 22, false),
                    new Collectible("Materia Escudo", "Ruta izquierda superior (zona del agua/lago)", K_MAT, 66, false),
                    new Collectible("Materia Contraataque Mágico", "Ruta derecha/pantano interior", K_MAT, 25, false),
                    new Collectible("Materia Doble Magia / Contraataque", "Fondo de las rutas antes del punto de reunión", K_MAT, 47, false),
                    new Collectible("Mystile y Megalixir", "Cofres de la bifurcación (envía compañeros por ambos caminos)", K_ITEM, 284, false),
                }),
    };

    static Zone find(JSONObject state) {
        if (state == null) return null;
        int fid = state.optInt("fid", 0);
        String locLow = state.optString("loc", "").toLowerCase(Locale.ROOT);
        for (Zone z : ZONES) if (z.matches(fid, locLow)) return z;
        return null;
    }

    static Set<Integer> ownedSet(JSONObject state, String key, boolean pairs) {
        Set<Integer> s = new HashSet<>();
        JSONArray a = state.optJSONArray(key);
        if (a == null) return s;
        for (int i = 0; i < a.length(); i++) {
            if (pairs) {
                JSONArray p = a.optJSONArray(i);
                if (p != null && p.length() > 0) s.add(p.optInt(0));
            } else {
                s.add(a.optInt(i));
            }
        }
        return s;
    }

    /** -1 = tip/no-checkable, 0 = missing/pending, 1 = collected/owned! */
    static int status(Collectible c, JSONObject state, Set<Integer> mats, Set<Integer> items) {
        switch (c.kind) {
            case K_TURTLE:
                return ((state.optInt("turtles", 0) >> c.id) & 1) != 0 ? 1 : 0;
            case K_MAT:
                return mats.contains(c.id) ? 1 : 0;
            case K_ITEM:
                return items.contains(c.id) ? 1 : 0;
            case K_LIM4:
                if (items.contains(c.id)) return 1;
                if (c.extra >= 0 && ((state.optInt("lim4", 0) >> c.extra) & 1) != 0) return 1;
                return 0;
            case K_SOLDIER:
                return -1; // multiple copies across game; show live total count instead
            default:
                return -1;
        }
    }

    static int pendingCount(Zone z, JSONObject state) {
        if (z == null || state == null) return 0;
        Set<Integer> mats = ownedSet(state, "omat", true);
        Set<Integer> items = ownedSet(state, "oitems", false);
        int cnt = 0;
        for (Collectible c : z.items) {
            int st = status(c, state, mats, items);
            if (st != 1) cnt++;
        }
        return cnt;
    }

    private ZoneCollectibles() { }
}
