package com.example.dimmobspawners.client.screen;

import com.example.dimmobspawners.menu.SpawnerMenu;
import com.example.dimmobspawners.network.SaveSpawnerSettingsPayload;
import com.example.dimmobspawners.spawner.HabitatType;
import com.example.dimmobspawners.spawner.SpawnerCategory;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;

/**
 * Unified multi-step GUI for Mob Spawner Normal, Custom, and All:
 * 1. ROOT: "Size" and "Mob Filter" buttons + live status readout
 * 2. SIZE: Area selector (1x1 up to config max, default 10x10) + Delay & Mobs/Wave + Done
 * 3. HABITAT: Checkboxes for Land, Water, Air + Confirm
 * 4. CHECKLIST: Scrollable tick-mark list grouped by confirmed habitats + Select All / Clear + Done
 *
 * FIX: Preserves draft edits across button clicks and window resizes instead of resetting them in init().
 */
public class SpawnerScreen extends AbstractContainerScreen<SpawnerMenu> {
    private enum Step {
        ROOT,
        SIZE,
        HABITAT,
        CHECKLIST
    }

    private static final int PANEL_W = 280;
    private static final int PANEL_H = 210;
    private static final int LIST_ROW_H = 16;
    private static final int VISIBLE_ROWS = 7;

    private Step currentStep = Step.ROOT;

    // Draft edits committed when clicking Done
    private boolean draftInitialized = false;
    private int draftSize = 10;
    private int draftHabitatMask = HabitatType.ALL_MASK;
    private boolean draftBlacklist = false;
    private int draftDelayTicks = 20;
    private int draftMobsPerWave = 2;
    private final Set<ResourceLocation> draftSelectedMobs = new LinkedHashSet<>();

    private final List<SpawnerMenu.ClientMobEntry> filteredList = new ArrayList<>();
    private int scrollOffset = 0;

    public SpawnerScreen(SpawnerMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = PANEL_W;
        this.imageHeight = PANEL_H;
        this.menu.setOnStateSynced(this::onMenuSynced);
    }

    private void loadDraftFromMenu() {
        this.draftSize = this.menu.getSpawnSize();
        this.draftHabitatMask = this.menu.getHabitatMask();
        this.draftBlacklist = this.menu.isUseBlacklist();
        this.draftDelayTicks = this.menu.getSpawnDelayTicks();
        this.draftMobsPerWave = this.menu.getMobsPerWave();
        this.draftSelectedMobs.clear();
        this.draftSelectedMobs.addAll(this.menu.getSelectedMobs());
        this.draftInitialized = true;
    }

    private void onMenuSynced() {
        // Sync initial state from server without overwriting active user edits on other screens
        if (!this.draftInitialized || this.currentStep == Step.ROOT) {
            loadDraftFromMenu();
        }
        rebuildFilteredList();
        refreshWidgets();
    }

    @Override
    protected void init() {
        super.init();
        if (!this.draftInitialized) {
            loadDraftFromMenu();
        }
        rebuildFilteredList();
        buildCurrentStepWidgets();
    }

    /**
     * Rebuilds only the active buttons without calling init() and without resetting draft selections.
     */
    private void refreshWidgets() {
        clearWidgets();
        buildCurrentStepWidgets();
    }

    private void switchStep(Step next) {
        this.currentStep = next;
        this.scrollOffset = 0;
        if (next == Step.CHECKLIST) {
            rebuildFilteredList();
        }
        refreshWidgets();
    }

    private void rebuildFilteredList() {
        filteredList.clear();
        for (SpawnerMenu.ClientMobEntry entry : menu.getAvailableMobs()) {
            if (entry.habitat().isSelected(draftHabitatMask)) {
                filteredList.add(entry);
            }
        }
        int maxScroll = Math.max(0, filteredList.size() - VISIBLE_ROWS);
        scrollOffset = Mth.clamp(scrollOffset, 0, maxScroll);
    }

    private void buildCurrentStepWidgets() {
        int x = leftPos;
        int y = topPos;

        switch (currentStep) {
            case ROOT -> {
                addRenderableWidget(Button.builder(
                        Component.literal("Size (" + draftSize + "x" + draftSize + ")"),
                        b -> switchStep(Step.SIZE)
                ).bounds(x + 60, y + 84, 160, 24).build());

                addRenderableWidget(Button.builder(
                        Component.literal("Mob Filter"),
                        b -> switchStep(Step.HABITAT)
                ).bounds(x + 60, y + 116, 160, 24).build());

                addRenderableWidget(Button.builder(
                        Component.literal("Done"),
                        b -> sendSaveAndClose()
                ).bounds(x + 90, y + 174, 100, 22).build());
            }

            case SIZE -> {
                int maxSize = Math.max(1, menu.getMaxSizeConfig());
                // Size controls
                addRenderableWidget(Button.builder(Component.literal("-"), b -> {
                    draftSize = Math.max(1, draftSize - 1);
                    refreshWidgets();
                }).bounds(x + 56, y + 66, 28, 22).build());

                addRenderableWidget(Button.builder(Component.literal("+"), b -> {
                    draftSize = Math.min(maxSize, draftSize + 1);
                    refreshWidgets();
                }).bounds(x + 196, y + 66, 28, 22).build());

                // Delay controls (ticks, default 20 = 1s)
                addRenderableWidget(Button.builder(Component.literal("-5t"), b -> {
                    draftDelayTicks = Math.max(menu.getMinDelayConfig(), draftDelayTicks - 5);
                    refreshWidgets();
                }).bounds(x + 56, y + 102, 34, 22).build());

                addRenderableWidget(Button.builder(Component.literal("+5t"), b -> {
                    draftDelayTicks = Math.min(1200, draftDelayTicks + 5);
                    refreshWidgets();
                }).bounds(x + 190, y + 102, 34, 22).build());

                // Mobs per wave controls
                addRenderableWidget(Button.builder(Component.literal("-"), b -> {
                    draftMobsPerWave = Math.max(1, draftMobsPerWave - 1);
                    refreshWidgets();
                }).bounds(x + 56, y + 138, 28, 22).build());

                addRenderableWidget(Button.builder(Component.literal("+"), b -> {
                    draftMobsPerWave = Math.min(menu.getMaxPerWaveConfig(), draftMobsPerWave + 1);
                    refreshWidgets();
                }).bounds(x + 196, y + 138, 28, 22).build());

                addRenderableWidget(Button.builder(Component.literal("Back"), b -> switchStep(Step.ROOT))
                        .bounds(x + 30, y + 174, 80, 22).build());
                addRenderableWidget(Button.builder(Component.literal("Done"), b -> sendSaveAndClose())
                        .bounds(x + 170, y + 174, 80, 22).build());
            }

            case HABITAT -> {
                for (int i = 0; i < HabitatType.values().length; i++) {
                    HabitatType h = HabitatType.values()[i];
                    boolean checked = h.isSelected(draftHabitatMask);
                    String label = checked
                            ? "§a[X] " + h.getDisplayName() + " (ON)"
                            : "§7[ ] " + h.getDisplayName() + " (OFF)";
                    addRenderableWidget(Button.builder(Component.literal(label), b -> {
                        draftHabitatMask = h.toggle(draftHabitatMask);
                        rebuildFilteredList();
                        refreshWidgets();
                    }).bounds(x + 60, y + 68 + i * 28, 160, 22).build());
                }

                addRenderableWidget(Button.builder(Component.literal("Back"), b -> switchStep(Step.ROOT))
                        .bounds(x + 30, y + 174, 80, 22).build());
                addRenderableWidget(Button.builder(Component.literal("Confirm"), b -> switchStep(Step.CHECKLIST))
                        .bounds(x + 170, y + 174, 80, 22).build());
            }

            case CHECKLIST -> {
                // Quick toolbar: Select All / Clear / Mode toggle
                addRenderableWidget(Button.builder(Component.literal("All"), b -> {
                    for (SpawnerMenu.ClientMobEntry e : filteredList) {
                        draftSelectedMobs.add(e.id());
                    }
                    refreshWidgets();
                }).bounds(x + 14, y + 36, 48, 18).build());

                addRenderableWidget(Button.builder(Component.literal("Clear"), b -> {
                    for (SpawnerMenu.ClientMobEntry e : filteredList) {
                        draftSelectedMobs.remove(e.id());
                    }
                    refreshWidgets();
                }).bounds(x + 66, y + 36, 52, 18).build());

                addRenderableWidget(Button.builder(
                        Component.literal(draftBlacklist ? "Mode: Blacklist" : "Mode: Whitelist"),
                        b -> {
                            draftBlacklist = !draftBlacklist;
                            refreshWidgets();
                        }
                ).bounds(x + 124, y + 36, 110, 18).build());

                // Visible scrollable checkbox rows
                int listTop = y + 58;
                for (int row = 0; row < VISIBLE_ROWS; row++) {
                    int idx = scrollOffset + row;
                    if (idx >= filteredList.size()) break;
                    SpawnerMenu.ClientMobEntry entry = filteredList.get(idx);
                    boolean checked = draftSelectedMobs.contains(entry.id());
                    String name = formatMobName(entry.id());
                    String label = (checked ? "§a[X] " : "§7[ ] ") + name + " (" + entry.habitat().getDisplayName() + ")";

                    addRenderableWidget(Button.builder(Component.literal(label), b -> {
                        if (!draftSelectedMobs.remove(entry.id())) {
                            draftSelectedMobs.add(entry.id());
                        }
                        refreshWidgets();
                    }).bounds(x + 14, listTop + row * LIST_ROW_H, 232, LIST_ROW_H - 1).build());
                }

                // Scroll buttons
                addRenderableWidget(Button.builder(Component.literal("^"), b -> {
                    scrollOffset = Math.max(0, scrollOffset - 1);
                    refreshWidgets();
                }).bounds(x + 250, listTop, 18, 22).build());

                addRenderableWidget(Button.builder(Component.literal("v"), b -> {
                    int maxScroll = Math.max(0, filteredList.size() - VISIBLE_ROWS);
                    scrollOffset = Math.min(maxScroll, scrollOffset + 1);
                    refreshWidgets();
                }).bounds(x + 250, listTop + VISIBLE_ROWS * LIST_ROW_H - 22, 18, 22).build());

                addRenderableWidget(Button.builder(Component.literal("Back"), b -> switchStep(Step.HABITAT))
                        .bounds(x + 30, y + 174, 80, 22).build());
                addRenderableWidget(Button.builder(Component.literal("Done"), b -> sendSaveAndClose())
                        .bounds(x + 170, y + 174, 80, 22).build());
            }
        }
    }

    private void sendSaveAndClose() {
        PacketDistributor.sendToServer(new SaveSpawnerSettingsPayload(
                menu.getBlockPos(),
                draftSize,
                draftHabitatMask,
                draftBlacklist,
                draftDelayTicks,
                draftMobsPerWave,
                new ArrayList<>(draftSelectedMobs)
        ));
        onClose();
    }

    private String formatMobName(ResourceLocation id) {
        Optional<EntityType<?>> opt = BuiltInRegistries.ENTITY_TYPE.getOptional(id);
        String name = opt.map(t -> t.getDescription().getString()).orElse(id.getPath());
        if (name.length() > 19) {
            return name.substring(0, 18) + "..";
        }
        return name;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (currentStep == Step.CHECKLIST && !filteredList.isEmpty()) {
            int maxScroll = Math.max(0, filteredList.size() - VISIBLE_ROWS);
            scrollOffset = Mth.clamp(scrollOffset + (scrollY > 0 ? -1 : 1), 0, maxScroll);
            refreshWidgets();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        SpawnerCategory cat = menu.getCategory();
        int accent = 0xFF000000 | cat.getAccentColor();

        // Dark sleek frame matching the spawner's category color
        graphics.fill(x, y, x + PANEL_W, y + PANEL_H, 0xF0181A22);
        graphics.renderOutline(x, y, PANEL_W, PANEL_H, accent);
        graphics.fill(x + 1, y + 1, x + PANEL_W - 1, y + 28, 0xFF232734);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        SpawnerCategory cat = menu.getCategory();
        graphics.drawString(font, title, 10, 10, cat.getAccentColor(), false);

        String statusText;
        int statusColor;
        if (!menu.isPowered()) {
            statusText = "Lever: OFF (Paused)";
            statusColor = 0xFFFF6666;
        } else if (menu.getWarmupRemainingTicks() > 0) {
            float sec = menu.getWarmupRemainingTicks() / 20.0f;
            statusText = String.format("Warmup: %.1fs", sec);
            statusColor = 0xFFFFCC44;
        } else {
            statusText = "Lever: ON (Active)";
            statusColor = 0xFF55FF88;
        }

        if (currentStep == Step.ROOT) {
            graphics.drawCenteredString(font, "Dimension: " + menu.getDimensionId(), PANEL_W / 2, 38, 0xFFD0D8E8);
            graphics.drawCenteredString(font, "Category: " + cat.getDisplayName() + " | Area: " + draftSize + "x" + draftSize, PANEL_W / 2, 52, 0xFFB0C0D8);
            graphics.drawCenteredString(font, statusText, PANEL_W / 2, 66, statusColor);
        } else if (currentStep == Step.SIZE) {
            graphics.drawCenteredString(font, "Spawn Area & Wave Settings", PANEL_W / 2, 42, 0xFFE8EEF8);
            graphics.drawCenteredString(font, "Area: " + draftSize + "x" + draftSize, PANEL_W / 2, 72, 0xFFFFFFFF);
            graphics.drawCenteredString(font, "Delay: " + draftDelayTicks + "t (" + (draftDelayTicks / 20.0f) + "s)", PANEL_W / 2, 108, 0xFFFFFFFF);
            graphics.drawCenteredString(font, "Per Type/Wave: " + draftMobsPerWave, PANEL_W / 2, 144, 0xFFFFFFFF);
        } else if (currentStep == Step.HABITAT) {
            graphics.drawCenteredString(font, "Select Habitats to Include", PANEL_W / 2, 44, 0xFFE8EEF8);
        } else if (currentStep == Step.CHECKLIST) {
            if (filteredList.isEmpty()) {
                graphics.drawCenteredString(font, "No matching mobs in this dimension.", PANEL_W / 2, 105, 0xFFBBBBBB);
            }
            graphics.drawString(font, draftSelectedMobs.size() + " selected", 206, 10, 0xFFB8C4D8, false);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }
}
