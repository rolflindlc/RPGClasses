package io.github.rpgclasses.core;

import io.github.rpgclasses.core.ability.UnlockResolver;
import io.github.rpgclasses.core.definition.DefinitionStore;
import io.github.rpgclasses.core.definition.Definitions.AbilityDef;
import io.github.rpgclasses.core.definition.Definitions.BranchDef;
import io.github.rpgclasses.core.definition.Definitions.ClassDef;
import io.github.rpgclasses.core.progression.ProgressState;
import io.github.rpgclasses.core.progression.ProgressionRules;
import io.github.rpgclasses.core.stat.StatCalculator;
import io.github.rpgclasses.core.stat.StatCalculator.Context;
import io.github.rpgclasses.core.stat.StatCalculator.Key;
import io.github.rpgclasses.core.stat.StatMath;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** Segunda clase: atributos, mecánicas, muros y activas con los JSON reales y con la tabla de la propuesta. */
public class SecondaryStatsTest {
    private static final double EPS = 1e-9;
    private static final Path DATA = Path.of(System.getProperty("rites_and_paths.data", "src/main/resources/data"));
    private static final DefinitionStore STORE = new DefinitionStore();
    private static final Context NO_ARMOR = new Context(false);

    private static Map<String, String> read(String folder) throws IOException {
        Map<String, String> out = new HashMap<>();
        try (Stream<Path> files = Files.list(DATA.resolve("rites_and_paths/rites_and_paths").resolve(folder))) {
            for (Path f : (Iterable<Path>) files::iterator) {
                String name = f.getFileName().toString();
                out.put("rites_and_paths:" + name.substring(0, name.length() - 5), Files.readString(f, StandardCharsets.UTF_8));
            }
        }
        return out;
    }

    @BeforeClass
    public static void load() throws IOException {
        STORE.load(read("classes"), read("subclasses"), read("abilities"));
    }

    private static ClassDef cls(String id) {
        ClassDef c = STORE.classDef("rites_and_paths:" + id);
        assertNotNull(id, c);
        return c;
    }

    /** Principal a 30 puntos de base (3 primeras ramas llenas) y segunda clase en {@code branch} con {@code level} puntos. */
    private static ProgressState player(String primary, String secondary, String branch, int level) {
        ClassDef c = cls(primary);
        ProgressState s = new ProgressState();
        ProgressionRules.chooseClass(s, c);
        for (int i = 0; i < ProgressionRules.BRANCHES_USABLE; i++) s.branchPoints.put(c.branches().get(i).id(), 10);
        if (secondary != null) {
            ProgressionRules.chooseSecondary(s, cls(secondary), branch);
            s.secondaryLevel = level;
        }
        return s;
    }

    private static double wall(ProgressState s, String secondary, String discipline) {
        return StatCalculator.wall(s, cls(s.classId.substring(s.classId.indexOf(':') + 1)), null,
                secondary == null ? null : cls(secondary), null, "rites_and_paths:" + discipline);
    }

    // --- Fórmula de muros (tabla de la propuesta) ---

    @Test
    public void wallFormulaTable() {
        // Paladín 30 + Mago 10: Magia -75 % -> -37,5 % (el Mago es afín a Magia).
        assertEquals(0.375, StatMath.secondaryAdjustedWall(0.75, 0, 10), EPS);
        // Con 5 puntos la rebaja es la mitad de la máxima.
        assertEquals(0.5625, StatMath.secondaryAdjustedWall(0.75, 0, 5), EPS);
        // Sin puntos no cambia nada.
        assertEquals(0.75, StatMath.secondaryAdjustedWall(0.75, 0, 0), EPS);
        // Muro propio de la secundaria a puntos/30: Armadura del Mago 25 % con 10 puntos = 8,3 %.
        assertEquals(0.25 / 3, StatMath.secondaryAdjustedWall(0, 0.25, 10), EPS);
        // Si la secundaria también tiene muro, no rebaja el de la principal: gana el mayor.
        assertEquals(0.75, StatMath.secondaryAdjustedWall(0.75, 0.5, 10), EPS);
        assertEquals(0.5 * 10 / 30.0, StatMath.secondaryAdjustedWall(0.1, 0.5, 10), EPS);
        // Más de 10 puntos no rebajan más del 50 %.
        assertEquals(0.375, StatMath.secondaryAdjustedWall(0.75, 0, 40), EPS);
    }

    @Test
    public void paladinPlusMageWalls() {
        ProgressState s = player("paladin", "mage", "power", 10);
        assertEquals(0.375, wall(s, "mage", "magic"), EPS);   // rebajado: Mago afín a Magia
        assertEquals(0.75, wall(s, "mage", "bow"), EPS);      // el Mago no es afín al arco: no rebaja
        assertEquals(0.25 / 3, wall(s, "mage", "armor"), EPS); // el Paladín es afín a Armadura: solo el muro propio del Mago a 1/3
        assertEquals(0.0, wall(s, "mage", "heavy"), 0.5 / 3 + EPS); // armas pesadas: muro del Mago a 1/3 como mucho
    }

    @Test
    public void noSecondaryMeansNoChange() {
        ProgressState s = player("paladin", null, null, 0);
        assertEquals(0.75, wall(s, null, "magic"), EPS);
        ProgressState t = player("paladin", "mage", "power", 0);
        assertEquals(0.75, wall(t, "mage", "magic"), EPS); // 0 puntos de secundaria: nada cambia
    }

    @Test
    public void fixedWallsStayWithThePrimary() {
        ProgressState s = player("paladin", "mage", "power", 10);
        assertEquals(1.0, wall(s, "mage", "spheres"), EPS);
    }

    // --- Atributos y mecánicas ---

    @Test
    public void secondaryBranchEffectsAreAddedWithoutBaseTraits() {
        ProgressState alone = player("paladin", null, null, 0);
        ProgressState dual = player("paladin", "barbarian", "iron_skin", 10);
        ClassDef pal = cls("paladin"), bar = cls("barbarian");
        Map<Key, Double> a = StatCalculator.attributeTotals(alone, pal, null, null, null, NO_ARMOR);
        Map<Key, Double> d = StatCalculator.attributeTotals(dual, pal, null, bar, null, NO_ARMOR);
        // La rama de la secundaria aporta algo...
        assertFalse(a.equals(d));
        // ...y solo eso: es exactamente lo que da esa rama a 10 puntos sin rasgos base (los del Bárbaro no entran).
        Map<Key, Double> added = new HashMap<>(d);
        a.forEach((k, v) -> added.merge(k, -v, Double::sum));
        added.values().removeIf(v -> Math.abs(v) < EPS);
        Map<Key, Double> expected = new HashMap<>();
        for (var e : bar.branch("iron_skin").effects()) {
            if (!Ids.EFFECT_ATTRIBUTE.equals(e.type())) continue;
            io.github.rpgclasses.core.definition.AttributeEffect.parse(e.params(), 10).modifiers()
                    .forEach(m -> expected.merge(new Key(m.attribute(), m.operation()), m.value().at(10), Double::sum));
        }
        expected.values().removeIf(v -> Math.abs(v) < EPS);
        assertEquals(expected, added);
        // Con 0 puntos de secundaria no aporta nada.
        ProgressState zero = player("paladin", "barbarian", "iron_skin", 0);
        assertEquals(a, StatCalculator.attributeTotals(zero, pal, null, bar, null, NO_ARMOR));
    }

    @Test
    public void mechanicsComeFromTheChosenBranchOnly() {
        ClassDef pal = cls("paladin"), rog = cls("rogue");
        ProgressState s = player("paladin", "rogue", "toxins", 10);
        var withSec = StatCalculator.mechanics(s, pal, null, rog);
        var without = StatCalculator.mechanics(s, pal, null);
        assertTrue(withSec.size() > without.size());
        assertTrue(withSec.stream().anyMatch(m -> m.level() == 10));
        ProgressState other = player("paladin", "rogue", "shadow", 10);
        assertFalse(StatCalculator.mechanics(other, pal, null, rog).equals(withSec));
    }

    @Test
    public void secondaryWithMissingDefinitionIsIgnored() {
        ClassDef pal = cls("paladin");
        ProgressState s = player("paladin", "rogue", "toxins", 10);
        assertEquals(StatCalculator.mechanics(s, pal, null), StatCalculator.mechanics(s, pal, null, null));
        assertEquals(StatCalculator.attributeTotals(s, pal, null, null, null, NO_ARMOR),
                StatCalculator.attributeTotals(s, pal, null, cls("barbarian"), null, NO_ARMOR)); // otra clase: no cuenta
    }

    // --- Activas ---

    private static AbilityDef ability(String id) {
        return STORE.abilityDef(id);
    }

    @Test
    public void secondaryActivesComeAtFiveAndTenAndAfterThePrimaryOnes() {
        ClassDef bar = cls("barbarian"), pal = cls("paladin");
        // Paladín como secundaria: sus 2 primeras activas son taunt y bulwark (divine_smite y steady_guard son pasivas y no cuentan).
        ProgressState s = player("barbarian", "paladin", "smite", 4);
        Set<String> u = UnlockResolver.unlocked(s, bar, null, pal, id -> STORE.abilityDef(id));
        assertFalse(u.contains("rites_and_paths:taunt"));
        s.secondaryLevel = 5;
        u = UnlockResolver.unlocked(s, bar, null, pal, id -> STORE.abilityDef(id));
        assertTrue(u.contains("rites_and_paths:taunt"));
        assertFalse(u.contains("rites_and_paths:bulwark"));
        s.secondaryLevel = 10;
        u = UnlockResolver.unlocked(s, bar, null, pal, id -> STORE.abilityDef(id));
        assertTrue(u.contains("rites_and_paths:bulwark"));
        assertFalse(u.contains("rites_and_paths:divine_smite")); // pasiva de hito: no se concede
        assertFalse(u.contains("rites_and_paths:steady_guard"));
        // Las de la principal (Bárbaro a 30: charge) van antes que las de la secundaria.
        java.util.List<String> order = new java.util.ArrayList<>(u);
        assertTrue(order.indexOf("rites_and_paths:charge") >= 0);
        assertTrue(order.indexOf("rites_and_paths:charge") < order.indexOf("rites_and_paths:taunt"));
        // Sin segunda clase, igual que antes.
        assertEquals(UnlockResolver.unlocked(s, bar, null), UnlockResolver.unlocked(s, bar, null, null, id -> STORE.abilityDef(id)));
    }

    // --- Loadout (punto único de acceso) ---

    private static io.github.rpgclasses.core.progression.Loadout loadout(ProgressState s) {
        return io.github.rpgclasses.core.progression.Loadout.of(s, STORE::classDef, STORE::subclassDef);
    }

    @Test
    public void loadoutResolvesPrimaryAndSecondary() {
        ProgressState s = player("paladin", "mage", "power", 3);
        var l = loadout(s);
        assertTrue(l.hasPrimary());
        assertTrue(l.hasSecondary());
        assertTrue(l.hasClass("rites_and_paths:paladin"));
        assertTrue(l.hasClass("rites_and_paths:mage"));
        assertFalse(l.hasClass("rites_and_paths:rogue"));
        assertFalse(l.hasClass(null));
        // Elegida pero sin puntos: todavía no da nada.
        assertFalse(loadout(player("paladin", "mage", "power", 0)).hasClass("rites_and_paths:mage"));
        // Sin segunda clase.
        assertFalse(loadout(player("paladin", null, null, 0)).hasSecondary());
    }

    @Test
    public void loadoutWithoutPrimaryOrWithMissingDefinitionsGivesNothing() {
        ProgressState none = new ProgressState();
        var l = loadout(none);
        assertFalse(l.hasPrimary());
        assertEquals(0.0, l.wall(null, "rites_and_paths:magic"), EPS);
        assertTrue(l.mechanics().isEmpty());
        assertTrue(l.attributeTotals(null, NO_ARMOR).isEmpty());
        assertTrue(l.unlocked(STORE::abilityDef).isEmpty());
        // La clase principal ya no existe ("en suspenso"): la segunda tampoco aporta.
        ProgressState ghost = player("paladin", "mage", "power", 5);
        ghost.classId = "rites_and_paths:ghost";
        var g = loadout(ghost);
        assertFalse(g.hasPrimary());
        assertFalse(g.hasSecondary());
        assertTrue(g.mechanics().isEmpty());
    }

    @Test
    public void loadoutMatchesTheDirectCalculationsAndCanDropTheSecondary() {
        ProgressState s = player("paladin", "mage", "power", 10);
        var l = loadout(s);
        ClassDef pal = cls("paladin"), mage = cls("mage");
        assertEquals(StatCalculator.attributeTotals(s, pal, null, mage, null, NO_ARMOR), l.attributeTotals(null, NO_ARMOR));
        assertEquals(StatCalculator.wall(s, pal, null, mage, null, "rites_and_paths:magic"), l.wall(null, "rites_and_paths:magic"), EPS);
        var plain = l.withoutSecondary();
        assertFalse(plain.hasSecondary());
        assertEquals(0.75, plain.wall(null, "rites_and_paths:magic"), EPS);
        assertEquals(StatCalculator.mechanics(s, pal, null), plain.mechanics());
    }

    // --- Efectos de armadura equipada y furia de heridas ---

    @Test
    public void secondaryBranchGivesCuirassAndWoundFury() {
        ClassDef bar = cls("barbarian"), pal = cls("paladin");
        // Bárbaro con Coraza del Paladín (rama cuirass, 10 puntos): armadura +25 %, dureza +40 %.
        ProgressState s = player("barbarian", "paladin", "cuirass", 10);
        double[] cuirass = io.github.rpgclasses.core.progression.Loadout.of(s, STORE::classDef, STORE::subclassDef).equippedArmorBonus();
        assertEquals(0.25, cuirass[0], EPS);
        assertEquals(0.4, cuirass[1], EPS);
        assertEquals(0.0, StatCalculator.equippedArmorBonus(s, bar)[0], EPS); // sin la secundaria no hay
        // Paladín con la Furia del Bárbaro (rama fury): el daño sube con la vida perdida.
        ProgressState f = player("paladin", "barbarian", "fury", 10);
        var l = io.github.rpgclasses.core.progression.Loadout.of(f, STORE::classDef, STORE::subclassDef);
        assertTrue(l.woundFuryBonus(0.5) > 0);
        assertEquals(0.0, StatCalculator.woundFuryBonus(f, pal, 0.5), EPS);
        assertEquals(0.0, l.woundFuryBonus(1.0), EPS);
    }

    // --- Transformación de Druida: la otra clase se suspende ---

    private static final String DRUID = "rites_and_paths:druid";

    @Test
    public void druidPrimaryTransformedSuspendsTheSecondary() {
        ProgressState s = player("druid", "paladin", "cuirass", 10);
        var l = loadout(s);
        assertTrue(l.hasClass("rites_and_paths:paladin"));
        var t = l.whileTransformed(DRUID);
        assertTrue(t.hasPrimary());
        assertTrue(t.hasClass(DRUID));
        assertFalse(t.hasClass("rites_and_paths:paladin"));
        assertFalse(t.hasSecondary());
        assertEquals(0.0, t.equippedArmorBonus()[0], EPS);
        assertEquals(StatCalculator.wall(s, cls("druid"), null, null, null, "rites_and_paths:magic"), t.wall(null, "rites_and_paths:magic"), EPS);
    }

    @Test
    public void druidSecondaryTransformedSuspendsThePrimary() {
        ProgressState s = player("paladin", "druid", "sap", 10);
        var l = loadout(s);
        assertTrue(l.hasClass("rites_and_paths:paladin"));
        assertTrue(l.hasClass(DRUID));
        var t = l.whileTransformed(DRUID);
        assertFalse(t.hasPrimary());
        assertFalse(t.hasClass("rites_and_paths:paladin"));
        assertTrue(t.hasClass(DRUID));
        // Solo lo de la rama del Druida: nada de la principal ni de sus rasgos base.
        assertEquals(StatCalculator.secondaryMechanics(s, cls("druid")), t.mechanics());
        assertEquals(StatCalculator.secondaryAttributeTotals(s, cls("druid"), null, NO_ARMOR), t.attributeTotals(null, NO_ARMOR));
        assertEquals(0.0, t.equippedArmorBonus()[0], EPS);
        // Muro: solo el propio del Druida a puntos/30 (Magia 35 % x 10/30), sin los muros fijos ni los del Paladín.
        assertEquals(0.35 * 10 / 30.0, t.wall(null, "rites_and_paths:magic"), EPS);
        assertEquals(0.0, t.wall(null, "rites_and_paths:spheres"), EPS);
        // Activas: solo las de la segunda clase.
        Set<String> u = t.unlocked(STORE::abilityDef);
        assertFalse(u.contains("rites_and_paths:taunt"));
        assertTrue(u.stream().noneMatch(id -> cls("paladin").milestones().stream().anyMatch(m -> m.grants().equals(id))));
    }

    @Test
    public void transformationOfAnotherClassChangesNothing() {
        ProgressState s = player("paladin", "mage", "power", 10);
        var l = loadout(s);
        assertEquals(l, l.whileTransformed(DRUID));
        // Con la segunda clase elegida pero sin puntos, la transformación del Druida tampoco cambia nada.
        ProgressState z = player("paladin", "druid", "sap", 0);
        var lz = loadout(z);
        assertEquals(lz, lz.whileTransformed(DRUID));
    }

    @Test
    public void secondaryActivesListSkipsPassivesAndStopsAtTwo() {
        assertEquals(java.util.List.of("rites_and_paths:taunt", "rites_and_paths:bulwark"),
                UnlockResolver.secondaryActives(cls("paladin"), STORE::abilityDef));
        assertEquals(java.util.List.of("rites_and_paths:charge", "rites_and_paths:berserker_rage"),
                UnlockResolver.secondaryActives(cls("barbarian"), STORE::abilityDef));
        assertTrue(UnlockResolver.secondaryActives(null, STORE::abilityDef).isEmpty());
    }
}
