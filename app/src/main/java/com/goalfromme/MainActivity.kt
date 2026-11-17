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
import com.goalfromme.ui.hub.CreationScreen
import com.goalfromme.ui.GoalTheme
import com.goalfromme.ui.hub.HubScreen
import com.goalfromme.ui.match.MatchScreen
import com.goalfromme.ui.match.PostMatchScreen
import com.goalfromme.ui.match.PreMatchScreen
import com.goalfromme.ui.hub.TitleScreen
import com.goalfromme.ui.match.PressScreen
import com.goalfromme.ui.training.TrainingScreen
import com.goalfromme.ui.dt.DtHubScreen
import com.goalfromme.ui.dt.DtMatchScreen
import com.goalfromme.ui.dt.DtPostMatchScreen
import com.goalfromme.ui.dt.DtPreMatchScreen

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
                    GameAudio.setBed(
                        when (vm.screen) {
                            Screen.Match -> Bed.STADIUM
                            Screen.Press -> Bed.PRESS
                            else -> Bed.MENU
                        },
                    )
                }
                Box(Modifier.fillMaxSize().background(C.Bg)) {
                    AnimatedContent(
                        targetState = vm.screen,
                        transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(200)) },
                        label = "screen",
                    ) { screen ->
                        // La historia del DT tiene su menú y sus partidos; el resto de pantallas es común.
                        val manager = vm.career?.isManager == true
                        when (screen) {
                            Screen.Title -> TitleScreen(vm)
                            Screen.Creation -> CreationScreen(vm)
                            Screen.Intro -> com.goalfromme.ui.hub.IntroScreen(vm)
                            Screen.Hub -> if (manager) DtHubScreen(vm) else HubScreen(vm)
                            Screen.PreMatch -> if (manager) DtPreMatchScreen(vm) else PreMatchScreen(vm)
                            Screen.Match -> if (manager) DtMatchScreen(vm) else MatchScreen(vm)
                            Screen.PostMatch -> if (manager) DtPostMatchScreen(vm) else PostMatchScreen(vm)
                            Screen.Training -> TrainingScreen(vm)
                            Screen.Press -> PressScreen(vm)
                            Screen.News -> com.goalfromme.ui.NewsScreen(vm)
                        }
                    }
                    // Lo que va encima de las pantallas, de a uno y en este orden: el partido que quedó a medias, la bienvenida
                    // (premio del día y noticias), el festejo de un título del DT y las tapas del diario. Nunca en pleno partido.
                    val calm = vm.screen == Screen.Hub || vm.screen == Screen.PostMatch
                    val trophy = vm.career?.dt?.pendingTrophy != null
                    when {
                        vm.loading != null -> Unit
                        vm.pendingLive != null && vm.screen == Screen.Hub -> com.goalfromme.ui.LiveMatchDialog(vm)
                        vm.showWelcome && vm.screen == Screen.Hub -> com.goalfromme.ui.WelcomeOverlay(vm)
                        trophy && vm.career?.isManager == true && calm -> com.goalfromme.ui.dt.TrophyCelebration(vm)
                        vm.career?.seasonReview?.ready == true && calm -> com.goalfromme.ui.SeasonReviewOverlay(vm)
                        vm.headlines.isNotEmpty() && (calm || vm.screen == Screen.PreMatch) -> com.goalfromme.ui.HeadlineSplash(vm)
                    }
                    vm.loading?.let { com.goalfromme.ui.LoadingOverlay(it) }
                    vm.achievementQueue.firstOrNull()?.let { com.goalfromme.ui.AchievementToast(it, vm::dismissAchievement) }
                        ?: vm.bonusToast?.let { com.goalfromme.ui.BonusToast(it, vm::dismissBonus) }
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
        Notifier.clearPosted(applicationContext)
        vm.refreshDay()
    }

    override fun onStop() {
        GameAudio.setForeground(false)
        Notifier.foreground = false
        vm.syncReminders()
        // Si se cierra el juego en pleno partido, queda anotado por dónde iba.
        vm.checkpoint()
        super.onStop()
    }
}
