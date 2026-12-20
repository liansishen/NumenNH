package com.liansishen.lua.vm.lib;

import com.liansishen.lua.vm.LuaValue;

class TableLibFunction extends LibFunction {
	public LuaValue call() {
		return argerror(1, "table expected, got no value");
	}
}
