package com.liansishen.numen.plugins.tconstruct;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * 补充验证 TConstructLookups.matchesItemFilter 精确 @meta / :meta 匹配，防止 @2 误匹配 @20。
 */
public class TConstructFilterTest {

    @Test
    public void castFilterDoesNotPrefixMatchOtherMetas() {
        assertTrue(TConstructLookups.matchesItemFilter("TConstruct:metalPattern@2", "TConstruct:metalPattern@2", "Pickaxe Head Cast"));
        assertFalse(TConstructLookups.matchesItemFilter("TConstruct:metalPattern@2", "TConstruct:metalPattern@20", "Frypan Head Cast"));
        assertFalse(TConstructLookups.matchesItemFilter("TConstruct:metalPattern@2", "TConstruct:metalPattern@21", "Sign Plate Cast"));
        assertTrue(TConstructLookups.matchesItemFilter("TConstruct:metalPattern:2", "TConstruct:metalPattern@2", "Pickaxe Head Cast"));
        assertFalse(TConstructLookups.matchesItemFilter("TConstruct:metalPattern:2", "TConstruct:metalPattern@20", "Frypan Head Cast"));
        assertTrue(TConstructLookups.matchesItemFilter("TConstruct:metalPattern", "TConstruct:metalPattern@9", "Binding Cast"));
        assertTrue(TConstructLookups.matchesItemFilter("pickaxe head", "TConstruct:metalPattern@2", "Pickaxe Head Cast"));
    }
}
