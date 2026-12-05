package the_fireplace.ias.gui;

import com.github.mrebhan.ingameaccountswitcher.tools.Config;
import com.github.mrebhan.ingameaccountswitcher.tools.alt.AltDatabase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.locale.I18n;
import org.lwjgl.input.Keyboard;
import ru.vidtu.iasfork.profile.ProfileManager;
import the_fireplace.ias.account.ExtendedAccountData;
import the_fireplace.ias.tools.SkinTools;

import java.io.File;
import java.util.List;

/**
 * Screen allowing skin upload and Mojang IGN change for 1.8.9.
 */
public class GuiManageProfile extends Screen {
    private final Screen parent;
    private final ExtendedAccountData account;

    private TextFieldWidget skinPathField;
    private TextFieldWidget nameField;

    private ButtonWidget modelButton;
    private ButtonWidget applySkinButton;
    private ButtonWidget applyNameButton;
    private ButtonWidget browseButton;
    private ButtonWidget backButton;

    private boolean isSlim = false;
    private String skinPath = "";
    private String nameDraft;
    private volatile String status = "";
    private volatile int statusColor = 0xFFFFFF;
    private volatile boolean busy = false;

    public GuiManageProfile(Screen parent, ExtendedAccountData account) {
        this.parent = parent;
        this.account = account;
    }

    @Override
    public void init() {
        Keyboard.enableRepeatEvents(true);
        this.buttons.clear();

        int centerX = this.width / 2;
        int centerY = this.height / 2;

        // Skin change section
        skinPathField = new TextFieldWidget(0, this.textRenderer, centerX - 100, centerY - 65, 145, 20);
        skinPathField.setMaxLength(256);
        skinPathField.setText(this.skinPath);

        this.buttons.add(browseButton = new ButtonWidget(1, centerX + 50, centerY - 65, 50, 20, "Browse..."));
        this.buttons.add(modelButton = new ButtonWidget(2, centerX - 100, centerY - 40, 95, 20, "Model: Classic"));
        this.buttons.add(applySkinButton = new ButtonWidget(3, centerX + 5, centerY - 40, 95, 20, "Apply Skin"));

        // Name change section
        nameField = new TextFieldWidget(4, this.textRenderer, centerX - 100, centerY + 15, 200, 20);
        nameField.setMaxLength(16);
        nameField.setText(this.nameDraft != null ? this.nameDraft : account.alias);

        this.buttons.add(applyNameButton = new ButtonWidget(5, centerX - 100, centerY + 40, 200, 20, "Change Name"));

        // Back button
        this.buttons.add(backButton = new ButtonWidget(6, centerX - 100, centerY + 75, 200, 20, I18n.translate("gui.cancel")));

        updateButtons();
    }

    private void updateButtons() {
        if (browseButton != null) browseButton.active = !busy;
        if (modelButton != null) {
            modelButton.active = !busy;
            modelButton.message = isSlim ? "Model: Slim" : "Model: Classic";
        }
        if (applySkinButton != null) {
            String path = skinPathField != null ? skinPathField.getText().trim() : "";
            applySkinButton.active = !busy && !path.isEmpty();
        }
        if (applyNameButton != null) {
            String name = nameField != null ? nameField.getText().trim() : "";
            applyNameButton.active = !busy && !name.isEmpty() && !name.equalsIgnoreCase(account.alias);
        }
        if (backButton != null) backButton.active = !busy;
    }

    @Override
    public void removed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void tick() {
        if (skinPathField != null) skinPathField.tick();
        if (nameField != null) nameField.tick();
        updateButtons();
    }

    @Override
    protected void keyPressed(char typedChar, int keyCode) {
        if (keyCode == Keyboard.KEY_ESCAPE && !busy) {
            this.minecraft.openScreen(parent);
            return;
        }
        if (skinPathField != null && skinPathField.isFocused()) {
            skinPathField.keyPressed(typedChar, keyCode);
        }
        if (nameField != null && nameField.isFocused()) {
            nameField.keyPressed(typedChar, keyCode);
        }
        updateButtons();
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (skinPathField != null) skinPathField.mouseClicked(mouseX, mouseY, mouseButton);
        if (nameField != null) nameField.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    protected void buttonClicked(ButtonWidget button) {
        if (!button.active || busy) return;

        if (button.id == 1) { // Browse
            browseSkinFile();
        } else if (button.id == 2) { // Toggle model
            isSlim = !isSlim;
            updateButtons();
        } else if (button.id == 3) { // Apply Skin
            applySkin();
        } else if (button.id == 5) { // Apply Name
            applyName();
        } else if (button.id == 6) { // Back
            this.minecraft.openScreen(parent);
        }
    }

    private void browseSkinFile() {
        this.rememberFields();
        final String start = this.skinPath;
        new Thread(() -> {
            try {
                final String path = CookieFileDialogs.pickPngFile("Select Minecraft Skin PNG", start);
                if (path != null) {
                    minecraft.executeTask(() -> this.applySkinPath(path));
                }
            } catch (Throwable t) {
                minecraft.executeTask(() -> this.openSkinBrowser(start));
            }
        }).start();
    }

    private void openSkinBrowser(String start) {
        this.rememberFields();
        this.minecraft.openScreen(new GuiFileBrowser(this, start, "png", false, new GuiFileBrowser.Callback() {
            @Override
            public void onChosen(List<String> paths) {
                if (paths != null && !paths.isEmpty()) {
                    applySkinPath(paths.get(0));
                }
            }
        }));
    }

    private void applySkinPath(String path) {
        if (path == null || path.trim().isEmpty()) {
            return;
        }
        this.skinPath = path;
        if (this.skinPathField != null) {
            this.skinPathField.setText(path);
            this.updateButtons();
        }
    }

    private void rememberFields() {
        if (this.skinPathField != null) {
            this.skinPath = this.skinPathField.getText();
        }
        if (this.nameField != null) {
            this.nameDraft = this.nameField.getText();
        }
    }

    private static final java.util.regex.Pattern MINECRAFT_NAME = java.util.regex.Pattern.compile("[A-Za-z0-9_]{3,16}");

    private void applySkin() {
        final String path = skinPathField.getText().trim();
        if (path.isEmpty()) return;
        final File file = new File(path);
        if (!file.exists()) {
            status = "Selected file does not exist!";
            statusColor = 0xFF5555;
            return;
        }
        if (!path.toLowerCase().endsWith(".png")) {
            status = "Skin must be a .png file!";
            statusColor = 0xFF5555;
            return;
        }

        busy = true;
        status = "Uploading skin to Mojang...";
        statusColor = 0xFFFF55;
        updateButtons();

        new Thread(() -> {
            try {
                String token = ProfileManager.getValidToken(account);
                ProfileManager.uploadSkin(token, file, isSlim ? "slim" : "classic");
                SkinTools.cacheSkin(account.alias, true);
                SkinTools.buildSkin(account.alias);
                status = "Skin uploaded successfully!";
                statusColor = 0x55FF55;
            } catch (Throwable t) {
                status = "Skin upload failed: " + t.getMessage();
                statusColor = 0xFF5555;
            } finally {
                busy = false;
                minecraft.executeTask(this::updateButtons);
            }
        }).start();
    }

    private void applyName() {
        final String newName = nameField.getText().trim();
        if (newName.isEmpty() || newName.equalsIgnoreCase(account.alias)) return;
        if (!MINECRAFT_NAME.matcher(newName).matches()) {
            status = "Invalid name: 3-16 chars, A-Z 0-9 _ only.";
            statusColor = 0xFF5555;
            return;
        }

        busy = true;
        status = "Changing username at Mojang...";
        statusColor = 0xFFFF55;
        updateButtons();

        new Thread(() -> {
            try {
                String token = ProfileManager.getValidToken(account);
                ProfileManager.changeName(token, newName);
                final String oldAlias = account.alias;
                minecraft.executeTask(() -> {
                    // Alias is the display/login key for cookie accounts;
                    // user holds the original encoded name and tokens/UUID were
                    // already refreshed in getValidToken().
                    account.alias = newName;
                    Config.save();
                    SkinTools.cacheSkin(newName, true);
                    if (nameField != null) {
                        nameField.setText(newName);
                    }
                });
                status = "Username changed from " + oldAlias + " to " + newName + "!";
                statusColor = 0x55FF55;
            } catch (Throwable t) {
                status = "Name change failed: " + t.getMessage();
                statusColor = 0xFF5555;
            } finally {
                busy = false;
                minecraft.executeTask(this::updateButtons);
            }
        }).start();
    }

    @Override
    public void render(int mouseX, int mouseY, float partialTicks) {
        this.renderBackground();

        this.drawCenteredString(this.textRenderer, "Profile Manager (" + account.alias + ")", this.width / 2, 12, 0xFFFFFF);

        int centerX = this.width / 2;
        int centerY = this.height / 2;

        this.drawString(this.textRenderer, "Upload Skin (.png):", centerX - 100, centerY - 77, 0xAAAAAA);
        if (skinPathField != null) skinPathField.render();

        this.drawString(this.textRenderer, "Change Minecraft Name:", centerX - 100, centerY + 3, 0xAAAAAA);
        if (nameField != null) nameField.render();

        if (status != null && !status.isEmpty()) {
            // Draw wrapped just above the Back button to avoid overlap on small GUIs.
            java.util.List<String> wrapped = this.textRenderer.split(status, 220);
            int y = centerY + 62 - Math.max(0, wrapped.size() - 1) * 10;
            for (String line : wrapped) {
                this.drawCenteredString(this.textRenderer, line, centerX, y, statusColor);
                y += 10;
            }
        }

        super.render(mouseX, mouseY, partialTicks);
    }
}