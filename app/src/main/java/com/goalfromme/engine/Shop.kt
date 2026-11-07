package com.goalfromme.engine

import com.goalfromme.model.Attr
import com.goalfromme.model.Career
import kotlin.math.min

/**
 * Las secciones de la tienda: la pantalla muestra una por vez (con los botines aparte), así que un producto nuevo va
 * a la sección que le toque y la lista no se alarga. Si una sección crece mucho, conviene partirla en dos.
 */
enum class ShopCat(val label: String) { FAMA("Fama"), ENTRENAMIENTO("Entrenamiento"), CLINICAS("Clínicas"), SALUD("Salud") }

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
    fun has(c: Career, id: String) = id in c.owned

    /** Precio = base en dólares × escala según lo que cobras (ver [Economy.priceScale]). */
    private fun price(c: Career, base: Double): Long = Economy.round10(base * Economy.priceScale(c.contract.monthlyWage)).coerceAtLeast(10L)

    fun items(c: Career): List<ShopItem> {
        val out = mutableListOf<ShopItem>()
        out += ShopItem("photo", ShopCat.FAMA, "Sesión de fotos para una revista", "Sales en portada. +2,5 de fama.", price(c, 60.0), true)
        out += ShopItem("campaign", ShopCat.FAMA, "Campaña publicitaria", "Tu cara en carteles de la ciudad. +7 de fama.", price(c, 350.0), true)
        out += ShopItem("social", ShopCat.FAMA, "Community manager", "Para siempre: ganas un 30% más de fama con tus partidos.", price(c, 250.0), false)
        out += ShopItem("agent", ShopCat.FAMA, "Representante profesional", "Para siempre: te llegan más ofertas y firmas contratos un 10% mejores.", price(c, 900.0), false)
        out += ShopItem("doc", ShopCat.FAMA, "Documental sobre tu carrera", "Una plataforma cuenta tu historia. +15 de fama, una sola vez.", price(c, 3500.0), false)

        Attr.entries.forEach { a ->
            out += ShopItem(
                "coach_${a.name}", ShopCat.ENTRENAMIENTO, "Entrenador personal de ${a.label.lowercase()}",
                "Para siempre: tus entrenamientos de ${a.label.lowercase()} rinden un 20% más.", price(c, 300.0), false,
            )
        }
        out += ShopItem("gps", ShopCat.ENTRENAMIENTO, "Chalecos GPS y análisis", "Para siempre: todo entrenamiento rinde un 8% más.", price(c, 600.0), false)
        Attr.entries.forEach { a ->
            out += ShopItem(
                "clinic_${a.name}", ShopCat.CLINICAS, "Clínica intensiva de ${a.label.lowercase()}",
                "Un curso de una semana: +0,6 de ${a.label.lowercase()}. Una vez por temporada.", price(c, 40.0 + 2.0 * c.player.attr(a)), true,
            )
        }

        out += ShopItem("nutri", ShopCat.SALUD, "Nutricionista", "Para siempre: duermes mejor y recuperas 2 de energía extra por noche.", price(c, 250.0), false)
        out += ShopItem("physio", ShopCat.SALUD, "Fisioterapeuta personal", "Para siempre: las lesiones se curan un día más rápido por día.", price(c, 450.0), false)
        return out
    }

    fun owned(c: Career, item: ShopItem): Boolean =
        if (item.perSeason) c.shopSeason[item.id] == c.season else item.id in c.owned

    /**
     * Los productos de una sección, en dos listas: lo que todavía se puede comprar y lo que ya tienes (o ya compraste esta
     * temporada). La pantalla muestra primero lo comprable y pliega el resto, así se acorta sola a medida que compras.
     */
    fun section(c: Career, cat: ShopCat): Pair<List<ShopItem>, List<ShopItem>> =
        items(c).filter { it.cat == cat }.partition { !owned(c, it) }

    /** Devuelve la carrera tras comprar y un mensaje, o null si no se puede. */
    fun buy(c: Career, id: String): Pair<Career, String>? {
        val item = items(c).firstOrNull { it.id == id } ?: return null
        if (owned(c, item) || c.money < item.price) return null
        var next = c.copy(money = c.money - item.price)
        next = if (item.perSeason) next.copy(shopSeason = next.shopSeason + (id to c.season)) else next.copy(owned = next.owned + id)
        next = Metrics.bump(next, Metrics.PURCHASES)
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
