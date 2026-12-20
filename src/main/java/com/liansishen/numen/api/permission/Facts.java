package com.liansishen.numen.api.permission;

import net.minecraft.world.IBlockAccess;
import net.minecraft.world.WorldServer;

public record Facts(IBlockAccess view, WorldServer live, Actor actor, Owners.Blocks owners) {

    public Facts withoutLive() {
        return new Facts(this.view, null, this.actor, this.owners);
    }
}
