package com.goalfromme.engine

import com.goalfromme.model.Attr
import com.goalfromme.model.Career
import com.goalfromme.model.Contract
import com.goalfromme.model.Club
import kotlin.math.min

enum class ShopCat(val label: String) { FAMA("Fama"), ENTRENAMIENTO("Entrenamiento"), SALUD("Salud y descanso") }

/** Un producto. `perSeason`: se puede volver a comprar cada temporada; si no, es para siempre. */
data class ShopItem(
    val id: String,
    val cat: ShopCat,
    val name: String,
    val blurb: String,
    val price: Long,
    val perSeason: Boolean,
)

object Shop {
    /** Los precios siguen al sueldo: lo que es caro en la liga amateur es barato en primera. */
    private val TIER_MULT = longArrayOf(1, 3, 10, 40)

    fun has(c: Career, id: String) = id in c.owned

    private fun mult(c: Career): Long {
        val club: Club = c.clubs.firstOrNull { it.id == c.contract.clubId } ?: c.club
        return TIER_MULT[club.tier.coerceIn(0, 3)]
    }

    fun items(c: Career): List<ShopItem> {
        val m = mult(c)
        val out = mutableListOf<ShopItem>()
        out += ShopItem("photo", ShopCat.FAMA, "Sesión de fotos para una revista", "Sales en portada. +2,5 de fama.", 150 * m, true)
        out += ShopItem("campaign", ShopCat.FAMA, "Campaña publicitaria", "Tu cara en carteles de la ciudad. +7 de fama.", 800 * m, true)
        out += ShopItem("social", ShopCat.FAMA, "Community manager", "Para siempre: ganas un 30% más de fama con tus partidos.", 400 * m, false)
        out += ShopItem("agent", ShopCat.FAMA, "Representante profesional", "Para siempre: te llegan más ofertas y firmas contratos un 10% mejores.", 1500 * m, false)
        out += ShopItem("doc", ShopCat.FAMA, "Documental sobre tu carrera", "Una plataforma cuenta tu historia. +15 de fama, una sola vez.", 6000 * m, false)

        Attr.entries.forEach { a ->
            out += ShopItem(
                "coach_${a.name}", ShopCat.ENTRENAMIENTO, "Entrenador personal de ${a.label.lowercase()}",
                "Para siempre: tus entrenamientos de ${a.label.lowercase()} rinden un 20% más.", 700 * m, false,
            )
        }
        out += ShopItem("gps", ShopCat.ENTRENAMIENTO, "Chalecos GPS y análisis", "Para siempre: todo entrenamiento rinde un 8% más.", 1500 * m, false)
        Attr.entries.forEach { a ->
            out += ShopItem(
                "clinic_${a.name}", ShopCat.ENTRENAMIENTO, "Clínica intensiva de ${a.label.lowercase()}",
                "Un curso de una semana: +0,6 de ${a.label.lowercase()}. Una vez por temporada.", (120 + 6 * 1L * c.player.attr(a).toLong()) * m, true,
            )
        }

        out += ShopItem("nutri", ShopCat.SALUD, "Nutricionista", "Para siempre: duermes mejor y recuperas 2 de energía extra por noche.", 500 * m, false)
        out += ShopItem("physio", ShopCat.SALUD, "Fisioterapeuta personal", "Para siempre: las lesiones se curan un día más rápido por día.", 900 * m, false)
        return out
    }

    fun owned(c: Career, item: ShopItem): Boolean =
        if (item.perSeason) c.shopSeason[item.id] == c.season else item.id in c.owned

    /** Devuelve la carrera tras comprar y un mensaje, o null si no se puede. */
    fun buy(c: Career, id: String): Pair<Career, String>? {
        val item = items(c).firstOrNull { it.id == id } ?: return null
        if (owned(c, item) || c.money < item.price) return null
        var next = c.copy(money = c.money - item.price)
        next = if (item.perSeason) next.copy(shopSeason = next.shopSeason + (id to c.season)) else next.copy(owned = next.owned + id)
        var msg = "Compraste: ${item.name}."
        when {
            id == "photo" -> { next = next.copy(reputation = (next.reputation + 2.5f).coerceAtMost(100f)); msg += " La fama sube." }
            id == "campaign" -> { next = next.copy(reputation = (next.reputation + 7f).coerceAtMost(100f)); msg += " Te reconocen más." }
            id == "doc" -> { next = next.copy(reputation = (next.reputation + 15f).coerceAtMost(100f)); msg += " Todos vieron tu historia." }
            id.startsWith("clinic_") -> {
                val a = Attr.valueOf(id.removePrefix("clinic_"))
                val p = next.player
                // No pasa del techo oculto: el curso enseña, no regala talento.
                val room = (p.potential - p.attr(a)).coerceAtLeast(0f)
                val gain = min(.6f, room)
                next = next.copy(player = p.copy(attrs = p.attrs + (a to (p.attr(a) + gain).coerceAtMost(99f))))
                msg += if (gain < .6f) " Ya estás cerca de tu techo: aprendiste poco." else " +0,6 ${a.label}."
            }
        }
        return next to msg
    }

    /** Multiplicador de ganancia por atributo en los entrenamientos. */
    fun trainMult(c: Career): Map<Attr, Float> {
        val all = if (has(c, "gps")) 1.08f else 1f
        return Attr.entries.associateWith { a -> all * if (has(c, "coach_${a.name}")) 1.2f else 1f }
    }

    fun extraEnergy(c: Career) = if (has(c, "nutri")) 2f else 0f
    fun extraHealing(c: Career) = if (has(c, "physio")) 1 else 0
    fun fameMul(c: Career) = if (has(c, "social")) 1.3f else 1f
}
