package com.github.mrebhan.ingameaccountswitcher;

import com.github.mrebhan.ingameaccountswitcher.tools.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Session;

/**
 * @author MRebhan
 */
public class MR {
	public static void init(){
		Config.load();
	}

	/**
	 * Replaces the running session. The field is exposed and made non-final by
	 * {@code ias.accesswidener}, so this is compile-checked instead of reflective.
	 */
	public static void setSession(Session s) {
		Minecraft.getInstance().session = s;
	}
}
