# Pruebas de punta a punta (E2E)

Estas pruebas juegan el juego de verdad: abren `MainActivity`, tocan botones por su texto, escriben nombres, juegan
partidos y minijuegos, cierran y vuelven a abrir la app. Es lo que haría Playwright en una página web, pero para una app
de Android: Playwright no sirve acá porque solo maneja navegadores (HTML), y el juego está hecho con Jetpack Compose.

Se usan **Compose UI Test + Robolectric**: Robolectric hace de Android dentro de la JVM, así que corren sin emulador,
con el mismo comando que el resto de los tests.

```bash
./gradlew :app:testDebugUnitTest --tests 'com.goalfromme.e2e.*'          # todos los casos E2E (unos minutos)
./gradlew :app:testDebugUnitTest --tests 'com.goalfromme.e2e.SaveE2eTest' # una tanda
E2E_LONG=1 ./gradlew :app:testDebugUnitTest --tests 'com.goalfromme.e2e.SeasonE2eTest'  # temporadas enteras (lentas)
```

Si un caso falla, el mensaje dice qué se esperaba, en qué pantalla estaba y **todos los textos que se veían**.

## Cómo están hechas

Todo vive en `app/src/test/java/com/goalfromme/e2e/`:

| Archivo | Qué es |
| --- | --- |
| `E2e.kt` | El "dedo" del test: `tap("Ir al estadio")`, `type("Nombre", "Ana")`, `tab("LIGA")`, `waitUntil { … }`, y acciones grandes como `createCareer()`, `playerDay()`, `playPlayerMatch()`, `managerDay()`, `playManagerMatch()`, `playMiniGame()`. |
| `E2eRule.kt` | La regla de JUnit de cada caso: prepara Compose y cierra el juego al terminar. |
| `*E2eTest.kt` | Los casos de uso (abajo). |

Cosas que conviene saber si escribes un caso nuevo:

- **El reloj lo maneja el test.** El juego tiene animaciones que nunca terminan (los jugadores del título, la tribuna),
  así que Compose nunca queda "quieto". `advance(ms)` hace pasar el tiempo cuadro a cuadro; `waitUntil` lo hace hasta
  que se cumple una condición.
- **Los botones se buscan por su texto en español**, sin importar mayúsculas. Si el juego está en inglés, se busca
  también la traducción: los mismos pasos sirven en los dos idiomas.
- `tap` espera hasta 3 segundos de juego a que aparezca el botón (como Playwright), toca el más interno (no el panel que
  lo contiene) y no aprieta botones deshabilitados.
- Cada caso empieza de cero: sin partidas guardadas, sin ajustes y sin Internet (los planteles reales salen de la foto
  que trae la app).
- Los minijuegos se juegan con toques y deslizamientos al azar, con semilla fija.

## Casos de uso

### Inicio y creación (`TitleCreationE2eTest`)

| CU | Caso |
| --- | --- |
| 01 | La primera vez se ven las dos ranuras vacías con su botón para empezar. |
| 02 | Sin nombre y apellido no se puede pasar del primer paso de la creación. |
| 03 | "Atrás" vuelve un paso sin perder lo escrito; el atrás del teléfono vuelve al inicio sin crear nada. |
| 04 | Crear un jugador en un club inventado, ver el tutorial entero y llegar al menú. |
| 05 | Crear un jugador en un club real (Racing Club): llega con su plantel real. |
| 06 | Crear un DT en un club real (Boca Juniors): plantel de 18 o más, mercado a la vista. |
| 07 | Crear una segunda partida no toca la primera. |

### Historia del jugador (`PlayerCareerE2eTest`)

| CU | Caso |
| --- | --- |
| 08 | Todas las pestañas del menú, las secciones de JUGADOR y de la tienda se abren; el contrato se lee y se cierra. |
| 09 | Descansar pasa el día y recupera energía. |
| 10 | Entrenar con el minijuego simulado (nota C) pasa el día y sube la estadística. |
| 11 | Abrir un entrenamiento y volver sin jugarlo no gasta el día. |
| 12 | Jugar un minijuego de verdad hasta que da la nota. |
| 13 | Una semana entera hasta el primer partido, jugarlo completo, responder la prensa y volver al menú. |
| 14 | Cobrar la recompensa diaria en METAS. |
| 15 | El diario se abre, se filtra por cada tema y se cierra; el atrás en el menú no cierra la partida. |
| 16 | Cambiar el idioma a inglés y volver a español. |
| 17 | Juntar plata y comprar en la tienda: se descuenta y queda como tuyo. |
| 18 | Ver el tutorial desde el menú y salir con el atrás. |

### Historia del DT (`ManagerCareerE2eTest`)

| CU | Caso |
| --- | --- |
| 19 | Todas las pestañas del DT y las secciones de EQUIPO y MERCADO se abren. |
| 20 | "Auto" arma un once de 11 titulares que salen del plantel. |
| 21 | Un entrenamiento del plantel pasa el día. |
| 22 | La semana y el primer partido dirigido (charla, decisiones del banco, velocidad x4) con la rueda de prensa. |
| 23 | Retocar el once desde la previa y volver con "Aplicar cambios y volver al partido". |
| 24 | Subir un juvenil de la cantera con el mercado abierto. |
| 25 | Negociar un fichaje: presentar una oferta (si aceptan, la firma termina sola y el jugador entra al plantel). |
| 26 | En pleno partido, abrir la táctica y hacer un cambio: gasta un cambio y el suplente entra. |

### Guardado (`SaveE2eTest`)

| CU | Caso |
| --- | --- |
| 27 | Volver al inicio y seguir la partida: la bienvenida deja cobrar el premio del día. |
| 28 | La partida sobrevive a cerrar y abrir la app. |
| 29 | Borrar una partida pide confirmación y la ranura queda vacía también en disco. |
| 30 | "Otra historia aquí" pisa la partida de esa ranura. |
| 31 | Cerrar la app en pleno partido y, al volver, seguirlo donde estaba. |
| 32 | Cerrar la app en pleno partido y darlo por perdido 0-3. |

### Temporadas enteras (`SeasonE2eTest`, solo con `E2E_LONG=1`)

| CU | Caso |
| --- | --- |
| 33 | Una temporada completa del jugador (18 partidos, lesiones, eventos, resumen de temporada) y 30 días de la siguiente. |
| 34 | Una temporada completa del DT en River Plate, con copas, ofertas de otros clubes y 30 días de la siguiente. |

### Minijuegos (`MiniGamesE2eTest`)

| CU | Caso |
| --- | --- |
| 35 | Los 21 minijuegos (3 por actividad), en dificultad baja y alta, terminan solos con toques al azar y dan un puntaje entre 0 y 1 (42 casos). |

### Jugador apurado e idioma (`RobustnessE2eTest`)

| CU | Caso |
| --- | --- |
| 36 | Un doble toque en "Descanso" pasa un solo día. |
| 37 | Un doble toque en "Ir al estadio" abre un solo partido y no pasa el día antes de jugarlo. |
| 38 | El botón atrás en el menú, el entrenamiento, el diario, la previa, el partido, la prensa y el resumen. |
| 39 | Recrear la pantalla en pleno partido (cambio de tema o de idioma del sistema) no pierde el partido. |
| 40 | En inglés, el menú, cada pestaña, entrenar y un partido entero del jugador no muestran textos en español. |
| 41 | Lo mismo en la historia del DT: menú, equipo, mercado y un partido dirigido. |
