package the_fireplace.ias;

import com.github.mrebhan.ingameaccountswitcher.MR;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Session;
import ru.vidtu.ias.config.IASConfig;
import the_fireplace.ias.config.ConfigValues;
import the_fireplace.ias.tools.SkinTools;
import the_fireplace.iasencrypt.Standards;

import java.util.Objects;

/**
 * Ornithe/OneClient client entrypoint. Replaces the Forge {@code @Mod} class of
 * the 1.8.9 Forge build; the session, keybind and menu hooks live in the mixins.
 *
 * @author The_Fireplace
 */
public class IAS implements ClientModInitializer {
	/** The account selected by the launcher before IAS changes any session. */
	private static volatile Session launchSession;
	private static volatile boolean initialized;

	@Override
	public void onInitializeClient() {
		Minecraft mc = Minecraft.getInstance();
		if (mc != null) {
			ensureInitialized(mc);
		}
	}

	/**
	 * Initializes config, account storage, and launch session once {@link Minecraft}
	 * is available (called from {@link #onInitializeClient()} or {@code MinecraftMixin}).
	 */
	public static void ensureInitialized(Minecraft mc) {
		if (initialized || mc == null) {
			return;
		}
		synchronized (IAS.class) {
			if (initialized) {
				return;
			}
			initialized = true;
		}

		IASConfig.load(mc.gameDir);
		ConfigValues.CASESENSITIVE = IASConfig.caseSensitiveSearch;
		ConfigValues.ENABLERELOG = IASConfig.enableRelog;

		// Dev environments keep the local account list, to avoid issues.
		if (!FabricLoader.getInstance().isDevelopmentEnvironment()) {
			Standards.updateFolder();
		} else {
			System.out.println("Dev environment detected!");
		}

		MR.init();
		captureLaunchSession();
		Standards.importAccounts();
	}

	/**
	 * Captures the launcher-selected session once, before an imported cookie can
	 * replace it.
	 */
	public static void captureLaunchSession() {
		if (launchSession != null) return;
		synchronized (IAS.class) {
			if (launchSession == null) {
				Session current = Minecraft.getInstance().getSession();
				if (current != null) launchSession = current;
			}
		}
	}

	/** @return whether the launcher session is available and is not current. */
	public static boolean canRestoreLaunchSession() {
		captureLaunchSession();
		Session initial = launchSession;
		Session current = Minecraft.getInstance().getSession();
		return initial != null && current != null
				&& (!Objects.equals(initial.getUuid(), current.getUuid())
						|| !Objects.equals(initial.getAccessToken(), current.getAccessToken()));
	}

	/** Restores the session selected by the launcher when Minecraft started. */
	public static void restoreLaunchSession() throws Exception {
		captureLaunchSession();
		if (launchSession == null) throw new IllegalStateException("Launcher session is unavailable.");
		MR.setSession(launchSession);
	}

	/** Re-applies {@link ConfigValues} after the in-game config screen changed them. */
	public static void syncConfig() {
		ConfigValues.CASESENSITIVE = IASConfig.caseSensitiveSearch;
		ConfigValues.ENABLERELOG = IASConfig.enableRelog;
		IASConfig.save(Minecraft.getInstance().gameDir);
	}

	/** Loads the skin cache once the game finished initializing. */
	public static void cacheSkins() {
		SkinTools.cacheSkins();
	}
}
