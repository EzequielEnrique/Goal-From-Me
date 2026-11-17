package com.goalfromme.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * Un jugador de un club (no el tuyo). Los nombres vienen de planteles reales; el nivel ([skill]) se estima a partir de la
 * fuerza del club, la edad y la posición, porque ninguna fuente gratuita publica valoraciones.
 *
 * [line]: 0 arquero, 1 defensa, 2 medio, 3 delantero. [loanOf]: si está cedido, el id del club dueño del pase (si no, -1).
 */
@Serializable(with = SquadMemberSerializer::class)
data class SquadMember(
    val name: String,
    val short: String,
    val line: Int,
    val age: Int,
    val skill: Float,
    val loanOf: Int = -1,
)

/** Una sola línea de texto por jugador: un plantel de 28 pesa ~1 KB en vez de ~3 KB en la partida guardada. */
object SquadMemberSerializer : KSerializer<SquadMember> {
    override val descriptor = PrimitiveSerialDescriptor("SquadMember", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: SquadMember) {
        val n = value.name.replace('|', ' ')
        val s = value.short.replace('|', ' ')
        encoder.encodeString("$n|$s|${value.line}|${value.age}|${skillText(value.skill)}|${value.loanOf}")
    }

    /**
     * Con un decimal si alcanza para que vuelva igual; si no, el número exacto. Los niveles cambian de a décimas sueltas
     * (el mercado, la edad): redondearlos al guardar hacía que la partida cargada no fuera la misma que se guardó.
     */
    internal fun skillText(v: Float): String {
        val short = "%.1f".format(java.util.Locale.US, v)
        return if (short.toFloat() == v) short else v.toString()
    }

    override fun deserialize(decoder: Decoder): SquadMember {
        val f = decoder.decodeString().split('|')
        return SquadMember(
            name = f[0], short = f.getOrElse(1) { f[0] }, line = f.getOrElse(2) { "2" }.toInt(), age = f.getOrElse(3) { "25" }.toInt(),
            skill = f.getOrElse(4) { "50" }.toFloat(), loanOf = f.getOrElse(5) { "-1" }.toInt(),
        )
    }
}
