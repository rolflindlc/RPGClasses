package io.github.rpgclasses.core;

import io.github.rpgclasses.core.progression.ProgressState;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ClassLevelTest {
    @Test
    public void primaryLevelIgnoresSecondaryPoints() {
        ProgressState s = new ProgressState();
        s.classId = "x:primary";
        s.branchPoints.put("a", 20);
        s.secondaryClassId = "x:second";
        s.secondaryLevel = 10;
        assertEquals(20, s.primaryLevel());
        assertEquals(30, s.totalLevel());
        assertEquals(20, s.classLevel("x:primary"));
        assertEquals(10, s.classLevel("x:second"));
        assertEquals(0, s.classLevel("x:other"));
    }
}
