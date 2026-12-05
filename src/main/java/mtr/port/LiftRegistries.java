package mtr.port;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

public final class LiftRegistries {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("mtr");
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("mtr");
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "mtr");
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, "mtr");
    public static final Map<String, DeferredHolder<BlockEntityType<?>, BlockEntityType<LiftBlockData>>> DEVICES = new LinkedHashMap<>();

    public static final DeferredBlock<EscalatorBlocks.Step> STEP = BLOCKS.register("escalator_step",
            () -> new EscalatorBlocks.Step(() -> LiftRegistries.ESCALATOR.get()));
    public static final DeferredBlock<EscalatorBlocks.SideBlock> SIDE = BLOCKS.register("escalator_side",
            () -> new EscalatorBlocks.SideBlock(() -> LiftRegistries.ESCALATOR.get()));
    public static final DeferredBlock<LiftTrackBlock> TRACK = BLOCKS.register("lift_track_1", LiftTrackBlock::new);
    public static final DeferredBlock<LiftTrackBlock.Floor> FLOOR = BLOCKS.register("lift_track_floor_1",
            () -> new LiftTrackBlock.Floor(() -> LiftRegistries.FLOOR_DATA.get()));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<LiftFloorData>> FLOOR_DATA =
            BLOCK_ENTITIES.register("lift_track_floor_1", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new LiftFloorData(LiftRegistries.FLOOR_DATA.get(), pos, state), FLOOR.get()).build(null));
    public static final DeferredBlock<LiftControlBlocks.Buttons> BUTTONS = device("lift_buttons_1",
            LiftControlBlocks.Buttons::new, LiftBlockData.Kind.BUTTONS, true);
    public static final DeferredBlock<LiftControlBlocks.PanelEven1> PANEL_EVEN_1 = device("lift_panel_even_1",
            LiftControlBlocks.PanelEven1::new, LiftBlockData.Kind.PANEL, true);
    public static final DeferredBlock<LiftControlBlocks.PanelOdd1> PANEL_ODD_1 = device("lift_panel_odd_1",
            LiftControlBlocks.PanelOdd1::new, LiftBlockData.Kind.PANEL, true);
    public static final DeferredBlock<LiftControlBlocks.PanelEven2> PANEL_EVEN_2 = device("lift_panel_even_2",
            LiftControlBlocks.PanelEven2::new, LiftBlockData.Kind.PANEL, true);
    public static final DeferredBlock<LiftControlBlocks.PanelOdd2> PANEL_ODD_2 = device("lift_panel_odd_2",
            LiftControlBlocks.PanelOdd2::new, LiftBlockData.Kind.PANEL, true);
    public static final DeferredBlock<LiftDoorBlock.Even> DOOR_EVEN = device("lift_door_1",
            type -> new LiftDoorBlock.Even(type, () -> LiftRegistries.DOOR_EVEN_ITEM.get()), LiftBlockData.Kind.DOOR, false);
    public static final DeferredBlock<LiftDoorBlock.Odd> DOOR_ODD = device("lift_door_odd_1",
            type -> new LiftDoorBlock.Odd(type, () -> LiftRegistries.DOOR_ODD_ITEM.get()), LiftBlockData.Kind.DOOR, false);
    public static final DeferredItem<Item> BRUSH = ITEMS.registerSimpleItem("brush", new Item.Properties().stacksTo(1));
    public static final DeferredItem<LiftRefresherItem> REFRESHER = ITEMS.register("lift_refresher", LiftRefresherItem::new);
    public static final DeferredItem<EscalatorItem> ESCALATOR = ITEMS.register("escalator",
            () -> new EscalatorItem(() -> STEP.get(), () -> SIDE.get()));
    public static final DeferredItem<LiftDoorItem> DOOR_EVEN_ITEM = ITEMS.register("lift_door_1", () -> new LiftDoorItem(DOOR_EVEN));
    public static final DeferredItem<LiftDoorItem> DOOR_ODD_ITEM = ITEMS.register("lift_door_odd_1", () -> new LiftDoorItem(DOOR_ODD));
    public static final DeferredItem<LiftLinkItem> CONNECTOR = ITEMS.register("lift_buttons_link_connector", () -> new LiftLinkItem(true));
    public static final DeferredItem<LiftLinkItem> REMOVER = ITEMS.register("lift_buttons_link_remover", () -> new LiftLinkItem(false));
    public static final DeferredHolder<EntityType<?>, EntityType<LiftSeatEntity>> SEAT = ENTITY_TYPES.register("seat",
            () -> EntityType.Builder.<LiftSeatEntity>of(LiftSeatEntity::new, MobCategory.MISC).sized(0.5F, 0.5F)
                    .noSave().clientTrackingRange(32).updateInterval(1).build("mtr:seat"));

    static {
        ITEMS.registerSimpleBlockItem("lift_track_1", TRACK);
        ITEMS.registerSimpleBlockItem("lift_track_floor_1", FLOOR);
        for (int[] size : new int[][] {{2, 2}, {3, 2}, {3, 3}, {4, 3}, {4, 4}}) {
            for (boolean doubleSided : new boolean[] {false, true}) {
                String name = "lift_" + size[0] + "_" + size[1] + (doubleSided ? "_double_sided" : "");
                ENTITY_TYPES.register(name, () -> EntityType.Builder.<LegacyLiftEntity>of(
                                (type, level) -> new LegacyLiftEntity(type, level, size[0], size[1], doubleSided), MobCategory.MISC)
                        .sized(size[0], 2).clientTrackingRange(32).build("mtr:" + name));
            }
        }
    }

    private LiftRegistries() {}

    private static <T extends LiftControlBlocks.Device> DeferredBlock<T> device(String name,
            Function<Supplier<BlockEntityType<LiftBlockData>>, T> factory, LiftBlockData.Kind kind, boolean blockItem) {
        DeferredBlock<T> block = BLOCKS.register(name, () -> factory.apply(() -> DEVICES.get(name).get()));
        DEVICES.put(name, BLOCK_ENTITIES.register(name, () -> BlockEntityType.Builder.of(
                (pos, state) -> new LiftBlockData(DEVICES.get(name).get(), pos, state, kind), block.get()).build(null)));
        if (blockItem) {
            if (kind == LiftBlockData.Kind.PANEL) ITEMS.register(name, () -> new LiftPanelItem(block.get()));
            else ITEMS.registerSimpleBlockItem(name, block);
        }
        return block;
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        ENTITY_TYPES.register(bus);
    }
}
