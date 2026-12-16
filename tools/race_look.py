# Textos de la pantalla de aspecto racial y nombres de las ranuras y formas de los rasgos visuales
# (client/racelook/RaceLookRegistry.java). Lo importa gen_data.py; el inglés está en tools/i18n/en_27.json.
NS = "rites_and_paths"

SLOTS = {
    "tusks": ("Colmillos", {"straight": "Rectos", "long": "Largos", "curved": "Curvos", "broken": "Uno roto"}),
    "piercing": ("Piercing", {"nose_ring": "Aro en la nariz", "brow_ring": "Aro en la ceja"}),
    "beard": ("Barba", {"braided": "Trenzada", "long": "Larga", "forked": "Bífida", "short": "Corta"}),
    "beard_deco": ("Adorno de barba", {"beads": "Cuentas de cristal", "rings": "Anillas de hierro", "soot": "Chamuscada"}),
    "ears": ("Orejas", {"long": "Largas", "swept": "Finas hacia atrás", "drooping": "Caídas", "short": "Cortas"}),
    "ear_jewel": ("Adorno de oreja", {"hoop": "Aro", "runes": "Runas brillantes", "leaf": "Hoja"}),
    "goblin_ears": ("Orejas", {"wide": "Anchas", "bat": "De murciélago", "droopy": "Caídas", "bitten": "Mordida"}),
    "nose": ("Nariz", {"long": "Larga", "hooked": "Ganchuda"}),
    "gear": ("Accesorio", {"earrings": "Pendientes", "goggles": "Gafas en la frente"}),
    "head_fins": ("Aletas de la cabeza", {"fan": "De abanico", "spiky": "Espinosas", "crest": "Cresta"}),
    "arm_fins": ("Aletas de los brazos", {"fins": "Aletas", "long": "Largas", "frills": "Volantes"}),
    "spots": ("Manchas luminosas", {"spots": "Manchas", "stripes": "Rayas", "freckles": "Pecas"}),
    "horns": ("Cuernos", {"ram": "De carnero", "straight": "Rectos", "swept": "Hacia atrás", "small": "Pequeños"}),
    "tail": ("Cola", {"spade": "Punta de flecha", "whip": "Látigo", "forked": "Bífida", "curled": "Enroscada"}),
    "infernal_fx": ("Fuego interior", {"embers": "Brasas en los cuernos", "flame": "Cola en llamas"}),
    "fangs": ("Colmillos", {"fangs": "Colmillos", "long": "Largos"}),
    "bones": ("Huesos", {"ribs": "Costillas", "spine": "Columna", "shoulders": "Hombros"}),
    "aura": ("Aura", {"mist": "Neblina", "wisps": "Fuegos fatuos"}),
    "shell": ("Gelatina", {"full": "Todo el cuerpo", "upper": "Cintura arriba", "head": "Solo la cabeza", "drips": "Goterones"}),
    "shoulders": ("Hombreras", {"rock": "De roca", "slab": "Losa", "boulder": "Canto rodado"}),
    "growth": ("Encima", {"moss": "Musgo", "roots": "Raíces", "crystals": "Cristales"}),
    "dragon_horns": ("Cuernos", {"swept": "Hacia atrás", "twin": "Dobles rectos", "crown": "Corona"}),
    "dragon_tail": ("Cola", {"thick": "Gruesa", "spiked": "Con púas", "short": "Corta"}),
    "scales": ("Escamas", {"cheeks_arms": "Mejillas y brazos", "arms": "Solo brazos", "cheeks": "Solo mejillas"}),
    "wings": ("Alas", {"folded": "Plegadas", "half_open": "Entreabiertas", "small": "Pequeñas"}),
    "horn": ("Cuerno", {"spiral": "Espiral", "short": "Corto", "curved": "Curvado"}),
    "mane": ("Crin", {"braid": "Trenza", "ponytail": "Coleta", "long": "Melena larga"}),
    "celestial_wings": ("Alas (Transformación)", {"feathered": "De plumas", "light": "De luz", "small": "Pequeñas", "tattered": "Desgarradas"}),
    "halo": ("Halo", {"ring": "Anillo", "broken": "Roto", "rays": "Con rayos"}),
}

UI = {
    "title": "Aspecto de raza",
    "button": "Aspecto",
    "save": "Guardar",
    "cancel": "Cancelar",
    "reset": "Restablecer",
    "drag": "Arrastra para girar",
    "no_traits": "Tu raza no tiene rasgos visuales.",
    "color.default": "Color: el de la subraza",
    "color.skin": "Color: piel de la skin",
    "color.hair": "Color: pelo de la skin",
    "color.custom": "Color: personalizado",
    "hue": "Tono: %s",
    "saturation": "Saturación: %s",
    "brightness": "Brillo: %s",
    "scale": "Tamaño: %s%%",
    "x": "Hacia fuera: %s px",
    "y": "Altura: %s px",
    "z": "Atrás: %s px",
    "pitch": "Inclinación: %s°",
    "splay": "Apertura: %s°",
    "own_on": "Mis rasgos: visibles",
    "own_off": "Mis rasgos: ocultos",
    "others_on": "Los de otros: visibles",
    "others_off": "Los de otros: ocultos",
}


def lang():
    out = {f"ui.{NS}.look.{k}": v for k, v in UI.items()}
    out[f"racelook.{NS}.variant.none"] = "Ninguna"
    for slot, (name, variants) in SLOTS.items():
        out[f"racelook.{NS}.slot.{slot}"] = name
        for vid, vname in variants.items():
            out[f"racelook.{NS}.variant.{slot}.{vid}"] = vname
    return out
