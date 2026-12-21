/*
 * In-Game Account Switcher is a mod for Minecraft that allows you to change your logged in account in-game, without restarting Minecraft.
 * Copyright (C) 2015-2022 The_Fireplace
 * Copyright (C) 2021-2026 VidTu
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>
 */

package ru.vidtu.ias;

import com.mojang.authlib.minecraft.UserApiService;
//? if >=26.3 {
import com.mojang.authlib.services.MinecraftServicesDiscoveryService;
import com.mojang.authlib.services.ProfileResult;
//?} else {
/*import com.mojang.authlib.yggdrasil.ProfileResult;
import com.mojang.authlib.yggdrasil.YggdrasilAuthenticationService;*/
//?}
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.Font;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else
/*import net.minecraft.client.gui.GuiGraphics;*/
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.social.PlayerSocialManager;
import net.minecraft.client.main.GameConfig;
import net.minecraft.client.multiplayer.ProfileKeyPairManager;
import net.minecraft.client.multiplayer.chat.report.ReportEnvironment;
import net.minecraft.client.multiplayer.chat.report.ReportingContext;
import net.minecraft.client.telemetry.ClientTelemetryManager;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Services;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.vidtu.ias.auth.LoginData;
import ru.vidtu.ias.config.IASConfig;
import ru.vidtu.ias.extension.MinecraftExtension;
import ru.vidtu.ias.mixins.MinecraftAccessor;
import ru.vidtu.ias.platform.IStonecutter;
import ru.vidtu.ias.screen.AccountScreen;
import ru.vidtu.ias.utils.Expression;
import ru.vidtu.ias.utils.IUtils;
import ru.vidtu.ias.utils.MainMenuScreens;
import ru.vidtu.ias.utils.exceptions.FriendlyException;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

//? if >=26.2 {
//? if >=26.3 {
import com.mojang.authlib.services.FriendsService;
//?} else {
/*import com.mojang.authlib.yggdrasil.FriendsService;*/
//?}
import net.minecraft.client.gui.screens.social.RemoteFriendListUpdateHandler;
//?}

/**
 * Main IAS class for Minecraft.
 *
 * @author VidTu
 */
public final class IASMinecraft {
    /**
     * Toast for nick warning.
     */
    public static final SystemToast.SystemToastId NICK_WARN = new SystemToast.SystemToastId(10000L);

    /**
     * Button widget sprites.
     */
    public static final WidgetSprites BUTTON = new WidgetSprites(
            IStonecutter.identifier("button_plain"),
            IStonecutter.identifier("button_disabled"),
            IStonecutter.identifier("button_focus")
    );

    /**
     * Logger for this class.
     */
    private static final Logger LOGGER = LoggerFactory.getLogger("IAS/IASMinecraft");

    /**
     * Text X.
     */
    private static int textX;

    /**
     * Text Y.
     */
    private static int textY;

    /**
     * Current text.
     */
    private static Component text = Component.translatable("ias.title", "(not loaded for some reason)");

    /**
     * Account selected by the launcher when Minecraft started.
     */
    private static volatile LoginData launchAccount;

    /**
     * Active swapped session. {@code Minecraft.user} is {@code final} on 1.21.x, so getters
     * are redirected to this value when a login succeeds.
     */
    private static volatile User swappedUser;

    /**
     * An instance of this class cannot be created.
     *
     * @throws AssertionError Always
     */
    private IASMinecraft() {
        throw new AssertionError("No instances.");
    }

    /**
     * Initializes the IAS.
     */
    public static void init() {
        // Initialize the IAS.
        IAS.init(IStonecutter.GAME_DIRECTORY, IStonecutter.CONFIG_DIRECTORY);
    }

    /**
     * Opens the account switcher when allowed (main menu, multiplayer list, Lunar home screen, etc.).
     *
     * @param minecraft Minecraft instance
     * @return {@code true} if the screen was opened
     */
    public static boolean tryOpenAccountSwitcher(Minecraft minecraft) {
        captureLaunchAccount(minecraft);
        if (IAS.disabled() || !canOpenAccountSwitcher(minecraft)) return false;
        //? if >=26.2 {
        Screen parent = minecraft.gui.screen();
        //?} else {
        /*Screen parent = minecraft.screen;
        *///?}
        if (parent instanceof AccountScreen) return false;
        //$ set_screen minecraft 'new AccountScreen(parent)'
        minecraft.gui.setScreen(new AccountScreen(parent));
        return true;
    }

    /**
     * Returns whether the account switcher may be opened right now.
     *
     * @param minecraft Minecraft instance
     * @return {@code true} if opening is allowed
     */
    @SuppressWarnings("ChainOfInstanceofChecks")
    private static boolean canOpenAccountSwitcher(Minecraft minecraft) {
        // Only on main menu / Lunar launcher (not while in a world).
        if (minecraft.player != null || minecraft.level != null) return false;
        //? if >=26.2 {
        Screen screen = minecraft.gui.screen();
        //?} else {
        /*Screen screen = minecraft.screen;
        *///?}
        if (screen instanceof AccountScreen) return false;
        // Block known sub-menus (Mod Menu, settings, popups, etc.) but allow unknown main-menu screens.
        if (screen != null && MainMenuScreens.blocksAccountSwitcherOpen(screen)) return false;
        // Don't intercept the open key while typing in a text field.
        if (screen != null && isTextInputActive(screen)) return false;
        return true;
    }

    /**
     * Whether a text field currently owns keyboard input, including OneClient/OneConfig
     * Compose search bars that are not Minecraft {@link EditBox} widgets.
     *
     * @param screen Current screen
     * @return {@code true} if the open key should be left for typing
     */
    private static boolean isTextInputActive(Screen screen) {
        if (oneConfigTextInputTyping()) return true;
        GuiEventListener focused = screen.getFocused();
        while (focused != null) {
            if (focused instanceof EditBox || focused instanceof MultiLineEditBox) return true;
            String name = focused.getClass().getName();
            if (name.contains("EditBox") || name.contains("TextField") || name.contains("TextInput")) return true;
            if (!(focused instanceof ContainerEventHandler container)) break;
            GuiEventListener nested = container.getFocused();
            if (nested == focused) break;
            focused = nested;
        }
        return false;
    }

    /**
     * OneConfig tracks Compose text-field focus through {@code TextInputFocus.isTyping}.
     * The class is absent on vanilla Fabric, so this is a reflective optional check.
     *
     * @return {@code true} if OneConfig reports that the player is typing
     */
    private static boolean oneConfigTextInputTyping() {
        try {
            Class<?> type = Class.forName("org.polyfrost.oneconfig.api.ui.v1.keybind.TextInputFocus");
            java.lang.reflect.Method method = type.getMethod("isTyping");
            Object value;
            try {
                value = method.invoke(null);
            } catch (Throwable ignored) {
                value = method.invoke(type.getField("INSTANCE").get(null));
            }
            return Boolean.TRUE.equals(value);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * @deprecated Use {@link #tryOpenAccountSwitcher(Minecraft)}
     */
    @Deprecated
    public static void openAccountSwitcher(Minecraft minecraft) {
        tryOpenAccountSwitcher(minecraft);
    }

    /**
     * Called on title screen initialization.
     *
     * @param minecraft   Minecraft instance
     * @param screen      Target screen
     * @param buttonAdder Adder function
     */
    @SuppressWarnings({"ChainOfInstanceofChecks", "ConstantValue"}) // <- Abstraction for Minecraft is not possible, mods break user non-nullness.
    public static void onInit(Minecraft minecraft, Screen screen, Consumer<Button> buttonAdder) {
        captureLaunchAccount(minecraft);

        // Pause, death, and other in-game screens must not receive title-menu widgets.
        // This hook runs for every screen, and main-menu detection is intentionally loose
        // for Lunar's custom home UI.
        if (minecraft.player != null || minecraft.level != null) return;

        // Add title button.
        if (IASConfig.titleButton && MainMenuScreens.isMainMenu(screen)) {
            // Calculate the position.
            int width = screen.width;
            int height = screen.height;
            Integer x = Expression.parsePosition(IASConfig.titleButtonX, width, height);
            Integer y = Expression.parsePosition(IASConfig.titleButtonY, width, height);

            // Couldn't parse position.
            if (x == null || y == null) {
                // Use default position.
                x = width / 2 + 104;
                y = height / 4 + 72;

                // Move out of any overlapping elements.
                for (int i = 0; i < 64; i++) {
                    boolean overlapping = false;
                    for (GuiEventListener child : screen.children()) {
                        // Skip if doesn't have pos.
                        if (!(child instanceof LayoutElement le) || child instanceof AbstractSelectionList<?>) continue;

                        // Skip if not overlapping.
                        int x1 = le.getX() - 4;
                        int y1 = le.getY() - 4;
                        int x2 = x1 + le.getWidth() + 8;
                        int y2 = y1 + le.getHeight() + 8;
                        if (x < x1 || y < y1 || (x + 20) > x2 || (y + 20) > y2) continue;

                        // Otherwise move.
                        x = Math.max(x, x2);
                        overlapping = true;
                    }
                    if (overlapping) continue;
                    break;
                }
            }

            // Add the button.
            ImageButton button = new ImageButton(x, y, 20, 20, BUTTON, btn -> {
                //$ set_screen minecraft 'new AccountScreen(screen)'
                minecraft.gui.setScreen(new AccountScreen(screen));
            }, Component.literal("In-Game Account Switcher"));
            button.setTooltip(Tooltip.create(button.getMessage()));
            button.setTooltipDelay(Duration.ofMillis(250L));
            buttonAdder.accept(button);
        }

        // Add servers button.
        //? if <1.21.10 {
        /*if (IASConfig.serversButton && screen instanceof JoinMultiplayerScreen) {
            // Calculate the position.
            int width = screen.width;
            int height = screen.height;
            Integer x = Expression.parsePosition(IASConfig.serversButtonX, width, height);
            Integer y = Expression.parsePosition(IASConfig.serversButtonY, width, height);

            // Couldn't parse position.
            if (x == null || y == null) {
                // Use default position.
                x = width / 2 + 158;
                y = height - 30;

                // Move out of any overlapping elements.
                for (int i = 0; i < 64; i++) {
                    boolean overlapping = false;
                    for (GuiEventListener child : screen.children()) {
                        // Skip if doesn't have pos.
                        if (!(child instanceof LayoutElement le) || child instanceof AbstractSelectionList<?>) continue;

                        // Skip if not overlapping.
                        int x1 = le.getX() - 4;
                        int y1 = le.getY() - 4;
                        int x2 = x1 + le.getWidth() + 8;
                        int y2 = y1 + le.getHeight() + 8;
                        if (x < x1 || y < y1 || (x + 20) > x2 || (y + 20) > y2) continue;

                        // Otherwise move.
                        x = Math.max(x, x2);
                        overlapping = true;
                    }
                    if (overlapping) continue;
                    break;
                }
            }

            // Add the button.
            ImageButton button = new ImageButton(x, y, 20, 20, BUTTON, btn -> minecraft.setScreen(new AccountScreen(screen)), Component.literal("In-Game Account Switcher"));
            button.setTooltip(Tooltip.create(button.getMessage()));
            button.setTooltipDelay(Duration.ofMillis(250L));
            buttonAdder.accept(button);
        }
        *///?}

        // Add title text.
        if (IASConfig.titleText && MainMenuScreens.isTitleTextScreen(screen)) {
            // Calculate the position.
            int width = screen.width;
            int height = screen.height;
            Integer cx = Expression.parsePosition(IASConfig.titleTextX, width, height);
            Integer cy = Expression.parsePosition(IASConfig.titleTextY, width, height);
            Font font = minecraft.font;
            User user = minecraft.getUser();
            text = Component.translatable("ias.title", user != null ? user.getName() : "(broken by mods)");
            textX = cx == null || cy == null ? (width - font.width(text)) / 2 : switch (IASConfig.titleTextAlign) {
                case LEFT -> cx;
                case CENTER -> cx - font.width(text) / 2;
                case RIGHT -> cx - font.width(text);
            };
            //? >=26.2 {
            textY = cx == null || cy == null ? height / 4 + 178 : cy;
            //?} else {
            /*textY = cx == null || cy == null ? height / 4 + 164 : cy;
            *///?}
        }

        // Add servers text.
        if (IASConfig.serversText && screen instanceof JoinMultiplayerScreen) {
            // Calculate the position.
            int width = screen.width;
            int height = screen.height;
            Integer cx = Expression.parsePosition(IASConfig.serversTextX, width, height);
            Integer cy = Expression.parsePosition(IASConfig.serversTextY, width, height);
            Font font = minecraft.font;
            User user = minecraft.getUser();
            text = Component.translatable("ias.title", user != null ? user.getName() : "(broken by mods)");
            textX = cx == null || cy == null ? (width - font.width(text)) / 2 : switch (IASConfig.serversTextAlign) {
                case LEFT -> cx;
                case CENTER -> cx - font.width(text) / 2;
                case RIGHT -> cx - font.width(text);
            };
            textY = cx == null || cy == null ? 5 : cy;
        }

        // Warn about invalid names.
        //? if >=26.2 {
        ToastManager manager = minecraft.gui.toastManager();
        //?} else {
        /*ToastManager manager = minecraft.getToastManager();
        *///?}
        if (!IASConfig.nickWarns || !(screen instanceof ConnectScreen) || manager.getToast(SystemToast.class, NICK_WARN) != null) return;
        User user = minecraft.getUser();
        // Mods break non-nullness.
        //noinspection ConstantValue
        String name = user != null ? user.getName() : "";
        String key = IUtils.warnKey(name);
        if (key == null) return;

        // Display the toast.
        //? if >=26.2 {
        final SystemToast toast = new SystemToast(NICK_WARN, Component.literal("In-Game Account Switcher"), Component.translatable(key, name));
        //?} else {
        /*final SystemToast toast = SystemToast.multiline(minecraft, NICK_WARN, Component.literal("In-Game Account Switcher"), Component.translatable(key, name));
        *///?}
        manager.addToast(toast);
    }

    /**
     * Called on title screen drawing.
     *
     * @param screen   Target screen
     * @param font     Screen font
     * @param graphics Drawing graphics
     */
    @SuppressWarnings("ChainOfInstanceofChecks") // <- Abstraction for Minecraft is not possible.
    //? if >=26.1 {
    public static void onDraw(Screen screen, Font font, GuiGraphicsExtractor graphics) {
    //?} else
    /*public static void onDraw(Screen screen, Font font, GuiGraphics graphics) {*/
        if (IASConfig.titleText && MainMenuScreens.isTitleTextScreen(screen)) {
            //? if >=26.1 {
            graphics.text(font, text, textX, textY, 0xFF_CC_88_88);
            //?} else
            /*graphics.drawString(font, text, textX, textY, 0xFF_CC_88_88);*/
        }
        if (IASConfig.serversText && screen instanceof JoinMultiplayerScreen) {
            //? if >=26.1 {
            graphics.text(font, text, textX, textY, 0xFF_CC_88_88);
            //?} else
            /*graphics.drawString(font, text, textX, textY, 0xFF_CC_88_88);*/
        }
    }

    /**
     * Logins into the minecraft.
     * Can be called from any thread.
     *
     * @param minecraft Minecraft instance
     * @param data      Login data
     * @return Future for logging in
     */
    public static CompletableFuture<Void> account(Minecraft minecraft, LoginData data) {
        captureLaunchAccount(minecraft);

        // Check if not in-game.
        LOGGER.info("IAS: Received login request: {}", data);
        if (minecraft.player != null || minecraft.level != null || minecraft.getConnection() != null ||
                minecraft.getCameraEntity() != null || minecraft.gameMode != null || minecraft.getSingleplayerServer() != null) {
            return CompletableFuture.failedFuture(new FriendlyException("Changing accounts in world.", "ias.error.world"));
        }

        CompletableFuture<Void> applied = new CompletableFuture<>();

        // Create everything async, because it lags.
        CompletableFuture.runAsync(() -> {
            // Create the user.
            LOGGER.info("IAS: Creating user...");
            // I have no idea what are the OPTIONAL fields and the game
            // works FINE without them, even with chat reporting and parental control, etc.
            // etc., it may be some telemetry, it may be something else. If something is broken by this
            // feel free to submit an issue, if someone knows what this is, feel free to PR a fix,
            // I'm too lazy to fix anything related to telemetry or chat signatures/reports.
            boolean online = data.online();
            //? if >=1.21.10 {
            User user = new User(data.name(), data.uuid(), data.token(), Optional.empty(), Optional.empty());
            //?} else
            /*User user = new User(data.name(), data.uuid(), data.token(), Optional.empty(), Optional.empty(), online ? User.Type.MSA : User.Type.LEGACY);*/

            // Create various services.
            //? if >=1.21.10 {
            //? if >=26.4 {
            MinecraftServicesDiscoveryService service = MinecraftServicesDiscoveryService.create(minecraft.getProxy(), online, net.minecraft.SharedConstants.getCurrentVersion().id());
            //?} elif >=26.3 {
            /*MinecraftServicesDiscoveryService service = MinecraftServicesDiscoveryService.create(minecraft.getProxy(), online);
            *///?} else
            /*YggdrasilAuthenticationService service = online ? new YggdrasilAuthenticationService(minecraft.getProxy()) : YggdrasilAuthenticationService.createOffline(minecraft.getProxy());*/
            Services services = Services.create(service, minecraft.gameDirectory);
            CompletableFuture<ProfileResult> profile = CompletableFuture.completedFuture(online ? services.sessionService().fetchProfile(data.uuid(), true) : null);
            //?} else {
            /*YggdrasilAuthenticationService service = new YggdrasilAuthenticationService(minecraft.getProxy());
            CompletableFuture<ProfileResult> profile = CompletableFuture.completedFuture(online ? minecraft.getMinecraftSessionService().fetchProfile(data.uuid(), true) : null);*/
            //?}
            @SuppressWarnings("CastToIncompatibleInterface") // <- Mixin Accessor.
            MinecraftAccessor accessor = (MinecraftAccessor) minecraft;
            final GameConfig originalConfig = ((MinecraftExtension) minecraft).ias_gameConfig();
            //? if >=1.21.10 {
            final GameConfig config = new GameConfig(new GameConfig.UserData(user, minecraft.getProxy()), originalConfig.display, originalConfig.location, originalConfig.game, originalConfig.quickPlay);
            //?} else {
            /*final GameConfig config = new GameConfig(new GameConfig.UserData(user, originalConfig.user.userProperties, originalConfig.user.profileProperties, minecraft.getProxy()), originalConfig.display, originalConfig.location, originalConfig.game, originalConfig.quickPlay);
            *///?}
            //? if >=26.2 {
            UserApiService apiService = online ? MinecraftAccessor.ias$createUserApiService(service, config) : UserApiService.OFFLINE;
            //?} else {
            /*UserApiService apiService = online ? accessor.ias$createUserApiService(service, config) : UserApiService.OFFLINE;
            *///?}
            UserApiService.UserProperties properties = fetchUserProperties(apiService, online);
            CompletableFuture<UserApiService.UserProperties> propertiesFuture = CompletableFuture.completedFuture(properties);
            //? if >= 26.2 {
            FriendsService friends = service.createFriendsService(data.token());
            RemoteFriendListUpdateHandler friendList = new RemoteFriendListUpdateHandler(friends, minecraft);
            PlayerSocialManager social = new PlayerSocialManager(minecraft, apiService, friends, friendList);
            //?} else {
            /*PlayerSocialManager social = new PlayerSocialManager(minecraft, apiService);
            *///?}
            ClientTelemetryManager telemetry = new ClientTelemetryManager(minecraft, apiService, user);
            ProfileKeyPairManager keyPair = ProfileKeyPairManager.create(apiService, user, minecraft.gameDirectory.toPath());
            ReportingContext reporting = ReportingContext.create(ReportEnvironment.local(), apiService);

            // Schedule to the main thread and only complete once the session is actually live.
            minecraft.execute(() -> {
                try {
                    LOGGER.info("IAS: Flushing user...");
                    swappedUser = user;
                    try {
                        //? if >=1.21.10 {
                        accessor.ias$services(services);
                        //?}
                        accessor.ias$user(user);
                        accessor.ias$profileFuture(profile);
                        accessor.ias$userApiService(apiService);
                        accessor.ias$userPropertiesFuture(propertiesFuture);
                        accessor.ias$playerSocialManager(social);
                        //? if >=26.2 {
                        accessor.ias$remoteFriendListUpdateHandler().close();
                        accessor.ias$remoteFriendListUpdateHandler(friendList);
                        if (social.isFriendListEnabled()) {
                            friendList.start();
                        }
                        //?}
                        accessor.ias$telemetryManager(telemetry);
                        accessor.ias$profileKeyPairManager(keyPair);
                        accessor.ias$reportingContext(reporting);
                    } catch (Throwable accessorError) {
                        LOGGER.warn("IAS: Unable to rewrite Minecraft session fields; getter override will still apply.", accessorError);
                    }
                    refreshTitleText(minecraft);
                    minecraft.updateTitle();
                    LOGGER.info("IAS: Flushed user as {}.", data.name());
                    applied.complete(null);
                } catch (Throwable t) {
                    applied.completeExceptionally(t);
                }
            });
        }, IAS.executor()).exceptionally(t -> {
            LOGGER.error("IAS: Unable to log in: {}.", data, t);
            applied.completeExceptionally(new RuntimeException("Unable to change account to: " + data, t));
            return null;
        });
        return applied;
    }

    /**
     * Session currently forced by IAS, or {@code null} if the launcher session is in use.
     *
     * @return Swapped user
     */
    public static User swappedUser() {
        return swappedUser;
    }

    /**
     * Rebuilds the on-screen IAS username label from the live session.
     *
     * @param minecraft Minecraft instance
     */
    public static void refreshTitleText(Minecraft minecraft) {
        User user = minecraft.getUser();
        text = Component.translatable("ias.title", user != null ? user.getName() : "(broken by mods)");
    }

    private static UserApiService.UserProperties fetchUserProperties(UserApiService apiService, boolean online) {
        if (!online) return UserApiService.OFFLINE_PROPERTIES;
        Throwable last = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                return apiService.fetchProperties();
            } catch (Throwable t) {
                last = t;
                LOGGER.warn("IAS: Unable to fetch online user properties (attempt {}/3).", attempt, t);
                if (attempt < 3) {
                    try {
                        Thread.sleep(500L * attempt);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }
        LOGGER.error("IAS: Unable to fetch online user properties after retries. Falling back to offline properties.", last);
        return UserApiService.OFFLINE_PROPERTIES;
    }

    /**
     * Gets whether there is a launcher account to restore to.
     *
     * @param minecraft Minecraft instance
     * @return {@code true} if a launcher account is captured
     */
    public static boolean hasLaunchAccount(Minecraft minecraft) {
        captureLaunchAccount(minecraft);
        return launchAccount != null;
    }

    /**
     * Gets whether the current account differs from the launcher account.
     *
     * @param minecraft Minecraft instance
     * @return {@code true} if the current account can be restored to the launcher account
     */
    public static boolean canRestoreLaunchAccount(Minecraft minecraft) {
        captureLaunchAccount(minecraft);
        LoginData launch = launchAccount;
        User current = minecraft.getUser();
        return launch != null && current != null && !launch.uuid().equals(current.getProfileId());
    }

    /**
     * Gets the account selected by the launcher when Minecraft started.
     *
     * @param minecraft Minecraft instance
     * @return Launcher account login data, or {@code null} if unavailable
     */
    public static LoginData launchAccount(Minecraft minecraft) {
        captureLaunchAccount(minecraft);
        return launchAccount;
    }

    /**
     * Captures the initial launcher account once.
     *
     * @param minecraft Minecraft instance
     */
    private static void captureLaunchAccount(Minecraft minecraft) {
        if (launchAccount != null) return;
        synchronized (IASMinecraft.class) {
            if (launchAccount != null) return;

            User user = minecraft.getUser();
            if (user == null || user.getName() == null || user.getProfileId() == null || user.getAccessToken() == null) {
                return;
            }

            launchAccount = new LoginData(user.getName(), user.getProfileId(), user.getAccessToken(), null, true);
            LOGGER.info("IAS: Captured launcher account: {}", launchAccount);
        }
    }
}
