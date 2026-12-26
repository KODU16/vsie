package com.kodu16.vsie.content.misc.enemy_core;

import com.kodu16.vsie.network.misc.EnemyCoreSettingsC2SPacket;
import com.kodu16.vsie.registries.ModNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

/** Per-core configuration pages retain all typed values while switching between motion, energy and skills. */
public class EnemyCoreScreen extends AbstractContainerScreen<EnemyCoreContainerMenu> {
    private final EditBox[] dropChanceInputs = new EditBox[8];
    private final List<Input> inputs = new ArrayList<>();
    private final List<Button> tabs = new ArrayList<>();
    private boolean skillScrollbarDragging;
    private static final int SKILL_ROW_HEIGHT = 24;
    private final EnumMap<EnemySkill, Boolean> enabledSkills = new EnumMap<>(EnemySkill.class);
    private Button skillSelector;
    private boolean skillListOpen;
    private int skillScroll;
    private final EnumMap<EnemySkill, EditBox> frequencyInputs = new EnumMap<>(EnemySkill.class);
    private final EnumMap<EnemySkill, EditBox> costInputs = new EnumMap<>(EnemySkill.class);
    private EditBox enemyInput, allyInput, radiusInput, normalSpeedInput, maxSpeedInput, accelerationInput;
    private EditBox capacityInput, regenerationInput, aggressionInput, maxThrustersInput;
    private Checkbox largeShipCheckbox;
    private boolean largeShipMode;
    private int page;
    private float interfaceScale = 1.0F;
    private int selectedSkill;
    private @Nullable Component validationMessage;

    public EnemyCoreScreen(EnemyCoreContainerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 248;
        imageHeight = 346;
        largeShipMode = menu.isLargeShipMode();
    }

    @Override
    protected void init() {
        // Preserve a 346-unit layout while keeping the complete menu inside the actual window.
        int windowWidth = minecraft.getWindow().getGuiScaledWidth();
        int windowHeight = minecraft.getWindow().getGuiScaledHeight();
        interfaceScale = Math.min(1.0F, Math.max(0.1F, (windowHeight - 8.0F) / imageHeight));
        width = Math.round(windowWidth / interfaceScale);
        height = Math.round(windowHeight / interfaceScale);
        super.init();
        inputs.clear();
        tabs.clear();
        enabledSkills.clear();
        skillListOpen = false;
        skillScrollbarDragging = false;
        frequencyInputs.clear();
        costInputs.clear();
        enemyInput = input(55, "enemy", 0, null, menu.getEnemyPattern(), false);
        // Motion rows retain separate saved design values; propulsion scales only the runtime limits.
        allyInput = input(75, "ally", 0, null, menu.getAllyPattern(), false);
        radiusInput = input(95, "radius", 0, null, formatNumber(menu.getOrbitRadius()), true);
        normalSpeedInput = input(115, "normal_speed", 0, null, formatNumber(menu.getNormalSpeed()), true);
        maxSpeedInput = input(135, "max_speed", 0, null, formatNumber(menu.getMaxSpeed()), true);
        accelerationInput = input(155, "acceleration", 0, null, formatNumber(menu.getMaxAcceleration()), true);
        // Seventh motion row is the persistent design count used for damaged-thruster scaling.
        maxThrustersInput = input(175, "max_thrusters", 0, null, Integer.toString(menu.getMaxEnemyThrusters()), true);
        // Keep the unsaved checkbox value when a resize rebuilds the widgets.
        largeShipCheckbox = addRenderableWidget(Checkbox.builder(text("large_ship_mode"), font)
                .pos(leftPos + 12, topPos + 205).selected(largeShipMode)
                .tooltip(Tooltip.create(text("large_ship_mode.tooltip")))
                .onValueChange((checkbox, checked) -> largeShipMode = checked).build());
        capacityInput = input(60, "energy_capacity", 1, null,
                formatNumber(menu.getAiSettings().energyCapacity()), true);
        regenerationInput = input(88, "energy_regen", 1, null,
                formatNumber(menu.getAiSettings().energyPerTick()), true);
        // Behavior preference is per enemy and survives saving, reopening, and switching pages.
        aggressionInput = input(116, "aggression", 1, null, formatNumber(menu.getAiSettings().aggressionPercent()), true);
        for (var skill : EnemySkill.values()) {
            var config = menu.getAiSettings().skill(skill);
            enabledSkills.put(skill, config.enabled());
            frequencyInputs.put(skill, input(105, "skill_frequency", 2, skill,
                    formatNumber(config.frequencyPercent()), true));
            costInputs.put(skill, input(133, "skill_cost", 2, skill,
                    formatNumber(config.energyCost()), true));
        }
        // Eight compact rows fit above a standard inventory without scrolling the drop table.
        double[] chances = menu.getDropChances();
        for (int i = 0; i < 8; i++) {
            dropChanceInputs[i] = input(58 + i * 18, "drop_chance", 3, null, formatNumber(chances[i]), true);
            dropChanceInputs[i].setWidth(84);
        }
        String[] tabKeys = {"motion_tab", "energy_tab", "skills_tab", "drops_tab"};
        for (int index = 0; index < tabKeys.length; index++) {
            final int tab = index;
            tabs.add(addRenderableWidget(Button.builder(text(tabKeys[index]), button -> setPage(tab))
                    .bounds(leftPos + 10 + index * 58, topPos + 25, 56, 20).build()));
        }
        // The black selector opens an overlay; its rows are drawn after widgets to cover the property inputs.
        skillSelector = addRenderableWidget(new SkillSelectorButton(Button.builder(
                Component.translatable(EnemySkill.values()[selectedSkill].translationKey()), button -> {
                    skillListOpen = !skillListOpen;
                    skillScroll = Math.max(0, Math.min(selectedSkill, EnemySkill.values().length - visibleSkillRows()));
                    for (var input : inputs) input.box().setFocused(false);
                    setFocused(skillSelector);
                }).bounds(leftPos + 12, topPos + 54, 224, 22)));
        addRenderableWidget(Button.builder(Component.translatable("gui.vsie.common.save"), button -> saveAndClose())
                .bounds(leftPos + 38, topPos + 322, 72, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.vsie.common.cancel"),
                        button -> minecraft.player.closeContainer())
                .bounds(leftPos + 138, topPos + 322, 72, 20).build());
        setPage(page);
    }

    private EditBox input(int y, String key, int tab, @Nullable EnemySkill skill, String value, boolean numeric) {
        EditBox box = new EditBox(font, leftPos + 132, topPos + y, 100, 16, text(key + ".tooltip"));
        box.setMaxLength(numeric ? Integer.MAX_VALUE : EnemyCoreBlockEntity.MAX_PATTERN_LENGTH);
        if (numeric) box.setFilter(EnemyCoreScreen::isUnsignedDecimal);
        box.setValue(value);
        addRenderableWidget(box);
        inputs.add(new Input(box, key, tab, skill));
        return box;
    }

    private void setPage(int tab) {
        page = tab;
        menu.setDropsVisible(page == 3);
        // Keep hidden reward slots inaccessible to server-side inventory clicks as pages change.
        if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, page);
        EnemySkill selected = EnemySkill.values()[selectedSkill];
        for (var input : inputs) {
            boolean visible = input.page() == page && (input.skill() == null || input.skill() == selected);
            input.box().visible = visible;
            input.box().active = visible;
            if (!visible) input.box().setFocused(false);
        }
        for (int index = 0; index < tabs.size(); index++) tabs.get(index).active = index != page;
        skillSelector.visible = page == 2;
        skillSelector.active = page == 2;
        largeShipCheckbox.visible = page == 0;
        largeShipCheckbox.active = page == 0;
        if (page != 0) largeShipCheckbox.setFocused(false);
        skillSelector.setMessage(Component.translatable(selected.translationKey()));
        skillListOpen = false;
    }

    private void saveAndClose() {
        try {
            double radius = number(radiusInput, EnemyCoreBlockEntity.MIN_ORBIT_RADIUS);
            double speed = number(normalSpeedInput, EnemyCoreBlockEntity.MIN_ORBIT_SPEED);
            double maxSpeed = number(maxSpeedInput, speed);
            double acceleration = number(accelerationInput, EnemyCoreBlockEntity.MIN_MAX_ACCELERATION);
            int thrusters = Integer.parseInt(maxThrustersInput.getValue());
            if (thrusters < 1) throw new NumberFormatException();
            double capacity = number(capacityInput, 0);
            double regeneration = number(regenerationInput, 0);
            var skills = new EnumMap<EnemySkill, EnemyAiSettings.Skill>(EnemySkill.class);
            for (var skill : EnemySkill.values()) {
                skills.put(skill, new EnemyAiSettings.Skill(number(frequencyInputs.get(skill), 0),
                        number(costInputs.get(skill), EnemyAiSettings.MIN_SKILL_COST),
                        enabledSkills.get(skill)));
            }
            double[] chances = new double[8];
            for (int i = 0; i < chances.length; i++) {
                chances[i] = number(dropChanceInputs[i], 0);
                if (chances[i] > 100) throw new NumberFormatException();
            }
            ModNetworking.sendToServer(new EnemyCoreSettingsC2SPacket(menu.getBlockPosition(),
                    enemyInput.getValue(), allyInput.getValue(), radius, speed, maxSpeed, acceleration, thrusters, largeShipMode,
                    new EnemyAiSettings(capacity, regeneration, skills, number(aggressionInput, 0)), chances));
            minecraft.player.closeContainer();
        } catch (NumberFormatException ignored) {
            // Invalid values stay editable, including values on another page; no partial settings are submitted.
            validationMessage = text("invalid_values");
        }
    }

    private static double number(EditBox input, double minimum) {
        double value = Double.parseDouble(input.getValue());
        if (!Double.isFinite(value) || value < minimum) throw new NumberFormatException();
        return value;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        // Draw a scalable panel rather than stretching the old four-row texture around the added settings.
        graphics.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xFF444444);
        graphics.fill(leftPos + 1, topPos + 1, leftPos + imageWidth - 1, topPos + imageHeight - 1, 0xFFE0E0E0);
        graphics.fill(leftPos + 6, topPos + 48, leftPos + imageWidth - 6,
                topPos + (page == 0 ? 223 : 205), 0xFFC8C8C8);
        if (page == 3) for (int i = 0; i < 8; i++) drawDropSlot(graphics, 36, 58 + i * 18);
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++)
            drawDropSlot(graphics, 44 + col * 18, 238 + row * 18);
        for (int col = 0; col < 9; col++) drawDropSlot(graphics, 44 + col * 18, 296);
    }

    private void drawDropSlot(GuiGraphics graphics, int x, int y) {
        graphics.fill(leftPos + x - 1, topPos + y - 1, leftPos + x + 17, topPos + y + 17, 0xFF373737);
        graphics.fill(leftPos + x, topPos + y, leftPos + x + 16, topPos + y + 16, 0xFF8B8B8B);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, 10, 8, 0x303030, false);
        for (var input : inputs) {
            if (input.box().visible && input.page() != 3) graphics.drawString(font, text(input.key() + ".label"), 12,
                    input.box().getY() - topPos + 4, 0x303030, false);
        }
        if (page == 0) {
            graphics.drawString(font, Component.translatable("gui.vsie.enemy_core.bound_thrusters", menu.getBoundEnemyThrusters()),
                    12, 193, 0x303030, false);
        }
        if (page == 1) {
            // This is explicitly an opening snapshot; it must not masquerade as a live client energy meter.
            graphics.drawString(font, Component.translatable("gui.vsie.enemy_core.energy_snapshot",
                    formatNumber(menu.getSkillEnergy())), 12, 146, 0x303030, false);
            graphics.drawString(font, text("energy_note"), 12, 162, 0x303030, false);
        } else if (page == 2) {
            // Show immutable skill classification beside the existing editable chance/cost properties.
            graphics.drawString(font, Component.translatable(
                    EnemySkill.values()[selectedSkill].categoryTranslationKey()), 12, 94, 0x303030, false);
            graphics.drawString(font, text(enabledSkills.get(EnemySkill.values()[selectedSkill])
                    ? "skill_enabled" : "skill_disabled"), 12, 82,
                    enabledSkills.get(EnemySkill.values()[selectedSkill]) ? 0x228833 : 0x666666, false);
            graphics.drawString(font, text("skill_note"), 12, 158, 0x303030, false);
        }
        graphics.drawString(font, playerInventoryTitle, 44, 225, 0x303030, false);
        if (page == 3) for (int i = 0; i < 8; i++) {
            graphics.drawString(font, Integer.toString(i + 1), 16, 62 + i * 18, 0x303030, false);
            graphics.drawString(font, "%", 220, 62 + i * 18, 0x303030, false);
        }
        if (validationMessage != null) graphics.drawString(font, validationMessage, 12, 310, 0xCC3333, false);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.pose().pushPose();
        graphics.pose().scale(interfaceScale, interfaceScale, 1.0F);
        try {
            renderScaled(graphics, (int) (mouseX / interfaceScale), (int) (mouseY / interfaceScale), partialTick);
        } finally {
            graphics.pose().popPose();
        }
    }

    private void renderScaled(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        if (skillListOpen) {
            renderSkillList(graphics, mouseX, mouseY);
            return;
        }
        renderTooltip(graphics, mouseX, mouseY);
        for (var input : inputs) {
            var box = input.box();
            if (box.visible && mouseX >= box.getX() && mouseX < box.getX() + box.getWidth()
                    && mouseY >= box.getY() && mouseY < box.getY() + box.getHeight()) {
                graphics.renderTooltip(font, text(input.key() + ".tooltip"), mouseX, mouseY);
                break;
            }
        }
        if (page == 2 && skillSelector.isMouseOver(mouseX, mouseY)) {
            graphics.renderTooltip(font, Component.translatable(
                    EnemySkill.values()[selectedSkill].translationKey() + ".tooltip"), mouseX, mouseY);
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (skillListOpen) {
            // Consume list navigation before the container's Enter-to-save shortcut.
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) { skillListOpen = false; return true; }
            if (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN) {
                selectedSkill = Math.floorMod(selectedSkill + (keyCode == GLFW.GLFW_KEY_UP ? -1 : 1), EnemySkill.values().length);
                setPage(2);
                skillListOpen = true;
                skillScroll = Math.max(0, Math.min(selectedSkill, EnemySkill.values().length - visibleSkillRows()));
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_SPACE) { toggleSkill(EnemySkill.values()[selectedSkill]); return true; }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) { setPage(2); return true; }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) { minecraft.player.closeContainer(); return true; }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) { saveAndClose(); return true; }
        EditBox focused = focusedInput();
        if (focused != null) { focused.keyPressed(keyCode, scanCode, modifiers); return true; }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (skillListOpen) return true;
        EditBox focused = focusedInput();
        if (focused != null) { focused.charTyped(codePoint, modifiers); return true; }
        return super.charTyped(codePoint, modifiers);
    }

    private void toggleSkill(EnemySkill skill) {
        // Enabling and chance are independent; no typed numeric property is overwritten by this toggle.
        enabledSkills.put(skill, !enabledSkills.get(skill));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // Slot hit tests and editable widgets use the same coordinates as the scaled rendering.
        mouseX /= interfaceScale;
        mouseY /= interfaceScale;
        if (skillListOpen) {
            if (button == 0 && visibleSkillRows() < EnemySkill.values().length && mouseX >= leftPos + 231 && mouseX < leftPos + 236
                    && mouseY >= skillListTop() + 2 && mouseY < skillListTop() + 2 + visibleSkillRows() * SKILL_ROW_HEIGHT) {
                skillScrollbarDragging = true;
                dragSkillScrollbar(mouseY);
                return true;
            }
            int row = skillRowAt(mouseX, mouseY);
            if (button == 0 && row >= 0) {
                EnemySkill skill = EnemySkill.values()[row];
                if (mouseX < leftPos + 38) toggleSkill(skill);
                else { selectedSkill = row; setPage(2); }
                return true;
            }
            // Closing an overlay must not pass the same click through to covered inputs or Save.
            skillListOpen = false;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        mouseX /= interfaceScale;
        mouseY /= interfaceScale;
        if (skillListOpen) {
            skillScroll = Math.max(0, Math.min(EnemySkill.values().length - visibleSkillRows(),
                    skillScroll - (int) Math.signum(scrollY)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private void dragSkillScrollbar(double mouseY) {
        int rows = visibleSkillRows(), count = EnemySkill.values().length;
        int track = rows * SKILL_ROW_HEIGHT;
        int thumb = Math.max(4, track * rows / count);
        double fraction = Math.max(0, Math.min(1, (mouseY - skillListTop() - 2 - thumb * .5) / Math.max(1, track - thumb)));
        skillScroll = (int) Math.round(fraction * (count - rows));
    }

    @Override public boolean mouseDragged(double x, double y, int button, double deltaX, double deltaY) {
        x /= interfaceScale;
        y /= interfaceScale;
        deltaX /= interfaceScale;
        deltaY /= interfaceScale;
        if (skillListOpen && skillScrollbarDragging && button == 0) { dragSkillScrollbar(y); return true; }
        return super.mouseDragged(x, y, button, deltaX, deltaY);
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        x /= interfaceScale;
        y /= interfaceScale;
        if (skillScrollbarDragging) { skillScrollbarDragging = false; return true; }
        return super.mouseReleased(x, y, button);
    }

    private int skillListTop() {
        return Math.max(2, Math.min(topPos + 78, Math.max(2, height - SKILL_ROW_HEIGHT - 6)));
    }

    private int visibleSkillRows() {
        // Expand all skills unless the actual window bottom leaves insufficient room.
        return Math.min(EnemySkill.values().length, Math.max(1, (height - skillListTop() - 6) / SKILL_ROW_HEIGHT));
    }

    private int skillRowAt(double mouseX, double mouseY) {
        if (mouseX < leftPos + 14 || mouseX >= leftPos + 230
                || mouseY < skillListTop() + 2 || mouseY >= skillListTop() + 2 + visibleSkillRows() * SKILL_ROW_HEIGHT) return -1;
        int index = skillScroll + (int) ((mouseY - skillListTop() - 2) / SKILL_ROW_HEIGHT);
        return index < EnemySkill.values().length ? index : -1;
    }

    private void renderSkillList(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = leftPos + 12, y = skillListTop();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 300);
        graphics.fill(x, y, x + 224, y + 4 + visibleSkillRows() * SKILL_ROW_HEIGHT, 0xFF050505);
        int hovered = skillRowAt(mouseX, mouseY);
        for (int row = 0; row < visibleSkillRows() && row + skillScroll < EnemySkill.values().length; row++) {
            int index = row + skillScroll;
            EnemySkill skill = EnemySkill.values()[index];
            int rowY = y + 2 + row * SKILL_ROW_HEIGHT;
            boolean enabled = enabledSkills.get(skill);
            if (hovered == index || index == selectedSkill)
                graphics.fill(x + 2, rowY, x + 218, rowY + SKILL_ROW_HEIGHT, 0xFF252525);
            drawSkillCheck(graphics, x + 7, rowY + 6, enabled);
            String name = font.plainSubstrByWidth(Component.translatable(skill.translationKey()).getString(), 126);
            graphics.drawString(font, name, x + 28, rowY + 8, 0xEEEEEE, false);
            String chance = font.plainSubstrByWidth(frequencyInputs.get(skill).getValue() + "%", 55);
            graphics.drawString(font, chance, x + 212 - font.width(chance), rowY + 8,
                    enabled ? 0x55FF55 : 0x777777, false);
        }
        // A scrollbar appears only when the screen itself cannot fit every skill row.
        int count = EnemySkill.values().length;
        if (count > visibleSkillRows()) {
            int trackHeight = visibleSkillRows() * SKILL_ROW_HEIGHT;
            int thumbHeight = Math.max(4, trackHeight * visibleSkillRows() / count);
            int thumbY = y + 2 + (trackHeight - thumbHeight) * skillScroll / (count - visibleSkillRows());
            graphics.fill(x + 220, y + 2, x + 223, y + 2 + trackHeight, 0xFF333333);
            graphics.fill(x + 220, thumbY, x + 223, thumbY + thumbHeight, 0xFF55AA55);
        }
        graphics.pose().popPose();
    }

    private void drawSkillCheck(GuiGraphics graphics, int x, int y, boolean enabled) {
        graphics.fill(x, y, x + 12, y + 12, 0xFF666666);
        graphics.fill(x + 1, y + 1, x + 11, y + 11, 0xFF101010);
        // Draw the green check geometrically so it does not depend on Unicode font glyph coverage.
        if (enabled) {
            for (int i = 0; i < 3; i++) graphics.fill(x + 2 + i, y + 5 + i, x + 4 + i, y + 7 + i, 0xFF55FF55);
            for (int i = 0; i < 6; i++) graphics.fill(x + 4 + i, y + 7 - i, x + 6 + i, y + 9 - i, 0xFF55FF55);
        }
    }

    /** Keep standard button focus and narration while drawing the requested black selector. */
    private final class SkillSelectorButton extends Button {
        SkillSelectorButton(Button.Builder builder) { super(builder); }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(),
                    isHoveredOrFocused() ? 0xFF303030 : 0xFF080808);
            graphics.drawString(font, getMessage(), getX() + 8, getY() + 7, 0xEEEEEE, false);
            graphics.drawString(font, skillListOpen ? "^" : "v", getX() + getWidth() - 14, getY() + 7, 0x55FF55, false);
        }
    }

    private @Nullable EditBox focusedInput() {
        for (var input : inputs) if (input.box().visible && input.box().isFocused()) return input.box();
        return null;
    }

    private static boolean isUnsignedDecimal(String value) {
        return value.isEmpty() || value.matches("\\d+(\\.\\d*)?");
    }

    private static String formatNumber(double value) {
        return java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private static Component text(String key) { return Component.translatable("gui.vsie.enemy_core." + key); }
    private record Input(EditBox box, String key, int page, @Nullable EnemySkill skill) { }
}
