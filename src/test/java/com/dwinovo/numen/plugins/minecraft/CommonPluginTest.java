package com.dwinovo.numen.plugins.minecraft;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;

import org.junit.Test;

import com.dwinovo.numen.api.task.BrainChains;
import com.dwinovo.numen.api.task.Task;
import com.dwinovo.numen.api.task.reflex.Reflex;
import com.dwinovo.numen.plugins.minecraft.scan.RingSpiral;
import com.dwinovo.numen.plugins.minecraft.scan.SearchGeometry;
import com.dwinovo.numen.plugins.minecraft.task.chain.BreathChain;
import com.dwinovo.numen.plugins.minecraft.task.chain.MLGChain;
import com.dwinovo.numen.plugins.minecraft.task.chain.MobDefenseChain;
import com.dwinovo.numen.plugins.minecraft.task.chain.UnstuckChain;
import com.dwinovo.numen.plugins.minecraft.task.survival.SurvivalDecisions;
import com.dwinovo.numen.plugins.minecraft.tools.shape.ShapeRandom;
import com.dwinovo.numen.script.ScriptEngine;

/**
 * 阶段 2.2 纯 JUnit 测试：零 Forge/Bootstrap 依赖，验证本能链顺序、纯算法工具与内置 Lua 脚本语法。
 */
public class CommonPluginTest {

    @Test
    @SuppressWarnings("unchecked")
    public void reflexChainsOrderAndMetadata() throws Exception {
        // 按乱序注册，验证 BrainChains.build() 严格按 10 < 20 < 30 < 50 排序
        BrainChains.register(50, UnstuckChain::new);
        BrainChains.register(20, BreathChain::new);
        BrainChains.register(30, MobDefenseChain::new);
        BrainChains.register(10, MLGChain::new);

        Method build = BrainChains.class.getDeclaredMethod("build");
        build.setAccessible(true);
        List<Task> built = (List<Task>) build.invoke(null);
        assertTrue("expected at least 4 survival chains", built.size() >= 4);

        List<String> names = built.stream().map(Task::name).toList();
        int iMlg = names.indexOf("mlg");
        int iBreath = names.indexOf("breath");
        int iDefense = names.indexOf("mob_defense");
        int iUnstuck = names.indexOf("unstuck");
        assertTrue("unexpected chain order: " + names,
            iMlg >= 0 && iBreath > iMlg && iDefense > iBreath && iUnstuck > iDefense);

        for (Task t : built) {
            if (t instanceof Reflex r) {
                assertNotNull(r.id());
                assertFalse(r.id().isBlank());
                assertNotNull(r.describe());
                assertFalse(r.describe().isBlank());
            }
        }
    }

    @Test
    public void survivalAndScanHelpers() {
        assertFalse(SurvivalDecisions.mlgTriggered(true, -1.0, true));
        assertFalse(SurvivalDecisions.mlgTriggered(false, -1.0, false));
        assertFalse(SurvivalDecisions.mlgTriggered(false, -0.3, true));
        assertTrue(SurvivalDecisions.mlgTriggered(false, -0.75, true));

        assertEquals(1, RingSpiral.perimeter(0));
        assertEquals(8, RingSpiral.perimeter(1));
        int[] center = RingSpiral.offset(0, 0);
        assertEquals(0, center[0]);
        assertEquals(0, center[1]);

        int[] secOrder = SearchGeometry.sectionOrder(0, 3, 2);
        assertEquals(4, secOrder.length);
        assertEquals(2, secOrder[0]);
        SearchGeometry.NearestBound bound = new SearchGeometry.NearestBound(2);
        bound.offer(5.0);
        assertFalse(SearchGeometry.canStop(1, bound));
        bound.offer(8.0);
        assertTrue(SearchGeometry.canStop(1, bound));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void shapeHelpers() throws Exception {
        ShapeRandom.use(() -> new Random(42L));
        Class<?> randomCls = ShapeRandom.class;
        Method nextMethod = randomCls.getDeclaredMethod("next");
        nextMethod.setAccessible(true);
        Random r1 = (Random) nextMethod.invoke(null);
        Random r2 = (Random) nextMethod.invoke(null);
        assertEquals(r1.nextInt(), r2.nextInt());

        Class<?> masksCls = Class.forName("com.dwinovo.numen.plugins.minecraft.tools.shape.ShapeMasks");
        Method reach = masksCls.getDeclaredMethod("reach", String.class);
        reach.setAccessible(true);
        assertEquals(0, reach.invoke(null, "stone"));
        assertEquals(1, reach.invoke(null, "#surface"));
        assertEquals(1, reach.invoke(null, ">stone"));
        assertEquals(1, reach.invoke(null, "~air"));

        Class<?> patternsCls = Class.forName("com.dwinovo.numen.plugins.minecraft.tools.shape.BlockPatterns");
        Method split = patternsCls.getDeclaredMethod("split", String.class);
        split.setAccessible(true);
        List<String> parts = (List<String>) split.invoke(null, "50%stone,25%oak_stairs[facing=north,half=top],25%dirt");
        assertEquals(3, parts.size());
        assertEquals("50%stone", parts.get(0));
        assertEquals("25%oak_stairs[facing=north,half=top]", parts.get(1));
        assertEquals("25%dirt", parts.get(2));
    }

    @Test
    public void bundledLuaModulesPassSyntaxCheck() throws Exception {
        for (String res : new String[] {
            "/numen_minecraft/modules/minecraft/minecraft.lua",
            "/numen_minecraft/modules/minecraft/shape.lua"
        }) {
            try (InputStream in = getClass().getResourceAsStream(res)) {
                assertNotNull("missing bundled lua resource: " + res, in);
                String src = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                String err = ScriptEngine.IN_USE.check(res, src);
                assertTrue("lua syntax error in " + res + ": " + err, err == null || err.isBlank());
            }
        }
    }
}
