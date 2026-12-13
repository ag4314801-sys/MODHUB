package com.modhub.gui;

import com.modhub.ModHubClient;
import com.modhub.api.CurseForgeApi;
import com.modhub.api.ModrinthApi;
import com.modhub.config.ModHubConfig;
import com.modhub.manager.InstalledModsManager;
import com.modhub.manager.ModInstaller;
import com.modhub.model.InstalledModFile;
import com.modhub.model.ModCategory;
import com.modhub.model.ModEntry;
import com.modhub.model.ModSource;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.LiteralText;
import net.minecraft.text.TranslatableText;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

public class ModHubScreen extends Screen {
    private enum Tab {
        BROWSE,
        INSTALLED,
        SETTINGS
    }

    private static final int HEADER_HEIGHT = 54;
    private static final int FOOTER_HEIGHT = 36;
    private static final int BROWSE_ROW_HEIGHT = 44;
    private static final int INSTALLED_ROW_HEIGHT = 34;

    private static final int COLOR_BG_PANEL = 0xCC12161E;
    private static final int COLOR_HEADER_BG = 0xEE181E29;
    private static final int COLOR_FOOTER_BG = 0xEE141922;
    private static final int COLOR_CARD_BG = 0xCC1E2533;
    private static final int COLOR_CARD_HOVER = 0xDD263042;
    private static final int COLOR_BORDER = 0xFF323E54;
    private static final int COLOR_ACCENT_GREEN = 0xFF2EA043;
    private static final int COLOR_ACCENT_GREEN_HOVER = 0xFF3FB950;
    private static final int COLOR_ACCENT_ORANGE = 0xFFD97706;
    private static final int COLOR_ACCENT_RED = 0xFFC93C37;
    private static final int COLOR_ACCENT_RED_HOVER = 0xFFE5534B;
    private static final int COLOR_ACCENT_BLUE = 0xFF2F81F7;
    private static final int COLOR_ACCENT_GRAY = 0xFF4A5568;
    private static final int COLOR_TEXT_PRIMARY = 0xFFF0F6FC;
    private static final int COLOR_TEXT_SECONDARY = 0xFFAAB4C4;
    private static final int COLOR_TEXT_HINT = 0xFFFFD166;

    private final Screen parent;
    private Tab activeTab = Tab.BROWSE;

    // Browse state
    private String searchQuery = "";
    private ModSource selectedSource = ModSource.ALL;
    private ModCategory selectedCategory = ModCategory.ALL;
    private List<ModEntry> browseResults = Collections.emptyList();
    private boolean isSearching = false;
    private int browseScrollOffset = 0;
    private final AtomicInteger searchGeneration = new AtomicInteger(0);
    private boolean initialSearchTriggered = false;

    // Installed state
    private List<InstalledModFile> installedMods = Collections.emptyList();
    private int installedScrollOffset = 0;

    // Widgets
    private TextFieldWidget searchField;
    private TextFieldWidget apiKeyField;
    private ButtonWidget applyExitButton;
    private ButtonWidget installedTabButton;

    // Settings state
    private String settingsFeedback = "";

    public ModHubScreen(Screen parent) {
        super(new TranslatableText("gui.modhub.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        super.init();
        InstalledModsManager manager = ModHubClient.getInstalledModsManager();
        this.installedMods = manager.scanMods();

        int pad = 10;
        int tabY = 26;

        // Top-left tabs
        ButtonWidget browseTabBtn = this.addButton(new ButtonWidget(
                pad, tabY, 72, 20,
                new LiteralText("Browse"),
                btn -> switchTab(Tab.BROWSE)
        ));
        browseTabBtn.active = (activeTab != Tab.BROWSE);

        this.installedTabButton = this.addButton(new ButtonWidget(
                pad + 76, tabY, 96, 20,
                new LiteralText("Installed (" + installedMods.size() + ")"),
                btn -> switchTab(Tab.INSTALLED)
        ));
        this.installedTabButton.active = (activeTab != Tab.INSTALLED);

        ButtonWidget settingsTabBtn = this.addButton(new ButtonWidget(
                pad + 176, tabY, 72, 20,
                new LiteralText("Settings"),
                btn -> switchTab(Tab.SETTINGS)
        ));
        settingsTabBtn.active = (activeTab != Tab.SETTINGS);

        // Top-right Close button
        int closeBtnWidth = 54;
        this.addButton(new ButtonWidget(
                this.width - pad - closeBtnWidth, 6, closeBtnWidth, 20,
                new LiteralText("Close"),
                btn -> this.onClose()
        ));

        // Prominent "Close Game to Apply (N changes)" button
        int applyBtnWidth = Math.min(206, Math.max(150, this.width - 330));
        this.applyExitButton = this.addButton(new ButtonWidget(
                this.width - pad - closeBtnWidth - 6 - applyBtnWidth, 6, applyBtnWidth, 20,
                buildApplyButtonText(),
                btn -> ModHubClient.scheduleCleanExit()
        ));
        this.applyExitButton.visible = ModHubClient.getPendingChanges() > 0;

        if (activeTab == Tab.BROWSE) {
            initBrowseWidgets(pad);
            if (!initialSearchTriggered) {
                initialSearchTriggered = true;
                performSearch();
            }
        } else if (activeTab == Tab.INSTALLED) {
            initInstalledWidgets(pad);
        } else if (activeTab == Tab.SETTINGS) {
            initSettingsWidgets(pad);
        }
    }

    private void initBrowseWidgets(int pad) {
        int barY = HEADER_HEIGHT + 6;
        int searchBtnW = 58;
        int sourceBtnW = 104;
        int catBtnW = 114;
        int fieldW = Math.max(90, this.width - pad * 2 - searchBtnW - sourceBtnW - catBtnW - 18);

        this.searchField = new TextFieldWidget(
                this.textRenderer,
                pad, barY, fieldW, 20,
                new LiteralText("Search mods")
        );
        this.searchField.setMaxLength(120);
        this.searchField.setText(this.searchQuery);
        this.searchField.setSuggestion(this.searchQuery.isEmpty() ? "Search 1.16.5 Fabric mods..." : "");
        this.searchField.setChangedListener(text -> {
            this.searchQuery = text;
            this.searchField.setSuggestion(text.isEmpty() ? "Search 1.16.5 Fabric mods..." : "");
        });
        this.addChild(this.searchField);

        int x = pad + fieldW + 6;
        this.addButton(new ButtonWidget(
                x, barY, searchBtnW, 20,
                new LiteralText("Search"),
                btn -> performSearch()
        ));

        x += searchBtnW + 6;
        this.addButton(new ButtonWidget(
                x, barY, sourceBtnW, 20,
                new LiteralText("Src: " + selectedSource.getLabel()),
                btn -> {
                    selectedSource = selectedSource.next();
                    btn.setMessage(new LiteralText("Src: " + selectedSource.getLabel()));
                    performSearch();
                }
        ));

        x += sourceBtnW + 6;
        this.addButton(new ButtonWidget(
                x, barY, catBtnW, 20,
                new LiteralText("Cat: " + selectedCategory.getLabel()),
                btn -> {
                    selectedCategory = selectedCategory.next();
                    btn.setMessage(new LiteralText("Cat: " + selectedCategory.getLabel()));
                    performSearch();
                }
        ));
    }

    private void initInstalledWidgets(int pad) {
        int barY = HEADER_HEIGHT + 6;
        this.addButton(new ButtonWidget(
                pad, barY, 96, 20,
                new LiteralText("Refresh List"),
                btn -> {
                    this.installedMods = ModHubClient.getInstalledModsManager().scanMods();
                    updateHeaderCounters();
                    ModHubClient.getModInstaller().setStatusMessage(
                            "Scanned /mods: " + installedMods.size() + " mod file(s) found."
                    );
                }
        ));
    }

    private void initSettingsWidgets(int pad) {
        ModHubConfig config = ModHubClient.getConfig();
        int contentX = pad + 12;
        int y = HEADER_HEIGHT + 34;
        int fieldW = Math.min(340, this.width - pad * 2 - 140);

        this.apiKeyField = new TextFieldWidget(
                this.textRenderer,
                contentX, y, fieldW, 20,
                new LiteralText("CurseForge API Key")
        );
        this.apiKeyField.setMaxLength(256);
        this.apiKeyField.setText(config.getTrimmedCurseForgeApiKey());
        this.apiKeyField.setSuggestion(config.hasCurseForgeApiKey() ? "" : "Paste CurseForge API key...");
        this.apiKeyField.setChangedListener(text ->
                this.apiKeyField.setSuggestion(text.trim().isEmpty() ? "Paste CurseForge API key..." : "")
        );
        this.addChild(this.apiKeyField);

        this.addButton(new ButtonWidget(
                contentX + fieldW + 8, y, 64, 20,
                new LiteralText("Save"),
                btn -> {
                    config.curseForgeApiKey = this.apiKeyField.getText().trim();
                    config.save();
                    this.settingsFeedback = config.hasCurseForgeApiKey()
                            ? "Saved CurseForge API key to config/modhub.json."
                            : "Cleared CurseForge API key (Modrinth-only mode).";
                    ModHubClient.getModInstaller().setStatusMessage(this.settingsFeedback);
                }
        ));

        this.addButton(new ButtonWidget(
                contentX + fieldW + 76, y, 52, 20,
                new LiteralText("Clear"),
                btn -> {
                    this.apiKeyField.setText("");
                    config.curseForgeApiKey = "";
                    config.save();
                    this.settingsFeedback = "Cleared CurseForge API key.";
                    ModHubClient.getModInstaller().setStatusMessage(this.settingsFeedback);
                }
        ));

        int depY = y + 44;
        this.addButton(new ButtonWidget(
                contentX, depY, 220, 20,
                new LiteralText("Auto-Download Dependencies: " + (config.autoDownloadDependencies ? "ON" : "OFF")),
                btn -> {
                    config.autoDownloadDependencies = !config.autoDownloadDependencies;
                    config.save();
                    btn.setMessage(new LiteralText(
                            "Auto-Download Dependencies: " + (config.autoDownloadDependencies ? "ON" : "OFF")
                    ));
                    this.settingsFeedback = "Saved dependency preference.";
                }
        ));
    }

    private void switchTab(Tab target) {
        if (this.activeTab == target) {
            return;
        }
        this.activeTab = target;
        if (this.client != null) {
            this.init(this.client, this.width, this.height);
        }
    }

    private void performSearch() {
        final int gen = searchGeneration.incrementAndGet();
        final String query = this.searchQuery == null ? "" : this.searchQuery.trim();
        final ModSource source = this.selectedSource;
        final ModCategory category = this.selectedCategory;
        final ModHubConfig config = ModHubClient.getConfig();
        final int limit = config.maxResultsPerSource;
        final String cfKey = config.getTrimmedCurseForgeApiKey();

        this.isSearching = true;
        this.browseScrollOffset = 0;
        ModHubClient.getModInstaller().setStatusMessage("Searching 1.16.5 Fabric mods...");

        CompletableFuture.supplyAsync(() -> {
            List<ModEntry> combined = new ArrayList<ModEntry>();
            List<String> errors = new ArrayList<String>();

            if (source == ModSource.ALL || source == ModSource.MODRINTH) {
                try {
                    combined.addAll(ModrinthApi.searchMods(query, category, limit));
                } catch (Exception e) {
                    ModHubClient.LOGGER.warn("Modrinth search failed", e);
                    errors.add("Modrinth: " + e.getMessage());
                }
            }

            if ((source == ModSource.ALL || source == ModSource.CURSEFORGE) && !cfKey.isEmpty()) {
                try {
                    combined.addAll(CurseForgeApi.searchMods(query, category, limit, cfKey));
                } catch (Exception e) {
                    ModHubClient.LOGGER.warn("CurseForge search failed", e);
                    errors.add("CurseForge: " + e.getMessage());
                }
            }

            if (source == ModSource.ALL && combined.size() > 1) {
                Collections.sort(combined, new Comparator<ModEntry>() {
                    @Override
                    public int compare(ModEntry a, ModEntry b) {
                        return Long.compare(b.getDownloads(), a.getDownloads());
                    }
                });
            }

            return new SearchOutcome(combined, errors);
        }).thenAccept(outcome -> {
            if (this.client != null) {
                this.client.execute(() -> {
                    if (gen != searchGeneration.get()) {
                        return;
                    }
                    this.isSearching = false;
                    this.browseResults = outcome.results;
                    this.browseScrollOffset = 0;

                    if (!outcome.errors.isEmpty() && outcome.results.isEmpty()) {
                        ModHubClient.getModInstaller().setStatusMessage("Search error: " + outcome.errors.get(0));
                    } else if (source == ModSource.CURSEFORGE && cfKey.isEmpty()) {
                        ModHubClient.getModInstaller().setStatusMessage(
                                "Add a free CurseForge API key in Settings to browse CurseForge."
                        );
                    } else {
                        ModHubClient.getModInstaller().setStatusMessage(
                                "Found " + outcome.results.size() + " mod(s) for 1.16.5 Fabric."
                        );
                    }
                });
            }
        });
    }

    @Override
    public void tick() {
        super.tick();
        if (this.searchField != null) {
            this.searchField.tick();
        }
        if (this.apiKeyField != null) {
            this.apiKeyField.tick();
        }
        updateHeaderCounters();
    }

    private void updateHeaderCounters() {
        int changes = ModHubClient.getPendingChanges();
        if (this.applyExitButton != null) {
            this.applyExitButton.visible = changes > 0;
            this.applyExitButton.setMessage(buildApplyButtonText());
        }
        if (this.installedTabButton != null) {
            this.installedTabButton.setMessage(new LiteralText("Installed (" + installedMods.size() + ")"));
        }
    }

    private LiteralText buildApplyButtonText() {
        int changes = ModHubClient.getPendingChanges();
        return new LiteralText("Close Game to Apply (" + changes + (changes == 1 ? " change)" : " changes)"));
    }

    @Override
    public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        this.renderBackground(matrices);

        // Main backdrop
        DrawableHelper.fill(matrices, 0, 0, this.width, this.height, COLOR_BG_PANEL);

        // Header bar
        DrawableHelper.fill(matrices, 0, 0, this.width, HEADER_HEIGHT, COLOR_HEADER_BG);
        DrawableHelper.fill(matrices, 0, HEADER_HEIGHT - 1, this.width, HEADER_HEIGHT, COLOR_BORDER);
        this.textRenderer.drawWithShadow(matrices, "ModHub", 10, 9, COLOR_TEXT_PRIMARY);
        this.textRenderer.drawWithShadow(matrices, "1.16.5 Fabric", 58, 9, COLOR_ACCENT_BLUE);

        // Highlight ring behind the "Close Game to Apply" button when changes are pending
        if (this.applyExitButton != null && this.applyExitButton.visible) {
            DrawableHelper.fill(
                    matrices,
                    this.applyExitButton.x - 2,
                    this.applyExitButton.y - 2,
                    this.applyExitButton.x + this.applyExitButton.getWidth() + 2,
                    this.applyExitButton.y + this.applyExitButton.getHeight() + 2,
                    COLOR_ACCENT_GREEN
            );
        }

        if (activeTab == Tab.BROWSE) {
            renderBrowseTab(matrices, mouseX, mouseY, delta);
        } else if (activeTab == Tab.INSTALLED) {
            renderInstalledTab(matrices, mouseX, mouseY);
        } else if (activeTab == Tab.SETTINGS) {
            renderSettingsTab(matrices, mouseX, mouseY, delta);
        }

        renderFooter(matrices);

        super.render(matrices, mouseX, mouseY, delta);
    }

    private void renderBrowseTab(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        if (this.searchField != null) {
            this.searchField.render(matrices, mouseX, mouseY, delta);
        }

        int pad = 10;
        boolean showCfHint = !ModHubClient.getConfig().hasCurseForgeApiKey()
                && (selectedSource == ModSource.ALL || selectedSource == ModSource.CURSEFORGE);

        int listTop = HEADER_HEIGHT + 32;
        if (showCfHint) {
            DrawableHelper.fill(matrices, pad, listTop, this.width - pad, listTop + 16, 0xCC2A2315);
            DrawableHelper.fill(matrices, pad, listTop, pad + 3, listTop + 16, COLOR_ACCENT_ORANGE);
            String hint = this.textRenderer.trimToWidth(
                    "CurseForge API key not set — showing Modrinth results. Add a free key in Settings to enable CurseForge.",
                    this.width - pad * 2 - 12
            );
            this.textRenderer.drawWithShadow(matrices, hint, pad + 8, listTop + 4, COLOR_TEXT_HINT);
            listTop += 20;
        }

        int listBottom = this.height - FOOTER_HEIGHT - 6;
        DrawableHelper.fill(matrices, pad, listTop, this.width - pad, listBottom, 0x880D1117);

        if (isSearching) {
            this.textRenderer.drawWithShadow(matrices, "Searching Modrinth & CurseForge...", pad + 12, listTop + 16, COLOR_TEXT_SECONDARY);
            return;
        }

        if (browseResults.isEmpty()) {
            String emptyMsg = (selectedSource == ModSource.CURSEFORGE && !ModHubClient.getConfig().hasCurseForgeApiKey())
                    ? "CurseForge requires a free API key. Open the Settings tab to paste yours, or switch Src to All/Modrinth."
                    : "No matching 1.16.5 Fabric mods found. Try a different search or filter.";
            this.textRenderer.drawWithShadow(
                    matrices,
                    this.textRenderer.trimToWidth(emptyMsg, this.width - pad * 2 - 20),
                    pad + 12, listTop + 16, COLOR_TEXT_SECONDARY
            );
            return;
        }

        int visibleRows = Math.max(1, (listBottom - listTop - 4) / BROWSE_ROW_HEIGHT);
        int maxScroll = Math.max(0, browseResults.size() - visibleRows);
        if (browseScrollOffset > maxScroll) {
            browseScrollOffset = maxScroll;
        }

        ModInstaller installer = ModHubClient.getModInstaller();
        int rowX1 = pad + 4;
        int rowX2 = this.width - pad - 10;

        for (int i = 0; i < visibleRows; i++) {
            int idx = browseScrollOffset + i;
            if (idx >= browseResults.size()) {
                break;
            }
            ModEntry entry = browseResults.get(idx);
            int y1 = listTop + 3 + i * BROWSE_ROW_HEIGHT;
            int y2 = y1 + BROWSE_ROW_HEIGHT - 4;

            boolean hovered = mouseX >= rowX1 && mouseX <= rowX2 && mouseY >= y1 && mouseY <= y2;
            DrawableHelper.fill(matrices, rowX1, y1, rowX2, y2, hovered ? COLOR_CARD_HOVER : COLOR_CARD_BG);
            DrawableHelper.fill(matrices, rowX1, y2 - 1, rowX2, y2, COLOR_BORDER);

            // Source badge
            boolean isMr = entry.getSource() == ModSource.MODRINTH;
            int badgeColor = isMr ? COLOR_ACCENT_GREEN : COLOR_ACCENT_ORANGE;
            String badgeText = isMr ? "MR" : "CF";
            DrawableHelper.fill(matrices, rowX1 + 6, y1 + 6, rowX1 + 28, y1 + 18, badgeColor);
            this.textRenderer.drawWithShadow(matrices, badgeText, rowX1 + 11, y1 + 8, COLOR_TEXT_PRIMARY);

            // Action button bounds
            int btnW = 72;
            int btnH = 20;
            int btnX1 = rowX2 - btnW - 8;
            int btnY1 = y1 + (BROWSE_ROW_HEIGHT - 4 - btnH) / 2;
            int btnX2 = btnX1 + btnW;
            int btnY2 = btnY1 + btnH;

            int textMaxW = Math.max(60, btnX1 - (rowX1 + 36) - 8);
            String titleLine = entry.getTitle() + "  by " + entry.getAuthor() + "  (" + entry.getFormattedDownloads() + " DL)";
            this.textRenderer.drawWithShadow(
                    matrices,
                    this.textRenderer.trimToWidth(titleLine, textMaxW),
                    rowX1 + 34, y1 + 7, COLOR_TEXT_PRIMARY
            );

            String descLine = this.textRenderer.trimToWidth(entry.getDescription(), textMaxW);
            this.textRenderer.drawWithShadow(matrices, descLine, rowX1 + 34, y1 + 22, COLOR_TEXT_SECONDARY);

            // Render Install / Installing / Installed button
            boolean installing = installer.isInstalling(entry);
            boolean installed = !installing && installer.isLikelyInstalled(entry);
            boolean btnHover = mouseX >= btnX1 && mouseX <= btnX2 && mouseY >= btnY1 && mouseY <= btnY2;

            int btnColor;
            String btnLabel;
            if (installing) {
                btnColor = COLOR_ACCENT_BLUE;
                btnLabel = "Installing";
            } else if (installed) {
                btnColor = COLOR_ACCENT_GRAY;
                btnLabel = "Installed";
            } else {
                btnColor = btnHover ? COLOR_ACCENT_GREEN_HOVER : COLOR_ACCENT_GREEN;
                btnLabel = "Install";
            }

            DrawableHelper.fill(matrices, btnX1, btnY1, btnX2, btnY2, btnColor);
            int labelW = this.textRenderer.getWidth(btnLabel);
            this.textRenderer.drawWithShadow(
                    matrices, btnLabel,
                    btnX1 + (btnW - labelW) / 2.0f,
                    btnY1 + 6,
                    COLOR_TEXT_PRIMARY
            );
        }

        renderScrollbar(matrices, this.width - pad - 6, listTop + 3, listBottom - 3, browseResults.size(), visibleRows, browseScrollOffset);
    }

    private void renderInstalledTab(MatrixStack matrices, int mouseX, int mouseY) {
        int pad = 10;
        int listTop = HEADER_HEIGHT + 32;
        int listBottom = this.height - FOOTER_HEIGHT - 6;

        String pathInfo = "Folder: " + ModHubClient.getInstalledModsManager().getModsDir().toAbsolutePath();
        this.textRenderer.drawWithShadow(
                matrices,
                this.textRenderer.trimToWidth(pathInfo, this.width - pad * 2 - 110),
                pad + 104, HEADER_HEIGHT + 12, COLOR_TEXT_SECONDARY
        );

        DrawableHelper.fill(matrices, pad, listTop, this.width - pad, listBottom, 0x880D1117);

        if (installedMods.isEmpty()) {
            this.textRenderer.drawWithShadow(matrices, "No .jar or .jar.disabled files found in /mods.", pad + 12, listTop + 16, COLOR_TEXT_SECONDARY);
            return;
        }

        int visibleRows = Math.max(1, (listBottom - listTop - 4) / INSTALLED_ROW_HEIGHT);
        int maxScroll = Math.max(0, installedMods.size() - visibleRows);
        if (installedScrollOffset > maxScroll) {
            installedScrollOffset = maxScroll;
        }

        int rowX1 = pad + 4;
        int rowX2 = this.width - pad - 10;

        for (int i = 0; i < visibleRows; i++) {
            int idx = installedScrollOffset + i;
            if (idx >= installedMods.size()) {
                break;
            }
            InstalledModFile mod = installedMods.get(idx);
            int y1 = listTop + 3 + i * INSTALLED_ROW_HEIGHT;
            int y2 = y1 + INSTALLED_ROW_HEIGHT - 4;

            boolean hovered = mouseX >= rowX1 && mouseX <= rowX2 && mouseY >= y1 && mouseY <= y2;
            DrawableHelper.fill(matrices, rowX1, y1, rowX2, y2, hovered ? COLOR_CARD_HOVER : COLOR_CARD_BG);
            DrawableHelper.fill(matrices, rowX1, y1, rowX1 + 3, y2, mod.isEnabled() ? COLOR_ACCENT_GREEN : COLOR_ACCENT_GRAY);

            // Delete & ON/OFF button bounds
            int delW = 54;
            int toggleW = 46;
            int btnH = 18;
            int btnY1 = y1 + (INSTALLED_ROW_HEIGHT - 4 - btnH) / 2;
            int btnY2 = btnY1 + btnH;

            int delX2 = rowX2 - 8;
            int delX1 = delX2 - delW;
            int togX2 = delX1 - 6;
            int togX1 = togX2 - toggleW;

            int textMaxW = Math.max(60, togX1 - (rowX1 + 12) - 8);
            String title = mod.getDisplayName() + (mod.getVersion().isEmpty() ? "" : " v" + mod.getVersion());
            this.textRenderer.drawWithShadow(
                    matrices,
                    this.textRenderer.trimToWidth(title, textMaxW),
                    rowX1 + 10, y1 + 5,
                    mod.isEnabled() ? COLOR_TEXT_PRIMARY : COLOR_TEXT_SECONDARY
            );

            String sub = mod.getFileName() + " (" + mod.getFormattedSize() + ")";
            this.textRenderer.drawWithShadow(
                    matrices,
                    this.textRenderer.trimToWidth(sub, textMaxW),
                    rowX1 + 10, y1 + 17, COLOR_TEXT_SECONDARY
            );

            // ON/OFF toggle button
            boolean togHover = mouseX >= togX1 && mouseX <= togX2 && mouseY >= btnY1 && mouseY <= btnY2;
            int togColor = mod.isEnabled()
                    ? (togHover ? COLOR_ACCENT_GREEN_HOVER : COLOR_ACCENT_GREEN)
                    : (togHover ? 0xFF606D82 : COLOR_ACCENT_GRAY);
            String togLabel = mod.isEnabled() ? "ON" : "OFF";
            DrawableHelper.fill(matrices, togX1, btnY1, togX2, btnY2, togColor);
            this.textRenderer.drawWithShadow(
                    matrices, togLabel,
                    togX1 + (toggleW - this.textRenderer.getWidth(togLabel)) / 2.0f,
                    btnY1 + 5, COLOR_TEXT_PRIMARY
            );

            // Delete button
            boolean delHover = mouseX >= delX1 && mouseX <= delX2 && mouseY >= btnY1 && mouseY <= btnY2;
            DrawableHelper.fill(matrices, delX1, btnY1, delX2, btnY2, delHover ? COLOR_ACCENT_RED_HOVER : COLOR_ACCENT_RED);
            String delLabel = "Delete";
            this.textRenderer.drawWithShadow(
                    matrices, delLabel,
                    delX1 + (delW - this.textRenderer.getWidth(delLabel)) / 2.0f,
                    btnY1 + 5, COLOR_TEXT_PRIMARY
            );
        }

        renderScrollbar(matrices, this.width - pad - 6, listTop + 3, listBottom - 3, installedMods.size(), visibleRows, installedScrollOffset);
    }

    private void renderSettingsTab(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        int pad = 10;
        int panelTop = HEADER_HEIGHT + 8;
        int panelBottom = this.height - FOOTER_HEIGHT - 8;
        DrawableHelper.fill(matrices, pad, panelTop, this.width - pad, panelBottom, 0xAA0D1117);

        int contentX = pad + 12;
        this.textRenderer.drawWithShadow(matrices, "CurseForge Core API v1 Key (stored in config/modhub.json):", contentX, HEADER_HEIGHT + 20, COLOR_TEXT_PRIMARY);

        if (this.apiKeyField != null) {
            this.apiKeyField.render(matrices, mouseX, mouseY, delta);
        }

        int infoY = HEADER_HEIGHT + 60;
        this.textRenderer.drawWithShadow(
                matrices,
                "Leave blank to browse Modrinth only. Get a free API key at console.curseforge.com.",
                contentX, infoY, COLOR_TEXT_SECONDARY
        );

        int pathY = HEADER_HEIGHT + 112;
        this.textRenderer.drawWithShadow(
                matrices,
                this.textRenderer.trimToWidth("Mods Directory: " + ModHubClient.getInstalledModsManager().getModsDir().toAbsolutePath(), this.width - pad * 2 - 24),
                contentX, pathY, COLOR_TEXT_SECONDARY
        );
        this.textRenderer.drawWithShadow(
                matrices,
                this.textRenderer.trimToWidth("Config File: " + ModHubConfig.getConfigPath().toAbsolutePath(), this.width - pad * 2 - 24),
                contentX, pathY + 14, COLOR_TEXT_SECONDARY
        );

        if (!settingsFeedback.isEmpty()) {
            this.textRenderer.drawWithShadow(matrices, settingsFeedback, contentX, pathY + 36, COLOR_ACCENT_GREEN_HOVER);
        }
    }

    private void renderFooter(MatrixStack matrices) {
        int footerTop = this.height - FOOTER_HEIGHT;
        DrawableHelper.fill(matrices, 0, footerTop, this.width, this.height, COLOR_FOOTER_BG);
        DrawableHelper.fill(matrices, 0, footerTop, this.width, footerTop + 1, COLOR_BORDER);

        ModInstaller installer = ModHubClient.getModInstaller();
        String status = installer.getStatusMessage();
        this.textRenderer.drawWithShadow(
                matrices,
                this.textRenderer.trimToWidth(status, this.width - 20),
                10, footerTop + 7, COLOR_TEXT_PRIMARY
        );

        // Live progress bar
        int barX1 = 10;
        int barX2 = this.width - 10;
        int barY1 = footerTop + 21;
        int barY2 = footerTop + 29;
        DrawableHelper.fill(matrices, barX1, barY1, barX2, barY2, 0xFF222938);

        if (installer.isBusy() || installer.getProgress() > 0.0f) {
            float pct = Math.max(0.0f, Math.min(1.0f, installer.getProgress()));
            int fillX2 = barX1 + Math.round((barX2 - barX1) * pct);
            DrawableHelper.fill(matrices, barX1, barY1, fillX2, barY2, COLOR_ACCENT_GREEN);
        }
    }

    private void renderScrollbar(MatrixStack matrices, int x, int y1, int y2, int totalItems, int visibleRows, int scrollOffset) {
        if (totalItems <= visibleRows) {
            return;
        }
        int trackH = Math.max(10, y2 - y1);
        DrawableHelper.fill(matrices, x, y1, x + 4, y2, 0x66222938);
        int thumbH = Math.max(16, (int) ((float) visibleRows / (float) totalItems * trackH));
        int maxOffset = Math.max(1, totalItems - visibleRows);
        int thumbY = y1 + (int) ((float) scrollOffset / (float) maxOffset * (trackH - thumbH));
        DrawableHelper.fill(matrices, x, thumbY, x + 4, thumbY + thumbH, COLOR_ACCENT_BLUE);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (activeTab == Tab.BROWSE && handleBrowseRowClick(mouseX, mouseY)) {
                return true;
            }
            if (activeTab == Tab.INSTALLED && handleInstalledRowClick(mouseX, mouseY)) {
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private boolean handleBrowseRowClick(double mouseX, double mouseY) {
        int pad = 10;
        boolean showCfHint = !ModHubClient.getConfig().hasCurseForgeApiKey()
                && (selectedSource == ModSource.ALL || selectedSource == ModSource.CURSEFORGE);
        int listTop = HEADER_HEIGHT + 32 + (showCfHint ? 20 : 0);
        int listBottom = this.height - FOOTER_HEIGHT - 6;

        if (mouseY < listTop || mouseY > listBottom || browseResults.isEmpty()) {
            return false;
        }

        int visibleRows = Math.max(1, (listBottom - listTop - 4) / BROWSE_ROW_HEIGHT);
        int rowX2 = this.width - pad - 10;
        ModInstaller installer = ModHubClient.getModInstaller();

        for (int i = 0; i < visibleRows; i++) {
            int idx = browseScrollOffset + i;
            if (idx >= browseResults.size()) {
                break;
            }
            int y1 = listTop + 3 + i * BROWSE_ROW_HEIGHT;
            int btnW = 72;
            int btnH = 20;
            int btnX1 = rowX2 - btnW - 8;
            int btnY1 = y1 + (BROWSE_ROW_HEIGHT - 4 - btnH) / 2;
            int btnX2 = btnX1 + btnW;
            int btnY2 = btnY1 + btnH;

            if (mouseX >= btnX1 && mouseX <= btnX2 && mouseY >= btnY1 && mouseY <= btnY2) {
                ModEntry entry = browseResults.get(idx);
                if (!installer.isInstalling(entry)) {
                    installer.installModAsync(entry).thenRun(() -> {
                        if (this.client != null) {
                            this.client.execute(() -> {
                                this.installedMods = ModHubClient.getInstalledModsManager().getCachedMods();
                                updateHeaderCounters();
                            });
                        }
                    });
                }
                return true;
            }
        }
        return false;
    }

    private boolean handleInstalledRowClick(double mouseX, double mouseY) {
        int pad = 10;
        int listTop = HEADER_HEIGHT + 32;
        int listBottom = this.height - FOOTER_HEIGHT - 6;

        if (mouseY < listTop || mouseY > listBottom || installedMods.isEmpty()) {
            return false;
        }

        int visibleRows = Math.max(1, (listBottom - listTop - 4) / INSTALLED_ROW_HEIGHT);
        int rowX2 = this.width - pad - 10;
        InstalledModsManager manager = ModHubClient.getInstalledModsManager();

        for (int i = 0; i < visibleRows; i++) {
            int idx = installedScrollOffset + i;
            if (idx >= installedMods.size()) {
                break;
            }
            int y1 = listTop + 3 + i * INSTALLED_ROW_HEIGHT;
            int delW = 54;
            int toggleW = 46;
            int btnH = 18;
            int btnY1 = y1 + (INSTALLED_ROW_HEIGHT - 4 - btnH) / 2;
            int btnY2 = btnY1 + btnH;

            int delX2 = rowX2 - 8;
            int delX1 = delX2 - delW;
            int togX2 = delX1 - 6;
            int togX1 = togX2 - toggleW;

            InstalledModFile mod = installedMods.get(idx);

            if (mouseX >= togX1 && mouseX <= togX2 && mouseY >= btnY1 && mouseY <= btnY2) {
                String error = manager.toggleMod(mod);
                this.installedMods = manager.getCachedMods();
                updateHeaderCounters();
                if (error != null) {
                    ModHubClient.getModInstaller().setStatusMessage(error);
                } else {
                    ModHubClient.getModInstaller().setStatusMessage(
                            (mod.isEnabled() ? "Disabled " : "Enabled ") + mod.getDisplayName() + ". Close game to apply."
                    );
                }
                return true;
            }

            if (mouseX >= delX1 && mouseX <= delX2 && mouseY >= btnY1 && mouseY <= btnY2) {
                String error = manager.deleteMod(mod);
                this.installedMods = manager.getCachedMods();
                updateHeaderCounters();
                if (error != null) {
                    ModHubClient.getModInstaller().setStatusMessage(error);
                } else {
                    ModHubClient.getModInstaller().setStatusMessage(
                            "Deleted " + mod.getFileName() + ". Close game to apply."
                    );
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        int delta = amount > 0 ? -1 : 1;
        if (activeTab == Tab.BROWSE) {
            int listBottom = this.height - FOOTER_HEIGHT - 6;
            boolean showCfHint = !ModHubClient.getConfig().hasCurseForgeApiKey()
                    && (selectedSource == ModSource.ALL || selectedSource == ModSource.CURSEFORGE);
            int listTop = HEADER_HEIGHT + 32 + (showCfHint ? 20 : 0);
            int visibleRows = Math.max(1, (listBottom - listTop - 4) / BROWSE_ROW_HEIGHT);
            int maxScroll = Math.max(0, browseResults.size() - visibleRows);
            browseScrollOffset = Math.max(0, Math.min(maxScroll, browseScrollOffset + delta));
            return true;
        }
        if (activeTab == Tab.INSTALLED) {
            int listTop = HEADER_HEIGHT + 32;
            int listBottom = this.height - FOOTER_HEIGHT - 6;
            int visibleRows = Math.max(1, (listBottom - listTop - 4) / INSTALLED_ROW_HEIGHT);
            int maxScroll = Math.max(0, installedMods.size() - visibleRows);
            installedScrollOffset = Math.max(0, Math.min(maxScroll, installedScrollOffset + delta));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, amount);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (activeTab == Tab.BROWSE && this.searchField != null && this.searchField.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                performSearch();
                return true;
            }
            if (keyCode != GLFW.GLFW_KEY_ESCAPE && this.searchField.keyPressed(keyCode, scanCode, modifiers)) {
                return true;
            }
        }
        if (activeTab == Tab.SETTINGS && this.apiKeyField != null && this.apiKeyField.isFocused()) {
            if (keyCode != GLFW.GLFW_KEY_ESCAPE && this.apiKeyField.keyPressed(keyCode, scanCode, modifiers)) {
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char chr, int keyCode) {
        if (activeTab == Tab.BROWSE && this.searchField != null && this.searchField.isFocused()) {
            return this.searchField.charTyped(chr, keyCode);
        }
        if (activeTab == Tab.SETTINGS && this.apiKeyField != null && this.apiKeyField.isFocused()) {
            return this.apiKeyField.charTyped(chr, keyCode);
        }
        return super.charTyped(chr, keyCode);
    }

    @Override
    public void onClose() {
        if (this.client != null) {
            this.client.openScreen(this.parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }

    private static final class SearchOutcome {
        final List<ModEntry> results;
        final List<String> errors;

        SearchOutcome(List<ModEntry> results, List<String> errors) {
            this.results = results;
            this.errors = errors;
        }
    }
}
