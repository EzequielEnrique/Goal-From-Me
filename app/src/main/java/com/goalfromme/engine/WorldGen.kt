package com.goalfromme.engine

import com.goalfromme.model.Attr
import com.goalfromme.world.RealLeague
import com.goalfromme.world.RealWorld
import com.goalfromme.model.Appearance
import com.goalfromme.model.Career
import com.goalfromme.model.CareerMode
import com.goalfromme.model.Philosophy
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
import kotlin.math.abs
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
        "México", "Brasil", "España", "Inglaterra", "Alemania", "Italia", "Francia", "Portugal", "Arabia Saudita",
        "Costa Rica", "Honduras", "Guatemala", "El Salvador", "República Dominicana",
    )

    /** Nombres y apellidos por país de los clubes reales (todos inventados al combinarlos). */
    private class Pool(val first: List<String>, val last: List<String>)
    private val POOLS = mapOf(
        "Brasil" to Pool(
            listOf("Gabriel", "Matheus", "Lucas", "Pedro", "Rafael", "Thiago", "Felipe", "Vinícius", "Bruno", "Gustavo", "Caio", "Davi"),
            listOf("Silva", "Souza", "Oliveira", "Santos", "Lima", "Pereira", "Costa", "Ribeiro", "Almeida", "Barbosa", "Rocha", "Martins", "Nascimento", "Carvalho", "Teixeira", "Moreira", "Cardoso", "Araújo", "Campos", "Duarte", "Freitas", "Gomes", "Nunes", "Pinto", "Vieira"),
        ),
        "Inglaterra" to Pool(
            listOf("Jack", "Harry", "Oliver", "George", "Charlie", "Jamie", "Callum", "Ryan", "Liam", "Tom", "Declan", "Kyle"),
            listOf("Smith", "Taylor", "Walker", "Wright", "Hughes", "Turner", "Parker", "Bennett", "Clarke", "Hall", "Cooper", "Ward", "Morgan", "Bailey", "Murray", "Fletcher", "Grant", "Harrison", "Knight", "Lawson", "Mills", "Newton", "Palmer", "Reid", "Shaw"),
        ),
        "España" to Pool(
            listOf("Álvaro", "Pablo", "Sergio", "Adrián", "Iker", "Dani", "Raúl", "Hugo", "Marc", "Jorge", "Aitor", "Unai"),
            listOf("García", "Fernández", "López", "Martínez", "Sánchez", "Pérez", "Gómez", "Ruiz", "Díaz", "Moreno", "Romero", "Navarro", "Torres", "Domínguez", "Gil", "Serrano", "Blanco", "Molina", "Castro", "Ortega", "Rubio", "Marín", "Iglesias", "Delgado", "Cano"),
        ),
        "Alemania" to Pool(
            listOf("Lukas", "Jonas", "Finn", "Leon", "Felix", "Niklas", "Moritz", "Tim", "Jan", "Max", "Paul", "Luca"),
            listOf("Müller", "Schmidt", "Schneider", "Fischer", "Weber", "Meyer", "Wagner", "Becker", "Hoffmann", "Schulz", "Koch", "Richter", "Klein", "Wolf", "Neumann", "Schwarz", "Zimmermann", "Braun", "Krüger", "Hartmann", "Lange", "Werner", "Krause", "Lehmann", "Köhler"),
        ),
        "Italia" to Pool(
            listOf("Matteo", "Lorenzo", "Alessandro", "Andrea", "Francesco", "Davide", "Federico", "Simone", "Luca", "Marco", "Nicolò", "Riccardo"),
            listOf("Rossi", "Russo", "Ferrari", "Esposito", "Bianchi", "Romano", "Colombo", "Ricci", "Marino", "Greco", "Bruno", "Gallo", "Conti", "De Luca", "Costa", "Giordano", "Mancini", "Rizzo", "Lombardi", "Moretti", "Barbieri", "Fontana", "Santoro", "Mariani", "Rinaldi"),
        ),
        "Francia" to Pool(
            listOf("Lucas", "Hugo", "Théo", "Louis", "Nathan", "Enzo", "Maxime", "Antoine", "Kylian", "Clément", "Romain", "Jules"),
            listOf("Martin", "Bernard", "Dubois", "Thomas", "Robert", "Richard", "Petit", "Durand", "Leroy", "Moreau", "Simon", "Laurent", "Lefebvre", "Michel", "Garcia", "David", "Bertrand", "Roux", "Vincent", "Fournier", "Morel", "Girard", "André", "Mercier", "Dupont"),
        ),
        "Portugal" to Pool(
            listOf("João", "Rodrigo", "Tiago", "Diogo", "Gonçalo", "André", "Rúben", "Nuno", "Pedro", "Miguel", "Bernardo", "Duarte"),
            listOf("Silva", "Santos", "Ferreira", "Pereira", "Oliveira", "Costa", "Rodrigues", "Martins", "Jesus", "Sousa", "Fernandes", "Gonçalves", "Gomes", "Lopes", "Marques", "Alves", "Almeida", "Ribeiro", "Pinto", "Carvalho", "Teixeira", "Moreira", "Correia", "Mendes", "Nunes"),
        ),
        "México" to Pool(
            listOf("Santiago", "Diego", "Emiliano", "Jesús", "Luis", "Carlos", "Miguel", "Raúl", "Hirving", "Edson", "Orbelín", "Uriel"),
            listOf("Hernández", "García", "Martínez", "López", "González", "Rodríguez", "Pérez", "Sánchez", "Ramírez", "Flores", "Gómez", "Díaz", "Reyes", "Morales", "Cruz", "Ortiz", "Gutiérrez", "Chávez", "Ramos", "Ruiz", "Mendoza", "Aguilar", "Castillo", "Vargas", "Herrera"),
        ),
        "Países Bajos" to Pool(
            listOf("Daan", "Sem", "Luuk", "Jesse", "Thijs", "Bram", "Finn", "Ruben", "Joost", "Mees", "Stijn", "Tim"),
            listOf("de Jong", "Janssen", "de Vries", "van den Berg", "Bakker", "Visser", "Smit", "Meijer", "de Boer", "Mulder", "de Groot", "Bos", "Vos", "Peters", "Hendriks", "van Leeuwen", "Dekker", "Brouwer", "de Wit", "Dijkstra", "Kuipers", "Verhoeven"),
        ),
        "Turquía" to Pool(
            listOf("Mehmet", "Emre", "Burak", "Kerem", "Arda", "Yusuf", "Cem", "Okan", "Barış", "Hakan", "Serkan", "Efe"),
            listOf("Yılmaz", "Kaya", "Demir", "Şahin", "Çelik", "Yıldız", "Öztürk", "Aydın", "Özdemir", "Arslan", "Doğan", "Kılıç", "Aslan", "Çetin", "Kara", "Koç", "Kurt", "Özkan", "Şimşek", "Polat", "Erdoğan", "Güneş"),
        ),
        "Bélgica" to Pool(
            listOf("Lars", "Thibaut", "Arne", "Yannick", "Maxime", "Sander", "Jens", "Kevin", "Brent", "Simon", "Ruben", "Nicolas"),
            listOf("Peeters", "Janssens", "Maes", "Jacobs", "Mertens", "Willems", "Claes", "Goossens", "Wouters", "De Smet", "Dubois", "Lambert", "Dupont", "Martens", "Vermeulen", "Hermans", "Aerts", "Smets", "Segers", "Van Damme", "Leclercq", "Declercq"),
        ),
        "Escocia" to Pool(
            listOf("Callum", "Lewis", "Ross", "Craig", "Euan", "Fraser", "Gregor", "Scott", "Ewan", "Angus", "Duncan", "Cameron"),
            listOf("MacDonald", "Campbell", "Stewart", "Robertson", "Reid", "Murray", "Ross", "Hamilton", "Graham", "Kerr", "Anderson", "Fraser", "Gordon", "Bell", "Boyd", "Cameron", "Henderson", "Wallace", "Munro", "Sinclair", "Gibson", "Duncan"),
        ),
        "Japón" to Pool(
            listOf("Haruto", "Ren", "Sota", "Yuto", "Kaito", "Daiki", "Takumi", "Ryota", "Shun", "Kenta", "Hiroki", "Naoki"),
            listOf("Sato", "Suzuki", "Takahashi", "Tanaka", "Watanabe", "Ito", "Yamamoto", "Nakamura", "Kobayashi", "Kato", "Yoshida", "Yamada", "Sasaki", "Matsumoto", "Inoue", "Kimura", "Hayashi", "Shimizu", "Saito", "Mori", "Ikeda", "Hashimoto"),
        ),
        "Estados Unidos" to Pool(
            listOf("Tyler", "Jordan", "Brandon", "Cole", "Ethan", "Jake", "Logan", "Mason", "Nick", "Connor", "Zach", "Dylan"),
            listOf("Johnson", "Williams", "Brown", "Davis", "Miller", "Wilson", "Moore", "Anderson", "Thomas", "Jackson", "Martin", "Thompson", "White", "Harris", "Clark", "Lewis", "Robinson", "Walker", "Young", "Allen", "King", "Wright"),
        ),
        "Arabia Saudita" to Pool(
            listOf("Salem", "Mohammed", "Abdullah", "Saud", "Fahad", "Khalid", "Nasser", "Faisal", "Turki", "Yasser", "Ali", "Hassan"),
            listOf("Al-Dawsari", "Al-Shehri", "Al-Faraj", "Al-Owais", "Al-Abed", "Al-Bulayhi", "Al-Ghannam", "Al-Harbi", "Al-Najei", "Al-Malki", "Al-Qahtani", "Al-Zahrani", "Al-Mutairi", "Al-Otaibi", "Al-Amri", "Al-Habsi", "Al-Sulaiti", "Al-Bishi", "Al-Jassim", "Al-Rashid", "Al-Subaie", "Al-Yami", "Al-Shamrani", "Al-Mansour", "Al-Saad"),
        ),
    )

    fun firstFor(country: String) = POOLS[country]?.first ?: FIRST
    fun lastFor(country: String) = POOLS[country]?.last ?: LAST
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
        if (club.squad.size >= 14) return fromSquad(club)
        val rng = Random(club.seed)
        val used = mutableSetOf<String>()
        val firsts = Names.firstFor(club.country)
        val lasts = Names.lastFor(club.country)
        return LINES.mapIndexed { i, line ->
            var last: String
            do { last = lasts[rng.nextInt(lasts.size)] } while (!used.add(last))
            val first = firsts[rng.nextInt(firsts.size)]
            val base = if (line >= 3) club.attack else if (line == 2) club.quality else club.defense
            val spread = if (i >= 11) rng.nextInt(-8, 1) else rng.nextInt(-5, 6)
            NpcPlayer("$first $last", last, if (i == 0) 1 else i + 1, (base + spread).coerceIn(25f, 94f), line)
        }
    }

    /** Once titulares y seis suplentes sacados del plantel real: los mejores de cada línea, con la misma forma de siempre. */
    private fun fromSquad(club: Club): List<NpcPlayer> {
        val pool = club.squad.groupBy { it.line }.mapValues { (_, l) -> l.sortedByDescending { it.skill }.toMutableList() }
        val taken = HashSet<String>()
        return LINES.mapIndexed { i, line ->
            val pick = pool[line]?.firstOrNull { taken.add(it.name) }
                ?: club.squad.filter { it.name !in taken }.minByOrNull { abs(it.line - line) * 100 - it.skill }?.also { taken.add(it.name) }
                ?: club.squad.first()
            NpcPlayer(pick.name, pick.short, i + 1, pick.skill, line)
        }
    }

    fun keeper(club: Club) = of(club).first { it.line == 0 }
}

object WorldGen {
    private val TIER_RANGE = listOf(40f to 52f, 50f to 60f, 59f to 70f, 69f to 85f)

    /** Piso y variación de cada estadística de un jugador nuevo (antes 28 y 8: arrancaban en media ~36 y se sentía sin vida). */
    const val START_BASE = 36f
    const val START_SPREAD = 9f
    const val CLUBS_PER_LEAGUE = 10

    fun newCareer(input: NewPlayerInput, seed: Long): Career {
        val rng = Random(seed)
        val real = input.realLeague?.let { RealWorld.league(it) }
        var clubs = if (real == null) generateClubs(rng) else generateRealClubs(real, rng)
        // Rivales de las copas continentales (clubes de otras ligas); no forman parte de ninguna liga del juego.
        if (real != null) clubs = clubs + Competitions.guestClubs(real.key, clubs.size, rng)
        clubs = Prestige.assign(clubs)
        val leagues = (0..3).map { tier ->
            val name = real?.division(tier)?.name ?: TIER_NAMES[tier]
            makeLeague(tier, clubs.filter { it.tier == tier }.map { it.id }, rng, name)
        }
        val manager = input.mode == CareerMode.DT
        val player = makePlayer(input, rng).let { if (manager) it.copy(ageDays = DtEngine.DT_START_AGE_DAYS) else it }
        // Arrancas en un club un poco mejor que tú: hay que ganarse el lugar. Con un club real, en el que elegiste.
        // El DT que empieza de abajo agarra cualquier club chico de la última división.
        val picked = if (real != null) clubs.firstOrNull { it.tier == input.realTier && it.tier <= 3 && it.name == input.realClub && it.country.isNotEmpty() } else null
        val startClub = picked ?: if (manager) clubs.filter { it.tier == 0 }.let { it[rng.nextInt(it.size)] }
        else clubs.filter { it.tier == 0 }.minBy { kotlin.math.abs(it.quality - (player.overall + 2.5f)) }
        val isReal = picked != null
        val career = Career(
            seed = seed,
            player = player,
            clubs = clubs,
            leagues = leagues,
            clubId = startClub.id,
            stats = SeasonStats(season = 1, clubName = startClub.name, tier = startClub.tier, startOverall = player.overall),
            chapter = if (picked != null) picked.tier + 1 else 1,
            contract = if (manager) DtEngine.contractFor(startClub, 1) else Contracts.initial(startClub, player, isReal),
            realWorld = if (isReal) real?.key else null,
            mode = input.mode,
            diary = listOf(
                DiaryEntry(
                    0,
                    when {
                        manager -> "Capítulo 1: El banco de ${startClub.name}"
                        isReal -> "Capítulo 1: La camiseta de ${startClub.name}"
                        else -> "Capítulo 1: El pibe nuevo"
                    },
                    when {
                        manager -> "${player.fullName}, ${player.age} años, firma como director técnico de ${startClub.name} (${startClub.city}). " +
                            "Un plantel que no eligió, una dirigencia que espera resultados y una idea de juego: ${input.philosophy.label.lowercase()}."
                        isReal -> "${player.fullName}, ${player.age} años, firma su primer contrato con ${startClub.name} (${startClub.city}). " +
                            "Le dan el ${player.number} y un lugar entre los suplentes de la ${real?.division(startClub.tier)?.name ?: real?.name}. Todo está por ganarse."
                        else -> "${player.fullName}, ${player.age} años, llega a ${startClub.name}. Le dan una camiseta " +
                            "con el ${player.number} y un lugar en el fondo del banco. Nadie lo conoce todavía."
                    },
                    DiaryKind.HITO,
                ),
            ),
        )
        // Copas de la primera temporada: según el nivel del club. Y el primer sueldo, que se cobra el día que se firma
        // (el día 0 es día de pago, pero la carrera ya arranca en él y `advanceDay` no lo vuelve a pasar).
        val paid = career.copy(money = career.money + career.contract.monthlyWage)
        val withCups = if (isReal) paid.copy(cups = Competitions.setup(paid, Competitions.rankByQuality(paid), rng)) else paid
        return if (manager) DtEngine.start(withCups, input.philosophy) else withCups
    }

    /** Clubes de la liga real en la categoría más alta, y tres divisiones ficticias debajo. */
    private fun generateRealClubs(real: RealLeague, rng: Random): List<Club> {
        val out = ArrayList<Club>()
        real.clubs.forEachIndexed { i, rc ->
            val style = rc.style ?: Names.STYLES[((rc.name.hashCode() % 5) + 5) % 5]
            val tilt = when (style) {
                ClubStyle.PRESION, ClubStyle.CONTRA -> 1.5f
                ClubStyle.BLOQUE_BAJO, ClubStyle.FISICO -> -1.5f
                else -> rng.nextFloat() * 2f - 1f
            }
            out += Club(
                id = i, name = rc.name, short = rc.short, city = rc.city, stadium = rc.stadium, tier = 3,
                attack = rc.quality + tilt, defense = rc.quality - tilt, style = style,
                primary = rc.primary, secondary = rc.secondary, seed = rng.nextLong(), country = real.country,
            )
        }
        // Abajo: las divisiones reales que haya (Argentina tiene tres, otras ligas una) y las que faltan, inventadas.
        val real2 = real.lower.take(3)
        real2.forEachIndexed { i, div ->
            val tier = 2 - i
            div.clubs.forEach { rc ->
                val style = rc.style ?: Names.STYLES[((rc.name.hashCode() % 5) + 5) % 5]
                val tilt = rng.nextFloat() * 3f - 1.5f
                out += Club(
                    id = out.size, name = rc.name, short = rc.short, city = rc.city, stadium = rc.stadium, tier = tier,
                    attack = rc.quality + tilt, defense = rc.quality - tilt, style = style,
                    primary = rc.primary, secondary = rc.secondary, seed = rng.nextLong(), country = real.country,
                )
            }
        }
        val invented = 2 - real2.size
        return if (invented >= 0) out + generateClubs(rng, 0..invented, startId = out.size) else out
    }

    private fun makePlayer(input: NewPlayerInput, rng: Random): PlayerState {
        val priorities = com.goalfromme.model.OVERALL_WEIGHTS.getValue(input.position)
        // Todos arrancan modestos (36–47, un poco más en lo que importa a su puesto): un pibe de club chico, pero no un
        // inútil. Después, con algo de suerte, sobresale una estadística: casi siempre una sola, algunas veces dos y muy
        // rara vez tres. Si no hay suerte, el jugador arranca parejo.
        val attrs = Attr.entries.associateWith { a -> START_BASE + rng.nextFloat() * START_SPREAD + (priorities[a] ?: 0f) * 8f }.toMutableMap()
        val weights = Attr.entries.associateWith { 1f + (priorities[it] ?: 0f) * 6f }.toMutableMap()
        fun boost(low: Float, high: Float) {
            val total = weights.values.sum()
            var t = rng.nextFloat() * total
            val pick = (weights.entries.firstOrNull { e -> t -= e.value; t <= 0f } ?: weights.entries.first()).key
            attrs[pick] = attrs.getValue(pick) + low + rng.nextFloat() * (high - low)
            weights.remove(pick)
        }
        // No todos tienen un punto fuerte: más o menos 6 de cada 10 sí; el resto arranca parejo.
        if (rng.nextFloat() < .6f) {
            boost(14f, 24f)
            if (rng.nextFloat() < .14f) boost(8f, 14f)
            if (rng.nextFloat() < .02f) boost(6f, 10f)
        }
        return PlayerState(
            firstName = input.firstName,
            lastName = input.lastName,
            nickname = input.nickname.trim(),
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

    private fun generateClubs(rng: Random, tiers: IntRange = 0..3, startId: Int = 0): List<Club> {
        val towns = Names.TOWNS.shuffled(rng).toMutableList()
        val clubs = mutableListOf<Club>()
        var id = startId
        for (tier in tiers) {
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

    fun makeLeague(tier: Int, clubIds: List<Int>, rng: Random, name: String = TIER_NAMES[tier]): League = League(
        tier = tier,
        name = name,
        clubIds = clubIds,
        rounds = roundRobin(clubIds.shuffled(rng)),
        table = clubIds.map { TableRow(it) },
    )

    /**
     * Calendario con el método del círculo, siempre de [com.goalfromme.model.ROUNDS_PER_SEASON] fechas: para 10 clubes
     * es ida y vuelta completa; en ligas más grandes (20 o 30 clubes) cada uno juega 18 de los partidos posibles.
     */
    fun roundRobin(ids: List<Int>, rounds: Int = com.goalfromme.model.ROUNDS_PER_SEASON): List<List<Fixture>> {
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
        val all = first + second
        return List(rounds) { all[it % all.size] }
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
    /** Clave de la liga real (AR, EN…) y nombre del club elegido; null para empezar de abajo con clubes ficticios. */
    val realLeague: String? = null,
    val realClub: String? = null,
    /** División del club elegido: 3 la primera; en Argentina también 2 (Primera Nacional), 1 (Primera B Metropolitana) y 0 (Federal A). */
    val realTier: Int = 3,
    /** Cómo lo nombra el relator; vacío = el apellido. */
    val nickname: String = "",
    /** Jugador (lo de siempre) o director técnico. */
    val mode: CareerMode = CareerMode.JUGADOR,
    /** Solo para el DT: su idea de juego. */
    val philosophy: Philosophy = Philosophy.EQUILIBRADA,
)
