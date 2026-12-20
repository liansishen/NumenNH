package com.liansishen.numen.plugins.minecraft.pathing.drive;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AllowanceTest {

    @Test
    public void testTotalForShortAndLongDistances() {
        double advance = 100.0D;
        assertEquals(60_000, Allowance.totalFor(0.0D, advance));
        assertEquals(60_000, Allowance.totalFor(25.0D, advance));
        assertEquals(120_000, Allowance.totalFor(26.0D, advance));
        assertEquals(120_000, Allowance.totalFor(50.0D, advance));
        assertEquals(240_000, Allowance.totalFor(51.0D, advance));
        assertEquals(240_000, Allowance.totalFor(100.0D, advance));
        assertTrue(Allowance.totalFor(101.0D, advance) >= 450_000);
        assertEquals(450_000, Allowance.totalFor(250.0D, advance));
        assertEquals(600_000, Allowance.totalFor(350.0D, advance));
    }
}
