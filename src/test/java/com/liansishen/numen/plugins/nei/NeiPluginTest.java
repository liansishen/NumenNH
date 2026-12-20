package com.liansishen.numen.plugins.nei;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.List;
import java.util.Optional;

import org.junit.Test;

import com.liansishen.numen.api.plugin.ClientMods;
import com.liansishen.numen.api.sdk.ApiFunction;
import com.liansishen.numen.api.sdk.ApiRegistry;
import com.liansishen.numen.api.sdk.ApiTester;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * NEI 联动插件纯 JUnit 测试：零客户端 / NEI 运行时依赖。
 */
public class NeiPluginTest {

    @Test
    public void parsesItemsMetaAndFluids() {
        NeiSpec.ParsedSpec plain = NeiSpec.parse("iron_pickaxe", Optional.empty());
        assertFalse(plain.fluid());
        assertEquals("minecraft:iron_pickaxe", plain.registryId());
        assertEquals(0, plain.meta());

        NeiSpec.ParsedSpec vanillaMeta = NeiSpec.parse("planks:1", Optional.empty());
        assertFalse(vanillaMeta.fluid());
        assertEquals("minecraft:planks", vanillaMeta.registryId());
        assertEquals(1, vanillaMeta.meta());

        NeiSpec.ParsedSpec modItem = NeiSpec.parse("gregtech:gt.metaitem.01", Optional.of(17032));
        assertFalse(modItem.fluid());
        assertEquals("gregtech:gt.metaitem.01", modItem.registryId());
        assertEquals(17032, modItem.meta());

        NeiSpec.ParsedSpec modMetaInline = NeiSpec.parse("gregtech:gt.metaitem.01:17032", Optional.empty());
        assertFalse(modMetaInline.fluid());
        assertEquals("gregtech:gt.metaitem.01", modMetaInline.registryId());
        assertEquals(17032, modMetaInline.meta());

        NeiSpec.ParsedSpec sameMetaBoth = NeiSpec.parse("gregtech:gt.metaitem.01:17032", Optional.of(17032));
        assertEquals(17032, sameMetaBoth.meta());

        NeiSpec.ParsedSpec upperMod = NeiSpec.parse("IC2:itemPlates:1", Optional.empty());
        assertEquals("IC2:itemPlates", upperMod.registryId());
        assertEquals(1, upperMod.meta());

        NeiSpec.ParsedSpec fluid = NeiSpec.parse("fluid:water", Optional.empty());
        assertTrue(fluid.fluid());
        assertEquals("water", fluid.fluidName());

        NeiSpec.ParsedSpec fluidUpper = NeiSpec.parse("FLUID:molten.iron", Optional.of(0));
        assertTrue(fluidUpper.fluid());
        assertEquals("molten.iron", fluidUpper.fluidName());
    }

    @Test
    public void rejectsInvalidSpecs() {
        assertBadArgument(() -> NeiSpec.parse("", Optional.empty()));
        assertBadArgument(() -> NeiSpec.parse("   ", Optional.empty()));
        assertBadArgument(() -> NeiSpec.parse("fluid:", Optional.empty()));
        assertBadArgument(() -> NeiSpec.parse("fluid:water", Optional.of(1)));
        assertBadArgument(() -> NeiSpec.parse("gregtech:gt.metaitem.01:17032", Optional.of(1)));
        assertBadArgument(() -> NeiSpec.parse("gregtech:gt.metaitem.01:abc", Optional.empty()));
        assertBadArgument(() -> NeiSpec.parse("a:b:1:2", Optional.empty()));
        assertBadArgument(() -> NeiSpec.parse("gregtech:gt.metaitem.01:40000", Optional.empty()));
        assertBadArgument(() -> NeiSpec.parse("gregtech:gt.metaitem.01", Optional.of(-1)));
        assertBadArgument(() -> NeiSpec.parse("bad id:item", Optional.empty()));
    }

    @Test
    public void formattingTruncationAndSearchRanking() {
        assertEquals("Iron Plate", NeiSpec.stripFormatting(" §aIron §fPlate "));
        assertEquals("", NeiSpec.stripFormatting(null));
        assertEquals("minecraft:iron_ingot", NeiSpec.formatItemId("minecraft:iron_ingot", 0));
        assertEquals("gregtech:gt.metaitem.01:17032", NeiSpec.formatItemId("gregtech:gt.metaitem.01", 17032));
        assertEquals("144mB molten.iron", NeiSpec.formatFluid("molten.iron", 144));
        assertEquals("water", NeiSpec.formatFluid("water", 0));

        assertEquals("", NeiSpec.formatChance(10000, 10000));
        assertEquals("", NeiSpec.formatChance(0, 10000));
        assertEquals(" (10%)", NeiSpec.formatChance(1000, 10000));
        assertEquals(" (5.5%)", NeiSpec.formatChance(550, 10000));
        assertEquals(" (0.25%)", NeiSpec.formatChance(25, 10000));

        assertEquals(
            "2x gregtech:gt.metaitem.01:17032 (Iron Plate) (10%)",
            NeiSpec.formatItemText("gregtech:gt.metaitem.01", 17032, 2, "Iron Plate", true, 1000, 10000));
        assertEquals(
            "minecraft:planks(any)",
            NeiSpec.formatItemText("minecraft:planks", NeiSpec.WILDCARD_META, 1, "Oak Planks", true, 10000, 10000));

        assertEquals(List.of("a", "b", "+2 more"), NeiSpec.listed(List.of("a", "b", "c", "d"), 2));
        assertEquals(List.of("a", "b"), NeiSpec.listed(List.of("a", "b"), 2));

        assertEquals(0, NeiSpec.rankSearch("iron", "iron", "minecraft:iron"));
        assertEquals(1, NeiSpec.rankSearch("iron", "iron plate", "gregtech:gt.metaitem.01:17032"));
        assertEquals(2, NeiSpec.rankSearch("iron", "molten iron", "gregtech:gt.metaitem.01:1"));
        assertEquals(3, NeiSpec.rankSearch("metaitem", "iron plate", "gregtech:gt.metaitem.01:17032"));
        assertEquals(-1, NeiSpec.rankSearch("copper", "iron plate", "gregtech:gt.metaitem.01:17032"));
        assertEquals(-1, NeiSpec.rankSearch("", "iron plate", "gregtech:gt.metaitem.01:17032"));

        assertEquals("gregtech", NeiSpec.modOf("gregtech:gt.metaitem.01"));
        assertEquals("minecraft", NeiSpec.modOf("iron_ingot"));
    }

    @Test
    public void registersClientModAndPassesApiLint() {
        NumenNei.install();

        assertTrue(ClientMods.isClientMod("nei"));
        assertEquals("NotEnoughItems", ClientMods.target("nei"));

        for (String name : List.of("nei.recipes", "nei.uses", "nei.info", "nei.search")) {
            ApiFunction fn = ApiRegistry.function(name);
            assertNotNull("missing registered function: " + name, fn);
            assertEquals(name + " should execute on client", ApiFunction.Side.CLIENT, fn.side());
        }

        List<ApiTester.Lint> apiLint = ApiTester.lint().stream()
            .filter(l -> l.where().startsWith("nei."))
            .toList();
        assertTrue("unexpected nei API lint issues: " + apiLint, apiLint.isEmpty());

        List<ApiTester.Lint> guideLint = ApiTester.lint(List.of(new ApiTester.Text("nei.guide", NeiGuide.TEXT)));
        assertTrue("unexpected nei guide lint issues: " + guideLint, guideLint.isEmpty());
    }

    private static void assertBadArgument(Runnable action) {
        try {
            action.run();
            fail("expected ApiError(BAD_ARGUMENT)");
        } catch (ApiError e) {
            assertEquals(ErrorKind.BAD_ARGUMENT, e.kind());
        }
    }
}
