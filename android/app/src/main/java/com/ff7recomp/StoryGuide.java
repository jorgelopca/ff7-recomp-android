package com.ff7recomp;

/**
 * Guía dinámica de historia, equipo recomendado por zona, pistas y secundarias en español
 * sincronizada con Game Moment (gm), más los roles canónicos de lore por personaje.
 */
final class StoryGuide {
    static final class Chapter {
        final int from, to;
        final String title;
        final String where;
        final String team;
        final String[] hints;
        final String[] sidequests;

        Chapter(int from, int to, String title, String where, String team, String[] hints, String[] sidequests) {
            this.from = from;
            this.to = to;
            this.title = title;
            this.where = where;
            this.team = team;
            this.hints = hints;
            this.sidequests = sidequests;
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
                "Coloca la bomba en el Reactor Nº 1, escapa antes de que acabe el tiempo y reúnete con AVALANCHA en el bar El Séptimo Cielo (Sector 7).",
                "Cloud + Barret (grupo fijo inicial): Cloud lleva Rayo/ataque y Barret tanquea desde fila trasera con Cura.",
                new String[]{
                    "Al luchar contra el Escorpión Guardián, NO ataques cuando levante la cola (contraataca con láser); usa Rayo.",
                    "Tras escapar al Sector 7, visita la Sala de Principiantes encima de la tienda de armas para conseguir la materia Todos.",
                    "Habla con Tifa y Barret en El Séptimo Cielo para pasar la noche y subir al tren hacia el Reactor Nº 5."
                },
                new String[]{
                    "Compra un par de Pociones y la materia Recuperar / Fuego en la tienda del Sector 7 si te faltan."
                }),
        new Chapter(120, 215,
                "Reactor Nº 5, Iglesia del Sector 5 y Mercado Muro",
                "Cruza los túneles al Reactor Nº 5, escapa con Aeris por los suburbios del Sector 5 y consigue un disfraz completo en Mercado Muro.",
                "Cloud + Tifa + Aeris (en Mercado Muro / Alcantarillas): Aeris de sanadora/magia con Todos+Cura, Cloud/Tifa al ataque físico.",
                new String[]{
                    "En el Reactor Nº 5, sincroniza los botones con Tifa y Barret; el jefe Rompeaire es débil a Rayo.",
                    "En Mercado Muro necesitas vestido (sastrería + posada), peluca (gimnasio: haz sentadillas) y colonia/tiara (restaurante/farmacia).",
                    "Entra en la mansión de Don Corneo para rescatar a Tifa y avanzar hacia las alcantarillas y el Cementerio de Trenes."
                },
                new String[]{
                    "En el Cementerio de Trenes puedes robar el Bastón Golpeador para Aeris a Eligor y Éteres a Deenglow.",
                    "Recoge el folleto nº 1 de El Paraíso de las Tortugas en la casa del niño del Sector 5 (2º piso)."
                }),
        new Chapter(215, 335,
                "Pilar del Sector 7 y Asalto al Edificio Shinra",
                "Sube el Pilar del Sector 7, luego ve al Mercado Muro, compra pilas en la tienda de armas y trepa por el cable al Edificio Shinra.",
                "Cloud + Barret + Tifa (y luego Red XIII + Aeris en el piso 68): Barret con alcance/tanque contra enemigos mecánicos y aéreos.",
                new String[]{
                    "En el Edificio Shinra puedes subir por las escaleras (sin combates + Elixir) o por la entrada principal.",
                    "Piso 62: encuentra la contraseña en las bibliotecas (1 palabra sobrante por sala) para conseguir Elemento.",
                    "Piso 63: abre 3 puertas para recoger los Cupones A, B y C y canjéalos en el terminal de esa planta.",
                    "Piso 68: tras rescatar a Aeris y Red XIII, recoge la materia Habilidad Enemiga de la cápsula."
                },
                new String[]{
                    "Folleto nº 2 de El Paraíso de las Tortugas en el tablón de anuncios de la planta baja del Edificio Shinra.",
                    "Si vas por el piso 64, revisa las taquillas y descansa/guarda antes de subir al 65."
                }),
        new Chapter(335, 390,
                "Kalm, Granja Chocobo y Cueva de Mitrilo",
                "Escucha el recuerdo de Cloud en la posada de Kalm, consigue un Chocobo en la granja al sureste para cruzar el pantano y atraviesa la Mina de Mitrilo.",
                "Cloud + Barret + Aeris (o Red XIII): Aeris mantiene al grupo vivo (y su Límite curativo ayuda si intentas aprender Beta de la Serpiente Midgar).",
                new String[]{
                    "En la Granja Chocobo habla con Choco Billy para comprar la materia Atracción Chocobo y Verduras Greens.",
                    "Equipa Atracción Chocobo, captura un chocobo en las huellas cercanas y cruza el pantano sin que te alcance la Serpiente Midgar.",
                    "Cruza la Mina de Mitrilo hacia el oeste para salir cerca de Fuerte Cóndor y Junon."
                },
                new String[]{
                    "Puedes explorar los bosques cerca de Junon para reclutar a Yuffie (respuestas: No interesa / Petrificado / Espera un segundo / Eso es / Vamos rápido).",
                    "Visita Fuerte Cóndor (al sur de la mina) para ayudar en la primera batalla de defensa."
                }),
        new Chapter(390, 440,
                "Junon, el Desfile y el Barco de Carga",
                "Salva a Priscilla en Bajo Junon, sube a la ciudad superior, participa en el desfile de Rufus y embarca hacia Costa del Sol.",
                "Cloud + Aeris + Barret (o Yuffie): ataques a distancia + Rayo para Bottomswell y Jenova·NACIMIENTO en el barco.",
                new String[]{
                    "En Bajo Junon, derrota al jefe marino (débil a Rayo) y reanima a Priscilla; luego usa el delfín para subir.",
                    "Consigue el uniforme en los vestuarios y participa en el desfile y el saludo de despedida en el muelle.",
                    "En el barco, habla con todos tus compañeros disfrazados de marineros para desbloquear la bodega; recoge Ifrit tras el jefe."
                },
                new String[]{
                    "En Junon puedes entrar en la Sala de Principiantes y en la tienda de materias (Sellar, Revivir, Sanar).",
                    "Aprende Habilidad Enemiga 'Viento Blanco' (Zemzelett) cerca de Junon y 'Gran Guardia' en Costa del Sol."
                }),
        new Chapter(440, 500,
                "Costa del Sol, Monte Corel y Gold Saucer",
                "Cruza el Monte Corel hacia Corel del Norte, sube al teleférico de Gold Saucer, escapa de la Prisión de Corel ganando la carrera de chocobos y consigue el Buggy.",
                "Cloud + Barret + Aeris (o Tifa): Barret tiene diálogo clave en Corel y duelo obligatorio contra Dyne en la prisión (equípalo bien).",
                new String[]{
                    "En el puente del Monte Corel baja las vías y activa la palanca en la caseta para bajar el puente principal.",
                    "En Gold Saucer explora Wonder Square (conoces a Cait Sith) y luego ve a Battle Square.",
                    "En la Prisión de Corel sigue hacia el desierto al noreste para enfrentar a Dyne; luego recoge Ramuh en la sala de jinetes antes de correr."
                },
                new String[]{
                    "Usa el Buggy para cruzar ríos poco profundos: puedes volver a Costa del Sol (en barco desde Junon) o visitar la cueva del hombre dormido para conseguir Mitrilo.",
                    "Cerca de Costa del Sol, manipula a Playa-Tapón para aprender 'Gran Guardia' (Habilidad Enemiga)."
                }),
        new Chapter(500, 560,
                "Gongaga, Cañón Cosmo y Nibelheim",
                "Conduce el Buggy hacia el sur/oeste hasta Cañón Cosmo (toca hablar con Bugenhagen y completar la Cueva de los Gi), y luego cruza el río hacia Nibelheim.",
                "Cloud + Red XIII + Aeris (o Tifa): Red XIII es obligatorio en la Cueva de los Gi y Aeris/Tifa aportan diálogo especial en Gongaga y Nibelheim.",
                new String[]{
                    "En Cañón Cosmo, ve al observatorio de Bugenhagen y baja con Red XIII a la Cueva de los Gi.",
                    "Consejo jefe Gi Nattak: es no-muerto — ¡lanzarle una Cola de Fénix o Elixir lo derrota casi al instante!",
                    "En Nibelheim explora la Mansión Shinra y luego cruza el Monte Nibel hacia Ciudad Cohete."
                },
                new String[]{
                    "En Gongaga (al sur de Gold Saucer) recoge las materias Titán y Golpe Mortal en el reactor en ruinas.",
                    "Recluta a Vincent en la Mansión Shinra abriendo la caja fuerte (código: Der 36, Izq 10, Der 59, Der 97) y usando la llave del sótano. También obtienes Odín.",
                    "Folleto nº 3 (posada Gold Saucer) y folletos nº 4 y 5 en Cañón Cosmo."
                }),
        new Chapter(560, 635,
                "Ciudad Cohete, Tiny Bronco y Templo de los Ancianos",
                "Habla con Cid en Ciudad Cohete para conseguir el Tiny Bronco, busca la Piedra Angular en la casa del armero (sur de Gold Saucer), gánala en Gold Saucer y ve al Templo de los Ancianos.",
                "Cloud + Aeris + Cid (o Barret / Yuffie si haces Wutai): Aeris es obligatoria en el Templo de los Ancianos y Cid brilla contra los jefes con daño físico alto.",
                new String[]{
                    "Con el Tiny Bronco puedes navegar por aguas poco profundas (azul claro).",
                    "Habla con el dueño de la casa al sur de Gold Saucer sobre la Piedra Angular, luego ve al Battle Square de Gold Saucer (habla con Dio en la sala de exposiciones).",
                    "Tras la noche de la cita en Gold Saucer, navega al sureste hasta la isla del Templo de los Ancianos."
                },
                new String[]{
                    "¡Misión secundaria de Wutai! Lleva a Yuffie en el grupo al continente occidental para la aventura de Wutai (obtienes Leviatán, Absorción PM y folleto nº 6).",
                    "En el Templo de los Ancianos recuerda recoger Morfo, Suerte Plus y Bahamut antes de salir."
                }),
        new Chapter(635, 790,
                "Ciudad Huesos, Ciudad Olvidada, Acantilado de Gaea y Cráter",
                "Excava el Arpa Lunar en Ciudad Huesos (al norte), atraviesa el Bosque Dormido hacia la Ciudad Olvidada, sube el glaciar y escala el Acantilado de Gaea.",
                "Cloud + Barret + Cid (o Tifa / Vincent): Barret tanquea el daño elemental de hielo/agua (lleva Anillo Agua contra Jenova·VIDA) y Cid/Tifa pegan fortísimo.",
                new String[]{
                    "En Ciudad Huesos excava el Arpa Lunar (tesoro normal, cerca de la tienda superior izquierda junto al humo).",
                    "En la Ciudad Olvidada toma el camino derecho, duerme en la casa con forma de concha y luego ve por el camino izquierdo hasta el altar.",
                    "En el Acantilado de Gaea pulsa el botón de correr/cuadrado rápido para mantener el calor corporal por encima de 26°C."
                },
                new String[]{
                    "En el Gran Glaciar recoge la materia Alejandro (toca las aguas termales y luego busca la cueva de la mujer de nieve) y Corte Añadido.",
                    "Aprende 'Trine' de Stilva y 'Aliento Mágico' de Malboro/Stilva en el Acantilado de Gaea."
                }),
        new Chapter(790, 1140,
                "Escape de Junon, Viento Fuerte y Mideel",
                "Escapa de Junon con Tifa y Barret para conseguir el barco volador Viento Fuerte, busca a Cloud en Mideel (isla al sureste) y luego ve a Corel del Norte y Fuerte Cóndor.",
                "Cid (líder temporal) + Barret + Yuffie (o Red XIII): Barret tiene escenas clave en Corel del Norte y Yuffie aprovecha Morfo/Robo en las misiones de Materias Enormes.",
                new String[]{
                    "Ya tienes el Viento Fuerte: puedes aterrizar en cualquier llanura verde del mundo.",
                    "Vuela a la isla de Mideel (sureste del mapa) y entra en la clínica.",
                    "A continuación te esperan las misiones de Materias Enormes en Corel del Norte (tren) y Fuerte Cóndor (batalla final)."
                },
                new String[]{
                    "Con el Viento Fuerte ya puedes empezar la Cría de Chocobos en la Granja Chocobo (para llegar a las 4 Cuevas de Materia).",
                    "Visita el Bosque Antiguo (encima de Cañón Cosmo) tras derrotar a Arma Última o con Chocobo Verde/Negro/Dorado.",
                    "Consigue los Límites Nv 4 de Tifa (piano de Nibelheim), Barret (Corel) y Red XIII (Cañón Cosmo)."
                }),
        new Chapter(1140, 1340,
                "Corriente Vital en Mideel, Submarino y Ciudad Cohete",
                "Vuelve a Mideel para recuperar a Cloud, asalta el Reactor Submarino de Junon para conseguir el Submarino y viaja a Ciudad Cohete.",
                "Cloud + Yuffie + Cid (o Barret): Yuffie con Conformador (en el Gelnika) morfea enemigos en Fuentes con daño completo; Cid tiene diálogos propios en Ciudad Cohete.",
                new String[]{
                    "En el Reactor Submarino de Junon derrota al jefe y supera el minijuego del submarino hundiendo el submarino rojo.",
                    "Con el Submarino puedes bucear bajo el agua para recoger la Llave de los Ancianos (al norte, en una fosa submarina) y explorar el Avión Gelnika.",
                    "Ve a Ciudad Cohete para el lanzamiento del cohete (código de la Materia Enorme: Confirmar, Menú, Cancelar, Cancelar)."
                },
                new String[]{
                    "Explora el Avión Gelnika hundido (bajo el agua cerca de Costa del Sol): contiene Hades, Corte Doble, Arma de Yuffie (Conformador) y enemigos morfeables en Fuentes.",
                    "Lleva la Llave de los Ancianos a la Ciudad Olvidada y luego habla con Bugenhagen en Cañón Cosmo."
                }),
        new Chapter(1340, 1620,
                "Ciudad Olvidada, Arma Diamante y Regreso a Midgar",
                "Usa la Llave de los Ancianos con Bugenhagen en la Ciudad Olvidada, intercepta a Arma Diamante cerca de Midgar y entra en paracaídas al Regreso a Midgar.",
                "Cloud + Barret + Vincent (o Yuffie): ¡Barret es IMPRESCINDIBLE en las escaleras hacia Hojo para abrir el cofre de Punto Errado! Vincent tiene diálogo exclusivo con Hojo.",
                new String[]{
                    "Tras el evento de la Ciudad Olvidada, Arma Diamante caminará hacia Midgar: enfréntate a ella en la costa.",
                    "Salta en paracaídas sobre Midgar y avanza por los túneles del Sector 8 hacia el cañón Sister Ray.",
                    "¡Lleva a Barret en el grupo al subir las escaleras hacia Hojo para que aparezca el cofre de su arma definitiva Punto Errado!"
                },
                new String[]{
                    "Aprovecha para conseguir Doble Objetos en el extremo sur del túnel del Sector 8 antes de subir.",
                    "Arma Última ya vuela por el mapa: persíguela con el Viento Fuerte y derrótala sobre Cañón Cosmo para abrir el Bosque Antiguo y conseguir el Arma Artema de Cloud."
                }),
        new Chapter(1620, 99999,
                "Cráter del Norte (Recta Final y Contenido Opcional)",
                "Aterriza con el Viento Fuerte en el Cráter del Norte para la mazmorra final, o completa antes todas las misiones secundarias del mundo.",
                "Cloud + Cid + Yuffie (o Barret): Cloud/Cid con Límites multihit (Omnilátigo / Viento Fuerte) + Barret (Ungarmax) o Yuffie con Conformador + Morfo para farmear Fuentes y derrotar a las Armas.",
                new String[]{
                    "Puedes colocar el Cristal de Guardado dentro del Cráter (recomendado antes de bajar al fondo) y salir al Viento Fuerte cuando quieras hasta bajar a la batalla final.",
                    "En la bifurcación del cráter envía a tus compañeros por ambos caminos y recoge Mega Todos, Escudo, Contraataque, Turbo PM y Corte Añadido.",
                    "En el fondo del cráter espera el punto de no retorno hacia los combates finales."
                },
                new String[]{
                    "Cría un Chocobo Dorado para entrar en la Isla de los Caballeros (esquina noreste) y conseguir Caballeros de la Mesa Redonda.",
                    "Visita las otras 3 Cuevas de Materia: Mímica (Wutai), Magia Cuádruple (este de Mideel) y PG↔PM (desierto de Corel).",
                    "Jefes secretos: Arma Esmeralda (bajo el agua con el submarino; consigue la materia Submarina en Kalm) y Arma Rubí (en el desierto de Gold Saucer)."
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
