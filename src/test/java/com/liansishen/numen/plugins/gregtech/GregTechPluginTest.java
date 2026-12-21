package com.liansishen.numen.plugins.gregtech;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.List;
import java.util.Optional;

import org.junit.Test;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.sdk.ApiFunction;
import com.liansishen.numen.api.sdk.ApiRegistry;
import com.liansishen.numen.api.sdk.ApiTester;
import com.liansishen.numen.plugins.gregtech.GregTechMultiblocks.BusCandidate;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * GregTech 联动插件纯 JUnit 测试：零客户端 / GT5u 运行时依赖。
 */
public class GregTechPluginTest {

    @Test
    public void validatesKindsIndicesCircuitsAndDuctTapeMode() {
        assertEquals("all", GregTechMultiblocks.parseScanKind(Optional.empty()));
        assertEquals("all", GregTechMultiblocks.parseScanKind(Optional.of("  ")));
        assertEquals("multiblock", GregTechMultiblocks.parseScanKind(Optional.of("MULTIBLOCK")));
        assertEquals("singleblock", GregTechMultiblocks.parseScanKind(Optional.of("singleblock")));
        assertEquals("hatch", GregTechMultiblocks.parseScanKind(Optional.of("hatch")));
        assertEquals("pipe", GregTechMultiblocks.parseScanKind(Optional.of("PIPE")));
        assertApiError(ErrorKind.BAD_ARGUMENT, () -> GregTechMultiblocks.parseScanKind(Optional.of("boiler")));

        assertEquals(1, GregTechMultiblocks.normalizeBusIndex(Optional.of(1), 2, "bus"));
        assertEquals(2, GregTechMultiblocks.normalizeBusIndex(Optional.of(2), 2, "bus"));
        assertApiError(ErrorKind.BAD_ARGUMENT, () -> GregTechMultiblocks.normalizeBusIndex(Optional.of(0), 2, "bus"));
        assertApiError(ErrorKind.BAD_ARGUMENT, () -> GregTechMultiblocks.normalizeBusIndex(Optional.of(3), 2, "bus"));

        assertEquals(null, GregTechMultiblocks.normalizeCircuitFilter(Optional.empty()));
        assertEquals(Integer.valueOf(0), GregTechMultiblocks.normalizeCircuitFilter(Optional.of(0)));
        assertEquals(Integer.valueOf(24), GregTechMultiblocks.normalizeCircuitFilter(Optional.of(24)));
        assertApiError(ErrorKind.BAD_ARGUMENT, () -> GregTechMultiblocks.normalizeCircuitFilter(Optional.of(-1)));
        assertApiError(ErrorKind.BAD_ARGUMENT, () -> GregTechMultiblocks.normalizeCircuitFilter(Optional.of(25)));

        assertEquals("auto", GregTechMultiblocks.parseDuctTapeMode(Optional.empty()));
        assertEquals("always", GregTechMultiblocks.parseDuctTapeMode(Optional.of("ALWAYS")));
        assertEquals("never", GregTechMultiblocks.parseDuctTapeMode(Optional.of("never")));
        assertApiError(ErrorKind.BAD_ARGUMENT, () -> GregTechMultiblocks.parseDuctTapeMode(Optional.of("sometimes")));
    }

    @Test
    public void routesInputBusesByCircuitAndBlocksAmbiguousPuts() {
        BusCandidate single = new BusCandidate(1, new BlockPos(0, 4, 0), 1, false, true, false, false);
        assertEquals(1, GregTechMultiblocks.selectInputBusCandidate(List.of(single), null, null, false).index());

        // 多总线不同电路：未传 circuit / bus 时必须拦截并列出总线信息
        BusCandidate bus1 = new BusCandidate(1, new BlockPos(1, 4, 0), 1, false, true, false, false);
        BusCandidate bus2 = new BusCandidate(2, new BlockPos(2, 4, 0), 11, false, true, false, false);
        BusCandidate meBus = new BusCandidate(3, new BlockPos(3, 4, 0), null, true, false, false, false);
        List<BusCandidate> multi = List.of(bus1, bus2, meBus);

        try {
            GregTechMultiblocks.selectInputBusCandidate(multi, null, null, true);
            fail("expected BAD_ARGUMENT when multiple buses have distinct circuits");
        } catch (ApiError e) {
            assertEquals(ErrorKind.BAD_ARGUMENT, e.kind());
            assertTrue(e.getMessage().contains("bus #1"));
            assertTrue(e.getMessage().contains("bus #2"));
            assertTrue(e.getMessage().contains("#11"));
        }

        // 按电路精准路由
        assertEquals(2, GregTechMultiblocks.selectInputBusCandidate(multi, null, 11, true).index());
        assertEquals(1, GregTechMultiblocks.selectInputBusCandidate(multi, null, 1, true).index());
        assertApiError(ErrorKind.NOT_FOUND, () -> GregTechMultiblocks.selectInputBusCandidate(multi, null, 5, true));

        // 按显式 bus 序号路由，且拒绝 ME 总线
        assertEquals(2, GregTechMultiblocks.selectInputBusCandidate(multi, 2, null, true).index());
        assertApiError(ErrorKind.FAILED, () -> GregTechMultiblocks.selectInputBusCandidate(multi, 3, null, true));
        assertApiError(ErrorKind.BAD_ARGUMENT, () -> GregTechMultiblocks.selectInputBusCandidate(multi, 4, null, true));

        // 全为 ME 总线时明确失败
        assertApiError(ErrorKind.FAILED, () -> GregTechMultiblocks.selectInputBusCandidate(List.of(meBus), null, null, false));
        assertApiError(ErrorKind.FAILED, () -> GregTechMultiblocks.selectInputBusCandidate(List.of(), null, null, false));

        // 同电路多总线优先选已有匹配物品且有空位的总线，其次有空位
        BusCandidate sameA = new BusCandidate(1, new BlockPos(1, 4, 0), 11, false, false, true, false);
        BusCandidate sameB = new BusCandidate(2, new BlockPos(2, 4, 0), 11, false, true, false, false);
        BusCandidate sameC = new BusCandidate(3, new BlockPos(3, 4, 0), 11, false, true, true, false);
        assertEquals(3, GregTechMultiblocks.selectInputBusCandidate(List.of(sameA, sameB, sameC), null, null, false).index());
        assertEquals(2, GregTechMultiblocks.selectInputBusCandidate(List.of(sameA, sameB), null, 11, false).index());
    }

    @Test
    public void registersServerFunctionsAndPassesApiLint() {
        NumenGregTech.install();

        List<String> expected = List.of(
            "gregtech.machine",
            "gregtech.multiblock",
            "gregtech.maintain",
            "gregtech.put",
            "gregtech.take",
            "gregtech.take_output",
            "gregtech.fill_fluid",
            "gregtech.drain_fluid",
            "gregtech.set_circuit",
            "gregtech.set_auto_output",
            "gregtech.use_tool",
            "gregtech.scan_ores",
            "gregtech.scan_machines");
        for (String name : expected) {
            ApiFunction fn = ApiRegistry.function(name);
            assertNotNull("missing registered function: " + name, fn);
            assertEquals(name + " should execute on server", ApiFunction.Side.SERVER, fn.side());
        }

        // 纯 JUnit 未引导 MC 物品注册表，仅放行 StackRef 示例的注册表查找提示
        List<ApiTester.Lint> apiLint = ApiTester.lint().stream()
            .filter(l -> l.where().startsWith("gregtech."))
            .filter(l -> !l.problem().contains("there is no item "))
            .toList();
        assertTrue("unexpected gregtech API lint issues: " + apiLint, apiLint.isEmpty());

        List<ApiTester.Lint> guideLint = ApiTester.lint(List.of(new ApiTester.Text("gregtech.guide", GregTechGuide.TEXT)));
        assertTrue("unexpected gregtech guide lint issues: " + guideLint, guideLint.isEmpty());
    }

    @Test
    public void choosesSafeSlotToAvoidGtToolRightClickInterception() {
        boolean[] unsafe = new boolean[36];
        boolean[] empty = new boolean[36];

        // 1. 当前主手已安全 -> 返回 -1
        assertEquals(-1, GregTechMultiblocks.chooseSafeGuiSlot(unsafe, empty, 0));

        // 2. 主手不安全且快捷栏有空槽 -> 优先选第一个快捷栏空槽
        unsafe[0] = true;
        empty[2] = true;
        empty[5] = true;
        assertEquals(2, GregTechMultiblocks.chooseSafeGuiSlot(unsafe, empty, 0));

        // 3. 快捷栏无空槽但有安全非空槽 -> 选第一个快捷栏安全槽
        empty = new boolean[36];
        for (int i = 0; i < 9; i++) {
            unsafe[i] = true;
        }
        unsafe[4] = false;
        unsafe[7] = false;
        assertEquals(4, GregTechMultiblocks.chooseSafeGuiSlot(unsafe, empty, 0));

        // 4. 快捷栏全不安全，主背包有空槽 -> 优先选主背包空槽
        unsafe[4] = true;
        unsafe[7] = true;
        empty[12] = true;
        assertEquals(12, GregTechMultiblocks.chooseSafeGuiSlot(unsafe, empty, 0));

        // 5. 快捷栏全不安全且无空槽，主背包有安全非空槽 -> 选主背包安全槽
        empty = new boolean[36];
        for (int i = 0; i < 36; i++) {
            unsafe[i] = true;
        }
        unsafe[20] = false;
        assertEquals(20, GregTechMultiblocks.chooseSafeGuiSlot(unsafe, empty, 0));

        // 6. 全部 36 格都不安全 -> 返回 -1
        unsafe[20] = true;
        assertEquals(-1, GregTechMultiblocks.chooseSafeGuiSlot(unsafe, empty, 0));
    }

    private static void assertApiError(ErrorKind kind, Runnable action) {
        try {
            action.run();
            fail("expected ApiError(" + kind + ")");
        } catch (ApiError e) {
            assertEquals(kind, e.kind());
        }
    }
}
