package com.goalfromme.engine

import com.goalfromme.model.Attr
import com.goalfromme.model.Appearance
import com.goalfromme.model.Career
import com.goalfromme.model.Club
import com.goalfromme.model.ClubStyle
import com.goalfromme.model.DiaryEntry
import com.goalfromme.model.DiaryKind
import com.goalfromme.model.Fixture
import com.goalfromme.model.Foot
import com.goalfromme.model.League
import com.goalfromme.model.PlayerState
import com.goalfromme.model.Position
import com.goalfromme.model.SeasonStats
import com.goalfromme.model.TIER_NAMES
import com.goalfromme.model.TableRow
import com.goalfromme.model.overall
import kotlin.random.Random

/** Todo el mundo es ficticio: clubes, ciudades y jugadores se generan para cada carrera. */
object Names {
    val FIRST = listOf(
        "Mateo", "Thiago", "Bruno", "Lautaro", "Santino", "Joaquín", "Benjamín", "Nicolás", "Tomás", "Agustín",
        "Facundo", "Ramiro", "Gonzalo", "Emiliano", "Valentín", "Iván", "Dylan", "Ignacio", "Rodrigo", "Julián",
        "Andrés", "Felipe", "Sebastián", "Camilo", "Diego", "Ángel", "Marcos", "Hernán", "Leandro", "Cristian",
        "Óscar", "Wilmer", "Yerson", "Kevin", "Alan", "Enzo", "Franco", "Lucio", "Abel", "Simón",
    )
    val LAST = listOf(
        "Ferreyra", "Soria", "Quiroga", "Benítez", "Ledesma", "Maidana", "Cabrera", "Aguirre", "Rojas", "Paredes",
        "Villalba", "Acuña", "Godoy", "Ojeda", "Sosa", "Peralta", "Luna", "Figueroa", "Vega", "Molina",
        "Ibarra", "Coronel", "Barrios", "Medina", "Arce", "Toledo", "Duarte", "Montiel", "Salinas", "Bustos",
        "Zárate", "Núñez", "Ayala", "Cáceres", "Olmedo", "Roldán", "Escobar", "Pereyra", "Mansilla", "Rivas",
        "Galarza", "Tévez", "Andrada", "Palacios", "Sequeira", "Valdez", "Bazán", "Carrizo", "Heredia", "Lencina",
    )
    val TOWNS = listOf(
        "Río Seco", "Los Álamos", "Puerto Bermejo", "Villa Serena", "San Telmar", "Cerro Azul", "Laguna Larga",
        "Monte Claro", "Bahía Nueva", "Las Tunas", "El Trébol Alto", "Santa Oria", "Altos del Valle", "Punta Gris",
        "Dos Ríos", "Quebrada Honda", "La Herradura", "Valle Hermoso Sur", "Tres Cruces", "Isla Verde Norte",
        "San Ramón Viejo", "Los Sauces", "Pampa Chica", "Cañada Rosa", "Barrancas", "Nueva Esperanza", "El Molino",
        "Costa Brava Sur", "Las Palmeras", "Paso Hondo", "Sierra Baja", "Puerto Liso", "Mirador", "Santa Lucía Alta",
        "Vado Ancho", "Colonia Roja", "Los Pinos Altos", "El Algarrobo", "Rincón Blanco", "Aguas Claras",
    )
    val PREFIX = listOf(
        "Atlético", "Deportivo", "Sportivo", "Unión", "Club", "Juventud", "Racing de", "Estudiantes de",
        "Social", "Defensores de", "Independiente de", "Real", "Argentino de", "Sociedad", "Almirante",
    )
    val STADIUM = listOf(
        "El Coloso de", "La Bombonera de", "Estadio Municipal de", "La Caldera de", "Parque de", "La Fortaleza de",
        "El Fortín de", "Cancha Vieja de", "La Olla de", "Monumental de",
    )
    val COUNTRIES = listOf(
        "Argentina", "Uruguay", "Chile", "Paraguay", "Bolivia", "Perú", "Colombia", "Venezuela", "Ecuador",
        "México", "Brasil", "España", "Costa Rica", "Honduras", "Guatemala", "El Salvador", "República Dominicana",
    )
    val KITS = listOf(
        0xFFD62B2B to 0xFFFFFFFF, 0xFF1F5FFF to 0xFFFFFFFF, 0xFF12813E to 0xFFFFFFFF, 0xFFF2C81B to 0xFF111111,
        0xFF111418 to 0xFFF2C81B, 0xFFFFFFFF to 0xFF1F5FFF, 0xFF7A1FB8 to 0xFFFFFFFF, 0xFFFF7A1A to 0xFF111111,
        0xFF0FA6A6 to 0xFFFFFFFF, 0xFF8A1538 to 0xFFF2C81B, 0xFF87C5FF to 0xFF10223D, 0xFFFFFFFF to 0xFFD62B2B,
        0xFF0C2340 to 0xFFFFFFFF, 0xFF2E7D32 to 0xFFF2C81B, 0xFFE91E63 to 0xFF111111,
    )
    val STYLES = ClubStyle.entries

    fun person(rng: Random) = "${FIRST[rng.nextInt(FIRST.size)]} ${LAST[rng.nextInt(LAST.size)]}"
}

/** Plantel estable de un club: siempre el mismo para ese club dentro de la carrera. */
data class NpcPlayer(val name: String, val short: String, val number: Int, val skill: Float, val line: Int)

object Roster {
    // line: 0 arquero, 1 defensa, 2 medio, 3 ataque
    private val LINES = listOf(0, 1, 1, 1, 1, 2, 2, 2, 3, 3, 3, 0, 1, 2, 2, 3, 3)

    fun of(club: Club): List<NpcPlayer> {
        val rng = Random(club.seed)
        val used = mutableSetOf<String>()
        return LINES.mapIndexed { i, line ->
            var last: String
            do { last = Names.LAST[rng.nextInt(Names.LAST.size)] } while (!used.add(last))
            val first = Names.FIRST[rng.nextInt(Names.FIRST.size)]
            val base = if (line >= 3) club.attack else if (line == 2) club.quality else club.defense
            val spread = if (i >= 11) rng.nextInt(-8, 1) else rng.nextInt(-5, 6)
            NpcPlayer("$first $last", last, if (i == 0) 1 else i + 1, (base + spread).coerceIn(25f, 94f), line)
        }
    }

    fun keeper(club: Club) = of(club).first { it.line == 0 }
}

object WorldGen {
    private val TIER_RANGE = listOf(40f to 52f, 50f to 60f, 59f to 70f, 69f to 85f)
    const val CLUBS_PER_LEAGUE = 10

    fun newCareer(input: NewPlayerInput, seed: Long): Career {
        val rng = Random(seed)
        val clubs = generateClubs(rng)
        val leagues = (0..3).map { tier ->
            makeLeague(tier, clubs.filter { it.tier == tier }.map { it.id }, rng)
        }
        val player = makePlayer(input, rng)
        // Arrancas en un club un poco mejor que tú: hay que ganarse el lugar.
        val startClub = clubs.filter { it.tier == 0 }.minBy { kotlin.math.abs(it.quality - (player.overall + 2.5f)) }
        return Career(
            seed = seed,
            player = player,
            clubs = clubs,
            leagues = leagues,
            clubId = startClub.id,
            stats = SeasonStats(season = 1, clubName = startClub.name, tier = 0, startOverall = player.overall),
            diary = listOf(
                DiaryEntry(
                    0,
                    "Capítulo 1: El pibe nuevo",
                    "${player.fullName}, ${player.age} años, llega a ${startClub.name}. Le dan una camiseta " +
                        "con el ${player.number} y un lugar en el fondo del banco. Nadie lo conoce todavía.",
                    DiaryKind.HITO,
                ),
            ),
        )
    }

    private fun makePlayer(input: NewPlayerInput, rng: Random): PlayerState {
        val priorities = com.goalfromme.model.OVERALL_WEIGHTS.getValue(input.position)
        val attrs = Attr.entries.associateWith { a ->
            val w = priorities[a] ?: 0f
            (37f + w * 34f + rng.nextFloat() * 4f - 2f)
        }
        return PlayerState(
            firstName = input.firstName,
            lastName = input.lastName,
            country = input.country,
            position = input.position,
            foot = input.foot,
            number = input.number,
            look = input.look,
            attrs = attrs,
            // El techo es oculto y aleatorio: nadie te garantiza llegar a crack.
            potential = 70f + rng.nextFloat() * 14f + rng.nextFloat() * 10f,
        )
    }

    private fun generateClubs(rng: Random): List<Club> {
        val towns = Names.TOWNS.shuffled(rng).toMutableList()
        val clubs = mutableListOf<Club>()
        var id = 0
        for (tier in 0..3) {
            val (lo, hi) = TIER_RANGE[tier]
            repeat(CLUBS_PER_LEAGUE) {
                val town = towns.removeAt(0)
                val prefix = Names.PREFIX[rng.nextInt(Names.PREFIX.size)]
                val q = lo + (hi - lo) * rng.nextFloat()
                val tilt = rng.nextFloat() * 5f - 2.5f
                val (a, b) = Names.KITS[rng.nextInt(Names.KITS.size)]
                clubs += Club(
                    id = id++,
                    name = "$prefix $town",
                    short = town.filter { it.isLetter() }.take(3).uppercase(),
                    city = town,
                    stadium = "${Names.STADIUM[rng.nextInt(Names.STADIUM.size)]} $town",
                    tier = tier,
                    attack = q + tilt,
                    defense = q - tilt,
                    style = Names.STYLES[rng.nextInt(Names.STYLES.size)],
                    primary = a,
                    secondary = b,
                    seed = rng.nextLong(),
                )
            }
        }
        return clubs
    }

    fun makeLeague(tier: Int, clubIds: List<Int>, rng: Random): League = League(
        tier = tier,
        name = TIER_NAMES[tier],
        clubIds = clubIds,
        rounds = roundRobin(clubIds.shuffled(rng)),
        table = clubIds.map { TableRow(it) },
    )

    /** Liga de ida y vuelta con el método del círculo: 18 fechas para 10 clubes. */
    fun roundRobin(ids: List<Int>): List<List<Fixture>> {
        val rotating = ids.toMutableList()
        val n = rotating.size
        val first = (0 until n - 1).map { r ->
            val round = (0 until n / 2).map { i ->
                val a = rotating[i]
                val b = rotating[n - 1 - i]
                if (r % 2 == 0) Fixture(a, b) else Fixture(b, a)
            }
            rotating.add(1, rotating.removeAt(n - 1))
            round
        }
        val second = first.map { round -> round.map { Fixture(it.away, it.home) } }
        return first + second
    }
}

data class NewPlayerInput(
    val firstName: String,
    val lastName: String,
    val country: String,
    val position: Position,
    val foot: Foot,
    val number: Int,
    val look: Appearance,
)
