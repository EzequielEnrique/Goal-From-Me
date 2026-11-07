# Logros para Google Play Games

Lista de los logros del juego (`app/src/main/java/com/goalfromme/engine/Achievements.kt`), lista para crearlos en Play Console
(*Play Games Services > Logros*). Se regenera corriendo `./gradlew :app:testDebugUnitTest`, que deja la tabla en
`app/build/play-console-achievements.md`.

- La **clave** es el id estable del juego. No se cambia nunca una vez publicado.
- Los **incrementales** se crean con ese número de pasos; el juego manda el avance absoluto.
- Los puntos suman menos de 1000 a propósito: Play Games no deja pasar de ese total, y más adelante se querrán agregar logros.
- Cuando tengas los ids de Play Console, pégalos en `PlayGames.PLAY_IDS` (`data/PlayGames.kt`); ahí están los pasos para conectar el SDK.

| Clave (id estable) | Nombre | Descripción | Tipo | Pasos | Puntos |
|---|---|---|---|---|---|
| `debut` | Debut | Juega tu primer partido. | Estándar | — | 5 |
| `apps_25` | Habitual | Juega 25 partidos. | Incremental | 25 | 5 |
| `apps_100` | Cien partidos | Juega 100 partidos. | Incremental | 100 | 15 |
| `apps_300` | Veterano | Juega 300 partidos. | Incremental | 300 | 25 |
| `win_1` | Primera victoria | Gana un partido. | Estándar | — | 5 |
| `wins_25` | Ganador | Gana 25 partidos. | Incremental | 25 | 15 |
| `motm_1` | Figura del partido | Sé la figura de un partido. | Estándar | — | 10 |
| `motm_10` | Siempre la figura | Sé la figura de 10 partidos. | Incremental | 10 | 20 |
| `rating_8` | Partidazo | Termina un partido con nota 8 o más. | Estándar | — | 10 |
| `clean_5` | Valla invicta | Juega 5 partidos en los que tu equipo no recibe goles. | Incremental | 5 | 10 |
| `goal_1` | Tu primer gol | Marca tu primer gol. | Estándar | — | 5 |
| `goals_10` | Goleador novato | Marca 10 goles. | Incremental | 10 | 10 |
| `goals_50` | Goleador | Marca 50 goles. | Incremental | 50 | 20 |
| `goals_100` | Máquina de goles | Marca 100 goles. | Incremental | 100 | 30 |
| `goals_250` | Leyenda del gol | Marca 250 goles. | Incremental | 250 | 40 |
| `hat_trick` | Hat-trick | Marca tres goles en un mismo partido. | Estándar | — | 15 |
| `assist_1` | Primera asistencia | Da tu primera asistencia. | Estándar | — | 5 |
| `assists_25` | Socio del gol | Da 25 asistencias. | Incremental | 25 | 15 |
| `assists_100` | Mago del pase | Da 100 asistencias. | Incremental | 100 | 25 |
| `train_a` | Nota A | Saca una A en un entrenamiento. | Estándar | — | 5 |
| `train_a_25` | Alumno modelo | Saca 25 notas A en los entrenamientos. | Incremental | 25 | 15 |
| `train_100` | Rata de gimnasio | Completa 100 entrenamientos. | Incremental | 100 | 15 |
| `ovr_50` | Media 50 | Llega a una media de 50. | Estándar | — | 10 |
| `ovr_60` | Media 60 | Llega a una media de 60. | Estándar | — | 10 |
| `ovr_70` | Media 70 | Llega a una media de 70. | Estándar | — | 20 |
| `ovr_80` | Media 80 | Llega a una media de 80. | Estándar | — | 30 |
| `ovr_90` | Crack mundial | Llega a una media de 90. | Estándar | — | 50 |
| `skill_1` | Nueva habilidad | Desbloquea tu primera habilidad especial. | Estándar | — | 10 |
| `skill_all` | Todo un artista | Desbloquea todas las habilidades especiales. | Estándar | — | 30 |
| `trait_1` | Rasgo propio | Elige tu primer rasgo. | Estándar | — | 10 |
| `fame_30` | Figura de la liga | Llega a 30 de fama. | Estándar | — | 10 |
| `fame_50` | Estrella nacional | Llega a 50 de fama. | Estándar | — | 20 |
| `fame_75` | Leyenda viva | Llega a 75 de fama. | Estándar | — | 30 |
| `money_1k` | Primeros ahorros | Junta US$ 1.000. | Estándar | — | 5 |
| `money_100k` | Cien mil dólares | Junta US$ 100.000. | Estándar | — | 15 |
| `money_1m` | Millonario | Junta US$ 1.000.000. | Estándar | — | 25 |
| `shop_1` | Primera compra | Compra algo en la tienda. | Estándar | — | 5 |
| `boots_4` | Coleccionista de botines | Ten 4 pares de botines distintos. | Estándar | — | 10 |
| `press_10` | Rueda de prensa | Responde 10 preguntas de los periodistas. | Incremental | 10 | 10 |
| `nickname` | Ya tienes apodo | Que el público te bautice con un apodo. | Estándar | — | 10 |
| `captain` | Capitán | Gánate la cinta de capitán. | Estándar | — | 20 |
| `transfer_1` | Nuevo club | Ficha por otro club. | Estándar | — | 10 |
| `transfer_5` | Trotamundos | Ficha por 5 clubes distintos. | Incremental | 5 | 15 |
| `promotion` | Ascenso | Sube de división con tu club. | Estándar | — | 15 |
| `cup_title` | Campeón de copa | Gana una copa. | Estándar | — | 30 |
| `league_title` | Campeón de liga | Sé campeón de la liga con tu club. | Estándar | — | 35 |
| `season_2` | Un año de carrera | Completa tu primera temporada. | Estándar | — | 10 |
| `season_5` | Cinco temporadas | Completa 5 temporadas. | Estándar | — | 15 |
| `season_10` | Una década | Completa 10 temporadas. | Estándar | — | 30 |
| `retire` | Colgar los botines | Llega al final de tu carrera y retírate. | Estándar | — | 30 |
| `daily_1` | Recompensa diaria | Cobra tu primera recompensa diaria. | Estándar | — | 5 |
| `daily_streak_7` | Racha semanal | Cobra la recompensa diaria 7 días seguidos. | Estándar | — | 15 |
| `daily_30` | Constante | Cobra 30 recompensas diarias. | Incremental | 30 | 20 |
| `mission_1` | Misión cumplida | Completa tu primera misión. | Estándar | — | 5 |
| `missions_50` | Misionero | Completa 50 misiones. | Incremental | 50 | 20 |

Total: 55 logros, 905 puntos.
