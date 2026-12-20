package com.liansishen.numen.plugins.minecraft.tools;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntitySign;

import com.liansishen.numen.api.compat.BlockPos;
import com.liansishen.numen.api.entity.NumenPlayer;
import com.liansishen.numen.api.sdk.Call;
import com.liansishen.numen.api.sdk.Doc;
import com.liansishen.numen.script.ApiError;
import com.liansishen.numen.script.ErrorKind;

/**
 * 1.7.10 告示牌读写工具（单面 4 行 {@code String[]}）。
 */
public final class Signs {

    private Signs() {}

    @Doc("The text on a sign.")
    public record Text(
        @Doc("The four front lines, top to bottom.") List<String> front,
        @Doc("Empty on 1.7.10 single-sided signs.") List<String> back,
        @Doc("Always false on 1.7.10.") boolean waxed) {}

    public static TileEntitySign at(NumenPlayer her, BlockPos pos) {
        TileEntity te = her.getServerForPlayer().getTileEntity(pos.x(), pos.y(), pos.z());
        if (te instanceof TileEntitySign sign) {
            return sign;
        }
        throw new ApiError(
            ErrorKind.NOT_FOUND,
            "there is no sign at " + pos.x() + "," + pos.y() + "," + pos.z(),
            Call.of("minecraft.find_blocks", "minecraft:standing_sign"));
    }

    public static Text read(TileEntitySign sign) {
        List<String> lines = new ArrayList<>(4);
        if (sign != null && sign.signText != null) {
            for (int i = 0; i < 4; i++) {
                lines.add(i < sign.signText.length && sign.signText[i] != null ? sign.signText[i] : "");
            }
        } else {
            lines = List.of("", "", "", "");
        }
        return new Text(lines, List.of("", "", "", ""), false);
    }
}
