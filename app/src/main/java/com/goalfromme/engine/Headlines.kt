package com.goalfromme.engine

import com.goalfromme.ai.MatchScript
import com.goalfromme.ai.isDerby
import com.goalfromme.model.Career
import com.goalfromme.model.DiaryKind

/**
 * Una tapa de diario a pantalla completa para los momentos grandes: un título, un ascenso, clasificar a una copa
 * internacional o jugar (y ganar) el clásico. [kind] elige el dibujo; [oppId] es el rival del clásico (-1 si no hay).
 */
data class Headline(
    val kind: String,
    val title: String,
    val text: String,
    val clubId: Int,
    val oppId: Int = -1,
    /** Sale con papelitos (se festeja) o sin ellos (una previa). */
    val party: Boolean = true,
)

object Headlines {
    const val TITLE = "TITULO"
    const val PROMOTION = "ASCENSO"
    const val QUALIFIED = "CLASIFICA"
    const val DERBY = "CLASICO"
    const val DERBY_WON = "CLASICO_GANADO"

    /**
     * Lo que merece tapa entre [before] y [after] (la misma carrera, una acción después). En la historia del DT los títulos
     * y los ascensos ya tienen su festejo con la copa (`ManagerState.pendingTrophy`), así que acá solo van las
     * clasificaciones.
     */
    fun between(before: Career, after: Career): List<Headline> {
        if (before.seed != after.seed || after.retired) return emptyList()
        val out = ArrayList<Headline>()
        if (!after.isManager && after.diary.size > before.diary.size) {
            for (d in after.diary.drop(before.diary.size)) {
                if (d.kind != DiaryKind.HITO) continue
                when {
                    d.title.startsWith("¡Campeón") || d.title == "¡Campeones!" -> out += Headline(TITLE, d.title, d.text, after.clubId)
                    d.title == "¡Ascenso!" -> out += Headline(PROMOTION, d.title, d.text, after.clubId)
                }
            }
        }
        // Clasificar: la temporada nueva arranca con una copa internacional que antes no estaba, en el mismo club.
        if (after.clubId == before.clubId) {
            val had = before.cups.map { "${before.season}:${it.id}" }.toSet()
            for (cup in after.cups) {
                if (!cup.continental || "${after.season}:${cup.id}" in had) continue
                out += Headline(
                    QUALIFIED,
                    "¡${after.club.name} a la ${cup.name}!",
                    "La campaña tuvo premio: ${after.club.name} jugará la ${cup.name} en la temporada ${after.season}. La ciudad ya sueña con las noches de copa.",
                    after.clubId,
                )
            }
        }
        return out
    }

    /** La previa del clásico (si el rival de hoy lo es). */
    fun derbyPreview(c: Career, script: MatchScript): Headline? {
        val opp = c.clubById(script.oppId)
        if (!isDerby(c.club, opp)) return null
        return Headline(
            DERBY,
            "Se viene el clásico",
            "${c.club.name} contra ${opp.name}. En ${c.club.city} no se habla de otra cosa: hoy se juega más que tres puntos.",
            c.clubId, opp.id, party = false,
        )
    }

    /** La tapa del día después, si ganaste el clásico. */
    fun derbyResult(c: Career, script: MatchScript, myGoals: Int, oppGoals: Int): Headline? {
        if (myGoals <= oppGoals) return null
        val opp = c.clubById(script.oppId)
        if (!isDerby(c.club, opp)) return null
        return Headline(
            DERBY_WON,
            "¡El clásico es de ${c.club.name}!",
            "${c.club.name} $myGoals, ${opp.name} $oppGoals. Bocinazos hasta la madrugada: la ciudad es de los tuyos.",
            c.clubId, opp.id,
        )
    }
}
