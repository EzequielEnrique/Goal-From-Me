package com.goalfromme.engine

/**
 * Más ligas reales (mismo formato que en [RealWorld]: Nombre | Sigla | Ciudad | Estadio | Color 1 | Color 2 | Nivel | Estilo).
 * Datos de memoria, aproximados: nombres, ciudades, estadios y colores son reales; los niveles son una estimación.
 */
internal object RealWorldMore {
    const val US = """
Atlanta United|ATL|Atlanta|Mercedes-Benz Stadium|80000A|000000|60|P
Austin FC|AUS|Austin|Q2 Stadium|00B140|000000|54
Charlotte FC|CLT|Charlotte|Bank of America Stadium|1A85C8|000000|54
Chicago Fire|CHI|Chicago|Soldier Field|AF2626|0A2A66|52
FC Cincinnati|CIN|Cincinnati|TQL Stadium|F05323|003087|64|P
Colorado Rapids|COL|Commerce City|Dick's Sporting Goods Park|862633|8BB8E8|52
Columbus Crew|CLB|Columbus|Lower.com Field|FFF200|000000|64|S
FC Dallas|DAL|Frisco|Toyota Stadium|BF0D3E|0A2A66|52
D.C. United|DCU|Washington|Audi Field|000000|EF3E42|50
Houston Dynamo|HOU|Houston|Shell Energy Stadium|FF6B00|101820|52
Inter Miami|MIA|Fort Lauderdale|Chase Stadium|F7B5CD|000000|70|S
LA Galaxy|LAG|Carson|Dignity Health Sports Park|FFFFFF|00245D|62
Los Angeles FC|LAF|Los Ángeles|BMO Stadium|000000|C39E6D|68|P
Minnesota United|MIN|Saint Paul|Allianz Field|8CD2F4|231F20|56
CF Montréal|MTL|Montreal|Stade Saputo|000000|0057B8|48
Nashville SC|NSH|Nashville|Geodis Park|ECE83A|1F1646|56
New England Revolution|NER|Foxborough|Gillette Stadium|0A2240|C8102E|50
New York City FC|NYC|Nueva York|Yankee Stadium|6CACE4|0A2240|58
New York Red Bulls|NYR|Harrison|Sports Illustrated Stadium|ED1E36|FFFFFF|56|P
Orlando City|ORL|Orlando|Inter&Co Stadium|633492|FDE192|58
Philadelphia Union|PHI|Chester|Subaru Park|071B2C|B19B69|60
Portland Timbers|POR|Portland|Providence Park|004812|EBE72B|54
Real Salt Lake|RSL|Sandy|America First Field|B30838|013A81|54
San Diego FC|SDG|San Diego|Snapdragon Stadium|0A2A66|F2C94C|58
San Jose Earthquakes|SJE|San José|PayPal Park|0067B1|000000|48
Seattle Sounders|SEA|Seattle|Lumen Field|5D9741|005695|66|P
Sporting Kansas City|SKC|Kansas City|Children's Mercy Park|93B1D7|002F65|52
St. Louis City|STL|San Luis|Energizer Park|E4002B|0A2A66|54
Toronto FC|TOR|Toronto|BMO Field|B81137|FFFFFF|50
Vancouver Whitecaps|VAN|Vancouver|BC Place|FFFFFF|00245E|60
"""

    const val CO = """
Águilas Doradas|AGU|Rionegro|Estadio Alberto Grisales|FFD100|000000|48
Alianza FC|ALI|Valledupar|Estadio Armando Maestre Pavajeau|FFD100|0057B8|44
América de Cali|AME|Cali|Estadio Olímpico Pascual Guerrero|E4002B|FFFFFF|56
Atlético Bucaramanga|BUC|Bucaramanga|Estadio Américo Montanini|FFD100|009B3A|52
Atlético Nacional|NAC|Medellín|Estadio Atanasio Girardot|00843D|FFFFFF|64|S
Boyacá Chicó|BCH|Tunja|Estadio La Independencia|0A2A66|FFFFFF|44
Deportes Tolima|TOL|Ibagué|Estadio Manuel Murillo Toro|8A1538|FFD100|56
Deportivo Cali|CAL|Palmira|Estadio Deportivo Cali|00843D|FFFFFF|54
Deportivo Pasto|PAS|Pasto|Estadio Departamental Libertad|E4002B|FFD100|46
Deportivo Pereira|PER|Pereira|Estadio Hernán Ramírez Villegas|FFD100|E4002B|48
Internacional de Bogotá|INT|Bogotá|Estadio Metropolitano de Techo|FFFFFF|000000|38
Fortaleza CEIF|FOR|Bogotá|Estadio Metropolitano de Techo|0A2A66|FFFFFF|44
Independiente Medellín|DIM|Medellín|Estadio Atanasio Girardot|E4002B|0A2A66|58
Independiente Santa Fe|SFE|Bogotá|Estadio El Campín|E4002B|FFFFFF|56
Jaguares de Córdoba|JAG|Montería|Estadio Jaraguay|FFD100|0A2A66|44
Junior|JUN|Barranquilla|Estadio Metropolitano Roberto Meléndez|E4002B|FFFFFF|60|P
Cúcuta Deportivo|CUC|Cúcuta|Estadio General Santander|FF0000|000000|40
Llaneros|LLA|Villavicencio|Estadio Bello Horizonte|FFD100|00843D|42
Millonarios|MIL|Bogotá|Estadio El Campín|0A3D91|FFFFFF|62|S
Once Caldas|ONC|Manizales|Estadio Palogrande|FFFFFF|000000|52
"""

    const val CL = """
Audax Italiano|AUD|Santiago|Estadio Bicentenario de La Florida|00843D|FFFFFF|46
Deportes Concepción|DEP|Concepción|Estadio Municipal Alcaldesa Ester Roa Rebolledo|492552|FFFFFF|42
Cobresal|CBS|El Salvador|Estadio El Cobre|FF8200|FFFFFF|46
Colo-Colo|COL|Santiago|Estadio Monumental David Arellano|FFFFFF|000000|62
Coquimbo Unido|COQ|Coquimbo|Estadio Francisco Sánchez Rumoroso|FFD100|000000|52
Universidad de Concepción|UNI|Concepción|Estadio Municipal Alcaldesa Ester Roa Rebolledo|D39D2F|000000|40
Deportes La Serena|SER|La Serena|Estadio La Portada|8A1538|FFFFFF|44
Deportes Limache|LIM|Limache|Estadio Municipal de Limache|FFD100|0A2A66|42
Everton de Viña del Mar|EVE|Viña del Mar|Estadio Sausalito|0A3D91|FFD100|48
Huachipato|HUA|Talcahuano|Estadio CAP|0A2A66|000000|50
Ñublense|ÑUB|Chillán|Estadio Nelson Oyarzún|E4002B|000000|46
O'Higgins|OHI|Rancagua|Estadio El Teniente|8BB8E8|FFFFFF|48
Palestino|PAL|Santiago|Estadio Municipal de La Cisterna|00843D|E4002B|50
Unión La Calera|ULC|La Calera|Estadio Nicolás Chahuán|E4002B|FFFFFF|46
Universidad Católica|UCA|Santiago|Estadio San Carlos de Apoquindo|0A3D91|FFFFFF|58|S
Universidad de Chile|UCH|Santiago|Estadio Nacional Julio Martínez Prádanos|0A3D91|E4002B|60
"""

    const val UY = """
Albion|ALB|Montevideo|Estadio Complejo Rentistas|0A3D91|FFFFFF|42
Boston River|BOS|Montevideo|Estadio Parque Artigas|00843D|FFFFFF|44
Cerro|CER|Montevideo|Estadio Luis Tróccoli|0A3D91|FFFFFF|44
Cerro Largo|CLA|Melo|Estadio Municipal Antonio Ubilla|0A3D91|FFFFFF|46
Danubio|DAN|Montevideo|Estadio Jardines del Hipódromo|FFFFFF|000000|50
Defensor Sporting|DEF|Montevideo|Estadio Luis Franzini|7A2E8E|FFFFFF|52
Deportivo Maldonado|MAL|Maldonado|Estadio Domingo Burgueño|0A3D91|E4002B|42
Juventud de Las Piedras|JUV|Las Piedras|Estadio Parque Artigas|E4002B|FFFFFF|44
Liverpool de Montevideo|LIV|Montevideo|Estadio Belvedere|0A3D91|000000|50
Montevideo City Torque|MCT|Montevideo|Estadio Charrúa|8BB8E8|FFFFFF|50
Montevideo Wanderers|WAN|Montevideo|Estadio Alberto Suppici|FFFFFF|00843D|48
Nacional de Montevideo|NAC|Montevideo|Estadio Gran Parque Central|FFFFFF|0A3D91|62|S
Peñarol|PEN|Montevideo|Estadio Campeón del Siglo|FFD100|000000|62|P
Progreso|PRO|Montevideo|Estadio Parque Abraham Paladino|E4002B|FFD100|42
Racing de Montevideo|RAC|Montevideo|Estadio Osvaldo Roberto|FFFFFF|000000|44
Central Español|CEN|Montevideo|Estadio Parque Palermo|FF0000|000000|38
"""

    const val EC = """
Aucas|AUC|Quito|Estadio Gonzalo Pozo Ripalda|FFD100|E4002B|50
Barcelona SC|BSC|Guayaquil|Estadio Monumental Banco Pichincha|FFD100|000000|58|P
Cumbayá|CUM|Cumbayá|Estadio Olímpico Atahualpa|0A2A66|FFFFFF|40
Delfín|DEL|Manta|Estadio Jocay|0A3D91|FFFFFF|50
Deportivo Cuenca|DCU|Cuenca|Estadio Alejandro Serrano Aguilar|E4002B|FFFFFF|44
El Nacional|ENA|Quito|Estadio Olímpico Atahualpa|E4002B|0A2A66|42
Emelec|EME|Guayaquil|Estadio George Capwell|0A3D91|FFFFFF|56
Guayaquil City|GCI|Guayaquil|Estadio Christian Benítez|FF8200|FFFFFF|42
Independiente del Valle|IDV|Sangolquí|Estadio Banco Guayaquil|000000|0A2A66|64|S
Libertad FC|LIB|Loja|Estadio Reina del Cisne|FFD100|0A2A66|42
LDU Quito|LDU|Quito|Estadio Rodrigo Paz Delgado|FFFFFF|0A2A66|62
Macará|MAC|Ambato|Estadio Bellavista|0A3D91|FFFFFF|46
Mushuc Runa|MUS|Ambato|Estadio Bellavista|0A2A66|FFFFFF|44
Orense|ORE|Machala|Estadio 9 de Mayo|FFD100|00843D|46
Técnico Universitario|TEC|Ambato|Estadio Bellavista|E4002B|0A2A66|50
Universidad Católica del Ecuador|UCE|Quito|Estadio Olímpico Atahualpa|0A3D91|FFFFFF|48
"""

    const val PY = """
Cerro Porteño|CER|Asunción|La Nueva Olla|0A3D91|E4002B|58
Rubio Ñú|RUB|Asunción|Estadio Mauricio Cardozo Ocampo|195D41|FFFFFF|35
Guaraní|GUA|Asunción|Estadio Rogelio Livieres|FFD100|000000|50
Libertad|LIB|Asunción|Estadio Dr. Nicolás Leoz|000000|FFFFFF|58|S
Nacional de Asunción|NAC|Asunción|Estadio Arsenio Erico|E4002B|0A3D91|48
Olimpia|OLI|Asunción|Estadio Manuel Ferreira|FFFFFF|000000|58
Recoleta|REC|Asunción|Estadio Nicolás Leoz|0A3D91|FFFFFF|42
Sportivo San Lorenzo|SPO|Capiatá|Estadio Gunther Vogel|FFFFFF|000000|34
2 de Mayo|MAY|Pedro Juan Caballero|Estadio Monumental Río Parapití|3126BB|FFFFFF|36
Sportivo Ameliano|AME|Capiatá|Estadio Ameliano|E4002B|FFFFFF|42
Sportivo Luqueño|LUQ|Luque|Estadio Feliciano Cáceres|FFD100|0A3D91|44
Sportivo Trinidense|TRI|Asunción|Estadio Martín Torres|FFFFFF|000000|42
"""

    const val PE = """
Alianza Atlético|AAT|Sullana|Estadio Campeones del 36|0A3D91|FFFFFF|42
Alianza Lima|ALI|Lima|Estadio Alejandro Villanueva|0A3D91|FFFFFF|56
Atlético Grau|GRA|Piura|Estadio Miguel Grau|FFFFFF|0A3D91|42
Cienciano|CIE|Cusco|Estadio Garcilaso de la Vega|E4002B|FFFFFF|50
Comerciantes Unidos|COM|Cutervo|Estadio Juan Maldonado Gamarra|FFFFFF|E4002B|40
Cusco FC|CUS|Cusco|Estadio Garcilaso de la Vega|FFD100|000000|48
Deportivo Garcilaso|GAR|Cusco|Estadio Garcilaso de la Vega|E4002B|FFFFFF|44
ADT|ADT|Tarma|Estadio Unión Tarma|FFD100|0A3D91|40
Juan Pablo II College|JPII|Chongoyape|Estadio Complejo Deportivo FPF|FFFFFF|0A3D91|40
Los Chankas|CHA|Andahuaylas|Estadio Los Chankas|0A3D91|FFFFFF|44
Melgar|MEL|Arequipa|Estadio Monumental de la UNSA|E4002B|000000|54
Sport Boys|BOY|Callao|Estadio Miguel Grau|FF69B4|000000|44
Sport Huancayo|HUA|Huancayo|Estadio Huancayo|E4002B|0A3D91|44
Sporting Cristal|CRI|Lima|Estadio Alberto Gallardo|8BB8E8|FFFFFF|56
UTC|UTC|Cajamarca|Estadio Héroes de San Ramón|FFFFFF|E4002B|42
Universitario|UNI|Lima|Estadio Monumental|FFF5C6|8A1538|56|S
"""

    const val NL = """
Ajax|AJA|Ámsterdam|Johan Cruyff Arena|E4002B|FFFFFF|68|S
AZ|AZ|Alkmaar|AFAS Stadion|E4002B|FFFFFF|62
Excelsior|EXC|Róterdam|Van Donge & De Roo Stadion|E4002B|000000|44
FC Groningen|GRO|Groninga|Euroborg|00843D|FFFFFF|48
FC Twente|TWE|Enschede|De Grolsch Veste|E4002B|FFFFFF|60
FC Utrecht|UTR|Utrecht|Stadion Galgenwaard|E4002B|FFFFFF|56
FC Volendam|VOL|Volendam|Kras Stadion|FF8200|000000|40
Feyenoord|FEY|Róterdam|De Kuip|E4002B|FFFFFF|70|P
Fortuna Sittard|FOR|Sittard|Fortuna Sittard Stadion|FFD100|00843D|42
Go Ahead Eagles|GAE|Deventer|De Adelaarshorst|E4002B|FFD100|50
Heerenveen|HEE|Heerenveen|Abe Lenstra Stadion|0A3D91|FFFFFF|52
Heracles|HER|Almelo|Erve Asito|000000|FFFFFF|44
NAC Breda|NAC|Breda|Rat Verlegh Stadion|FFD100|000000|44
NEC|NEC|Nimega|Goffertstadion|E4002B|00843D|52
PEC Zwolle|PEC|Zwolle|MAC³PARK Stadion|0A3D91|FFFFFF|44
PSV|PSV|Eindhoven|Philips Stadion|E4002B|FFFFFF|72|P
Sparta Rotterdam|SPA|Róterdam|Sparta Stadion Het Kasteel|E4002B|FFFFFF|52
Telstar|TEL|Velsen-Zuid|BUKO Stadion|FFFFFF|000000|40
"""

    const val TR = """
Alanyaspor|ALA|Alanya|Bahçeşehir Okulları Stadyumu|FF8200|00843D|50
Antalyaspor|ANT|Antalya|Corendon Airlines Park|E4002B|FFFFFF|48
Beşiktaş|BJK|Estambul|Beşiktaş Park|000000|FFFFFF|66
Eyüpspor|EYU|Estambul|Eyüp Stadyumu|8A1538|FFD100|46
Fatih Karagümrük|KAR|Estambul|Atatürk Olimpiyat Stadyumu|E4002B|000000|46
Fenerbahçe|FEN|Estambul|Ülker Stadyumu|FFD100|0A2A66|72
Galatasaray|GAL|Estambul|RAMS Park|FFA500|E4002B|72|P
Gaziantep|GAZ|Gaziantep|Gaziantep Stadyumu|E4002B|000000|46
Gençlerbirliği|GEN|Ankara|Eryaman Stadyumu|E4002B|000000|44
Göztepe|GOZ|Esmirna|Gürsel Aksel Stadyumu|FFD100|E4002B|52
Kasımpaşa|KAS|Estambul|Recep Tayyip Erdoğan Stadyumu|0A2A66|FFFFFF|48
Kayserispor|KAY|Kayseri|RHG Enertürk Enerji Stadyumu|FFD100|E4002B|46
Kocaelispor|KOC|Kocaeli|Kocaeli Stadyumu|00843D|000000|44
Konyaspor|KON|Konya|Konya Büyükşehir Stadyumu|00843D|FFFFFF|48
Rizespor|RIZ|Rize|Çaykur Didi Stadyumu|00843D|0A3D91|48
Samsunspor|SAM|Samsun|Samsun 19 Mayıs Stadyumu|E4002B|FFFFFF|54
Trabzonspor|TRA|Trabzon|Papara Park|8A1538|8BB8E8|62
Başakşehir|IBF|Estambul|Başakşehir Fatih Terim Stadyumu|FF8200|0A2A66|56
"""

    const val BE = """
Anderlecht|AND|Bruselas|Lotto Park|6C2B91|FFFFFF|62|S
Club Brugge|CLB|Brujas|Jan Breydel|0A3D91|000000|68|P
Cercle Brugge|CER|Brujas|Jan Breydel|00843D|000000|50
Charleroi|CHA|Charleroi|Stade du Pays de Charleroi|000000|FFFFFF|50
Dender|DEN|Denderleeuw|Stade Dender|E4002B|FFFFFF|44
Genk|GNK|Genk|Cegeka Arena|0A3D91|FFFFFF|60
Gent|GNT|Gante|Planet Group Arena|0A3D91|FFFFFF|56
Mechelen|MEC|Malinas|AFAS Stadion|FFD100|E4002B|50
OH Leuven|OHL|Lovaina|King Power at Den Dreef|FFFFFF|00843D|46
RAAL La Louvière|RAA|La Louvière|Stade du Tivoli|00843D|FFD100|40
Royal Antwerp|ANT|Amberes|Bosuilstadion|E4002B|FFFFFF|58
Sint-Truiden|STV|Sint-Truiden|Stayen|FFD100|0A3D91|46
Standard Lieja|STA|Lieja|Stade Maurice Dufrasne|E4002B|FFFFFF|54
Union Saint-Gilloise|USG|Bruselas|Stade Joseph Marien|FFD100|0A3D91|62
Westerlo|WES|Westerlo|Het Kuipje|FFD100|0A3D91|48
Zulte Waregem|ZUL|Waregem|Regenboogstadion|E4002B|00843D|44
"""

    const val SC = """
Aberdeen|ABE|Aberdeen|Pittodrie|E4002B|FFFFFF|50
Celtic|CEL|Glasgow|Celtic Park|00843D|FFFFFF|66|P
Dundee|DUN|Dundee|Dens Park|0A2A66|FFFFFF|44
Dundee United|DUU|Dundee|Tannadice Park|FF8200|000000|48
Falkirk|FAL|Falkirk|Falkirk Stadium|0A2A66|FFFFFF|40
Heart of Midlothian|HEA|Edimburgo|Tynecastle Park|8A1538|FFFFFF|54
Hibernian|HIB|Edimburgo|Easter Road|00843D|FFFFFF|50
Kilmarnock|KIL|Kilmarnock|Rugby Park|0A3D91|FFFFFF|42
Livingston|LIV|Livingston|Almondvale Stadium|FFD100|000000|40
Motherwell|MOT|Motherwell|Fir Park|FFD100|8A1538|46
Rangers|RAN|Glasgow|Ibrox|0A3D91|FFFFFF|62
St Mirren|STM|Paisley|SMiSA Stadium|000000|FFFFFF|44
"""

    const val JP = """
Albirex Niigata|ALB|Niigata|Denka Big Swan Stadium|FF8200|0A3D91|44
Avispa Fukuoka|AVI|Fukuoka|Best Denki Stadium|8A1538|FFFFFF|48
Cerezo Osaka|CER|Osaka|Yodoko Sakura Stadium|FF69B4|0A2A66|54
Fagiano Okayama|FAG|Okayama|City Light Stadium|8A1538|FFFFFF|42
FC Tokyo|TOK|Tokio|Ajinomoto Stadium|0A3D91|E4002B|54
Gamba Osaka|GAM|Suita|Panasonic Stadium Suita|0A3D91|000000|56
Kashima Antlers|KAS|Kashima|Kashima Soccer Stadium|8A1538|FFFFFF|58|P
Kashiwa Reysol|KAW|Kashiwa|SANKYO FRONTIER Kashiwa Stadium|FFD100|000000|54
Kawasaki Frontale|KAF|Kawasaki|Todoroki Athletics Stadium|8BB8E8|000000|60|S
Kyoto Sanga|KYO|Kioto|Sanga Stadium by KYOCERA|7A2E8E|FFFFFF|50
Machida Zelvia|MAC|Machida|Machida GION Stadium|0A3D91|FFD100|54
Nagoya Grampus|NAG|Nagoya|Mizuho Athletics Stadium|E4002B|FFD100|52
Sanfrecce Hiroshima|SAN|Hiroshima|Edion Peace Wing Hiroshima|7A2E8E|FFFFFF|58
Shimizu S-Pulse|SHI|Shizuoka|IAI Stadium Nihondaira|FF8200|FFFFFF|48
Shonan Bellmare|SHO|Hiratsuka|Lemon Gas Stadium Hiratsuka|00B140|FFFFFF|44
Tokyo Verdy|VER|Tokio|Ajinomoto Stadium|00843D|FFFFFF|48
Urawa Red Diamonds|URA|Saitama|Saitama Stadium 2002|E4002B|000000|60
Vissel Kobe|KOB|Kobe|Noevir Stadium Kobe|8A1538|000000|62
Yokohama F. Marinos|YFM|Yokohama|Nissan Stadium|0A3D91|FFFFFF|62|P
Yokohama FC|YFC|Yokohama|NHK Spring Mitsuzawa Stadium|8BB8E8|FFFFFF|42
"""
}
