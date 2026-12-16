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
    private static final int COLOR_TEAL = 0xFF0D9488;
    private static final int COLOR_TEAL_LIGHT = 0xFF5EEAD4;
    private static final int COLOR_AMBER = 0xFFF59E0B;
    private static final int COLOR_CRIMSON = 0xFFDC2626;
    private static final int COLOR_SLATE_MUTED = 0xFF374151;
    private static final int COLOR_TEXT_PRIMARY = 0xFFF8FAFC;
    private static final int COLOR_TEXT_SECONDARY = 0xFF94A3B8;
    private static final int COLOR_TEXT_HINT = 0xFFFDE68A;

    private static final int SHELL_MARGIN = 6;
    private static final int BROWSE_ROW_HEIGHT = 54;
    private static final int INSTALLED_ROW_HEIGHT = 52;
    private static final int ICON_SIZE = 36;
    private static final double DRAG_THRESHOLD_PX = 6.0;
    private static final double WHEEL_SCROLL_STEP_PX = 28.0;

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

    // Responsive layout bounds computed in init()
    private int sidebarWidth = 145;
    private int shellX1;
    private int shellY1;
    private int shellX2;
    private int shellY2;
    private int contentX1;
    private int contentX2;
    private int contentY1;
    private int contentY2;
    private int footerY;

    // Browse state (pixel-based scrollOffset)
    private String searchQuery = "";
    private ModSource selectedSource = ModSource.ALL;
    private ModCategory selectedCategory = ModCategory.ALL;
    private List<ModEntry> browseResults = Collections.emptyList();
    private int totalBrowseHits = 0;
    private boolean isSearching = false;
    private double browseScrollOffset = 0.0;
    private final AtomicInteger searchGeneration = new AtomicInteger(0);
    private boolean initialSearchTriggered = false;

    // Installed state (pixel-based scrollOffset)
    private List<InstalledModFile> installedMods = Collections.emptyList();
    private double installedScrollOffset = 0.0;
    private final Map<String, Float> toggleSlideAnim = new HashMap<String, Float>();

    // Touch / click-and-drag & scrollbar drag state
    private boolean dragPending = false;
    private boolean isDraggingList = false;
    private boolean draggingScrollbar = false;
    private double dragStartX = 0.0;
    private double dragStartY = 0.0;
    private double dragLastY = 0.0;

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

        // Responsive sidebar width so narrow windowed modes keep ample content width
        this.sidebarWidth = Math.max(105, Math.min(145, (int) (this.width * 0.27f)));
        this.footerY = this.height - 20;

        this.contentX1 = shellX1 + sidebarWidth + 8;
        this.contentX2 = shellX2 - 8;
        this.contentY1 = shellY1 + 10;
        this.contentY2 = this.footerY - 8;

        this.searchField = null;
        this.apiKeyField = null;
        this.dragPending = false;
        this.isDraggingList = false;
        this.draggingScrollbar = false;

        // Clamp pixel scroll offsets cleanly on fullscreen/window resize
        this.browseScrollOffset = Math.max(0.0, Math.min(this.browseScrollOffset, (double) getMaxBrowseScrollOffset()));
        this.installedScrollOffset = Math.max(0.0, Math.min(this.installedScrollOffset, (double) getMaxInstalledScrollOffset()));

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
        int barY = contentY1 + 20;
        int rightPanelWidth = Math.max(140, Math.min(contentX2 - contentX1, this.width - sidebarWidth - 20));
        int gap = 4;
        int totalGaps = gap * 3;

        int searchBtnW;
        int sourceBtnW;
        int catBtnW;
        if (rightPanelWidth < 330) {
            searchBtnW = Math.max(36, Math.min(48, (int) (rightPanelWidth * 0.16f)));
            sourceBtnW = Math.max(44, Math.min(66, (int) (rightPanelWidth * 0.22f)));
            catBtnW = Math.max(46, Math.min(70, (int) (rightPanelWidth * 0.23f)));
        } else {
            searchBtnW = 54;
            sourceBtnW = Math.min(92, (int) (rightPanelWidth * 0.24f));
            catBtnW = Math.min(104, (int) (rightPanelWidth * 0.27f));
        }

        int fieldW = rightPanelWidth - searchBtnW - sourceBtnW - catBtnW - totalGaps;
        if (fieldW < 56) {
            int deficit = 56 - fieldW;
            int trimCat = Math.min(deficit / 2, Math.max(0, catBtnW - 38));
            catBtnW -= trimCat;
            deficit -= trimCat;
            int trimSrc = Math.min(deficit, Math.max(0, sourceBtnW - 36));
            sourceBtnW -= trimSrc;
            fieldW = Math.max(40, rightPanelWidth - searchBtnW - sourceBtnW - catBtnW - totalGaps);
        }

        final int finalFieldW = fieldW;
        final String trimmedSuggestion = trimWithEllipsis("Search 1.16.5 Fabric mods...", Math.max(12, finalFieldW - 8));

        this.searchField = new TextFieldWidget(
                this.textRenderer,
                contentX1, barY, finalFieldW, 20,
                new LiteralText("Search mods")
        );
        this.searchField.setMaxLength(120);
        this.searchField.setText(this.searchQuery);
        this.searchField.setSuggestion(this.searchQuery.isEmpty() ? trimmedSuggestion : "");
        this.searchField.setChangedListener(text -> {
            this.searchQuery = text;
            this.searchField.setSuggestion(text.isEmpty() ? trimmedSuggestion : "");
        });
        this.addChild(this.searchField);

        int x = contentX1 + finalFieldW + gap;
        String searchLabel = searchBtnW < 46 ? "Go" : "Search";
        this.addButton(new ButtonWidget(
                x, barY, searchBtnW, 20,
                new LiteralText(searchLabel),
                btn -> performSearch()
        ));

        x += searchBtnW + gap;
        final int finalSourceBtnW = sourceBtnW;
        this.addButton(new ButtonWidget(
                x, barY, finalSourceBtnW, 20,
                new LiteralText(formatSourceButtonLabel(finalSourceBtnW)),
                btn -> {
                    selectedSource = selectedSource.next();
                    btn.setMessage(new LiteralText(formatSourceButtonLabel(finalSourceBtnW)));
                    browseScrollOffset = 0;
                    performSearch();
                }
        ));

        x += finalSourceBtnW + gap;
        final int finalCatBtnW = Math.max(36, Math.min(catBtnW, contentX2 - x));
        this.addButton(new ButtonWidget(
                x, barY, finalCatBtnW, 20,
                new LiteralText(formatCategoryButtonLabel(finalCatBtnW)),
                btn -> {
                    selectedCategory = selectedCategory.next();
                    btn.setMessage(new LiteralText(formatCategoryButtonLabel(finalCatBtnW)));
                    browseScrollOffset = 0;
                    performSearch();
                }
        ));
    }

    private String formatSourceButtonLabel(int buttonWidth) {
        if (buttonWidth < 68) {
            String compact = selectedSource == ModSource.ALL ? "Src" : selectedSource.getLabel();
            return trimWithEllipsis(compact, Math.max(16, buttonWidth - 8));
        }
        return trimWithEllipsis("Src: " + selectedSource.getLabel(), Math.max(16, buttonWidth - 8));
    }

    private String formatCategoryButtonLabel(int buttonWidth) {
        if (buttonWidth < 68) {
            String compact = selectedCategory == ModCategory.ALL ? "Cat" : selectedCategory.getLabel();
            return trimWithEllipsis(compact, Math.max(16, buttonWidth - 8));
        }
        return trimWithEllipsis("Cat: " + selectedCategory.getLabel(), Math.max(16, buttonWidth - 8));
    }

    private void initInstalledWidgets() {
        int barY = contentY1 + 20;
        int btnW = Math.min(92, Math.max(66, contentX2 - contentX1));
        this.addButton(new ButtonWidget(
                contentX1, barY, btnW, 20,
                new LiteralText(btnW < 82 ? "Refresh" : "Refresh Mods"),
                btn -> {
                    this.installedMods = ModHubClient.getInstalledModsManager().scanMods();
                    this.installedScrollOffset = 0;
                    syncToggleAnimationTargets();
                    ModHubClient.getModInstaller().setStatusMessage(
                            "Scanned /mods: " + ModHubClient.getInstalledModsManager().getEnabledModCount() + " enabled mod(s)."
                    );
                }
        ));
    }

    private void initSettingsWidgets() {
        ModHubConfig config = ModHubClient.getConfig();
        int cardX = contentX1 + 10;
        int y = contentY1 + 52;
        int innerAvail = Math.max(130, (contentX2 - contentX1) - 20);
        int saveW = innerAvail < 230 ? 44 : 54;
        int clearW = innerAvail < 230 ? 44 : 50;
        int gap = 4;
        int fieldW = Math.max(60, Math.min(300, innerAvail - saveW - clearW - gap * 2));
        final String keySuggestion = trimWithEllipsis("Paste CurseForge API key...", Math.max(12, fieldW - 8));

        this.apiKeyField = new TextFieldWidget(
                this.textRenderer,
                cardX, y, fieldW, 20,
                new LiteralText("CurseForge API Key")
        );
        this.apiKeyField.setMaxLength(256);
        this.apiKeyField.setText(config.getTrimmedCurseForgeApiKey());
        this.apiKeyField.setSuggestion(config.hasCurseForgeApiKey() ? "" : keySuggestion);
        this.apiKeyField.setChangedListener(text ->
                this.apiKeyField.setSuggestion(text.trim().isEmpty() ? keySuggestion : "")
        );
        this.addChild(this.apiKeyField);

        this.addButton(new ButtonWidget(
                cardX + fieldW + gap, y, saveW, 20,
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
                cardX + fieldW + gap + saveW + gap, y, clearW, 20,
                new LiteralText("Clear"),
                btn -> {
                    this.apiKeyField.setText("");
                    config.curseForgeApiKey = "";
                    config.save();
                    this.settingsFeedback = "Cleared CurseForge API key.";
                    ModHubClient.getModInstaller().setStatusMessage(this.settingsFeedback);
                }
        ));

        int depY = y + 46;
        int depW = Math.min(224, innerAvail);
        this.addButton(new ButtonWidget(
                cardX, depY, depW, 20,
                new LiteralText(trimWithEllipsis(
                        "Auto-Download Dependencies: " + (config.autoDownloadDependencies ? "ON" : "OFF"),
                        depW - 10
                )),
                btn -> {
                    config.autoDownloadDependencies = !config.autoDownloadDependencies;
                    config.save();
                    btn.setMessage(new LiteralText(trimWithEllipsis(
                            "Auto-Download Dependencies: " + (config.autoDownloadDependencies ? "ON" : "OFF"),
                            depW - 10
                    )));
                    this.settingsFeedback = "Saved dependency setting.";
                }
        ));
    }

    private void switchTab(Tab target) {
        if (this.activeTab == target) {
            return;
        }
        this.activeTab = target;
        if (target == Tab.BROWSE) {
            this.browseScrollOffset = 0;
        } else if (target == Tab.INSTALLED) {
            this.installedScrollOffset = 0;
        }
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
            int totalHits = 0;

            if (source == ModSource.ALL || source == ModSource.MODRINTH) {
                try {
                    ModrinthApi.SearchResultPage page = ModrinthApi.searchMods(query, category, limit);
                    combined.addAll(page.mods);
                    totalHits += page.totalHits;
                } catch (Exception e) {
                    ModHubClient.LOGGER.warn("Modrinth search failed", e);
                    errors.add("Modrinth: " + e.getMessage());
                }
            }

            if ((source == ModSource.ALL || source == ModSource.CURSEFORGE) && !cfKey.isEmpty()) {
                try {
                    CurseForgeApi.SearchResultPage page = CurseForgeApi.searchMods(query, category, limit, cfKey);
                    combined.addAll(page.mods);
                    totalHits += page.totalCount;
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

            return new SearchOutcome(combined, Math.max(combined.size(), totalHits), errors);
        }).thenAccept(outcome -> {
            if (this.client != null) {
                this.client.execute(() -> {
                    if (gen != searchGeneration.get()) {
                        return;
                    }
                    this.isSearching = false;
                    this.browseResults = outcome.results;
                    this.totalBrowseHits = outcome.totalHits;
                    this.browseScrollOffset = 0;

                    if (!outcome.errors.isEmpty() && outcome.results.isEmpty()) {
                        ModHubClient.getModInstaller().setStatusMessage("Search error: " + outcome.errors.get(0));
                    } else if (source == ModSource.CURSEFORGE && cfKey.isEmpty()) {
                        ModHubClient.getModInstaller().setStatusMessage(
                                "Add a free CurseForge API key in Settings & API to browse CurseForge."
                        );
                    } else if (ModHubClient.hasPendingChanges()) {
                        ModHubClient.getModInstaller().setStatusMessage(ModHubClient.PENDING_CHANGES_HINT);
                    } else {
                        ModHubClient.getModInstaller().setStatusMessage(
                                "Found " + formatCountWithCommas(outcome.totalHits) + " mod(s) for 1.16.5 Fabric."
                        );
                    }
                });
            }
        });
    }

    private int getBrowseListTop() {
        boolean showCfHint = !ModHubClient.getConfig().hasCurseForgeApiKey()
                && (selectedSource == ModSource.ALL || selectedSource == ModSource.CURSEFORGE);
        return contentY1 + 44 + (showCfHint ? 22 : 0);
    }

    private int getInstalledListTop() {
        return contentY1 + 44;
    }

    private int getMaxBrowseScrollOffset() {
        int listTop = getBrowseListTop();
        int viewportH = Math.max(1, contentY2 - listTop - 6);
        int totalH = browseResults.size() * BROWSE_ROW_HEIGHT;
        return Math.max(0, totalH - viewportH);
    }

    private int getMaxInstalledScrollOffset() {
        int listTop = getInstalledListTop();
        int viewportH = Math.max(1, contentY2 - listTop - 6);
        int totalH = installedMods.size() * INSTALLED_ROW_HEIGHT;
        return Math.max(0, totalH - viewportH);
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

        // Bottom dynamic status footer inside shell
        renderFooter(matrices);

        super.render(matrices, mouseX, mouseY, delta);
    }

    private void renderSidebar(MatrixStack matrices, int mouseX, int mouseY) {
        int sbX1 = shellX1 + 1;
        int sbY1 = shellY1 + 4;
        int sbX2 = shellX1 + sidebarWidth;
        int sbY2 = shellY2 - 1;
        int sbInnerW = Math.max(60, sbX2 - sbX1 - 16);

        DrawableHelper.fill(matrices, sbX1, sbY1, sbX2, sbY2, COLOR_SIDEBAR_BG);
        DrawableHelper.fill(matrices, sbX2, sbY1, sbX2 + 1, sbY2, COLOR_BORDER);

        // App Title: MODHUB + 1.16.5 pill (auto-fits narrow sidebar)
        this.textRenderer.drawWithShadow(matrices, "\u00A7lMODHUB", sbX1 + 10, sbY1 + 10, COLOR_TEXT_PRIMARY);
        int pillX1 = sbX1 + 58;
        int pillY1 = sbY1 + 8;
        if (pillX1 + 38 <= sbX2 - 6) {
            drawRoundedPanel(matrices, pillX1, pillY1, pillX1 + 38, pillY1 + 12, 0x3306B6D4, 0x8806B6D4);
            this.textRenderer.drawWithShadow(matrices, "1.16.5", pillX1 + 4, pillY1 + 2, 0xFF67E8F9);
        }
        String subtitle = trimWithEllipsis("Fabric Client Store", sbInnerW);
        this.textRenderer.drawWithShadow(matrices, subtitle, sbX1 + 10, sbY1 + 23, COLOR_TEXT_SECONDARY);

        DrawableHelper.fill(matrices, sbX1 + 8, sbY1 + 36, sbX2 - 8, sbY1 + 37, COLOR_BORDER);

        // 3 Sidebar Tabs
        int tabStartY = sbY1 + 44;
        int tabH = 26;
        int tabGap = 5;

        renderSidebarTab(
                matrices, sbX1 + 6, tabStartY, sbX2 - 6, tabStartY + tabH,
                sidebarWidth < 120 ? "Discover" : "Discover Store",
                totalBrowseHits > 0 ? formatCompactCount(totalBrowseHits) : "",
                COLOR_CYAN,
                activeTab == Tab.BROWSE,
                mouseX, mouseY
        );

        int tab2Y = tabStartY + tabH + tabGap;
        int enabledCount = ModHubClient.getInstalledModsManager().getEnabledModCount();
        renderSidebarTab(
                matrices, sbX1 + 6, tab2Y, sbX2 - 6, tab2Y + tabH,
                sidebarWidth < 120 ? "Installed" : "Installed Mods",
                String.valueOf(enabledCount),
                COLOR_EMERALD,
                activeTab == Tab.INSTALLED,
                mouseX, mouseY
        );

        int tab3Y = tab2Y + tabH + tabGap;
        boolean hasCfKey = ModHubClient.getConfig().hasCurseForgeApiKey();
        renderSidebarTab(
                matrices, sbX1 + 6, tab3Y, sbX2 - 6, tab3Y + tabH,
                sidebarWidth < 120 ? "Settings" : "Settings & API",
                hasCfKey ? "CF" : "MR",
                hasCfKey ? COLOR_AMBER : COLOR_SLATE_MUTED,
                activeTab == Tab.SETTINGS,
                mouseX, mouseY
        );

        // Universal bottom-left "Close ModHub" / "Close to Apply" button
        int btnX1 = sbX1 + 8;
        int btnX2 = sbX2 - 8;
        int btnY2 = sbY2 - 8;
        int btnY1 = btnY2 - 26;
        boolean hasPending = ModHubClient.hasPendingChanges();
        boolean btnHover = mouseX >= btnX1 && mouseX <= btnX2 && mouseY >= btnY1 && mouseY <= btnY2;

        if (hasPending) {
            double wave = 0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 260.0);
            int glowAlpha = (int) (70 + wave * 95);
            int glowColor = (glowAlpha << 24) | (COLOR_EMERALD & 0x00FFFFFF);
            int fillColor = blendColors(COLOR_TEAL, COLOR_EMERALD, (float) (btnHover ? 0.9 : wave * 0.65));

            DrawableHelper.fill(matrices, btnX1 - 2, btnY1 - 2, btnX2 + 2, btnY2 + 2, glowColor);
            drawRoundedPanel(matrices, btnX1, btnY1, btnX2, btnY2, fillColor, COLOR_TEAL_LIGHT);

            String label = trimWithEllipsis("\u00A7lClose to Apply", Math.max(30, btnX2 - btnX1 - 8));
            int lw = this.textRenderer.getWidth(label);
            this.textRenderer.drawWithShadow(matrices, label, btnX1 + (btnX2 - btnX1 - lw) / 2.0f, btnY1 + 9, COLOR_TEXT_PRIMARY);
        } else {
            int fillColor = btnHover ? 0xFF263248 : 0xFF1A2333;
            drawRoundedPanel(matrices, btnX1, btnY1, btnX2, btnY2, fillColor, btnHover ? COLOR_BORDER_HOVER : COLOR_BORDER);
            String label = trimWithEllipsis("Close ModHub", Math.max(30, btnX2 - btnX1 - 8));
            int lw = this.textRenderer.getWidth(label);
            this.textRenderer.drawWithShadow(matrices, label, btnX1 + (btnX2 - btnX1 - lw) / 2.0f, btnY1 + 9, COLOR_TEXT_SECONDARY);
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

        if (active) {
            this.fillGradient(matrices, x1, y1 + 3, x1 + 3, y2 - 3, COLOR_CYAN, COLOR_INDIGO);
        }

        int badgeReserve = 0;
        if (badge != null && !badge.isEmpty()) {
            int bw = Math.max(18, this.textRenderer.getWidth(badge) + 8);
            int bx2 = x2 - 5;
            int bx1 = bx2 - bw;
            int by1 = y1 + 6;
            int by2 = y2 - 6;
            int pillBg = (0x33 << 24) | (badgeColor & 0x00FFFFFF);
            int pillBorder = (0xAA << 24) | (badgeColor & 0x00FFFFFF);
            drawRoundedPanel(matrices, bx1, by1, bx2, by2, pillBg, pillBorder);
            int tw = this.textRenderer.getWidth(badge);
            this.textRenderer.drawWithShadow(matrices, badge, bx1 + (bw - tw) / 2.0f, by1 + 3, COLOR_TEXT_PRIMARY);
            badgeReserve = bw + 10;
        }

        int textColor = active ? COLOR_TEXT_PRIMARY : (hovered ? 0xFFE2E8F0 : COLOR_TEXT_SECONDARY);
        int maxLabelW = Math.max(20, (x2 - x1) - 12 - badgeReserve);
        String fittedLabel = trimWithEllipsis(label, maxLabelW);
        this.textRenderer.drawWithShadow(matrices, fittedLabel, x1 + 8, y1 + 9, textColor);
    }

    private void renderBrowseTab(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        String headerTitle = "\u00A7lDiscover Store";
        this.textRenderer.drawWithShadow(matrices, headerTitle, contentX1, contentY1 + 3, COLOR_TEXT_PRIMARY);

        int subX = contentX1 + this.textRenderer.getWidth(headerTitle) + 8;
        int subMaxW = contentX2 - subX - 2;
        if (subMaxW > 24) {
            String subText = trimWithEllipsis("Modrinth v2 + CurseForge Core v1", subMaxW);
            this.textRenderer.drawWithShadow(matrices, subText, subX, contentY1 + 3, COLOR_TEXT_SECONDARY);
        }

        if (this.searchField != null) {
            this.searchField.render(matrices, mouseX, mouseY, delta);
        }

        boolean showCfHint = !ModHubClient.getConfig().hasCurseForgeApiKey()
                && (selectedSource == ModSource.ALL || selectedSource == ModSource.CURSEFORGE);

        if (showCfHint) {
            int hintTop = contentY1 + 44;
            drawRoundedPanel(matrices, contentX1, hintTop, contentX2, hintTop + 18, 0xCC292012, 0x88F59E0B);
            DrawableHelper.fill(matrices, contentX1 + 1, hintTop + 2, contentX1 + 4, hintTop + 16, COLOR_AMBER);
            String hint = trimWithEllipsis(
                    "CurseForge API key not set — showing Modrinth results. Add a free key in Settings & API.",
                    Math.max(40, contentX2 - contentX1 - 16)
            );
            this.textRenderer.drawWithShadow(matrices, hint, contentX1 + 10, hintTop + 5, COLOR_TEXT_HINT);
        }

        int listTop = getBrowseListTop();
        int listBottom = contentY2;
        drawRoundedPanel(matrices, contentX1, listTop, contentX2, listBottom, 0x88090D16, COLOR_BORDER);

        if (isSearching) {
            String msg = trimWithEllipsis("Searching Modrinth & CurseForge...", Math.max(40, contentX2 - contentX1 - 24));
            this.textRenderer.drawWithShadow(matrices, msg, contentX1 + 12, listTop + 14, COLOR_TEXT_SECONDARY);
            return;
        }

        if (browseResults.isEmpty()) {
            String emptyMsg = (selectedSource == ModSource.CURSEFORGE && !ModHubClient.getConfig().hasCurseForgeApiKey())
                    ? "CurseForge requires a free API key. Open Settings & API to paste yours, or switch Src to All/Modrinth."
                    : "No matching 1.16.5 Fabric mods found. Try a different search or filter.";
            this.textRenderer.drawWithShadow(
                    matrices,
                    trimWithEllipsis(emptyMsg, Math.max(40, contentX2 - contentX1 - 24)),
                    contentX1 + 12, listTop + 14, COLOR_TEXT_SECONDARY
            );
            return;
        }

        int maxScroll = getMaxBrowseScrollOffset();
        browseScrollOffset = Math.max(0.0, Math.min((double) maxScroll, browseScrollOffset));
        int scrollPx = (int) Math.round(browseScrollOffset);

        ModInstaller installer = ModHubClient.getModInstaller();
        int rowX1 = contentX1 + 5;
        int rowX2 = contentX2 - (maxScroll > 0 ? 13 : 5);
        int viewportH = Math.max(1, listBottom - listTop - 6);
        int totalContentH = browseResults.size() * BROWSE_ROW_HEIGHT;
        int cardWidth = rowX2 - rowX1;
        int btnW = cardWidth < 260 ? 58 : 74;
        int btnH = 22;

        enableListScissor(contentX1 + 1, listTop + 1, contentX2 - 1, listBottom - 1);
        for (int i = 0; i < browseResults.size(); i++) {
            int y1 = listTop + 4 + i * BROWSE_ROW_HEIGHT - scrollPx;
            int y2 = y1 + BROWSE_ROW_HEIGHT - 5;
            if (y2 < listTop || y1 > listBottom) {
                continue;
            }

            ModEntry entry = browseResults.get(i);
            boolean hovered = mouseX >= rowX1 && mouseX <= rowX2
                    && mouseY >= Math.max(listTop, y1) && mouseY <= Math.min(listBottom, y2);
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
            int btnX1 = rowX2 - btnW - 6;
            int btnY1 = y1 + (y2 - y1 - btnH) / 2;
            int btnX2 = btnX1 + btnW;
            int btnY2 = btnY1 + btnH;

            int textX = frameX + ICON_SIZE + 10;
            int maxTextWidth = Math.max(24, rowX2 - textX - btnW - 12);

            // Source pill badge (compact on narrow windows)
            boolean isMr = entry.getSource() == ModSource.MODRINTH;
            String sourceText = cardWidth < 280 ? (isMr ? "MR" : "CF") : (isMr ? "MODRINTH" : "CURSEFORGE");
            int sourceColor = isMr ? COLOR_EMERALD : COLOR_AMBER;
            int pillW = this.textRenderer.getWidth(sourceText) + 8;

            boolean showPill = maxTextWidth > pillW + 44;
            int titleMaxW = showPill ? (maxTextWidth - pillW - 6) : maxTextWidth;
            String boldTitle = "\u00A7l" + trimWithEllipsis(entry.getTitle(), titleMaxW);
            this.textRenderer.drawWithShadow(matrices, boldTitle, textX, y1 + 7, COLOR_TEXT_PRIMARY);

            if (showPill) {
                int pillX1 = textX + this.textRenderer.getWidth(boldTitle) + 5;
                if (pillX1 + pillW <= btnX1 - 4) {
                    int pillBg = (0x33 << 24) | (sourceColor & 0x00FFFFFF);
                    int pillBorder = (0xCC << 24) | (sourceColor & 0x00FFFFFF);
                    drawRoundedPanel(matrices, pillX1, y1 + 5, pillX1 + pillW, y1 + 17, pillBg, pillBorder);
                    this.textRenderer.drawWithShadow(matrices, sourceText, pillX1 + 4, y1 + 7, sourceColor);
                }
            }

            // Author + Formatted Download Count
            String metaLine = "by " + entry.getAuthor() + "  \u2022  " + entry.getFormattedDownloads() + " downloads";
            this.textRenderer.drawWithShadow(
                    matrices,
                    trimWithEllipsis(metaLine, maxTextWidth),
                    textX, y1 + 20, 0xFFCBD5E1
            );

            // 1-line trimmed description
            String descLine = trimWithEllipsis(entry.getDescription(), maxTextWidth);
            this.textRenderer.drawWithShadow(matrices, descLine, textX, y1 + 33, COLOR_TEXT_SECONDARY);

            // Inline Install button with live animated progress bar while downloading
            boolean installing = installer.isInstalling(entry);
            boolean installed = !installing && installer.isLikelyInstalled(entry);
            boolean btnHover = mouseX >= btnX1 && mouseX <= btnX2
                    && mouseY >= Math.max(listTop, btnY1) && mouseY <= Math.min(listBottom, btnY2);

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
                String lbl = trimWithEllipsis("Installed", btnW - 6);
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
        RenderSystem.disableScissor();

        if (maxScroll > 0) {
            renderScrollbar(matrices, contentX2 - 8, listTop + 4, listBottom - 4,
                    totalContentH, viewportH, scrollPx, maxScroll, mouseX, mouseY);
        }
    }

    private void renderInstalledTab(MatrixStack matrices, int mouseX, int mouseY) {
        InstalledModsManager mgr = ModHubClient.getInstalledModsManager();
        int enabledCount = mgr.getEnabledModCount();
        int disabledCount = mgr.getDisabledModCount();

        String titleHeader = "\u00A7lInstalled Mods";
        this.textRenderer.drawWithShadow(matrices, titleHeader, contentX1, contentY1 + 3, COLOR_TEXT_PRIMARY);

        int summaryX = contentX1 + this.textRenderer.getWidth(titleHeader) + 8;
        int summaryMaxW = contentX2 - summaryX - 2;
        if (summaryMaxW > 24) {
            String summaryText = disabledCount > 0
                    ? ("Enabled: " + enabledCount + " (" + disabledCount + " disabled)")
                    : ("Enabled: " + enabledCount);
            this.textRenderer.drawWithShadow(matrices, trimWithEllipsis(summaryText, summaryMaxW),
                    summaryX, contentY1 + 3, COLOR_EMERALD);
        }

        int refreshBtnW = Math.min(92, Math.max(66, contentX2 - contentX1));
        int folderX = contentX1 + refreshBtnW + 8;
        int folderMaxW = contentX2 - folderX - 2;
        if (folderMaxW > 30) {
            String folderText = trimWithEllipsis(
                    mgr.getModsDir().toAbsolutePath().toString(),
                    folderMaxW
            );
            this.textRenderer.drawWithShadow(matrices, folderText, folderX, contentY1 + 26, COLOR_TEXT_SECONDARY);
        }

        int listTop = getInstalledListTop();
        int listBottom = contentY2;
        drawRoundedPanel(matrices, contentX1, listTop, contentX2, listBottom, 0x88090D16, COLOR_BORDER);

        if (installedMods.isEmpty()) {
            this.textRenderer.drawWithShadow(
                    matrices,
                    trimWithEllipsis("No .jar or .jar.disabled files found in /mods.", Math.max(40, contentX2 - contentX1 - 24)),
                    contentX1 + 12, listTop + 14, COLOR_TEXT_SECONDARY
            );
            return;
        }

        int maxScroll = getMaxInstalledScrollOffset();
        installedScrollOffset = Math.max(0.0, Math.min((double) maxScroll, installedScrollOffset));
        int scrollPx = (int) Math.round(installedScrollOffset);

        int rowX1 = contentX1 + 5;
        int rowX2 = contentX2 - (maxScroll > 0 ? 13 : 5);
        int viewportH = Math.max(1, listBottom - listTop - 6);
        int totalContentH = installedMods.size() * INSTALLED_ROW_HEIGHT;
        int cardWidth = rowX2 - rowX1;
        int delW = cardWidth < 260 ? 44 : 54;
        int delH = 20;
        int pillW = cardWidth < 260 ? 40 : 46;
        int pillH = 18;

        enableListScissor(contentX1 + 1, listTop + 1, contentX2 - 1, listBottom - 1);
        for (int i = 0; i < installedMods.size(); i++) {
            int y1 = listTop + 4 + i * INSTALLED_ROW_HEIGHT - scrollPx;
            int y2 = y1 + INSTALLED_ROW_HEIGHT - 5;
            if (y2 < listTop || y1 > listBottom) {
                continue;
            }

            InstalledModFile mod = installedMods.get(i);
            boolean hovered = mouseX >= rowX1 && mouseX <= rowX2
                    && mouseY >= Math.max(listTop, y1) && mouseY <= Math.min(listBottom, y2);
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
            int delX2 = rowX2 - 6;
            int delX1 = delX2 - delW;
            int delY1 = y1 + (y2 - y1 - delH) / 2;
            int delY2 = delY1 + delH;

            int pillX2 = delX1 - 6;
            int pillX1 = pillX2 - pillW;
            int pillY1 = y1 + (y2 - y1 - pillH) / 2;
            int pillY2 = pillY1 + pillH;

            int textX = frameX + ICON_SIZE + 10;
            int textMaxW = Math.max(24, pillX1 - textX - 8);

            String title = "\u00A7l" + mod.getDisplayName() + (mod.getVersion().isEmpty() ? "" : "\u00A7r  v" + mod.getVersion());
            this.textRenderer.drawWithShadow(
                    matrices,
                    trimWithEllipsis(title, textMaxW),
                    textX, y1 + 10,
                    mod.isEnabled() ? COLOR_TEXT_PRIMARY : COLOR_TEXT_SECONDARY
            );

            String sub = mod.getFileName() + "  \u2022  " + mod.getFormattedSize();
            this.textRenderer.drawWithShadow(
                    matrices,
                    trimWithEllipsis(sub, textMaxW),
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

            boolean pillHover = mouseX >= pillX1 && mouseX <= pillX2
                    && mouseY >= Math.max(listTop, pillY1) && mouseY <= Math.min(listBottom, pillY2);
            int trackColor = blendColors(COLOR_SLATE_MUTED, COLOR_EMERALD, currentSlide);
            drawRoundedPanel(matrices, pillX1, pillY1, pillX2, pillY2, trackColor, pillHover ? COLOR_BORDER_HOVER : COLOR_BORDER);

            String stateTxt = mod.isEnabled() ? "ON" : "OFF";
            int stateX = mod.isEnabled() ? (pillX1 + 4) : (pillX2 - this.textRenderer.getWidth(stateTxt) - 4);
            this.textRenderer.drawWithShadow(matrices, stateTxt, stateX, pillY1 + 5, COLOR_TEXT_PRIMARY);

            int knobSize = pillH - 4;
            int knobMinX = pillX1 + 2;
            int knobMaxX = pillX2 - knobSize - 2;
            int knobX = knobMinX + Math.round((knobMaxX - knobMinX) * currentSlide);
            drawRoundedPanel(matrices, knobX, pillY1 + 2, knobX + knobSize, pillY2 - 2, COLOR_TEXT_PRIMARY, 0xFFCBD5E1);

            // Delete button
            boolean delHover = mouseX >= delX1 && mouseX <= delX2
                    && mouseY >= Math.max(listTop, delY1) && mouseY <= Math.min(listBottom, delY2);
            drawRoundedPanel(
                    matrices, delX1, delY1, delX2, delY2,
                    delHover ? COLOR_CRIMSON : 0xCC7F1D1D,
                    delHover ? 0xFFFCA5A5 : 0xAAEF4444
            );
            String delLabel = delW < 48 ? "Del" : "Delete";
            int dlw = this.textRenderer.getWidth(delLabel);
            this.textRenderer.drawWithShadow(matrices, delLabel, delX1 + (delW - dlw) / 2.0f, delY1 + 6, COLOR_TEXT_PRIMARY);
        }
        RenderSystem.disableScissor();

        if (maxScroll > 0) {
            renderScrollbar(matrices, contentX2 - 8, listTop + 4, listBottom - 4,
                    totalContentH, viewportH, scrollPx, maxScroll, mouseX, mouseY);
        }
    }

    private void renderSettingsTab(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        String titleHeader = "\u00A7lSettings & API";
        this.textRenderer.drawWithShadow(matrices, titleHeader, contentX1, contentY1 + 3, COLOR_TEXT_PRIMARY);
        int subX = contentX1 + this.textRenderer.getWidth(titleHeader) + 8;
        int subMaxW = contentX2 - subX - 2;
        if (subMaxW > 24) {
            this.textRenderer.drawWithShadow(matrices, trimWithEllipsis("Saved in config/modhub.json", subMaxW),
                    subX, contentY1 + 3, COLOR_TEXT_SECONDARY);
        }

        int cardTop = contentY1 + 22;
        drawRoundedPanel(matrices, contentX1, cardTop, contentX2, contentY2, COLOR_CARD_BG, COLOR_BORDER);

        int innerX = contentX1 + 10;
        int maxW = Math.max(60, contentX2 - contentX1 - 20);
        this.textRenderer.drawWithShadow(matrices, trimWithEllipsis("CurseForge Core API v1 Key:", maxW),
                innerX, contentY1 + 36, COLOR_TEXT_PRIMARY);

        if (this.apiKeyField != null) {
            this.apiKeyField.render(matrices, mouseX, mouseY, delta);
        }

        this.textRenderer.drawWithShadow(
                matrices,
                trimWithEllipsis("Leave blank to browse Modrinth cleanly. Get a free key at console.curseforge.com.", maxW),
                innerX, contentY1 + 78, COLOR_TEXT_SECONDARY
        );

        int infoY = contentY1 + 130;
        this.textRenderer.drawWithShadow(
                matrices,
                trimWithEllipsis("Mods Folder: " + ModHubClient.getInstalledModsManager().getModsDir().toAbsolutePath(), maxW),
                innerX, infoY, COLOR_TEXT_SECONDARY
        );
        this.textRenderer.drawWithShadow(
                matrices,
                trimWithEllipsis("Config File: " + ModHubConfig.getConfigPath().toAbsolutePath(), maxW),
                innerX, infoY + 14, COLOR_TEXT_SECONDARY
        );

        if (!settingsFeedback.isEmpty()) {
            this.textRenderer.drawWithShadow(matrices, trimWithEllipsis(settingsFeedback, maxW),
                    innerX, infoY + 34, COLOR_EMERALD);
        }
    }

    private void renderFooter(MatrixStack matrices) {
        int footerX1 = shellX1 + sidebarWidth + 1;
        int footerX2 = shellX2 - 1;
        int footerTop = this.footerY - 5;
        int footerBottom = shellY2 - 1;

        DrawableHelper.fill(matrices, footerX1, footerTop, footerX2, footerBottom, 0xEE0B101D);
        DrawableHelper.fill(matrices, footerX1, footerTop, footerX2, footerTop + 1, COLOR_BORDER);

        ModInstaller installer = ModHubClient.getModInstaller();
        String status;
        int textColor = COLOR_TEXT_PRIMARY;
        if (installer.isBusy()) {
            status = installer.getActiveDownloadFooterText();
            textColor = COLOR_TEAL_LIGHT;
        } else {
            status = installer.getStatusMessage();
            if (status == null || status.isEmpty()) {
                status = ModHubClient.hasPendingChanges()
                        ? ModHubClient.PENDING_CHANGES_HINT
                        : ("Found " + formatCountWithCommas(totalBrowseHits) + " mod(s) for 1.16.5 Fabric.");
            }
            if (ModHubClient.PENDING_CHANGES_HINT.equals(status)) {
                textColor = COLOR_TEAL_LIGHT;
            }
        }

        int statusMaxW = Math.max(40, footerX2 - footerX1 - 18);
        this.textRenderer.drawWithShadow(
                matrices,
                trimWithEllipsis(status, statusMaxW),
                footerX1 + 8, this.footerY, textColor
        );
    }

    private void enableListScissor(int x1, int y1, int x2, int y2) {
        if (this.client == null) {
            return;
        }
        double scale = this.client.getWindow().getScaleFactor();
        int fbHeight = this.client.getWindow().getFramebufferHeight();
        int sx = (int) Math.floor(x1 * scale);
        int sy = (int) Math.floor(fbHeight - y2 * scale);
        int sw = Math.max(0, (int) Math.ceil((x2 - x1) * scale));
        int sh = Math.max(0, (int) Math.ceil((y2 - y1) * scale));
        RenderSystem.enableScissor(sx, sy, sw, sh);
    }

    private String trimWithEllipsis(String text, int maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0) {
            return "";
        }
        if (this.textRenderer.getWidth(text) <= maxWidth) {
            return text;
        }
        int ellipsisW = this.textRenderer.getWidth("...");
        if (maxWidth <= ellipsisW) {
            return this.textRenderer.trimToWidth(text, maxWidth);
        }
        return this.textRenderer.trimToWidth(text, maxWidth - ellipsisW) + "...";
    }

    private static String formatCompactCount(int count) {
        if (count >= 1000000) {
            return String.format(Locale.ROOT, "%.1fM", count / 1000000.0);
        }
        if (count >= 1000) {
            return String.format(Locale.ROOT, "%.1fK", count / 1000.0);
        }
        return String.valueOf(count);
    }

    private static String formatCountWithCommas(int count) {
        return String.format(Locale.ROOT, "%,d", count);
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

    private void renderScrollbar(
            MatrixStack matrices,
            int x1, int y1, int y2,
            int totalContentH, int viewportH,
            int scrollOffset, int maxScroll,
            int mouseX, int mouseY
    ) {
        if (maxScroll <= 0 || totalContentH <= 0) {
            return;
        }
        int x2 = x1 + 6;
        int trackH = Math.max(16, y2 - y1);
        DrawableHelper.fill(matrices, x1, y1, x2, y2, 0x881E293B);

        int thumbH = Math.max(22, Math.round((float) viewportH / (float) totalContentH * trackH));
        int thumbRange = Math.max(1, trackH - thumbH);
        int thumbY = y1 + Math.round((float) scrollOffset / (float) maxScroll * thumbRange);
        boolean active = draggingScrollbar || (mouseX >= x1 - 3 && mouseX <= x2 + 3 && mouseY >= y1 && mouseY <= y2);
        this.fillGradient(
                matrices, x1, thumbY, x2, thumbY + thumbH,
                active ? 0xFF38BDF8 : COLOR_CYAN,
                active ? 0xFF818CF8 : COLOR_INDIGO
        );
    }

    private void drawRoundedPanel(MatrixStack matrices, int x1, int y1, int x2, int y2, int fillColor, int borderColor) {
        if (x2 - x1 < 4 || y2 - y1 < 4) {
            DrawableHelper.fill(matrices, x1, y1, x2, y2, fillColor);
            return;
        }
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
            if (handleSidebarClick(mouseX, mouseY)) {
                return true;
            }
            if (activeTab == Tab.BROWSE || activeTab == Tab.INSTALLED) {
                int listTop = activeTab == Tab.BROWSE ? getBrowseListTop() : getInstalledListTop();
                int maxScroll = activeTab == Tab.BROWSE ? getMaxBrowseScrollOffset() : getMaxInstalledScrollOffset();
                if (mouseX >= contentX1 && mouseX <= contentX2 && mouseY >= listTop && mouseY <= contentY2) {
                    if (maxScroll > 0 && mouseX >= contentX2 - 12) {
                        this.draggingScrollbar = true;
                        updateScrollFromScrollbarY(mouseY);
                        return true;
                    }
                    this.dragPending = true;
                    this.isDraggingList = false;
                    this.dragStartX = mouseX;
                    this.dragStartY = mouseY;
                    this.dragLastY = mouseY;
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (button == 0) {
            if (draggingScrollbar) {
                updateScrollFromScrollbarY(mouseY);
                return true;
            }
            if (dragPending) {
                double dx = mouseX - dragStartX;
                double dy = mouseY - dragStartY;
                if (!isDraggingList && (Math.abs(dy) >= DRAG_THRESHOLD_PX || Math.abs(dx) >= DRAG_THRESHOLD_PX)) {
                    isDraggingList = true;
                }
                if (isDraggingList) {
                    double deltaPx = dragLastY - mouseY;
                    dragLastY = mouseY;
                    applyScrollDelta(deltaPx);
                    return true;
                }
            }
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (draggingScrollbar) {
                draggingScrollbar = false;
                return true;
            }
            if (dragPending) {
                boolean wasDragging = isDraggingList;
                dragPending = false;
                isDraggingList = false;
                if (!wasDragging) {
                    if (activeTab == Tab.BROWSE && handleBrowseRowClick(mouseX, mouseY)) {
                        return true;
                    }
                    if (activeTab == Tab.INSTALLED && handleInstalledRowClick(mouseX, mouseY)) {
                        return true;
                    }
                }
                return true;
            }
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void updateScrollFromScrollbarY(double mouseY) {
        int listTop = (activeTab == Tab.BROWSE ? getBrowseListTop() : getInstalledListTop()) + 4;
        int listBottom = contentY2 - 4;
        int trackH = Math.max(1, listBottom - listTop);
        double ratio = Math.max(0.0, Math.min(1.0, (mouseY - listTop) / (double) trackH));
        if (activeTab == Tab.BROWSE) {
            browseScrollOffset = ratio * getMaxBrowseScrollOffset();
        } else if (activeTab == Tab.INSTALLED) {
            installedScrollOffset = ratio * getMaxInstalledScrollOffset();
        }
    }

    private void applyScrollDelta(double deltaPx) {
        if (activeTab == Tab.BROWSE) {
            double max = getMaxBrowseScrollOffset();
            browseScrollOffset = Math.max(0.0, Math.min(max, browseScrollOffset + deltaPx));
        } else if (activeTab == Tab.INSTALLED) {
            double max = getMaxInstalledScrollOffset();
            installedScrollOffset = Math.max(0.0, Math.min(max, installedScrollOffset + deltaPx));
        }
    }

    private boolean handleSidebarClick(double mouseX, double mouseY) {
        int sbX1 = shellX1 + 1;
        int sbY1 = shellY1 + 4;
        int sbX2 = shellX1 + sidebarWidth;
        int sbY2 = shellY2 - 1;

        if (mouseX < sbX1 || mouseX > sbX2 || mouseY < sbY1 || mouseY > sbY2) {
            return false;
        }

        int tabStartY = sbY1 + 44;
        int tabH = 26;
        int tabGap = 5;

        if (mouseX >= sbX1 + 6 && mouseX <= sbX2 - 6) {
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

        // Universal bottom-left "Close ModHub" / "Close to Apply" button
        int btnX1 = sbX1 + 8;
        int btnX2 = sbX2 - 8;
        int btnY2 = sbY2 - 8;
        int btnY1 = btnY2 - 26;
        if (mouseX >= btnX1 && mouseX <= btnX2 && mouseY >= btnY1 && mouseY <= btnY2) {
            if (ModHubClient.hasPendingChanges()) {
                ModHubClient.scheduleCleanExit();
            } else {
                this.onClose();
            }
            return true;
        }
        return false;
    }

    private boolean handleBrowseRowClick(double mouseX, double mouseY) {
        int listTop = getBrowseListTop();
        int listBottom = contentY2;

        if (mouseX < contentX1 || mouseX > contentX2 || mouseY < listTop || mouseY > listBottom || browseResults.isEmpty()) {
            return false;
        }

        int maxScroll = getMaxBrowseScrollOffset();
        int scrollPx = (int) Math.round(browseScrollOffset);
        int rowX1 = contentX1 + 5;
        int rowX2 = contentX2 - (maxScroll > 0 ? 13 : 5);
        int cardWidth = rowX2 - rowX1;
        int btnW = cardWidth < 260 ? 58 : 74;
        int btnH = 22;
        ModInstaller installer = ModHubClient.getModInstaller();

        for (int i = 0; i < browseResults.size(); i++) {
            int y1 = listTop + 4 + i * BROWSE_ROW_HEIGHT - scrollPx;
            int y2 = y1 + BROWSE_ROW_HEIGHT - 5;
            if (y2 < listTop || y1 > listBottom) {
                continue;
            }

            int btnX1 = rowX2 - btnW - 6;
            int btnY1 = y1 + (y2 - y1 - btnH) / 2;
            int btnX2 = btnX1 + btnW;
            int btnY2 = btnY1 + btnH;

            if (mouseX >= btnX1 && mouseX <= btnX2 && mouseY >= Math.max(listTop, btnY1) && mouseY <= Math.min(listBottom, btnY2)) {
                ModEntry entry = browseResults.get(i);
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
        int listTop = getInstalledListTop();
        int listBottom = contentY2;

        if (mouseX < contentX1 || mouseX > contentX2 || mouseY < listTop || mouseY > listBottom || installedMods.isEmpty()) {
            return false;
        }

        int maxScroll = getMaxInstalledScrollOffset();
        int scrollPx = (int) Math.round(installedScrollOffset);
        int rowX1 = contentX1 + 5;
        int rowX2 = contentX2 - (maxScroll > 0 ? 13 : 5);
        int cardWidth = rowX2 - rowX1;
        int delW = cardWidth < 260 ? 44 : 54;
        int delH = 20;
        int pillW = cardWidth < 260 ? 40 : 46;
        int pillH = 18;
        InstalledModsManager manager = ModHubClient.getInstalledModsManager();

        for (int i = 0; i < installedMods.size(); i++) {
            int y1 = listTop + 4 + i * INSTALLED_ROW_HEIGHT - scrollPx;
            int y2 = y1 + INSTALLED_ROW_HEIGHT - 5;
            if (y2 < listTop || y1 > listBottom) {
                continue;
            }

            int delX2 = rowX2 - 6;
            int delX1 = delX2 - delW;
            int delY1 = y1 + (y2 - y1 - delH) / 2;
            int delY2 = delY1 + delH;

            int pillX2 = delX1 - 6;
            int pillX1 = pillX2 - pillW;
            int pillY1 = y1 + (y2 - y1 - pillH) / 2;
            int pillY2 = pillY1 + pillH;

            InstalledModFile mod = installedMods.get(i);

            if (mouseX >= pillX1 && mouseX <= pillX2 && mouseY >= Math.max(listTop, pillY1) && mouseY <= Math.min(listBottom, pillY2)) {
                String error = manager.toggleMod(mod);
                this.installedMods = manager.getCachedMods();
                if (error != null) {
                    ModHubClient.getModInstaller().setStatusMessage(error);
                } else {
                    ModHubClient.getModInstaller().setStatusMessage(ModHubClient.PENDING_CHANGES_HINT);
                }
                return true;
            }

            if (mouseX >= delX1 && mouseX <= delX2 && mouseY >= Math.max(listTop, delY1) && mouseY <= Math.min(listBottom, delY2)) {
                String error = manager.deleteMod(mod);
                this.installedMods = manager.getCachedMods();
                if (error != null) {
                    ModHubClient.getModInstaller().setStatusMessage(error);
                } else {
                    ModHubClient.getModInstaller().setStatusMessage(ModHubClient.PENDING_CHANGES_HINT);
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (amount != 0.0 && (activeTab == Tab.BROWSE || activeTab == Tab.INSTALLED)) {
            double delta = -amount * WHEEL_SCROLL_STEP_PX;
            if (Math.abs(delta) < 12.0) {
                delta = amount > 0.0 ? -12.0 : 12.0;
            }
            applyScrollDelta(delta);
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
        if (activeTab == Tab.BROWSE || activeTab == Tab.INSTALLED) {
            if (keyCode == GLFW.GLFW_KEY_DOWN) {
                applyScrollDelta(WHEEL_SCROLL_STEP_PX);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_UP) {
                applyScrollDelta(-WHEEL_SCROLL_STEP_PX);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_PAGE_DOWN) {
                applyScrollDelta(WHEEL_SCROLL_STEP_PX * 5.0);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_PAGE_UP) {
                applyScrollDelta(-WHEEL_SCROLL_STEP_PX * 5.0);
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
        final int totalHits;
        final List<String> errors;

        SearchOutcome(List<ModEntry> results, int totalHits, List<String> errors) {
            this.results = results;
            this.totalHits = totalHits;
            this.errors = errors;
        }
    }
}
