package com.goalfromme

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.goalfromme.audio.Bed
import com.goalfromme.audio.GameAudio
import com.goalfromme.notify.Notifier
import com.goalfromme.notify.NotifyPrefs
import com.goalfromme.ui.C
import com.goalfromme.ui.CreationScreen
import com.goalfromme.ui.GoalTheme
import com.goalfromme.ui.HubScreen
import com.goalfromme.ui.MatchScreen
import com.goalfromme.ui.PostMatchScreen
import com.goalfromme.ui.PreMatchScreen
import com.goalfromme.ui.TitleScreen
import com.goalfromme.ui.PressScreen
import com.goalfromme.ui.TrainingScreen

class MainActivity : ComponentActivity() {
    private val vm: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Idioma guardado (si no es español, se leen sus textos antes de dibujar la primera pantalla).
        com.goalfromme.i18n.I18n.init(applicationContext)
        GameAudio.init(applicationContext)
        com.goalfromme.data.NetPrefs.init(applicationContext)
        NotifyPrefs.init(applicationContext)
        Notifier.ensureChannels(applicationContext)
        setContent {
            GoalTheme {
                val vm: GameViewModel = viewModel()
                // Música del menú en todas las pantallas menos el partido, donde suena la hinchada.
                LaunchedEffect(vm.screen) {
                    GameAudio.setBed(if (vm.screen == Screen.Match) Bed.STADIUM else Bed.MENU)
                    if (vm.screen != Screen.Match) com.goalfromme.audio.Relator.stop()
                    // Los gritos de gol se bajan de antemano (voz neuronal) para que suenen al instante.
                    if (vm.screen == Screen.PreMatch) com.goalfromme.audio.Relator.prefetch()
                }
                Box(Modifier.fillMaxSize().background(C.Bg)) {
                    AnimatedContent(
                        targetState = vm.screen,
                        transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(200)) },
                        label = "screen",
                    ) { screen ->
                        when (screen) {
                            Screen.Title -> TitleScreen(vm)
                            Screen.Creation -> CreationScreen(vm)
                            Screen.Intro -> com.goalfromme.ui.IntroScreen(vm)
                            Screen.Hub -> HubScreen(vm)
                            Screen.PreMatch -> PreMatchScreen(vm)
                            Screen.Match -> MatchScreen(vm)
                            Screen.PostMatch -> PostMatchScreen(vm)
                            Screen.Training -> TrainingScreen(vm)
                            Screen.Press -> PressScreen(vm)
                            Screen.News -> com.goalfromme.ui.NewsScreen(vm)
                        }
                    }
                    vm.loading?.let { com.goalfromme.ui.LoadingOverlay(it) }
                    vm.achievementQueue.firstOrNull()?.let { com.goalfromme.ui.AchievementToast(it, vm::dismissAchievement) }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        GameAudio.setForeground(true)
        Notifier.foreground = true
        // Volvió el jugador: se deja de contar avisos sin respuesta y, si cambió el día, hay recompensa y misiones nuevas.
        Notifier.resetIgnored(applicationContext)
        vm.refreshDay()
    }

    override fun onStop() {
        GameAudio.setForeground(false)
        Notifier.foreground = false
        vm.syncReminders()
        super.onStop()
    }
}
