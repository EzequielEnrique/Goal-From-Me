# Cómo está hecho Goal From Me

Guía corta para entender el proyecto sin leer todo el código. Para jugar y compilar, ver el [README](../README.md).

## 1. Las piezas, en una pantalla

```
                 ┌──────────────────────────────────────────┐
                 │  ui/   pantallas (Jetpack Compose)        │
                 │   hub/  inicio, creación, menú, tienda…   │
                 │   match/ partido, tablero, cinemática     │
                 │   training/ minijuegos de entrenamiento   │
                 │   dt/   menú y partidos del modo DT       │
                 │   pixel/ dibujo pixel-art                 │
                 └───────────────▲──────────────────────────┘
                                 │ lee estado / llama acciones
                 ┌───────────────┴──────────────────────────┐
                 │  GameViewModel  (un solo objeto de estado)│
                 │   qué pantalla se ve, la carrera actual,  │
                 │   el partido en curso, la barra de carga  │
                 └───┬───────────────┬───────────────┬──────┘
                     │               │               │
        ┌────────────▼───┐   ┌───────▼───────┐   ┌───▼────────────┐
        │ engine/        │   │ data/         │   │ audio/         │
        │ reglas del     │   │ guardado y    │   │ música, efectos│
        │ juego (puras)  │   │ planteles     │   │ y vibración    │
        └───┬────────────┘   └───────────────┘   └────────────────┘
            │ usa
   ┌────────▼────────┐  ┌──────────┐  ┌──────────┐  ┌──────────┐
   │ model/  datos   │  │ ai/      │  │ scene/   │  │ world/   │
   │ (Career, Club…) │  │ director │  │ jugadas  │  │ ligas    │
   │                 │  │ y relato │  │ físicas  │  │ reales   │
   └─────────────────┘  └──────────┘  └──────────┘  └──────────┘
```

Regla de oro: **todo lo que decide algo del juego está en `engine/`, `ai/` y `scene/`, y es código puro de Kotlin**
(sin Android). Por eso se puede probar con tests de JVM. Las pantallas solo muestran y llaman a acciones del
`GameViewModel`.

## 2. Qué hay en cada carpeta

| Carpeta (`app/src/main/java/com/goalfromme/`) | Qué es | Archivos clave |
| --- | --- | --- |
| `model/` | Los datos que se guardan: la carrera, el jugador, los clubes, la liga, los contratos, las copas. Son `data class` serializables; no tienen lógica. | `Models.kt` (todo lo grande), `Squad.kt` (un jugador de un plantel), `Skills.kt`, `PlayStyle.kt` |
| `engine/` | Las reglas: qué pasa cada día, cada partido, cada temporada. Funciones puras: reciben una `Career` y devuelven otra nueva. | `CareerEngine.kt` (el día a día y el mercado), `MatchEngine.kt` (el partido minuto a minuto), `Progression.kt` (cuánto sube cada entrenamiento), `WorldGen.kt` (crear el mundo), `Competitions.kt` (copas), `Contracts.kt`, `Economy.kt`, `Shop.kt`, `Press.kt`, `Captaincy.kt`, `SquadMarket.kt`; para el modo DT, `DtEngine.kt` (plantel, entrenamientos, mercado, dirigencia), `DtMatchEngine.kt` (el partido con tácticas, cambios y decisiones), `Negotiation.kt` (negociar fichajes), `LeagueRules.kt` (reglas y plata de cada liga y club), `DtNews.kt` (la prensa sobre tu equipo como DT), `WorldNews.kt` (el diario de las dos historias: mercado, chismes, resultados), `Welcome.kt` (la bienvenida al abrir la partida: qué noticias no viste), `Headlines.kt` (las tapas del diario: títulos, ascensos, clasificaciones y clásicos), `LiveMatch.kt` (anotar un partido en curso para retomarlo después de cerrar el juego); `LifeEvents.kt` (decisiones de la vida personal cuyas consecuencias llegan días después y en silencio, y la imagen ante otros clubes), `Personality.kt` (la personalidad que arman los tonos de la prensa, en las dos historias, y su premio), `SeasonReviews.kt` (el resumen de fin de temporada: se arma al cerrar la liga y se completa al empezar la siguiente), `Bonus.kt` (los premios sorpresa: muchos chicos y alguno grande, por gol, asistencia, resultado y entrenamiento; la pantalla y el motor tiran el mismo dado), `TeamMorale.kt` (la moral del equipo del DT: cómo se calcula, qué la mueve y cuánto pesa en cancha); `BoardFeed.kt` es lo que el tablero necesita de cualquiera de los dos partidos |
| `world/` | Datos del mundo real: las 22 ligas con sus clubes (nombre, ciudad, estadio, colores, nivel) y cómo convertir un plantel de Promiedos en jugadores del juego. | `RealWorld.kt`, `RealWorldMore.kt`, `RealWorldLower.kt` (segundas divisiones), `RealWorldArLower.kt` (generado), `RealSquads.kt` |
| `ai/` | El "director" por reglas: elige el arco narrativo de cada partido, cuándo hay ocasiones y cómo se arma cada jugada. Y el narrador que escribe las frases del relato. | `AiDirector.kt`, `Narrator.kt` |
| `scene/` | La simulación física de una jugada (cinemática): pases, remates, atajadas, con paso fijo. | `SceneSim.kt`, `SceneSpec.kt` (la descripción de una jugada y su resultado) |
| `data/` | Lo que toca disco o red: guardar la partida, leer los planteles de la app y bajarlos de Internet. | `SaveStore.kt`, `SquadCatalog.kt`, `SquadFeed.kt` |
| `audio/` | Música, ambientes (menú, estadio, sala de prensa), efectos y vibración. | `GameAudio.kt`, `Haptics.kt`, `AvSync.kt` (el sonido sale unos milisegundos antes que su animación; no usa Android) |
| `notify/` | Avisos y recordatorios de la app. | `Notifier.kt`, `Reminders.kt`, `ReminderWorker.kt` |
| `i18n/` | Traducción al mostrar: el código está en español y `assets/i18n/en.tsv` tiene el inglés. | `I18n.kt` |
| `ui/` | Estilo y widgets comunes (colores, fuentes pixel, botones, `Text` que traduce solo). La bienvenida (premio del día y noticias), el aviso de partido a medias y la tapa del diario que entra girando. | `Theme.kt`, `I18nText.kt`, `LoadingOverlay.kt`, `WelcomeScreens.kt` |
| `ui/hub/` | Inicio (las dos partidas), creación del jugador, intro/tutorial, menú principal con sus pestañas, contratos, tienda, ajustes. | `TitleCreation.kt`, `IntroScreens.kt`, `HubScreen.kt`, `CareerScreens.kt`, `Settings.kt`, `SigningScene.kt` |
| `ui/match/` | Previa, partido en vivo (con el tablero de 22 jugadores), la cinemática de cada jugada, el resumen y la rueda de prensa. | `MatchScreens.kt`, `Board.kt`, `SceneScreen.kt`, `PressScreen.kt` |
| `ui/training/` | La pantalla de entrenamiento y los 21 minijuegos (3 por actividad). | `TrainingScreen.kt`, `TrainingGames.kt`, `TrainingMini*.kt` |
| `ui/dt/` | El modo DT: el menú (hoy, equipo con el once sobre la cancha, mercado, historia) y sus partidos (previa, partido con táctica/cambios/charla/decisiones, resumen); la mesa de negociación, el festejo de los títulos y el diario. | `DtHubScreen.kt`, `DtMatchScreens.kt`, `PlayerBits.kt` (dorsal, media, energía y el editor de táctica), `PlayerProfile.kt`, `NegotiationDialog.kt`, `TrophyScreens.kt` |
| `ui/pixel/` | El lienzo de baja resolución y los sprites (jugadores hechos de rectángulos, cancha, tribunas, clima). | `PixelScene.kt`, `PixelSprites.kt`, `PixelStage.kt`, `PixelDraw.kt` |

Fuera de `app/`:

| Ruta | Qué es |
| --- | --- |
| `app/src/main/assets/squads/*.json` | La "foto" de los planteles reales que trae la app (un archivo por liga). |
| `app/src/main/assets/i18n/en.tsv` | Traducciones `español<TAB>inglés`. |
| `app/src/main/res/raw/*.wav` | Sonidos y música, generados con `tools/make_sounds.py`, `tools/make_fx_sounds.ps1` y `tools/make_more_sounds.py` (premios, prensa, diario, firmas). |
| `app/src/debug/` | `SceneDebugActivity`: abre una jugada, un minijuego o un partido sin pasar por una carrera. Solo en builds debug. |
| `app/src/test/` | Tests de JVM (balance, guardado, copas, minijuegos, i18n…). |
| `tools/` | Scripts de Python: bajar planteles de Promiedos, generar sonidos, generar el icono. |
| `docs/` | Esta guía. |

## 3. El estado: una sola `Career`

Toda la partida es **un solo objeto inmutable**, `Career` (`model/Models.kt`): el jugador, los clubes, las ligas con
sus tablas y fixtures, el contrato, las copas, el diario, la memoria del director de IA… Nada se modifica "en el
lugar": cada acción recibe la `Career` actual y devuelve una copia con los cambios (`c.copy(...)`).

Eso tiene dos consecuencias prácticas:

- **Guardar es trivial**: se serializa ese objeto a JSON (`data/SaveStore.kt`) después de cada acción. Hay dos ranuras,
  `career.json` y `career2.json`, en el almacenamiento privado de la app.
- **Un partido a medias se guarda aparte** (`career.live.json`): los motores de partido son deterministas, así que no se
  guarda el motor sino cuántos minutos se jugaron y lo que hizo la persona (cada jugada, cambio, táctica, charla y
  decisión, ver `engine/LiveMatch.kt`). Al abrir la partida se rearma igual y se ofrece seguirlo o darlo por perdido 3-0.
- **Nada depende del azar del momento**: cada decisión usa `Random(seed xor día xor sal)`. La misma carrera y el mismo
  día dan siempre el mismo resultado, lo que hace reproducibles los tests.

El `GameViewModel` guarda la `Career` en una variable observable; cuando cambia, Compose vuelve a dibujar.

## 4. Flujos principales

### 4.1 Crear una partida nueva

Pantalla `ui/hub/TitleCreation.kt` → `GameViewModel.startCareer(input)`.

1. **El mundo** (`engine/WorldGen.newCareer`), en un hilo aparte mientras se ve la barra de carga:
   - Si elegiste "empezar de abajo": inventa 4 divisiones de 10 clubes con nombres, ciudades y colores al azar.
   - Si elegiste un club real: toma la liga de `world/RealWorld.kt` (clubes, ciudades, estadios, colores, nivel),
     pone debajo las divisiones reales que haya (Argentina: tres, de `RealWorldArLower.kt`; Brasil, Inglaterra,
     España, Alemania, Italia y Francia: la segunda, de `RealWorldLower.kt`), completa con inventadas y suma los
     "clubes invitados" de otras ligas que serán rivales en las copas continentales (`Competitions.guestClubs`).
   - Sortea tus estadísticas iniciales (todas bajas, a veces una destaca) y un techo oculto.
   - Arma el calendario de 18 fechas por división (`roundRobin`), el primer contrato (`Contracts.initial`) y las
     copas de la temporada si el club es real (`Competitions.setup`).
2. **Los planteles reales** (`GameViewModel.realSquads`), solo si hay clubes reales:
   - `data/SquadCatalog` lee la foto que trae la app (`assets/squads/*.json`) y la caché del teléfono
     (`squads_cache.json`), y se queda con lo más nuevo de cada club.
   - Si "Actualizar por Internet" está activado, `data/SquadFeed` (`SquadSync.refresh`) baja de Promiedos los
     clubes cuya copia tiene más de 6 horas: primero tu club y tu liga, de a 6 en paralelo, con tope de 25 s.
     Lo que llega reemplaza la copia y se guarda en la caché.
   - `world/RealSquads.assign` convierte cada plantel crudo (nombre, posición, nacimiento) en `SquadMember`
     del juego: el nivel se estima con la fuerza del club, la línea y la edad. Si un plantel no sirve (menos de
     14 jugadores o sin arquero) ese club sigue con jugadores inventados (`Roster.of` los genera a partir de la
     semilla del club).
3. Se guarda la `Career`, se muestra la ficha del jugador y el tutorial (`ui/hub/IntroScreens.kt`) y después el menú.

### 4.2 Un día normal (entrenar o descansar)

Pestaña HOY (`ui/hub/HubScreen.kt`) → `startTraining` abre el minijuego (`ui/training/`) → al terminar,
`finishTraining(score)` convierte el puntaje en nota A–D (`Grade.of`) → `CareerEngine.doActivity`:

1. `Progression.train` calcula cuánto sube la estadística principal y la secundaria. Multiplica muchos factores
   chicos: intensidad, nota, edad, cuán alta ya está la estadística, el techo oculto, cuántas veces repetiste lo
   mismo esta semana, la energía, la categoría del club, lo comprado en la tienda. Una sesión mueve décimas.
2. Resta energía y, si entrenaste muy cansado, puede lesionarte.
3. `advanceDay`: suma un día, envejece, recupera energía nocturna, cobra el sueldo si es día de pago, abre el
   mercado de invierno en el día 63, cierra la temporada en el día 126 y empieza otra en el 140. Con 7 % de
   probabilidad aparece un pequeño evento (cumpleaños, consejo de un veterano, una radio…).

### 4.3 Un partido (domingo, o copa entre semana)

`goToMatch` → `CareerEngine.scriptToday` → `AiDirector.scriptMatch` arma el **guion** del partido: rival, clima,
hora, estado de la cancha, árbitro, público, el arco narrativo (debut, clásico, ojeador, revancha, ultimátum…), si
sales de titular (según tu media frente al club, la confianza del DT y tu forma) y en qué minutos tendrás ocasiones.
Guarda una "huella" del guion para no repetirlo nunca en la carrera.

Durante el partido (`ui/match/MatchScreens.kt`):

- `MatchEngine.tick()` avanza un minuto: goles del equipo y del rival (según la calidad de ambos), tus jugadas
  pasivas (pases, regates, quites, que suman o restan nota), tarjetas, lesiones, cambios.
- El tablero (`ui/match/Board.kt`, `BoardSim`) solo es visual: 22 jugadores que acompañan lo que dice el motor.
- Cuando llega un minuto con ocasión, `AiDirector.buildScene` elige el tipo de jugada (según tu posición, el estilo
  del rival, el marcador y lo que ya viste) y arma los actores. `SceneSim` (`scene/`) la simula físicamente, y
  `ui/match/SceneScreen.kt` la dibuja. El resultado (gol, atajada, pase cortado…) vuelve al `MatchEngine`
  con `applyScene`.
- Al final, `finishReport` arma el `MatchReport` (nota, minutos, goles, cada jugada explicada) y
  `CareerEngine.applyMatch` lo aplica a la carrera: tabla de la liga (los otros partidos se simulan con
  `simScore`), estadísticas, ánimo, confianza del DT, fama, primas, hitos del diario, cinta de capitán, y avanza
  el día. En copa, `resolveCup` decide si pasas de ronda (empate = penales).
- La rueda de prensa (`engine/Press.kt`) es opcional: tres preguntas que dependen de lo que pasó y mueven fama,
  ánimo y confianza.

### 4.4 Fin de temporada y mercado

En el día 126 (`closeSeason`): posición final, diario, y se generan las ofertas (`generateOffers`): renovación si
vence el contrato, cesión si el club es muy grande para ti y no juegas, ofertas de otros clubes si rendiste bien.
En el día 140 (`startNewSeason`): ascensos y descensos (`promotionSlots`: uno por división en el mundo inventado;
en una liga real, la primera solo tiene descensos si debajo está su segunda real: 2 en Argentina, Alemania y Francia,
3 en Inglaterra, España e Italia, 4 en Brasil), los clubes se
mueven un poco de nivel, nuevos calendarios, vuelta de cesiones, prórroga si no firmaste nada, el mercado de los
demás planteles (`SquadMarket.offseason`: edad, retiros, pases, cesiones, canteras), apodo del público desde la
temporada 4 y las copas del año según cómo terminaste.

A mitad de temporada (día 63, `midSeasonMarket`) el club puede rescindirte, cederte o pueden llegar ofertas.

### 4.5 La historia del DT

La misma `Career` sirve para las dos historias: `mode` dice cuál es, y `Career.dt` (`ManagerState`) guarda lo que solo
tiene el DT: el plantel (`DtPlayer`, con energía, ánimo, lesiones y amarillas), los once titulares, la táctica
(formación, mentalidad, presión y, si la armaste en la pizarra, `Tactics.spots`), la confianza de la dirigencia, el ánimo de la hinchada, la cohesión, el objetivo de la
temporada y el presupuesto de fichajes. `MainActivity` elige las pantallas de `ui/dt/` cuando `career.isManager`.

- **Crear**: en la creación se elige Jugador o Director técnico antes que nada. El DT elige su filosofía (ataque total,
  equilibrio, orden y contra, cantera), su ropa y su club. `WorldGen.newCareer` arma el mundo igual que siempre y
  `DtEngine.start` construye el plantel a partir del club (el real si llegó de Promiedos; se vuelve a llamar en
  `GameViewModel.startCareer` cuando llegan los planteles reales).
- **Un día**: `DtEngine.doPlan` aplica el plan de entrenamiento elegido (ataque, defensa, físico, táctica,
  regenerativo) a todo el plantel: pequeñas subidas de nivel por línea (los jóvenes más), energía, cohesión. Después
  `DtEngine.advanceDay`: noche (energía, lesiones), sueldo, revisión de mitad de temporada, cierre y arranque de temporada.
- **Un partido**: `DtMatchEngine` simula once contra once minuto a minuto. La fuerza de tu equipo sale de los niveles
  efectivos de los titulares (con cansancio y ánimo), la formación, la mentalidad, la presión, la cohesión y la
  filosofía (`DtEngine.strength`). En vivo se puede cambiar la táctica (se asimila en unos minutos), hacer hasta 5
  cambios, elegir la charla del entretiempo y resolver "decisiones del banco" (el partido se detiene y se elige entre
  dos o tres opciones con efectos temporales). `DtEngine.applyMatch` lleva el resultado a la tabla/copa con los mismos
  ayudantes que el jugador (`CareerEngine.recordRound`, `resolveCup`), actualiza el plantel, la confianza de la
  dirigencia (según los puntos sacados contra los esperados, `DtEngine.expectedPoints`) y el prestigio del DT.
- **Temporada**: `closeSeason` evalúa el objetivo (confianza, ofertas, despido por debajo de 20);
  `startNewSeason` usa `CareerEngine.rolloverWorld` (compartido) para ascensos, descensos y calendarios, mueve los demás
  planteles con `SquadMarket.offseason(keep = tu club)` y envejece/retira/sube juveniles en el tuyo.
- **Mercado y cuerpo técnico**: `DtEngine.market` arma una lista determinista por ventana (primera semana, mitad de
  temporada, pretemporada) con jugadores de otros clubes (con su país, `Geo.nationality`); se vende al 60 %.
  El cuerpo técnico (`DtEngine.STAFF`) se paga con el sueldo del DT y se guarda en `Career.owned`.
- **Negociación** (`engine/Negotiation.kt`): fichar es presentar una `Proposal` (pase al club, sueldo, años, prima,
  rol). `Negotiation.offer` evalúa dos mesas: el club (cuánto ofreces respecto de lo que pide, `clubMinRatio`) y el
  jugador (una base de `playerFactors`: tamaño de los clubes, continente, liga, tu prestigio, la tabla; más
  `proposalFactors` por la oferta). Si ambos dicen que sí, `DtEngine.sign` cierra; si no, la charla queda en
  `ManagerState.talks` (`Talk`: ronda, temperaturas, respuesta, pretensiones que suben) y a la tercera cortan. Las
  charlas valen solo para la ventana en curso (`talksWindow`). `Negotiation.blocker` revisa antes las reglas de la liga.
- **Reglas y plata** (`engine/LeagueRules.kt`): `LeagueRulesBook.forClub` da las reglas de la liga del club
  (`squadMax`, `maxForeign` y si cuenta por continente, multiplicadores de masa salarial y tope de gasto);
  `ClubFinance` calcula el presupuesto (`budget`: valor del once × tamaño dentro de la liga × lo que mueve la liga),
  la masa salarial máxima (`wageCap`; en la MLS es la misma para todos), el tope de gasto (`spendCap`) y el premio
  por título (`prizeFor`). Cada `DtPlayer` lleva `country`, `wage` y `contractEnd`; `DtEngine.migrate` los completa
  en partidas viejas. `ManagerState.spentThisSeason` acumula lo gastado.
- **Títulos** (`DtEngine.addTrophy`): una copa (`resolveCup` deja `champion`), la liga (`closeSeason`), un torneo
  corto (`CareerEngine.torneoChampion`) o el ascenso (`startNewSeason`) agregan un `Trophy` a `ManagerState.trophies`,
  lo dejan en `pendingTrophy` para que `ui/dt/TrophyScreens.kt` lo festeje encima del menú (y `dismissTrophy` lo
  apague), y suman el premio al presupuesto.
- **Prensa** (`engine/DtNews.kt`): titulares sobre tu equipo (resultados, mercado, rumores, títulos, dirigencia) que
  van al diario común `Career.news` con `WorldNews.push`. `DtEngine.migrate` muda ahí las notas de `ManagerState.news`
  de partidas viejas. Los dibuja `ui/NewsScreen.kt`.
- **Táctica**: `TacticsEditor` (`ui/dt/PlayerBits.kt`) se usa en EQUIPO > Táctica y en el partido; cada opción muestra
  cuánto cambia el ataque y la defensa (`DtEngine.strengthWith`, `DtMatchEngine.previewStrength`). Cambiar la formación
  no desarma el once (`DtEngine.refitStarters`). Las formaciones (`Formation`) se definen por sus filas ("4-2-3-1") y
  `Tactics.slots()` dice dónde va cada titular. La pizarra (`TacticsBoard`) guarda una táctica propia con
  `DtEngine.setLayout`: cada jugador de campo con su lugar; la altura decide la línea (`Spot.line`). Cada opción muestra
  también la energía que gasta por partido (`DtEngine.matchEnergyCost`) y el entrenamiento, con cuánta amanecen
  (`DtEngine.energyTomorrow`). En el partido se pueden hacer varios cambios juntos (`substituteAll`).
- **Tablas**: `tableZones` (`ui/hub/HubScreen.kt`) pinta cada tabla con colores suaves: copas (`Competitions.zones`),
  campeón, ascenso, descenso y quién pasa de grupo, con su leyenda abajo.
- **Ficha de jugador**: `PlayerCards.of(nombre, línea, edad, nivel)` deriva estrellas globales, potencial, estilo,
  rasgos y atributos de forma determinista (del nombre); la dibuja `ui/dt/PlayerProfile.kt`. No se guarda nada.
- **Misiones y logros** se filtran por modo (`MissionDef.modes`, `Achievement.modes`).

## 5. Decisiones de diseño que conviene conocer

- **El idioma no toca la lógica.** Todo texto se escribe en español; `ui/I18nText.kt` reemplaza al `Text` de
  Material y traduce al dibujar con `I18n.tr`. Los textos con datos usan plantillas `{0}` en `en.tsv`.
  Si agregas un texto nuevo, escríbelo en español y suma su línea al `.tsv`.
- **El director de IA no es un modelo de lenguaje.** Son reglas con pesos y memoria (`Career.ledger`,
  `rivalNotes`, `habits`). No usa Internet.
- **Los niveles de los jugadores reales son estimados.** Ninguna fuente gratuita publica valoraciones; se derivan
  de la fuerza del club, la línea y la edad (`RealSquads.skillOf`). Los nombres sí son reales.
- **Dibujo pixel-art barato.** Todo se dibuja en un bitmap de ~190 px de ancho y se agranda sin suavizar
  (`ui/pixel/PixelDraw.kt`), así el teléfono dibuja pocos píxeles por cuadro.
- **Los sonidos son generados.** `tools/make_sounds.py` (y sus hermanos en `tools/`) sintetizan los WAV; no hay samples de terceros ni voces: los murmullos son ruido con forma de habla.
- **Primero suena, después se ve.** Los efectos visuales (destellos, sacudidas, partículas, carteles) arrancan `AvSync.LEAD_S` después de su sonido: lo hace solo `Fx` en las pantallas y `SceneSim.impact` en la jugada.

## 6. Dónde tocar para…

| Quiero… | Archivo |
| --- | --- |
| Cambiar cuánto sube un entrenamiento | `engine/Progression.kt` (`BASE_GAIN`, `ageFactor`, `levelFactor`) |
| Cambiar la probabilidad de ser titular | `ai/AiDirector.kt` (`selectionScore`, `pStart`) |
| Agregar un tipo de jugada | `scene/SceneSpec.kt` (`SceneType`), `ai/AiDirector.kt` (`pickType`, `layout`), `scene/SceneSim.kt` |
| Agregar o corregir un club real | `world/RealWorld.kt` o `world/RealWorldMore.kt` (una línea por club) |
| Cambiar sueldos o precios | `engine/Economy.kt`, `engine/Contracts.kt`, `engine/Shop.kt` |
| Agregar una copa | `engine/Competitions.kt` (`BY_LEAGUE`) |
| Agregar una pregunta de prensa | `engine/Press.kt` |
| Agregar un minijuego | `ui/training/TrainingMini*.kt` (base `Mini`) y `TrainingVariants` |
| Agregar una decisión del banco (modo DT) | `engine/DtMatchEngine.kt` (`maybeDecision` y `decide`) |
| Cambiar cuánto rinde un plan de entrenamiento del DT o el objetivo | `engine/DtEngine.kt` (`doPlan`, `objectiveFor`) |
| Cambiar el presupuesto, la masa salarial o el tope de gasto de los clubes (modo DT) | `engine/LeagueRules.kt` (`ClubFinance`) |
| Cambiar las reglas de una liga (plantel, extranjeros) o agregar una liga nueva a las reglas | `engine/LeagueRules.kt` (`LeagueRulesBook.RULES`) |
| Cambiar cómo se negocia un fichaje (qué pesa, cuántos intentos) | `engine/Negotiation.kt` (`playerFactors`, `proposalFactors`, `MAX_ROUNDS`) |
| Agregar un titular de la prensa del DT | `engine/DtNews.kt` |
| Agregar un chisme, un rumor o una nota del mercado (las dos historias) | `engine/WorldNews.kt` |
| Agregar algo al cuerpo técnico del DT | `engine/DtEngine.kt` (`STAFF`) |
| Cambiar las estrellas, estilos o rasgos de la ficha de jugador (modo DT) | `engine/PlayerCard.kt` (`PlayerCards`) |
| Cambiar colores o fuentes | `ui/Theme.kt` (`C`, `T`) |
| Agregar un texto en inglés | `assets/i18n/en.tsv` |

## 7. Cómo verificar que no rompí nada

```bash
./gradlew :app:compileDebugKotlin :app:compileDebugUnitTestKotlin   # compila app, debug y tests
./gradlew :app:testDebugUnitTest                                     # corre los tests
./gradlew installDebug                                               # instala en el emulador o celular
```

Los tests cubren el balance del progreso, que ningún partido se repite, que la partida guardada se recupera igual,
las ligas y copas reales, la cinta de capitán, los minijuegos "a ciegas", las plantillas de traducción y la historia
del DT (`DtModeTest`: una temporada entera con partidos, el mercado, el despido y que las partidas viejas sigan cargando).
