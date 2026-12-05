package mtr.port.client;

import mtr.port.LiftCab;
import mtr.port.LiftConfiguration;
import mtr.port.LiftPackets;
import mtr.port.LiftMotion;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class LiftScreens {
    private LiftScreens() {}

    static final class Customization extends Screen {
        private final LiftCab cab;
        private final int[] values;
        private final List<Button> minus = new ArrayList<>();
        private final List<Button> plus = new ArrayList<>();
        private EditBox name;
        private EditBox color;
        private EditBox doorTimer;
        private Button sided;
        private Button style;
        private Button doorStyle;
        private Button music;
        private final String[] labels = {"tooltip.mtr.rail_action_height", "tooltip.mtr.rail_action_width",
                "tooltip.mtr.rail_action_depth", "gui.mtr.offset_x", "gui.mtr.offset_y", "gui.mtr.offset_z"};
        private final int[] minimum = {4, 2, 2, -32, -16, -32};
        private final int[] maximum = {32, 16, 16, 32, 16, 32};

        Customization(LiftCab cab) {
            super(Component.translatable("item.mtr.lift_refresher"));
            this.cab = cab;
            var c = cab.configuration;
            values = new int[] {c.height(), c.width(), c.depth(), c.offsetX(), c.offsetY(), c.offsetZ()};
        }

        @Override public void init() {
            minus.clear();
            plus.clear();
            for (int index = 0; index < values.length; index++) {
                int row = index;
                minus.add(addRenderableWidget(Button.builder(Component.literal("-"), button -> change(row, -1))
                        .bounds(4, 2 + row * 12, 18, 12).build()));
                plus.add(addRenderableWidget(Button.builder(Component.literal("+"), button -> change(row, 1))
                        .bounds(166, 2 + row * 12, 18, 12).build()));
            }
            sided = addRenderableWidget(Button.builder(Component.empty(), button -> {
                var c = cab.configuration;
                setConfiguration(!c.doubleSided(), c.style(), c.doorStyle(), c.facing());
            }).bounds(4, 74, 180, 16).build());
            style = addRenderableWidget(Button.builder(Component.empty(), button -> {
                var c = cab.configuration;
                setConfiguration(c.doubleSided(), c.style() == LiftConfiguration.Style.TRANSPARENT
                        ? LiftConfiguration.Style.OPAQUE : LiftConfiguration.Style.TRANSPARENT, c.doorStyle(), c.facing());
            }).bounds(4, 90, 180, 16).build());
            doorStyle = addRenderableWidget(Button.builder(Component.empty(), button -> {
                var c = cab.configuration;
                setConfiguration(c.doubleSided(), c.style(), c.doorStyle() == LiftConfiguration.Style.TRANSPARENT
                        ? LiftConfiguration.Style.OPAQUE : LiftConfiguration.Style.TRANSPARENT, c.facing());
            }).bounds(4, 106, 180, 16).build());
            addRenderableWidget(Button.builder(Component.translatable("port.mtr.rotate_left"), button -> {
                var c = cab.configuration;
                setConfiguration(c.doubleSided(), c.style(), c.doorStyle(), c.facing().getCounterClockWise());
            }).bounds(4, 122, 88, 16).build());
            addRenderableWidget(Button.builder(Component.translatable("port.mtr.rotate_right"), button -> {
                var c = cab.configuration;
                setConfiguration(c.doubleSided(), c.style(), c.doorStyle(), c.facing().getClockWise());
            }).bounds(96, 122, 88, 16).build());
            String previousName = name == null ? cab.name : name.getValue();
            String previousColor = color == null ? String.format("%06X", cab.color == 0 ? 0xFFFFFF : cab.color & 0xFFFFFF) : color.getValue();
            name = new EditBox(font, 52, 138, 132, 16, Component.translatable("gui.mtr.name"));
            name.setMaxLength(256);
            name.setValue(previousName);
            addRenderableWidget(name);
            color = new EditBox(font, 52, 158, 132, 16, Component.translatable("gui.mtr.color"));
            color.setMaxLength(6);
            color.setFilter(text -> text.matches("[0-9a-fA-F]{0,6}"));
            color.setValue(previousColor);
            addRenderableWidget(color);
            String previousTimer = doorTimer == null ? Integer.toString(cab.motion.doorDwellSeconds()) : doorTimer.getValue();
            doorTimer = new EditBox(font, 146, 178, 38, 18, Component.translatable("port.mtr.door_timer"));
            doorTimer.setMaxLength(2);
            doorTimer.setFilter(text -> text.matches("[0-9]{0,2}"));
            doorTimer.setValue(previousTimer);
            doorTimer.setTooltip(Tooltip.create(Component.translatable("port.mtr.door_timer_help")));
            addRenderableWidget(doorTimer);
            music = addRenderableWidget(Button.builder(Component.empty(), button -> {
                cab.musicEnabled = !cab.musicEnabled;
                update();
                submit();
            }).bounds(4, 178, 104, 18).build());
            addRenderableWidget(new AbstractSliderButton(4, 198, 180, 18,
                    Component.translatable("port.mtr.music_volume", cab.musicVolume()), cab.musicVolume() / 100.0) {
                @Override public void updateMessage() {
                    setMessage(Component.translatable("port.mtr.music_volume", (int) Math.round(value * 100)));
                }

                @Override public void applyValue() {
                    int percent = (int) Math.round(value * 100);
                    if (percent == cab.musicVolume()) return;
                    cab.setMusicVolume(percent);
                    submit();
                }
            });
            addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> onClose())
                    .bounds(4, 220, 180, 18).build());
            update();
        }

        private void change(int row, int amount) {
            values[row] = Math.max(minimum[row], Math.min(maximum[row], values[row] + amount));
            var c = cab.configuration;
            setConfiguration(c.doubleSided(), c.style(), c.doorStyle(), c.facing());
        }

        private void setConfiguration(boolean doubleSided, LiftConfiguration.Style style, LiftConfiguration.Style doorStyle,
                                      net.minecraft.core.Direction facing) {
            cab.configuration = new LiftConfiguration(values[0], values[1], values[2], values[3], values[4], values[5],
                    doubleSided, style, doorStyle, facing);
            LiftClient.PREVIEWS.put(cab.id, cab.configuration);
            update();
            submit();
        }

        private void update() {
            for (int index = 0; index < values.length; index++) {
                minus.get(index).active = values[index] > minimum[index];
                plus.get(index).active = values[index] < maximum[index];
            }
            sided.setMessage(Component.translatable("gui.mtr.lift_is_double_sided").append(": ")
                    .append(Component.translatable(cab.configuration.doubleSided() ? "options.on" : "options.off")));
            style.setMessage(Component.translatable("port.mtr.wall_style",
                    Component.translatable("gui.mtr.lift_style_" + cab.configuration.style().name().toLowerCase(Locale.ROOT))));
            doorStyle.setMessage(Component.translatable("port.mtr.door_style",
                    Component.translatable("gui.mtr.lift_style_" + cab.configuration.doorStyle().name().toLowerCase(Locale.ROOT))));
            music.setMessage(Component.translatable("port.mtr.cabin_music",
                    Component.translatable(cab.musicEnabled ? "options.on" : "options.off")));
        }

        private boolean submit() {
            if (doorTimer != null) {
                String timer = doorTimer.getValue();
                if (timer.isEmpty() || Integer.parseInt(timer) < LiftMotion.MIN_DOOR_DWELL_SECONDS
                        || Integer.parseInt(timer) > LiftMotion.MAX_DOOR_DWELL_SECONDS) {
                    minecraft.player.displayClientMessage(Component.translatable("port.mtr.invalid_door_timer"), true);
                    return false;
                }
                cab.motion.setDoorDwellSeconds(Integer.parseInt(timer));
            }
            if (name != null) cab.name = name.getValue();
            if (color != null) {
                if (color.getValue().length() != 6) {
                    minecraft.player.displayClientMessage(Component.translatable("port.mtr.invalid_color"), true);
                    return false;
                }
                cab.color = 0xFF000000 | Integer.parseInt(color.getValue(), 16);
            }
            CompoundTag tag = new CompoundTag();
            tag.putLong("id", cab.id);
            tag.putString("name", cab.name);
            tag.putInt("color", cab.color);
            tag.putBoolean("music_enabled", cab.musicEnabled);
            tag.putInt("music_volume", cab.musicVolume());
            tag.putInt("door_dwell_seconds", cab.motion.doorDwellSeconds());
            cab.configuration.write(tag);
            LiftClient.send(LiftPackets.Action.CONFIGURE, tag);
            return true;
        }

        @Override public void onClose() {
            if (color.getValue().length() != 6) {
                minecraft.player.displayClientMessage(Component.translatable("port.mtr.invalid_color"), true);
                return;
            }
            if (!submit()) return;
            LiftClient.PREVIEWS.remove(cab.id);
            LiftClient.send(LiftPackets.Action.CLOSE, new CompoundTag());
            super.onClose();
        }

        @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
            graphics.fill(0, 0, 188, height, 0xC0000000);
            for (int index = 0; index < values.length; index++) {
                String value = index == 0 || index == 3 || index == 5 ? Float.toString(values[index] / 2F) : Integer.toString(values[index]);
                graphics.drawCenteredString(font, Component.translatable(labels[index], value), 94, 4 + index * 12, 0xFFFFFF);
            }
            graphics.drawString(font, Component.translatable("gui.mtr.name"), 4, 142, 0xFFFFFF);
            graphics.drawString(font, Component.translatable("gui.mtr.color"), 4, 162, 0xFFFFFF);
            graphics.drawString(font, Component.translatable("port.mtr.door_timer"), 112, 183, 0xFFFFFF);
            super.render(graphics, mouseX, mouseY, partial);
        }
        @Override public void removed() { LiftClient.PREVIEWS.remove(cab.id); }
        @Override public boolean isPauseScreen() { return false; }
    }

    static final class FloorEditor extends Screen {
        private final CompoundTag data;
        private EditBox number;
        private EditBox description;
        private boolean ding;

        FloorEditor(CompoundTag data) {
            super(Component.translatable("gui.mtr.lift_floor_number"));
            this.data = data.copy();
            ding = data.getBoolean("should_ding");
        }

        @Override public void init() {
            if (number != null) data.putString("floor_number", number.getValue());
            if (description != null) data.putString("floor_description", description.getValue());
            int x = width / 2 - 150;
            int y = height / 2 - 70;
            number = new EditBox(font, x, y, 300, 20, Component.translatable("gui.mtr.lift_floor_number"));
            number.setMaxLength(256);
            number.setValue(data.getString("floor_number"));
            addRenderableWidget(number);
            description = new EditBox(font, x, y + 44, 300, 20, Component.translatable("gui.mtr.lift_floor_description"));
            description.setMaxLength(4096);
            description.setValue(data.getString("floor_description"));
            addRenderableWidget(description);
            addRenderableWidget(Button.builder(dingLabel(), button -> { ding = !ding; button.setMessage(dingLabel()); })
                    .bounds(x, y + 70, 300, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> onClose())
                    .bounds(x, y + 96, 300, 20).build());
        }

        private Component dingLabel() {
            return Component.translatable("gui.mtr.lift_should_ding").append(": ")
                    .append(Component.translatable(ding ? "options.on" : "options.off"));
        }

        @Override public void onClose() {
            data.putString("floor_number", number.getValue());
            data.putString("floor_description", description.getValue());
            data.putBoolean("should_ding", ding);
            LiftClient.send(LiftPackets.Action.FLOOR, data);
            LiftClient.send(LiftPackets.Action.CLOSE, new CompoundTag());
            super.onClose();
        }

        @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
            renderBackground(graphics);
            graphics.fill(width / 2 - 158, height / 2 - 94, width / 2 + 158, height / 2 + 62, 0xD0000000);
            graphics.drawString(font, Component.translatable("gui.mtr.lift_floor_number"), width / 2 - 150, height / 2 - 82, 0xFFFFFF);
            graphics.drawString(font, Component.translatable("gui.mtr.lift_floor_description"), width / 2 - 150, height / 2 - 38, 0xFFFFFF);
            super.render(graphics, mouseX, mouseY, partial);
        }
        @Override public boolean isPauseScreen() { return false; }
    }

    static final class Selection extends Screen {
        private final long id;
        private int scroll;
        private final List<Button> buttons = new ArrayList<>();
        private int queueHash;
        private int metadataHash;
        private boolean outOfService;
        private Button openDoors;
        private Button closeDoors;

        Selection(long id) {
            super(Component.translatable("key.mtr.lift_menu"));
            this.id = id;
        }

        @Override public void init() { rebuild(); }

        private void rebuild() {
            clearWidgets();
            buttons.clear();
            LiftCab cab = LiftClient.CABS.get(id);
            if (cab == null) { onClose(); return; }
            queueHash = cab.motion.stops().hashCode();
            metadataHash = LiftClient.FLOORS.hashCode();
            outOfService = cab.motion.isOutOfService();
            int rows = Math.max(1, (height - 84) / 24);
            scroll = Math.max(0, Math.min(scroll, Math.max(0, cab.floors().size() - rows)));
            for (int row = 0; row < rows && row + scroll < cab.floors().size(); row++) {
                BlockPos pos = cab.floors().get(cab.floors().size() - 1 - row - scroll);
                var floor = LiftClient.floor(pos);
                String label = (floor.number() + (floor.number().isEmpty() || floor.description().isEmpty() ? "" : " | ")
                        + floor.description()).replace("|", " / ");
                if (label.isEmpty()) label = Integer.toString(pos.getY());
                Button button = Button.builder(Component.literal(label), pressed -> {
                    CompoundTag tag = new CompoundTag();
                    tag.putLong("id", id);
                    tag.putInt("floor", pos.getY());
                    LiftClient.send(LiftPackets.Action.REQUEST, tag);
                    onClose();
                }).bounds(width / 2 - 150, 30 + row * 24, 300, 20).build();
                if (cab.motion.hasRequest(pos.getY())) button.setMessage(Component.literal("\u25cf ").append(button.getMessage()));
                button.active = !outOfService;
                buttons.add(addRenderableWidget(button));
            }
            openDoors = addRenderableWidget(Button.builder(Component.translatable("port.mtr.open_doors"),
                    button -> controlDoors(true)).bounds(width / 2 - 150, height - 44, 146, 20).build());
            closeDoors = addRenderableWidget(Button.builder(Component.translatable("port.mtr.close_doors"),
                    button -> controlDoors(false)).bounds(width / 2 + 4, height - 44, 146, 20).build());
            updateDoorControls(cab);
        }

        private void controlDoors(boolean open) {
            CompoundTag tag = new CompoundTag();
            tag.putLong("id", id);
            tag.putBoolean("open", open);
            LiftClient.send(LiftPackets.Action.DOORS, tag);
            onClose();
        }

        private void updateDoorControls(LiftCab cab) {
            boolean available = cab.canControlDoors();
            openDoors.active = available;
            closeDoors.active = available && (cab.motion.snapshot().opening() || cab.motion.doorValue() > 0);
        }

        @Override public void tick() {
            LiftCab cab = LiftClient.CABS.get(id);
            if (cab == null || minecraft.player == null || !cab.riders.containsKey(minecraft.player.getUUID())) onClose();
            else if (queueHash != cab.motion.stops().hashCode() || metadataHash != LiftClient.FLOORS.hashCode()
                    || outOfService != cab.motion.isOutOfService()) rebuild();
            else updateDoorControls(cab);
        }

        @Override public boolean mouseScrolled(double x, double y, double vertical) {
            scroll -= (int) Math.signum(vertical);
            rebuild();
            return true;
        }

        @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
            renderBackground(graphics);
            graphics.fill(width / 2 - 158, 20, width / 2 + 158, height - 20, 0xD0000000);
            if (outOfService) graphics.drawCenteredString(font, Component.translatable("port.mtr.out_of_service"),
                    width / 2, 8, 0xFF5555);
            super.render(graphics, mouseX, mouseY, partial);
        }
        @Override public boolean isPauseScreen() { return false; }
    }
}
