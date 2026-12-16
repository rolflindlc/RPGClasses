package io.github.rpgclasses.core;

import io.github.rpgclasses.core.definition.DefinitionParser;
import io.github.rpgclasses.core.definition.Definitions.ClassDef;
import io.github.rpgclasses.core.definition.Definitions.SubclassDef;
import io.github.rpgclasses.core.progression.BuildRules;
import io.github.rpgclasses.core.progression.ProgressState;
import io.github.rpgclasses.core.progression.ProgressionRules;
import io.github.rpgclasses.core.progression.ProgressionRules.Result;
import io.github.rpgclasses.core.progression.SavedBuild;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Segunda clase (multiclase, propuesta_multiclase.md): ocupa el hueco de la subclase. Lógica pura. */
public class SecondaryClassTest {
    private static final String CLASS_JSON = """
            {"branches":[
              {"id":"a","effects":[{"type":"rites_and_paths:mechanic","id":"t:x"}]},
              {"id":"b","effects":[{"type":"rites_and_paths:mechanic","id":"t:x"}]},
              {"id":"c","effects":[{"type":"rites_and_paths:mechanic","id":"t:x"}],
               "perks":[{"id":"p1","effects":[{"type":"rites_and_paths:mechanic","id":"t:p"}]},{"id":"p2","effects":[{"type":"rites_and_paths:mechanic","id":"t:q"}]}]},
              {"id":"d","allowed_as_secondary":false,"effects":[{"type":"rites_and_paths:mechanic","id":"t:x"}]},
              {"id":"e","effects":[{"type":"rites_and_paths:mechanic","id":"t:x"}]}],
             "subclasses":["t:s1","t:s2","t:s3"]}""";

    private static ClassDef primary() {
        return DefinitionParser.parseClass("t:primary", CLASS_JSON);
    }

    private static ClassDef other() {
        return DefinitionParser.parseClass("t:other", CLASS_JSON);
    }

    private static SubclassDef sub() {
        return DefinitionParser.parseSubclass("t:s1", "{\"class\":\"t:primary\",\"effects\":[{\"type\":\"rites_and_paths:mechanic\",\"id\":\"t:y\"}]}");
    }

    /** Un jugador con la clase principal y {@code base} puntos de base repartidos en a, b y c. */
    private static ProgressState player(ClassDef def, int base) {
        ProgressState s = new ProgressState();
        ProgressionRules.chooseClass(s, def);
        String[] branches = {"a", "b", "c"};
        for (int i = 0; i < base; i++) {
            s.pointBalance++;
            ProgressionRules.spendBranch(s, branches[i / 10]);
        }
        return s;
    }

    private static void spendSecondary(ProgressState s, ClassDef sec) {
        s.pointBalance++;
        assertEquals(Result.OK, ProgressionRules.checkSpendSecondary(s, sec));
        ProgressionRules.spendSecondary(s);
    }

    @Test
    public void branchTagDefaultsToAllowed() {
        assertTrue(primary().branch("a").allowedAsSecondary());
        assertFalse(primary().branch("d").allowedAsSecondary());
    }

    @Test
    public void chooseNeedsFifteenBasePointsAndAnotherClass() {
        ClassDef p = primary(), o = other();
        ProgressState s = player(p, 14);
        assertEquals(Result.SECONDARY_LOCKED, ProgressionRules.checkChooseSecondary(s, p, o, "a"));
        s = player(p, 15);
        assertEquals(Result.OK, ProgressionRules.checkChooseSecondary(s, p, o, "a"));
        assertEquals(Result.SECONDARY_SAME_CLASS, ProgressionRules.checkChooseSecondary(s, p, p, "a"));
        assertEquals(Result.UNKNOWN_BRANCH, ProgressionRules.checkChooseSecondary(s, p, o, "zz"));
        assertEquals(Result.SECONDARY_BRANCH_NOT_ALLOWED, ProgressionRules.checkChooseSecondary(s, p, o, "d"));
        assertEquals(Result.UNKNOWN_CLASS, ProgressionRules.checkChooseSecondary(s, p, null, "a"));
        assertEquals(Result.NO_CLASS, ProgressionRules.checkChooseSecondary(new ProgressState(), p, o, "a"));
    }

    @Test
    public void subclassAndSecondaryExcludeEachOther() {
        ClassDef p = primary(), o = other();
        ProgressState s = player(p, 15);
        ProgressionRules.chooseSecondary(s, o, "a");
        assertEquals(Result.SUBCLASS_BLOCKED_BY_SECONDARY, ProgressionRules.checkChooseSubclass(s, p, sub()));
        assertEquals(Result.ALREADY_HAS_SECONDARY, ProgressionRules.checkChooseSecondary(s, p, o, "b"));

        ProgressState t = player(p, 15);
        ProgressionRules.chooseSubclass(t, sub());
        assertEquals(Result.SECONDARY_BLOCKED_BY_SUBCLASS, ProgressionRules.checkChooseSecondary(t, p, o, "a"));
    }

    @Test
    public void levelsFollowTheSubclassCapAndCountInTotal() {
        ClassDef p = primary(), o = other();
        ProgressState s = player(p, 15);
        ProgressionRules.chooseSecondary(s, o, "a");
        spendSecondary(s, o);
        spendSecondary(s, o);
        s.pointBalance++;
        assertEquals(Result.SECONDARY_CAP, ProgressionRules.checkSpendSecondary(s, o)); // 15 base -> 2
        assertEquals(17, s.totalLevel());
        ProgressState t = player(p, 20);
        ProgressionRules.chooseSecondary(t, o, "a");
        assertEquals(Result.NO_POINTS, ProgressionRules.checkSpendSecondary(t, o));
        assertEquals(Result.NO_SECONDARY, ProgressionRules.checkSpendSecondary(player(p, 15), o));
    }

    @Test
    public void perkNeedsFullBranchAndIsChosenOnce() {
        ClassDef p = primary(), o = other();
        ProgressState s = player(p, 30);
        ProgressionRules.chooseSecondary(s, o, "c");
        for (int i = 0; i < 9; i++) spendSecondary(s, o);
        assertEquals(Result.PERK_UNAVAILABLE, ProgressionRules.checkChooseSecondaryPerk(s, o, "p1"));
        assertFalse(ProgressionRules.secondaryPerkPending(s, o));
        spendSecondary(s, o);
        assertEquals(10, s.secondaryLevel);
        s.pointBalance++;
        assertEquals(Result.BRANCH_FULL, ProgressionRules.checkSpendSecondary(s, o));
        assertTrue(ProgressionRules.secondaryPerkPending(s, o));
        assertEquals(Result.UNKNOWN_PERK, ProgressionRules.checkChooseSecondaryPerk(s, o, "zz"));
        assertEquals(Result.OK, ProgressionRules.checkChooseSecondaryPerk(s, o, "p2"));
        ProgressionRules.chooseSecondaryPerk(s, "p2");
        assertEquals(Result.PERK_ALREADY_CHOSEN, ProgressionRules.checkChooseSecondaryPerk(s, o, "p1"));
        assertFalse(ProgressionRules.secondaryPerkPending(s, o));
    }

    @Test
    public void respecSecondaryRefundsAndFreesTheSlot() {
        ClassDef p = primary(), o = other();
        ProgressState s = player(p, 20);
        ProgressionRules.chooseSecondary(s, o, "a");
        for (int i = 0; i < 5; i++) spendSecondary(s, o);
        assertEquals(Result.IN_COMBAT, ProgressionRules.checkRespecSecondary(s, true));
        assertEquals(Result.OK, ProgressionRules.checkRespecSecondary(s, false));
        int back = ProgressionRules.respecSecondary(s, 0.33);
        assertEquals(3, back); // 5 * 0,67 = 3,35 -> 3
        assertEquals(3, s.pointBalance);
        assertNull(s.secondaryClassId);
        assertEquals(0, s.secondaryLevel);
        assertEquals(Result.OK, ProgressionRules.checkChooseSubclass(s, p, sub()));
        assertEquals(Result.NO_SECONDARY, ProgressionRules.checkRespecSecondary(s, false));
    }

    @Test
    public void respecClassClearsSecondary() {
        ClassDef p = primary(), o = other();
        ProgressState s = player(p, 20);
        ProgressionRules.chooseSecondary(s, o, "a");
        for (int i = 0; i < 5; i++) spendSecondary(s, o);
        int back = ProgressionRules.respecClass(s, 0.0);
        assertEquals(25, back);
        assertNull(s.classId);
        assertNull(s.secondaryClassId);
        assertNull(s.secondaryBranch);
        assertEquals(0, s.secondaryLevel);
    }

    @Test
    public void savedBuildKeepsSecondaryAndCopyFromToo() {
        ClassDef p = primary(), o = other();
        ProgressState s = player(p, 30);
        ProgressionRules.chooseSecondary(s, o, "c");
        for (int i = 0; i < 10; i++) spendSecondary(s, o);
        ProgressionRules.chooseSecondaryPerk(s, "p1");
        SavedBuild b = SavedBuild.of(s);
        assertEquals("t:other", b.secondaryClassId());
        assertEquals("c", b.secondaryBranch());
        assertEquals("p1", b.secondaryPerk());
        assertEquals(10, b.secondaryLevel());
        assertEquals(40, b.totalPoints());

        ProgressState copy = new ProgressState();
        copy.copyFrom(s);
        assertEquals("t:other", copy.secondaryClassId);
        assertEquals(10, copy.secondaryLevel);
        assertEquals("p1", copy.secondaryPerk);
        assertEquals(40, copy.totalLevel());
    }

    @Test
    public void savedBuildWithoutSecondaryIsNormalized() {
        SavedBuild b = new SavedBuild("t:primary", java.util.Map.of(), java.util.Map.of(), null, 0, null, "a", "p1", 4);
        assertNull(b.secondaryClassId());
        assertNull(b.secondaryBranch());
        assertNull(b.secondaryPerk());
        assertEquals(0, b.secondaryLevel());
    }

    @Test
    public void loadingABuildRebuildsSecondaryWithinTheRules() {
        ClassDef p = primary(), o = other();
        ProgressState src = player(p, 30);
        ProgressionRules.chooseSecondary(src, o, "c");
        for (int i = 0; i < 10; i++) spendSecondary(src, o);
        ProgressionRules.chooseSecondaryPerk(src, "p2");
        SavedBuild build = SavedBuild.of(src);

        ProgressState s = new ProgressState();
        ProgressionRules.chooseClass(s, p);
        s.pointBalance = 40;
        int spent = BuildRules.apply(s, p, null, o, build, Integer.MAX_VALUE);
        assertEquals(40, spent);
        assertEquals("t:other", s.secondaryClassId);
        assertEquals(10, s.secondaryLevel);
        assertEquals("p2", s.secondaryPerk);
        assertEquals(0, s.pointBalance);
    }

    @Test
    public void buildApplyRespectsCapsAndStageLimit() {
        ClassDef p = primary(), o = other();
        ProgressState src = player(p, 30);
        ProgressionRules.chooseSecondary(src, o, "a");
        for (int i = 0; i < 10; i++) spendSecondary(src, o);
        SavedBuild build = SavedBuild.of(src);

        // Con tope de etapa 20, la secundaria ni siquiera se ha podido desbloquear (hacen falta 15 de base).
        ProgressState s = new ProgressState();
        ProgressionRules.chooseClass(s, p);
        s.pointBalance = 40;
        BuildRules.apply(s, p, null, o, build, 20);
        assertEquals(20, s.totalLevel());
        assertTrue(s.secondaryLevel <= ProgressionRules.secondaryCap(s.basePoints()));
        assertEquals(20, s.pointBalance);

        // Sin la definición de la segunda clase (ya no existe), la build carga solo la base.
        ProgressState t = new ProgressState();
        ProgressionRules.chooseClass(t, p);
        t.pointBalance = 40;
        BuildRules.apply(t, p, null, null, build, Integer.MAX_VALUE);
        assertEquals(30, t.totalLevel());
        assertNull(t.secondaryClassId);
    }

    @Test
    public void subclassOnlyBuildsStillWork() {
        ClassDef p = primary();
        ProgressState src = player(p, 30);
        ProgressionRules.chooseSubclass(src, sub());
        for (int i = 0; i < 10; i++) {
            src.pointBalance++;
            ProgressionRules.spendSubclass(src);
        }
        SavedBuild build = SavedBuild.of(src);
        assertNull(build.secondaryClassId());
        ProgressState s = new ProgressState();
        ProgressionRules.chooseClass(s, p);
        s.pointBalance = 40;
        BuildRules.apply(s, p, sub(), build, Integer.MAX_VALUE);
        assertEquals(40, s.totalLevel());
        assertNull(s.secondaryClassId);
    }
}
