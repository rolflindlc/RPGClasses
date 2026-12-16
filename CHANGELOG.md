# Changelog

## Unreleased

### Changed
- **Class walls apply in full from the starting level** (all disciplines, including the multiplicative Magic wall): they no longer grow with base class points. Mitigation passives still reduce them. Design doc rev. 2.8.

### Added
- **Second class: class identity and keys**: Bard, Cleric, Druid, Engineer and Spin Master checks now accept the second class, and class scaling (Monk, Spin Master, Bard, Druid beast tier) uses that class' own level. The primary class' milestones no longer count second-class points. When both classes have a class-specific key (G), the primary's works alone and the second class' needs Shift. Class gear stays primary-only.
- **Second class screen**: a "Second class" button on the class screen (below Allies) opens a screen to pick another class and
  one of its branches (from 15 base points, instead of a subclass), spend points, choose the branch perk and reset it. Classes
  marked experimental are not listed.
- **Second class on the HUD**: the client now resolves the player's classes the same way as the server (`ClientClassAccess`).
  The ability list shows the second class' key abilities after the primary ones, tagged with the class name, and
  hides the ones the Druid transformation suspends (the slot keeps its place). Passive checks on the client (wall climb, double
  jump, light step, Cleric) include the second class.
- **Second class and the Druid transformation**: while transformed into a beast, only the Druid's class counts and the other
  class is suspended (passives, perks, mechanics, walls and key abilities), whether the Druid is the primary or the second
  class. Ability slots keep their order while transformed; a suspended one just shows a message. Also: the second class'
  Coraza (equipped armor) and Wound Fury branch effects now work.
- **Second class, server wiring (no screen yet)**: new `Loadout`/`ClassAccess` single access point for "what do the player's
  classes give", used now by stat recompute, damage walls, mechanics, unlocked abilities and `/clase info`. New actions and
  commands to try it: `/clase segunda <clase> <rama>`, `/clase segundapunto`, `/clase segundaperk <perk>` and
  `/clase reiniciar segunda`. Class-specific mechanics (Bard, Cleric, Engineer, Druid...) still only run for the primary
  class; the Druid transformation suspension comes next.
- **Second class, stats and walls (pure logic, not wired into the game yet)**: attribute totals, mechanics, unlocked actives
  and wall formula for the second class. It adds only its chosen branch (+ perk), no base traits; the primary wall drops up to
  50 % in disciplines the second class is proficient in (scaling with its points) and the second class' own wall counts at
  points/30; fixed walls (Spheres, schools) stay with the primary class. First two key abilities of the second class unlock at
  5 and 10 points.
- **Second class, data and rules only (no UI or gameplay effect yet)**: the progress state, save format (v5), saved builds and
  progression rules for a second class that takes the subclass slot (one branch of another class, same unlock and level cap
  as the subclass), plus an optional `allowed_as_secondary` flag on branches. Nothing grants or uses it in game yet.
- **Ambient race particles**, subtle and off on "Minimal" particles: slimes splash jelly when they land (like vanilla
  slimes, tinted if you changed the colour) and drip while moving, tritons drip water for a few seconds after leaving
  water and blow bubbles while swimming, infernals steam in rain, undead shed flecks of ash, arcane elves draw
  enchanting runes and sylvan elves leave sprouts as they walk, colossi kick up dust from the block on each stride,
  draconids puff their element from the nose, unicorn horns and Deva halos glint, pegasi leave little clouds while
  gliding, Deva wings shed feathers of their colour, and the dwarf soot beard smokes now and then. They follow the
  same hiding rules as the traits, and nothing appears in front of your own face in first person.
- **Light animations for race traits:** tails sway side to side and up and down (livelier while walking), elf and
  goblin ears twitch every few seconds, triton fins ripple, centaur manes and ponytails swing when walking and slime
  jelly wobbles. Each player has their own phase so two players of the same race do not move in sync.
- **Deva wings with a model** during the Celestial Transformation (feathered, of light, small or tattered; colour
  and position customizable on the Appearance screen), synced to everyone who sees the Deva. More shapes for the
  thinner trait slots: infernal tails (whip, forked, curled), draconid tails (spiked, short), triton arm fins (long,
  frills) and glow marks (stripes, freckles), undead wisps, colossus boulder pauldrons, centaur wings (half open,
  small), horns (short, curved) and manes (ponytail, long).
- **Visual race traits** on the player model for every race except Human: elf ears, orc tusks, dwarf beard, goblin
  ears and nose, triton fins, infernal horns and tail, undead fangs/bones/mist, slime jelly, colossus pauldrons,
  draconid horns, tail and scales in their element colour, centaur wings/horn/braid and the Deva halo. Each subrace
  has its own default shape and colour. New **Appearance** screen (button in the Race tab): any shape of your race,
  colour (subrace, skin tone, hair or free), ±2 px, ±15° and 80–120% size. Owners can hide their traits for everyone;
  `raceTraitsOthers` in the client config hides other players' traits. Works with Epic Fight animations.
- **New race: Deva** (design in `adenda_deva.md`). Own light with a detection cost (mobs notice you from 50% farther)
  and a **Celestial Transformation** (racial key 1, 10-16 s, wings as particles for now). Subraces: **Fallen** (nearby
  non-boss mobs flee and you run faster, your light goes out; at Rank 3 you end invisible and fast), **Scourge**
  (burning aura paid with your own health, a scorched trail on the ground that fades after 30 s, a final burst at
  Rank 3) and **Judge** (your light reveals invisible creatures, you included; Sentence marks enemies that take more
  damage and cannot get away). 9 new rites, a new `open_day` kill filter and the `rite/purge_targets` entity tag.
  Pending: rite dilemmas at the Race Altar, the sacred-power bonus for Paladin/Cleric Deva, and real wing models.
- **Firearms (Create: Gunsmithing / NTGL):** new **Gunpowder** discipline. Gun hits, their explosions and their flames
  now go through the class damage pipeline (walls and crits); until now firearms ignored the mod entirely. Walls: Ranger
  −40%, Rogue −50%, Barbarian/Paladin/Monk/Bard/Spin Master −60%, Mage/Cleric/Druid −75%. Rangers take no Gunpowder wall
  with ballista spears. The pneumatic hammer counts as a heavy weapon. NTGL is optional and detected at runtime.
- **New class: Engineer** (needs NTGL and Create: Gunsmithing). Ranged burst damage paid for with crafted ammo.
  - **Active reload:** reloading shows a bar under the crosshair; press reload again in the green zone for an instant
    reload and +15% damage for 4 s, in the yellow zone for an instant reload; outside, the gun jams (+50% reload time).
  - **Armorer** trait: +50% ammo when crafting it by hand. Starting kit: flintlock and 24 paper cartridges.
  - **Branches:** Improvised Ammo (25% special first bullet: incendiary, stunning or freezing; the next type is shown
    on the HUD), Moving Reload (faster while reloading, speed burst on a perfect reload), Perfect Streak (+5% damage
    per perfect reload in a row, up to 6), Holster (hotbar guns reload themselves) and Marksman (−40% spread, +10%
    damage beyond 15 blocks), each with two perks (rusted/arcane ammo, tactical retreat/reload dash, fragile/steady
    streak, rotating bandolier/throwing gun, headhunter/suppression).
  - **Abilities:** Rifle Butt (automatic on a melee hit with a gun: knockback and 0.5 s stun, 12 s), Suppressing Fire
    (level 15) and Last Magazine (level 30).
  - **Gunslinger:** Quick Hand, Duelist, Fan the Hammer and Dead Eye. **Artillerist:** Hot Barrel, Iron Arm,
    Bombardment and Siege Mode (no ammo spent). **Artificer:** shared charges (1/2/3) for turrets built from the gun in
    your hand (70% of its stats, ammo from your inventory, break in one hit and come back to you), invisible mines and
    barbed-wire trenches; three keys of its own (G, Y, U by default).
  - Turrets keep firing while their owner is dead (own magazine) or offline (free ammo, but no drops or XP).
  - Three new HUD elements in the HUD editor: active reload, special bullet and streak, Artificer charges.
- Network protocol bumped to 25 (client and server must match).

### Changed
- **Druid rework, closed list of forms:** only the species in `druid_beasts.json` can be learned and used (77 forms:
  44 vanilla, 17 from Alex's Mobs, 6 from Alex's Caves, 3 from Mowzie's Mobs, 4 from L_Ender's Cataclysm, the ice
  spider, the snow fox and the Ice and Fire hippogryph; no bosses or minibosses). The automatic "any animal" rule, the
  `druid/allowed` tag and the miniboss rule are gone; datapacks can still add or remove rows (`druid/forbidden` still
  vetoes). Every form has hand-tuned health, damage, armor, speed and movement instead of values read from the mob.
  New vanilla forms: guardian (beam), phantom (dive), silverfish (burrow), endermite (blink) and zoglin.
- **Druid form tiers:** each form has a tier (I-IV) that sets the level it needs (0/10/20/30), its knowledge points
  (1-4) and its mana (20/35/55/80, +25% flying or aquatic). The bestiary lists the whole closed list sorted by tier,
  with tier and role (tank, damage, mobility, scouting, control, support, water, flight) and "???" for undiscovered
  species. Learned species that left the list are kept but hidden.
- **Wild Shape cast time 6 s → 3 s** (Circle of the Moon keeps 1 s).
- **Forms without an ability get a trait:** fish swim even faster, cows, sheep, mooshrooms and pigs heal on grass
  (graze), horses, donkeys, mules and camels step up blocks, parrots and crows dodge projectiles; the panda rolls and
  the sniffer sniffs out nearby creatures.
- **Bodies of modded forms** now run their own animation tick (no AI, no physics) so Citadel/GeckoLib models walk and
  attack; a species that fails falls back to the old animation (`"tick_body"` per row overrides it).
- **Paladin subclass rework (16-12-2026).** The old subclasses only worked standing still, with the shield raised or
  walking in a straight line, mostly helped allies and only stopped projectiles. Saved subclass levels are kept.
  - **Protector** (replaces Projected Aegis, same id): *Holy Aegis* absorption (10→25% of max health) that refills
    after 5 s without taking damage; *Ward* (new active): look at an ally to take 30→50% of the damage they receive,
    reduced by your own armor (1 ally, 2 at level 10); level 5 *Shared Bulwark* gives your wards Bulwark and leaps you
    to them. −15% damage dealt.
  - **Crusader** (replaces Consecrated Ground, same id): *Armed Faith* (+0.5→1.5% holy spell power per armor point),
    a *Crusade Aura* that follows you (3→5 blocks, 0.5→1.5 holy damage/s, ×2 vs undead and Nether mobs) and
    *Communion* (holy self-buffs and self-heals also reach allies in the aura at 50%); level 5 *Radiant Bulwark*
    doubles the aura and makes holy spells free during Bulwark. −15% melee weapon damage.
  - **Charging Juggernaut:** Momentum builds moving in any direction, is kept 1.5 s after stopping and no longer
    shoves mobs aside (+20→40% next hit). *Charging Bulwark* is now a single 1 s charge when Bulwark starts (you keep
    control afterwards); bosses take the slam damage once per charge.
- **Spin Master (experimental), full-branch traits (07-12-2026).** **Scan** full: critical hits with balls give double
  Spin (**Precise Spin**). **Curve** full: a curved ball that hits at least 25° away from where it was thrown (still in
  its curved flight, no bounce or redirect) can't be blocked with a shield and deals +15% (**Magnus Effect**). The
  class stays out of the balance average; the audit now puts it at −9%.
- **Numeric balance pass (07-12-2026).** After the reworks above, every class and subclass is within ±4% of the average
  in the balance audit (vanilla armor):
  - **Mage:** Plenitude +12% (was +15% in the first pass). **Ranger:** Headshot +20% (was +25%), Volley arrows at 50%
    (were 60%). **Engineer:** Perfect Streak +6% per stack (was +5%), Steady Sights +15% beyond 15 blocks (was +10%).
  - **Grapple Arrow:** 20-block reach (was 24), 4 s between pulls (was 3), +15% for air shots (was +25%) and −20% draw
    speed on the ground (was −15%). **Beast Master:** pets +20% health and damage (were +30%), up to 6 (were 8).
    **Sniper:** +40% bow damage (was +45%) and +15% for the first shot from the Hideout.
  - **Indestructible:** +4 max health (was +10) and the first coin at 70% (was 75%). **Plague Host:** sated life steal 4%
    (was 6%) and +1.5 reach (was +2); hungry +10% damage (was +15%); releasing the parasite every 60 s (was 45).
  - **Shadow Illusionist:** the double lasts 6 s (was 8). **Arcane Blade:** Spell in the Blade +18%/+32% (was +20%/+35%).
  - **War Chanter:** Martial Combo up to +38% (was +30%) and Resonant Strike up to 110% (was 100%). **Minstrel:** Recital
    takes three quarters off the cooldown (was half), every 10 s (was 12). **Enchanter:** control effects +80% (was +65%).
  - **Martyr:** +15% max health (was +10%) and Resolve −25% damage taken (was −20%).
- **Suicidal Berserker: Frenzy (07-12-2026).** Replaces the +15% damage and the Last Immortal Fury (too close to the
  Indestructible's "don't die" coin). Each kill adds a stack (up to 5) and renews a 5 s window; each stack gives +6%
  attack speed and 2% melee life steal. While it lasts you can't block with a shield or eat. New effect icon.
- **Barbarian, Brutality:** keeps +50% crit damage; with the branch full, the damage left over from a killing crit
  jumps to the nearest enemy within 4 blocks (**Overkill**; it doesn't crit again).
- **Cleric: Divine Reserve → Fervor (07-12-2026).** +100 max mana (was +300 and +40% regeneration, the same branch as
  the Mage's Reserve). Your base regeneration doesn't drop, and each injured ally (below 75% health) within 16 blocks
  gives +8% mana regeneration, up to 4. Its perks (Faith Return, Blind Faith) stay.
- **Rogue (07-12-2026): milestones at levels 5, 15 and 30** (before, only Stealth).
  - **Lingering Shadow (level 5, passive):** if Stealth ends within 1 s of attacking from it (you stand up or the bar
    runs out), you stay invisible for 1.5 s to everyone but the one you hit; your next hit on another target counts as
    from Stealth (guaranteed crit).
  - **Vanish (level 15, active, 40 s):** instant Stealth that spends no bar for 3 s, even if it is empty or locked.
    Mobs within 24 blocks that were chasing you lose you and get Slowness II for 2 s. With the Shadow Double, your
    double comes out too.
  - **Coup de Grâce (level 30, active, 45 s):** your next melee hit on an enemy within 5 s adds 25% of the health it is
    missing (10% against bosses), up to 40 extra damage.
  - **Full-branch traits:** **Edge** +20% attack speed and +60% crit damage (were +25% and +75%); full, killing with a
    crit gives back 30% of the Stealth bar (**Assassin's Cycle**). **Wind** +28% speed (was +35%); full, your steps,
    falls, splashes and swimming make no vibrations (**Silent Steps**: no sculk sensors, no Warden).
- **Mage (07-12-2026).**
  - **Overload (new active, level 15, 40 s)** replaces Free Cast II: the next spell you cast within 10 s comes out
    2 levels higher (it can go above the spell's maximum, like Iron's affinity rings), paying that level's mana; then
    you don't regenerate mana for 8 s. The level-30 free-cast slot is now the second slot (`/clase conjuro 2`) with
    5 charges (the old II and III together) and a 200-mana cost limit. Saves with a spell bound to the old third slot
    move it to the second one if it is free.
  - **Full-branch traits:** **Power** +30% spell power (was +40%); full, spells cast with 75% mana or more deal +12%
    (**Plenitude**). **Reserve** +150 max mana (was +200); full, dropping below 15% mana restores 30% at once, every
    90 s (**Arcane Second Wind**). **Cadence** −15% cooldowns (was −20%); full, casting a spell from a different school
    than the previous one takes 1 s off your other spell cooldowns (**Alternation**).
- **Ranger (07-12-2026).**
  - **Volley (new active, level 10, 20 s):** for 8 s, your next bow or crossbow shot fires a fan of 5 arrows at 50%
    damage each. It spends 3 arrows (2 from your inventory, the way your weapon looks for ammo; with fewer, the fan is
    smaller) and the extra arrows can't be picked up. They copy the shot arrow: potion, fire, bow bonus and perks.
    It is the Ranger's first active ability, on the first ability key.
  - **Full-branch traits:** the three base branches keep about 75% of their numbers and gain a trait at 10 points.
    **Aim:** +22% bow damage (was +30%); full, arrows that hit the head deal +20% (**Headshot**). **Tension:** +22%
    draw speed (was +30%); full, after a kill the next arrow you draw within 8 s is fully drawn at once (**Instinctive
    Draw**, no damage penalty). **Range:** +75% projectile speed (was +100%); full, your arrows don't drop for their
    first 24 blocks (**Straight Shot**).
- **Sniper: Camouflage → Hideout (07-12-2026).** It no longer makes you invisible. Crouched and still for 2 s, mobs
  farther than 12 blocks can't detect you and the ones chasing you from farther away lose you; other players don't see
  your name. Your first shot from hiding deals +15%. Moving, standing up or shooting breaks it. Network protocol bumped
  to 29 (client and server must match).
- **Paladin: one hit counter (07-12-2026).** Divine Smite is now the only hit counter of the class; Judgement and
  Shockwave fire with it instead of counting their own hits.
  - **Judgement:** each Divine Smite also deals 60% of its holy bonus to enemies within 2 blocks of the target. It no
    longer lowers attack damage (the −10% is gone).
  - **Shockwave:** each Divine Smite pushes enemies within 3 blocks away. It no longer deals damage.
  - **Condemnation → Oath:** the hit still marks one target at a time for 6 s, but the mark no longer gives +15% damage.
    If the marked enemy hurts one of your allies (not you), it takes 20% of that damage as holy damage and is slowed
    for 1 s. The effect is now called Under Oath.
  - **Life Banner:** no longer regenerates. 15% of the damage your allies take inside the aura (not you) comes back to
    them as healing 3 s later, if they are still alive and not downed. The Angel's Halo now adds its full healing on
    top of it.
- **Branch names (07-12-2026)** no longer repeat between classes: Ranger Cadence → Tension; Monk Fist, Wind and Skin →
  Flame, Tide and Rock; Engineer Marksman → Steady Sights; Cleric Aegis → Overflowing Grace, with its perks Deep Grace
  and Fleeting Grace (were Deep Aegis and Swift Aegis). Only the names change.
- **Prayer without range limit (07-12-2026).** The Intercessor's Prayer lists every allied player and every loaded pet
  of the same dimension, at any distance (before: the server view distance minus one chunk, measured from the body).
  Moving away no longer breaks it; it still ends if the ally changes dimension or dies.
- **Artificer keys (07-12-2026).** Pressing the Mine or Trench key before unlocking it now says at which subclass level
  it unlocks (4 and 8) instead of doing nothing.
- **Balance without Improved Armor (07-12-2026).** The pack goes back to vanilla armor maths, so the defensive part
  of the 26-11 Paladin compensation is reverted: **Taunt** is back to −20% damage taken for 4 s (was −30% for 6 s). The
  Paladin keeps no speed penalty and Divine Smite every 3 hits at +50%; without them vanilla puts him in tier C.
  **Monk, Martial Body:** unarmored armor 8 and toughness 2 at full base (was 13/4); with vanilla armor 5 Stone
  charges sat far above the average (tier A +7%), now 0 charges are below the average, 5 at it and 10 above. The
  balance audit (`tools/balance_audit.py`) now uses vanilla armor by default (`--flat` for the old curve).
- **Riders hidden in first person (07-12-2026).** A Centaur or Colossus Carrier no longer has the rider it carries
  drawn over its own camera in first person; in third person (F5) the rider is shown as before.
- **Mitotic Slime diagnostics (07-12-2026).** Every lethal blow on a Mitotic Slime writes one line to `latest.log`
  (`[Rites & Paths] Mitosis ...`) with the damage type, the attacker and whether it split or why not (cooldown, not an
  enemy blow, last copy, or a Slime without the mitosis mechanic). Dying with the split on cooldown now shows the time
  left in the action bar.
- **Fixed-power spells (06-12-2026).** New server config list `fixedPowerSpells` (default
  `lubbocks_item_n_extra:dragon_shot`): those spells suffer no Magic wall from any class (or from unclassed players) and
  do not scale with spell power: general and school spell power are held at ×1 while casting.
- **Translations (02-12-2026).** The texts changed on 01–02-12 (Viscous Slime, Chronomancer, Evocation, racial spells
  without class walls, Centaur and group rites, staggered abilities) are translated into the nine other languages
  (`tools/i18n/*_21` to `*_24`); none of them falls back to English any more.
- **Racial spells ignore class walls (02-12-2026).** Infernal and Shaper racial spells and the Draconid breath no longer
  suffer the class Magic wall (replaces rev. 2.12), so rites that need racial damage are doable for every class.
- **Viscous-style rite fixes for other races:** the Centaur Warrior rites (*War Charge*, *Unbroken Gallop*) now count
  ranged attacks (arrows, projectiles and spells) made at ≥40% speed; the melee damage bonus is unchanged. *Caravan*
  (Porter) counts damage from your pets and summons as well as a mounted ally; *Radiant Aura* (Unicorn) already counted
  pets as allies and its text now says so.
- **Staggered subclass abilities:** Sniper gets *Lethal Shot* at level 1, *Sniper Mark* at 4 and *Camouflage* at 7;
  Artificer gets the turret at 1, the mine at 4 and the trench at 8 (matching its 1/2/3 charges); Intercessor gets
  *Guardian Angel* at level 5. Face Changer is unchanged (Disguise depends on Spyglass).

### Fixed
- **Viscous Slime and quick casts (07-12-2026).** Casting with Iron's quick-cast keys while stuck to a wall now drains
  the grip bar too (only the main cast key and long casts did).
- **Riders and the crosshair (07-12-2026).** A Colossus Carrier (or a Centaur) no longer aims at the ally it carries:
  the rider's box contains the camera, so every click hit the rider and the Carrier could not mine or attack ahead.
- **Mitotic Slime did not split on death.** The split logic is shared by the damage hook and a new death hook (safety
  net for damage applied outside `LivingDamageEvent`). Lethal damage without an attacker (fire, poison, a fall after a
  hit) now counts the last enemy that hit you in the previous 5 s. The debug log says why a split did not happen.
- **School name (01-12-2026).** The Iron's *evocation* school is called **Evocación** in Spanish (it was "Invocación"),
  to avoid mixing it up with the Convocación branch and summoning spells. Affects the Elementalist and Battle Mage texts,
  the element name and the "fangs" parameter. The effect always depends only on the school of the cast spell.
- **Chronomancer (01-12-2026).** The passive cast-time reduction doubles (−2% per level, −20% at level 10; it was −1% per
  level). *Time Rewind* stays at subclass level 1 and *Time Stop* now unlocks at **subclass level 5**; its values scale
  over levels 5 to 10 (duration 1 s to 2 s, cooldown 45 s to 30 s). Texts updated; the changed translations fall back to
  English until translated (`tools/i18n/en_22.json`).
- **Viscous Slime grip (01-12-2026).** Sticking to a wall no longer drains the grip bar while you only move (climb, slide or
  stay still). Attacking, using something in your hand or casting a spell (Iron's included) while stuck to a wall drains
  the bar, from the action until 1 s after the last one; when it runs out you let go and fall. Stuck to an entity the bar
  still drains all the time. You need 25% of the bar to stick again, and it only recharges on the ground. The HUD bar
  shows only while it is draining or recharging.
- **Viscous rites:** *Sticky* is now "climb 200 blocks stuck to walls and stick to 10 different entities" (two counters,
  `sticky_climb` and `sticky_entities`), and *Tick* only asks for 10 s stuck to the rite boss (the 20 slowing hits are
  gone). Translations of the changed texts fall back to English until translated (`tools/i18n/en_21.json`).
- **Subclass rework after the playtest (29-11-2026).** Boring stat-stick subclasses get real mechanics:
  - **Paladin — Consecrated Ground** (replaces Unyielding Bastion; same id): standing still grows a circle (up to 6
    blocks in 6 s) where allies take −20% damage and heal, enemies are slowed and the undead burn; you are immune to
    knockback inside. −15% speed. *Bulwark of Light* (level 5): the edge becomes a wall that stops enemy projectiles and
    pushes enemies out. Tenacity and Incorruptible Bulwark are gone.
  - **Paladin — Projected Aegis** (replaces Blessed Guardian; same id): a raised shield projects a 4×3 wall of light
    that stops enemy projectiles and enemies, also for allies behind; health = armor × 3, recharges with the shield
    lowered. 5 stopped projectiles make your next hit stun. *Dome Bulwark* (level 5) closes it into a dome. The healing
    bonus and Healing Bulwark are gone.
  - **Paladin — Charging Juggernaut:** keeps +60% health and gains *Momentum* (walking straight fills it in 2 s; at 50%
    it shoves mobs aside, and the next hit deals up to +40%). *Charging Bulwark* now drags enemies in front of the shield
    and slams them into walls (stun 1.5 s, 10% of your max health as damage). −20% jump height, −50% swim speed.
  - **Rogue — Shadow Illusionist:** the decoy becomes a *Shadow Double* that keeps running where you were heading,
    swings at the air and draws the mobs that chased you. It lasts 8 s (even after you leave Stealth) or until it takes
    1 player hit or 2 mob hits; then it bursts into blinding smoke and you lose 40% of the Stealth bar. Crouch and attack
    the air to swap places with it once. Your hits on whoever chases it are guaranteed backstab crits.
  - **Rogue — Arcane Blade:** *Spell in the Blade* replaces Arcane Ambush: with a light weapon in hand, casting a spell
    stores it in the blade (paying mana and cooldown; 2 spells from level 5) and your next melee hit unleashes it on the
    target with +25% power (+50% from invisibility). A stored spell drains 2% max mana per second and blows up on you
    (half its power) if you get hit.
  - **Monk — Aerial Dance** (replaces Breeze Master; same id): in Water stance unarmed hits launch the enemy; in the
    air every hit keeps you floating 0.5 s and adds +8% damage (up to +40%); crouch-hitting in the air slams the enemy
    into the ground (1 damage per block, up to 8). Keeps Wind Dash; −15% unarmed damage on the ground. The flat speed
    and jump bonuses are gone.
  - **Monk — Elemental Fusion** (replaces Triworld Guardian; same id): switching stance keeps the previous one as
    secondary with half its charges (it discharges when replaced). While both have charges: Steam (Fire + Water) blinds
    and burns, Magma (Fire + Stone) leaves a burning trail and strips 10% armor, Mud (Water + Stone) roots 1 s and slows
    nearby enemies. 8 max charges and they decay twice as fast. The stance damage reductions are gone.
  - **Ranger — Grapple Arrow** (replaces Agile Scout; same id): new *Rope Arrow* (4 arrows + string → 4). Stuck in a
    block it pulls you to it (up to 24 blocks, no fall damage for 3 s); in a small mob it drags the mob to you, in a big
    one or a boss it pulls you. Drawing a bow in the air keeps you suspended up to 1.5 s once per jump and that shot
    deals +25%. −15% draw speed on the ground. Keeps +5% speed and triple jump; wall climbing is gone.
  - **Barbarian — Plague Host** (replaces Plague Corruptor; same id): a parasite with a Satiety bar (HUD): +20% per
    kill, −1%/s. Sated (>60%): +2 reach, 10% lifesteal and the Plague spreads only then; starving (<20%): it bites you
    (0.5/s) but you deal +15%. *Release the Parasite* (new key, 30 s): onto an ally (symbiosis: their hits steal 10%,
    Hunger I, 20 s), an enemy (gnaws 1/s, Hunger II on players, glows for you; milk or your hit removes it, 15 s) or an
    animal (nest: if it dies within 30 s, 3 larvae fight for you for 20 s). It comes back with what it ate.
  - **Spin Master — Horse Energy** (replaces Rider; same id): mounted (or as a Centaur), galloping at ≥70% of top
    speed fills Horse Energy in 4 s (3 s at subclass level 10); stopping or dismounting empties it. Full, the next ball
    is a *Ball Breaker*: it goes through every enemy in a line (no bounces, doesn't stick) for +50% damage in one hit
    and double Spin per hit. Your mount gets +15% speed and full knockback resistance. On foot, balls deal −15%. The
    full-speed stun is gone.
  - **Spin Master — Scan Vision** (replaces Scanner; same id): while charging a throw you see enemies within 24
    blocks through walls with three weak points. Leg hit: Slowness III 2 s; arm: Weakness II 3 s and players can't use
    their held item for 0.5 s; head: guaranteed critical and Blindness 1 s. Keeps +20% crit damage. Level 5 (*Shared
    Scan*): allies within 32 blocks see the scanned enemies. Scanning drains 5% Spin per second. Weak Point marks are
    gone.
  - **Spin Master — Spin Trapper** (deepened): *Spin Threads* join mines within 8 blocks; crossing one deals 40% of
    an impact and Slowness II 1 s (once per second). Each armed mine gives +1% Spin every 2 s (up to +20% per mine).
    Reverse Spin detonates them in a chain, +25% damage per mine already detonated. Max mines 1/2/3 (were 2/3/4).
- **Balance pass (29-11-2026)** after the subclass rework: everything the balance audit put at ±5% or more is brought
  within ±4% (Spin Master stays experimental at −7 to −9% until it is measured in game).
  - **Mage:** Power +50 → +40% spell power, Cadence −25 → −20% cooldowns, Reserve +250 → +200 mana (its regen bonus
    now assumes 20 mana per point).
  - **Shadow Illusionist:** −10% mob detection (was −25%); the double breaks after 1 mob hit (was 2); breaking it costs
    60% of the Stealth bar (was 40%); only your first hit on each pursuer is a guaranteed backstab crit.
  - **Arcane Blade:** a stored spell gets +20% power (+35% from invisibility), was +25% (+50%).
  - **Grapple Arrow:** 3 s between pulls; players are pulled with half the strength and not at all while blocking.
  - **Plague Host:** sated lifesteal 10 → 6%; *Release the Parasite* cooldown 30 → 45 s.
  - **Artificer:** turrets use 60% of your stats (was 70%).
  - **Scan Vision:** arm hits give Weakness I for 2 s, once every 6 s per target (was Weakness II for 3 s).
  - **Centaur:** max speed +40/45/50/55% by rank (was +40/45/55/65%). **Unicorn:** mana aura +35% regen (was +50%),
    +30% healing received (was +50%).
  - **Engineer:** a perfect reload gives +20% damage for 6 s (was +15% for 4 s).
  - **Heavy Palm:** Charged Palm +30-70% (was +20-50%), Impact 30-50% (was 20-40%), Disabling Fist every 4 s (was 6 s).
  - **Elemental Fusion:** 9 max charges (was 8); charges decay ×1.33 faster (was ×2).
  - **Consecrated Ground:** −10% speed (was −15%); allies heal 1 HP/s (was 0.5).
  - **Enchanter:** control effects last up to +65% (was +50%); the dance spreads with a 65% chance (was 50%).
  - **Artillerist:** Hot Barrel up to +30% fire rate (was +20%); Iron Arm +15% speed and 75% knockback resistance
    (were +10% and 50%).
  - **Horse Energy:** −10% damage on foot (was −15%); Ball Breaker +60% (was +50%).
  - **Spin Master:** an iron ball impact deals 80% of an iron sword (was 65%).
- **Rogue:** *Stealth* is available from level 0 (was Total Level 5), as asked in the playtest.
- **Spin Master damage ×2** (playtest): an iron ball impact deals 65% of an iron sword (was 32%); mines, Bounce
  Route, copper and amethyst scale with it. *Golden Rectangle*: pulses 24%, final blow 180%, spread 90% (were 12/90/45%).
- **Epic Fight compatibility:** the mod is now compiled against Epic Fight 20.14.17, the latest stable release (was
  the 20.15.2 beta), and requires 20.14.17 or newer when Epic Fight is installed (was any 20.x). This keeps the
  integration from calling methods that only exist in beta builds.
- **Balance review for Improved Armor's flat curve:** with it a Paladin takes about twice the hits of a Mage (was
  ~4× under vanilla), so the Paladin is compensated with offence and utility instead of defence. **Paladin** class
  trait no longer slows you (was −5% speed). *Divine Smite* triggers every 3rd melee hit and deals +50% holy damage
  (was every 4th, +40%). *Taunt* reduces damage taken by 30% for 6 s (was 20% for 4 s). `tools/balance_audit.py` now
  uses Improved Armor's curve and Protection IV by default (`--vanilla`, `--epf N`), with Barbarian and Monk wearing
  their enchanted class gear.
- **Face Changer:** learning a mob face takes 45 s of study (players still 90 s; `mob_study_seconds`). Mob disguises
  are now animated every tick like Druid forms (walking, idle, swimming, crouching and the mob's own attack: native,
  arm swing or head-butt; zombies raise their arms for a moment when you hit) and no longer show the items you hold.
  Disguise and Druid bodies skip Epic Fight's animator, which left them frozen because they are not world entities.
- **HUD layout:** the centre bars (Stealth, Spin, Slime merge) now stack above whatever already sits on both sides of
  the hotbar (health, armor including Improved Armor's extra rows, Monk charges, food, air, mount health) instead of
  fixed heights. New **HUD editor** (F7, rebindable): drag each element, right click to hide it, arrows to nudge (Shift
  ×10), R to reset; saved in the `[hud]` section of `rites_and_paths-client.toml` (x/y offset and hidden per element:
  abilities, stealth, monk_charges, spin_bar, mitosis_merge, wolf_jump, centaur_jump, druid_cast, druid_form,
  bard_rhythm). A moved element no longer reserves space in the side stacks.
- **Balance rev. 2.23 (top tiers):** **Druid** max health −35% (was −10%) and beast forms gain +1% health per Total
  Level (was +2%; damage still +2%): ×1.4 at level 40. **Moon Circle:** switching from one form to another keeps your
  health percentage. **Mage:** *Reserve* branch gives up to +250 mana (was +300). **Elementalist:** cooldown reduction
  6% (was 10%). **Chronomancer:** cast time reduction 10% (was 15%) and *Time Stop* lasts 1–2 s (was 0.5–1 s).
  **Suicidal Berserker:** +15% damage (was +25%) and *Last Immortal Fury* lasts a fixed 5 s (was 7–17 s).
  **Breeze Master:** +30% speed without armor (was +40%). **Centaur** max speed 0.40/0.45/0.55/0.65 by rank (was
  0.40/0.50/0.60/0.75). **Colossus Titan:** *Grow* absorption 0.40/0.55/0.70/0.80 (was 0.50/0.70/0.85/1.00).

### Fixed
- **NTGL 3.1.2 compatibility:** the Engineer's gun mechanics (ballistics for turrets) were switched off because NTGL moved
  projectile speed, life and damage falloff from `AmmoConfig` to `ProjectileConfig`; the bridge now reads them there.
- **Music school models:** added the `scroll_music` and `affinity_ring_music` item models and textures that Iron's
  Spellbooks looks up for every school, which removes two missing-model warnings at startup.
- **Centaur passengers:** the ridden Centaur now sees its riders (the game only told other players, so riders stayed
  where they mounted until a teleport), and riders sit on the horse back instead of floating half a block above it.

### Added
- **Balance rev. 2.22:** **Paladin** gains *Divine Smite* (every 4th melee hit deals +40% holy damage, ×2 against
  undead and Nether mobs). **Barbarian:** *Bloodthirst* heals 15% (was 10%), *Berserker Rage* cooldown 45 s (was 60 s)
  and its roar makes regular mobs flee for 2 s. **Unyielding Bastion:** hits reduced by *Tenacity* return 20% to the
  attacker. **Sniper:** *Camouflage* (crouch still 2 s: invisible to mobs and players until you move or shoot) and
  *Aimed Mark* (watch an enemy through a spyglass for 5 s: your next shot that hits it within 30 s deals +50%).
  **Paladin** speed penalty −5% (was −10%). **Rogue** stealth drains 8%/s (was 10%/s). **War Chanter:** *Resonant
  Strike* up to 100% (was 75%). **Enchanter:** *Contagion* up to 5 dancers (was 3) and *Bewitch* 6 s (was 4 s).
  **Minstrel:** *Recital* internal cooldown 12 s (was 20 s). **Martyr**, new active *Blood Bond* (look at a target
  within 10 blocks and press): bind one ally (breaks beyond 15 blocks) and one enemy (beyond 10) with a dripping blood
  tether. Half the final damage the ally takes goes to the Martyr as true damage; the bound enemy also takes 25% of
  all damage the Martyr takes, Sacrifice included. Press on a bound target (or at nothing) to break it; 15 s cooldown
  starts when a bond breaks. **Intercessor**, new passive *Guardian Angel*: the first lethal hit on the ally you are
  praying for is negated (60 s cooldown per ally).
- **Rogue, new subclass Face Changer** (replaces Shadow Walker; existing Shadow Walkers become Face Changers with
  the same level). *Spy's Spyglass* (passive): looking through a spyglass shows the target's health (armor from
  subclass level 4, effects from level 7) and makes it glow only for you (3 to 10 s). Watching a player or a
  villager, illager, witch, piglin or humanoid undead for 90 s in total (progress is kept) teaches you its face; mobs
  are learned by type, players one by one (`rites_and_paths:disguise/*` entity type tags). *Disguise* (active): pick
  a learned face. A mob face makes its whole faction ignore you; a player face shows their skin, model, racial size
  (visual only) and name, hides you from the Tab list and puts their name in death and kill messages. Allies see the
  disguise with your real name. Attacking reveals you to the target and its faction within 16 blocks; mobs already
  chasing you when you disguise know you are an impostor (and warn their faction) until they lose aggro. Water, rain,
  fire or stealth break it: Speed II 4 s + 1 s invisibility, then a 30 s cooldown. Bosses are never fooled.
- **Class points:** levelling no longer charges XP when you spend in the tree. You hold a balance of class points
  (shown in the tree) and every branch or subclass level costs 1 point. Points are bought with XP (`+1` / `all`
  buttons, same price curve: point n costs (80 + 6n) XP, where n counts every point you own) or come from items and
  bosses; 40 at most. Respecs give points back with the usual loss (rounded to the nearest). `buyPointsWithXp`
  turns XP purchases off. Existing players keep everything they spent and start with a balance of 0.
- **Book of Knowledge** (+1 point) and **Book of Oblivion** (full class + subclass respec with no loss, with
  confirmation): no recipe, creative only; optional rare loot in the chests where the enchanted golden apple appears
  (same weight by default for the Book of Knowledge, half for the Book of Oblivion; `classBooks` config).
- **Boss points:** the first kill of each boss species (`rites_and_paths:class_point_bosses`: Wither, Ender Dragon,
  Warden, Elder Guardian and `forge:bosses`) gives 1 class point to every player who damaged it (`bossPoints`).
- **Point balance:** the XP price of class points follows how you compare with the average of the *other* active
  players (active = played at least 1 hour in the last 48 real hours; tracked per hour in the world save). Within ±3
  points of that average nothing changes; beyond it, each point below makes the next point 3% cheaper (up to −50%)
  and each point above 3% dearer (up to +50%). Needs at least 2 other active players. The buy button tooltip shows
  the discount or surcharge and `/clase info` shows the active players, their average and the price change. All of
  it is configurable in `catchUp` (`margin`, `discountPerLevel`, `maxDiscount`, `penaltyPerLevel`, `maxPenalty`,
  `minActivePlayers`, `activeHours`, `minPlayMinutes`). Books and bosses are not affected.
- **Saved builds:** 3 slots; loading one resets the class with the usual loss and spends your points following it.
- `/clase comprar [todos]`, `/clases puntos <player> <amount>`; `/clase info` shows the balance.

### Changed
- **Druid:** Wild Shape and Beast Lore are granted at level 0 (when choosing the class). Class milestones may now be
  level 0.
- **Druid, beasts from other mods:** about 145 creatures from Alex's Mobs, Alex's Caves, Mowzie's Mobs, L_Ender's
  Cataclysm, Skarrier Mobs, Iron's Spellbooks and Travel Optics are valid Wild Shape forms (optional entries: missing
  mods are ignored), with abilities and traits. Bosses, humanoids, constructs, summons and segmented creatures are
  excluded. Mini-boss beasts (over 100 health) need total level 30.
- **Druid, new beast ability types** (each creature uses a variant with its own name and numbers in
  `druid_beasts.json`, `"abilities": {"id": {"type": ...}}`): breath, slam, strike, grapple, camouflage, blink,
  tunnel, rally, drain, throw and sonic. Roar and sting accept another effect (`"effect"`); ram can follow the look
  (`"follow_look"`) for swimmers.
- **Druid, new form traits:** glide, dodge, lava swim, thorns, snow walk and rooted (forms that cannot move).
- **Druid, Wild Shape:** your inventory (including armor and off-hand) is stored away while you are transformed and
  given back exactly as it was when you return (also after a crash or on death, before loot drops). In beast form you
  cannot pick up items or open containers, and anything that enters the beast's inventory (`/give`, other mods) goes
  straight to the stored inventory. Right-click now triggers the beast's special ability (the ability key still works).
- **Druid, Wild Shape:** first-person hands and items are hidden in beast form (also Epic Fight's arms); the beast's
  attack plays its own animation (iron golem, ravager, hoglin, zoglin, warden), swings its arm if its model has arms,
  or head-butts otherwise; attack reach scales with the creature's size (wolf 3 blocks, chicken ~2.4, spider ~4.6,
  1.5-6). Both can be overridden per species in `druid_beasts.json` (`"reach"`, `"attack_anim"`).
- **Druid, Wild Shape:** forms apply the status effects their creature applies, on hit (cave spider and bee poison)
  or to whoever is near. Vanilla creatures come in `druid_beasts.json` (`"hit_effects"`, `"aura_effects"`); for
  creatures from other mods the server learns them by watching what those mobs apply (saved in the world; the table
  always wins). Same effect and level as the mob, duration +2% per Druid level. Chimeras: hit effects from the head,
  nearby ones from the instinct.
- **`/clases bestiario <player> ver | dar <species> [points] | quitar <species>`** (permission 2): view, grant or
  remove a Druid's known species.
- **Improved Armor compatibility** (optional, no hard dependency): when the mod `improvedarmor` is loaded, the
  effects that ignore part of the target's armor (Rogue's Lunge, Monk's Fiery Strike, Spin Master's diamond and
  critical-pierce spheres) evaluate its flat armor curve instead of vanilla's, so they still remove the intended
  share of the armor. Class gear and class defenses are balanced in armor points (a class set plus the class's own
  defense equals the normal set of its tier), so they work unchanged under either curve. `/clases debug volcar` shows
  the effective armor when Improved Armor is active.

## 1.0.0-beta

First public beta of Rolflin's Rites & Paths (Minecraft Forge 1.20.1).

### Added
- **9 classes** (Barbarian, Bard, Cleric, Druid, Mage, Monk, Paladin, Ranger, Rogue) with branches, perks and
  **27 subclasses**, plus discipline walls, custom critical hits and caps.
- **Cleric:** holy healer that shares the holy school with the Paladin. Healing, Blessing, Divine Reserve, Purification
  and Aegis branches; Healer's Eye, Laying on Hands, a channeled Sanctuary and Miracle (allies who would die are
  downed and can be lifted up with a heal). Subclasses: Angel (Angelic Form flight, Winged Grace, Halo), Martyr
  (Sacrifice and Final Sacrifice) and Intercessor (Prayer: a crouching copy of your body stays behind and you
  fly beside the ally as a translucent floating head, up to 15 blocks from them, casting your spells from there; hits
  on the body hurt you, the head cannot be hurt).
- **Spin Master** (experimental, hidden): a hidden "Experimental" section in the class selection screen (type 1618 or
  click the faint φ in the top-left corner) holds classes whose balance is not guaranteed; choosing one shows a
  warning. The Spin Master throws balls of three tiers (iron, diamond and netherite, crafted in a cross with 5 of the material)
  that can carry one of nine upgrades applied at a crafting table (slime, copper, amethyst, ender pearl, gold,
  redstone, dripstone, flint "Drill" that stays stuck longer for more total damage, and obsidian "Crusher" that deals
  everything in one hit), from a **Sphere Bandolier** (bundle-like: right click to store or take out; key G to switch
  ball): left click throws a ball guided toward your crosshair, right click throws a curved ball that can be charged
  by holding it (up to twice the range, twice the time stuck and ×1.5 damage). The ball drills into the target and
  spins on it for 1 second (2 when charged), damaging it in ticks that skip invulnerability and lose to armor only as
  much as the whole impact would in one hit. Every bounce, off a block or after spinning in an enemy, sends it toward
  where your camera looks, so you aim at the next enemy yourself; with no bounces left it returns to the hand, and a
  click right as it arrives is a Perfect Catch. Every hit raises the **Spin** bar (33%: extra bounce; 66%: stronger material effect;
  100%: Golden Rectangle, announced on the HUD only once it is unlocked). Branches Rotation (more damage ticks instead of
  flat damage), Rebound, Return, Scan and Curve; **Bounce Route** (a billiard shot that ricochets from enemy to enemy, hitting harder each time, and drills
  into the last one), Reverse Spin, Spin Step and the **Golden Rectangle** ultimate: an automatic cinematic sequence
  (time stops around you, a golden ball holds the target in an infinite rotation, drags it back when it tries to
  escape and slams it into the ground, then the spin spreads to nearby enemies), with its own camera shots, floating
  onomatopoeias and hit-stop shake, all shader-friendly. Subclasses Rider,
  Scanner and Spin Trapper (planted mines). Six ball enchantments (Friction, Density, Lightness, Magnet, Claw,
  Elasticity). New **Spheres** discipline: every other class has a fixed −100% wall on it. A fourth ability key (H).
  Server options `sphere.redstone.enabled`, `sphere.stalactite.breakBlocks` and `sphere.friction.igniteBlocks`;
  client options `spinShake` and `spinCinematic`.
- **Druid:** nature mage who turns into the beasts they know. The nature school is now the Druid's (every other class
  has a fixed −100% wall on it; the Ranger keeps Poison Arrow), −35% to the other schools, clumsy with weapons, armor
  and shields, −10% max health. **Beast Lore** (level 1): study a living animal or beast by holding right click with a
  **Study Book** (taking damage resets the bar) or cast the class-only **Druid's Ritual** spell on fresh remains;
  each gives a knowledge point for the species (once per individual creature), and stronger species need more points.
  Knowledge survives a class reset. **Wild Shape** (key → **Bestiary**): a 6 s cast (damage interrupts) turns you into
  a known species with its size, health pool (falling returns you to your previous health), speed, attacks and a
  special ability on key G, scaled +2% per Total Level; the mana cost (by beast power, more for flying and aquatic
  forms) stays reserved from max mana while transformed. Equipment is hidden, items and spells are blocked, race traits
  are suspended; flying forms have stamina and a ceiling. Also Track Prey, Dominate Animal and Entangling Vines.
  Branches Sap, Ferocity, Wild Reserve, Lore and Roots. Subclasses **Circle of the Moon** (1 s cast, 5 s cooldown, no
  mana reserve), **Supernatural Form** (nature spells while transformed) and **Sculptor** (rituals give a knowledge
  point or a beast part; put head, torso, legs and instinct in a **Flesh Vessel**, throw it on a **Flesh Altar** and
  right click it to create a chimera you can turn into, at the cost of mana and 30% max health for 10 minutes).
  ~40 vanilla beasts with abilities; allowed and forbidden species are entity tags in the datapack.
- **JEI support** (optional): special recipes (ball upgrades, leveling sheet music) are shown as crafting recipes, and
  items that are not crafted (balls, Sphere Bandolier, sheet music, boss-dropped Bard materials, Creative Amulet) have
  information pages. Every status effect has a description for Just Enough Effect Descriptions, and every enchantment
  one for Enchantment Descriptions.
- **12 races** with **39 subraces** and **117 rites**, with a Race Altar and rite bosses.
- **Bard** rhythm minigame, with its own music school for Iron's Spells 'n Spellbooks, instruments, sheet music and a
  music stand.
- **Chronomancer** subclass (Time Rewind and Time Stop).
- **Allies** system (key J), the Bond Book for the Beast Master, and a custom class and race interface.
- **Skill tree** tab in the class book: a draggable, zoomable star map with one arm per branch, its perks at the tip,
  abilities set in the core ring and the subclass island across a bridge. The tree itself enforces the 3-branch limit
  (locked arms turn dark, and hovering a third branch previews which ones will lock). Clicks build a **plan** that is
  applied in one go (with a summary when it locks branches or picks a perk or subclass); other classes can be
  previewed. Branches can define their icon in the datapack (`display.icon`).
- **Race tab** in the class book: your race as a star map in the same style as the skill tree. The race core, the
  subrace and the three rites that raise your Rank, with the rite in progress and the progress of each objective
  (it updates live), and, at each Rank, the new abilities and the values that improve. The old "Branches and
  abilities" and "Subclasses" tabs are gone: the skill tree tooltips already show all of that information.
- Class and racial ability HUD.
- Magic walls are multiplicative for every class (final spell power = total power × (1 − wall)); the Barbarian has an
  Armor wall of −25% (his class harnesses are exempt). Bard songs show colored aura rings.
- Server and client configuration files; balance lives in datapacks.
- Optional integration with Iron's Spells 'n Spellbooks, Epic Fight and Curios.
- Translations: English, Spanish (all regional variants), Simplified and Traditional Chinese, Russian, Brazilian
  Portuguese, European Portuguese, German, French, Japanese and Italian.
- Debug tools: `/clases debug` and `logs/rites_and_paths-debug.log`.
- **Zone difficulty** (optional, `difficulty.enabled` in the server config): hostile mobs get varied armor and weapons,
  more health and damage, and larger groups depending on the average class level of the players nearby (threat T,
  0-40). Netherite only appears at T = 40 and rarely. No effect within 96 blocks of any player's respawn point, on
  mobs with more than 80 base health or on bosses (`rites_and_paths:difficulty_exempt` tag). Kills give extra
  Looting; XP does not change. Each lever can be switched off on its own, and `/clases dificultad` shows the
  current T and effects where you stand. **Potions of Tranquility** (-20% per level of your class level when T is
  calculated) and **Challenge** (+25% per level), levels I-IV, brewed from an awkward potion with a cornflower or
  rotten flesh and raised with glowstone dust. T is no longer capped at 40: with Challenge it can reach 80 (the cap is
  configurable). From T = 40 mobs can wear a full set of enchanted netherite (30% at T = 80). From T = 10 (0% below)
  mobs can become **elites** with 1 to 3 traits, each with its own unlock T, particles and config section
  (`difficulty.traits.<id>`): swift, poisonous, igneous, regenerating, crippling, volatile, vampiric, teleporting,
  deflecting (projectiles bounce) and colossus (bigger, +50% health, -25% speed; dies in a visual explosion and drops
  3 equal mobs without traits).
- **Ranger:** the arrow spells of Iron's (**Magic Arrow**, **Arrow Volley**, **Fire Arrow** and **Poison Arrow**) are cast without the Ranger's Magic wall
  (full spell power). Data-driven: `magic_wall_exempt_spells` in a class JSON (per spell, unlike the per-school
  `magic_wall_exempt_schools`).
- **Welcome message** the first time each player joins a world, with a short explanation and (for operators and the
  owner of a single-player world) a clickable link to the difficulty settings. **Difficulty settings menu**
  (`/clases dificultad ajustes`, clickable): mode **Players** (class level), **Distance** (only grows away from the world
  spawn) or **Mixed** (weighted average), and intensity **Off** (no increases), **Easy** (half), **Normal** or **Hard**
  (double).

### Fixed (general review)
- **Performance:** the debug log is now **off by default** (`debugLog = false`). When on, it groups its disk writes
  (once per second; warnings and errors still at once). With it off, hits and passive checks no longer build any
  debug text.
- **Porter's belt:** if the Porter removes or swaps a block, or dies, while an ally has it open, the ally's menu now
  closes (items put there were lost). The belt's items now go into the player's death drops, so grave mods (Corpse,
  Gravestone...) pick them up, and item changes are saved in the same tick.
- **Singleplayer:** zones, traps, marks and other in-memory state are cleared when the world closes, so they no
  longer carry over into the next world opened in the same session.
- **Elite Colossus trait** now also looks bigger on mobs drawn by Epic Fight.
- **Spring Slime:** the server checks the launch charge against how long it saw you crouching.
- **Choosing race/class:** while protected (`protectUnclassed`), you can no longer attack, break, place or use
  things either; with no classes or races defined, nothing has to be chosen.
- Extra mobs from zone difficulty fire Forge's spawn event, so other spawn-control mods see them.

### Known issues and notes
- Beta: balance values are still being calibrated.
- Class gear curios are disabled in this version, and some textures are provisional.
- Non-Spanish and non-English translations have not been reviewed by native speakers.
- Worlds created with pre-release versions (mod id `rpgclasses`) are not compatible.
