package com.goalfromme.world

import com.goalfromme.model.ClubStyle

/** Un club real: nombre, ciudad, estadio, colores de la camiseta titular y nivel (0..100, lo usa el simulador). */
data class RealClub(
    val name: String,
    val short: String,
    val city: String,
    val stadium: String,
    val primary: Long,
    val secondary: Long,
    val quality: Float,
    val style: ClubStyle?,
)

/** Una liga real de primera división, con los clubes de la temporada 2025/26 (Argentina: 2025). */
data class RealLeague(
    val key: String,
    val continent: String,
    val country: String,
    val name: String,
    val clubs: List<RealClub>,
    /** Divisiones de abajo con clubes reales, de la más alta (tier 2 del juego) a la más baja. Las que faltan son inventadas. */
    val lower: List<RealLeague> = emptyList(),
) {
    /** Todas las divisiones con clubes reales, de la primera hacia abajo (la posición 0 es el tier 3 del juego). */
    val divisions: List<RealLeague> get() = listOf(this) + lower

    /** La división de un tier del juego (3 = primera) o null si ese tier es inventado. */
    fun division(tier: Int): RealLeague? = divisions.getOrNull(3 - tier)
}

/**
 * Las ligas reales que se pueden elegir al crear el jugador. Los planteles son ficticios (nombres inventados);
 * lo real son los clubes, sus ciudades, estadios y colores. Los niveles son aproximados.
 *
 * Formato de cada línea: Nombre | Sigla | Ciudad | Estadio | Color 1 | Color 2 | Nivel | Estilo (P presión,
 * C contragolpe, S posesión, F físico, B bloque bajo; opcional).
 */
object RealWorld {
    val CONTINENTS = listOf("Sudamérica", "Europa", "Norteamérica", "Asia")

    internal fun parse(key: String, continent: String, country: String, name: String, text: String): RealLeague {
        val clubs = text.trim().lines().filter { it.isNotBlank() }.map { line ->
            val f = line.split("|").map { it.trim() }
            RealClub(
                name = f[0], short = f[1], city = f[2], stadium = f[3],
                primary = 0xFF000000 or f[4].toLong(16), secondary = 0xFF000000 or f[5].toLong(16),
                quality = f[6].toFloat(),
                style = f.getOrNull(7)?.firstOrNull()?.let {
                    when (it) {
                        'P' -> ClubStyle.PRESION
                        'C' -> ClubStyle.CONTRA
                        'S' -> ClubStyle.POSESION
                        'F' -> ClubStyle.FISICO
                        'B' -> ClubStyle.BLOQUE_BAJO
                        else -> null
                    }
                },
            )
        }
        return RealLeague(key, continent, country, name, clubs)
    }

    val LEAGUES: List<RealLeague> by lazy {
        listOf(
            parse("AR", "Sudamérica", "Argentina", "Liga Profesional", AR).copy(
                lower = listOf(
                    parse("AR", "Sudamérica", "Argentina", "Primera Nacional", RealWorldArLower.AR2),
                    parse("AR", "Sudamérica", "Argentina", "Primera B Metropolitana", RealWorldArLower.AR1),
                    parse("AR", "Sudamérica", "Argentina", "Federal A", RealWorldArLower.AR0),
                ),
            ),
            parse("BR", "Sudamérica", "Brasil", "Brasileirão Série A", BR).copy(lower = listOf(parse("BR", "Sudamérica", "Brasil", "Brasileirão Série B", RealWorldLower.BR2))),
            parse("EN", "Europa", "Inglaterra", "Premier League", EN).copy(lower = listOf(parse("EN", "Europa", "Inglaterra", "Championship", RealWorldLower.EN2))),
            parse("ES", "Europa", "España", "LaLiga", ES).copy(lower = listOf(parse("ES", "Europa", "España", "Segunda División", RealWorldLower.ES2))),
            parse("DE", "Europa", "Alemania", "Bundesliga", DE).copy(lower = listOf(parse("DE", "Europa", "Alemania", "2. Bundesliga", RealWorldLower.DE2))),
            parse("IT", "Europa", "Italia", "Serie A", IT).copy(lower = listOf(parse("IT", "Europa", "Italia", "Serie B", RealWorldLower.IT2))),
            parse("FR", "Europa", "Francia", "Ligue 1", FR).copy(lower = listOf(parse("FR", "Europa", "Francia", "Ligue 2", RealWorldLower.FR2))),
            parse("PT", "Europa", "Portugal", "Primeira Liga", PT),
            parse("MX", "Norteamérica", "México", "Liga MX", MX),
            parse("SA", "Asia", "Arabia Saudita", "Saudi Pro League", SA),
            parse("CO", "Sudamérica", "Colombia", "Liga BetPlay", RealWorldMore.CO),
            parse("CL", "Sudamérica", "Chile", "Primera División de Chile", RealWorldMore.CL),
            parse("UY", "Sudamérica", "Uruguay", "Primera División de Uruguay", RealWorldMore.UY),
            parse("EC", "Sudamérica", "Ecuador", "LigaPro Ecuador", RealWorldMore.EC),
            parse("PY", "Sudamérica", "Paraguay", "Primera División de Paraguay", RealWorldMore.PY),
            parse("PE", "Sudamérica", "Perú", "Liga 1 de Perú", RealWorldMore.PE),
            parse("NL", "Europa", "Países Bajos", "Eredivisie", RealWorldMore.NL),
            parse("TR", "Europa", "Turquía", "Süper Lig", RealWorldMore.TR),
            parse("BE", "Europa", "Bélgica", "Pro League", RealWorldMore.BE),
            parse("SC", "Europa", "Escocia", "Scottish Premiership", RealWorldMore.SC),
            parse("US", "Norteamérica", "Estados Unidos", "MLS", RealWorldMore.US),
            parse("JP", "Asia", "Japón", "J1 League", RealWorldMore.JP),
        )
    }

    fun league(key: String) = LEAGUES.first { it.key == key }

    fun leaguesIn(continent: String) = LEAGUES.filter { it.continent == continent }

    private const val AR = """
Aldosivi|ALD|Mar del Plata|José María Minella|FFD100|00843D|50
Argentinos Juniors|ARG|Buenos Aires|Diego Armando Maradona|E4002B|FFFFFF|58|S
Atlético Tucumán|ATU|San Miguel de Tucumán|Monumental José Fierro|71B7E6|FFFFFF|54
Banfield|BAN|Banfield|Florencio Sola|00843D|FFFFFF|56
Barracas Central|BAR|Buenos Aires|Claudio Chiqui Tapia|C8102E|FFFFFF|52|B
Belgrano|BEL|Córdoba|Julio César Villagra|4EC3E0|FFFFFF|57
Boca Juniors|BOC|Buenos Aires|La Bombonera|003A8F|FFD100|72|F
Central Córdoba|CCO|Santiago del Estero|Alfredo Terrera|FFFFFF|000000|52
Defensa y Justicia|DYJ|Florencio Varela|Norberto Tomaghello|FFD100|00843D|54|P
Estudiantes|EST|La Plata|Jorge Luis Hirschi|E4002B|FFFFFF|65|P
Gimnasia La Plata|GIM|La Plata|Juan Carmelo Zerillo|FFFFFF|0A2A66|55
Gimnasia de Mendoza|GME|Mendoza|Víctor Legrotaglie|FFFFFF|000000|49
Huracán|HUR|Buenos Aires|Tomás Adolfo Ducó|FFFFFF|E4002B|58|S
Independiente|IND|Avellaneda|Libertadores de América|E4002B|FFFFFF|62
Independiente Rivadavia|IRI|Mendoza|Bautista Gargantini|0A3D91|FFFFFF|55
Instituto|INS|Córdoba|Presidente Perón|E4002B|FFFFFF|54
Lanús|LAN|Lanús|Ciudad de Lanús|7A1A2D|FFFFFF|61|S
Newell's Old Boys|NOB|Rosario|Marcelo Bielsa|E4002B|000000|60
Platense|PLA|Vicente López|Ciudad de Vicente López|6B4423|FFFFFF|53|B
Racing Club|RAC|Avellaneda|Presidente Perón|6CC3E8|FFFFFF|66|P
River Plate|RIV|Buenos Aires|Más Monumental|FFFFFF|E4002B|72|S
Rosario Central|ROS|Rosario|Gigante de Arroyito|0A3D91|FFD100|62
San Lorenzo|SLO|Buenos Aires|Pedro Bidegain|0A2A66|B50F2D|62
Estudiantes de Río Cuarto|ERC|Río Cuarto|Ciudad de Río Cuarto|77B8F2|000000|48
Sarmiento|SAR|Junín|Eva Perón|00843D|FFFFFF|51
Talleres|TAL|Córdoba|Mario Alberto Kempes|0A3D91|FFFFFF|63
Tigre|TIG|Victoria|José Dellagiovanna|0A3D91|E4002B|53
Unión|UNI|Santa Fe|15 de Abril|E4002B|FFFFFF|56
Vélez Sarsfield|VEL|Buenos Aires|José Amalfitani|FFFFFF|0A3D91|64
Deportivo Riestra|RIE|Buenos Aires|Guillermo Laza|FFFFFF|000000|48|B
"""

    private const val BR = """
Atlético Mineiro|CAM|Belo Horizonte|Arena MRV|000000|FFFFFF|68
Bahia|BAH|Salvador|Arena Fonte Nova|0057B8|E4002B|64
Botafogo|BOT|Río de Janeiro|Nilton Santos|000000|FFFFFF|70|P
Coritiba|COX|Curitiba|Estádio Major Antônio Couto Pereira|FFFFFF|000000|54
Corinthians|COR|São Paulo|Neo Química Arena|FFFFFF|000000|66
Cruzeiro|CRU|Belo Horizonte|Mineirão|0057B8|FFFFFF|66
Flamengo|FLA|Río de Janeiro|Maracanã|C8102E|000000|76|P
Fluminense|FLU|Río de Janeiro|Maracanã|006B3F|7A1A3A|66|S
Athletico Paranaense|ATH|Curitiba|Ligga Arena|CC0000|FFFFFF|60
Grêmio|GRE|Porto Alegre|Arena do Grêmio|0090D4|000000|64
Internacional|INT|Porto Alegre|Beira-Rio|E4002B|FFFFFF|64
Remo|REM|Belém|Estádio Estadual Jornalista Edgar Augusto Proença|000000|FFFFFF|50
Mirassol|MIR|Mirassol|Maião|FFD100|00843D|54
Palmeiras|PAL|São Paulo|Allianz Parque|006437|FFFFFF|76|P
Red Bull Bragantino|RBB|Bragança Paulista|Nabi Abi Chedid|FFFFFF|E4002B|62|P
Santos|SAN|Santos|Vila Belmiro|FFFFFF|000000|60
São Paulo|SAO|São Paulo|Morumbi|FFFFFF|E4002B|66
Chapecoense|CHA|Chapecó|Arena Condá|F9FBFA|000000|49
Vasco da Gama|VAS|Río de Janeiro|São Januário|000000|FFFFFF|60
Vitória|VIT|Salvador|Barradão|E4002B|000000|52
"""

    private const val EN = """
Arsenal|ARS|Londres|Emirates Stadium|DB0007|FFFFFF|86|S
Aston Villa|AVL|Birmingham|Villa Park|670E36|95BFE5|78|P
Bournemouth|BOU|Bournemouth|Vitality Stadium|DA291C|000000|71|P
Brentford|BRE|Londres|Gtech Community Stadium|E30613|FFFFFF|70
Brighton|BHA|Brighton|Amex Stadium|0057B8|FFFFFF|72|S
Coventry City|COV|Coventry|The Coventry Building Society Arena|99CCFF|000000|62
Chelsea|CHE|Londres|Stamford Bridge|034694|FFFFFF|80
Crystal Palace|CRY|Londres|Selhurst Park|1B458F|C4122E|71|C
Everton|EVE|Liverpool|Hill Dickinson Stadium|003399|FFFFFF|68|F
Fulham|FUL|Londres|Craven Cottage|FFFFFF|000000|69
Leeds United|LEE|Leeds|Elland Road|FFFFFF|1D428A|64|P
Liverpool|LIV|Liverpool|Anfield|C8102E|FFFFFF|87|P
Manchester City|MCI|Mánchester|Etihad Stadium|6CABDD|1C2C5B|88|S
Manchester United|MUN|Mánchester|Old Trafford|DA291C|000000|79|C
Newcastle United|NEW|Newcastle|St James' Park|FFFFFF|000000|77|P
Nottingham Forest|NFO|Nottingham|City Ground|DD0000|FFFFFF|70|C
Sunderland|SUN|Sunderland|Stadium of Light|EB172B|FFFFFF|62
Tottenham Hotspur|TOT|Londres|Tottenham Hotspur Stadium|FFFFFF|132257|79|P
Hull City|HUL|Hull|The MKM Stadium|E96E24|000000|62
Ipswich Town|IPS|Ipswich|Portman Road|0055AA|FFFFFF|63
"""

    private const val ES = """
Alavés|ALA|Vitoria-Gasteiz|Mendizorroza|0761AF|FFFFFF|63|B
Athletic Club|ATH|Bilbao|San Mamés|EE2523|FFFFFF|76|P
Atlético de Madrid|ATM|Madrid|Metropolitano|CB3524|FFFFFF|82|B
Barcelona|BAR|Barcelona|Spotify Camp Nou|A50044|004D98|87|S
Celta de Vigo|CEL|Vigo|Balaídos|8AC3EE|FFFFFF|66
Elche|ELC|Elche|Martínez Valero|FFFFFF|00A650|60
Espanyol|ESP|Cornellà|RCDE Stadium|007FC8|FFFFFF|61
Getafe|GET|Getafe|Coliseum|005999|FFFFFF|64|B
Deportivo La Coruña|DEP|A Coruña|Estadio Abanca-Riazor|EDF0F3|000000|56
Levante|LEV|Valencia|Ciutat de València|B4053F|004D98|59
Racing Santander|RAC|Santander|Campos de Sport de El Sardinero|FFFFFF|000000|54
Osasuna|OSA|Pamplona|El Sadar|D91A21|0A346F|65|F
Rayo Vallecano|RAY|Madrid|Estadio de Vallecas|FFFFFF|E53027|63|P
Real Betis|BET|Sevilla|Benito Villamarín|0BB363|FFFFFF|72|S
Real Madrid|RMA|Madrid|Santiago Bernabéu|FFFFFF|00529F|89|C
Málaga|MAL|Málaga|Estadio La Rosaleda|FFFFFF|000000|55
Real Sociedad|RSO|San Sebastián|Reale Arena|0067B1|FFFFFF|72|S
Sevilla|SEV|Sevilla|Ramón Sánchez-Pizjuán|FFFFFF|D71920|70
Valencia|VAL|Valencia|Mestalla|FFFFFF|FF8000|68
Villarreal|VIL|Villarreal|La Cerámica|FBE100|005187|73|S
"""

    private const val DE = """
Augsburg|AUG|Augsburgo|WWK Arena|BA3733|006633|62|F
Union Berlín|UNB|Berlín|An der Alten Försterei|EB1923|FFFFFF|64|B
Werder Bremen|BRE|Bremen|Weserstadion|1D9053|FFFFFF|65
Borussia Dortmund|BVB|Dortmund|Signal Iduna Park|FDE100|000000|82|P
Eintracht Frankfurt|SGE|Fráncfort|Deutsche Bank Park|E1000F|000000|74|C
Friburgo|SCF|Friburgo|Europa-Park Stadion|D0021B|000000|68
Hamburgo|HSV|Hamburgo|Volksparkstadion|FFFFFF|0069B4|60
Paderborn|PAD|Paderborn|Home Deluxe Arena|121212|FFFFFF|51
Hoffenheim|TSG|Sinsheim|PreZero Arena|1C63B7|FFFFFF|66|P
Colonia|KOE|Colonia|RheinEnergieStadion|FFFFFF|ED1C24|61
RB Leipzig|RBL|Leipzig|Red Bull Arena|FFFFFF|DD0741|76|P
Bayer Leverkusen|B04|Leverkusen|BayArena|E32219|000000|82|S
Mainz 05|M05|Maguncia|Mewa Arena|C3141E|FFFFFF|63|P
Borussia Mönchengladbach|BMG|Mönchengladbach|Borussia-Park|FFFFFF|00A650|65
Bayern München|FCB|Múnich|Allianz Arena|DC052D|0066B2|88|P
Schalke 04|SCH|Gelsenkirchen|VELTINS-Arena|082E75|FFFFFF|56
VfB Stuttgart|VFB|Stuttgart|MHPArena|FFFFFF|E32219|73
Elversberg|ELV|Spiesen-Elversberg|URSAPHARM-Arena an der Kaiserlinde|FFFFFF|000000|50
"""

    private const val IT = """
Atalanta|ATA|Bérgamo|Gewiss Stadium|1E71B8|000000|78|P
Bologna|BOL|Bolonia|Renato Dall'Ara|A21C26|1A2F5E|71
Cagliari|CAG|Cagliari|Unipol Domus|9B0F2D|002B5C|58
Como|COM|Como|Giuseppe Sinigaglia|0F4C9C|FFFFFF|60|S
Monza|MON|Monza|U-Power Stadium|A53341|FFFFFF|52
Fiorentina|FIO|Florencia|Artemio Franchi|5B2A86|FFFFFF|69
Genoa|GEN|Génova|Luigi Ferraris|B5171F|0E2A5C|60
Frosinone|FRO|Frosinone|Stadio Benito Stirpe|EEAE0D|000000|49
Inter|INT|Milán|San Siro|0068A8|000000|85|C
Juventus|JUV|Turín|Allianz Stadium|FFFFFF|000000|80|B
Lazio|LAZ|Roma|Stadio Olimpico|87D8F7|FFFFFF|72
Lecce|LEC|Lecce|Via del Mare|FFD100|E30613|54|B
Milan|MIL|Milán|San Siro|FB090B|000000|79
Napoli|NAP|Nápoles|Diego Armando Maradona|12A0D7|FFFFFF|80|S
Parma|PAR|Parma|Ennio Tardini|FFFFFF|FFD200|57
Venezia|VEN|Venezia|Stadio Pierluigi Penzo|000000|FFFFFF|50
Roma|ROM|Roma|Stadio Olimpico|8E1F2F|F0BC42|76
Sassuolo|SAS|Sassuolo|Mapei Stadium|00A650|000000|60
Torino|TOR|Turín|Olimpico Grande Torino|8B1A2B|FFFFFF|63|F
Udinese|UDI|Údine|Bluenergy Stadium|FFFFFF|000000|59
"""

    private const val FR = """
Angers|ANG|Angers|Raymond Kopa|000000|FFFFFF|55
Auxerre|AUX|Auxerre|Abbé-Deschamps|FFFFFF|0054A6|55
Brest|BRE|Brest|Francis-Le Blé|E30613|FFFFFF|58|P
Le Havre|HAC|Le Havre|Stade Océane|00A1E4|0A2A66|54
Lens|RCL|Lens|Bollaert-Delelis|D7141A|FFD700|66|P
Lille|LIL|Villeneuve-d'Ascq|Pierre-Mauroy|E01E13|1C2C5B|70
Lorient|LOR|Lorient|Le Moustoir|F58220|000000|54
Lyon|OLY|Décines|Groupama Stadium|FFFFFF|1E3C8C|72|S
Marsella|OLM|Marsella|Vélodrome|FFFFFF|2FAEE0|74|P
Le Mans|MAN|Le Mans|Stade Marie-Marvingt|EE1132|000000|46
Mónaco|ASM|Mónaco|Stade Louis II|E30613|FFFFFF|72
Troyes|TRO|Troyes|Stade de l'Aube|005EBD|FFFFFF|48
Niza|NIC|Niza|Allianz Riviera|D0021B|000000|66
Paris FC|PFC|París|Stade Charléty|1C4F9C|FFFFFF|56
Paris Saint-Germain|PSG|París|Parc des Princes|004170|DA291C|85|S
Rennes|REN|Rennes|Roazhon Park|E30613|000000|66
Estrasburgo|RCS|Estrasburgo|La Meinau|0099D6|FFFFFF|62
Toulouse|TFC|Toulouse|Stadium de Toulouse|4B2E83|FFFFFF|58
"""

    private const val PT = """
Alverca|ALV|Alverca do Ribatejo|Complexo Desportivo FC Alverca|E30613|FFFFFF|50
Arouca|ARO|Arouca|Estádio Municipal de Arouca|FFD200|0A2A66|52
Académico de Viseu|ACA|Viseu|Estádio do Fontelo|0A0A0A|FFFFFF|40
Benfica|SLB|Lisboa|Estádio da Luz|E30613|FFFFFF|82|P
Braga|SCB|Braga|Estádio Municipal de Braga|E30613|FFFFFF|70
Casa Pia|CPI|Lisboa|Estádio Pina Manique|FFFFFF|000000|52|B
Estoril|EST|Estoril|Estádio António Coimbra da Mota|FFD200|0A2A66|55
Estrela da Amadora|EAM|Amadora|Estádio José Gomes|E30613|00843D|50
Famalicão|FAM|Vila Nova de Famalicão|Estádio Municipal 22 de Junho|0A3D91|FFFFFF|55
Gil Vicente|GIL|Barcelos|Estádio Cidade de Barcelos|E30613|0A2A66|56
Moreirense|MOR|Moreira de Cónegos|Parque de Jogos Comendador Joaquim de Almeida Freitas|00843D|FFFFFF|52
Nacional|NAC|Funchal|Estádio da Madeira|000000|FFFFFF|52
Porto|FCP|Oporto|Estádio do Dragão|0A3D91|FFFFFF|80|P
Rio Ave|RAV|Vila do Conde|Estádio dos Arcos|00843D|FFFFFF|54
Santa Clara|SCL|Ponta Delgada|Estádio de São Miguel|E30613|FFFFFF|52
Sporting CP|SCP|Lisboa|Estádio José Alvalade|00843D|FFFFFF|81|S
Marítimo|MAR|Funchal|Estádio do Marítimo|076445|FFFFFF|44
Vitória de Guimarães|VSC|Guimarães|Estádio Dom Afonso Henriques|FFFFFF|000000|62|P
"""

    private const val MX = """
América|AME|Ciudad de México|Estadio Ciudad de los Deportes|FFD100|0A2A66|72|P
Atlas|ATS|Guadalajara|Estadio Jalisco|C8102E|000000|58
Atlético San Luis|ASL|San Luis Potosí|Estadio Alfonso Lastras|E4002B|0A2A66|54
Cruz Azul|CAZ|Ciudad de México|Estadio Olímpico Universitario|0A3D91|FFFFFF|68|S
Guadalajara|GDL|Zapopan|Estadio Akron|C8102E|FFFFFF|66
Juárez|JUA|Ciudad Juárez|Estadio Olímpico Benito Juárez|00843D|000000|52
León|LEO|León|Estadio León|00843D|FFFFFF|60
Atlante|ATL|Cancún|Estadio Andrés Quintana Roo|5A0000|FFFFFF|46
Monterrey|MTY|Guadalupe|Estadio BBVA|0A2A66|FFFFFF|70|S
Necaxa|NEC|Aguascalientes|Estadio Victoria|C8102E|FFFFFF|54
Pachuca|PAC|Pachuca|Estadio Hidalgo|FFFFFF|0A3D91|64
Puebla|PUE|Puebla|Estadio Cuauhtémoc|FFFFFF|0A3D91|53
Pumas UNAM|PUM|Ciudad de México|Estadio Olímpico Universitario|0A2A66|C9A227|62|P
Querétaro|QRO|Querétaro|Estadio Corregidora|0A3D91|000000|51
Santos Laguna|SAN|Torreón|Estadio Corona|00843D|FFFFFF|56
Tigres UANL|TIG|San Nicolás de los Garza|Estadio Universitario|FFD100|0A3D91|71|P
Tijuana|TIJ|Tijuana|Estadio Caliente|C8102E|000000|54
Toluca|TOL|Toluca|Estadio Nemesio Díez|C8102E|FFFFFF|68
"""

    private const val SA = """
Al-Ahli|AHL|Yeda|Estadio Rey Abdullah|00843D|FFFFFF|74|S
Al-Ettifaq|ETT|Dammam|Estadio Príncipe Mohamed bin Fahd|00843D|FFFFFF|62
Al-Fateh|FAT|Al-Hasa|Estadio Príncipe Abdullah bin Jalawi|00A650|FFFFFF|52
Al-Fayha|FAY|Al-Majmaah|Estadio Al-Majma'ah|F58220|000000|52
Al-Hazem|HAZ|Ar Rass|Estadio Al-Hazem|E4002B|FFFFFF|48
Al-Hilal|HIL|Riad|Kingdom Arena|0057B8|FFFFFF|82|S
Al-Ittihad|ITT|Yeda|Estadio Rey Abdullah|FFD100|000000|76
Al-Khaleej|KHA|Saihat|Estadio Príncipe Mohamed bin Fahd|FFD100|0A2A66|50
Al-Kholood|KHO|Ar Rass|Estadio Al-Hazem|E4002B|FFFFFF|48
Al-Najma|NAJ|Unaizah|Estadio Al-Najma|FFD100|0A2A66|46
Al-Nassr|NAS|Riad|Al-Awwal Park|FFD100|0A2A66|79|C
Al-Okhdood|OKH|Najrán|Estadio Príncipe Hathloul|FFFFFF|000000|47
Al-Qadsiah|QAD|Al Khubar|Estadio Aramco|FFD100|0A2A66|64
Al-Riyadh|RIY|Riad|Estadio Príncipe Faisal bin Fahd|0057B8|FFFFFF|48
Al-Shabab|SHB|Riad|Estadio Príncipe Faisal bin Fahd|FFFFFF|00843D|58
Al-Taawoun|TAA|Buraidah|Estadio Rey Abdullah (Buraidah)|FFD100|E4002B|56
Damac|DAM|Khamis Mushait|Estadio Príncipe Sultan bin Abdulaziz|E4002B|FFFFFF|50
Neom|NEO|Tabuk|Estadio Príncipe Sultan bin Abdulaziz|0A3D91|FFFFFF|46
"""
    // ---- clubes "invitados": rivales de copas continentales de países que no tienen liga elegible.

    val GUEST_POOLS: Map<String, RealLeague> by lazy {
        mapOf("AFC" to parse("AFC", "Asia", "Qatar", "AFC", AFC_POOL))
    }

    private const val AFC_POOL = """
Al Sadd|SAD|Doha|Estadio Jassim bin Hamad|8A1538|FFFFFF|60
Al Duhail|DUH|Doha|Estadio Abdullah bin Khalifa|8A1538|FFFFFF|56
Ulsan HD|ULS|Ulsan|Munsu Football Stadium|0057B8|FFD100|60
Jeonbuk Hyundai|JEO|Jeonju|Jeonju World Cup Stadium|00843D|FFD100|58
Pohang Steelers|POH|Pohang|Steel Yard|E4002B|000000|56
Shanghai Port|SHP|Shanghái|Estadio Pudong|E4002B|FFFFFF|54
Persepolis|PER|Teherán|Estadio Azadi|E4002B|FFFFFF|56
Buriram United|BUR|Buriram|Chang Arena|0A3D91|E4002B|52
"""
}
