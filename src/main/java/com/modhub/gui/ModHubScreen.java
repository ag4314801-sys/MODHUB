package com.modhub.gui;

import com.mojang.blaze3d.systems.RenderSystem;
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
import com.modhub.util.PlatformDetector;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.LiteralText;
import net.minecraft.text.TranslatableText;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

public class ModHubScreen extends Screen {
    private enum Tab {
        BROWSE,
        INSTALLED,
        SETTINGS
    }

    // Dark-Glassmorphic Palette
    private static final int COLOR_BACKDROP = 0xE60B0F19;
    private static final int COLOR_SHELL_BG = 0xEE111827;
    private static final int COLOR_SIDEBAR_BG = 0xF20D1321;
    private static final int COLOR_CARD_BG = 0xDD151E2E;
    private static final int COLOR_CARD_HOVER = 0xEE1B273C;
    private static final int COLOR_ICON_WELL = 0xFF0A0F1A;
    private static final int COLOR_BORDER = 0xFF1F2937;
    private static final int COLOR_BORDER_HOVER = 0xFF38BDF8;
    private static final int COLOR_CYAN = 0xFF06B6D4;
    private static final int COLOR_INDIGO = 0xFF6366F1;
    private static final int COLOR_EMERALD = 0xFF10B981;
    private static final int COLOR_EMERALD_DARK = 0xFF059669;
    private static final int COLOR_AMBER = 0xFFF59E0B;
    private static final int COLOR_CRIMSON = 0xFFDC2626;
    private static final int COLOR_SLATE_MUTED = 0xFF374151;
    private static final int COLOR_TEXT_PRIMARY = 0xFFF8FAFC;
    private static final int COLOR_TEXT_SECONDARY = 0xFF94A3B8;
    private static final int COLOR_TEXT_HINT = 0xFFFDE68A;

    private static final int SHELL_MARGIN = 10;
    private static final int SIDEBAR_WIDTH = 148;
    private static final int FOOTER_HEIGHT = 28;
    private static final int BROWSE_ROW_HEIGHT = 54;
    private static final int INSTALLED_ROW_HEIGHT = 52;
    private static final int ICON_SIZE = 36;

    private static final int[][] MONOGRAM_GRADIENTS = new int[][]{
            {0xFF06B6D4, 0xFF3B82F6},
            {0xFF10B981, 0xFF059669},
            {0xFF6366F1, 0xFF8B5CF6},
            {0xFFF59E0B, 0xFFEA580C},
            {0xFFEC4899, 0xFF8B5CF6},
            {0xFF14B8A6, 0xFF0284C7}
    };

    private final Screen parent;
    private Tab activeTab = Tab.BROWSE;

    // Layout bounds computed in init()
    private int shellX1;
    private int shellY1;
    private int shellX2;
    private int shellY2;
    private int contentX1;
    private int contentX2;
    private int contentY1;
    private int contentY2;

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
    private final Map<String, Float> toggleSlideAnim = new HashMap<String, Float>();

    // Widgets
    private TextFieldWidget searchField;
    private TextFieldWidget apiKeyField;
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
        syncToggleAnimationTargets();

        this.shellX1 = SHELL_MARGIN;
        this.shellY1 = SHELL_MARGIN;
        this.shellX2 = this.width - SHELL_MARGIN;
        this.shellY2 = this.height - SHELL_MARGIN;

        this.contentX1 = shellX1 + SIDEBAR_WIDTH + 10;
        this.contentX2 = shellX2 - 10;
        this.contentY1 = shellY1 + 12;
        this.contentY2 = shellY2 - FOOTER_HEIGHT - 6;

        if (activeTab == Tab.BROWSE) {
            initBrowseWidgets();
            if (!initialSearchTriggered) {
                initialSearchTriggered = true;
                performSearch();
            }
        } else if (activeTab == Tab.INSTALLED) {
            initInstalledWidgets();
        } else if (activeTab == Tab.SETTINGS) {
            initSettingsWidgets();
        }
    }

    private void initBrowseWidgets() {
        int barY = contentY1 + 22;
        int availW = Math.max(220, contentX2 - contentX1);
        int searchBtnW = 54;
        int sourceBtnW = 92;
        int catBtnW = 104;
        int fieldW = Math.max(80, availW - searchBtnW - sourceBtnW - catBtnW - 18);

        this.searchField = new TextFieldWidget(
                this.textRenderer,
                contentX1, barY, fieldW, 20,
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

        int x = contentX1 + fieldW + 6;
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

    private void initInstalledWidgets() {
        int barY = contentY1 + 22;
        this.addButton(new ButtonWidget(
                contentX1, barY, 92, 20,
                new LiteralText("Refresh Mods"),
                btn -> {
                    this.installedMods = ModHubClient.getInstalledModsManager().scanMods();
                    syncToggleAnimationTargets();
                    ModHubClient.getModInstaller().setStatusMessage(
                            "Scanned /mods: " + installedMods.size() + " mod file(s) found."
                    );
                }
        ));
    }

    private void initSettingsWidgets() {
        ModHubConfig config = ModHubClient.getConfig();
        int cardX = contentX1 + 12;
        int y = contentY1 + 54;
        int fieldW = Math.min(310, Math.max(120, (contentX2 - contentX1) - 160));

        this.apiKeyField = new TextFieldWidget(
                this.textRenderer,
                cardX, y, fieldW, 20,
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
                cardX + fieldW + 8, y, 56, 20,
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
                cardX + fieldW + 70, y, 52, 20,
                new LiteralText("Clear"),
                btn -> {
                    this.apiKeyField.setText("");
                    config.curseForgeApiKey = "";
                    config.save();
                    this.settingsFeedback = "Cleared CurseForge API key.";
                    ModHubClient.getModInstaller().setStatusMessage(this.settingsFeedback);
                }
        ));

        int depY = y + 48;
        this.addButton(new ButtonWidget(
                cardX, depY, 224, 20,
                new LiteralText("Auto-Download Dependencies: " + (config.autoDownloadDependencies ? "ON" : "OFF")),
                btn -> {
                    config.autoDownloadDependencies = !config.autoDownloadDependencies;
                    config.save();
                    btn.setMessage(new LiteralText(
                            "Auto-Download Dependencies: " + (config.autoDownloadDependencies ? "ON" : "OFF")
                    ));
                    this.settingsFeedback = "Saved dependency setting.";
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

    private void syncToggleAnimationTargets() {
        for (InstalledModFile mod : installedMods) {
            String key = getToggleKey(mod);
            if (!toggleSlideAnim.containsKey(key)) {
                toggleSlideAnim.put(key, mod.isEnabled() ? 1.0f : 0.0f);
            }
        }
    }

    private static String getToggleKey(InstalledModFile mod) {
        if (!mod.getModId().isEmpty()) {
            return mod.getModId();
        }
        String name = mod.getFileName().toLowerCase(Locale.ROOT);
        if (name.endsWith(".disabled")) {
            return name.substring(0, name.length() - ".disabled".length());
        }
        return name;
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
                                "Add a free CurseForge API key in Settings & API to browse CurseForge."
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
    }

    @Override
    public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        // Dark translucent slate backdrop
        DrawableHelper.fill(matrices, 0, 0, this.width, this.height, COLOR_BACKDROP);

        // Rounded-look inner shell with subtle 1px border
        drawRoundedPanel(matrices, shellX1, shellY1, shellX2, shellY2, COLOR_SHELL_BG, COLOR_BORDER);

        // Glowing cyan-to-indigo top accent bar (horizontal gradient + soft vertical glow halo)
        drawHorizontalGradient(matrices, shellX1 + 2, shellY1 + 1, shellX2 - 2, shellY1 + 4, COLOR_CYAN, COLOR_INDIGO);
        this.fillGradient(matrices, shellX1 + 2, shellY1 + 4, shellX2 - 2, shellY1 + 12, 0x2A06B6D4, 0x0006B6D4);

        // Left navigation sidebar
        renderSidebar(matrices, mouseX, mouseY);

        // Active tab content
        if (activeTab == Tab.BROWSE) {
            renderBrowseTab(matrices, mouseX, mouseY, delta);
        } else if (activeTab == Tab.INSTALLED) {
            renderInstalledTab(matrices, mouseX, mouseY);
        } else if (activeTab == Tab.SETTINGS) {
            renderSettingsTab(matrices, mouseX, mouseY, delta);
        }

        // Bottom status footer inside shell
        renderFooter(matrices, mouseX, mouseY);

        super.render(matrices, mouseX, mouseY, delta);
        renderApplyButtonTooltipIfHovered(matrices, mouseX, mouseY);
    }

    private void renderSidebar(MatrixStack matrices, int mouseX, int mouseY) {
        int sbX1 = shellX1 + 1;
        int sbY1 = shellY1 + 4;
        int sbX2 = shellX1 + SIDEBAR_WIDTH;
        int sbY2 = shellY2 - 1;

        DrawableHelper.fill(matrices, sbX1, sbY1, sbX2, sbY2, COLOR_SIDEBAR_BG);
        DrawableHelper.fill(matrices, sbX2, sbY1, sbX2 + 1, sbY2, COLOR_BORDER);

        // App Title: MODHUB + 1.16.5 pill
        this.textRenderer.drawWithShadow(matrices, "\u00A7lMODHUB", sbX1 + 12, sbY1 + 12, COLOR_TEXT_PRIMARY);
        int pillX1 = sbX1 + 64;
        int pillY1 = sbY1 + 10;
        drawRoundedPanel(matrices, pillX1, pillY1, pillX1 + 38, pillY1 + 12, 0x3306B6D4, 0x8806B6D4);
        this.textRenderer.drawWithShadow(matrices, "1.16.5", pillX1 + 4, pillY1 + 2, 0xFF67E8F9);
        this.textRenderer.drawWithShadow(matrices, "Fabric Client Store", sbX1 + 12, sbY1 + 25, COLOR_TEXT_SECONDARY);

        DrawableHelper.fill(matrices, sbX1 + 10, sbY1 + 39, sbX2 - 10, sbY1 + 40, COLOR_BORDER);

        // 3 Sidebar Tabs
        int tabStartY = sbY1 + 48;
        int tabH = 28;
        int tabGap = 6;

        renderSidebarTab(
                matrices, sbX1 + 8, tabStartY, sbX2 - 8, tabStartY + tabH,
                "Discover Store",
                browseResults.isEmpty() ? "" : String.valueOf(browseResults.size()),
                0xFF06B6D4,
                activeTab == Tab.BROWSE,
                mouseX, mouseY
        );

        int tab2Y = tabStartY + tabH + tabGap;
        renderSidebarTab(
                matrices, sbX1 + 8, tab2Y, sbX2 - 8, tab2Y + tabH,
                "Installed Mods",
                String.valueOf(installedMods.size()),
                COLOR_EMERALD,
                activeTab == Tab.INSTALLED,
                mouseX, mouseY
        );

        int tab3Y = tab2Y + tabH + tabGap;
        boolean hasCfKey = ModHubClient.getConfig().hasCurseForgeApiKey();
        renderSidebarTab(
                matrices, sbX1 + 8, tab3Y, sbX2 - 8, tab3Y + tabH,
                "Settings & API",
                hasCfKey ? "CF" : "MR",
                hasCfKey ? COLOR_AMBER : COLOR_SLATE_MUTED,
                activeTab == Tab.SETTINGS,
                mouseX, mouseY
        );

        // Prominent bottom platform-aware Apply button (pulsing when changes pending)
        int btnX1 = sbX1 + 10;
        int btnX2 = sbX2 - 10;
        int btnY2 = sbY2 - 10;
        int btnY1 = btnY2 - 28;
        boolean hasPending = ModHubClient.hasPendingChanges();
        int pending = ModHubClient.getPendingChanges();
        boolean btnHover = mouseX >= btnX1 && mouseX <= btnX2 && mouseY >= btnY1 && mouseY <= btnY2;

        if (hasPending) {
            boolean mobileMode = ModHubClient.shouldUseCloseToApply();
            double wave = 0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 240.0);
            int glowAlpha = (int) (75 + wave * 110);
            int baseAccent = mobileMode ? COLOR_CRIMSON : COLOR_CYAN;
            int glowColor = (glowAlpha << 24) | (baseAccent & 0x00FFFFFF);
            int fillColor = mobileMode
                    ? blendColors(0xFFB91C1C, 0xFFEF4444, (float) (btnHover ? 0.85 : wave * 0.65))
                    : blendColors(0xFF0284C7, COLOR_EMERALD, (float) (btnHover ? 0.85 : wave * 0.65));
            int borderColor = mobileMode ? 0xFFFCA5A5 : 0xFF67E8F9;

            DrawableHelper.fill(matrices, btnX1 - 2, btnY1 - 2, btnX2 + 2, btnY2 + 2, glowColor);
            drawRoundedPanel(matrices, btnX1, btnY1, btnX2, btnY2, fillColor, borderColor);

            String label = "\u00A7l" + ModHubClient.getApplyActionLabel() + " (" + pending + ")";
            String fitted = this.textRenderer.trimToWidth(label, Math.max(40, btnX2 - btnX1 - 8));
            int lw = this.textRenderer.getWidth(fitted);
            this.textRenderer.drawWithShadow(matrices, fitted, btnX1 + (btnX2 - btnX1 - lw) / 2.0f, btnY1 + 10, COLOR_TEXT_PRIMARY);
        } else {
            int fillColor = btnHover ? 0xFF263248 : 0xFF1A2333;
            drawRoundedPanel(matrices, btnX1, btnY1, btnX2, btnY2, fillColor, btnHover ? COLOR_BORDER_HOVER : COLOR_BORDER);
            String label = "Close ModHub";
            int lw = this.textRenderer.getWidth(label);
            this.textRenderer.drawWithShadow(matrices, label, btnX1 + (btnX2 - btnX1 - lw) / 2.0f, btnY1 + 10, COLOR_TEXT_SECONDARY);
        }
    }

    private void renderSidebarTab(
            MatrixStack matrices,
            int x1, int y1, int x2, int y2,
            String label,
            String badge,
            int badgeColor,
            boolean active,
            int mouseX, int mouseY
    ) {
        boolean hovered = mouseX >= x1 && mouseX <= x2 && mouseY >= y1 && mouseY <= y2;
        int bg = active ? 0xEE182338 : (hovered ? 0xBB151E30 : 0x00000000);
        int border = active ? 0x8838BDF8 : (hovered ? COLOR_BORDER : 0x00000000);

        if (bg != 0) {
            drawRoundedPanel(matrices, x1, y1, x2, y2, bg, border);
        }

        // Glowing active indicator strip on the left edge
        if (active) {
            this.fillGradient(matrices, x1, y1 + 3, x1 + 3, y2 - 3, COLOR_CYAN, COLOR_INDIGO);
        }

        int textColor = active ? COLOR_TEXT_PRIMARY : (hovered ? 0xFFE2E8F0 : COLOR_TEXT_SECONDARY);
        this.textRenderer.drawWithShadow(matrices, label, x1 + 10, y1 + 10, textColor);

        if (badge != null && !badge.isEmpty()) {
            int bw = Math.max(18, this.textRenderer.getWidth(badge) + 8);
            int bx2 = x2 - 6;
            int bx1 = bx2 - bw;
            int by1 = y1 + 7;
            int by2 = y2 - 7;
            int pillBg = (0x33 << 24) | (badgeColor & 0x00FFFFFF);
            int pillBorder = (0xAA << 24) | (badgeColor & 0x00FFFFFF);
            drawRoundedPanel(matrices, bx1, by1, bx2, by2, pillBg, pillBorder);
            int tw = this.textRenderer.getWidth(badge);
            this.textRenderer.drawWithShadow(matrices, badge, bx1 + (bw - tw) / 2.0f, by1 + 3, COLOR_TEXT_PRIMARY);
        }
    }

    private void renderBrowseTab(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        this.textRenderer.drawWithShadow(matrices, "\u00A7lDiscover Store", contentX1, contentY1 + 4, COLOR_TEXT_PRIMARY);
        this.textRenderer.drawWithShadow(
                matrices,
                "Modrinth v2 + CurseForge Core v1",
                contentX1 + 92, contentY1 + 4, COLOR_TEXT_SECONDARY
        );

        if (this.searchField != null) {
            this.searchField.render(matrices, mouseX, mouseY, delta);
        }

        boolean showCfHint = !ModHubClient.getConfig().hasCurseForgeApiKey()
                && (selectedSource == ModSource.ALL || selectedSource == ModSource.CURSEFORGE);

        int listTop = contentY1 + 48;
        if (showCfHint) {
            drawRoundedPanel(matrices, contentX1, listTop, contentX2, listTop + 18, 0xCC292012, 0x88F59E0B);
            DrawableHelper.fill(matrices, contentX1 + 1, listTop + 2, contentX1 + 4, listTop + 16, COLOR_AMBER);
            String hint = this.textRenderer.trimToWidth(
                    "CurseForge API key not set — showing Modrinth results. Add a free key in Settings & API.",
                    Math.max(40, contentX2 - contentX1 - 16)
            );
            this.textRenderer.drawWithShadow(matrices, hint, contentX1 + 10, listTop + 5, COLOR_TEXT_HINT);
            listTop += 23;
        }

        int listBottom = contentY2;
        drawRoundedPanel(matrices, contentX1, listTop, contentX2, listBottom, 0x88090D16, COLOR_BORDER);

        if (isSearching) {
            this.textRenderer.drawWithShadow(matrices, "Searching Modrinth & CurseForge...", contentX1 + 14, listTop + 16, COLOR_TEXT_SECONDARY);
            return;
        }

        if (browseResults.isEmpty()) {
            String emptyMsg = (selectedSource == ModSource.CURSEFORGE && !ModHubClient.getConfig().hasCurseForgeApiKey())
                    ? "CurseForge requires a free API key. Open Settings & API to paste yours, or switch Src to All/Modrinth."
                    : "No matching 1.16.5 Fabric mods found. Try a different search or filter.";
            this.textRenderer.drawWithShadow(
                    matrices,
                    this.textRenderer.trimToWidth(emptyMsg, Math.max(40, contentX2 - contentX1 - 24)),
                    contentX1 + 14, listTop + 16, COLOR_TEXT_SECONDARY
            );
            return;
        }

        int visibleRows = Math.max(1, (listBottom - listTop - 6) / BROWSE_ROW_HEIGHT);
        int maxScroll = Math.max(0, browseResults.size() - visibleRows);
        if (browseScrollOffset > maxScroll) {
            browseScrollOffset = maxScroll;
        }

        ModInstaller installer = ModHubClient.getModInstaller();
        int rowX1 = contentX1 + 6;
        int rowX2 = contentX2 - 12;

        for (int i = 0; i < visibleRows; i++) {
            int idx = browseScrollOffset + i;
            if (idx >= browseResults.size()) {
                break;
            }
            ModEntry entry = browseResults.get(idx);
            int y1 = listTop + 4 + i * BROWSE_ROW_HEIGHT;
            int y2 = y1 + BROWSE_ROW_HEIGHT - 5;

            boolean hovered = mouseX >= rowX1 && mouseX <= rowX2 && mouseY >= y1 && mouseY <= y2;
            drawRoundedPanel(
                    matrices,
                    rowX1, y1, rowX2, y2,
                    hovered ? COLOR_CARD_HOVER : COLOR_CARD_BG,
                    hovered ? COLOR_BORDER_HOVER : COLOR_BORDER
            );

            // Framed 36x36 Icon Box
            int frameX = rowX1 + 6;
            int frameY = y1 + (y2 - y1 - (ICON_SIZE + 4)) / 2;
            drawRoundedPanel(matrices, frameX, frameY, frameX + ICON_SIZE + 4, frameY + ICON_SIZE + 4,
                    COLOR_ICON_WELL, hovered ? 0xAA38BDF8 : COLOR_BORDER);

            Identifier iconId = ModIconCache.getOrLoadRemoteIcon(entry.getIconUrl());
            renderIconOrMonogram(matrices, iconId, entry.getTitle(), frameX + 2, frameY + 2, ICON_SIZE);

            // Install button bounds
            int btnW = 78;
            int btnH = 22;
            int btnX1 = rowX2 - btnW - 8;
            int btnY1 = y1 + (y2 - y1 - btnH) / 2;
            int btnX2 = btnX1 + btnW;
            int btnY2 = btnY1 + btnH;

            // Source pill badge (MODRINTH in emerald, CURSEFORGE in amber)
            boolean isMr = entry.getSource() == ModSource.MODRINTH;
            String sourceText = isMr ? "MODRINTH" : "CURSEFORGE";
            int sourceColor = isMr ? COLOR_EMERALD : COLOR_AMBER;
            int pillW = this.textRenderer.getWidth(sourceText) + 10;

            int textX = frameX + ICON_SIZE + 12;
            int titleMaxW = Math.max(60, btnX1 - textX - pillW - 14);
            String boldTitle = "\u00A7l" + this.textRenderer.trimToWidth(entry.getTitle(), titleMaxW);
            this.textRenderer.drawWithShadow(matrices, boldTitle, textX, y1 + 7, COLOR_TEXT_PRIMARY);

            int pillX1 = textX + this.textRenderer.getWidth(boldTitle) + 6;
            if (pillX1 + pillW < btnX1 - 6) {
                int pillBg = (0x33 << 24) | (sourceColor & 0x00FFFFFF);
                int pillBorder = (0xCC << 24) | (sourceColor & 0x00FFFFFF);
                drawRoundedPanel(matrices, pillX1, y1 + 5, pillX1 + pillW, y1 + 17, pillBg, pillBorder);
                this.textRenderer.drawWithShadow(matrices, sourceText, pillX1 + 5, y1 + 7, sourceColor);
            }

            // Author + Formatted Download Count
            int metaMaxW = Math.max(60, btnX1 - textX - 10);
            String metaLine = "by " + entry.getAuthor() + "  \u2022  " + entry.getFormattedDownloads() + " downloads";
            this.textRenderer.drawWithShadow(
                    matrices,
                    this.textRenderer.trimToWidth(metaLine, metaMaxW),
                    textX, y1 + 20, 0xFFCBD5E1
            );

            // 1-line trimmed description
            String descLine = this.textRenderer.trimToWidth(entry.getDescription(), metaMaxW);
            this.textRenderer.drawWithShadow(matrices, descLine, textX, y1 + 33, COLOR_TEXT_SECONDARY);

            // Install button with live animated progress bar while downloading
            boolean installing = installer.isInstalling(entry);
            boolean installed = !installing && installer.isLikelyInstalled(entry);
            boolean btnHover = mouseX >= btnX1 && mouseX <= btnX2 && mouseY >= btnY1 && mouseY <= btnY2;

            if (installing) {
                drawRoundedPanel(matrices, btnX1, btnY1, btnX2, btnY2, 0xFF0F172A, COLOR_CYAN);
                float prog = Math.max(0.08f, Math.min(1.0f, installer.getProgress()));
                int fillW = Math.round((btnW - 2) * prog);
                drawHorizontalGradient(matrices, btnX1 + 1, btnY1 + 1, btnX1 + 1 + fillW, btnY2 - 1, COLOR_CYAN, COLOR_EMERALD);
                int pct = Math.round(installer.getProgress() * 100.0f);
                String progLabel = pct > 0 ? (pct + "%") : "Deps...";
                int lw = this.textRenderer.getWidth(progLabel);
                this.textRenderer.drawWithShadow(matrices, progLabel, btnX1 + (btnW - lw) / 2.0f, btnY1 + 7, COLOR_TEXT_PRIMARY);
            } else if (installed) {
                drawRoundedPanel(matrices, btnX1, btnY1, btnX2, btnY2, 0xCC1E293B, COLOR_BORDER);
                String lbl = "Installed";
                int lw = this.textRenderer.getWidth(lbl);
                this.textRenderer.drawWithShadow(matrices, lbl, btnX1 + (btnW - lw) / 2.0f, btnY1 + 7, COLOR_TEXT_SECONDARY);
            } else {
                int fill = btnHover ? COLOR_EMERALD : COLOR_EMERALD_DARK;
                drawRoundedPanel(matrices, btnX1, btnY1, btnX2, btnY2, fill, btnHover ? 0xFF6EE7B7 : COLOR_EMERALD);
                String lbl = "\u00A7lInstall";
                int lw = this.textRenderer.getWidth(lbl);
                this.textRenderer.drawWithShadow(matrices, lbl, btnX1 + (btnW - lw) / 2.0f, btnY1 + 7, COLOR_TEXT_PRIMARY);
            }
        }

        renderScrollbar(matrices, contentX2 - 7, listTop + 4, listBottom - 4, browseResults.size(), visibleRows, browseScrollOffset);
    }

    private void renderInstalledTab(MatrixStack matrices, int mouseX, int mouseY) {
        this.textRenderer.drawWithShadow(matrices, "\u00A7lInstalled Mods", contentX1, contentY1 + 4, COLOR_TEXT_PRIMARY);
        String folderText = this.textRenderer.trimToWidth(
                ModHubClient.getInstalledModsManager().getModsDir().toAbsolutePath().toString(),
                Math.max(60, contentX2 - contentX1 - 102)
        );
        this.textRenderer.drawWithShadow(matrices, folderText, contentX1 + 100, contentY1 + 28, COLOR_TEXT_SECONDARY);

        int listTop = contentY1 + 48;
        int listBottom = contentY2;
        drawRoundedPanel(matrices, contentX1, listTop, contentX2, listBottom, 0x88090D16, COLOR_BORDER);

        if (installedMods.isEmpty()) {
            this.textRenderer.drawWithShadow(
                    matrices,
                    "No .jar or .jar.disabled files found in /mods.",
                    contentX1 + 14, listTop + 16, COLOR_TEXT_SECONDARY
            );
            return;
        }

        int visibleRows = Math.max(1, (listBottom - listTop - 6) / INSTALLED_ROW_HEIGHT);
        int maxScroll = Math.max(0, installedMods.size() - visibleRows);
        if (installedScrollOffset > maxScroll) {
            installedScrollOffset = maxScroll;
        }

        int rowX1 = contentX1 + 6;
        int rowX2 = contentX2 - 12;

        for (int i = 0; i < visibleRows; i++) {
            int idx = installedScrollOffset + i;
            if (idx >= installedMods.size()) {
                break;
            }
            InstalledModFile mod = installedMods.get(idx);
            int y1 = listTop + 4 + i * INSTALLED_ROW_HEIGHT;
            int y2 = y1 + INSTALLED_ROW_HEIGHT - 5;

            boolean hovered = mouseX >= rowX1 && mouseX <= rowX2 && mouseY >= y1 && mouseY <= y2;
            drawRoundedPanel(
                    matrices,
                    rowX1, y1, rowX2, y2,
                    hovered ? COLOR_CARD_HOVER : COLOR_CARD_BG,
                    hovered ? COLOR_BORDER_HOVER : COLOR_BORDER
            );

            // Framed 36x36 Local JAR Icon
            int frameX = rowX1 + 6;
            int frameY = y1 + (y2 - y1 - (ICON_SIZE + 4)) / 2;
            drawRoundedPanel(matrices, frameX, frameY, frameX + ICON_SIZE + 4, frameY + ICON_SIZE + 4,
                    COLOR_ICON_WELL, mod.isEnabled() ? 0x8810B981 : COLOR_BORDER);

            Identifier localIcon = ModIconCache.getOrLoadLocalJarIcon(mod);
            renderIconOrMonogram(matrices, localIcon, mod.getDisplayName(), frameX + 2, frameY + 2, ICON_SIZE);

            // Right-side controls: animated sliding ON/OFF toggle pill + Delete button
            int delW = 54;
            int delH = 20;
            int delX2 = rowX2 - 8;
            int delX1 = delX2 - delW;
            int delY1 = y1 + (y2 - y1 - delH) / 2;
            int delY2 = delY1 + delH;

            int pillW = 46;
            int pillH = 18;
            int pillX2 = delX1 - 8;
            int pillX1 = pillX2 - pillW;
            int pillY1 = y1 + (y2 - y1 - pillH) / 2;
            int pillY2 = pillY1 + pillH;

            int textX = frameX + ICON_SIZE + 12;
            int textMaxW = Math.max(60, pillX1 - textX - 10);

            String title = "\u00A7l" + mod.getDisplayName() + (mod.getVersion().isEmpty() ? "" : "\u00A7r  v" + mod.getVersion());
            this.textRenderer.drawWithShadow(
                    matrices,
                    this.textRenderer.trimToWidth(title, textMaxW),
                    textX, y1 + 10,
                    mod.isEnabled() ? COLOR_TEXT_PRIMARY : COLOR_TEXT_SECONDARY
            );

            String sub = mod.getFileName() + "  \u2022  " + mod.getFormattedSize();
            this.textRenderer.drawWithShadow(
                    matrices,
                    this.textRenderer.trimToWidth(sub, textMaxW),
                    textX, y1 + 26, COLOR_TEXT_SECONDARY
            );

            // Smooth-sliding ON/OFF toggle pill
            String toggleKey = getToggleKey(mod);
            float currentSlide = toggleSlideAnim.containsKey(toggleKey)
                    ? toggleSlideAnim.get(toggleKey)
                    : (mod.isEnabled() ? 1.0f : 0.0f);
            float targetSlide = mod.isEnabled() ? 1.0f : 0.0f;
            currentSlide += (targetSlide - currentSlide) * 0.25f;
            if (Math.abs(targetSlide - currentSlide) < 0.01f) {
                currentSlide = targetSlide;
            }
            toggleSlideAnim.put(toggleKey, currentSlide);

            boolean pillHover = mouseX >= pillX1 && mouseX <= pillX2 && mouseY >= pillY1 && mouseY <= pillY2;
            int trackColor = blendColors(COLOR_SLATE_MUTED, COLOR_EMERALD, currentSlide);
            drawRoundedPanel(matrices, pillX1, pillY1, pillX2, pillY2, trackColor, pillHover ? COLOR_BORDER_HOVER : COLOR_BORDER);

            String stateTxt = mod.isEnabled() ? "ON" : "OFF";
            int stateX = mod.isEnabled() ? (pillX1 + 5) : (pillX2 - this.textRenderer.getWidth(stateTxt) - 5);
            this.textRenderer.drawWithShadow(matrices, stateTxt, stateX, pillY1 + 5, COLOR_TEXT_PRIMARY);

            int knobSize = pillH - 4;
            int knobMinX = pillX1 + 2;
            int knobMaxX = pillX2 - knobSize - 2;
            int knobX = knobMinX + Math.round((knobMaxX - knobMinX) * currentSlide);
            drawRoundedPanel(matrices, knobX, pillY1 + 2, knobX + knobSize, pillY2 - 2, COLOR_TEXT_PRIMARY, 0xFFCBD5E1);

            // Delete button
            boolean delHover = mouseX >= delX1 && mouseX <= delX2 && mouseY >= delY1 && mouseY <= delY2;
            drawRoundedPanel(
                    matrices, delX1, delY1, delX2, delY2,
                    delHover ? COLOR_CRIMSON : 0xCC7F1D1D,
                    delHover ? 0xFFFCA5A5 : 0xAAEF4444
            );
            String delLabel = "Delete";
            int dlw = this.textRenderer.getWidth(delLabel);
            this.textRenderer.drawWithShadow(matrices, delLabel, delX1 + (delW - dlw) / 2.0f, delY1 + 6, COLOR_TEXT_PRIMARY);
        }

        renderScrollbar(matrices, contentX2 - 7, listTop + 4, listBottom - 4, installedMods.size(), visibleRows, installedScrollOffset);
    }

    private void renderSettingsTab(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        this.textRenderer.drawWithShadow(matrices, "\u00A7lSettings & API", contentX1, contentY1 + 4, COLOR_TEXT_PRIMARY);
        this.textRenderer.drawWithShadow(matrices, "Saved in config/modhub.json", contentX1 + 98, contentY1 + 4, COLOR_TEXT_SECONDARY);

        int cardTop = contentY1 + 24;
        drawRoundedPanel(matrices, contentX1, cardTop, contentX2, contentY2, COLOR_CARD_BG, COLOR_BORDER);

        int innerX = contentX1 + 12;
        this.textRenderer.drawWithShadow(matrices, "CurseForge Core API v1 Key:", innerX, contentY1 + 38, COLOR_TEXT_PRIMARY);

        if (this.apiKeyField != null) {
            this.apiKeyField.render(matrices, mouseX, mouseY, delta);
        }

        this.textRenderer.drawWithShadow(
                matrices,
                "Leave blank to browse Modrinth cleanly. Get a free key at console.curseforge.com.",
                innerX, contentY1 + 80, COLOR_TEXT_SECONDARY
        );

        int infoY = contentY1 + 136;
        int maxW = Math.max(60, contentX2 - contentX1 - 24);
        this.textRenderer.drawWithShadow(
                matrices,
                this.textRenderer.trimToWidth("Mods Folder: " + ModHubClient.getInstalledModsManager().getModsDir().toAbsolutePath(), maxW),
                innerX, infoY, COLOR_TEXT_SECONDARY
        );
        this.textRenderer.drawWithShadow(
                matrices,
                this.textRenderer.trimToWidth("Config File: " + ModHubConfig.getConfigPath().toAbsolutePath(), maxW),
                innerX, infoY + 14, COLOR_TEXT_SECONDARY
        );
        this.textRenderer.drawWithShadow(
                matrices,
                "Environment: " + PlatformDetector.getPlatformLabel() + " (" + ModHubClient.getApplyActionLabel() + ")",
                innerX, infoY + 28, COLOR_TEXT_SECONDARY
        );

        if (!settingsFeedback.isEmpty()) {
            this.textRenderer.drawWithShadow(matrices, settingsFeedback, innerX, infoY + 46, COLOR_EMERALD);
        }
    }

    private int[] getFooterActionButtonBounds() {
        int footerX2 = shellX2 - 1;
        int footerY1 = shellY2 - FOOTER_HEIGHT;
        int footerY2 = shellY2 - 1;
        String label = ModHubClient.getApplyActionLabel();
        int btnW = Math.max(108, this.textRenderer.getWidth("\u00A7l" + label) + 20);
        int btnX2 = footerX2 - 8;
        int btnX1 = btnX2 - btnW;
        int btnY1 = footerY1 + 4;
        int btnY2 = footerY2 - 4;
        return new int[]{btnX1, btnY1, btnX2, btnY2};
    }

    private boolean isMouseOverFooterActionButton(double mouseX, double mouseY) {
        if (!ModHubClient.hasPendingChanges()) {
            return false;
        }
        int[] b = getFooterActionButtonBounds();
        return mouseX >= b[0] && mouseX <= b[2] && mouseY >= b[1] && mouseY <= b[3];
    }

    private boolean isMouseOverSidebarApplyButton(double mouseX, double mouseY) {
        if (!ModHubClient.hasPendingChanges()) {
            return false;
        }
        int sbX1 = shellX1 + 1;
        int sbX2 = shellX1 + SIDEBAR_WIDTH;
        int sbY2 = shellY2 - 1;
        int btnX1 = sbX1 + 10;
        int btnX2 = sbX2 - 10;
        int btnY2 = sbY2 - 10;
        int btnY1 = btnY2 - 28;
        return mouseX >= btnX1 && mouseX <= btnX2 && mouseY >= btnY1 && mouseY <= btnY2;
    }

    private void renderFooter(MatrixStack matrices, int mouseX, int mouseY) {
        int footerX1 = shellX1 + SIDEBAR_WIDTH + 1;
        int footerY1 = shellY2 - FOOTER_HEIGHT;
        int footerX2 = shellX2 - 1;
        int footerY2 = shellY2 - 1;

        DrawableHelper.fill(matrices, footerX1, footerY1, footerX2, footerY2, 0xEE0B101D);
        DrawableHelper.fill(matrices, footerX1, footerY1, footerX2, footerY1 + 1, COLOR_BORDER);

        boolean hasPending = ModHubClient.hasPendingChanges();
        int rightEdge = footerX2 - 10;

        if (hasPending) {
            int[] b = getFooterActionButtonBounds();
            rightEdge = b[0] - 10;
            boolean hovered = mouseX >= b[0] && mouseX <= b[2] && mouseY >= b[1] && mouseY <= b[3];
            boolean mobileMode = ModHubClient.shouldUseCloseToApply();
            double wave = 0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 240.0);
            int glowAlpha = (int) (70 + wave * 105);
            int accent = mobileMode ? COLOR_CRIMSON : COLOR_CYAN;
            int glowColor = (glowAlpha << 24) | (accent & 0x00FFFFFF);
            int fillColor = mobileMode
                    ? blendColors(0xFFB91C1C, 0xFFEF4444, (float) (hovered ? 0.9 : wave * 0.6))
                    : blendColors(0xFF0284C7, COLOR_EMERALD, (float) (hovered ? 0.9 : wave * 0.6));
            int borderColor = mobileMode ? 0xFFFCA5A5 : 0xFF67E8F9;

            DrawableHelper.fill(matrices, b[0] - 1, b[1] - 1, b[2] + 1, b[3] + 1, glowColor);
            drawRoundedPanel(matrices, b[0], b[1], b[2], b[3], fillColor, borderColor);

            String label = "\u00A7l" + ModHubClient.getApplyActionLabel();
            int lw = this.textRenderer.getWidth(label);
            this.textRenderer.drawWithShadow(
                    matrices,
                    label,
                    b[0] + (b[2] - b[0] - lw) / 2.0f,
                    b[1] + (b[3] - b[1] - 8) / 2.0f,
                    COLOR_TEXT_PRIMARY
            );
        }

        ModInstaller installer = ModHubClient.getModInstaller();
        String status = installer.getStatusMessage();
        int statusMaxW = Math.max(60, rightEdge - (footerX1 + 10));
        this.textRenderer.drawWithShadow(
                matrices,
                this.textRenderer.trimToWidth(status, statusMaxW),
                footerX1 + 10, footerY1 + 5, COLOR_TEXT_PRIMARY
        );

        int barX1 = footerX1 + 10;
        int barX2 = Math.max(barX1 + 20, rightEdge);
        int barY1 = footerY1 + 18;
        int barY2 = footerY1 + 23;
        DrawableHelper.fill(matrices, barX1, barY1, barX2, barY2, 0xFF1E293B);

        if (installer.isBusy() || installer.getProgress() > 0.0f) {
            float pct = Math.max(0.0f, Math.min(1.0f, installer.getProgress()));
            int fillX2 = barX1 + Math.round((barX2 - barX1) * pct);
            drawHorizontalGradient(matrices, barX1, barY1, fillX2, barY2, COLOR_CYAN, COLOR_EMERALD);
        }
    }

    private void renderApplyButtonTooltipIfHovered(MatrixStack matrices, int mouseX, int mouseY) {
        if (!isMouseOverFooterActionButton(mouseX, mouseY) && !isMouseOverSidebarApplyButton(mouseX, mouseY)) {
            return;
        }
        String hint = ModHubClient.getApplyActionTooltip();
        int padX = 8;
        int padY = 5;
        int maxTipW = Math.min(340, this.width - 24);
        String trimmed = this.textRenderer.trimToWidth(hint, maxTipW - padX * 2);
        int tipW = this.textRenderer.getWidth(trimmed) + padX * 2;
        int tipH = 10 + padY * 2;
        int tipX = Math.max(10, Math.min(this.width - tipW - 10, mouseX - tipW / 2));
        int tipY = Math.max(10, mouseY - tipH - 10);

        drawRoundedPanel(matrices, tipX, tipY, tipX + tipW, tipY + tipH, 0xF50B1120, COLOR_BORDER_HOVER);
        this.textRenderer.drawWithShadow(matrices, trimmed, tipX + padX, tipY + padY + 1, COLOR_TEXT_HINT);
    }

    private void renderIconOrMonogram(MatrixStack matrices, Identifier iconId, String title, int x, int y, int size) {
        if (iconId != null && this.client != null) {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.color4f(1.0F, 1.0F, 1.0F, 1.0F);
            this.client.getTextureManager().bindTexture(iconId);
            DrawableHelper.drawTexture(matrices, x, y, 0.0F, 0.0F, size, size, size, size);
            RenderSystem.disableBlend();
            return;
        }

        // Stylized gradient monogram placeholder while downloading or if icon unavailable
        int hash = Math.abs((title == null ? "MH" : title).hashCode());
        int[] palette = MONOGRAM_GRADIENTS[hash % MONOGRAM_GRADIENTS.length];
        this.fillGradient(matrices, x, y, x + size, y + size, palette[0], palette[1]);

        String monogram = buildMonogram(title);
        int mw = this.textRenderer.getWidth(monogram);
        this.textRenderer.drawWithShadow(
                matrices,
                "\u00A7l" + monogram,
                x + (size - mw) / 2.0f,
                y + (size - 8) / 2.0f,
                COLOR_TEXT_PRIMARY
        );
    }

    private static String buildMonogram(String title) {
        if (title == null || title.trim().isEmpty()) {
            return "M";
        }
        String[] parts = title.trim().split("\\s+");
        if (parts.length >= 2 && !parts[0].isEmpty() && !parts[1].isEmpty()) {
            return ("" + parts[0].charAt(0) + parts[1].charAt(0)).toUpperCase(Locale.ROOT);
        }
        String cleaned = title.trim();
        return cleaned.substring(0, Math.min(2, cleaned.length())).toUpperCase(Locale.ROOT);
    }

    private void renderScrollbar(MatrixStack matrices, int x, int y1, int y2, int totalItems, int visibleRows, int scrollOffset) {
        if (totalItems <= visibleRows) {
            return;
        }
        int trackH = Math.max(12, y2 - y1);
        DrawableHelper.fill(matrices, x, y1, x + 4, y2, 0x661E293B);
        int thumbH = Math.max(18, (int) ((float) visibleRows / (float) totalItems * trackH));
        int maxOffset = Math.max(1, totalItems - visibleRows);
        int thumbY = y1 + (int) ((float) scrollOffset / (float) maxOffset * (trackH - thumbH));
        this.fillGradient(matrices, x, thumbY, x + 4, thumbY + thumbH, COLOR_CYAN, COLOR_INDIGO);
    }

    private void drawRoundedPanel(MatrixStack matrices, int x1, int y1, int x2, int y2, int fillColor, int borderColor) {
        if (x2 - x1 < 4 || y2 - y1 < 4) {
            DrawableHelper.fill(matrices, x1, y1, x2, y2, fillColor);
            return;
        }
        // Main fill with 1px corner inset for clean rounded-look silhouette
        DrawableHelper.fill(matrices, x1 + 1, y1 + 1, x2 - 1, y2 - 1, fillColor);
        if (borderColor != 0) {
            DrawableHelper.fill(matrices, x1 + 1, y1, x2 - 1, y1 + 1, borderColor);
            DrawableHelper.fill(matrices, x1 + 1, y2 - 1, x2 - 1, y2, borderColor);
            DrawableHelper.fill(matrices, x1, y1 + 1, x1 + 1, y2 - 1, borderColor);
            DrawableHelper.fill(matrices, x2 - 1, y1 + 1, x2, y2 - 1, borderColor);
        }
    }

    private void drawHorizontalGradient(MatrixStack matrices, int x1, int y1, int x2, int y2, int startColor, int endColor) {
        int width = x2 - x1;
        if (width <= 0 || y2 <= y1) {
            return;
        }
        int steps = Math.min(28, width);
        for (int i = 0; i < steps; i++) {
            int sx1 = x1 + (i * width) / steps;
            int sx2 = x1 + ((i + 1) * width) / steps;
            float t = steps == 1 ? 0.0f : (float) i / (float) (steps - 1);
            DrawableHelper.fill(matrices, sx1, y1, sx2, y2, blendColors(startColor, endColor, t));
        }
    }

    private static int blendColors(int c1, int c2, float t) {
        float clamped = Math.max(0.0f, Math.min(1.0f, t));
        int a1 = (c1 >>> 24) & 0xFF;
        int r1 = (c1 >>> 16) & 0xFF;
        int g1 = (c1 >>> 8) & 0xFF;
        int b1 = c1 & 0xFF;

        int a2 = (c2 >>> 24) & 0xFF;
        int r2 = (c2 >>> 16) & 0xFF;
        int g2 = (c2 >>> 8) & 0xFF;
        int b2 = c2 & 0xFF;

        int a = Math.round(a1 + (a2 - a1) * clamped);
        int r = Math.round(r1 + (r2 - r1) * clamped);
        int g = Math.round(g1 + (g2 - g1) * clamped);
        int b = Math.round(b1 + (b2 - b1) * clamped);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (isMouseOverFooterActionButton(mouseX, mouseY)) {
                ModHubClient.applyPendingChanges();
                return true;
            }
            if (handleSidebarClick(mouseX, mouseY)) {
                return true;
            }
            if (activeTab == Tab.BROWSE && handleBrowseRowClick(mouseX, mouseY)) {
                return true;
            }
            if (activeTab == Tab.INSTALLED && handleInstalledRowClick(mouseX, mouseY)) {
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private boolean handleSidebarClick(double mouseX, double mouseY) {
        int sbX1 = shellX1 + 1;
        int sbY1 = shellY1 + 4;
        int sbX2 = shellX1 + SIDEBAR_WIDTH;
        int sbY2 = shellY2 - 1;

        if (mouseX < sbX1 || mouseX > sbX2 || mouseY < sbY1 || mouseY > sbY2) {
            return false;
        }

        int tabStartY = sbY1 + 48;
        int tabH = 28;
        int tabGap = 6;

        if (mouseX >= sbX1 + 8 && mouseX <= sbX2 - 8) {
            if (mouseY >= tabStartY && mouseY <= tabStartY + tabH) {
                switchTab(Tab.BROWSE);
                return true;
            }
            int tab2Y = tabStartY + tabH + tabGap;
            if (mouseY >= tab2Y && mouseY <= tab2Y + tabH) {
                switchTab(Tab.INSTALLED);
                return true;
            }
            int tab3Y = tab2Y + tabH + tabGap;
            if (mouseY >= tab3Y && mouseY <= tab3Y + tabH) {
                switchTab(Tab.SETTINGS);
                return true;
            }
        }

        // Bottom "Close & Apply (N)" / "Close ModHub" button
        int btnX1 = sbX1 + 10;
        int btnX2 = sbX2 - 10;
        int btnY2 = sbY2 - 10;
        int btnY1 = btnY2 - 28;
        if (mouseX >= btnX1 && mouseX <= btnX2 && mouseY >= btnY1 && mouseY <= btnY2) {
            if (ModHubClient.hasPendingChanges()) {
                ModHubClient.applyPendingChanges();
            } else {
                this.onClose();
            }
            return true;
        }
        return false;
    }

    private boolean handleBrowseRowClick(double mouseX, double mouseY) {
        boolean showCfHint = !ModHubClient.getConfig().hasCurseForgeApiKey()
                && (selectedSource == ModSource.ALL || selectedSource == ModSource.CURSEFORGE);
        int listTop = contentY1 + 48 + (showCfHint ? 23 : 0);
        int listBottom = contentY2;

        if (mouseY < listTop || mouseY > listBottom || browseResults.isEmpty()) {
            return false;
        }

        int visibleRows = Math.max(1, (listBottom - listTop - 6) / BROWSE_ROW_HEIGHT);
        int rowX2 = contentX2 - 12;
        ModInstaller installer = ModHubClient.getModInstaller();

        for (int i = 0; i < visibleRows; i++) {
            int idx = browseScrollOffset + i;
            if (idx >= browseResults.size()) {
                break;
            }
            int y1 = listTop + 4 + i * BROWSE_ROW_HEIGHT;
            int y2 = y1 + BROWSE_ROW_HEIGHT - 5;

            int btnW = 78;
            int btnH = 22;
            int btnX1 = rowX2 - btnW - 8;
            int btnY1 = y1 + (y2 - y1 - btnH) / 2;
            int btnX2 = btnX1 + btnW;
            int btnY2 = btnY1 + btnH;

            if (mouseX >= btnX1 && mouseX <= btnX2 && mouseY >= btnY1 && mouseY <= btnY2) {
                ModEntry entry = browseResults.get(idx);
                if (!installer.isInstalling(entry)) {
                    installer.installModAsync(entry).thenRun(() -> {
                        if (this.client != null) {
                            this.client.execute(() -> {
                                this.installedMods = ModHubClient.getInstalledModsManager().getCachedMods();
                                syncToggleAnimationTargets();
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
        int listTop = contentY1 + 48;
        int listBottom = contentY2;

        if (mouseY < listTop || mouseY > listBottom || installedMods.isEmpty()) {
            return false;
        }

        int visibleRows = Math.max(1, (listBottom - listTop - 6) / INSTALLED_ROW_HEIGHT);
        int rowX2 = contentX2 - 12;
        InstalledModsManager manager = ModHubClient.getInstalledModsManager();

        for (int i = 0; i < visibleRows; i++) {
            int idx = installedScrollOffset + i;
            if (idx >= installedMods.size()) {
                break;
            }
            int y1 = listTop + 4 + i * INSTALLED_ROW_HEIGHT;
            int y2 = y1 + INSTALLED_ROW_HEIGHT - 5;

            int delW = 54;
            int delH = 20;
            int delX2 = rowX2 - 8;
            int delX1 = delX2 - delW;
            int delY1 = y1 + (y2 - y1 - delH) / 2;
            int delY2 = delY1 + delH;

            int pillW = 46;
            int pillH = 18;
            int pillX2 = delX1 - 8;
            int pillX1 = pillX2 - pillW;
            int pillY1 = y1 + (y2 - y1 - pillH) / 2;
            int pillY2 = pillY1 + pillH;

            InstalledModFile mod = installedMods.get(idx);

            if (mouseX >= pillX1 && mouseX <= pillX2 && mouseY >= pillY1 && mouseY <= pillY2) {
                String error = manager.toggleMod(mod);
                this.installedMods = manager.getCachedMods();
                if (error != null) {
                    ModHubClient.getModInstaller().setStatusMessage(error);
                } else {
                    ModHubClient.getModInstaller().setStatusMessage(
                            (mod.isEnabled() ? "Disabled " : "Enabled ") + mod.getDisplayName() + ". Click " + ModHubClient.getApplyActionLabel() + "."
                    );
                }
                return true;
            }

            if (mouseX >= delX1 && mouseX <= delX2 && mouseY >= delY1 && mouseY <= delY2) {
                String error = manager.deleteMod(mod);
                this.installedMods = manager.getCachedMods();
                if (error != null) {
                    ModHubClient.getModInstaller().setStatusMessage(error);
                } else {
                    ModHubClient.getModInstaller().setStatusMessage(
                            "Deleted " + mod.getFileName() + ". Click " + ModHubClient.getApplyActionLabel() + "."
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
            boolean showCfHint = !ModHubClient.getConfig().hasCurseForgeApiKey()
                    && (selectedSource == ModSource.ALL || selectedSource == ModSource.CURSEFORGE);
            int listTop = contentY1 + 48 + (showCfHint ? 23 : 0);
            int visibleRows = Math.max(1, (contentY2 - listTop - 6) / BROWSE_ROW_HEIGHT);
            int maxScroll = Math.max(0, browseResults.size() - visibleRows);
            browseScrollOffset = Math.max(0, Math.min(maxScroll, browseScrollOffset + delta));
            return true;
        }
        if (activeTab == Tab.INSTALLED) {
            int listTop = contentY1 + 48;
            int visibleRows = Math.max(1, (contentY2 - listTop - 6) / INSTALLED_ROW_HEIGHT);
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
