package com.goalfromme.ui.dt

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.goalfromme.engine.TeamMorale
import com.goalfromme.model.ManagerState
import com.goalfromme.ui.C
import com.goalfromme.ui.Meter
import com.goalfromme.ui.T
import com.goalfromme.ui.Text
import com.goalfromme.ui.Vspace
import androidx.compose.ui.unit.dp

/** La moral del equipo: la barra y, debajo, cómo está y hacia dónde va desde el último partido. */
@Composable
fun TeamMoraleMeter(dt: ManagerState, modifier: Modifier = Modifier) {
    val m = TeamMorale.of(dt)
    val color = when {
        m >= 62f -> C.Lime
        m >= 45f -> C.Sky
        m >= 30f -> C.Amber
        else -> C.Red
    }
    Column(modifier) {
        Meter("Moral", m, color)
        Vspace(4.dp)
        val label = TeamMorale.label(m)
        Text(
            when (TeamMorale.trend(dt)) {
                1 -> "$label · en alza"
                -1 -> "$label · en caída"
                else -> label
            },
            style = T.Small.copy(color = color),
        )
    }
}
