package io.github.rpgclasses.api;

import io.github.rpgclasses.core.progression.ProgressState;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ClassLevelsTest {
    private static final String MAGE = "rites_and_paths:mage";
    private static final String BARB = "rites_and_paths:barbarian";

    @Test
    public void noDataOrClassIsZero() {
        assertEquals(0, ClassLevels.levelOf(null, "mage"));
        assertEquals(0, ClassLevels.levelOf(new ProgressState(), "mage"));
        assertEquals(0, ClassLevels.levelOf(new ProgressState(), null));
    }

    @Test
    public void primaryUsesTotalLevelAndAcceptsBothIdForms() {
        ProgressState s = new ProgressState();
        s.classId = MAGE;
        s.branchPoints.put("a", 10);
        s.branchPoints.put("b", 5);
        s.subclassLevel = 3;
        assertEquals(18, ClassLevels.levelOf(s, "mage"));
        assertEquals(18, ClassLevels.levelOf(s, MAGE));
        assertEquals(0, ClassLevels.levelOf(s, "barbarian"));
    }

    @Test
    public void secondaryAndSameClassTakesHigher() {
        ProgressState s = new ProgressState();
        s.classId = MAGE;
        s.branchPoints.put("a", 4);
        s.secondaryClassId = BARB;
        s.secondaryLevel = 6;
        assertEquals(6, ClassLevels.levelOf(s, "barbarian"));
        s.secondaryClassId = MAGE;
        assertEquals(10, ClassLevels.levelOf(s, "mage")); // total 4+6 beats 6
    }
}
