package the_fireplace.ias.gui;

import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.locale.I18n;
import ru.vidtu.ias.auth.hypixel.HypixelBanChecker;
import ru.vidtu.ias.auth.hypixel.HypixelBanResult;
import ru.vidtu.ias.config.IASConfig;
import the_fireplace.ias.account.ExtendedAccountData;

import java.io.IOException;
import java.util.ArrayList;

/**
 * Hypixel ban-check progress for 1.8.9.
 * Safe mode skips accounts that would be joined from this IP.
 * From this IP joins them and waits for Continue after each account.
 */
public class GuiHypixelCheck extends Screen {
    private final GuiAccountSelector parent;
    private ButtonWidget safeButton;
    private ButtonWidget directButton;
    private ButtonWidget continueButton;
    private ButtonWidget cancelButton;
    private volatile String status = "";
    private volatile boolean running;
    private volatile boolean paused;
    private volatile boolean cancelled;
    private volatile boolean directOverride;
    private final Object pauseLock = new Object();

    public GuiHypixelCheck(GuiAccountSelector parent) {
        this.parent = parent;
    }

    @Override
    public void init() {
        buttons.clear();
        int centerX = this.width / 2;
        int centerY = this.height / 2;
        safeButton = new ButtonWidget(1, centerX - 100, centerY + 24, 98, 20, I18n.translate("ias.accounts.checkHypixel.confirm.button"));
        directButton = new ButtonWidget(2, centerX + 2, centerY + 24, 98, 20, I18n.translate("ias.accounts.checkHypixel.direct"));
        continueButton = new ButtonWidget(3, centerX - 100, centerY + 48, 98, 20, I18n.translate("ias.hypixel.progress.continue"));
        cancelButton = new ButtonWidget(4, centerX + 2, centerY + 48, 98, 20, I18n.translate("gui.cancel"));
        // A resize recreates the widgets while the worker keeps waiting for Continue,
        // so restore the button from the pause state instead of always hiding it.
        continueButton.visible = paused;
        continueButton.active = paused;
        buttons.add(safeButton);
        buttons.add(directButton);
        buttons.add(continueButton);
        buttons.add(cancelButton);
        if (status.isEmpty()) {
            status = wrapCenter(I18n.translate("ias.accounts.checkHypixel.confirm"), 50);
        }
    }

    private String wrapCenter(String text, int perLine) {
        if (text == null || text.length() <= perLine) {
            return text;
        }
        StringBuilder out = new StringBuilder();
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + perLine, text.length());
            if (end < text.length()) {
                int space = text.lastIndexOf(' ', end);
                if (space > start) {
                    end = space;
                }
            }
            if (out.length() > 0) {
                out.append('\n');
            }
            out.append(text.substring(start, end).trim());
            start = end;
            while (start < text.length() && text.charAt(start) == ' ') {
                start++;
            }
        }
        return out.toString();
    }

    @Override
    protected void buttonClicked(ButtonWidget button) {
        if (!button.active) {
            return;
        }
        if (button.id == 1) {
            start(false);
        } else if (button.id == 2) {
            start(true);
        } else if (button.id == 3) {
            synchronized (pauseLock) {
                paused = false;
                pauseLock.notifyAll();
            }
            continueButton.active = false;
        } else if (button.id == 4) {
            cancelled = true;
            synchronized (pauseLock) {
                paused = false;
                pauseLock.notifyAll();
            }
            minecraft.openScreen(parent);
        }
    }

    private void start(boolean direct) {
        if (running) {
            return;
        }
        IASConfig.load(minecraft.gameDir);
        running = true;
        directOverride = direct;
        cancelled = false;
        safeButton.visible = false;
        directButton.visible = false;
        parent.setHypixelCheckRunning(true);
        setStatus(I18n.translate("ias.hypixel.progress.preparing"));
        final ArrayList<ExtendedAccountData> accounts = parent.accountsForHypixelCheck();
        new Thread(new Runnable() {
            @Override
            public void run() {
                runChecks(accounts);
            }
        }, "IAS-HypixelCheck").start();
    }

    private void runChecks(ArrayList<ExtendedAccountData> accounts) {
        int total = 0;
        for (ExtendedAccountData data : accounts) {
            if (parent.canCheckHypixelAccount(data)) {
                total++;
            }
        }
        int index = 0;
        boolean stopQueue = false;
        for (int i = 0; i < accounts.size(); i++) {
            if (cancelled) {
                break;
            }
            ExtendedAccountData data = accounts.get(i);
            if (!parent.canCheckHypixelAccount(data)) {
                parent.markHypixelNotApplicable(data);
                continue;
            }
            index++;
            String name = parent.hypixelAccountName(data);
            parent.markHypixelChecking(data);
            try {
                HypixelBanResult unsafe = directOverride ? null : HypixelBanChecker.skipIfUnsafe(parent.hypixelAccountUuid(data));
                HypixelBanResult result;
                if (unsafe != null) {
                    setStatus(index + "/" + total + "  " + name + "\n" + (unsafe.errorMessage() == null ? I18n.translate("ias.hypixel.progress.skipped") : unsafe.errorMessage()));
                    result = unsafe;
                } else {
                    setStatus(index + "/" + total + "  " + name + "\n" + I18n.translate("ias.hypixel.progress.auth"));
                    result = parent.resolveAndCheck(data, directOverride);
                }
                if (cancelled) {
                    break;
                }
                parent.applyHypixelResult(data, result);
                stopQueue = result != null && result.networkBan();
                setStatus(index + "/" + total + "  " + name + "\n" + I18n.translate(stopQueue ? "ias.hypixel.progress.stopped" : "ias.hypixel.progress.accountDone"));
                if (stopQueue) {
                    break;
                }
                if (cancelled) {
                    break;
                }
                if (directOverride && index < total) {
                    paused = true;
                    setStatus(I18n.translate("ias.hypixel.progress.paused"));
                    minecraft.executeTask(new Runnable() {
                        @Override
                        public void run() {
                            continueButton.visible = true;
                            continueButton.active = true;
                        }
                    });
                    synchronized (pauseLock) {
                        while (paused && !cancelled) {
                            try {
                                pauseLock.wait(500L);
                            } catch (InterruptedException ignored) {
                                Thread.currentThread().interrupt();
                                cancelled = true;
                                break;
                            }
                        }
                    }
                    minecraft.executeTask(new Runnable() {
                        @Override
                        public void run() {
                            continueButton.active = false;
                        }
                    });
                }
            } catch (Throwable t) {
                parent.applyHypixelResult(data, HypixelBanResult.error(t.getMessage() != null ? t.getMessage() : "Unknown error"));
                setStatus(index + "/" + total + "  " + name + "\n" + (t.getMessage() != null ? t.getMessage() : "Unknown error"));
            }
        }
        running = false;
        parent.setHypixelCheckRunning(false);
        try {
            parent.saveHypixelResults();
        } catch (Throwable ignored) {
        }
        if (!cancelled) {
            setStatus(I18n.translate("ias.hypixel.progress.done"));
            minecraft.executeTask(new Runnable() {
                @Override
                public void run() {
                    continueButton.visible = false;
                    cancelButton.message = I18n.translate("ias.hypixel.progress.close");
                }
            });
        }
    }

    private void setStatus(final String text) {
        status = text;
    }

    @Override
    public void render(int mouseX, int mouseY, float partialTicks) {
        this.renderBackground();
        this.drawCenteredString(textRenderer, I18n.translate("ias.accounts.checkHypixel"), this.width / 2, this.height / 2 - 60, 0xFFFFFF);
        int y = this.height / 2 - 36;
        for (String line : status.split("\n")) {
            this.drawCenteredString(textRenderer, line, this.width / 2, y, 0xFFFFFF);
            y += 12;
        }
        super.render(mouseX, mouseY, partialTicks);
    }

    @Override
    public void removed() {
        cancelled = true;
        synchronized (pauseLock) {
            paused = false;
            pauseLock.notifyAll();
        }
        parent.setHypixelCheckRunning(false);
    }
}
