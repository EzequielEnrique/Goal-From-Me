#!/usr/bin/env python3
"""
Baja de Promiedos (https://www.promiedos.com.ar) los clubes y planteles que usa el juego.

    python3 tools/fetch_promiedos.py [--cache DIR] [--only AR,EN,...] [--delay 0.5]

Hace dos cosas:
  1. Escribe app/src/main/assets/squads/<LIGA>.json: una foto de los planteles (nombre, posición, nacimiento) de cada
     club de las ligas que Promiedos cubre. Es lo que usa el juego sin conexión; con conexión, al empezar una carrera,
     la app vuelve a bajar los planteles y pisa esta foto.
  2. Escribe app/src/main/java/com/goalfromme/engine/RealWorldArLower.kt: los clubes de la Primera Nacional,
     Primera B Metropolitana y Federal A (nombre, ciudad, estadio, colores y nivel).

Las páginas se guardan en --cache para no pedirlas dos veces. Se pide de a una por vez y con pausa.
"""
import argparse
import datetime
import difflib
import json
import os
import re
import subprocess
import sys
import time
import unicodedata

ROOT = os.path.join(os.path.dirname(__file__), "..")
ASSETS = os.path.join(ROOT, "app", "src", "main", "assets", "squads")
ENGINE = os.path.join(ROOT, "app", "src", "main", "java", "com", "goalfromme", "engine")
BASE = "https://www.promiedos.com.ar"
UA = "GoalFromMe-snapshot/1.0 (juego sin fines de lucro; contacto: el autor del juego)"

# Liga del juego -> (slug, id) en Promiedos. Las que no están (NL, TR, BE, SC, JP, SA, EC, PE) no las cubre el sitio.
LEAGUES = {
    "AR": ("liga-profesional", "hc"),
    "BR": ("brasileirao-serie-a", "bbd"),
    "EN": ("premier-league", "h"),
    "ES": ("laliga", "bb"),
    "DE": ("bundesliga", "cf"),
    "IT": ("serie-a", "bh"),
    "FR": ("ligue-1", "df"),
    "PT": ("liga-portugal", "hd"),
    "MX": ("liga-mx", "beb"),
    "CO": ("liga-betplay", "gca"),
    "CL": ("campeonato-nacional", "bdf"),
    "UY": ("uruguayan-championship", "gbh"),
    "PY": ("copa-de-primera", "gcb"),
    "US": ("mls", "bae"),
}
# Divisiones de abajo del fútbol argentino, de la más alta (tier 2 del juego) a la más baja (tier 0).
AR_LOWER = [
    ("AR2", "Primera Nacional", "primera-nacional", "ebj", 2, (44.0, 55.0)),
    ("AR1", "Primera B Metropolitana", "primera-b-metropolitana", "fahh", 1, (38.0, 46.0)),
    ("AR0", "Federal A", "federal-a", "fahi", 0, (33.0, 43.0)),
]
MAX_CLUBS = {"AR0": 36}  # el calendario pide cantidad par

POS = {"Arqueros": "G", "Defensores": "D", "Mediocampistas": "M", "Delanteros": "F"}

# Nombres de Promiedos que no coinciden solos con los nuestros.
ALIASES = {
    ("AR", "Estudiantes de La Plata"): "Estudiantes",
    ("AR", "Talleres de Córdoba"): "Talleres",
    ("AR", "Atl. Tucumán"): "Atlético Tucumán",
    ("AR", "Estudiantes RC"): "Estudiantes de Río Cuarto",
}


# Mismo club, distinto nombre.
ALIASES.update({
    ("DE", "1. FC Köln"): "Colonia",
    ("FR", "PSG"): "Paris Saint-Germain",
    ("MX", "U.A.N.L. - Tigres"): "Tigres UANL",
    ("US", "Sporting KC"): "Sporting Kansas City",
})
# Clubes que suben: así los escribimos nosotros (el nombre de Promiedos es una abreviatura o un nombre legal).
NEW_NAMES = {
    ("EN", "Ipswich"): "Ipswich Town", ("EN", "Coventry"): "Coventry City",
    ("ES", "RC Deportivo"): "Deportivo La Coruña", ("ES", "Racing de Santander"): "Racing Santander", ("ES", "Málaga CF"): "Málaga",
    ("DE", "SV 07 Elversberg"): "Elversberg", ("DE", "SC Paderborn 07"): "Paderborn",
    ("PT", "Maritimo"): "Marítimo", ("PT", "Viseu"): "Académico de Viseu",
    ("CL", "U. de Concepción"): "Universidad de Concepción",
    ("PY", "CS San Lorenzo"): "Sportivo San Lorenzo",
}
ALIASES.update(NEW_NAMES)


def norm(s):
    s = unicodedata.normalize("NFKD", s)
    s = "".join(c for c in s if not unicodedata.combining(c)).lower()
    s = re.sub(r"[^a-z0-9 ]", " ", s)
    stop = {"fc", "cf", "club", "de", "del", "la", "el", "the", "sc", "ac", "as", "cd", "ca", "afc", "bk", "fk", "sv", "rc", "ssc", "us", "ud"}
    return " ".join(w for w in s.split() if w not in stop)


class Http:
    def __init__(self, cache, delay):
        self.cache, self.delay, self.last = cache, delay, 0.0
        os.makedirs(cache, exist_ok=True)

    def page(self, url):
        key = re.sub(r"[^a-zA-Z0-9]+", "_", url.replace(BASE, "")) + ".json"
        path = os.path.join(self.cache, key)
        if os.path.exists(path):
            return json.load(open(path, encoding="utf-8"))
        wait = self.delay - (time.time() - self.last)
        if wait > 0:
            time.sleep(wait)
        html = ""
        for attempt in range(3):
            self.last = time.time()
            html = subprocess.run(["curl", "-s", "-m", "30", "-A", UA, url], capture_output=True, text=True).stdout
            m = re.search(r'<script id="__NEXT_DATA__"[^>]*>(.*?)</script>', html, re.S)
            if m:
                data = json.loads(m.group(1))["props"]["pageProps"]
                data.pop("menuData", None)
                json.dump(data, open(path, "w", encoding="utf-8"), ensure_ascii=False)
                return data
            time.sleep(2 * (attempt + 1))
        print("  sin datos:", url, file=sys.stderr)
        return None


def table_teams(data, group_filter=None):
    """Clubes de las tablas de una liga: [(entidad, puntos por partido)] sin repetir."""
    out, seen = [], set()
    for g in data["data"].get("tables_groups", []):
        if group_filter and g["name"] != group_filter:
            continue
        for t in g["tables"]:
            for r in t["table"]["rows"]:
                o = r["entity"]["object"]
                if o["id"] in seen:
                    continue
                vals = {v["key"]: v["value"] for v in r["values"]}
                gp, pts = float(vals.get("GamePlayed", 0) or 0), float(vals.get("Points", 0) or 0)
                seen.add(o["id"])
                out.append((o, pts / gp if gp else 0.0))
    return out


def team_info(http, ent):
    d = http.page(f"{BASE}/team/{ent['url_name']}/{ent['id']}")
    if not d:
        return None
    data = d["data"]
    stadium = (data.get("stadium") or {}).get("name") or ""
    city = ""
    for it in data.get("team_info", []):
        if it["name"] == "Club de":
            city = it["value"].split(",")[0].strip()
    if not city:
        for it in (data.get("stadium") or {}).get("info", []):
            if it["name"] == "Ciudad":
                city = it["value"].split(",")[0].strip()
    players = []
    for g in (data.get("squad") or {}).get("groups", []):
        pos = POS.get(g["name"])
        if not pos:
            continue
        for r in g["rows"]:
            o = r["entity"]["object"]
            if o.get("is_staff") or not o.get("name"):
                continue
            bd = o.get("birthdate") or ""
            m = re.match(r"(\d\d)/(\d\d)/(\d{4})", bd)
            players.append([o["name"].strip(), (o.get("sname") or "").strip(), pos, f"{m[3]}-{m[2]}-{m[1]}" if m else "", (o.get("num") or "").strip()])
    return {"stadium": stadium, "city": city, "players": players, "colors": ent.get("colors") or {}}


# ------------------------------------------------------------------ nuestros clubes (para emparejar nombres)

def our_clubs():
    """Lee los bloques de texto de RealWorld.kt y RealWorldMore.kt: {clave: [nombre, ...]}."""
    out = {}
    for fn in ("RealWorld.kt", "RealWorldMore.kt"):
        src = open(os.path.join(ENGINE, fn), encoding="utf-8").read()
        for m in re.finditer(r'(?:private |internal )?(?:const )?val (\w+) = """\n(.*?)"""', src, re.S):
            out[m.group(1)] = [l.split("|")[0].strip() for l in m.group(2).strip().splitlines() if "|" in l]
    return out


def match_names(key, ours, theirs):
    """Empareja los nombres de Promiedos con los nuestros. Devuelve ({nuestro: entidad}, [sin pareja nuestros], [sin pareja de ellos])."""
    left = {o["id"]: o for o in theirs}
    pairs, unmatched = {}, []
    ours_n = {n: norm(n) for n in ours}
    # 1) alias y coincidencia exacta.
    for n in ours:
        for oid, o in list(left.items()):
            alias = ALIASES.get((key, o["name"]))
            if (alias and alias == n) or norm(o["name"]) == ours_n[n] or norm(o.get("short_name", "")) == ours_n[n]:
                pairs[n] = o
                del left[oid]
                break
    # 2) lo más parecido, con umbral.
    for n in ours:
        if n in pairs:
            continue
        best, score = None, 0.0
        for oid, o in left.items():
            for cand in (o["name"], o.get("short_name", "")):
                a, b = ours_n[n], norm(cand)
                sc = difflib.SequenceMatcher(None, a, b).ratio()
                if a and b and (a in b or b in a):
                    sc = max(sc, .86)
                if sc > score:
                    best, score = o, sc
        if best is not None and score >= .8:
            pairs[n] = best
            del left[best["id"]]
        else:
            unmatched.append(n)
    return pairs, unmatched, list(left.values())


def block_file(key):
    for fn in ("RealWorld.kt", "RealWorldMore.kt"):
        path = os.path.join(ENGINE, fn)
        if re.search(r'const val %s = """' % key, open(path, encoding="utf-8").read()):
            return path
    return None


def update_list(key, replaced, new_entities, http):
    """Cambia en la lista de la liga los clubes que ya no están por los que subieron (mismo nivel que el que se fue)."""
    path = block_file(key)
    src = open(path, encoding="utf-8").read()
    m = re.search(r'(const val %s = """\n)(.*?)(""")' % key, src, re.S)
    lines = m.group(2).splitlines()
    taken = {l.split("|")[1] for l in lines if "|" in l}
    out = list(lines)
    for old, ent in zip(sorted(replaced, key=lambda n: -float(next(l for l in lines if l.startswith(n + "|")).split("|")[6])), new_entities):
        idx = next(i for i, l in enumerate(out) if l.startswith(old + "|"))
        f = out[idx].split("|")
        info = team_info(http, ent)
        name = NEW_NAMES.get((key, ent["name"]), ent["name"]).strip()
        c1 = (ent.get("colors", {}).get("color") or "#2E7D32").lstrip("#").upper()
        c2 = (ent.get("colors", {}).get("text_color") or "#FFFFFF").lstrip("#").upper()
        if c1 == c2:
            c2 = "FFFFFF" if c1 != "FFFFFF" else "000000"
        city = (info or {}).get("city") or name
        stadium = re.sub(r"\s*\([^)]*\)\s*$", "", (info or {}).get("stadium") or "").strip() or "Estadio de " + city
        out[idx] = f"{name}|{initials(name, taken)}|{city}|{stadium}|{c1}|{c2}|{f[6]}"
        print(f"  {key}: {old} -> {name} ({city}, {stadium}, nivel {f[6]})")
    src = src[:m.start(2)] + "\n".join(out) + "\n" + src[m.end(2):]
    open(path, "w", encoding="utf-8").write(src)


def initials(name, taken):
    words = [w for w in re.findall(r"[A-Za-zÁÉÍÓÚÑáéíóúñ]+", unicodedata.normalize("NFC", name)) if len(w) > 2 or w.isupper()]
    base = unicodedata.normalize("NFKD", " ".join(words) or name)
    base = "".join(c for c in base if not unicodedata.combining(c)).upper()
    letters = re.sub(r"[^A-Z]", "", base)
    cands = [letters[:3]]
    if len(words) >= 2:
        cands.append((words[0][:2] + words[1][:1]).upper())
        cands.append((words[0][:1] + words[1][:2]).upper())
    cands += [letters[:2] + c for c in "XYZWQ"]
    for c in cands:
        c = "".join(ch for ch in unicodedata.normalize("NFKD", c) if not unicodedata.combining(ch)).upper()
        if len(c) == 3 and c not in taken:
            taken.add(c)
            return c
    i = 1
    while f"{letters[:2]}{i}" in taken:
        i += 1
    taken.add(f"{letters[:2]}{i}")
    return f"{letters[:2]}{i}"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--cache", default=os.path.join(ROOT, "build", "promiedos-cache"))
    ap.add_argument("--only", default="")
    ap.add_argument("--delay", type=float, default=0.5)
    ap.add_argument("--update-lists", action="store_true", help="reemplaza en nuestras listas a los clubes que bajaron por los que subieron")
    args = ap.parse_args()
    http = Http(args.cache, args.delay)
    only = set(filter(None, args.only.split(",")))
    ours = our_clubs()
    os.makedirs(ASSETS, exist_ok=True)
    today = datetime.date.today().isoformat()
    names_for = {"AR": "AR", "BR": "BR", "EN": "EN", "ES": "ES", "DE": "DE", "IT": "IT", "FR": "FR", "PT": "PT", "MX": "MX",
                 "CO": "CO", "CL": "CL", "UY": "UY", "PY": "PY", "US": "US"}
    report = []

    # ---- planteles de las ligas de primera
    for key, (slug, lid) in LEAGUES.items():
        if only and key not in only:
            continue
        # En RealWorld*.kt las constantes se llaman AR, BR, EN... o CO, CL... (en RealWorldMore): se busca por clave.
        mine = ours.get(names_for[key])
        league = http.page(f"{BASE}/league/{slug}/{lid}")
        if not league or not mine:
            report.append(f"{key}: sin datos ({'liga' if not league else 'lista propia'})")
            continue
        teams = [t for t, _ in table_teams(league)]
        pairs, miss_ours, miss_theirs = match_names(key, mine, teams)
        if args.update_lists and miss_ours and len(miss_ours) == len(miss_theirs):
            update_list(key, miss_ours, miss_theirs, http)
            ours = our_clubs()
            mine = ours.get(names_for[key])
            pairs, miss_ours, miss_theirs = match_names(key, mine, teams)
        clubs = []
        for n in mine:
            ent = pairs.get(n)
            if not ent:
                continue
            info = team_info(http, ent)
            if not info or not info["players"]:
                miss_ours.append(n + " (sin plantel)")
                continue
            clubs.append({"n": n, "p": f"{ent['url_name']}/{ent['id']}", "pl": info["players"]})
        json.dump({"v": 1, "league": key, "at": today, "clubs": clubs}, open(os.path.join(ASSETS, f"{key}.json"), "w", encoding="utf-8"),
                  ensure_ascii=False, separators=(",", ":"))
        npl = sum(len(c["pl"]) for c in clubs)
        report.append(f"{key}: {len(clubs)}/{len(mine)} clubes, {npl} jugadores. Sin pareja nuestros: {miss_ours}. Sin pareja de Promiedos: {[t['name'] for t in miss_theirs]}")
        print(report[-1], flush=True)

    # ---- divisiones de abajo de Argentina
    lines_kt = []
    for key, title, slug, lid, tier, (qlo, qhi) in AR_LOWER:
        if only and "ARLOW" not in only and key not in only:
            continue
        league = http.page(f"{BASE}/league/{slug}/{lid}")
        if not league:
            report.append(f"{key}: sin datos")
            continue
        group = "Temporada Regular" if key == "AR0" else None
        teams = table_teams(league, group)
        teams.sort(key=lambda t: -t[1])
        limit = MAX_CLUBS.get(key)
        if limit:
            teams = teams[:limit]
        if len(teams) % 2:
            teams = teams[:-1]
        taken, rows, clubs = set(), [], []
        n = len(teams)
        for rank, (ent, ppg) in enumerate(teams):
            info = team_info(http, ent)
            if not info:
                continue
            q = qhi - (qhi - qlo) * rank / max(1, n - 1)
            c1 = (info["colors"].get("color") or "#2E7D32").lstrip("#").upper()
            c2 = (info["colors"].get("text_color") or "#FFFFFF").lstrip("#").upper()
            if c1 == c2:
                c2 = "FFFFFF" if c1 != "FFFFFF" else "000000"
            name = ent["name"].strip()
            city = info["city"] or name
            if city == "Capital Federal":
                city = "Buenos Aires"
            stadium = re.sub(r"\s*\([^)]*\)\s*$", "", info["stadium"] or "").strip() or "Estadio de " + city
            rows.append(f"{name}|{initials(name, taken)}|{city}|{stadium}|{c1}|{c2}|{q:.0f}")
            if info["players"]:
                clubs.append({"n": name, "p": f"{ent['url_name']}/{ent['id']}", "pl": info["players"]})
        lines_kt.append((key, title, tier, rows))
        json.dump({"v": 1, "league": key, "at": today, "clubs": clubs}, open(os.path.join(ASSETS, f"{key}.json"), "w", encoding="utf-8"),
                  ensure_ascii=False, separators=(",", ":"))
        report.append(f"{key} {title}: {len(rows)} clubes, {sum(len(c['pl']) for c in clubs)} jugadores")
        print(report[-1], flush=True)

    if lines_kt and len(lines_kt) == len(AR_LOWER):
        kt = ['package com.goalfromme.engine', '',
              '/** Generado por tools/fetch_promiedos.py: clubes de las divisiones de abajo del fútbol argentino (fuente: Promiedos). */',
              'internal object RealWorldArLower {']
        for key, title, tier, rows in lines_kt:
            kt.append(f'    /** {title} (tier {tier} del juego). */')
            kt.append(f'    const val {key} = """')
            kt += rows
            kt.append('"""')
            kt.append('')
        kt.append('}')
        open(os.path.join(ENGINE, "RealWorldArLower.kt"), "w", encoding="utf-8").write("\n".join(kt) + "\n")
        print("escrito RealWorldArLower.kt")
    print("\n".join(report))


if __name__ == "__main__":
    main()
