# Genera los datos y textos del mod: python3 -I tools/gen_data.py src/main/resources
# Es la fuente de verdad de lo que escribe: no edites esos JSON a mano (se pierde al regenerar); cambia estos scripts
# y vuelve a generar. Las traducciones están en tools/i18n (en_<n>.json y <idioma>_<n>.txt).
import json, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import texts
import races
import allies
import bonds
import bard
import cleric
import spin
import druid
import difficulty
import engineer
out = sys.argv[1]
NS = "rites_and_paths"
def R(x): return f"{NS}:{x}"
def attr(mods, cond=None):
    e = {"type": R("attribute")}
    if cond: e["condition"] = R(cond)
    e["modifiers"] = [dict(attribute=a, **v) for a, v in mods]
    return e
def to(v, op="add"): return {"to": v, "operation": op}
def mech(i, **p): return {"type": R("mechanic"), "id": R(i), **p}
def ms(level, grants, sub=False, upgrades=None):
    m = {("subclass_level" if sub else "total_level"): level, "grants": R(grants)}
    if upgrades: m["upgrades"] = R(upgrades)
    return m
MC = "minecraft:generic."; IR = "irons_spellbooks:"
NOARM = "no_armor"

# Iron's regenera un % del maná máximo: el bono de maná máximo ya acelera la regeneración. Este modificador
# compensa para que la regeneración real (maná/s) suba solo un 4 % por punto (+40 % con 10) sobre 100 de maná base.
# Revisión de balance del 29-11-2026: Reserva +250 → +200 de maná (20 por punto; antes la fórmula suponía 30).
RESERVE_MANA = 150  # 07-12-2026: 200 → 150, con el Segundo Aliento Arcano de rama llena
RESERVE_REGEN = {"values": [round((1 + .04 * l) * 100 / (100 + RESERVE_MANA / 10 * l) - 1, 3) for l in range(1, 11)], "operation": "multiply_base"}

classes = {
 "mage": dict(icon="minecraft:enchanted_book", roles=["magia","daño"], kit="mage", crit=0.0,
   walls=dict(bow=.25, heavy=.5, light=.5, armor=.25, shield=.5),
   # Revisión de balance del 29-11-2026 (Mago +8 %): Poder +50 → +40 %, Reserva +250 → +200, Cadencia −25 → −20 %.
   # Revisión del 07-12-2026: ~75 % de esos números y un rasgo de rama llena (Plenitud, Segundo Aliento, Alternancia).
   branches=[("power",[attr([(IR+"spell_power", to(.3,"multiply_base"))]),
                       mech("plenitude", mana_threshold=.75, full_mana_bonus=.12, min_points=10)]),
             ("reserve",[attr([(IR+"max_mana", to(RESERVE_MANA)), (IR+"mana_regen", RESERVE_REGEN)]),
                         mech("arcane_second_wind", mana_floor=.15, restore_fraction=.3, cooldown_seconds=90, min_points=10)]),
             ("cadence",[attr([(IR+"cooldown_reduction", to(.15,"multiply_base"))]),
                         mech("alternation", cooldown_cut_seconds=1, min_points=10)])],
   # 07-12-2026: Sobrecarga sustituye a la segunda ranura gratuita; la de nivel 30 es ahora la segunda (5 cargas).
   milestones=[ms(5,"free_cast_slot_1"), ms(15,"overload"), ms(30,"free_cast_slot_2")],
   subs=["chronomancer","elementalist","battle_mage"]),
 "paladin": dict(icon="minecraft:shield", roles=["tanque","apoyo"], kit="paladin", crit=0.0,
   walls=dict(magic=.75, bow=.75),
   branches=[("cuirass",[{"type":R("equipped_armor_multiplier"),"armor":{"to":.25},"toughness":{"to":.4}}]),
             ("will",[attr([(R("debuff_resistance"), to(.5))])]),
             ("push",[attr([(MC+"knockback_resistance", to(.5)), (R("knockback_dealt"), to(.25))])])],
   milestones=[ms(1,"divine_smite"), ms(10,"taunt"), ms(10,"steady_guard"), ms(30,"bulwark")],
   subs=["blessed_guardian","unyielding_bastion","charging_juggernaut"]),
 "barbarian": dict(icon="minecraft:iron_axe", roles=["melee","daño"], kit="barbarian", crit=0.05, armor_rule=True,
   walls=dict(magic=.6, bow=.45, light=.45, armor=.25),  # Adenda del Clérigo, 11.1: Armadura −25 % (antes n/a)
   branches=[("fury",[{"type":R("wound_fury"),"per_missing_health_pct":{"from":.001,"to":.01},"cap":.75}]),
             # 07-12-2026: Sobremuerte con la rama llena (el +50 % de daño crítico se queda).
             ("brutality",[attr([(R("crit_damage"), to(.5))]), mech("overkill", radius=4, min_points=10)]),
             ("iron_skin",[attr([(MC+"armor", to(16)), (MC+"armor_toughness", to(6)), (MC+"movement_speed", to(.25,"multiply_base"))], NOARM)])],
   milestones=[ms(5,"bloodthirst"), ms(15,"charge"), ms(30,"berserker_rage")],
   subs=["indestructible","suicidal_berserker","plague_corruptor"]),
 "rogue": dict(icon="minecraft:iron_sword", roles=["melee","sigilo"], kit="rogue", crit=-0.05,
   walls=dict(magic=.45, bow=.35, heavy=.55, armor=.40, shield=.70),
   branches=[("shadow",[attr([(R("mob_detection"), to(-.5)), (R("backstab_crit_damage"), to(1.0))])]),
             # Revisión del 07-12-2026: ~80 % de sus números y un rasgo de rama llena.
             ("edge",[attr([(MC+"attack_speed", to(.2,"multiply_base")), (R("crit_damage"), to(.6))]),
                      mech("assassin_cycle", bar_refill=.3, min_points=10)]),
             ("wind",[attr([(MC+"movement_speed", to(.28,"multiply_base"))]), mech("silent_steps", min_points=10)])],
   # Revisión de balance del 07-12-2026: hitos en los niveles 5, 15 y 30 (antes solo el Sigilo).
   milestones=[ms(0,"stealth"), ms(5,"persistent_shadow"), ms(15,"vanish"), ms(30,"coup_de_grace")],
   subs=["face_changer","shadow_illusionist","arcane_blade"]),
 "ranger": dict(icon="minecraft:bow", roles=["distancia","daño"], kit="ranger", crit=0.0,
   walls=dict(magic=.4, heavy=.45, light=.35, shield=.30),
   # Revisión de balance del 07-12-2026: las ramas guardan ~75 % de su número y ganan un rasgo de rama llena.
   branches=[("aim",[attr([(R("bow_damage"), to(.22)), (R("zoom"), to(.35))]), mech("headshot", headshot_bonus=.20, min_points=10)]),
             ("cadence",[attr([(R("draw_speed"), to(.22))]), mech("instinctive_draw", window_seconds=8, min_points=10)]),
             ("range",[attr([(R("projectile_velocity"), to(.75))]), mech("straight_shot", straight_blocks=24, min_points=10)])],
   # Volea (07-12-2026): la primera activa del Ranger.
   milestones=[ms(5,"ammo_conservation"), ms(10,"volley"), ms(15,"double_jump"), ms(30,"heavy_shot")],
   subs=["beast_master","agile_scout","sniper"]),
 "monk": dict(icon="minecraft:leather", roles=["melee","movilidad"], kit=None, crit=0.0, armor_rule=True,
   walls=dict(magic=.7, bow=.3, heavy=.35, light=.4, shield=1.0),
   # Rev. 2.9: las ramas ya no dan stats planos; potencian las cargas de Fuego, Agua y Piedra (rev. 2.20: +25 % con 10 puntos).
   branches=[("fist",[mech("fire_potency", potency={"to":.25})]),
             ("wind",[mech("water_potency", potency={"to":.25})]),
             ("skin",[mech("stone_potency", potency={"to":.25})])],
   milestones=[ms(5,"stances"), ms(15,"deflect"), ms(30,"light_step")],
   subs=["breeze_master","heavy_palm","triworld_guardian"]),
}

# --- Rev. 2.7c: rasgos base (regla 12), ramas extra (regla 13) y perks (regla 11) ---
def mb(v): return to(v, "multiply_base")
# Valor fijo en todos los niveles de subclase (contrapartidas que no crecen con el nivel).
def fixed(v, op="add"): return {"from": v, "to": v, "operation": op}
TRAITS = {
 "mage": [attr([(MC+"max_health", mb(-.2))])],
 "paladin": [attr([(MC+"max_health", mb(.2))])],  # Revisión Improved Armor: sin −5 % de velocidad
 "rogue": [attr([(MC+"max_health", mb(-.15))])],
 # Cuerpo Marcial (rev. 2.9): suelo que crece con los puntos de clase base (máximo con 30).
 "monk": [dict(attr([(R("unarmed_damage"), to(4.0)), (MC+"armor", to(8)), (MC+"armor_toughness", to(2))], NOARM), scale="base_points")],  # 07-12-2026, armadura vanilla: antes 13/4
}
EXTRA_BRANCHES = {
 "mage": [("summoning",[mech("summon_bonus", summon_health={"to":.4}, summon_damage={"to":.4})]),
          ("fluidity",[attr([(MC+"movement_speed", mb(.15))]), mech("cast_no_slow", min_points=10)])],
 "paladin": [("banner",[mech("banner_aura", radius=8, aura_armor={"to":.1}, aura_debuff_duration={"to":-.1})]),
             ("smite",[mech("smite", undead_nether_damage={"to":.25}, no_shield_damage={"to":.1})])],
 "barbarian": [("stampede",[mech("charge_upgrade", distance_bonus={"to":.5}, cooldown_change={"to":-.25})]),
               ("hardened",[mech("hardened", hazard_reduction={"to":.4}, hunger_reduction={"to":.4})])],
 "rogue": [("toxins",[mech("toxin", chance={"to":.3}, toxin_damage=1, interval_seconds=3, duration_seconds=6)]),
           ("acrobatics",[mech("acrobatics", stamina_cost={"to":-.3}, dodge_invulnerability={"to":.25})])],
 "ranger": [("special_arrows",[mech("potion_arrows", potion_bonus={"to":.25})]),
            ("retreat",[mech("retreat", speed_bonus=.25, duration_seconds=2, icd_seconds=5, min_points=10)])],
 "monk": [("stance_mastery",[mech("stance_mastery", efficacy={"values":[0,0,0,0,.2,.2,.2,.2,.2,.4]})]),
          ("meditation",[mech("meditation", delay_seconds=2, heal_per_second={"to":.5}, health_limit=.6, end_charges=4, hold_seconds=10)])],
}
SLOWS = ["minecraft:slowness","minecraft:weakness","minecraft:blindness","minecraft:mining_fatigue","minecraft:nausea","minecraft:darkness"]
PERKS = {
 ("mage","power"): [("ranged_power",[mech("distance_power", near_blocks=6, far_blocks=15, near_bonus=-.2, far_bonus=.35)]),
                    ("point_blank_power",[mech("distance_power", near_blocks=6, far_blocks=15, near_bonus=.4, far_bonus=-.2)])],
 ("mage","reserve"): [("mana_burst",[attr([(IR+"max_mana", to(-150)), (IR+"mana_regen", mb(.55))])]),
                      ("mana_well",[attr([(IR+"max_mana", to(200)), (IR+"mana_regen", mb(-.21))])])],
 ("mage","cadence"): [("arcane_cadence",[attr([(IR+"cooldown_reduction", mb(.25)), (IR+"spell_power", mb(-.1))])]),
                      ("blood_magic",[mech("blood_magic", mana_per_health=15, min_health_fraction=.25)])],
 ("mage","summoning"): [("legion",[mech("summon_count", count_change=1, summon_stats=-.25)]),
                        ("elite",[mech("summon_count", count_change=-1, min_count=1, summon_stats=.3, summon_mana_cost=.15)])],
 ("mage","fluidity"): [("arcane_step",[mech("cast_speed_burst", speed_bonus=.3, duration_seconds=2, icd_seconds=4)]),
                       ("feather_fall",[mech("feather_fall"), attr([(MC+"movement_speed", mb(-.1))])])],
 ("paladin","cuirass"): [("heavy_cuirass",[{"type":R("equipped_armor_multiplier"),"armor":{"to":.2},"toughness":{"to":.2}}, attr([(MC+"movement_speed", mb(-.05))])]),
                         ("colossal_body",[attr([(MC+"max_health", mb(.2)), (MC+"movement_speed", mb(-.05))])])],
 ("paladin","will"): [("will_vs_damage",[mech("effect_immunity", effects=["minecraft:poison","minecraft:wither","rites_and_paths:toxin"], fire=1, other_duration=.5)]),
                      ("will_vs_control",[mech("effect_immunity", effects=SLOWS, other_duration=.5)])],
 ("paladin","push"): [("shield_counter",[mech("shield_counter", knockback_blocks=3, icd_seconds=3)]),
                      ("shockwave",[mech("shockwave", radius=3, knockback_strength=.8)])],
 ("paladin","banner"): [("war_banner",[mech("war_banner", ally_damage=.08), attr([(MC+"armor", to(-.15,"multiply_total"))])]),
                        ("life_banner",[mech("life_banner", store_fraction=.15, heal_delay_seconds=3)])],
 ("paladin","smite"): [("judgement",[mech("judgement", area_fraction=.6, radius=2)]),
                       ("condemn",[mech("condemn", duration_seconds=6, oath_fraction=.2, slow_seconds=1)])],
 ("barbarian","fury"): [("unleashed_fury",[mech("fury_perk", damage_per_missing_pct=.005), attr([(R("healing_received"), to(-.5))])]),
                        ("tempered_fury",[mech("fury_perk", damage_per_missing_pct=-.0015, healing_per_missing_pct=.005)])],
 ("barbarian","brutality"): [("crushing_blow",[attr([(R("crit_damage"), to(.75)), (R("crit_chance"), to(-.15))])]),
                             ("steady_blow",[attr([(R("crit_damage"), to(-.35)), (R("crit_chance"), to(.2))])])],
 ("barbarian","iron_skin"): [("reinforced_skin",[attr([(MC+"armor", to(2)), (MC+"armor_toughness", to(1)), (MC+"movement_speed", mb(-.15))], NOARM)]),
                             ("light_skin",[attr([(MC+"armor", to(-2)), (MC+"armor_toughness", to(-1)), (MC+"movement_speed", mb(.15))], NOARM)])],
 ("barbarian","stampede"): [("unstoppable_charge",[mech("unstoppable_charge", damage_fraction=.6)]),
                            ("crushing_charge",[mech("crushing_charge", stun_factor=2, cooldown_change=.3, wave_radius=3)])],
 ("barbarian","hardened"): [("carnivore",[mech("carnivore", meat_saturation=1.0)]),
                            ("endurance",[mech("endurance", health_threshold=.3, damage_reduction=.2, duration_seconds=5, icd_seconds=30), attr([(R("healing_received"), to(-.1))])])],
 ("rogue","shadow"): [("treacherous_strike",[mech("treacherous_strike", damage_bonus=.25, pvp_window_seconds=5, stealth_duration=-.2)]),
                      ("deep_stealth",[mech("deep_stealth", stealth_duration=.4), attr([(R("mob_detection"), to(.2))])])],
 ("rogue","edge"): [("flurry",[attr([(MC+"attack_speed", mb(.25)), (MC+"attack_damage", mb(-.12))])]),
                    ("thrust",[mech("armor_pierce", armor_ignored=.3), attr([(MC+"attack_speed", mb(-.15))])])],
 ("rogue","wind"): [("evasion",[mech("evasion", chance=.15, leap_blocks=1, icd_seconds=1), attr([(MC+"max_health", mb(-.1))])]),
                    ("lightness",[attr([(MC+"movement_speed", mb(.1)), (MC+"attack_speed", mb(.1))]), mech("stealth_drain", drain_change=.3)])],
 ("rogue","toxins"): [("concentrated_dose",[mech("toxin_variant", toxin_damage=1, interval_seconds=1, duration_seconds=2)]),
                      ("prolonged_dose",[mech("toxin_variant", toxin_damage=.5, interval_seconds=3, duration_seconds=12, slowness_level=1)])],
 ("rogue","acrobatics"): [("counterattack",[mech("dodge_counter", damage_bonus=.3, window_seconds=3)]),
                          ("long_roll",[mech("long_roll", dodge_distance=.5, dodge_invulnerability=-.15)])],
 ("ranger","aim"): [("steady_shooter",[mech("steady_shooter", still_seconds=1, still_bonus=.25, moving_penalty=-.15)]),
                    ("mobile_shooter",[mech("mobile_shooter", moving_bonus=.2, still_penalty=-.15)])],
 ("ranger","cadence"): [("agile_shooter",[mech("draw_no_slow"), attr([(R("draw_speed"), to(-.15))])]),
                        ("quick_counter",[mech("quick_counter", window_seconds=3, damage_fraction=.7, icd_seconds=8)])],
 ("ranger","range"): [("piercing",[mech("piercing", extra_targets=1, second_damage=.6, first_damage=-.1)]),
                      ("hunters_mark",[mech("hunters_mark", duration_seconds=6, icd_seconds=10, damage_bonus=.12)])],
 ("ranger","special_arrows"): [("explosive_arrow",[mech("explosive_arrow", radius=2, damage_fraction=.3, knockback_strength=.8, direct_damage=-.1)]),
                               ("sticky_arrow",[mech("sticky_arrow", slowness_seconds=2), attr([(R("projectile_velocity"), to(-.1))])])],
 ("ranger","retreat"): [("evasive_leap",[mech("evasive_leap", leap_blocks=4, icd_seconds=12)]),
                        ("hunter_trap",[mech("hunter_trap", duration_seconds=3, slowness_level=2, icd_seconds=12)])],
 ("monk","fist"): [("steady_flame",[mech("steady_flame", decay_slowdown=.5, buff_change=-.2)]),
                   ("early_ignition",[mech("early_ignition", threshold=6, ignite_bonus_per_charge=.04)])],
 ("monk","wind"): [("running_momentum",[mech("running_momentum", sprint_seconds=2, damage_bonus=.3, knockback_bonus=.5)]),
                   ("light_feet",[mech("light_feet"), attr([(MC+"movement_speed", mb(-.1))])])],
 ("monk","skin"): [("spirit_skin",[attr([(MC+"armor", to(-2)), (MC+"armor_toughness", to(-1))], NOARM), mech("spirit_skin", magic_reduction=.3, combined_cap=.85)]),
                   ("stone_echo",[mech("stone_echo", absorb_factor=2, hit_threshold=4)])],
 ("monk","stance_mastery"): [("dominant_stance",[mech("dominant_stance", favorite_efficacy=.3, others_efficacy=-.3)]),
                             ("continuous_flow",[mech("continuous_flow", keep_fraction=.3, switch_cooldown_change=1)])],
 ("monk","meditation"): [("deep_trance",[mech("meditation_variant", heal_per_second_fixed=1, delay_seconds=4, health_limit=.8)]),
                         ("clear_mind",[mech("meditation_variant", purge_interval_seconds=5)])],
}
# Bardo (adenda del Bardo): clase, rasgos, ramas extra y perks desde tools/bard.py.
classes["bard"] = dict(bard.CLASS)
TRAITS["bard"] = bard.TRAITS
EXTRA_BRANCHES["bard"] = bard.EXTRA_BRANCHES
for _b, _ps in bard.PERKS.items(): PERKS[("bard", _b)] = _ps
# Clérigo (adenda del Clérigo): clase, rasgos, ramas extra y perks desde tools/cleric.py.
classes["cleric"] = dict(cleric.CLASS)
TRAITS["cleric"] = cleric.TRAITS
EXTRA_BRANCHES["cleric"] = cleric.EXTRA_BRANCHES
for _b, _ps in cleric.PERKS.items(): PERKS[("cleric", _b)] = _ps
# Maestro del Giro (adenda del Maestro del Giro, clase experimental): desde tools/spin.py.
classes[spin.CLASS_ID] = dict(spin.CLASS, experimental=True)
TRAITS[spin.CLASS_ID] = spin.TRAITS
EXTRA_BRANCHES[spin.CLASS_ID] = spin.EXTRA_BRANCHES
for _b, _ps in spin.PERKS.items(): PERKS[(spin.CLASS_ID, _b)] = _ps
# Druida (adenda del Druida): desde tools/druid.py.
classes[druid.CLASS_ID] = dict(druid.CLASS)
TRAITS[druid.CLASS_ID] = druid.TRAITS
EXTRA_BRANCHES[druid.CLASS_ID] = druid.EXTRA_BRANCHES
for _b, _ps in druid.PERKS.items(): PERKS[(druid.CLASS_ID, _b)] = _ps
# Ingeniero (adenda del Ingeniero): desde tools/engineer.py.
classes[engineer.CLASS_ID] = dict(engineer.CLASS)
TRAITS[engineer.CLASS_ID] = engineer.TRAITS
EXTRA_BRANCHES[engineer.CLASS_ID] = engineer.EXTRA_BRANCHES
for _b, _ps in engineer.PERKS.items(): PERKS[(engineer.CLASS_ID, _b)] = _ps
for cid, extra in EXTRA_BRANCHES.items(): classes[cid]["branches"] = classes[cid]["branches"] + extra
for cid, c in classes.items():
    for b, _ in c["branches"]: assert (cid, b) in PERKS, (cid, b)

subs = {
 # Cronomante (sustituye al Evocador Caótico): conjuros más rápidos de lanzar (−2 % por nivel, −20 % al 10), Retroceso
 # Temporal desde el nivel 1 y Parada Temporal desde el nivel 5 (revisión del 01-12-2026).
 "chronomancer": ("mage","minecraft:clock",[attr([(IR+"cast_time_reduction", to(.20,"multiply_base"))])],
     [ms(1,"time_rewind",True), ms(5,"time_stop",True)]),
 "elementalist": ("mage","minecraft:blue_ice",[attr([(IR+"cooldown_reduction", to(.06,"multiply_base"))]),
     mech("elemental_debuffs", chance={"from":.4,"to":.75}, max_stacks={"values":[3,3,3,4,4,4,4,5,5,5]},
          duration_seconds={"values":[4,4,4,6,6,6,6,8,8,8]},
          fire_radius=3, fire_fraction=.6, fire_seconds=4, freeze_seconds=3, boss_freeze_seconds=1.5,
          arc_targets=3, arc_range=6, arc_fraction=.5, leech_fraction=.4,
          # Rev. 2.15/2.16: las demás escuelas (sin sagrada, exclusiva del Paladín) (Agua solo con T.O Magic 'n Extras).
          ender_fraction=.4, ender_range=8,
          fangs=6, root_seconds=3, boss_root_seconds=1.5, poison_seconds=5, poison_level=2,
          void_seconds=4, void_store=.3, void_radius=4, void_pull=.9, void_boss_factor=.5, void_area_fraction=.5, void_initial=.25,
          wave_radius=3, wave_fraction=.4, wet_seconds=6)], []),
 "battle_mage": ("mage","minecraft:iron_chestplate",[mech("unbreakable_concentration"),
     mech("wall_mitigation", disciplines=[R("heavy"),R("light")], mitigation={"to":1.0}),
     mech("arcane_shield", mana_fraction={"from":.03,"to":.12}, cap_health_fraction=.5, decay_delay_seconds=6, decay_per_second=.1),
     # Rev. 2.14: alterna espada y hechizo.
     mech("imbued_blade", damage_fraction={"from":.15,"to":.35}, window_seconds=5, burn_seconds=3, slow_seconds=2, arc_range=4, arc_fraction=.5, blood_heal=.25,
          poison_seconds=3, fangs=3, sonic_length=6, sonic_fraction=1.0, push=.8),
     mech("martial_echo", hits=3, window_seconds=4, mana_discount=.3)], []),
 # Rework del 16-12-2026 (adenda_rework_paladin.md): blessed_guardian es ahora el Protector y unyielding_bastion el
 # Cruzado (se conservan los ids para no perder el nivel de subclase de quien ya las tenía).
 "blessed_guardian": ("paladin","minecraft:shield",[
     mech("protector", aegis_fraction={"from":.10,"to":.25}, aegis_recharge_seconds=5, max_wards={"from":1,"to":2},
          ward_range=12, redirect_fraction={"from":.30,"to":.50}, damage_penalty=.15)],
     [ms(1,"ward",True), ms(5,"shared_bulwark",True,"bulwark")]),
 "unyielding_bastion": ("paladin","minecraft:beacon",[
     mech("crusader", holy_power_per_armor={"from":.005,"to":.015}, crusade_radius={"from":3,"to":5},
          aura_damage_per_second={"from":.5,"to":1.5}, undead_nether_multiplier=2, communion_fraction=.5, melee_penalty=.15)],
     [ms(5,"radiant_bulwark",True,"bulwark")]),
 # Juggernaut: +60 % de vida, Impulso (en cualquier dirección) y la Embestida (una carga corta) que arrastra y estampa.
 "charging_juggernaut": ("paladin","minecraft:anvil",[attr([(MC+"max_health", to(.6,"multiply_base")),
          (R("jump_bonus"), fixed(-.20)), ("forge:swim_speed", fixed(-.50,"multiply_base"))]),
     mech("juggernaut_momentum", build_seconds=2, grace_seconds=1.5, momentum_threshold=.5, hit_bonus={"from":.20,"to":.40})],
     [ms(5,"charging_bulwark",True,"bulwark")]),
 # Ajuste numérico del 07-12-2026 (auditoría +6 %): +10 → +4 de vida y la primera moneda al 70 % (antes 75 %).
 "indestructible": ("barbarian","minecraft:totem_of_undying",[attr([(MC+"max_health", to(4))]),
     mech("death_gamble", first_chance=.70, chance=.5, flip_seconds=1.6, result_seconds=1.5, immortal_seconds=1,
          area_damage=1, radius=3, knockback_blocks=5)], []),
 # Frenesí (revisión de balance del 07-12-2026): sustituye al +15 % de daño y a la Última Furia Inmortal.
 "suicidal_berserker": ("barbarian","minecraft:netherite_axe",[
     mech("frenzy", max_stacks=5, window_seconds=5, attack_speed_per_stack=.06, lifesteal_per_stack=.02)], []),
 # Huésped de la Plaga (id plague_corruptor; adenda de subclases del 29-11-2026): parásito con Saciedad y tecla propia.
 "plague_corruptor": ("barbarian","minecraft:rotten_flesh",[
     mech("resistant_blood", effects=["minecraft:hunger","minecraft:poison","minecraft:wither"], duration_reduction={"to":1.0}),
     mech("afflicting_strike", damage_per_second=2, duration_seconds=6, boss_factor=.5, contagion_radius=5),
     mech("plague_host", kill_satiety_health_divisor=5, decay_per_second=.01, decay_interval_seconds=30, sated_threshold=.6, hungry_threshold=.2, sated_reach=1.5,
          sated_lifesteal=.04, hungry_damage=.5, hungry_bonus=.10)], [ms(1,"release_parasite",True)]),  # balance 29-11: robo 10 → 6 %; 07-12: 4 %, alcance +1,5 y hambre +10 %
 # Cambiarrostros (sustituye al Caminante de Sombras): Catalejo de Espía y Disfraz.
 "face_changer": ("rogue","minecraft:spyglass",[], [ms(1,"spy_glass",True), ms(1,"disguise",True)]),
 # Ilusionista (adenda de subclases del 29-11-2026): el Señuelo pasa a ser el Doble de Sombras.
 # Revisión de balance del 29-11-2026 (+9 %): detección −25 → −10 %, el doble aguanta 1 golpe de mob, pierde el 60 % del
 # Sigilo al romperse y el crítico asegurado solo vale en el primer golpe a cada perseguidor.
 "shadow_illusionist": ("rogue","minecraft:armor_stand",[attr([(R("mob_detection"), to(-.10))]),
     mech("shadow_double", lifetime_seconds=6, mob_hits=1, player_hits=1, swing_seconds=1, blind_seconds=3, blind_radius=3,
          stealth_loss=.60)], [ms(1,"decoy",True)]),
 "arcane_blade": ("rogue","minecraft:amethyst_shard",[
     attr([(IR+"cooldown_reduction", to(.15,"multiply_base")), (IR+"spell_power", to(.15,"multiply_base")),
           (IR+"mana_regen", to(.15,"multiply_base")), (IR+"max_mana", to(150))]),
     mech("wall_mitigation", disciplines=[R("magic")], mitigation={"to":1.0}),
     # Hoja Arcana (adenda de subclases del 29-11-2026): Hechizo en la hoja (sustituye a la Emboscada Arcana).
     # Balance 29-11: +25/+50 % → +20/+35 %.
     # Revisión 01-12: solo se guardan conjuros ofensivos (los que muestran daño, más offensive_spells) y nunca los
     # continuos ni los de support_spells; el resto se lanza normal.
     mech("spell_blade", max_stored={"values":[1,1,1,1,2,2,2,2,2,2]}, power_bonus=.18, stealth_bonus=.32, mana_drain=.02,
          backlash_fraction=.5,
          offensive_spells=[IR+s for s in ("slow","root","blight","acid_orb","black_hole","frostwave","blizzard","heat_surge",
                                           "ice_tomb","gust","snowball","firefly_swarm","arcane_shackle","gravity_well","earthquake")],
          support_spells=[])], []),
 "beast_master": ("ranger","minecraft:bone",[
     mech("wild_bond", health=.20, damage=.20, speed=.25, max_pets=6),  # 07-12: +30/+30 % y 8 mascotas → +20/+20 % y 6
     mech("beast_safeguard", cooldown_seconds=300, idle_seconds=60, invulnerable_seconds=5)], []),
 # Flecha Garfio (id agile_scout; adenda de subclases del 29-11-2026): flechas de cuerda y disparo suspendido.
 "agile_scout": ("ranger","minecraft:tripwire_hook",[
     attr([(MC+"movement_speed", to(.05,"multiply_base"))]),
     # Balance 29-11 (+9 %): 3 s entre tirones; a los jugadores, la mitad de fuerza y nada si bloquean con escudo.
     # Ajuste del 07-12-2026 (auditoría +5 %): 20 bloques (antes 24), +15 % en el aire (antes +25 %), −20 % en el suelo
     # (antes −15 %) y 4 s entre tirones (antes 3).
     mech("grapple_arrow", range=20, max_pull=2.0, big_volume=2.5, suspend_seconds=1.5, air_shot_bonus=.15, ground_draw_penalty=-.20,
          pull_cooldown_seconds=4, player_pull_factor=.5)],
     [ms(1,"triple_jump",True,"double_jump")]),
 "sniper": ("ranger","minecraft:spyglass",[
     attr([(R("projectile_velocity"), to(2.0)), (R("bow_damage"), to(.40))]),  # 07-12: +45 → +40 % (Escondite)
     attr([(R("draw_speed"), to(-1.0,"multiply_total"))])],
     [ms(1,"lethal_shot",True,"heavy_shot"), ms(4,"sniper_mark",True), ms(7,"camouflage",True)]),  # revisión 01-12: repartidas por niveles
 # Adenda de subclases del 29-11-2026: el id breeze_master es ahora la Danza Aérea y triworld_guardian la Fusión Elemental.
 "breeze_master": ("monk","minecraft:phantom_membrane",[
     mech("aerial_dance", launch_velocity=.55, float_seconds=.5, air_per_hit=.08, air_max_bonus=.40, slam_per_block=1, slam_max=8,
          ground_penalty=-.15)], [ms(1,"wind_dash",True)]),
 "heavy_palm": ("monk","minecraft:piston",[
     attr([(R("unarmed_knockback"), to(1.0)), ("forge:entity_reach", to(.5,"multiply_base"))]),
     # Rev. 2.14: Golpe Cargado e Impacto; el Puño de Inhabilitación sale con cada Impacto (ya no es una probabilidad).
     # Balance 29-11 (−8 %): Golpe Cargado +20-50 → +30-70 %, Impacto 20-40 → 30-50 %, Inhabilitación cada 6 → 4 s.
     mech("charged_palm", charge_seconds=1, damage_bonus={"from":.3,"to":.7}, knockback_bonus=1.0),
     mech("palm_impact", window_seconds=1, flat_damage=2, damage_fraction={"from":.3,"to":.5}, stun_seconds=1),
     mech("disabling_fist", icd_seconds=4, duration_seconds=1.5)], []),
 "triworld_guardian": ("monk","minecraft:heart_of_the_sea",[
     # Balance 29-11 (−5 %): 9 cargas como máximo (antes 8) y se pierden ×1,33 de rápido (antes ×2).
     mech("elemental_fusion", max_charges=9, decay_factor=.75, secondary_decay_seconds=1.5, vapor_radius=2, vapor_blind_seconds=1,
          vapor_burn_seconds=2, magma_trail_seconds=3, magma_burn_seconds=2, magma_armor_reduction=.10, magma_armor_seconds=4,
          mud_root_seconds=1, mud_radius=3)], []),
}

for _sid, (_icon, _effects, _miles) in bard.SUBS.items(): subs[_sid] = ("bard", _icon, _effects, _miles)
for _sid, (_icon, _effects, _miles) in cleric.SUBS.items(): subs[_sid] = ("cleric", _icon, _effects, _miles)
for _sid, (_icon, _effects, _miles) in spin.SUBS.items(): subs[_sid] = (spin.CLASS_ID, _icon, _effects, _miles)
for _sid, (_icon, _effects, _miles) in druid.SUBS.items(): subs[_sid] = (druid.CLASS_ID, _icon, _effects, _miles)
for _sid, (_icon, _effects, _miles) in engineer.SUBS.items(): subs[_sid] = (engineer.CLASS_ID, _icon, _effects, _miles)

def armor(material): return [{"item": f"minecraft:{material}_{piece}", "slot": slot} for piece, slot in
                         (("helmet","head"),("chestplate","chest"),("leggings","legs"),("boots","feet"))]
KITS = {
 "mage": [{"item": IR+"copper_spell_book", "slot": "inventory", "spells": [{"id": IR+"magic_missile", "level": 1}]}] + armor("leather"),
 "paladin": [{"item": "minecraft:stone_sword", "slot": "mainhand"}] + armor("chainmail"),
 "barbarian": [{"item": "minecraft:iron_axe", "slot": "mainhand"}],
 "rogue": [{"item": "minecraft:iron_sword", "slot": "mainhand"}] + armor("leather"),
 "ranger": [{"item": "minecraft:bow", "slot": "mainhand"}, {"item": "minecraft:arrow", "count": 64, "slot": "inventory"}] + armor("leather"),
 "bard": bard.KIT,
 "cleric": cleric.KIT,
 spin.CLASS_ID: spin.KIT,
 druid.CLASS_ID: druid.KIT,
 engineer.CLASS_ID: engineer.KIT,
}

# Icono de cada rama en el árbol de habilidades (objetos vanilla, que siempre existen).
BRANCH_ICONS = {
 ("mage","power"): "minecraft:blaze_powder", ("mage","reserve"): "minecraft:lapis_lazuli", ("mage","cadence"): "minecraft:clock",
 ("mage","summoning"): "minecraft:skeleton_skull", ("mage","fluidity"): "minecraft:feather",
 ("paladin","cuirass"): "minecraft:iron_chestplate", ("paladin","will"): "minecraft:milk_bucket", ("paladin","push"): "minecraft:piston",
 ("paladin","banner"): "minecraft:white_banner", ("paladin","smite"): "minecraft:golden_sword",
 ("barbarian","fury"): "minecraft:fire_charge", ("barbarian","brutality"): "minecraft:diamond_axe", ("barbarian","iron_skin"): "minecraft:iron_ingot",
 ("barbarian","stampede"): "minecraft:saddle", ("barbarian","hardened"): "minecraft:rabbit_hide",
 ("rogue","shadow"): "minecraft:ink_sac", ("rogue","edge"): "minecraft:flint", ("rogue","wind"): "minecraft:sugar",
 ("rogue","toxins"): "minecraft:spider_eye", ("rogue","acrobatics"): "minecraft:rabbit_foot",
 ("ranger","aim"): "minecraft:target", ("ranger","cadence"): "minecraft:string", ("ranger","range"): "minecraft:spectral_arrow",
 ("ranger","special_arrows"): "minecraft:tipped_arrow", ("ranger","retreat"): "minecraft:leather_boots",
 ("monk","fist"): "minecraft:blaze_powder", ("monk","wind"): "minecraft:prismarine_shard", ("monk","skin"): "minecraft:cobblestone",
 ("monk","stance_mastery"): "minecraft:amethyst_shard", ("monk","meditation"): "minecraft:candle",
 ("bard","compas"): "minecraft:note_block", ("bard","resonance"): "minecraft:bell", ("bard","perfect_pitch"): "minecraft:goat_horn",
 ("bard","reverberation"): "minecraft:echo_shard", ("bard","dance"): "minecraft:music_disc_cat",
 **{("cleric", _b): _i for _b, _i in cleric.BRANCH_ICONS.items()},
 **{(spin.CLASS_ID, _b): _i for _b, _i in spin.BRANCH_ICONS.items()},
 **{(druid.CLASS_ID, _b): _i for _b, _i in druid.BRANCH_ICONS.items()},
 **{(engineer.CLASS_ID, _b): _i for _b, _i in engineer.BRANCH_ICONS.items()},
}
for cid, c in classes.items():
    for b, _ in c["branches"]: assert (cid, b) in BRANCH_ICONS, ("falta icono de rama", cid, b)

def dump(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(obj, f, ensure_ascii=False, indent=2); f.write("\n")

# Conjuros de Iron's (sin el espacio de nombres) exentos del muro de Magia, por clase.
MAGIC_WALL_EXEMPT_SPELLS = {
    # Flecha Mágica (Ender), Lluvia de Flechas (Evocación), Flecha de Fuego (Fuego), Flecha de Veneno (Naturaleza)
    "ranger": ["magic_arrow", "arrow_volley", "fire_arrow", "poison_arrow"],
}

base = os.path.join(out, "data", NS, NS)
for cid, c in classes.items():
    o = {"schema_version": 1, "display": {"icon": c["icon"], "roles": c["roles"]}}
    if KITS.get(cid): o["starting_kit"] = KITS[cid]
    o["crit_chance_bonus"] = c["crit"]
    o["walls"] = {R(k): v for k, v in c["walls"].items()}
    # Adenda del Ingeniero, 2: Pólvora (armas de fuego) en todas las clases; el Ingeniero es afín.
    if engineer.firearm_wall(cid) > 0: o["walls"][R(engineer.DISCIPLINE)] = engineer.firearm_wall(cid)
    # Adenda del Maestro del Giro: Esferas es su disciplina; el resto de clases tiene un muro fijo del 100 % (propuesta).
    if cid != spin.CLASS_ID: o["fixed_walls"] = {R("spheres"): 1.0}
    if c.get("experimental"): o["experimental"] = True
    # Regla 14: la escuela sagrada de Iron's solo es del Paladín; su muro de Magia no la toca.
    # Adenda del Bardo: la escuela musical es exclusiva del Bardo (−100 % fijo para el resto) y su muro de Magia
    # (−35 %) no la toca: su poder sale solo de Compás, el combo y el instrumento.
    # Adenda del Clérigo, 2.1: la sagrada es del Paladín y del Clérigo (sin muro de Magia para ninguno de los dos).
    # Adenda del Druida, 1: la escuela de naturaleza es del Druida (−100 % fijo para el resto; el Ranger conserva la
    # Flecha de Veneno, exenta por conjuro) y su muro de Magia no la toca.
    if cid in ("paladin", "cleric"):
        o["magic_wall_exempt_schools"] = [IR + "holy"]
        o["school_walls"] = {bard.MUSIC: 1.0, druid.NATURE: 1.0}
    elif cid == "bard":
        o["magic_wall_exempt_schools"] = [bard.MUSIC]
        o["school_walls"] = {IR + "holy": 1.0, druid.NATURE: 1.0}
    elif cid == druid.CLASS_ID:
        o["magic_wall_exempt_schools"] = [druid.NATURE]
        o["school_walls"] = {IR + "holy": 1.0, bard.MUSIC: 1.0}
    else:
        o["school_walls"] = {IR + "holy": 1.0, bard.MUSIC: 1.0, druid.NATURE: 1.0}
    # Conjuros concretos que se lanzan sin el muro de Magia (por conjuro, no por escuela): el Ranger y las flechas mágicas.
    if cid in MAGIC_WALL_EXEMPT_SPELLS: o["magic_wall_exempt_spells"] = [IR + s for s in MAGIC_WALL_EXEMPT_SPELLS[cid]]
    if TRAITS.get(cid): o["traits"] = TRAITS[cid]
    if c.get("armor_rule"): o["armor_rule"] = "disables_unarmored_passives"
    o["branches"] = [{"id": b, "display": {"icon": BRANCH_ICONS[(cid, b)]}, "max_points": 10, "effects": e,
                      "perks": [{"id": pid, "effects": pe} for pid, pe in PERKS[(cid, b)]]} for b, e in c["branches"]]
    o["milestones"] = c["milestones"]
    o["subclasses"] = [R(s) for s in c["subs"]]
    dump(os.path.join(base, "classes", cid + ".json"), o)
for sid, (parent, icon, effects, miles) in subs.items():
    dump(os.path.join(base, "subclasses", sid + ".json"),
         {"schema_version": 1, "class": R(parent), "display": {"icon": icon}, "effects": effects, "milestones": miles})

names = {
 "class": {"mage":"Mago","paladin":"Paladín","barbarian":"Bárbaro","rogue":"Pícaro","ranger":"Ranger","monk":"Monje","bard":bard.CLASS_NAME,"cleric":cleric.CLASS_NAME,
           spin.CLASS_ID: spin.CLASS_NAME, druid.CLASS_ID: druid.CLASS_NAME, engineer.CLASS_ID: engineer.CLASS_NAME},
 "subclass": {"chronomancer":"Cronomante","elementalist":"Elementalista","battle_mage":"Mago de Batalla",
   "blessed_guardian":"Protector","unyielding_bastion":"Cruzado","charging_juggernaut":"Juggernaut de Carga",
   "indestructible":"Indestructible","suicidal_berserker":"Berserker Suicida","plague_corruptor":"Huésped de la Plaga",
   "face_changer":"Cambiarrostros","shadow_illusionist":"Ilusionista de Sombras","arcane_blade":"Hoja Arcana",
   "beast_master":"Maestro de Bestias","agile_scout":"Flecha Garfio","sniper":"Francotirador",
   "breeze_master":"Danza Aérea","heavy_palm":"Palma Pesada","triworld_guardian":"Fusión Elemental"},
}
branch_names = {"mage":{"power":"Poder","reserve":"Reserva","cadence":"Cadencia"},
 "paladin":{"cuirass":"Coraza","will":"Voluntad","push":"Empuje"},
 "barbarian":{"fury":"Furia","brutality":"Brutalidad","iron_skin":"Piel de Hierro"},
 "rogue":{"shadow":"Sombra","edge":"Filo","wind":"Viento"},
 "ranger":{"aim":"Puntería","cadence":"Tensión","range":"Alcance"},
 "monk":{"fist":"Llama","wind":"Marea","skin":"Roca"},
 "bard":dict(bard.BRANCH_NAMES), "cleric":dict(cleric.BRANCH_NAMES), spin.CLASS_ID:dict(spin.BRANCH_NAMES),
 druid.CLASS_ID:dict(druid.BRANCH_NAMES), engineer.CLASS_ID:dict(engineer.BRANCH_NAMES)}
for (cid, bid), name in texts.EXTRA_BRANCH_NAMES.items(): branch_names[cid][bid] = name
for _sid, _name in bard.SUB_NAMES.items(): names["subclass"][_sid] = _name
# Textos del Bardo en las tablas comunes (habilidades, ramas, perks, mecánicas y parámetros).
for _aid, _p in bard.ABILITIES.items():
    assert _aid not in texts.ABILITIES, _aid
    texts.ABILITIES[_aid] = _p
texts.ABILITY_TEXT.update(bard.ABILITY_TEXT)
texts.CLASS_DESC["bard"] = bard.CLASS_DESC
texts.TRAIT_DESC["bard"] = bard.TRAIT_DESC
for _b, _d in bard.BRANCH_DESC.items(): texts.BRANCH_DESC[("bard", _b)] = _d
for (_b, _p), _t in bard.PERK_TEXT.items(): texts.PERK_TEXT[("bard", _b, _p)] = _t
texts.SUBCLASS_DESC.update(bard.SUB_DESC)
for _m, _n in bard.MECHANIC_NAMES.items():
    assert _m not in texts.MECHANIC_NAMES, _m
    texts.MECHANIC_NAMES[_m] = _n
for _k, _v in bard.PARAMS.items():
    assert _k not in texts.PARAMS, _k
    texts.PARAMS[_k] = _v
# Textos del Clérigo en las mismas tablas.
for _sid, _name in cleric.SUB_NAMES.items(): names["subclass"][_sid] = _name
for _aid, _p in cleric.ABILITIES.items():
    assert _aid not in texts.ABILITIES, _aid
    texts.ABILITIES[_aid] = _p
texts.ABILITY_TEXT.update(cleric.ABILITY_TEXT)
texts.CLASS_DESC["cleric"] = cleric.CLASS_DESC
texts.TRAIT_DESC["cleric"] = cleric.TRAIT_DESC
for _b, _d in cleric.BRANCH_DESC.items(): texts.BRANCH_DESC[("cleric", _b)] = _d
for (_b, _p), _t in cleric.PERK_TEXT.items(): texts.PERK_TEXT[("cleric", _b, _p)] = _t
texts.SUBCLASS_DESC.update(cleric.SUB_DESC)
for _m, _n in cleric.MECHANIC_NAMES.items():
    assert _m not in texts.MECHANIC_NAMES, _m
    texts.MECHANIC_NAMES[_m] = _n
for _k, _v in cleric.PARAMS.items():
    assert _k not in texts.PARAMS, _k
    texts.PARAMS[_k] = _v
# Textos del Maestro del Giro en las mismas tablas. Los parámetros que ya existen reutilizan su nombre.
for _sid, _name in spin.SUB_NAMES.items(): names["subclass"][_sid] = _name
for _aid, _p in spin.ABILITIES.items():
    assert _aid not in texts.ABILITIES, _aid
    texts.ABILITIES[_aid] = _p
texts.ABILITY_TEXT.update(spin.ABILITY_TEXT)
texts.CLASS_DESC[spin.CLASS_ID] = spin.CLASS_DESC
texts.TRAIT_DESC[spin.CLASS_ID] = spin.TRAIT_DESC
for _b, _d in spin.BRANCH_DESC.items(): texts.BRANCH_DESC[(spin.CLASS_ID, _b)] = _d
for (_b, _p), _t in spin.PERK_TEXT.items(): texts.PERK_TEXT[(spin.CLASS_ID, _b, _p)] = _t
texts.SUBCLASS_DESC.update(spin.SUB_DESC)
for _m, _n in spin.MECHANIC_NAMES.items():
    assert _m not in texts.MECHANIC_NAMES, _m
    texts.MECHANIC_NAMES[_m] = _n
for _k, _v in spin.PARAMS.items():
    assert _k not in texts.PARAMS, _k
    texts.PARAMS[_k] = _v
# Textos del Druida en las mismas tablas. Los parámetros que ya existen reutilizan su nombre.
for _sid, _name in druid.SUB_NAMES.items(): names["subclass"][_sid] = _name
for _aid, _p in druid.ABILITIES.items():
    assert _aid not in texts.ABILITIES, _aid
    texts.ABILITIES[_aid] = _p
texts.ABILITY_TEXT.update(druid.ABILITY_TEXT)
texts.CLASS_DESC[druid.CLASS_ID] = druid.CLASS_DESC
texts.TRAIT_DESC[druid.CLASS_ID] = druid.TRAIT_DESC
for _b, _d in druid.BRANCH_DESC.items(): texts.BRANCH_DESC[(druid.CLASS_ID, _b)] = _d
for (_b, _p), _t in druid.PERK_TEXT.items(): texts.PERK_TEXT[(druid.CLASS_ID, _b, _p)] = _t
texts.SUBCLASS_DESC.update(druid.SUB_DESC)
for _m, _n in druid.MECHANIC_NAMES.items():
    assert _m not in texts.MECHANIC_NAMES, _m
    texts.MECHANIC_NAMES[_m] = _n
for _k, _v in druid.PARAMS.items():
    if _k not in texts.PARAMS and _k not in races.RACE_PARAMS: texts.PARAMS[_k] = _v
# Textos del Ingeniero en las mismas tablas. Los parámetros que ya existen reutilizan su nombre.
for _sid, _name in engineer.SUB_NAMES.items(): names["subclass"][_sid] = _name
for _aid, _p in engineer.ABILITIES.items():
    assert _aid not in texts.ABILITIES, _aid
    texts.ABILITIES[_aid] = _p
texts.ABILITY_TEXT.update(engineer.ABILITY_TEXT)
texts.CLASS_DESC[engineer.CLASS_ID] = engineer.CLASS_DESC
texts.TRAIT_DESC[engineer.CLASS_ID] = engineer.TRAIT_DESC
for _b, _d in engineer.BRANCH_DESC.items(): texts.BRANCH_DESC[(engineer.CLASS_ID, _b)] = _d
for (_b, _p), _t in engineer.PERK_TEXT.items(): texts.PERK_TEXT[(engineer.CLASS_ID, _b, _p)] = _t
texts.SUBCLASS_DESC.update(engineer.SUB_DESC)
for _m, _n in engineer.MECHANIC_NAMES.items():
    assert _m not in texts.MECHANIC_NAMES, _m
    texts.MECHANIC_NAMES[_m] = _n
for _k, _v in engineer.PARAMS.items():
    if _k not in texts.PARAMS and _k not in races.RACE_PARAMS: texts.PARAMS[_k] = _v
lang = {}
for kind, m in names.items():
    for k, v in m.items(): lang[f"{kind}.{NS}.{k}.name"] = v
for c, m in branch_names.items():
    for b, v in m.items(): lang[f"branch.{NS}.{c}.{b}.name"] = v
results = {"ok":"Hecho.","no_class":"Aún no has elegido clase.","already_has_class":"Ya tienes una clase. Reiníciala para elegir otra.",
 "unknown_class":"Esa clase no existe o está desactivada.","unknown_branch":"Esa rama no existe en tu clase.","branch_full":"Esa rama ya tiene 10 puntos.",
 "subclass_locked":"La subclase se desbloquea con 15 puntos de clase base.","unknown_subclass":"Esa subclase no pertenece a tu clase.",
 "already_has_subclass":"Ya tienes una subclase. Reiníciala para elegir otra.","no_subclass":"Aún no has elegido subclase.",
 "subclass_cap":"Necesitas más puntos de clase base para subir la subclase.","not_enough_xp":"No tienes suficiente XP.",
 "in_combat":"No puedes hacer eso en combate.",
 "branch_locked":"Ya usas 3 ramas: las demás están bloqueadas hasta que reinicies la clase.",
 "unknown_perk":"Ese perk no existe en esa rama.","perk_unavailable":"Llena la rama (10 puntos) para elegir su perk.",
 "perk_already_chosen":"Ya elegiste el perk de esa rama. Solo cambia al reiniciar la clase.","class_disabled":"Esa clase está desactivada en este servidor.",
 # Puntos de clase (rev. 2.21).
 "no_points":"No tienes puntos de clase. Cómpralos con XP abajo del árbol, o consíguelos con libros de conocimiento o derrotando jefes.",
 "points_maxed":"Ya tienes los 40 puntos de clase.",
 "xp_purchase_disabled":"En este servidor los puntos de clase no se compran con XP.",
 "unknown_build":"Ese hueco de build está vacío.",
 "no_oblivion_book":"Necesitas un Libro de Olvido en la mano.",
 # Etapas del modpack (adenda_etapas_progresion.md).
 "stage_locked":"Ya llegaste al tope de nivel de tu etapa actual del modpack. Derrota a su jefe y a suficientes minijefes para avanzar.",
 # Segunda clase (propuesta_multiclase.md).
 "secondary_locked":"La segunda clase se desbloquea con 15 puntos de clase base.",
 "already_has_secondary":"Ya tienes una segunda clase. Reiníciala para elegir otra.",
 "no_secondary":"Aún no has elegido segunda clase.",
 "secondary_cap":"Necesitas más puntos de clase base para subir la segunda clase.",
 "secondary_same_class":"La segunda clase tiene que ser distinta de tu clase.",
 "secondary_branch_not_allowed":"Esa rama no se puede elegir como segunda clase.",
 "secondary_blocked_by_subclass":"Ya tienes subclase: ocupa el mismo hueco que la segunda clase. Reinicia la subclase para elegir una segunda clase.",
 "subclass_blocked_by_secondary":"Ya tienes segunda clase: ocupa el mismo hueco que la subclase. Reinicia la segunda clase para elegir una subclase."}
for k, v in results.items(): lang[f"msg.{NS}.result.{k}"] = v
lang.update({
 # Etapas del modpack: aviso al avanzar y diagnóstico de /clase etapa.
 f"msg.{NS}.stage_advance": "¡Avanzas a la etapa %s del modpack!",
 f"msg.{NS}.stage_info": "Etapa %s/%s · tope de nivel %s (tienes %s)",
 f"msg.{NS}.stage_info.no_cap": "ninguno",
 f"msg.{NS}.stage_info.gated": "Jefe: %s · minijefes de esta etapa: %s de %s · %s",
 f"msg.{NS}.stage_info.boss_dead": "derrotado",
 f"msg.{NS}.stage_info.boss_alive": "vivo",
 f"msg.{NS}.stage_info.ready": "puede avanzar al llegar al tope",
 f"msg.{NS}.stage_info.not_ready": "aún no cumple los requisitos de la etapa",
 f"msg.{NS}.stage_info.ungated": "Esta etapa no limita el nivel (etiqueta del jefe vacía o etapas desactivadas).",
 f"msg.{NS}.choose_prompt": "Elige tu clase (haz clic en una):",
 f"msg.{NS}.xp_charged": "Has gastado %s de XP. Siguiente nivel: %s de XP.",
 f"msg.{NS}.xp_refunded": "Reinicio hecho. Se te han devuelto %s de XP (se pierde una parte en cada reinicio).",
 f"msg.{NS}.info": "Clase: %s | Base: %s/30 | Subclase: %s (%s/%s) | %s",
 f"msg.{NS}.next_cost": "Siguiente punto: %s XP",
 f"msg.{NS}.max_level": "Nivel máximo alcanzado",
 f"msg.{NS}.xp_charged_max": "Has gastado %s de XP. Has alcanzado el nivel máximo.",
 f"msg.{NS}.none": "ninguna",
 f"msg.{NS}.suspended": "Tu clase ya no existe en este servidor. Usa /clase reiniciar clase.",
 f"msg.{NS}.validate_ok": "Todas las definiciones son válidas (%s clases).",
 f"msg.{NS}.reset_done": "Clase de %s reiniciada.",
})
for aid, params in texts.ABILITIES.items():
    dump(os.path.join(base, "abilities", aid + ".json"), {"schema_version": 1, **params})
for aid, (name, desc) in texts.ABILITY_TEXT.items():
    lang[f"ability.{NS}.{aid}.name"] = name
    lang[f"ability.{NS}.{aid}.desc"] = desc
assert set(texts.ABILITY_TEXT) == set(texts.ABILITIES)
for cid, desc in texts.CLASS_DESC.items(): lang[f"class.{NS}.{cid}.desc"] = desc
for (cid, bid), desc in texts.BRANCH_DESC.items(): lang[f"branch.{NS}.{cid}.{bid}.desc"] = desc
for (cid, bid, pid), (name, desc) in texts.PERK_TEXT.items():
    lang[f"perk.{NS}.{cid}.{bid}.{pid}.name"] = name
    lang[f"perk.{NS}.{cid}.{bid}.{pid}.desc"] = desc
assert set(texts.PERK_TEXT) == {(c, b, p) for (c, b), ps in PERKS.items() for p, _ in ps}
for cid, desc in texts.TRAIT_DESC.items(): lang[f"class.{NS}.{cid}.trait"] = desc
assert set(texts.TRAIT_DESC) == set(TRAITS)
for sid, desc in texts.SUBCLASS_DESC.items(): lang[f"subclass.{NS}.{sid}.desc"] = desc
for mid, name in texts.MECHANIC_NAMES.items(): lang[f"mechanic.{NS}.{mid}.name"] = name
for did, name in texts.DISCIPLINE_NAMES.items(): lang[f"discipline.{NS}.{did}.name"] = name
for key, label in texts.PARAMS.items(): lang[f"param.{NS}.{key}"] = label.split("|")[0]
lang.update(texts.UI)
# Rasgos visuales de raza: pantalla de aspecto, ranuras y formas.
import race_look
_rl = race_look.lang()
for key in _rl: assert key not in lang, key
lang.update(_rl)
# Razas (anexo de razas): races/*.json y sus textos.
races.EXISTING_PARAMS = set(texts.PARAMS)
for key, label in races.RACE_PARAMS.items():
    assert key not in texts.PARAMS, key
    texts.PARAMS[key] = label
    lang[f"param.{NS}.{key}"] = label.split("|")[0]
lang.update(races.build(dump, base))
import rites
rites.write_static(dump, out)
for key in allies.UI: assert key not in lang, key
lang.update(allies.UI)
for key in bonds.UI: assert key not in lang, key
lang.update(bonds.UI)
# Equipo de Clase (rev. 2.20): recetas, tags, modelos, tipos de daño y textos.
import gear
gear_lang = gear.build(dump, out)
for key in gear_lang: assert key not in lang, key
lang.update(gear_lang)
# Bardo: instrumentos, partituras, materiales, recetas, tags, conjuros y textos.
bard_lang = bard.build(dump, out)
for key in bard_lang: assert key not in lang, key
lang.update(bard_lang)
# Clérigo: tipo de daño del Sacrificio final y textos de interfaz.
cleric_lang = cleric.build(dump, out)
for key in cleric_lang: assert key not in lang, key
lang.update(cleric_lang)
# Maestro del Giro: bolas, bandolera, recetas, modelos, tipos de daño, tags, encantamientos y textos de interfaz.
spin_lang = spin.build(dump, out)
for key in spin_lang: assert key not in lang, key
lang.update(spin_lang)
# Druida: tabla de bestias, recetas, tags, tipo de daño de las Enredaderas, modelos y textos de interfaz.
druid_lang = druid.build(dump, out)
for key in druid_lang: assert key not in lang, key
lang.update(druid_lang)
# Ingeniero: tags de armas y munición, tipos de daño, alambre de espino y textos de interfaz.
engineer_lang = engineer.build(dump, out)
# Flecha Garfio (adenda de subclases del 29-11-2026): flecha de cuerda (modelo, receta y etiqueta de flechas).
dump(os.path.join(out, "assets", NS, "models", "item", "rope_arrow.json"),
     {"parent": "minecraft:item/generated", "textures": {"layer0": f"{NS}:item/rope_arrow"}})
dump(os.path.join(out, "data", NS, "recipes", "rope_arrow.json"),
     {"type": "minecraft:crafting_shapeless", "category": "equipment",
      "ingredients": [{"item": "minecraft:arrow"}] * 4 + [{"item": "minecraft:string"}],
      "result": {"item": f"{NS}:rope_arrow", "count": 4}})
dump(os.path.join(out, "data", "minecraft", "tags", "items", "arrows.json"), {"replace": False, "values": [f"{NS}:rope_arrow"]})
for key in engineer_lang: assert key not in lang, key
lang.update(engineer_lang)
# Dificultad por zona: tag de mobs que nunca la reciben.
difficulty_lang = difficulty.build(dump, out)
for key in difficulty_lang: assert key not in lang, key
lang.update(difficulty_lang)
# Descripciones de efectos (JEED) y páginas de información de JEI.
import descriptions
descriptions_lang = descriptions.lang()
for key in descriptions_lang: assert key not in lang, key
for _e in descriptions.EFFECT_DESC: assert f"effect.{NS}.{_e}" in lang, ("efecto sin nombre", _e)
lang.update(descriptions_lang)
# Unidades de los parámetros, para que el cliente sepa formatearlos: "%" porcentaje, "s" segundos.
dump(os.path.join(out, "assets", NS, "rites_and_paths_param_units.json"),
     {k: v.split("|")[1] for k, v in sorted(texts.PARAMS.items()) if "|" in v})
attr_names = {"music_spell_power":"Poder de la escuela musical","music_magic_resist":"Resistencia a la magia musical","crit_damage":"Daño crítico","backstab_crit_damage":"Daño crítico desde invisibilidad","jump_bonus":"Altura de salto","unarmed_damage":"Daño desarmado","unarmed_knockback":"Empuje desarmado","bow_damage":"Daño con arco","draw_speed":"Velocidad de carga del arco","projectile_velocity":"Velocidad de proyectiles","zoom":"Zoom","mob_detection":"Detección por mobs","debuff_resistance":"Resistencia a efectos negativos","knockback_dealt":"Empuje infligido","healing_received":"Curación recibida","sneak_speed":"Velocidad agachado","spell_size":"Tamaño de conjuros","crit_chance":"Probabilidad de crítico"}
for k, v in attr_names.items(): lang[f"attribute.{NS}.{k}"] = v
# Idiomas. El texto fuente está en español (es_es y las variantes hispanas, que Minecraft NO
# enlaza entre sí: sin copia, un jugador en es_mx vería inglés). en_us sale de tools/i18n/en_*.json
# (clave -> inglés) y sirve además de respaldo para cualquier idioma sin traducción.
import glob as _glob
en = {}
for f in sorted(_glob.glob(os.path.join(os.path.dirname(os.path.abspath(__file__)), "i18n", "en_*.json"))):
    with open(f, encoding="utf-8") as fh: en.update(json.load(fh))
missing = sorted(set(lang) - set(en)); extra = sorted(set(en) - set(lang))
assert not missing, f"faltan traducciones al inglés: {missing[:10]} ({len(missing)})"
assert not extra, f"traducciones inglesas de claves que ya no existen: {extra[:10]} ({len(extra)})"
import re as _re
_ph = lambda t: sorted(_re.findall(r"%(?:\d\$)?[sdf%]", t))
bad = [k for k in lang if _ph(lang[k]) != _ph(en[k])]
assert not bad, f"marcadores %s distintos entre es y en: {bad[:10]}"
# Todas las variantes de español que trae Minecraft (no se enlazan entre sí).
for locale in ("es_es", "es_mx", "es_ar", "es_cl", "es_uy", "es_ve", "es_ec"):
    dump(os.path.join(out, "assets", NS, "lang", locale + ".json"), dict(sorted(lang.items())))
dump(os.path.join(out, "assets", NS, "lang", "en_us.json"), dict(sorted(en.items())))
# Idiomas traducidos desde el inglés: tools/i18n/<locale>_<n>.txt tiene una línea "<índice> <texto>"
# por cada clave de en_<n>.json (en el orden del archivo). Se valida que los índices vayan seguidos y que los
# marcadores %s/%d coincidan con el inglés. Un archivo puede quedarse corto: las claves del final que aún no tienen
# traducción no se escriben en ese idioma y Minecraft enseña el inglés (se avisa de cuántas faltan).
for locale in ("zh_cn", "ru_ru", "pt_br", "pt_pt", "de_de", "fr_fr", "zh_tw", "ja_jp", "it_it"):
    tr = {}
    for f in sorted(_glob.glob(os.path.join(os.path.dirname(os.path.abspath(__file__)), "i18n", "en_*.json"))):
        part = os.path.basename(f)[3:-5]
        tf = os.path.join(os.path.dirname(f), f"{locale}_{part}.txt")
        with open(f, encoding="utf-8") as fh: keys = list(json.load(fh))
        vals = []
        with open(tf, encoding="utf-8") as fh:
            for ln, line in enumerate(fh.read().split("\n")):
                if not line.strip(): continue
                idx, _, txt = line.partition(" ")
                assert idx == str(len(vals)), f"{locale}_{part}.txt línea {ln + 1}: se esperaba el índice {len(vals)} y hay {idx}"
                vals.append(txt)
        assert len(vals) <= len(keys), f"{locale}_{part}: {len(vals)} valores para {len(keys)} claves"
        tr.update(zip(keys, vals))
    assert set(tr) <= set(en), f"{locale}: claves que no están en en_us"
    if len(tr) < len(en): print(f"aviso: {locale} sin traducir: {len(en) - len(tr)} textos (se verán en inglés)")
    bad = [k for k in tr if _ph(tr[k]) != _ph(en[k])]
    assert not bad, f"{locale}: marcadores distintos al inglés: {bad[:10]} ({len(bad)})"
    dump(os.path.join(out, "assets", NS, "lang", locale + ".json"), dict(sorted(tr.items())))
