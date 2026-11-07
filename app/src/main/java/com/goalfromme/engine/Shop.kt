package com.goalfromme.engine

import com.goalfromme.model.Attr
import com.goalfromme.model.Career
import com.goalfromme.model.SEASON_DAYS
import kotlin.math.min

/**
 * Las secciones de la tienda: la pantalla muestra una por vez (con los botines aparte), así que un producto nuevo va
 * a la sección que le toque y la lista no se alarga. Si una sección crece mucho, conviene partirla en dos.
 */
enum class ShopCat(val label: String) { FAMA("Fama"), ENTRENAMIENTO("Entrenamiento"), CLINICAS("Clínicas"), SALUD("Salud") }

/**
 * Un producto. Hay tres clases:
 *  - **Para siempre** (`perSeason = false`): se compra una vez y es tuyo. Cuesta muchos sueldos.
 *  - **De temporada** (`perSeason = true`): el efecto es inmediato y se puede repetir cada temporada.
 *  - **Alquiler** (`rentDays > 0`): el efecto de un producto para siempre, pero solo por unos días y por un precio mucho
 *    menor. Sirve para probarlo, para un empujón en una racha de partidos o mientras se junta para comprarlo.
 */
data class ShopItem(
    val id: String,
    val cat: ShopCat,
    val name: String,
    val blurb: String,
    /** Precio de la compra (la de siempre o la de temporada). */
    val price: Long,
    val perSeason: Boolean,
    /** Alquiler temporal: cuánto cuesta, cuántos días dura y qué da (suele ser un poco más fuerte que la compra). */
    val rentPrice: Long = 0L,
    val rentDays: Int = 0,
    val rentBlurb: String = "",
) {
    val rentable: Boolean get() = rentDays > 0 && rentPrice > 0L
}

object Shop {
    /** Un alquiler largo: justo una temporada, para lo que pesa al cerrar la temporada (ofertas y contratos). */
    const val RENT_SEASON = SEASON_DAYS

    /** Un alquiler corto: cuatro semanas, casi una quinta parte de la temporada. */
    const val RENT_MONTH = 28

    /** ¿Lo tienes para siempre? */
    fun owns(c: Career, id: String) = id in c.owned

    /** Días que le quedan a un alquiler (0 si no hay o ya venció). */
    fun daysLeft(c: Career, id: String): Int = ((c.rented[id] ?: 0) - c.day).coerceAtLeast(0)

    /** ¿Está funcionando ahora, sea porque lo compraste o porque lo alquilas? */
    fun has(c: Career, id: String) = owns(c, id) || daysLeft(c, id) > 0

    /**
     * El precio se mide en sueldos mensuales, no en dólares sueltos: sigue siendo caro cuando ganas más. Lo para siempre
     * vale de 8 a 24 sueldos (entre media temporada y dos), lo de alquiler de uno a dos, y lo de una vez de uno a cuatro.
     */
    private fun cost(c: Career, months: Double): Long = Economy.round10(months * c.contract.monthlyWage).coerceAtLeast(10L)

    fun items(c: Career): List<ShopItem> {
        val out = mutableListOf<ShopItem>()
        out += ShopItem("photo", ShopCat.FAMA, "Sesión de fotos para una revista", "Sales en portada. +2,5 de fama.", cost(c, 1.5), true)
        out += ShopItem("campaign", ShopCat.FAMA, "Campaña publicitaria", "Tu cara en carteles de la ciudad. +7 de fama.", cost(c, 4.0), true)
        out += ShopItem(
            "social", ShopCat.FAMA, "Community manager", "Para siempre: ganas un 30% más de fama con tus partidos.", cost(c, 8.0), false,
            rentPrice = cost(c, 1.2), rentDays = RENT_MONTH, rentBlurb = "Por 28 días: ganas un 60% más de fama con tus partidos.",
        )
        out += ShopItem(
            "agent", ShopCat.FAMA, "Representante profesional", "Para siempre: te llegan más ofertas y firmas contratos un 10% mejores.", cost(c, 24.0), false,
            rentPrice = cost(c, 8.0), rentDays = RENT_SEASON, rentBlurb = "Por una temporada: te llegan más ofertas y firmas contratos un 10% mejores.",
        )
        out += ShopItem("doc", ShopCat.FAMA, "Documental sobre tu carrera", "Una plataforma cuenta tu historia. +15 de fama, una sola vez.", cost(c, 20.0), false)

        Attr.entries.forEach { a ->
            out += ShopItem(
                "coach_${a.name}", ShopCat.ENTRENAMIENTO, "Entrenador personal de ${a.label.lowercase()}",
                "Para siempre: tus entrenamientos de ${a.label.lowercase()} rinden un 20% más.", cost(c, 10.0), false,
                rentPrice = cost(c, 1.4), rentDays = RENT_MONTH, rentBlurb = "Por 28 días: tus entrenamientos de ${a.label.lowercase()} rinden un 35% más.",
            )
        }
        out += ShopItem(
            "gps", ShopCat.ENTRENAMIENTO, "Chalecos GPS y análisis", "Para siempre: todo entrenamiento rinde un 8% más.", cost(c, 14.0), false,
            rentPrice = cost(c, 2.0), rentDays = RENT_MONTH, rentBlurb = "Por 28 días: todo entrenamiento rinde un 15% más.",
        )
        Attr.entries.forEach { a ->
            out += ShopItem(
                "clinic_${a.name}", ShopCat.CLINICAS, "Clínica intensiva de ${a.label.lowercase()}",
                "Un curso de una semana: +0,6 de ${a.label.lowercase()}. Una vez por temporada.", cost(c, 1.0 + c.player.attr(a) / 50.0), true,
            )
        }

        out += ShopItem(
            "nutri", ShopCat.SALUD, "Nutricionista", "Para siempre: duermes mejor y recuperas 2 de energía extra por noche.", cost(c, 9.0), false,
            rentPrice = cost(c, 1.2), rentDays = RENT_MONTH, rentBlurb = "Por 28 días: duermes mejor y recuperas 3 de energía extra por noche.",
        )
        out += ShopItem(
            "physio", ShopCat.SALUD, "Fisioterapeuta personal", "Para siempre: las lesiones se curan un día más rápido por día.", cost(c, 12.0), false,
            rentPrice = cost(c, 1.6), rentDays = RENT_MONTH, rentBlurb = "Por 28 días: las lesiones se curan 2 días más rápido por día.",
        )
        return out
    }

    /** ¿Ya es tuyo (para siempre) o ya lo compraste esta temporada? */
    fun owned(c: Career, item: ShopItem): Boolean =
        if (item.perSeason) c.shopSeason[item.id] == c.season else item.id in c.owned

    /**
     * Los productos de una sección, en dos listas: lo que todavía se puede comprar y lo que ya tienes (o ya compraste esta
     * temporada). La pantalla muestra primero lo comprable y pliega el resto, así se acorta sola a medida que compras.
     * Un alquiler en marcha sigue en la primera lista: se puede renovar o comprar para siempre.
     */
    fun section(c: Career, cat: ShopCat): Pair<List<ShopItem>, List<ShopItem>> =
        items(c).filter { it.cat == cat }.partition { !owned(c, it) }

    /** ¿Se puede alquilar (o renovar) ahora? El tiempo se acumula, pero nunca más del doble de lo que dura un alquiler. */
    fun canRent(c: Career, item: ShopItem): Boolean =
        item.rentable && !owns(c, item.id) && daysLeft(c, item.id) <= item.rentDays

    /** Lo que dice el botón de alquiler. */
    fun rentLabel(item: ShopItem, active: Boolean): String {
        val verb = if (active) "Renovar" else "Alquilar"
        return if (item.rentDays >= RENT_SEASON) "$verb una temporada" else "$verb ${item.rentDays} días"
    }

    /** Devuelve la carrera tras comprar y un mensaje, o null si no se puede. */
    fun buy(c: Career, id: String): Pair<Career, String>? {
        val item = items(c).firstOrNull { it.id == id } ?: return null
        if (owned(c, item) || c.money < item.price) return null
        var next = c.copy(money = c.money - item.price)
        // Comprarlo para siempre reemplaza al alquiler que hubiera.
        next = if (item.perSeason) next.copy(shopSeason = next.shopSeason + (id to c.season)) else next.copy(owned = next.owned + id, rented = next.rented - id)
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

    /** Alquila (o renueva) un producto por unos días. Devuelve la carrera y un mensaje, o null si no se puede. */
    fun rent(c: Career, id: String): Pair<Career, String>? {
        val item = items(c).firstOrNull { it.id == id } ?: return null
        if (!canRent(c, item) || c.money < item.rentPrice) return null
        val until = c.day + daysLeft(c, id) + item.rentDays
        // De paso se tiran los alquileres que ya vencieron, para que el mapa no crezca para siempre.
        val live = c.rented.filterValues { it > c.day }
        var next = c.copy(money = c.money - item.rentPrice, rented = live + (id to until))
        next = Metrics.bump(next, Metrics.PURCHASES)
        return next to "Alquilaste: ${item.name}."
    }

    /** Lo que vale cada efecto: el de comprarlo para siempre, el del alquiler (más fuerte, pero corto) o nada. */
    private fun pick(c: Career, id: String, forever: Float, rented: Float, none: Float): Float = when {
        owns(c, id) -> forever
        daysLeft(c, id) > 0 -> rented
        else -> none
    }

    /** Multiplicador de ganancia por atributo en los entrenamientos. */
    fun trainMult(c: Career): Map<Attr, Float> {
        val all = pick(c, "gps", 1.08f, 1.15f, 1f)
        return Attr.entries.associateWith { a -> all * pick(c, "coach_${a.name}", 1.2f, 1.35f, 1f) }
    }

    fun extraEnergy(c: Career) = pick(c, "nutri", 2f, 3f, 0f)
    fun extraHealing(c: Career) = pick(c, "physio", 1f, 2f, 0f).toInt()
    fun fameMul(c: Career) = pick(c, "social", 1.3f, 1.6f, 1f)
}
