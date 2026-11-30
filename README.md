# Goal From Me

Juego de fútbol para Android con un solo modo: tu historia. Creas a un chico de 16 años, lo entrenas día a día
con minijuegos y lo ves jugar. **En los partidos tu jugador juega solo, hasta que llega una ocasión**: ahí la jugada
se detiene y le pide un gesto a tu dedo (pegarle a tiempo, la fuerza justa del pase, dibujar la gambeta, tocar rápido
para correr). Esos gestos **son la esencia del juego y no se pueden saltar ni apagar**. Sus estadísticas siguen mandando: un gesto
bien hecho mejora la jugada y uno mal hecho la empeora (ver «Gestos en las jugadas»).

## Cómo se juega

- **Cada día eliges qué hacer**: entrenar algo (intensidad suave, normal o intensa) o descansar. Eso avanza un día.
- **Cada entrenamiento es un minijuego** y tu **nota (A, B, C o D)** decide cuánto mejora la estadística.
  El juego se vuelve más difícil y variado a medida que esa estadística sube (ver más abajo).
- **El domingo hay partido.** El reloj corre solo (x1, x2, x4) y el relato cuenta cada jugada de tu jugador.
- **Cuando hay una ocasión**, la pantalla cambia a una cinemática en pixel-art. Tu jugador decide y corre solo; en los momentos
  clave la jugada se congela y te pide un gesto (ver «Gestos en las jugadas»).
  Al terminar, el juego te dice qué estadística lo decidió y cómo te salió cada toque: «Definición 47: se fue a 1,3 m del palo».
- **Después del partido** ves tu nota y todas tus jugadas, y puedes ir a una **rueda de prensa opcional**
  que mueve tu fama.
- **Personalización**: pinta, botines, festejo (13 para elegir, con prueba en vivo; se ven cuando anotas tú), número y rasgos, que se ganan al subir la media.
- **Cinta de capitán**: no se elige. El club te la da por experiencia (partidos en el club), confianza del DT, edad, media frente al plantel y nota reciente; si te vas o te prestan, se queda, y si el DT deja de confiar, te la saca (`engine/Captaincy.kt`). En Jugador se ve qué falta para ganártela.
- **Clubes reales**: al crear el jugador puedes empezar de abajo (clubes ficticios) o fichar por un club real de
  primera división: eliges continente, liga y club, con su camiseta, ciudad y estadio. Hay 10 ligas: Liga Profesional
  (Argentina), Brasileirão, Premier League, LaLiga, Bundesliga, Serie A, Ligue 1, Primeira Liga, Liga MX y Saudi Pro
  League. Los datos están en `world/RealWorld.kt` (plantillas 2025/26; los niveles son aproximados y se editan ahí).
  Los planteles son reales (ver «Planteles reales»), salvo en 8 ligas donde no hay fuente gratuita. En una liga real nadie sube ni baja de la primera; las ofertas llegan de clubes
  de esa liga.
- **Tablero**: durante el partido ves a los 22 jugadores moverse (líneas que suben y bajan, pases, presión, remates).
  Cuando llega una ocasión, todos corren a donde esa jugada empieza y recién ahí se corta a la cinemática, que arranca
  con los mismos puestos. Al terminar, el tablero sigue desde donde quedó la jugada.
- **Habilidades**: al llegar a cierta estadística se desbloquean movimientos especiales (pestaña Jugador > Habilidades: una grilla de casillas chicas; al tocar una se ve su detalle abajo): pisada y
  elástico/caño (regate 50/58/70), taco y rabona (pase 52/70), vaselina, volea y chilena (definición 54/62/70),
  palomita (físico 60), barrida limpia (marca 54) y dos pasivas (cambio de ritmo, pase quirúrgico). Salen solos en las
  jugadas, con su animación, y suman a la nota. Están en `model/Skills.kt`.
- **Pases claros**: un pase mío solo cuenta como bueno si llega a un compañero; si lo corta un rival o se va largo, cuenta
  como malo. En la cinemática un cartelito marca al receptor, al que corta y al goleador.

### Gestos en las jugadas

En las ocasiones la jugada se **congela** en el momento clave y te pide un gesto. Cada gesto termina en una nota de 0 a 1 que
achica o agranda el error que ya salía de las estadísticas; al resolverse aparece el veredicto («¡PERFECTO!», «¡CORTO!», «¡TE LEYÓ!»…) y
en la tarjeta del resultado queda anotado cómo te salió cada toque.

| Gesto | Cuándo | Qué hay que hacer | Si sale bien / mal |
| --- | --- | --- | --- |
| **Timing** (barra) | Todo remate con el pie: ocasiones, tiro libre, penal | Tocar cuando el cursor pasa por la zona verde | Achica el error y da potencia / lo agranda: remate desviado, flojo o por encima |
| **Timing** (aro) | Salto en el córner (a favor y en contra), barrida del contragolpe | Tocar cuando el aro se cierra sobre el círculo | Más chances de ganar el salto o el quite (un salto clavado deja lucir la chilena, la volea o la palomita) / menos, y la barrida tarde termina en falta |
| **Mantener** | Pase largo, pase filtrado, centro atrás | Mantener apretado para cargar la fuerza y soltar en la zona | Pase a los pies / corto (te lo cortan) o largo (se va más allá del compañero) |
| **Trazar** | Cuando un rival te sale a quitar la pelota | Seguir con el dedo la guía punteada, en el sentido de la flecha: la pisada (círculo), el caño (raya hacia abajo) y el elástico (una Z). Sin habilidad desbloqueada, una pasada de dedo simple | Sale la gambeta (se ve la habilidad y suma a la nota) / «te leyó» y casi seguro te la quitan |
| **Machacar** | Mano a mano, contragolpe rival, centro desde la banda | Tocar la pantalla lo más rápido posible mientras corres (no frena la jugada) | Corres hasta un 23 % más rápido / un 7 % más lento si no tocas |
| **Apuntar** | Penal | Tocar la parte del arco donde quieres patear (antes del remate a tiempo) | Es tu elección contra el arquero, que aprende de tus hábitos |

Las estadísticas siguen decidiendo: **el ancho de la zona verde, la tolerancia del trazo y los toques por segundo que se piden salen de
la estadística que corresponde** (definición, físico, pase, regate, velocidad, marca), y la dificultad (velocidad del cursor, tiempo
para dibujar) sube con la tensión del partido, el poco temple y un rival encima. Con una nota media se rinde igual o algo mejor que sin
gestos; para salir peor parado hay que hacerlo mal de verdad.

- **Siempre se juegan**: no hay interruptor en Ajustes y «Saltar ››» solo salta la presentación y el festejo, nunca la jugada. Lo único que
  las resuelve solas (con las estadísticas, como antes) es el código de pruebas (`SceneSim.runToEnd`) y la pantalla de depuración con avance.
- **Se siente**: cada toque chispea y suena; el cursor deja estela, la zona buena brilla y unas flechas la señalan; al correr aparecen líneas
  de velocidad y, con buen ritmo, llamas. El veredicto entra con rebote y, según la nota, hay destello, sacudida de pantalla, partículas,
  sonido y vibración propios (un «¡PERFECTO!» es una fiesta; un fallo, un golpe). Si clavas todos los gestos de una jugada: «¡JUGADA
  PERFECTA!». Un gol se festeja con papelitos en la tarjeta del resultado.
- **Lo perfecto no resta**: si el gesto decisivo de la jugada (el remate, el pase, el quite) sale «¡PERFECTO!», o clavas todos, y la jugada igual
  sale mal (el arquero la saca, el rival tiene suerte), la nota de esa jugada queda en cero en vez de bajar, y la tarjeta lo dice
  (`TouchNote.flawless`, aplicado en `SceneSim.finish`). Jugar flojo y fallar sigue restando.
- **Dónde está**: la lógica de cada gesto en `scene/Interaction.kt` (sin dependencias de Android); los puntos donde `SceneSim` los pide
  (`launchShot`, `launchPass`, `checkTackles`, `crossArrives`, `recoveryLogic`, `strikeDeadBall`); el dibujo, los efectos y los dedos en
  `ui/TouchLayer.kt` y `ui/Fx.kt`.
  Todos los números para equilibrar (cuánto pesa la nota, umbrales de la gambeta, velocidad al correr) están en `TouchTuning`.

### Sonido y relato

- **Música** del menú en todas las pantallas, **ambiente de estadio** durante el partido, y efectos: clic en cada botón,
  pase, remate, palo, atajada, hinchada de gol, suspiro, silbatos de inicio, entretiempo y final.
- **Sin relato con voz**: hubo un relator hablado (voz del teléfono y voz neuronal de Google Cloud) y se sacó; el partido se cuenta
  solo con texto. Al abrir la app se borran sus ajustes viejos, la clave de Google Cloud que se hubiera guardado y su caché.
- **Relato en pantalla**: todo en el mismo color; sólo se resalta (fondo y barra lateral) lo que hace tu personaje: tu gol, tu
  asistencia, tus jugadas, tu cambio, tus tarjetas.
- **Ajustes** (la tuerca del título y del menú): idioma y volumen de música y de efectos. También están ahí los planteles reales y las notificaciones.
- Al terminar el partido el árbitro corre a la pelota, pita con el brazo en alto y el tablero queda quieto.
- Los sonidos y la música son propios y se generan con `python3 tools/make_sounds.py` (necesita numpy); escribe los
  WAV en `app/src/main/res/raw/`. Las notas, el tempo y cada efecto se editan en ese script. Los efectos de los gestos y los minijuegos
  (toque, acierto, perfecto, fallo, silbido, racha y cuenta regresiva) salen de `tools/make_fx_sounds.ps1`, que hace lo mismo sin Python:
  `powershell -ExecutionPolicy Bypass -File tools/make_fx_sounds.ps1`.

### Minijuegos de entrenamiento

| Entrenamiento | Minijuego | Qué se vuelve más difícil |
| --- | --- | --- |
| Definición | Patear cuando la mira cruza el círculo verde (6 tiros) | Mira más rápida, círculo más chico, arquero desde el nivel bajo |
| Pase | Tocar al compañero iluminado antes de que se cierre el aro (12 pases) | Menos tiempo, compañeros marcados, rivales (hasta 3) que cortan la línea |
| Regate | Esquivar conos y rivales cambiando de carril | 4 a 5 carriles, más velocidad, filas con dos obstáculos, marcadores que se mueven |
| Velocidad | Reaccionar a la señal y alternar IZQ/DER | Hasta 34 pasos en 5,5 segundos |
| Marca | Quitar la pelota cuando el atacante cruza la zona (8 duelos) | Zona más chica y móvil, atacante que cambia de ritmo |
| Gimnasio | Tocar al ritmo de cada repetición (14 reps) | Ritmo más rápido e irregular |
| Video y táctica | Repetir la secuencia que se ilumina en la pizarra (4 rondas) | Secuencias de hasta 9, más jugadores, dos rondas al revés |

**Cómo se ven** (`ui/MiniArt.kt`): en los 21 juegos el que juega es **el jugador que creaste** (su pelo, su piel, sus botines y la camiseta de su club),
con las mismas poses que en las jugadas (correr, patear, saltar, agacharse, barrer, estirarse) y compañeros y rivales con camiseta. Los escenarios son de verdad:
el arco visto desde atrás del que patea, con tribuna, vallas publicitarias, red y área (Definición, Penales, Blancos); la cancha del partido vista desde arriba, con
su círculo central (pases, marca, cadena, mira); el césped que corre al ritmo del regate y los conos de entrenamiento; la pista de atletismo con vallas
(Vallas, Arranques) y de frente (Velocidad); el gimnasio con barra y discos (Gimnasio, Pulso, Tabata); y la pizarra de la sala de video (Video, Libre, ¿Qué cambió?).
Los jugadores y el césped salen del mismo motor del partido (`PixelSprites`, `PixelStage`); los escenarios fijos se pintan una vez en un bitmap y después solo se copian.

**Más difícil**: los juegos se subieron de nivel (más rondas, ventanas más cortas, rivales y trampas desde antes, objetivos más rápidos) y `TrainingHardTest` cuida
que no se pasen de vueltas: un robot que juega perfecto tiene que llegar a la A en todos los niveles de cada juego, y uno que juega flojo o a lo loco no.

**Cómo se sienten** (`ui/Fx.kt` en **modo calmo**, los mismos efectos en los 21 juegos): empiezan con una cuenta regresiva corta **3-2-1-¡YA!** (poco más de un
segundo; el reloj y los toques esperan, y un toque la salta); cada acierto y cada fallo dan un chispazo chico, un texto corto (verde si salió bien, rojo si no), sonido y vibración.
Para no cargar la pantalla mientras se juega, el entrenamiento **no** tiene carteles de racha, papelitos, destellos de color ni sacudidas: la racha se
sigue contando y el acierto suena más agudo cuanto más seguido, pero no se anuncia. Al terminar suena el silbato y «¡FIN!», y la nota entra con un
solo asentamiento suave y su sonido (sin fiesta). Con dos dedos cuentan todos los toques (los juegos de tocar rápido ya no pierden toques) y el
botón atrás no cierra la app en pleno juego. La versión completa (rachas, papelitos, destellos, sacudidas) sigue en los gestos del partido y en la
tarjeta de resultado de cada jugada: `Fx(calm = false)`.

La dificultad sale de la estadística principal que se entrena (`trainingDifficulty` en `ui/training/TrainingScreen.kt`).
La nota multiplica lo que sube la estadística: **A ×1,35 · B ×1,1 · C ×0,8 · D ×0,5**. También se puede
«simular» la sesión (nota C). Descansar no tiene minijuego.

### Metas: logros, recompensa diaria y misiones

La pestaña **METAS** del menú junta tres cosas pensadas para que den ganas de volver (`ui/GoalsScreen.kt`):

- **Recompensa diaria** (`engine/Rewards.kt`): una vez por día *real* (el calendario del teléfono, no los días del juego) se cobra
  dinero. Cobrar días seguidos sube el premio durante 7 días (×1, ×1,2, ×1,5, ×2, ×2,5, ×3 y ×5 el séptimo); si te saltas un día,
  la racha vuelve a empezar. El monto escala con la raíz de tu sueldo (`Economy.priceScale`), así que sirve
  tanto con un club chico como con uno grande. Se retoca en `Rewards.STREAK_MULT` y `Rewards.DAILY_BASE`.
- **Misiones del día**: tres por día, una de entrenamiento, una de calendario y una de partidos, sorteadas del `Rewards.POOL`.
  Miden lo que pasa *desde que se asignaron* (contra los contadores de `engine/Metrics.kt`) y se cobran al completarlas.
- **Logros** (`engine/Achievements.kt`): 55 logros (905 puntos). Al conseguir uno baja un aviso arriba de la pantalla. Se calculan solos
  a partir de la carrera y de los contadores (`Career.counters`: victorias, notas A, títulos, fichajes…), así que una partida guardada
  vieja reconoce al abrirse los que ya había cumplido (los que dependen de contadores nuevos arrancan en cero).

Todo se guarda en la partida (`Career.achievements`, `Career.counters`, `Career.board`) y cada ranura tiene lo suyo.

**Vincular los logros con Google Play Games**: cada logro tiene un id estable y la lista para cargarlos en Play Console está en
[`docs/logros.md`](docs/logros.md). Cuando existan, se pegan los ids en `PlayGames.PLAY_IDS` (`data/PlayGames.kt`) y se conecta el
SDK escribiendo un `AchievementSink`; el juego ya llama a `PlayGames.sync` cada vez que cambia la partida. Hoy no hace nada.

### El diario

Las noticias las escribe el propio juego con lo que pasa en la partida, en las dos historias (jugador y DT). No usan Internet.
Una tarjeta en la pestaña **HOY** muestra los últimos titulares y lleva a **El diario** (`ui/NewsScreen.kt`), con filtros (mercado,
chismes y rumores, partidos, tu club). Cada nota trae un dibujito en pixel art con los colores del club.

- **Qué cuenta** (`engine/WorldNews.kt`): los pases, préstamos y retiros de los demás clubes (en la pretemporada y en el mercado de
  invierno, `SquadMarket.offseason` y `SquadMarket.winter`), las goleadas y batacazos de cada fecha, el resumen de los lunes, chismes y
  rumores de vestuario de los clubes de tu liga y lo tuyo (tus goles, tus pases y cesiones). El DT suma lo de `engine/DtNews.kt`.
- Las notas se guardan en `Career.news` (las últimas 60). El azar sale de la semilla de la partida: la misma partida escribe las mismas notas.
- Los clubes inventados guardan su plantel la primera vez que hay mercado (`SquadMarket.ensureSquads`), así también se mueven y salen en el diario.

### Notificaciones (opcionales)

En **Ajustes > Notificaciones** hay dos interruptores, **Recompensa diaria** y **Misiones**, y **los dos vienen apagados**. En Android 13 o
más nuevo el permiso del sistema recién se pide al encender uno. Usan WorkManager (`notify/Notifier.kt`, `notify/ReminderWorker.kt`):

- Al cerrar el juego se programa el próximo aviso: esta tarde (19:00 la recompensa, 17:00 las misiones) si queda algo sin cobrar, o
  mañana (10:00 y 12:00) cuando hay premio y misiones nuevas. Al llegar la hora no se avisa si ya cobraste todo o si el juego está abierto.
- Si el jugador ignora 3 avisos seguidos, se deja de insistir hasta que vuelva a abrir el juego.
- Los textos se muestran en el idioma elegido en el juego. Las horas están en `Reminders` (`notify/Reminders.kt`).

### Rueda de prensa y fama

Tras cada partido se puede ir a la rueda de prensa (opcional). Son 3 preguntas que dependen de lo que pasó
(resultado, goles, mala tarde, tarjeta, rival que te marcó, clásico, rumores de fichaje…). Cada pregunta tiene
3 respuestas con un tono visible (humilde, sincero, polémico, arrogante, gracioso, evasivo) que mueven:

- **Fama** (`Career.reputation`, 0–100): influye en los ojeadores y en las ofertas de fichaje.
- **Ánimo** del jugador y **confianza del DT**.

Las respuestas picantes pueden salir mal; tu **temple** baja esa probabilidad. La fama tiene nombre
(de «Desconocido» a «Leyenda viva») y se ve en la pestaña Jugador.

### Modo DT

Al crear una historia se elige **Jugador** o **Director técnico**. Como DT no hay estadísticas propias ni minijuegos:
lo que cuenta es el plantel, la táctica y lo que decides.

- **Crear**: filosofía (ataque total, equilibrio, orden y contra, cantera), ropa (traje, buzo, campera) y club: uno chico
  de la liga amateur inventada o un club real con su plantel de verdad (se bajan los planteles actuales igual que en la
  historia del jugador). La dirigencia te da un objetivo según el tamaño del club y un presupuesto de fichajes.
- **HOY**: el plan de entrenamiento del plantel (ataque, defensa, físico, táctica o regenerativo). Cada plan mejora de a
  poco a los jugadores de su línea y gasta energía; repetirlo en la semana rinde menos. Tres barras: dirigencia,
  hinchada y cohesión.
- **EQUIPO**: el once sobre la cancha (tocas un titular y después al suplente que entra; «Auto» arma el mejor), la
  formación (13 dibujos, o uno propio armado en la pizarra arrastrando a cada jugador), la mentalidad y la presión, con
  el ataque, la defensa y la energía por partido de cada opción. También el plantel completo
  (nivel, edad, energía, lesiones, amarillas) y tu ficha de DT con el contrato y el cuerpo técnico.
- **Partidos**: ves el tablero y el relato; desde el banco cambias la táctica (el equipo tarda unos minutos en
  asimilarla), haces hasta 5 cambios, eliges la charla del entretiempo (calma, motivar, sacudir el vestuario) y en
  los momentos clave el partido se detiene para que decidas (cerrar las bandas, todo al ataque, cinco atrás, perder
  tiempo, cambiar a un jugador fundido…). Al final, una nota de DT según los puntos que se esperaban de tu equipo.
- **MERCADO**: ventanas la primera semana, dos semanas a mitad de temporada y en la pretemporada. Se vende al 60 %
  y una vez por ventana se sube un juvenil gratis. El cuerpo técnico (preparador físico, analista, ojeador, psicólogo,
  curso de táctica, entrenador de arqueros) se paga con tu sueldo.
- **Negociar un fichaje**: fichar es sentarse a la mesa. Le ofreces al club dueño del pase un precio (80 % a 110 % de
  lo que pide) y al jugador un sueldo, años de contrato, una prima de firma y un rol (titular, rotación, suplente).
  Cada uno contesta con su temperatura (frío, tibio, caliente, acepta) y tienes tres propuestas por ventana; después
  cortan hasta la próxima. Pesa de dónde vienes: un jugador de otro continente que no conoce tu club pide mucho más;
  volver a su país, un club más grande, una liga que paga mejor o un DT con nombre lo convencen. Con ojeador ves esos
  factores antes de ofrecer. Al firmar, su sueldo entra en la masa salarial del club.
- **Presupuestos y reglas de la liga**: cada club tiene un presupuesto de fichajes que sale de lo que vale su plantel,
  de su tamaño dentro de la liga y de cuánto mueve esa liga (un gigante inglés tiene cientos de veces más que un club
  chico de Colombia), más un premio por cada título. Cada liga pone sus reglas, que se ven en MERCADO: cuántos
  jugadores se inscriben, cuántos extranjeros (en Europa cuentan los de fuera del continente), la masa salarial que
  permite (igual para todos en la MLS) y el tope de gasto de la temporada. Todo el dinero del juego es en dólares (US$).
- **Festejos y vitrina**: ganar una copa, la liga, un torneo corto (Apertura/Clausura) o el ascenso se festeja en
  pantalla (papelitos, la copa, tu DT con la camiseta del club), el club cobra un premio para fichar y el título queda
  en la vitrina de HISTORIA.
- **La prensa**: lo que pasa con tu equipo (resultados, fichajes, rumores de despido, títulos) sale en El diario, junto
  con el mercado, los chismes y los resultados del resto de la liga.
- **Ficha de jugador**: al tocar a cualquier jugador (del mercado, del plantel o del banco) se abre su ficha con
  estrellas en vez de números: nivel global (1 a 5, de a media; la escala es la misma para todo el mundo, así que un
  jugador de un club chico anda por 1½–2½ y uno de la Premier por 4–5), potencial según la edad, forma de jugar
  (killer del área, enganche, lateral volador, gato…), dos rasgos y cuatro atributos de su puesto. Todo sale del nivel,
  la edad y el nombre (`engine/PlayerCard.kt`): no se guarda nada nuevo. Vender se confirma desde la ficha.
- **Temporada**: a mitad de año y al final la dirigencia revisa; si la confianza baja de 20 te echan (y otros clubes
  te llaman), si cumples te renuevan, y con una gran campaña te tientan clubes más grandes.
- Código: `engine/DtEngine.kt`, `engine/DtMatchEngine.kt`, `engine/Negotiation.kt`, `engine/LeagueRules.kt`,
  `engine/DtNews.kt`, `ui/dt/`. Tests: `DtModeTest`.

## Progreso lento, a propósito

| Dato | Valor |
| --- | --- |
| Temporada | 18 fechas en 140 días. Cada temporada es un año de vida |
| Una sesión de entrenamiento | Unas décimas de un atributo, nunca un punto entero |
| Media inicial | Alrededor de 45, a los 16 años |
| Subida en 30 días entrenando fuerte | Menos de 1 punto de media |
| Subida en una temporada | Entre 3 y 4 puntos de media al principio |
| Techo | Oculto y distinto en cada carrera. Retiro a los 38 |

Repetir el mismo entrenamiento en la semana rinde menos, y entrenar sin energía puede lesionarte. Empiezas de suplente y
la titularidad se gana con buenas notas. Los números están en `engine/Progression.kt`.

## Cómo funciona la «IA»

`ai/AiDirector.kt` es un director **por reglas que corre en el teléfono**: sin internet, sin claves y sin costo.
No es un modelo de lenguaje como ChatGPT o Claude.

- Elige la jugada según tu posición, el estilo del rival, el marcador, el minuto y lo que ya pasó.
- Cada partido combina clima, horario, estado de la cancha, árbitro, público e historia del día.
- **Nunca se repite**: guarda una firma de cada partido y cada jugada, y descarta lo que ya viste en tu carrera.
- **Recuerda**: el defensor que te amargó vuelve a aparecer, y los arqueros aprenden hacia qué palo sueles rematar.

## Cómo iniciarlo

Requisitos: JDK 17, Android SDK (minSdk 26) y un emulador o un celular con depuración USB.

### Desde Android Studio (recomendado)

1. Abre Android Studio:

   ```bash
   "$HOME/Desktop/Android Studio/android-studio-quail2-linux/android-studio/bin/studio.sh"
   ```

2. **File > Open** y elige la carpeta `~/Desktop/GoalFromMe`.
3. Espera a que termine el *Gradle Sync* (la primera vez tarda unos minutos).
4. Arriba, elige el emulador **Pixel 10 Pro XL** o tu celular conectado por USB.
5. Pulsa **Run ▶** (Shift+F10).

### Desde la terminal

```bash
cd ~/Desktop/GoalFromMe
./gradlew installDebug          # compila e instala (agrega --offline si no hay internet)
~/Android/Sdk/platform-tools/adb shell am start -n com.goalfromme/.MainActivity
```

Para abrir el emulador sin Android Studio:

```bash
~/Android/Sdk/emulator/emulator -avd Pixel_10_Pro_XL
```

El instalable queda en `app/build/outputs/apk/debug/app-debug.apk`. En un celular activa
**Opciones de desarrollador > Depuración USB** y usa cualquiera de los caminos anteriores.

Se puede editar el código con Visual Studio Code, pero para compilar usa `./gradlew` o Android Studio.

### Argentina completa y planteles reales

- **Pirámide argentina**: con Argentina, además de la Liga Profesional (30 clubes) hay tres divisiones de abajo con clubes
  reales: **Primera Nacional** (36), **Primera B Metropolitana** (22) y **Federal A** (36). Se puede empezar en cualquiera
  (en la creación aparece el selector «División»). Abajo se asciende el primero y desciende el último, y desde la Primera
  Nacional a la Liga Profesional se llega por pase, como en las otras ligas reales. «Primera B» y «Primera B Metro» son la misma
  división. Un par de clubes de Federal A quedaron afuera para que el calendario sea de cantidad par.
- **Planteles reales** (`world/RealSquads.kt`): los nombres y las posiciones de los jugadores de 14 ligas (Argentina y sus tres
  divisiones, Brasil, Inglaterra, España, Alemania, Italia, Francia, Portugal, México, Colombia, Chile, Uruguay, Paraguay y EE. UU.)
  vienen de Promiedos. Ecuador, Perú, Países Bajos, Turquía, Bélgica, Escocia, Japón y Arabia Saudita siguen con jugadores
  inventados: no hay fuente gratuita con planteles completos. El **nivel** de cada jugador se estima a partir de la fuerza de su club,
  su edad y su posición (ninguna fuente gratuita publica valoraciones), así que los nombres son reales y los números no.
- **Al empezar una carrera nueva** (`GameViewModel.startCareer`) se bajan los planteles actuales de los clubes del mundo, con la
  barra de carga («Bajando planteles actuales… 12 de 40 clubes»): se pide primero tu club y tu liga, de a 6 páginas por vez,
  con un tope de 25 segundos. Lo que no llega queda con la foto que trae la app (`assets/squads/*.json`) y, si tampoco hay, con
  jugadores inventados. Cada club se vuelve a bajar como máximo una vez cada 6 horas. Se puede apagar en Ajustes
  («Actualizar por Internet»). Las carreras que ya existían no se tocan.
- **El mercado de los demás** (`engine/SquadMarket.kt`): cada temporada nueva los jugadores envejecen y suben o bajan de nivel,
  los veteranos se retiran, hay pases entre clubes, algunos jóvenes salen cedidos un año y vuelven, y las canteras suben pibes
  nuevos. En el diario queda «Mercado de pases» con lo más llamativo de tu club y de tu liga.
- **Actualizar la foto de la app**: `python3 tools/fetch_promiedos.py` baja de Promiedos los planteles (`assets/squads`) y los clubes
  de las divisiones de abajo (`RealWorldArLower.kt`); con `--update-lists` también cambia en nuestras listas a los clubes que
  descendieron por los que ascendieron. Pide de a una página, con pausa. Promiedos no tiene API pública: el juego lee los datos que
  trae el HTML de cada club (`__NEXT_DATA__`), así que si el sitio cambia, el juego sigue con la foto guardada.

## Estructura

```
app/src/main/java/com/goalfromme/
  GameViewModel.kt  El único estado de la app: pantalla actual, carrera, partido en curso, barra de carga
  model/       Datos que se guardan: Career (toda la partida), jugador, clubes, ligas, contratos, copas; Skills y PlayStyle
  engine/      Reglas del juego (Kotlin puro, sin Android): CareerEngine (días, mercado, temporadas), MatchEngine (partido
               minuto a minuto), Progression (entrenamiento y notas), WorldGen (crear el mundo), Competitions (copas),
               Contracts, Economy, Shop, Press (rueda de prensa), Captaincy, SquadMarket (el mercado de los demás),
               Achievements, Rewards y Metrics (metas, premios diarios y estadísticas)
  world/       Ligas y clubes reales (RealWorld, RealWorldMore, RealWorldLower, RealWorldArLower) y RealSquads (de Promiedos a jugadores)
  ai/          AiDirector (qué partido y qué jugada, cuándo) y Narrator (frases del relato)
  scene/       SceneSim: simulación física de cada jugada (paso fijo 1/120 s) y SceneSpec;
               Interaction: los gestos de la persona en las jugadas (timing, mantener, trazar, machacar, apuntar)
  data/        SaveStore (guardado automático), SquadCatalog (foto de la app + caché) y SquadFeed (planteles desde Promiedos),
               NewsFeed y NewsRepository (noticias), PlayGames
  notify/      Notifier, Reminders y ReminderWorker: avisos y recordatorios
  audio/       GameAudio (música y efectos) y Haptics (vibración)
  i18n/        I18n: traducción al mostrar el texto
  ui/          Theme.kt (paleta, fuentes pixel, botones), I18nText.kt (Text que traduce solo), LoadingOverlay, Fx (efectos
               compartidos), TouchLayer (dibuja los gestos y recibe los dedos), NewsScreen, GoalsScreen, MiniArt
  ui/hub/      Inicio y creación (TitleCreation), intro y tutorial (IntroScreens), menú (HubScreen), contratos/ofertas/
               tienda/copas (CareerScreens), ajustes (Settings), firma de contratos (SigningScene)
  ui/match/    Previa, partido en vivo y resumen (MatchScreens), el tablero (Board), la cinemática (SceneScreen),
               la rueda de prensa (PressScreen)
  ui/training/ TrainingScreen + TrainingGames y TrainingMini* (los minijuegos)
  ui/pixel/    Render pixel-art cenital: PixelStage (cancha, arcos, tribunas, clima y hora), PixelSprites (jugadores
               y pelota hechos de rectángulos), PixelScene (cámara y orquestación), PixelCanvas/PixelDraw (lienzo
               de baja resolución que se agranda sin suavizar)
app/src/debug/ Herramientas de revisión visual (solo en builds debug)
app/src/test/  Pruebas unitarias y, en e2e/, las de punta a punta (docs/PRUEBAS_E2E.md)
docs/          ARQUITECTURA.md: cómo funciona cada parte y por dónde pasa cada flujo (crear partida, un día, un partido)
tools/         Scripts de Python: planteles de Promiedos, sonidos, icono
```

### Las jugadas (cinemáticas)

- `SceneSim` simula a todos los actores: build-up con pases, control, conducción, patada con armado
  (la pelota sale en el contacto), atajadas con impulso, barridas y festejos. Usa un generador aleatorio
  aparte para lo puramente cosmético.
- El dibujo es pixel-art visto desde arriba (el arco ataca hacia arriba de la pantalla). Todo se dibuja en un
  bitmap de unos 190 px de ancho (escala entera) y se agranda sin suavizar: eso da el aspecto retro y mantiene
  el juego liviano (la CPU dibuja unos 80 mil píxeles por cuadro en vez de la pantalla entera).
- `PixelSprites` arma cada jugador con rectángulos (de frente, de espaldas o de perfil) y cambia piernas, brazos
  y cabeza según la pose (carrera, patada, estirada, barrida, festejo…). `PixelStage` dibuja césped en franjas con
  desgaste, líneas, arcos con red, público, vallas, clima, hora del día (de noche, un foco en anillos) y confeti.
- Las fuentes pixel están en `res/font`: Jersey 10 (títulos), Jersey 15 (texto) y Press Start 2P (etiquetas).

## Herramientas de depuración (solo debug)

`SceneDebugActivity` abre una jugada, una pose o un minijuego sin pasar por una carrera:

```bash
A=~/Android/Sdk/platform-tools/adb
# una jugada congelada en el segundo 3,5
$A shell am start -n com.goalfromme/.debug.SceneDebugActivity --es type BREAKAWAY --ei seed 3 --ef t 3.5 --ez freeze true
# galería de una pose
$A shell am start -n com.goalfromme/.debug.SceneDebugActivity --es mode poses --es pose RUN --ef speed 5.5
# un partido entero con un club real (el tablero y las ocasiones)
$A shell am start -n com.goalfromme/.debug.SceneDebugActivity --es mode match --es league EN --es club Arsenal
# el selector de clubes reales
$A shell am start -n com.goalfromme/.debug.SceneDebugActivity --es mode clubs --es league AR
# un minijuego con la estadística en 75
$A shell am start -n com.goalfromme/.debug.SceneDebugActivity --es mode train --es act FINISHING --ei level 75
# simula varias semillas de un tipo de jugada y registra el resultado de cada una (adb logcat -s SURVEY)
$A shell am start -n com.goalfromme/.debug.SceneDebugActivity --es mode survey --es type EDGE_SHOT --ei n 24 --ei level 80
```

Otras opciones: `--es time MEDIODIA|TARDE|ATARDECER|NOCHE`, `--es weather SOL|NUBLADO|LLUVIA|TORMENTA|VIENTO|NIEBLA`, `--es pitch IMPECABLE|GASTADO|BARRO|RESECO`, `--ei tier 0..3`,
`--ei level N`.

## Pruebas

```bash
./gradlew :app:testDebugUnitTest
```

Comprueban que la media sube lento, que mejores estadísticas dan mejores resultados, que ningún partido ni jugada
se repite en seis temporadas, que la partida guardada se recupera igual, que mejor nota da mayor mejora y que la
rueda de prensa genera preguntas distintas y deja la fama entre 0 y 100, que las 10 ligas reales son consistentes, que
una temporada real se juega completa y que las habilidades se desbloquean con las estadísticas. `GameBalanceTest` también imprime la tasa
de gol de cada tipo de jugada: si cambias la simulación, revísala.

Las pruebas de punta a punta (`app/src/test/java/com/goalfromme/e2e/`) juegan la app entera sin emulador, con Compose UI
Test y Robolectric: crear historias, entrenar, jugar y dirigir partidos, la prensa, la tienda, el mercado, guardar y
retomar, los 21 minijuegos, dobles toques, el botón atrás y el juego en inglés. La lista de casos y cómo escribir uno
nuevo está en [docs/PRUEBAS_E2E.md](docs/PRUEBAS_E2E.md).

```bash
./gradlew :app:testDebugUnitTest --tests 'com.goalfromme.e2e.*'
E2E_LONG=1 ./gradlew :app:testDebugUnitTest --tests 'com.goalfromme.e2e.SeasonE2eTest'   # temporadas enteras
```

`TouchTest` prueba cada gesto por separado (notas, tiempos, formas del trazo en pantallas altas y anchas, nada se cuelga con toques al
azar) y juega jugadas enteras con un «jugador robot» de distinta habilidad: comprueba que jugar mejor da mejores resultados, que una
persona atenta no sale peor que sin gestos, que la simulación sin pantalla (`runToEnd`) en medio de un gesto deja la jugada resuelta, y
que todo texto de los gestos está traducido. Imprime la tabla descuidado / medio / crack / sin gestos de cada tipo de jugada (queda en
el reporte de Gradle): si retocas `TouchTuning`, revísala.

`TrainingFixesTest` juega los minijuegos con robots que juegan perfecto y a lo loco (Tabata se puede sacar A en todos los niveles;
saltar sin parar las vallas o tocar por todo el arco en los blancos ya no alcanza), prueba que ningún juego queda esperando para
siempre, los efectos (cuenta regresiva, racha, partículas con tope), que todo mensaje de los juegos esté traducido y que cada sonido
sea un WAV válido y audible. `MatchFlowTest` juega partidos enteros con el tablero y los gestos (nada se traba, nadie queda fuera de la
cancha, el tablero acomoda cada jugada a tiempo) y comprueba que **la misma jugada da siempre el mismo resultado**: el narrador antes
mezclaba su memoria de frases con el generador aleatorio de la jugada, y lo que pasaba dependía de lo que se había narrado antes.

## Flujo de trabajo con git

El código está en GitHub (repositorio **Goal-From-Me**). Para subir cada cambio:

```bash
cd ~/Desktop/GoalFromMe
git add -A
git commit -m "Describe el cambio"
git push
```

Los archivos generados (`build/`, `.gradle/`, `local.properties`) no se suben.

## Licencias

Las fuentes Jersey 10, Jersey 15 y Press Start 2P se usan bajo la licencia SIL OFL (`FONT_LICENSE_OFL.txt`). Los clubes y jugadores reales que aparecen (nombres, posiciones y edades tomados de Promiedos) se usan solo como datos informativos: el juego no tiene relación con ellos ni usa sus escudos ni imágenes; en las ligas sin fuente y en las divisiones inventadas son ficticios.

## Carrera, contratos y copas

- **Tamaño del club**: Chico / Mediano / Grande / Gigante (según el nivel). Cuanto más grande, más cuesta ganarse el puesto y ganar confianza del DT, pero da más fama y paga más. Es interno: el juego no lo muestra, se nota al jugar.
- **Estilo de juego**: sale solo de tus estadísticas (Velocista, Gambeteador, Armador, Rematador, Cortador, Torre o Equilibrado) y se muestra en un hexágono en la pestaña Jugador. Si encaja con el estilo del club, la confianza del DT sube más rápido; si choca, más lento.
- **Estadísticas iniciales**: modestas (36–47, un poco más en lo que importa a tu puesto) y una que sobresale; con poca probabilidad, dos o tres. Antes arrancaban en 28–37 y se sentía sin vida (`WorldGen.START_BASE`).
- **Progresión**: lenta pero que se note. Con entrenamiento constante la media sube unos 8 puntos la primera temporada y 4 a 6 por temporada hasta cerca del techo oculto (`Progression.BASE_GAIN`); jugar partidos también enseña (el doble que antes).
- **Contratos**: sueldo mensual (5 pagos por temporada), duración, prima por firmar, primas por partido/gol/asistencia, rol prometido, condiciones de renovación (partidos y nota mínima), cláusula de rescisión y cláusula de cesión. Se pueden leer antes de firmar. Al vencer, el club ofrece renovar (con aumento si cumpliste) o una prórroga corta; si no firmas nada queda una prórroga de un año.
- **Préstamos**: un club grande con cláusula de cesión puede mandarte a préstamo si no juegas. Aceptar: un año en otro club y vuelves. Rechazar: pierdes confianza.
- **Tienda**: fama (sesión de fotos, campaña, community manager, representante, documental), entrenamiento (entrenadores personales, chalecos GPS), clínicas (una por atributo), salud (nutricionista, fisioterapeuta) y botines. **Los precios son sueldos mensuales**, no dólares fijos: lo que es **para siempre** cuesta de 8 a 24 sueldos (media temporada a dos), así que sigue siendo caro cuando subes de categoría. Casi todo eso también se **alquila** por 28 días (una temporada, el representante) a uno o dos sueldos, con un efecto algo más fuerte que la compra pero que vence; comprarlo para siempre reemplaza al alquiler, y renovar suma días hasta el doble (`Shop.rent`, `Career.rented`). Las compras de una vez (fotos, campaña, clínicas) se repiten cada temporada por uno a cuatro sueldos. La pantalla muestra **una sección por vez** con los botones fijos arriba (solo se mueve la lista) y pliega lo ya comprado en «Ya comprado · N»; un producto nuevo va en la sección que le toque (`ShopCat`) y, si una pasa de 10 productos, `ShopAndSkillsTest` avisa que conviene partirla.
- **Pestaña Jugador por secciones**: Perfil (retrato, capitanía, estilo, contrato y botones), Atributos, Habilidades, Rasgos (con un punto cuando hay uno para elegir) y Tu pinta; una por vez, con los botones fijos arriba.
- **Copas** (solo con club real, formato simplificado: llave de 4 fases, un partido por fase, miércoles, penales si hay empate): copa local de cada país (también la juegan los clubes de las divisiones reales de abajo y los cedidos) y copa continental según la posición de liga (solo primera) (Libertadores/Sudamericana, Champions/Europa League, Concacaf, AFC). Argentina y México tienen Apertura y Clausura (fechas 1–9 y 10–18) además de la tabla anual.
- Código: `engine/Contracts.kt`, `engine/Shop.kt`, `engine/Competitions.kt`, `model/PlayStyle.kt`, `ui/hub/CareerScreens.kt`. Depuración: `--es mode hub --ei tab 1`.
- **Dos partidas**: la pantalla de inicio tiene dos ranuras independientes (cada una con su jugador); se puede continuar, empezar otra historia encima o borrar. La ranura 1 usa el archivo de siempre.
- **Apodo del relator**: al crear el jugador hay un campo opcional; vacío, el relator dice el apellido. Si sigue vacío, a partir de la temporada 4 el público te pone un apodo según tu estilo de juego (`PlayStyle.nicknames`).
- **Minijuegos**: cada entrenamiento tiene 3 ejercicios y el de cada día se sortea (`TrainingVariants`). Los nuevos están en `ui/training/TrainingMini*.kt` (base `Mini`, coordenadas normalizadas, dificultad `d`); `MiniGamesTest` los juega "a ciegas" para comprobar que terminan con puntaje válido. Probar uno: `--es mode train --es act PASSING --ei variant 1 --ei level 70`.
- **Ligas** (22): Argentina, Brasil, Colombia, Chile, Uruguay, Ecuador, Paraguay, Perú (Sudamérica); Inglaterra, España, Alemania, Italia, Francia, Portugal, Países Bajos, Turquía, Bélgica, Escocia (Europa); México y MLS (Norteamérica); Arabia Saudita y Japón (Asia). Segundas divisiones reales en Argentina (más dos divisiones de abajo), Brasil, Inglaterra, España, Alemania, Italia y Francia. Datos en `world/RealWorld.kt`, `world/RealWorldMore.kt`, `world/RealWorldLower.kt` y `world/RealWorldArLower.kt` (niveles aproximados; los clubes de las ligas que cubre Promiedos están al día con la temporada actual). La lista de clubes al crear el jugador va en orden alfabético.
- **Copas** (`engine/Competitions.kt`): copa local de cada país (5 fases, martes); continentales con fase de grupos de 6 fechas y llave (Libertadores, Sudamericana, Champions, Europa League, Conference League, AFC Champions League Elite; miércoles o jueves); Concacaf Champions Cup y Leagues Cup para México y MLS. Clasificas por tu puesto de la temporada anterior, y el campeón de la copa local entra a otra continental si no jugaba una. Apertura/Clausura en Argentina, México, Colombia, Paraguay y Perú.
- **Dinero en dólares** (`engine/Economy.kt`): el sueldo sale de tu media, la liga (Inglaterra y Arabia pagan más que Paraguay) y el tamaño interno del club; los precios de la tienda valen sueldos mensuales, mientras que los premios diarios y las misiones crecen con la raíz de lo que cobras (`Economy.priceScale`).
- **Inicio**: al crear un jugador se ve primero una ficha con sus estadísticas, luego se pregunta si se quiere el tutorial (`ui/hub/IntroScreens.kt`); se puede volver a abrir desde la pestaña Jugador.
- **Sueldo mensual**: 12 pagos por temporada (una temporada del juego equivale a un año).
- **Firma**: al firmar un contrato (fichaje, renovación o cesión) se ve una escena con el contrato, la lapicera trazando la firma del jugador y un sello "FIRMADO" (`ui/hub/SigningScene.kt`).
- **Mercado de invierno** (después de la fecha 9): tu club puede rescindirte el contrato (si rindes muy mal y no tienes la confianza del DT; cobras una indemnización y debes elegir club), cederte a préstamo hasta fin de temporada, o llegan ofertas por buen rendimiento. Cada oferta muestra cómo está ese club hoy (puesto en su liga y copas). Al fichar en pleno torneo se cierra la fila de estadísticas del club anterior y las copas del nuevo se simulan hasta hoy.
- **Escala de calidad global**: el nivel de cada club está en una única escala para todas las ligas, así que el mejor club de una liga chica puede ser chico frente a clubes de otras ligas en copas continentales. El "tamaño" interno (prestigio) es solo relativo a la propia liga y afecta sueldo, fama y confianza.
- **Personalización**: 5 peinados nuevos (afro, trenzas, cola de caballo, rastas, calvo), barba/bigote/perilla, vincha, muñequeras (izquierda, derecha o las dos), mangas largas, medias bajas y color de los accesorios. Se ven en el retrato y en las jugadas de los partidos (`ui/pixel/PixelSprites.kt`). Se cambian al crear el jugador y después en la pestaña Jugador.
- **Estadísticas iniciales**: todas bajas; con ~60% de probabilidad una destaca (rara vez dos o tres) y si no, el jugador arranca parejo.
- **Idioma** (español e inglés): tuerquita en la pantalla de inicio (y botón "Idioma" en la pestaña Jugador). Todo el juego está escrito en español y se traduce al mostrar el texto (`i18n/I18n.kt`, `ui/I18nText.kt`): `assets/i18n/en.tsv` tiene los pares `español<TAB>inglés`, y los textos con datos usan plantillas `{0}`, `{1}`. Así también se traducen el diario y lo ya guardado, y la lógica nunca depende del idioma. Para agregar un texto nuevo basta escribirlo en español y sumar su línea al `.tsv` (`I18nTest` revisa que las plantillas coincidan).
- **Barras de carga** (`ui/LoadingOverlay.kt`): al cambiar de idioma, crear un jugador, cargar una partida, preparar un partido y al fichar por un club nuevo (se cargan tabla, copas y calendario).
