package mtr.port;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

public final class LiftRegistries {
    public static final List<Item> ITEMS = new ArrayList<>();
    public static final List<EntityType<?>> ENTITY_TYPES = new ArrayList<>();
    public static final Map<String, Supplier<BlockEntityType<LiftBlockData>>> DEVICES = new LinkedHashMap<>();

    public static final Supplier<EscalatorBlocks.Step> STEP = block("escalator_step",
            new EscalatorBlocks.Step(() -> LiftRegistries.ESCALATOR.get()));
    public static final Supplier<EscalatorBlocks.SideBlock> SIDE = block("escalator_side",
            new EscalatorBlocks.SideBlock(() -> LiftRegistries.ESCALATOR.get()));
    public static final Supplier<LiftTrackBlock> TRACK = block("lift_track_1", new LiftTrackBlock());
    public static final Supplier<LiftTrackBlock.Floor> FLOOR = block("lift_track_floor_1",
            new LiftTrackBlock.Floor(() -> LiftRegistries.FLOOR_DATA.get()));
    public static final Supplier<BlockEntityType<LiftFloorData>> FLOOR_DATA =
            blockEntity("lift_track_floor_1", BlockEntityType.Builder.of(
                    (pos, state) -> new LiftFloorData(LiftRegistries.FLOOR_DATA.get(), pos, state), FLOOR.get()).build(null));
    public static final Supplier<LiftControlBlocks.Buttons> BUTTONS = device("lift_buttons_1",
            LiftControlBlocks.Buttons::new, LiftBlockData.Kind.BUTTONS, true);
    public static final Supplier<LiftControlBlocks.PanelEven1> PANEL_EVEN_1 = device("lift_panel_even_1",
            LiftControlBlocks.PanelEven1::new, LiftBlockData.Kind.PANEL, true);
    public static final Supplier<LiftControlBlocks.PanelOdd1> PANEL_ODD_1 = device("lift_panel_odd_1",
            LiftControlBlocks.PanelOdd1::new, LiftBlockData.Kind.PANEL, true);
    public static final Supplier<LiftControlBlocks.PanelEven2> PANEL_EVEN_2 = device("lift_panel_even_2",
            LiftControlBlocks.PanelEven2::new, LiftBlockData.Kind.PANEL, true);
    public static final Supplier<LiftControlBlocks.PanelOdd2> PANEL_ODD_2 = device("lift_panel_odd_2",
            LiftControlBlocks.PanelOdd2::new, LiftBlockData.Kind.PANEL, true);
    public static final Supplier<LiftDoorBlock.Even> DOOR_EVEN = device("lift_door_1",
            type -> new LiftDoorBlock.Even(type, () -> LiftRegistries.DOOR_EVEN_ITEM.get()), LiftBlockData.Kind.DOOR, false);
    public static final Supplier<LiftDoorBlock.Odd> DOOR_ODD = device("lift_door_odd_1",
            type -> new LiftDoorBlock.Odd(type, () -> LiftRegistries.DOOR_ODD_ITEM.get()), LiftBlockData.Kind.DOOR, false);
    public static final Supplier<Item> BRUSH = item("brush", new Item(new Item.Properties().stacksTo(1)));
    public static final Supplier<LiftRefresherItem> REFRESHER = item("lift_refresher", new LiftRefresherItem());
    public static final Supplier<EscalatorItem> ESCALATOR = item("escalator",
            new EscalatorItem(() -> STEP.get(), () -> SIDE.get()));
    public static final Supplier<LiftDoorItem> DOOR_EVEN_ITEM = item("lift_door_1", new LiftDoorItem(DOOR_EVEN));
    public static final Supplier<LiftDoorItem> DOOR_ODD_ITEM = item("lift_door_odd_1", new LiftDoorItem(DOOR_ODD));
    public static final Supplier<LiftLinkItem> CONNECTOR = item("lift_buttons_link_connector", new LiftLinkItem(true));
    public static final Supplier<LiftLinkItem> REMOVER = item("lift_buttons_link_remover", new LiftLinkItem(false));
    public static final Supplier<EntityType<LiftSeatEntity>> SEAT = entity("seat",
            EntityType.Builder.<LiftSeatEntity>of(LiftSeatEntity::new, MobCategory.MISC).sized(0.5F, 0.5F)
                    .noSave().clientTrackingRange(32).updateInterval(1).build("mtr:seat"));

    static {
        item("lift_track_1", new BlockItem(TRACK.get(), new Item.Properties()));
        item("lift_track_floor_1", new BlockItem(FLOOR.get(), new Item.Properties()));
        for (int[] size : new int[][] {{2, 2}, {3, 2}, {3, 3}, {4, 3}, {4, 4}}) {
            for (boolean doubleSided : new boolean[] {false, true}) {
                String name = "lift_" + size[0] + "_" + size[1] + (doubleSided ? "_double_sided" : "");
                entity(name, EntityType.Builder.<LegacyLiftEntity>of(
                                (type, level) -> new LegacyLiftEntity(type, level, size[0], size[1], doubleSided), MobCategory.MISC)
                        .sized(size[0], 2).clientTrackingRange(32).build("mtr:" + name));
            }
        }
    }

    private LiftRegistries() {}

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath("mtr", name);
    }

    private static <T extends Block> Supplier<T> block(String name, T value) {
        Registry.register(BuiltInRegistries.BLOCK, id(name), value);
        return () -> value;
    }

    private static <T extends Item> Supplier<T> item(String name, T value) {
        Registry.register(BuiltInRegistries.ITEM, id(name), value);
        ITEMS.add(value);
        return () -> value;
    }

    private static <T extends BlockEntityType<?>> Supplier<T> blockEntity(String name, T value) {
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(name), value);
        return () -> value;
    }

    private static <T extends EntityType<?>> Supplier<T> entity(String name, T value) {
        Registry.register(BuiltInRegistries.ENTITY_TYPE, id(name), value);
        ENTITY_TYPES.add(value);
        return () -> value;
    }

    private static <T extends LiftControlBlocks.Device> Supplier<T> device(String name,
            Function<Supplier<BlockEntityType<LiftBlockData>>, T> factory, LiftBlockData.Kind kind, boolean blockItem) {
        Supplier<T> block = block(name, factory.apply(() -> DEVICES.get(name).get()));
        DEVICES.put(name, blockEntity(name, BlockEntityType.Builder.of(
                (pos, state) -> new LiftBlockData(DEVICES.get(name).get(), pos, state, kind), block.get()).build(null)));
        if (blockItem) {
            if (kind == LiftBlockData.Kind.PANEL) item(name, new LiftPanelItem(block.get()));
            else item(name, new BlockItem(block.get(), new Item.Properties()));
        }
        return block;
    }

    public static void register() {}
}
