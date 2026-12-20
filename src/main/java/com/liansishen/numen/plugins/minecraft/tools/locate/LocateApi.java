package com.liansishen.numen.plugins.minecraft.tools.locate;

import com.liansishen.numen.api.NumenApi;
import com.liansishen.numen.plugins.minecraft.task.locate.LocateBiomeTaskRecord;
import com.liansishen.numen.plugins.minecraft.task.locate.LocateStructureTaskRecord;
import com.liansishen.numen.plugins.minecraft.task.locate.Located;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.api.sdk.Example;
import com.liansishen.numen.api.sdk.Fn;
import com.liansishen.numen.api.sdk.Note;
import com.liansishen.numen.api.sdk.Pending;
import com.liansishen.numen.api.sdk.SeeAlso;
import com.liansishen.numen.api.sdk.ServerCall;

/**
 * 找最近的一处结构或群系,和原版的 {@code /locate structure|biome} 同一个意思,只是不要权限、搜索按刻分片。
 *
 * <p>语义是查询,但搜索要在服务端线程上分好几刻读世界,所以两个函数都是一件有界短活({@link ServerCall#sync}):这次调用等结论,结论就是
 * 交回的值。
 */
public final class LocateApi {

    /**
     * 期限量的是身体干活的刻;定位从头到尾站着等搜索,一刻活都不干,期限不走——收工靠搜索自己的环数。这个数只是记录要带的那一格。
     */
    private static final long TIMEOUT_TICKS = 30 * 20;

    private LocateApi() {}

    public static void install(NumenApi numen) {
        numen.api(LocateApi.class);
    }

    /** 找哪种结构。 */
    public record Structure(@Doc("Structure id to locate on 1.7.10. Currently only minecraft:stronghold is "
            + "natively supported (the 3 strongholds in the overworld); see the world-atlas skill.") String structure) {}

    @Fn("Find the nearest structure of a type: its column, compass direction and distance.")
    @Example("minecraft.find_structure(\"minecraft:stronghold\")")
    @Note("Searches YOUR CURRENT dimension only. On 1.7.10 only minecraft:stronghold is supported; for villages, "
            + "temples, mineshafts, or nether fortresses, locate a suitable biome first or explore directly.")
    @Note("For the stronghold this replaces throwing eyes of ender: save the eyes for the portal frames.")
    @Note("Travel to the column with minecraft.walk, then `minecraft.find_blocks` finds its actual blocks.")
    @SeeAlso({"minecraft.find_biome", "minecraft.find_blocks"})
    public static Pending<Located> findStructure(ServerCall call, Structure args) {
        return call.sync(new LocateStructureTaskRecord(call, deadline(call), args.structure()));
    }

    /** 找哪种群系。 */
    public record Biome(@Doc("1.7.10 biome id or #tag: minecraft:plains, minecraft:desert, minecraft:forest, "
            + "minecraft:extreme_hills, minecraft:ocean, or one of the 10 family tags (#minecraft:is_forest, "
            + "#minecraft:is_ocean, #minecraft:is_mountain, #minecraft:is_hill, #minecraft:is_jungle, "
            + "#minecraft:is_badlands, #minecraft:is_river, #minecraft:is_beach, #minecraft:is_nether, "
            + "#minecraft:is_end); the world-atlas skill lists them all.")
                        String biome) {}

    @Fn("Find the nearest biome of a type: its column, compass direction and distance.")
    @Example("minecraft.find_biome(\"minecraft:plains\")")
    @Example("minecraft.find_biome(\"#minecraft:is_forest\")")
    @Note("Searches YOUR CURRENT dimension only, about 6400 blocks out. You stand still until it answers; nothing "
            + "is loaded or changed.")
    @Note("Biome edges are fuzzy: the answer is good to about 64 blocks. Travel to the column and confirm with "
            + "`minecraft.find_blocks` or `minecraft.entities` when you arrive.")
    @SeeAlso({"minecraft.find_structure", "minecraft.entities"})
    public static Pending<Located> findBiome(ServerCall call, Biome args) {
        return call.sync(new LocateBiomeTaskRecord(call, deadline(call), args.biome()));
    }

    private static long deadline(ServerCall call) {
        return call.her().getServerForPlayer().getTotalWorldTime() + TIMEOUT_TICKS;
    }
}
