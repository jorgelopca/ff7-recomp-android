package com.ff7recomp;

/**
 * Guía dinámica de historia ampliada, orientada a claridad (sin destripar paso a paso),
 * con equipo recomendado por zona, pistas prácticas, secundarias y notas específicas
 * para el mod New Threat 2.0 (Tipo A y Tipo B), sincronizada con Game Moment (gm).
 */
final class StoryGuide {
    static final class Chapter {
        final int from, to;
        final String title;
        final String where;
        final String team;
        final String[] hints;
        final String[] sidequests;
        final String[] ntNotes;

        Chapter(int from, int to, String title, String where, String team,
                String[] hints, String[] sidequests, String[] ntNotes) {
            this.from = from;
            this.to = to;
            this.title = title;
            this.where = where;
            this.team = team;
            this.hints = hints;
            this.sidequests = sidequests;
            this.ntNotes = ntNotes;
        }
    }

    /** Rol canónico de lore del personaje (savemap ID 0..8), usado por el optimizador y la UI. */
    static String roleName(int charId) {
        switch (charId) {
            case 0: return "Guerrero / DPS";
            case 1: return "Tanque";
            case 2: return "Luchadora DPS";
            case 3: return "Sanadora / Supp";
            case 4: return "Velocista / Apoyo";
            case 5: return "Ninja / Morfo";
            case 6: return "Mago / Supp";
            case 7: return "Mago Oscuro";
            case 8: return "Dragontino DPS";
            default: return "";
        }
    }

    static final Chapter[] CHAPTERS = {
        new Chapter(0, 120,
                "Midgar: Reactor Nº 1 y Sector 7",
                "Infiltra el Reactor Nº 1 hasta el núcleo, sal antes de que expire la cuenta atrás, cruza la estación del Sector 8 y reúne al grupo en el bar El Séptimo Cielo (Sector 7).",
                "Cloud + Barret (fijos): Cloud lleva el peso ofensivo (Rayo contra máquinas) y Barret aguanta desde fila trasera con Cura.",
                new String[]{
                    "En el jefe del reactor, vigila su postura defensiva (cola levantada): esperar y curarte evita un contraataque muy duro.",
                    "Al llegar al Sector 7, entra en el edificio sobre la tienda de armas (Sala de Principiantes) para recoger la materia Todos y un Éter.",
                    "Para avanzar la historia, habla con Tifa y Barret en El Séptimo Cielo, baja al sótano y sube después al tren en la estación."
                },
                new String[]{
                    "Antes de subir al tren, reabastécete en la tienda del Sector 7 (Pociones, Antídotos y materias básicas como Fuego o Recuperar).",
                    "Revisa siempre si un equipo nuevo aporta ranuras enlazadas antes de cambiarlo solo por ataque."
                },
                new String[]{
                    "Sistema SP e Innatas: tras cada jefe/hito obtendrás SP para repartir estadísticas en el menú de acampada/puntos clave. Cada personaje tiene una habilidad pasiva innata (ej. Barret gana defensa atrás y ataque al frente).",
                    "Tipo A vs Tipo B: en Tipo A la ruta y jefes siguen el orden clásico con IA renovada; en Tipo B el arco de Midgar tiene eventos y jefes remezclados y varias materias aparecen antes (p. ej. Contraataque en el primer reactor).",
                    "Invocaciones: en NT 2.0 suelen estar limitadas a 1 uso por combate; resérvalas para momentos clave."
                }),

        new Chapter(120, 215,
                "Reactor Nº 5, Sector 5 y Mercado Muro",
                "Cruza los túneles ferroviarios hacia el Reactor Nº 5, escapa con Aeris por los suburbios del Sector 5 y prepara un disfraz en Mercado Muro para entrar a la mansión de Don Corneo.",
                "Cloud + Tifa + Aeris: Aeris con Todos+Cura y magia elemental; Cloud y Tifa a daño físico. Antes de la caída, Barret brilla contra robots.",
                new String[]{
                    "En el Reactor Nº 5 el jefe final es mecánico (muy vulnerable a Rayo y ataques desde atrás).",
                    "En Mercado Muro necesitas al menos vestido (sastrería + posada), peluca (gimnasio) y algún complemento opcional (restaurante/farmacia/tienda de materias) para desbloquear la mansión.",
                    "Tras la mansión, el camino continúa por las alcantarillas y el Cementerio de Trenes (mueve las locomotoras desde sus cabinas para abrir paso)."
                },
                new String[]{
                    "Sector 5: recoge el folleto nº 1 de El Paraíso de las Tortugas en el 2º piso de la casa del niño (cerca de la tienda de armas).",
                    "Cementerio de Trenes: merece la pena intentar robar a los enemigos fantasmales/carruajes (bastón de Aeris y Éteres)."
                },
                new String[]{
                    "En NT 2.0 los jefes de alcantarillas y Mercado Muro tienen fases y estados alterados más agresivos: lleva Antídotos y Panaceas o Esuna.",
                    "En Tipo B algunos encuentros de los suburbios, el Cementerio de Trenes y la mansión están alterados con jefes sorpresa: guarda antes de entrar.",
                    "No descuides el equipo de Aeris: en NT 2.0 su magia y sus mejoras de SP la convierten en un soporte espectacular."
                }),

        new Chapter(215, 335,
                "Pilar del Sector 7 y Edificio Shinra",
                "Defiende el Pilar del Sector 7, vuelve al norte de Mercado Muro (compra pilas en la tienda de armas) para escalar el muro y asciende el Edificio Shinra hasta el piso 70.",
                "Cloud + Barret + Tifa hasta el piso 68; luego Red XIII y Aeris se unen. Lleva Rayo y ataques a distancia para enemigos voladores y mecánicos.",
                new String[]{
                    "En la entrada del Edificio Shinra puedes elegir escaleras (sin combates + Elixir en el camino) o ir de frente por el vestíbulo (más combates y objetos).",
                    "Piso 62: la contraseña del alcalde se saca buscando el libro fuera de lugar en cada biblioteca (anota la letra según el número del libro).",
                    "Piso 63: usa los conductos de ventilación para recoger los Cupones A, B y C abriendo las 3 puertas justas y canjéalos en el terminal.",
                    "Piso 68: no salgas del laboratorio sin recoger la materia Habilidad Enemiga de la cápsula de cristal."
                },
                new String[]{
                    "Folleto nº 2 de El Paraíso de las Tortugas en el tablón de anuncios de la planta baja del Edificio Shinra.",
                    "Piso 64: descansa en las camas, revisa las taquillas y guarda antes de subir al 65."
                },
                new String[]{
                    "En NT 2.0 el asalto al Edificio Shinra y la huida por la autopista tienen jefes mucho más tácticos (cuida tus PG y lleva Barrera/Tranquilizante).",
                    "En Tipo B varios pisos y enfrentamientos del Edificio Shinra cambian respecto al original; revisa bien cada planta por materias reubicadas.",
                    "Antes de salir de Midgar, recuerda repartir tus SP acumulados."
                }),

        new Chapter(335, 370,
                "Kalm, Granja Chocobo y Pantano",
                "Al salir de Midgar, dirígete al noreste hacia la ciudad de Kalm. Tras el descanso en la posada, viaja al sureste hacia la Granja Chocobo para cruzar el Pantano hacia la Mina de Mitrilo.",
                "Cloud + Barret + Aeris (o Red XIII): Aeris con Cura+Todos es vital si decides enfrentarte a la serpiente del pantano.",
                new String[]{
                    "Usa el mapa (capas Ciudades + Mazmorras + Chocobos): Kalm está justo al noreste de Midgar; la Granja Chocobo y el Pantano quedan al sureste.",
                    "En la Granja Chocobo compra la materia Atracción Chocobo y Verduras; equipa la materia y camina sobre las huellas cercanas para capturar un chocobo.",
                    "Con un chocobo montado puedes cruzar el pantano gris al suroeste de la granja esquivando a la Serpiente Midgar hasta la entrada Este de la Mina de Mitrilo."
                },
                new String[]{
                    "En Kalm revisa todas las casas (armarios y cofres) antes de irte: hay Éteres y un Pacificador/objetos útiles.",
                    "Si quieres aprender la Habilidad Enemiga 'Beta' pronto, necesitarás Elemento+Fuego en armadura, fila trasera y Tranquilizante (o vuelve más adelante)."
                },
                new String[]{
                    "En NT 2.0 puedes volver a hablar con NPCs clave en Kalm y la Granja para nuevas pistas/recompensas; la Serpiente Midgar tiene patrón reforzado.",
                    "A partir de aquí, siempre que se abra una batalla de Fuerte Cóndor, NT 2.0 añade un NPC de acceso rápido cerca de ti para que no tengas que cruzar medio mapa."
                }),

        new Chapter(370, 405,
                "Mina de Mitrilo, Fuerte Cóndor y Camino a Junon",
                "Atraviesa la Mina de Mitrilo de Este a Oeste (mira ambas entradas en la capa Mazmorras del mapa). Al salir, Fuerte Cóndor queda al sur y la gran base de Junon al oeste en la costa.",
                "Cloud + Aeris + Barret (o Red XIII): lleva materia de robo y Habilidad Enemiga equipada en la mina y bosques cercanos.",
                new String[]{
                    "Dentro de la Mina de Mitrilo, toma primero el desvío derecho para recoger objetos (y Materia de Largo Alcance) antes de salir por el norte hacia la zona de Junon.",
                    "En los bosques al oeste/sur de la mina puedes encontrar a la ninja misteriosa (Yuffie) en combates aleatorios: respóndele con calma, sin ofrecerle pelea ni guardar antes de hablar.",
                    "Fuerte Cóndor (al sur de la salida oeste de la mina) tiene una batalla táctica opcional con buenas recompensas."
                },
                new String[]{
                    "En los prados alrededor de Junon puedes aprender 'Viento Blanco' (Zemzelett, necesita Manipular más adelante) y farmear buen AP.",
                    "Si vas con calma, visita Fuerte Cóndor antes de entrar en Junon para no perderte su primera defensa."
                },
                new String[]{
                    "En NT 2.0 los encuentros de la Mina de Mitrilo (incluyendo los Turcos) han sido revisados: vigila el daño en área y usa estados alterados a tu favor.",
                    "Yuffie en NT 2.0 es mucho más fácil y orgánica de reclutar (y su rol de Ninja/Morfo con sus innatas es oro puro).",
                    "Revisa el equipo que compras en Junon: en NT 2.0 cada pieza altera estadísticas, no solo defensa."
                }),

        new Chapter(405, 445,
                "Junon, el Desfile y el Barco de Carga",
                "Entra en Bajo Junon (costa oeste), baja a la playa para ayudar a Priscilla, sube a la ciudad superior con el delfín, participa en el desfile y embarca rumbo a Costa del Sol.",
                "Cloud + Aeris + Barret (o Yuffie): ataques a distancia y Rayo son ideales contra el jefe de la playa y el combate en la bodega del barco.",
                new String[]{
                    "En la playa de Bajo Junon, el jefe marino encierra a personajes en burbujas de agua (rómpelas con magia/Rayo, no ataques físicos cortos).",
                    "En Junon Superior entra en los vestuarios para conseguir el uniforme y sigue las indicaciones hacia la plaza del desfile y el muelle.",
                    "En el Barco de Carga, habla con todos tus compañeros disfrazados en cubierta y bodega para que avance la escena; no olvides recoger la invocación Ifrit tras el jefe."
                },
                new String[]{
                    "En Junon Superior hay tiendas excelentes de materias (Sellar, Revivir, Sanar) y una Sala de Principiantes en la calle principal.",
                    "En el barco intenta robar el Aro Shinra o equipamiento a los enemigos de la bodega si llevas Robar."
                },
                new String[]{
                    "En NT 2.0 el jefe del barco (y sus variantes en Tipo B) exige curación en área y control de estados; equipa Elemento en armadura si ves un patrón elemental.",
                    "Aprovecha el vendedor del barco para surtirte de objetos curativos antes de llegar al continente occidental."
                }),

        new Chapter(445, 505,
                "Costa del Sol, Monte Corel y Gold Saucer",
                "Desde Costa del Sol, sube al oeste por el paso montañoso hacia Monte Corel, cruza hasta Corel del Norte y sube al teleférico de Gold Saucer (después te espera la Prisión del desierto).",
                "Cloud + Barret + Aeris (o Tifa): Barret tiene momentos clave y un duelo en solitario en la Prisión de Corel — ¡mantén bien equipado a Barret!",
                new String[]{
                    "En Monte Corel, al llegar al puente levadizo, baja por las vías inferiores hasta la caseta de control para accionar la palanca y bajar el puente.",
                    "En Gold Saucer visita Wonder Square (se une Cait Sith) y luego dirígete a Battle Square.",
                    "En la Prisión de Corel sigue las salidas hacia el noreste (desierto) para resolver la historia de Barret; antes de la carrera de chocobos, recoge la materia Ramuh en la sala de jinetes."
                },
                new String[]{
                    "En las playas cercanas a Costa del Sol, manipula a los enemigos de concha para aprender 'Gran Guardia' (Habilidad Enemiga imprescindible).",
                    "Con el Buggy recién ganado puedes cruzar ríos poco profundos: mira en el mapa (capa Secretos) la Cueva del Hombre Dormido cerca de Junon (puedes volver en barco desde Costa del Sol con el Buggy dentro)."
                },
                new String[]{
                    "El duelo de Barret en NT 2.0 es bastante exigente: equípale Restaurar, Tranquilizante y su mejor armadura/accesorio antes de entrar en la zona del desierto.",
                    "En NT 2.0 varias materias y recompensas de Gold Saucer han sido reequilibradas; echa un vistazo a los premios de Battle Square.",
                    "Cait Sith tiene un kit e innatas renovadas en NT 2.0 que lo hacen mucho más útil como mago/soporte."
                }),

        new Chapter(505, 540,
                "Gongaga y Cañón Cosmo",
                "Conduce el Buggy al sur de Gold Saucer (puedes parar en la selva de Gongaga) y luego cruza el río hacia el oeste hasta el Cañón Cosmo.",
                "Cloud + Red XIII + Aeris (o Tifa): Red XIII es obligatorio en la Cueva de los Gi; Aeris y Tifa tienen diálogos únicos en Gongaga.",
                new String[]{
                    "Gongaga (al sur del desierto) es opcional pero muy recomendable: explora el reactor destruido para conseguir las materias Titán y Golpe Mortal.",
                    "En Cañón Cosmo sube hasta el observatorio de Bugenhagen y luego acompaña a Red XIII a la Cueva de los Gi (cuidado con las trampas de suelo y las telarañas).",
                    "Truco clásico en el jefe de la Cueva de los Gi: al ser no-muerto, la magia/objetos curativos como Cola de Fénix o Elixir le hacen muchísimo daño (ojo a las notas de NT 2.0)."
                },
                new String[]{
                    "Folleto nº 3 de El Paraíso de las Tortugas en la posada encantada de Gold Saucer; folletos nº 4 y 5 en Cañón Cosmo (en la tienda de armas y la posada).",
                    "En la Cueva de los Gi recoge la materia Efecto Añadido (en el pasillo lateral de las rocas)."
                },
                new String[]{
                    "¡Ojo en NT 2.0!: Gi Nattak suele ser inmune al truco instantáneo de Cola de Fénix (o solo recibe daño parcial), así que prepárate para un combate real: elimina o controla los fuegos fatuos y lleva Barrera Mágica.",
                    "Los enemigos de Gongaga y Cañón Cosmo en NT 2.0 pegan duro con estados (Confusión/Veneno/Petrificación): equipa accesorios protectores o Esuna."
                }),

        new Chapter(540, 575,
                "Nibelheim y Monte Nibel",
                "Desde Cañón Cosmo cruza el río hacia el norte hasta Nibelheim (pueblo y Mansión Shinra), y sal por el norte hacia el paso de Monte Nibel rumbo a Ciudad Cohete.",
                "Cloud + Tifa + Aeris (o Barret/Red XIII): lleva ataques elementales variados y protección contra fuego/estados en Monte Nibel.",
                new String[]{
                    "En Nibelheim visita la Mansión Shinra al norte del pueblo: si resuelves la caja fuerte del 2º piso (código: Der 36, Izq 10, Der 59, Der 97) obtienes Odín y la llave del sótano para reclutar a Vincent.",
                    "En el sótano de la mansión recoge la materia Destrucción antes de marcharte.",
                    "En Monte Nibel usa los tubos numerados del reactor para recoger las materias de las pasarelas inferiores (Contrataque, Elemento) antes de bajar al jefe."
                },
                new String[]{
                    "Reclutar a Vincent aquí merece totalmente la pena: además de Odín, aporta un mago oscuro potentísimo.",
                    "En Monte Nibel el Dragón y los enemigos del reactor sueltan muy buen equipo y EXP."
                },
                new String[]{
                    "En NT 2.0 el jefe de la caja fuerte (Número Perdido) y el Guardián de Materia tienen fases renovadas y mucho aguante: guarda antes de abrir la caja fuerte y antes de cruzar la pasarela del reactor.",
                    "En NT 2.0 Vincent recibe mejoras notables en sus Límites (puedes gestionarlo mucho mejor) y su reclutamiento es más fluido."
                }),

        new Chapter(575, 625,
                "Ciudad Cohete, Tiny Bronco y Wutai",
                "Al salir de Monte Nibel ve al oeste a Ciudad Cohete para conocer a Cid y conseguir el Tiny Bronco. Después busca pistas de la Piedra Angular en la Casa del Armero (sureste del desierto de Gold Saucer).",
                "Cloud + Cid + Aeris (o Yuffie si vas a Wutai): Cid aporta altísimo daño físico; lleva a Yuffie al continente oeste para su misión.",
                new String[]{
                    "Con el Tiny Bronco puedes navegar por aguas poco profundas (azul claro en el mapa), conectando todos los continentes excepto islas de mar profundo.",
                    "Para avanzar la historia: habla con el armero en la pequeña casa al sureste del desierto (mira 'Casa Armero' en la capa Secretos) y luego ve a Battle Square en Gold Saucer.",
                    "Tras la cita nocturna en Gold Saucer, tu destino es la isla selvática del Templo de los Ancianos al sureste de Gongaga / sur de Junon."
                },
                new String[]{
                    "¡Misión de Wutai!: navega al continente largo del extremo oeste con Yuffie en el grupo. Obtendrás Absorción PM, Leviatán (en la Pagoda) y el folleto nº 6 de las Tortugas.",
                    "Puedes volver a Costa del Sol o a la zona de Junon en Tiny Bronco para completar compras y habilidades enemigas antes del Templo."
                },
                new String[]{
                    "En NT 2.0 la misión de Wutai (sin materias) está reequilibrada para ser más justa pero sigue siendo táctica: lleva suficientes objetos curativos y bombas/objetos ofensivos antes de desembarcar.",
                    "La Pagoda de Wutai y el jefe de Ciudad Cohete tienen nuevas mecánicas en NT 2.0; aprovecha las innatas de Yuffie y Cid."
                }),

        new Chapter(625, 665,
                "Templo de los Ancianos",
                "Navega con el Tiny Bronco hasta el Templo de los Ancianos (isla al sur de Junon, marcada en la capa Mazmorras) y explora su laberinto hasta la sala del reloj y el mural.",
                "Cloud + Aeris (obligatoria) + Cid (o Barret/Tifa): equipa a Aeris al máximo para curación/soporte y lleva Morfo y defensas físicas.",
                new String[]{
                    "Esta mazmorra desaparece al completarla: tómate tu tiempo en el laberinto de escaleras para abrir todos los cofres antes de cruzar el reloj.",
                    "En la sala del reloj gigante, prueba las distintas horas (especialmente las IV, V, VI, VII, VIII y XII) para recoger tesoros importantes antes de ir a la sala final.",
                    "No te marches sin recoger las materias Morfo, Suerte Plus y la invocación Bahamut."
                },
                new String[]{
                    "La materia Morfo que consigues aquí es clave para el resto del juego (nuestro optimizador siempre la mantiene equipada).",
                    "Guarda en el punto de guardado antes de la recta final de jefes (Dragón Rojo y Puerta de Demonios)."
                },
                new String[]{
                    "¡Aviso importante de NT 2.0!: tanto Dragón Rojo como Puerta de Demonios son muros de dificultad en NT 2.0. Lleva Gran Guardia (Barrera/Barrera M), fila trasera para magos y ataques que ignoren defensa o Veneno/Lento si entran.",
                    "Recuerda equipar bien a tu grupo principal porque justo al terminar el templo la historia gira hacia el norte."
                }),

        new Chapter(665, 730,
                "Ciudad Huesos, Bosque Dormido y Ciudad Olvidada",
                "Navega con el Tiny Bronco hacia el continente norte hasta Ciudad Huesos (capa Ciudades), excava el Arpa Lunar, atraviesa el Bosque Dormido y explora la Ciudad Olvidada.",
                "Cloud + Barret + Cid (o Tifa/Vincent): equipa el Anillo de Agua (lo encuentras en el camino) o Elemento+Hielo/Agua en armadura para el jefe.",
                new String[]{
                    "En Ciudad Huesos pide excavar un 'tesoro normal' y coloca a los excavadores cerca de la tienda superior izquierda (junto al humo) para sacar el Arpa Lunar.",
                    "En el Bosque Dormido no pases de largo la materia roja flotante (Kujata) mientras cruzas hacia el norte.",
                    "En la Ciudad Olvidada toma primero el camino derecho para descansar en la casa-concha y recoger tesoros (incluido Cometa y el Anillo de Agua), luego ve por el camino izquierdo hacia el altar."
                },
                new String[]{
                    "En Ciudad Huesos puedes excavar también objetos extra si te apetece, aunque el Arpa Lunar es lo único obligatorio.",
                    "Revisa las casas de la Ciudad Olvidada para recoger materias y equipamiento antes de bajar al altar central."
                },
                new String[]{
                    "NT 2.0 (Contenido especial de Aeris): el mod incluye una ruta/condición especial opcional relacionada con el destino de Aeris y misiones adicionales en Discos 2 y 3 (sin hacer spoilers: explora bien y habla con los NPCs clave si quieres descubrirlo).",
                    "El jefe del final de la Ciudad Olvidada en NT 2.0 castiga mucho los ataques de agua/hielo; el Anillo de Agua sigue siendo tu mejor aliado."
                }),

        new Chapter(730, 800,
                "Posada Icicle, Gran Glaciar y Acantilado de Gaea",
                "Atraviesa la Cueva del Valle del Coral al norte de la Ciudad Olvidada hasta la Posada Icicle, cruza el Gran Glaciar en snowboard hasta la cabaña de Holzoff y escala el Acantilado de Gaea.",
                "Cloud + Barret + Cid (o Tifa/Red XIII): lleva Elemento+Hielo y Elemento+Fuego en armaduras para los jefes del acantilado.",
                new String[]{
                    "En la Posada Icicle recoge el mapa del glaciar (en la pared de una casa) y la tabla de snowboard antes de salir por el norte.",
                    "En el Gran Glaciar, si te desorientas o te congelas, acabarás apareciendo igualmente en la cabaña de Holzoff (al norte), donde puedes descansar y guardar antes de escalar.",
                    "Durante la escalada del Acantilado de Gaea, pulsa rápido el botón de correr/cuadrado en cada repisa para mantener la temperatura por encima de 26°C."
                },
                new String[]{
                    "Gran Glaciar: puedes recoger Corte Añadido y la invocación Alejandro (toca las aguas termales y luego busca la cueva de la mujer de nieve al este).",
                    "Acantilado de Gaea: aprovecha para aprender las Habilidades Enemigas 'Trine' (Stilva) y 'Aliento Mágico' (Stilva/Malboro)."
                },
                new String[]{
                    "En NT 2.0 Schizo (el dragón bicéfalo de Fuego y Hielo) tiene fases sincronizadas y contraataques duros: reparte defensas de Fuego y Hielo entre el grupo y evita golpes en área que absorba la otra cabeza.",
                    "En las cuevas del acantilado hay equipo excelente para aguantar el salto de dificultad del Disco 2."
                }),

        new Chapter(800, 1140,
                "Escape de Junon, Viento Fuerte y Materias Enormes",
                "Escapa de Junon para conseguir el barco volador Viento Fuerte, vuela a la isla de Mideel (sureste en el mapa) y realiza después las misiones de Materias Enormes en Corel del Norte y Fuerte Cóndor.",
                "Cid (líder temporal) + Barret + Yuffie (o Red XIII): Barret es clave en Corel y Yuffie aprovecha Morfo/Robo en los trenes y misiones.",
                new String[]{
                    "Ya tienes libertad total por todo el mundo con el Viento Fuerte (aterriza en cualquier llanura verde).",
                    "Primero vuela a Mideel (esquina sureste) y entra en la clínica para desencadenar la siguiente fase de la historia.",
                    "Después te esperan dos operaciones de Materia Enorme: detener el tren de carbón en Corel del Norte (con tiempo límite) y la batalla definitiva en Fuerte Cóndor."
                },
                new String[]{
                    "¡Mundo abierto!: ya puedes iniciar la Cría de Chocobos en la Granja (activa la capa Chocobos del mapa para ver todas las huellas).",
                    "Consigue los manuales de Límite Nv 4 de Tifa (toca el piano de Nibelheim con Tifa líder), Barret (Corel tras el tren) y Red XIII (Cañón Cosmo tras recuperar a Cloud)."
                },
                new String[]{
                    "En NT 2.0 se desbloquean varias misiones secundarias y jefes opcionales exclusivos de Disco 2/3 (visita pueblos anteriores y habla con personajes clave en el Viento Fuerte).",
                    "Algunas ubicaciones de armas definitivas, límites y cuevas de materia en NT 2.0 están custodiadas por mini-jefes nuevos: guarda siempre antes de entrar en una cueva secreta."
                }),

        new Chapter(1140, 1340,
                "Corriente Vital en Mideel, Submarino y Ciudad Cohete",
                "Regresa a Mideel para recuperar a Cloud, asalta el Reactor Submarino de Junon para conseguir el Submarino y viaja después a Ciudad Cohete para el lanzamiento.",
                "Cloud + Yuffie + Cid (o Barret): Yuffie con su arma definitiva del Gelnika morfea con daño completo; Cid tiene diálogos clave en Ciudad Cohete.",
                new String[]{
                    "En el Reactor Submarino de Junon, tras el jefe y la captura del submarino, hunde al submarino rojo en el minijuego para poder sumergirte libremente.",
                    "Bajo el agua, busca la Llave de los Ancianos (en una fosa submarina del extremo norte) y el Avión Gelnika hundido (mar al sur de Costa del Sol, capa Secretos).",
                    "En Ciudad Cohete sube al cohete; el código de la cápsula de Materia Enorme es: Confirmar, Menú, Cancelar, Cancelar."
                },
                new String[]{
                    "Avión Gelnika (submarino): imprescindible explorarlo para conseguir Hades, Corte Doble, Conformador (arma de Yuffie) y enemigos morfeables en Fuentes de estadísticas.",
                    "Con el submarino también puedes entrar por debajo del agua a la Cueva de Lucrecia (centro-oeste, capa Secretos) llevando a Vincent para su historia y arma/límite final."
                },
                new String[]{
                    "En NT 2.0 Arma Portadora (Carry Armor) y los jefes del Gelnika (Turcos / monstruos mutados) son duros de verdad: lleva Rayo, Cinta/inmunidad a estados y curación rápida.",
                    "Explorar el Gelnika y la Cueva de Lucrecia en NT 2.0 da recompensas muy jugosas para el tramo final."
                }),

        new Chapter(1340, 1620,
                "Ciudad Olvidada, Arma Diamante y Regreso a Midgar",
                "Lleva la Llave de los Ancianos con Bugenhagen a la Ciudad Olvidada, intercepta a Arma Diamante en la costa cerca de Midgar y entra en paracaídas al Regreso a Midgar.",
                "Cloud + Barret + Vincent (o Yuffie): ¡Barret es OBLIGATORIO al subir las escaleras hacia Hojo para que aparezca su arma definitiva Punto Errado! Vincent tiene diálogo propio con Hojo.",
                new String[]{
                    "Tras las escenas de la Ciudad Olvidada, Arma Diamante avanza hacia Midgar: espérala en la playa cercana (solo recibe daño mágico/límites cuando su núcleo se abre).",
                    "Al saltar en paracaídas a Midgar, antes de subir al cañón Sister Ray, recorre el extremo sur del túnel del Sector 8 para recoger Doble Objetos.",
                    "Sube al cañón con Barret en el grupo para no perderte el cofre de Punto Errado en las escaleras previas al jefe."
                },
                new String[]{
                    "Arma Última ya patrulla el mapa: persíguela con el Viento Fuerte hasta vencerla sobre Cañón Cosmo (abre el Bosque Antiguo y te da el Arma Artema de Cloud).",
                    "Si te faltan materias enormes o visitas a Cañón Cosmo (observatorio), pásate antes de bajar al Cráter del Norte."
                },
                new String[]{
                    "En NT 2.0 tanto Arma Diamante como los jefes del Regreso a Midgar (Turcos, Proud Clod y las fases de Hojo) tienen ataques y estados muy peligrosos: equipa Cinta o inmunidades a Veneno/Confusión/Silencio.",
                    "Revisa tus puntos SP y builds guardadas antes de lanzarte a Midgar."
                }),

        new Chapter(1620, 99999,
                "Cráter del Norte y Contenido Secreto Final",
                "Aterriza con el Viento Fuerte en el Cráter del Norte para la mazmorra final, o completa antes las Cuevas de Materia, la Cría de Chocobos y las Armas opcionales.",
                "Cloud + Cid + Yuffie (o Barret/Tifa): combina Límites multihit, Morfo/Conformador, Ataque Final+Fénix y Cinturones/Cinta para los superjefes.",
                new String[]{
                    "Puedes entrar al Cráter, recoger tesoros (Mega Todos, Escudo, Contraataque, Turbo PM, Corte Añadido) y volver a salir al Viento Fuerte cuando quieras siempre que no bajes al último pozo.",
                    "Coloca el Cristal de Guardado en un punto cómodo (por ejemplo, justo antes de descender al fondo) para farmear oye-AP con Ollas Mágicas (dales Elixir) y Movedores.",
                    "Activa la capa Secretos del mapa para localizar las 4 Cuevas de Materia (Mímica, Magia×4, PG↔PM e Isla Caballeros)."
                },
                new String[]{
                    "Superjefes: Arma Esmeralda (bajo el agua; consigue la materia Submarina morfeando el Barco Fantasma en el túnel de Junon y hablándolo en Kalm) y Arma Rubí (desierto de Gold Saucer).",
                    "Battle Square en Gold Saucer: aquí consigues el manual de Omnilátigo de Cloud y Doble Invocación."
                },
                new String[]{
                    "Endgame de New Threat 2.0: el Cráter del Norte, las Armas (Esmeralda/Rubí/Última) y los jefes finales están diseñados como el gran reto táctico del mod — prepara estrategias defensivas reales (Barrera, Haste, Cinta, Ataque Final).",
                    "NT 2.0 añade combates secretos y recompensas extra de endgame en el mapa y Battle Square: explora bien antes del enfrentamiento final."
                })
    };

    static int indexFor(int gm) {
        if (gm < 0) return 0;
        for (int i = 0; i < CHAPTERS.length; i++) {
            if (gm >= CHAPTERS[i].from && gm < CHAPTERS[i].to) return i;
        }
        return CHAPTERS.length - 1;
    }

    static Chapter at(int gm) {
        return CHAPTERS[indexFor(gm)];
    }

    private StoryGuide() { }
}
