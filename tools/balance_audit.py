#!/usr/bin/env python3
"""Auditoría de balance de Rites & Paths (método de la sección 10 del documento v2).

Cada fila (clase, subclase, raza o subraza) se puntúa de 0 a 10 en cuatro ejes y el total es su media:

* Movilidad y Utilidad: valoración de diseño (entrada a mano).
* Resistencia: vida efectiva contra golpes de 15 con la fórmula de armadura vanilla (por defecto; Improved Armor ya
  no está en el pack) o la curva de Improved Armor (--flat: K = 18, 1,5 puntos por EPF), como media geométrica entre equipo
  de hierro (15/0) y de diamante (20/8) con el muro de Armadura aplicado y Protección (--epf), por el factor de escudo
  1 + 0,5 / ((1 + 2w)(1 + w)). Puntuación = 2 * log2(HP / 10).
* DPS: índice frente a un jugador sin clase (1,00). Puntuación = 3 + 4 * (índice - 1).

Las razas y subrazas no tienen DPS ni resistencia propios: se aplican sus modificadores a la clase media y se puntúa la
diferencia. Tiers por diferencia con la media de su grupo: S >= +8 %, A >= +3 %, B dentro de +-3 %, C >= -8 %, D < -8 %.

Uso: python3 tools/balance_audit.py [--markdown] [--flat] [--epf N]
Todos los valores son estimaciones de diseño, no medidas en el juego. Cambia las tablas de abajo al medir.
"""
import math
import sys

# ---------------------------------------------------------------- fórmulas


# Curva de armadura: vanilla (por defecto) o Improved Armor (--flat). EPF general de las piezas: --epf N
# (16 = Protección IV ×4, por defecto; 0 = sin encantar). Bárbaro y Monje llevan su equipo de clase de diamante
# encantado (no apaga sus pasivas desarmadas).
MODE = "flat" if "--flat" in sys.argv else "vanilla"  # 07-12-2026: Improved Armor fuera del pack
EPF = float(sys.argv[sys.argv.index("--epf") + 1]) if "--epf" in sys.argv else 16.0
def _van(armor, tough, dmg=15.0, epf=0.0):
    eff = max(armor / 5.0, armor - dmg / (2.0 + tough / 4.0))
    return (1.0 - min(20.0, eff) / 25.0) * (1.0 - min(20.0, epf) / 25.0)
def _flat(armor, tough, dmg=15.0, epf=0.0):
    a = max(armor / 5.0, armor - dmg / (2.0 + tough / 4.0)) if armor > 0 else armor
    A = max(a + 1.5 * min(epf, 20.0), 0.0)
    return 1.0 - A / (A + 18.0)
def reduction(armor, tough, dmg=15.0, epf=None):
    e = EPF if epf is None else epf
    return _flat(armor, tough, dmg, e) if MODE == "flat" else _van(armor, tough, dmg, e)
def armor_ratio(armor, tough, epf):
    # Los valores de vida efectiva fijados a mano se midieron con vanilla sin encantar; este factor los pasa al modo
    # actual (factor de vida efectiva del modo actual frente a la base de la auditoría (vanilla sin encantar)
    return (1.0 / reduction(armor, tough, epf=epf)) / (1.0 / _van(armor, tough))
def geared_ratio(mult_a=1.0, mult_t=1.0, wall=0.0):
    a = 1 - wall
    r1 = armor_ratio(15 * mult_a * a, 0, EPF); r2 = armor_ratio(20 * mult_a * a, 8 * mult_t * a, EPF)
    return (r1 * r2) ** 0.5


def shield_factor(w):
    return 1.0 + 0.5 / ((1.0 + 2.0 * w) * (1.0 + w))


def ehp_geared(hp, armor_wall, shield_wall, extra=1.0):
    """Vida efectiva con equipo normal (hierro y diamante) y los muros de la clase."""
    a = 1.0 - armor_wall
    iron = hp / reduction(15 * a, 0 * a)
    diamond = hp / reduction(20 * a, 8 * a)
    return math.sqrt(iron * diamond) * shield_factor(shield_wall) * extra


def ehp_fixed(hp, armor, tough, shield_wall, extra=1.0):
    """Vida efectiva con una armadura fija (Bárbaro y Monje sin equipo)."""
    return hp / reduction(armor, tough, epf=0) * shield_factor(shield_wall) * extra


def res_score(ehp):
    return 2.0 * math.log2(ehp / 10.0)


def dps_score(idx):
    return 3.0 + 4.0 * (idx - 1.0)


def row(name, mob, ehp, idx, util, note=""):
    r, d = res_score(ehp), dps_score(idx)
    return dict(name=name, mob=mob, ehp=ehp, idx=idx, util=util, res=r, dps=d,
                total=(mob + r + d + util) / 4.0, note=note)


# ---------------------------------------------------------------- Monje (rev. 2.20-2.21)
# Fuego +8 % por carga (+25 % con Puño) sobre un suelo del 72 % del DPS objetivo; objetivo = índice 1,17 (espada de
# diamante en Epic Fight, como en la rev. 2.17). Piedra +1,4 / +0,8 por carga (+25 % con Piel) sobre 8/2 (antes 13/4). Agua +3 %.

MONK_TARGET = 1.17


def monk(charges):
    fire = 0.72 * (1 + charges * 0.08 * 1.25) * MONK_TARGET
    armor = 8 + charges * 1.4 * 1.25  # 07-12-2026: rasgo 8/2 (antes 13/4)
    tough = 2 + charges * 0.8 * 1.25
    stone = 20 / reduction(min(30, armor + 1), min(20, tough), epf=EPF) * shield_factor(1.0)  # Escudos −100 %
    water = charges * 3 * 1.25
    return fire, stone, water


M5_FIRE, M5_STONE, _ = monk(5)
M10_FIRE, M10_STONE, _ = monk(10)

# ---------------------------------------------------------------- Maestro del Giro (29-11-2026)
# La fila del 25-11 (índice 1,55) se midió con el impacto al 110 % de la espada de hierro y el manejo de entonces (vuelo
# 1,8 bloques/tic, alcance 20, vuelta 1,5, cooldown de retorno 0,6 s: ciclo de ~45 tics por bola). Ahora el impacto es
# del 65 % (26-11: ÷3,4; 29-11: ×2) y el ciclo de ~40 tics (vuelo 1,3, alcance 16, vuelta 2,2, cooldown 0,35 s).

SPIN_IMPACT_THEN, SPIN_IMPACT_NOW = 1.10, 0.80  # 0,80: revisión de balance del 29-11-2026
SPIN_IDX = 1.55 * SPIN_IMPACT_NOW / SPIN_IMPACT_THEN * 45 / 40

# ---------------------------------------------------------------- clases (nivel 30)
# (nombre, movilidad, vida efectiva, índice DPS, utilidad, nota)

CLASSES = [
    row("Mago", 3, ehp_geared(16, .25, .50), 2.05, 6.5),
    row("Paladín", 2.5, 122.5 * geared_ratio(1.45, 1.6), 1.15, 7, "vida 24, Baluarte y Provocación (valor de la rev. 2.7)"),
    row("Bárbaro", 5, 56.5 * armor_ratio(17, 6, EPF), 1.75, 4, "Piel de Hierro 16/6 (valor de la rev. 2.7); el muro de Armadura no le afecta sin armadura"),
    row("Pícaro", 6, ehp_geared(17, .40, .70), 1.49, 7),
    row("Ranger", 5, ehp_geared(20, 0, .30), 1.61, 6.25, "+0,25 de utilidad por los conjuros de flecha sin muro"),
    row("Monje (5 cargas)", 5.5, M5_STONE, M5_FIRE, 7.5, "rev. 2.20: Fuego, Piedra y Agua con su rama llena"),
    row("Clérigo", 3, ehp_geared(22, .25, .50), 1.2, 9, "curación de grupo; DPS según equipo"),
    row("Bardo", 4.5, ehp_geared(18, .30, .55), 1.35, 9, "combo medio 20, Compás e instrumento raro; auras de grupo"),
    row("Druida", 5, ehp_geared(13, .30, .70) + 48 * 0.8 * 1.3 / 1.6, 1.45, 8,
        "rev. 2.23: vida −35 %; forma de bestia de ~30 HP ×1,3 al nivel 30 (+1 %/nivel, vida aparte)"),
    # Ingeniero (27-11-2026, sin medir): Racha Perfecta (+15 % de media), recarga perfecta (+15 % el 60 % del tiempo),
    # Puntería y Cartuchera, y las activas del tronco. El índice es frente a un jugador sin clase con la misma arma: la
    # ventaja propia de las armas de Create: Gunsmithing (gatling) queda fuera (ver la lectura).
    row("Ingeniero", 4.5, ehp_geared(20, .20, .50), 1.15 * (1 + .15 * .6) * 1.05 * 1.10 * 1.05, 7,
        "sin medir; munición fabricada (+50 % a mano) para el servidor"),
    row("Maestro del Giro (exp.)", 6, ehp_geared(18, .30, .60), SPIN_IDX, 6,
        "experimental: fuera de la media; impacto al 65 % de la espada (29-11)"),
]

# ---------------------------------------------------------------- subclases (nivel 40)

SUBCLASSES = [
    ("Mago", row("Cronomante", 3.5, 30.3 * geared_ratio(wall=.25), 2.10, 7.5)),
    ("Mago", row("Elementalista", 3, 28.2 * geared_ratio(wall=.25), 2.30, 7.5, "sin naturaleza ni sagrada (−0,1 de DPS)")),
    ("Mago", row("Mago de Batalla", 3, 44.0 * geared_ratio(wall=.25), 2.00, 6.5, "sin naturaleza en Filo Imbuido")),
    # Subclases rehechas el 29-11-2026 (adenda de subclases tras la prueba de juego); estimaciones sin medir.
    # Égida Proyectada: muro frontal de armadura × 3 de vida (~60 con diamante) que para proyectiles y mobs, también para
    # los aliados de detrás; cúpula 5 s con el Baluarte; 5 cargas = aturdir. Con el muro vas al 30 % y no atacas.
    ("Paladín", row("Égida Proyectada", 2.5, 122.5 * 1.22 * geared_ratio(1.45, 1.6), 1.12, 9.5,
                    "muro de luz frontal; protege al grupo; no ataca con él puesto")),
    # Tierra Consagrada: quieto, aliados −20 % de daño y 0,5 de vida/s, enemigos −30 % de velocidad, sin empuje; muralla
    # de luz 5 s con el Baluarte. −15 % de velocidad y nada fuera del círculo (~75 % del combate dentro).
    ("Paladín", row("Tierra Consagrada", 2.0, 122.5 * (1 + .75 * .32) * geared_ratio(1.45, 1.6), 1.15, 9,
                    "zona de grupo; sin Tenacidad")),
    # Juggernaut: +60 % de vida; Impulso (hasta +40 % al siguiente golpe, ~+6 % de DPS) y estampar 10 % de la vida máxima
    # con aturdimiento de 1,5 s; −20 % de salto y nada peor (−0,5 de movilidad).
    ("Paladín", row("Juggernaut de Carga", 4.0, 183.8 * geared_ratio(1.45, 1.6), 1.20 * 1.06, 6.5,
                    "Impulso y estampar contra paredes")),
    ("Bárbaro", row("Indestructible", 5, 110.1 * armor_ratio(17, 6, EPF), 1.75, 6)),
    ("Bárbaro", row("Berserker Suicida", 6, 67.7 * armor_ratio(17, 6, EPF), 2.16, 5)),
    # Huésped de la Plaga: saciado, +2 de alcance y 10 % de robo de vida; hambriento, −0,5/s y +15 %; el parásito
    # suelto (simbiosis, roer, nido) vale utilidad.
    ("Bárbaro", row("Huésped de la Plaga", 5, 62.1 * 1.10 * armor_ratio(17, 6, EPF), 2.00 * 1.05, 6.5,
                    "robo de vida saciado; parásito suelto")),
    ("Pícaro", row("Cambiarrostros", 6, ehp_geared(17, .40, .70) * 1.1, 1.49, 9,
                   "rev. 2.20: sin Paso de Sombra; infiltración e información (+10 % de vida efectiva por agro evitado)")),
    # Doble de sombras: 8 s de agro, cambio de sitio y crítico por la espalda asegurado contra quien lo persigue (~+12 %);
    # si lo rompen, −40 % de la barra de Sigilo.
    ("Pícaro", row("Ilusionista de Sombras", 7.5, 35.4 * 1.05 * geared_ratio(wall=.40), 1.48 * 1.12, 8.5,
                   "Doble de sombras")),
    # Hechizo en la hoja: el conjuro guardado sale sin fallo con +25 % (+50 % desde invisibilidad); 2 % de maná/s y el
    # contragolpe al recibir un golpe.
    ("Pícaro", row("Hoja Arcana", 6, 23.5 * 0.95 * geared_ratio(wall=.40), 1.55 * 1.12, 8, "Hechizo en la hoja")),
    ("Ranger", row("Maestro de Bestias", 5, 65.2 * geared_ratio(), 2.14, 7)),
    # Flecha Garfio: tirones de hasta 24 bloques (te lleva o trae al mob), suspendido 1,5 s al tensar en el aire (+25 %
    # ese disparo, ~30 % de los disparos); en el suelo tensa un 15 % más despacio.
    ("Ranger", row("Flecha Garfio", 9, 57.6 * 1.05 * geared_ratio(), 1.61 * (.3 * 1.25 + .7 / 1.15), 7.5,
                   "antes Explorador Ágil")),
    ("Ranger", row("Francotirador", 5, 50.1 * geared_ratio(), 2.05, 5)),
    # Danza Aérea: sin el +30 % de velocidad ni el salto extra; levanta en Agua, +8 %/golpe en el aire (hasta +40 %) y
    # estrellar hasta 8; −15 % en el suelo (~60 % del combate en el aire).
    ("Monje", row("Danza Aérea (5 cargas)", 6.0, M5_STONE * 1.10, M5_FIRE * (.6 * 1.25 + .4 * .85) * 1.03, 8,
                  "antes Maestro de la Brisa")),
    ("Monje", row("Palma Pesada (5 cargas)", 5.5, M5_STONE * 54.7 / 47.4, M5_FIRE * 1.13 / 1.05, 7.5)),
    # Fusión Elemental: postura secundaria con media carga y efecto de pareja (Vapor, Magma −10 % de armadura, Barro
    # enraíza); sin las reducciones del Trimundial; 8 cargas como máximo que se pierden el doble de rápido.
    ("Monje", row("Fusión Elemental (5 cargas)", 5.5, M5_STONE * 1.05, M5_FIRE * 1.07, 8.5, "antes Guardián Trimundial")),
    ("Clérigo", row("Ángel", 5, ehp_geared(22, .25, .50) * 1.15, 1.2, 9.5, "vuelo 10 s, Halo y purga")),
    ("Clérigo", row("Mártir", 3, ehp_geared(24.2, .25, .50) * 1.1, 1.2, 9.5, "Sacrificio sin cooldown; Resolución")),
    ("Clérigo", row("Intercesor", 4, ehp_geared(22, .25, .50) * 1.2, 1.2, 9, "cura a distancia; cuerpo −40 % de daño")),
    ("Bardo", row("Cantor de Guerra", 4.5, ehp_geared(18, .30, .55), 1.65, 8.5, "+30 % con combo 30, Golpe Resonante")),
    ("Bardo", row("Encantador", 4.5, ehp_geared(18, .30, .55) * 1.1, 1.35, 9.5, "controles +50 %, Hechizar")),
    ("Bardo", row("Juglar", 4.5, ehp_geared(18, .30, .55), 1.45, 9.5, "3 ranuras más, Recital")),
    ("Druida", row("Círculo de la Luna", 6, ehp_geared(13, .30, .70) + 48 * 0.8 * 1.4 / 1.6 * 1.2, 1.6, 8,
                   "formas en 1 s sin reserva; rev. 2.23: conserva el % de vida al cambiar")),
    ("Druida", row("Forma Sobrenatural", 5, ehp_geared(13, .30, .70) + 48 * 0.8 * 1.4 / 1.6 * 0.85, 1.75, 8.5,
                   "conjuros en forma; formas −15 %")),
    ("Druida", row("Escultor", 5.5, ehp_geared(13, .30, .70) + 60 * 0.8 * 1.4 / 1.6, 1.6, 8, "quimeras de 4 partes")),
    # Energía del Caballo: Ball Breaker (+50 % de un golpe, atraviesa la fila, doble de Giro) cada ~4 s de galope;
    # a pie −15 % (~60 % del combate montado).
    ("Maestro del Giro (exp.)", row("Energía del Caballo", 7.5, ehp_geared(18, .30, .60), SPIN_IDX * (.6 * 1.12 + .4 * .85), 6.5,
                                    "montado; Ball Breaker")),
    # Visión de Escaneo: la cabeza es crítico seguro (~+12 % con +20 % de daño crítico), el brazo pone Debilidad II 3 s
    # (−8 de daño cuerpo a cuerpo: casi anula a los mobs de cuerpo a cuerpo) y la pierna Lentitud III; ve a través de
    # las paredes; escanear gasta Giro (−3 %).
    ("Maestro del Giro (exp.)", row("Visión de Escaneo", 6, ehp_geared(18, .30, .60) * 1.30, SPIN_IDX * 1.12 * 0.97, 8,
                                    "Debilidad II casi permanente al objetivo")),
    # Trampero: hilos (40 % y Lentitud II), Giro por mina, cadena +25 % por mina; una mina menos.
    ("Maestro del Giro (exp.)", row("Trampero de Giro", 6, ehp_geared(18, .30, .60) * 1.15, SPIN_IDX * 1.065 * 1.10, 7.5,
                                    "minas e hilos")),
    # Ingeniero (sin medir). Pistolero: +20 % de cadencia con armas ligeras, Duelista +20 % al retado (~60 % del daño),
    # −10 % de su daño; Abanico y Ojo Muerto.
    ("Ingeniero", row("Pistolero", 5, ehp_geared(20, .20, .50) * 1.07, CLASSES[-2]["idx"] * 1.20 * 1.12 * 1.05, 6.5,
                      "duelista de armas ligeras")),
    # Artillero: Cañón Caliente (hasta +20 % de cadencia, +12 % de media), Bombardeo y Modo Asedio; +10 % de velocidad y
    # aguante al empuje con armas pesadas.
    ("Ingeniero", row("Artillero", 4.5, ehp_geared(20, .20, .50) * 1.08, CLASSES[-2]["idx"] * 1.12 * 1.08 * 1.05, 7,
                      "fuego pesado")),
    # Artificiero: torretas con tu arma y tu munición (~+40 %), minas (hasta 16) y alambre de espino (vida efectiva).
    ("Ingeniero", row("Artificiero", 4, ehp_geared(20, .20, .50) * 1.20, CLASSES[-2]["idx"] * 1.40, 9,
                      "torretas, minas y trinchera")),
]

# ---------------------------------------------------------------- razas y subrazas (rango 3)
# Modificadores sobre la clase media: (movilidad +, factor de vida efectiva, factor de DPS, utilidad +, nota).

RACES = [
    ("Humano", 0, 1.08, 1.08, 0.5, "muro −50 % (≈ +8 % en el eje del muro elegido) y rasgos base −50 %"),
    ("Orco", 0, 1.10 * 1.15, 1.0, 0, "+10 % de vida y una muerte evitada por vida (≈ +15 %); hitbox mayor"),
    ("Enano", -0.5, 1.0, 1.0, 1.0, "minería y Fortuna; −10 % de velocidad; hitbox menor (+5 % de esquiva)"),
    ("Elfo", 0.5, 1.0, 1.0, 0.5, "hojas como camino y refugio; no come carne ni pescado"),
    ("Goblin", 0.5, 0.75 * 1.25, 1.0, 1.0, "−25 % de vida, pero hitbox −50 % (≈ +25 % de golpes fallados); Suerte y Saqueo"),
    ("Tritón", 0.5, 0.95, 1.0, 1.0, "agua: respiración, nado y minería; +30 % de daño de fuego"),
    ("Infernal", 0, 1.10, 1.08, 0, "inmune al fuego; conjuros de fuego raciales (con muro); golems y precios"),
    ("No-muerto", 0, 1.30, 1.0, 0, "1 HP/s de regeneración (cortada 3 s al recibir daño); sol y sin pociones de curación"),
    ("Slime", 1.0, 0.85 * 1.05, 1.0, 0, "sin caída, rebote y salto doble; −15 % de vida y +50 % de empuje recibido"),
    ("Coloso", -1.0, 2.0 * 0.85, 1.05, 1.0, "+100 % de vida, hitbox ×2 y +50 % de detección; minería en área y alcance"),
    ("Dracónido", 0, 1.08, 1.10, 0, "resistencia de su elemento (≈ +8 %) y aliento canalizado (con muro)"),
    ("Centauro", 1.25, 0.95, 1.08, 0.5, "+55 % de velocidad sin tope (29-11: antes +65 %) y embestida; hitbox de caballo; lleva a un aliado"),
]

SUBRACES = [
    ("Humano", "Polivalente", 0, 1.0, 1.04, 0.5),
    ("Humano", "Especialista", 0, 1.0, 1.08, 0),
    ("Humano", "Autodidacta", 0, 1.0, 1.0, 0.5),
    ("Orco", "Pétreo", 0, 1.25, 1.0, 0),
    ("Orco", "Devorador", 0, 1.10, 1.08, 0.5),
    ("Orco", "Caudillo", 0, 1.05, 1.0, 1.0),
    ("Enano", "Profundidades", 0, 1.0, 1.0, 1.0),
    ("Enano", "Herrero", 0, 1.0, 1.0, 1.0),
    ("Enano", "Demoledor", 0, 1.0, 1.0, 1.5),
    ("Elfo", "Oscuro", 0, 1.15, 1.0, 1.0),
    ("Elfo", "Arcano", 0, 1.03, 1.05, 1.0),
    ("Elfo", "Silvano", 0, 1.0, 1.0, 1.0),
    ("Goblin", "Jinete de Lobo", 1.0, 1.05, 1.05, 0),
    ("Goblin", "Ladrón", 0, 1.0, 1.0, 1.0),
    ("Goblin", "Chatarrero", 0, 1.08, 1.0, 1.0),
    ("Tritón", "Pescador", 0, 1.0, 1.0, 1.0),
    ("Tritón", "Moldeador", 0, 1.05, 1.03, 1.0),
    ("Tritón", "Abisal", 0, 1.05, 1.0, 1.0),
    ("Infernal", "Nativo", 0, 1.05, 1.0, 1.0),
    ("Infernal", "Fundidor", 0.5, 1.0, 1.0, 1.0),
    ("Infernal", "Pirómano", 0, 1.0, 1.10, 0),
    ("No-muerto", "Vampiro", 0, 1.15, 1.0, 0),
    ("No-muerto", "Esqueleto", 0, 1.20, 1.0, 0),
    ("No-muerto", "Espectro", 0.5, 1.10, 1.0, 0.5),
    ("Slime", "Enjambre", 0.5, 1.30, 1.0, 0),
    ("Slime", "Resorte", 1.5, 1.0, 1.0, 0),
    ("Slime", "Mitótico", 0, 0.85 * 1.35, 1.0, 0),
    ("Slime", "Viscoso", 1.0, 1.0, 1.05, 0.5),
    ("Coloso", "Porteador", -0.5, 1.0, 1.0, 1.5),
    ("Coloso", "Titán", 0, 1.25, 1.10, 0),
    ("Dracónido", "Fuego", 0, 1.03, 1.03, 0.5),
    ("Dracónido", "Hielo", 0, 1.05, 1.0, 0.5),
    ("Dracónido", "Eléctrico", 0, 1.05, 1.05, 0.5),
    ("Dracónido", "Veneno", 0, 1.05, 1.05, 0),
    ("Dracónido", "Ácido", 0, 1.05, 1.08, 0),
    ("Dracónido", "Agua", 0.5, 1.05, 1.0, 0.5),
    ("Centauro", "Pegaso", 1.0, 1.0, 1.0, 0),
    ("Centauro", "Unicornio", 0, 1.05, 1.03, 0.75),  # 29-11: aura de maná +35 %, curación +30 % (antes +50/+50)
    ("Centauro", "Guerrero", 0, 1.0, 1.15, 0),
]


# ---------------------------------------------------------------- kit de conjuros de Iron's
# Los conjuros de movilidad y defensa de Iron's (Teletransporte, Paso Helado, Embestida Ardiente, Golpe Voltaico,
# Ascensión, Paso de Sangre, Evasión, Velo Abisal, Paro Cardíaco, Escudo, Invisibilidad...) escalan con su nivel, no con
# el poder de hechizo: el muro de Magia no los recorta y cualquier clase puede lanzarlos. Lo que cambia es cuántas veces:
# maná, regeneración, recarga y cargas gratis. Factor por clase: (movilidad +, vida efectiva ×, utilidad +).
# Las curaciones sagradas propias (Curación, Curación Mayor, Fortalecer) cuentan como vida efectiva del Clérigo y del
# Paladín. Las subclases heredan el factor de su clase.

SPELL_KIT = {
    "Mago": (3.0, 1.40, 1.5),       # 400 de maná, −25 % de recarga, Conjuros Gratuitos: Evasión casi permanente
    "Clérigo": (1.5, 1.50, 0.5),    # 400 de maná; Alas de Ángel y Prisa; curaciones propias sin muro
    "Paladín": (0.5, 1.15, 0.0),    # sagrada sin muro, pero ~100 de maná
    "Bardo": (1.0, 1.15, 0.5),      # maná de instrumentos; resto de escuelas con muro
    "Druida": (1.0, 1.15, 0.5),     # Piel de Roble sin muro; reserva de maná en forma
    "Pícaro": (0.5, 1.05, 0.5),     # ~100 de maná (Hoja Arcana: ver abajo)
    "Ranger": (0.5, 1.05, 0.5),
    "Bárbaro": (0.5, 1.05, 0.5),
    "Monje": (0.5, 1.05, 0.5),
    "Maestro del Giro (exp.)": (0.5, 1.05, 0.5),
    "Ingeniero": (0.5, 1.05, 0.5),  # muro de Magia −50 %
}
# Subclases con más maná o recarga que su clase.
SUBCLASS_KIT = {"Hoja Arcana": (1.0, 1.15, 0.5)}


def kit_for(name):
    for k, v in SPELL_KIT.items():
        if name.startswith(k):
            return v
    return (0, 1, 0)


def apply_kit(r, kit):
    dm, fr, du = kit
    return row(r["name"], min(10, r["mob"] + dm), r["ehp"] * fr, r["idx"], min(10, r["util"] + du), r["note"])


# Correcciones de clase que el modelo general no ve (se aplican también a sus subclases).
# Bárbaro: crítico del 35 % (no 30 %) con multiplicador ×2,0 → DPS ×1,35/1,30.
# Pícaro: crítico del 25 % con ×2,25 (Filo), compensado en parte por el crítico seguro desde sigilo (DPS ×0,98), y el
# sigilo le quita agro (los mobs casi no lo ven): +25 % de vida efectiva.
CLASS_FIX = {"Bárbaro": (1.0, 1.35 / 1.30), "Pícaro": (1.25, 0.98)}


def apply_fix(r, group):
    fr, fd = CLASS_FIX.get(group, (1.0, 1.0))
    return row(r["name"], r["mob"], r["ehp"] * fr, r["idx"] * fd, r["util"], r["note"])


# Rev. 2.22 (subidas aplicadas): (movilidad +, vida efectiva ×, DPS ×, utilidad +).
# Paladín: Castigo Divino, cada 4.º golpe +40 % sagrado (×2 contra no-muertos y Nether) → DPS ×1,10.
# Bárbaro: Sed de Sangre 10 → 15 % (vida ×1,05), Furia Berserker 60 → 45 s (DPS ×1,04) y el grito hace huir 2 s (+1 util).
# Paladín: velocidad del rasgo base −10 % → −5 % (+0,25 de movilidad).
# Pícaro: sigilo con drenaje del 8 %/s (12,5 s en vez de 10 s): vida efectiva ×1,08.
REV222_CLASS = {"Paladín": (0.25, 1.0, 1.10, 0), "Bárbaro": (0, 1.05, 1.04, 1.0), "Pícaro": (0, 1.08, 1.0, 0)}
# (Bastión: Tenacidad, DPS ×1,10; se quitó con Tierra Consagrada el 29-11-2026.)
# Francotirador: Camuflaje (vida ×1,2, +1 util) y Marca de Mira, +50 % al siguiente disparo (DPS ×1,08, +0,5 util).
# Bardo: Cantor de Guerra, Golpe Resonante hasta el 100 % (DPS ×1,06); Encantador, Contagio a 5 y Hechizar 6 s
# (vida ×1,05 y +0,25 util); Juglar, Recital con ICD de 12 s (DPS ×1,04 y +0,25 util).
REV222_SUB = {"Francotirador": (0, 1.2, 1.08, 1.5),
              "Cantor de Guerra": (0, 1.0, 1.06, 0), "Encantador": (0, 1.05, 1.0, 0.25), "Juglar": (0, 1.0, 1.04, 0.25),
              # Vínculo de Sangre: el enemigo vinculado sufre el 25 % de lo que recibe el Mártir; protege a un aliado.
              "Mártir": (0, 1.0, 1.15, 0.5),
              # Ángel Guardián: anula el primer golpe letal del aliado por el que reza (60 s por aliado).
              "Intercesor": (0, 1.05, 1.0, 1.0)}

# Rev. 2.23 (bajadas de las altas): (movilidad +, ×vida, ×DPS, utilidad +)
REV223_CLASS = {"Mago": (0, 1.0, 0.95, 0)}  # rama Reserva +300 -> +250 de maná
# Revisión Improved Armor (26-11-2026): el Paladín ya aguanta ~2 veces lo que el Mago; se compensa con ataque y utilidad.
# Sin −5 % de velocidad (+0,25 de movilidad); Castigo Divino cada 3 golpes y +50 % (antes 4 y +40 %): DPS ×1,061;
# Provocación −30 % de daño durante 6 s (antes −20 % y 4 s): +1,5 de utilidad (protege al grupo).
REVIA_CLASS = {"Paladín": (0.25, 1.0, (1 + 0.5 / 3) / (1 + 0.4 / 4), 0.0)}  # 07-12-2026: Provocación vuelve a −20 % y 4 s
REV223_SUB = {"Elementalista": (0, 1.0, 0.96, 0),      # recarga −10 % -> −6 %
              "Cronomante": (0, 1.0, 0.97, 0.25),       # lanzamiento −15 % -> −10 %; Parada Temporal 2 s
              "Berserker Suicida": (0, 0.85, 0.92, 0)}  # +25 % -> +15 % de daño; Furia 5 s fijos


def apply_rev(r, key, table):
    dm, fr, fd, du = table.get(key, (0, 1.0, 1.0, 0))
    return row(r["name"], min(10, r["mob"] + dm), r["ehp"] * fr, r["idx"] * fd, min(10, r["util"] + du), r["note"])


CLASSES = [apply_rev(apply_rev(apply_rev(apply_fix(apply_kit(r, kit_for(r["name"])), r["name"]), r["name"], REV222_CLASS),
                               r["name"], REV223_CLASS), r["name"], REVIA_CLASS)
           for r in CLASSES]
SUBCLASSES = [(g, apply_rev(apply_rev(apply_fix(apply_kit(apply_kit(r, kit_for(g)), SUBCLASS_KIT.get(r["name"], (0, 1, 0))), g),
                                      g, REV222_CLASS), r["name"], REV222_SUB))
              for g, r in SUBCLASSES]
SUBCLASSES = [(g, apply_rev(apply_rev(apply_rev(r, g, REV223_CLASS), r["name"], REV223_SUB), g, REVIA_CLASS))
              for g, r in SUBCLASSES]

# Revisión de balance del 29-11-2026 (todo lo que salía en ±5 % o más): (movilidad +, ×vida, ×DPS, utilidad +).
# Mago: Poder +50 → +40 % (×0,933), Cadencia −25 → −20 % (×0,97 y −0,25 de movilidad), Reserva +250 → +200 (×0,98).
# Ingeniero: recarga perfecta +15 % 4 s → +20 % 6 s (≈60 → 80 % del tiempo): ×1,16 / 1,09.
REV2911_CLASS = {"Mago": (-0.25, 1.0, (1.40 / 1.50) * 0.97 * 0.98, 0),
                 "Ingeniero": (0, 1.0, 1.16 / 1.09, 0)}
REV2911_SUB = {
    "Hoja Arcana": (0, 1.0, 1.08 / 1.12, 0),                      # Hechizo en la hoja +25/+50 → +20/+35 %
    # Ilusionista: detección −25 → −10 % (×0,90), el doble aguanta 1 golpe de mob (×0,97), crítico asegurado solo el
    # primer golpe a cada perseguidor (DPS ×1,12 → ×1,05) y pierde el 60 % del Sigilo al romperse (−0,5 de utilidad).
    "Ilusionista de Sombras": (0, 0.90 * 0.97 / 1.05, 1.05 / 1.12, -0.5),
    "Huésped de la Plaga": (0, 1.06 / 1.10, 1.035 / 1.05, -0.5),  # robo 10 → 6 %; soltar el parásito 30 → 45 s
    "Flecha Garfio": (-1.0, 1.0, 1.0, -0.5),                      # 3 s entre tirones; jugadores a la mitad, no si bloquean
    "Palma Pesada (5 cargas)": (0, 1.08, 1.18 / 1.076, 0.5),      # Golpe Cargado +30-70 %, Impacto 30-50 %, Inhabilitar cada 4 s
    "Fusión Elemental (5 cargas)": (0, 1.10 / 1.05, 1.12 / 1.07, 0),  # 9 cargas; se pierden ×1,33 (antes ×2)
    "Tierra Consagrada": (0.25, 1.30 / 1.24, 1.0, 0),             # velocidad −15 → −10 %; 1 de vida/s (antes 0,5)
    "Encantador": (0, 1.18 / 1.10, 1.05, 0),                      # control +50 → +65 %; contagio 50 → 65 %
    "Artillero": (0.25, 1.12 / 1.08, 1.18 / 1.12, 0),             # Cañón Caliente +30 %; Brazo de Hierro +15 % y 75 %
    "Artificiero": (0, 1.0, 1.34 / 1.40, 0),                      # torreta al 60 % de tus estadísticas (antes 70 %)
    "Visión de Escaneo": (0, 1.15 / 1.30, 1.0, -0.5),             # Debilidad II 3 s → I 2 s, una vez cada 6 s por objetivo
    "Energía del Caballo": (0, 1.0, 1.032, 0),                    # a pie −10 % (antes −15 %); Ball Breaker +60 % (antes +50 %)
}
CLASSES = [apply_rev(r, r["name"], REV2911_CLASS) for r in CLASSES]
SUBCLASSES = [(g, apply_rev(apply_rev(r, g, REV2911_CLASS), r["name"], REV2911_SUB)) for g, r in SUBCLASSES]

# Revisión de balance del 07-12-2026 (mecánicas en vez de números sueltos y ajuste final a ±4 %):
# (movilidad +, ×vida, ×DPS, utilidad +).
# Paladín: un solo contador (Juicio en área sin −10 %, Onda de Choque solo empuja), Condena → Juramento (sin +15 %,
#   protege) y Estandarte de Vida diferido: DPS ×0,97 de media entre perks, +0,5 de utilidad.
# Mago: Poder +40 → +30 % (×0,929) con Plenitud (+12 % con el maná ≥ 75 %, ~mitad de los conjuros: ×1,06);
#   Cadencia −20 → −15 % (×0,97, −0,25 de movilidad) con Alternancia (×1,03, +0,25 de movilidad); Reserva +200 → +150
#   (×0,98) con Segundo Aliento (vida ×1,02, +0,25 util); Sobrecarga (+2 niveles cada 40 s, también por encima del
#   máximo del conjuro: ×1,03, +0,25 util).
# Ranger: Puntería +30 → +22 % (×0,938) con Tiro a la Cabeza (+20 % en ~30 % de los impactos: ×1,06); Tensión +30 → +22 %
#   (×0,938) con Tensado Instintivo (×1,04); Tiro Recto (puntería a distancia: ×1,02, +0,25 util); Volea (5 flechas al
#   50 % cada 20 s: ×1,033 de media, +0,5 util).
# Pícaro: Filo +25/+75 → +20/+60 % (×0,926) con Ciclo del Asesino (×1,04); Sombra Persistente (×1,03), Golpe de Gracia
#   (×1,03), Desvanecerse (una huida cada 40 s: vida ×1,06); Viento +35 → +28 % (−0,25 de movilidad) con Pasos
#   Silenciosos; +0,75 de utilidad.
# Bárbaro: Sobremuerte (daño sobrante en área: ×1,02, +0,25 util).
# Clérigo: Fervor (+100 de maná y regeneración por aliado herido en vez de +300 y +40 %): vida ×0,97, −0,25 util.
# Ingeniero (−5 % tras las subidas de los demás): Racha Perfecta +5 → +6 % por carga (×1,026) y Mira Fija +10 → +15 %
#   a más de 15 bloques (×1,02).
# Maestro del Giro (experimental, fuera de la media): Giro Certero (Escaneo llena: los críticos con bola dan el doble de
#   Giro) y Efecto Magnus (Curva llena: +15 % e imbloqueable con escudo tras doblar). Solo una de las dos ramas suele ir
#   llena: ×1,03 de DPS y +0,25 de utilidad.
REV0712_CLASS = {"Maestro del Giro (exp.)": (0, 1.0, 1.03, 0.25),
                 "Paladín": (0, 1.0, 0.97, 0.5),
                 "Mago": (0, 1.02, 0.929 * 1.06 * 0.97 * 1.03 * 0.98 * 1.03, 0.5),
                 "Ranger": (0, 1.0, 0.938 * 1.06 * 0.938 * 1.04 * 1.02 * 1.033, 0.75),
                 "Pícaro": (-0.25, 1.06, 0.926 * 1.04 * 1.03 * 1.03, 0.75),
                 "Bárbaro": (0, 1.0, 1.02, 0.25),
                 "Clérigo": (0, 0.97, 1.0, -0.25),
                 "Ingeniero": (0, 1.0, 1.026 * 1.02, 0)}
# Francotirador: Camuflaje → Escondite (sin invisibilidad: vida ×1,1 en vez de ×1,2 y −0,5 util; +15 % al primer disparo
#   escondido, ~mitad de los disparos: ×1,075) y su bonus de arco +45 → +40 % (×1,62/1,67).
# Berserker Suicida: Frenesí en vez de +15 % de daño y la Última Furia (×1/1,15 de daño, ~+15 % de velocidad de ataque de
#   media; robo de vida ×1,08 de vida, pero sin segunda vida ni escudo mientras dura: vida ×0,95).
# Ajuste final (todo dentro de ±4 %):
#   Flecha Garfio: 20 bloques (antes 24) y 4 s entre tirones (antes 3): −0,75 de movilidad; +15 % en el aire (antes +25 %)
#     y −20 % en el suelo (antes −15 %): ×(0,3·1,15 + 0,7/1,20)/(0,3·1,25 + 0,7/1,15).
#   Maestro de Bestias: mascotas +20/+20 % (antes +30/+30 %) y 6 como máximo (antes 8): vida ×0,95 y DPS ×0,95.
#   Indestructible: +4 de vida (antes +10: ×24/30) y la primera moneda al 70 % (antes 75 %: ×0,97).
#   Huésped de la Plaga: robo de vida 6 → 4 % (×0,981), alcance +2 → +1,5 y hambre +15 → +10 % (×0,968); soltar el
#     parásito cada 60 s (antes 45): −0,25 util.
#   Ilusionista de Sombras: el doble dura 6 s (antes 8): vida ×0,95 y −0,25 util.
#   Hoja Arcana: Hechizo en la hoja +18/+32 % (antes +20/+35 %): ×0,985.
#   Cantor de Guerra: Combo Marcial hasta +38 % (antes +30 %) y Golpe Resonante hasta el 110 % (antes 100 %): ×1,068.
#   Juglar: Recital quita 3/4 de la recarga (antes la mitad) y cada 10 s (antes 12): ×1,07.
#   Encantador: control +80 % (antes +65 %): vida ×1,08.
#   Mártir: vida +15 % (antes +10 %) y Resolución −25 % (antes −20 %): vida ×1,097.
REV0712_SUB = {"Francotirador": (0, 1.1 / 1.2, 1.075 * 1.62 / 1.67, -0.5),
               "Berserker Suicida": (0, 0.95, 1.15 / 1.15, 0.25),
               "Flecha Garfio": (-0.75, 1.0, (0.3 * 1.15 + 0.7 / 1.20) / (0.3 * 1.25 + 0.7 / 1.15), 0),
               "Maestro de Bestias": (0, 0.95, 0.95, 0),
               "Indestructible": (0, 24 / 30 * 0.97, 1.0, 0),
               "Huésped de la Plaga": (0, 0.981, 0.968, -0.25),
               "Ilusionista de Sombras": (0, 0.95, 1.0, -0.25),
               "Hoja Arcana": (0, 1.0, 0.985, 0),
               "Cantor de Guerra": (0, 1.0, 1.068, 0),
               "Juglar": (0, 1.0, 1.07, 0),
               "Encantador": (0, 1.08, 1.0, 0),
               "Mártir": (0, 1.097, 1.0, 0)}
CLASSES = [apply_rev(r, r["name"], REV0712_CLASS) for r in CLASSES]
SUBCLASSES = [(g, apply_rev(apply_rev(r, g, REV0712_CLASS), r["name"], REV0712_SUB)) for g, r in SUBCLASSES]

# ---------------------------------------------------------------- cálculo

def tier(delta):
    return "S" if delta >= .08 else "A" if delta >= .03 else "B" if delta > -.03 else "C" if delta > -.08 else "D"


def mean(rows):
    xs = [r["total"] for r in rows if "exp." not in r["name"]]
    return sum(xs) / len(xs)


def base_class():
    core = [r for r in CLASSES if "exp." not in r["name"]]
    n = len(core)
    return dict(mob=sum(r["mob"] for r in core) / n, ehp=math.exp(sum(math.log(r["ehp"]) for r in core) / n),
                idx=sum(r["idx"] for r in core) / n, util=sum(r["util"] for r in core) / n)


def race_row(name, dmob, fres, fdps, dutil, note, base, parent=None):
    b = parent or base
    return row(name, min(10, b["mob"] + dmob), b["ehp"] * fres, b["idx"] * fdps,
               min(10, b["util"] + dutil), note)


def compute():
    base = base_class()
    races = {}
    race_rows = []
    for name, dm, fr, fd, du, note in RACES:
        r = race_row(name, dm, fr, fd, du, note, base)
        races[name] = dict(mob=r["mob"], ehp=r["ehp"], idx=r["idx"], util=r["util"])
        race_rows.append(r)
    sub_rows = []
    for race, name, dm, fr, fd, du in SUBRACES:
        sub_rows.append((race, race_row(f"{race} {name}", dm, fr, fd, du, "", base, races[race])))
    return base, CLASSES, SUBCLASSES, race_rows, sub_rows


def fmt(x, n=2):
    return f"{x:.{n}f}".replace(".", ",")


def table(rows, ref, group=None):
    out = ["| " + ("Grupo | " if group else "") + "Nombre | Movilidad | Resistencia (HP) | DPS (índice) | Utilidad | Total | vs media | Tier |",
           "| " + ("--- | " if group else "") + "--- | --- | --- | --- | --- | --- | --- | --- |"]
    items = sorted(rows, key=lambda gr: -(gr[1] if group else gr)["total"])
    for item in items:
        g, r = item if group else (None, item)
        d = r["total"] / ref - 1
        t = "exp." if "exp." in r["name"] or (g and "exp." in g) else tier(d)
        out.append("| " + (f"{g} | " if group else "") + f"{r['name']} | {fmt(r['mob'], 1)} | {fmt(r['ehp'], 1)} ({fmt(r['res'], 1)}) | "
                   f"{fmt(r['idx'])} ({fmt(r['dps'], 1)}) | {fmt(r['util'], 1)} | {fmt(r['total'])} | {d * 100:+.0f} % | {t} |")
    return "\n".join(out)


def main():
    base, classes, subclasses, races, subraces = compute()
    cm = mean(classes)
    sm = sum(r["total"] for g, r in subclasses if "exp." not in g) / sum(1 for g, _ in subclasses if "exp." not in g)
    rm = mean(races)
    srm = sum(r["total"] for _, r in subraces) / len(subraces)
    print(f"Clase media de referencia: movilidad {fmt(base['mob'], 1)}, vida efectiva {fmt(base['ehp'], 1)}, "
          f"DPS {fmt(base['idx'])}, utilidad {fmt(base['util'], 1)}\n")
    print(f"## Clases (nivel 30), media {fmt(cm)}\n\n{table(classes, cm)}\n")
    print(f"## Subclases (nivel 40), media {fmt(sm)}\n\n{table(subclasses, sm, group=True)}\n")
    print(f"## Razas (rango 3, sobre la clase media), media {fmt(rm)}\n\n{table(races, rm)}\n")
    print(f"## Subrazas (rango 3), media {fmt(srm)}\n\n{table(subraces, srm, group=True)}\n")
    print(f"Monje: 5 cargas = DPS {fmt(M5_FIRE)}, vida efectiva {fmt(M5_STONE, 1)}; "
          f"10 cargas = DPS {fmt(M10_FIRE)}, vida efectiva {fmt(M10_STONE, 1)}")


if __name__ == "__main__":
    main()
