# Goal From Me

Juego de fútbol para Android (Kotlin + Jetpack Compose). Un solo módulo: `app`. Todo el texto del juego y del código
está en español; el inglés se traduce al mostrar (`assets/i18n/en.tsv`).

## Comandos

```bash
./gradlew :app:compileDebugKotlin :app:compileDebugUnitTestKotlin   # compila app, debug y tests
./gradlew :app:testDebugUnitTest                                     # tests de JVM (sin emulador)
./gradlew :app:testDebugUnitTest --tests 'com.goalfromme.e2e.*'      # solo los de punta a punta (juegan la app entera)
./gradlew installDebug                                               # instala en el dispositivo conectado
```

Agregar `--offline` si no hay Internet. JDK 17; el SDK de Android está en `local.properties`.

## Estructura

Ver `docs/ARQUITECTURA.md` para el detalle. En resumen (`app/src/main/java/com/goalfromme/`):

- `model/` datos serializables (`Career` es toda la partida) · `engine/` reglas puras del juego · `world/` ligas y
  clubes reales · `ai/` director de partidos y narrador · `scene/` simulación de jugadas · `data/` guardado y planteles
  · `audio/` sonido · `i18n/` traducción · `ui/` (+ `hub/`, `match/`, `training/`, `dt/`, `pixel/`) pantallas.
- `GameViewModel.kt` es el único estado de la app; las pantallas llaman a sus acciones.
- Hay dos historias en la misma `Career` (`mode`): la del jugador (`CareerEngine`, `MatchEngine`) y la del DT
  (`DtEngine`, `DtMatchEngine`, estado en `Career.dt`). Lo común (tablas, copas, ascensos, mercado de los demás) vive en
  `CareerEngine` y se reutiliza; `MainActivity` elige las pantallas según el modo.

## Reglas del proyecto

- La lógica (`engine/`, `ai/`, `scene/`, `model/`, `world/`) no importa Android: debe seguir siendo testeable en JVM.
- Las acciones del juego son funciones puras: reciben una `Career` y devuelven otra (`copy`). El azar siempre sale de
  `Random(seed xor día xor sal)` para que sea reproducible.
- Todo texto nuevo se escribe en español y se agrega su traducción a `assets/i18n/en.tsv` (`I18nTest` revisa las
  plantillas `{0}`).
- `world/RealWorldArLower.kt` y `assets/squads/*.json` los genera `tools/fetch_promiedos.py`: no editarlos a mano.
- Antes de dar algo por terminado: compilar los tres source sets y correr los tests.
- Los tests de punta a punta (`app/src/test/.../e2e/`, ver `docs/PRUEBAS_E2E.md`) manejan la app con Compose UI Test y
  Robolectric. Si cambias el texto de un botón, cambia también el caso que lo toca.
