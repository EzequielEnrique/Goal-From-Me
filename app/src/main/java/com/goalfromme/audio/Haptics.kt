package com.goalfromme.audio

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Vibración de los gestos y minijuegos, con tres intensidades. Usa las vibraciones del sistema (no hace falta ningún permiso)
 * y en teléfonos viejos cae a las más parecidas que existan.
 */
object Haptics {
    /** Un toque suave: cada paso al correr, cada toque. */
    fun tick(v: View) {
        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    /** Un acierto. */
    fun good(v: View) {
        v.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
    }

    /** Un acierto perfecto, un gol: lo más fuerte. */
    fun big(v: View) {
        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    /** Un fallo. */
    fun bad(v: View) {
        v.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
    }
}
