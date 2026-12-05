package mtr.port;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("mtr")
@PrefixGameTestTemplate(false)
public final class LiftWorldGameTests {
    @GameTest(template = "empty15x25x15")
    public static void parkedCabSupportsVanillaWalkingJumpingAndExplicitStuckStateRepair(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var data = LiftWorldData.get(level);
        BlockPos bottom = helper.absolutePos(new BlockPos(6, 2, 6));
        makeColumn(level, bottom, bottom.above(12));
        var cab = data.refresh(bottom);
        var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level,
                new com.mojang.authlib.GameProfile(new java.util.UUID(0, 45), "LiftParkedPhysicsTest"));
        player.connection = FakePlayerFactory.getMinecraft(level).connection;
        level.addNewPlayer(player);
        try {
            var noBlocksAround = net.minecraft.server.network.ServerGamePacketListenerImpl.class
                    .getDeclaredMethod("noBlocksAround", net.minecraft.world.entity.Entity.class);
            noBlocksAround.setAccessible(true);
            for (var mode : new GameType[] {GameType.CREATIVE, GameType.SURVIVAL}) {
                for (Direction facing : Direction.Plane.HORIZONTAL) {
                    cab.configuration = new LiftConfiguration(8, 3, 4, 0, 0, 6, false,
                            LiftConfiguration.Style.OPAQUE, LiftConfiguration.Style.TRANSPARENT, facing);
                    cab.motion.restore(new LiftMotion.Snapshot(bottom.getY(), 0, LiftMotion.Travel.NONE,
                            false, 0, java.util.List.of()));
                    player.gameMode.changeGameModeForPlayer(mode);
                    player.setPos(cab.center());
                    player.setNoGravity(true);
                    player.noPhysics = true;
                    int result = level.getServer().getCommands().getDispatcher().execute("mtr resetmovement",
                            player.createCommandSourceStack().withPermission(0));
                    helper.assertTrue(result == 1 && !player.isNoGravity() && !player.noPhysics
                                    && !player.getAbilities().flying && player.getAbilities().mayfly == (mode == GameType.CREATIVE),
                            "Self-only reset command did not repair persisted no-gravity without granting flight");
                    player.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(0, -0.1, 0));
                    helper.assertTrue(player.onGround() && Math.abs(player.getY() - cab.center().y) < 1E-6,
                            "Vanilla movement did not collide with the cabin floor");
                    helper.assertTrue(Boolean.FALSE.equals(noBlocksAround.invoke(player.connection, player)),
                            "Vanilla flight detection did not recognize the cabin support");
                    for (int tick = 0; tick < 3; tick++) LiftRiding.tick(level, data);
                    helper.assertTrue(cab.riders.containsKey(player.getUUID()) && !LiftRiding.clientState(player).transporting()
                                    && !player.isNoGravity() && !player.noPhysics,
                            "Standing in a parked cab retained no-gravity or noclip");
                    var step = new Vec3(0.1, 0, 0).yRot(cab.yaw());
                    var before = player.position();
                    player.move(net.minecraft.world.entity.MoverType.SELF, step);
                    var walked = player.position();
                    player.setDeltaMovement(step);
                    LiftRiding.tick(level, data);
                    helper.assertTrue(walked.distanceTo(before.add(step)) < 1E-6
                                    && player.position().distanceTo(walked) < 1E-6
                                    && player.getDeltaMovement().distanceTo(step) < 1E-6,
                            "Parked riding logic replaced vanilla walking with scripted movement: " + mode + " " + facing);
                    player.setDeltaMovement(Vec3.ZERO);
                    player.jumpFromGround();
                    player.move(net.minecraft.world.entity.MoverType.SELF, player.getDeltaMovement());
                    double jumpedY = player.getY();
                    LiftRiding.tick(level, data);
                    helper.assertTrue(jumpedY > cab.center().y + 0.1 && player.getY() == jumpedY && !player.onGround(),
                            "Parked cab canceled a real jump or pinned the player to its floor");
                    player.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(0, -1, 0));
                    helper.assertTrue(player.onGround() && Math.abs(player.getY() - cab.center().y) < 1E-6,
                            "Jumping player did not land back on the cabin floor");
                    player.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(0, 0, 5).yRot(cab.yaw()));
                    var local = player.position().subtract(cab.center()).yRot(-cab.yaw());
                    helper.assertTrue(local.z < cab.configuration.width() / 2.0 - 0.3,
                            "Normal physics allowed walking through the cabin side wall");
                    player.setPos(cab.center());
                    LiftRiding.tick(level, data);
                    cab.motion.restore(new LiftMotion.Snapshot(bottom.getY(), 0.1, LiftMotion.Travel.UP,
                            false, 0, java.util.List.of(new LiftQueue.Stop(bottom.getY() + 12, true))));
                    LiftRiding.tick(level, data);
                    helper.assertTrue(player.isNoGravity() && player.noPhysics && LiftRiding.clientState(player).transporting(),
                            "Moving cab did not enable transport");
                    helper.assertTrue(level.getEntityCollisions(player,
                                    player.getBoundingBox().expandTowards(0, -0.1, 0)).isEmpty()
                                    && Boolean.TRUE.equals(noBlocksAround.invoke(player.connection, player)),
                            "Moving cabin retained phantom parked collision or flight exemption");
                    cab.motion.restore(new LiftMotion.Snapshot(bottom.getY() + 12, 0, LiftMotion.Travel.NONE,
                            true, 24, java.util.List.of()));
                    cab.frontCanOpen = true;
                    LiftRiding.tick(level, data);
                    helper.assertTrue(!player.isNoGravity() && !player.noPhysics && !player.getAbilities().flying
                                    && player.getAbilities().mayfly == (mode == GameType.CREATIVE)
                                    && !LiftRiding.clientState(player).transporting()
                                    && Math.abs(player.getY() - cab.center().y) < 1E-6,
                            "Stopping at a floor did not immediately restore normal movement");
                    player.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(0, -0.1, 0));
                    player.jumpFromGround();
                    player.move(net.minecraft.world.entity.MoverType.SELF, player.getDeltaMovement());
                    helper.assertTrue(player.getY() > cab.center().y + 0.1, "Could not jump after the elevator stopped");
                    player.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(0, -1, 0));
                    player.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(-5, 0, 0).yRot(cab.yaw()));
                    LiftRiding.tick(level, data);
                    helper.assertTrue(!cab.riders.containsKey(player.getUUID()) && !player.isNoGravity() && !player.noPhysics,
                            "Walking through an open doorway retained transport");
                    level.setBlock(player.blockPosition().below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                    player.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(0, -0.1, 0));
                    helper.assertTrue(player.onGround(), "Outside landing did not ground the player");
                    double outsideY = player.getY();
                    player.jumpFromGround();
                    player.move(net.minecraft.world.entity.MoverType.SELF, player.getDeltaMovement());
                    helper.assertTrue(player.getY() > outsideY + 0.1, "Could not jump outside after a ride");
                    LiftRiding.release(player, true);
                }
            }
            player.gameMode.changeGameModeForPlayer(GameType.SPECTATOR);
            player.setPos(cab.center());
            player.setNoGravity(true);
            level.getServer().getCommands().getDispatcher().execute("mtr resetmovement",
                    player.createCommandSourceStack().withPermission(0));
            helper.assertTrue(!player.isNoGravity() && player.noPhysics && player.getAbilities().flying
                            && player.getAbilities().mayfly
                            && level.getEntityCollisions(player, player.getBoundingBox().expandTowards(0, -0.1, 0)).isEmpty(),
                    "Movement reset or cabin collision broke spectator movement");
        } finally {
            LiftRiding.release(player, true);
            level.removePlayerImmediately(player, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
        }
        helper.succeed();
    }

    @GameTest(template = "empty15x25x15")
    public static void restoresAuthoritativeMovementAfterRepeatedWalkAndShiftExits(GameTestHelper helper) {
        var level = helper.getLevel();
        var data = LiftWorldData.get(level);
        BlockPos bottom = helper.absolutePos(new BlockPos(5, 2, 5));
        makeColumn(level, bottom, bottom.above(12));
        var cab = data.refresh(bottom);
        var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level,
                new com.mojang.authlib.GameProfile(new java.util.UUID(0, 43), "LiftMovementTest"));
        var client = new net.minecraft.server.level.ServerPlayer(level.getServer(), level,
                new com.mojang.authlib.GameProfile(new java.util.UUID(0, 44), "LiftClientStateTest"));
        player.connection = FakePlayerFactory.getMinecraft(level).connection;
        client.connection = player.connection;
        level.addNewPlayer(player);
        try {
            for (var mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) {
                for (boolean gravity : new boolean[] {false, true}) {
                    for (boolean flying : new boolean[] {false, true}) {
                        if (mode == GameType.SURVIVAL && flying) continue;
                        for (int ride = 0; ride < 2; ride++) {
                            player.gameMode.changeGameModeForPlayer(mode);
                            player.setNoGravity(gravity);
                            player.noPhysics = ride == 1;
                            player.getAbilities().flying = flying;
                            boolean mayfly = player.getAbilities().mayfly;
                            player.setShiftKeyDown(false);
                            player.setPos(cab.center());
                            cab.motion.restore(new LiftMotion.Snapshot(bottom.getY(), 0.1, LiftMotion.Travel.UP,
                                    false, 0, java.util.List.of(new LiftQueue.Stop(bottom.getY() + 12, true))));
                            for (int tick = 0; tick < 3; tick++) LiftRiding.tick(level, data);
                            helper.assertTrue(cab.riders.containsKey(player.getUUID()), "Movement fixture did not board");
                            helper.assertTrue(player.isNoGravity() && player.noPhysics, "Transport flags were not enabled");
                            var state = LiftRiding.clientState(player);
                            helper.assertTrue(state != null && state.cabId() == cab.id
                                            && state.noGravity() == gravity && state.noPhysics() == (ride == 1),
                                    "Client received transport flags instead of the authoritative pre-ride state");
                            client.setNoGravity(true);
                            client.noPhysics = true;
                            client.setDeltaMovement(0.3, 0.4, -0.2);
                            client.fallDistance = 10;
                            LiftRiderState.read(state.write()).restore(client);
                            helper.assertTrue(client.isNoGravity() == gravity && client.noPhysics == (ride == 1)
                                            && client.getDeltaMovement().equals(Vec3.ZERO) && client.fallDistance == 0,
                                    "Client restoration retained floating, noclip or drifting after transport");
                            player.getAbilities().flying = !flying;
                            player.setDeltaMovement(0.3, 0.4, -0.2);
                            player.fallDistance = 10;
                            if (ride == 0) {
                                cab.motion.restore(new LiftMotion.Snapshot(bottom.getY(), 0, LiftMotion.Travel.NONE,
                                        true, 24, java.util.List.of()));
                                LiftRiding.tick(level, data);
                                player.setPos(cab.center().add(new Vec3(3, 0, 0).yRot(cab.yaw())));
                                LiftRiding.tick(level, data);
                            } else {
                                player.setShiftKeyDown(true);
                                for (int tick = 0; tick < 32; tick++) LiftRiding.tick(level, data);
                            }
                            helper.assertTrue(!cab.riders.containsKey(player.getUUID()) && LiftRiding.clientState(player) == null,
                                    "Leaving the cabin retained an active rider state");
                            helper.assertTrue(player.isNoGravity() == gravity && player.noPhysics == (ride == 1)
                                            && player.getDeltaMovement().equals(Vec3.ZERO) && player.fallDistance == 0,
                                    "Server left altered gravity, collision or velocity after exit");
                            helper.assertTrue(player.getAbilities().mayfly == mayfly && player.getAbilities().flying == flying,
                                    "Exit did not restore the original survival/creative flight abilities");
                            LiftRiding.release(player, true);
                        }
                    }
                }
            }
        } finally {
            LiftRiding.release(player, true);
            level.removePlayerImmediately(player, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
        }
        helper.succeed();
    }

    @GameTest(template = "empty15x25x15")
    public static void craftsEveryRegisteredItemWithResolvedSurvivalIngredients(GameTestHelper helper) {
        var level = helper.getLevel();
        var recipes = level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING).stream()
                .filter(holder -> holder.getId().getNamespace().equals("mtr")).toList();
        helper.assertTrue(recipes.size() == 16, "Not all original crafting recipes loaded");
        var obtainable = new java.util.HashSet<net.minecraft.world.item.Item>();
        BuiltInRegistries.ITEM.forEach(item -> {
            if (!BuiltInRegistries.ITEM.getKey(item).getNamespace().equals("mtr")) obtainable.add(item);
        });
        for (var holder : recipes) {
            var recipe = holder;
            var stacks = new java.util.ArrayList<ItemStack>();
            for (var ingredient : recipe.getIngredients()) {
                helper.assertTrue(ingredient.isEmpty() || ingredient.getItems().length > 0,
                        "Unresolved ingredient/tag in " + holder.getId());
                stacks.add(ingredient.isEmpty() ? ItemStack.EMPTY : ingredient.getItems()[0].copyWithCount(1));
            }
            int width = recipe instanceof ShapedRecipe shaped ? shaped.getWidth() : 3;
            int height = recipe instanceof ShapedRecipe shaped ? shaped.getHeight() : 3;
            while (stacks.size() < width * height) stacks.add(ItemStack.EMPTY);
            var input = new net.minecraft.world.inventory.TransientCraftingContainer(
                    new net.minecraft.world.inventory.AbstractContainerMenu(null, -1) {
                        @Override public ItemStack quickMoveStack(net.minecraft.world.entity.player.Player player, int slot) {
                            return ItemStack.EMPTY;
                        }
                        @Override public boolean stillValid(net.minecraft.world.entity.player.Player player) { return true; }
                    }, width, height);
            for (int slot = 0; slot < stacks.size(); slot++) input.setItem(slot, stacks.get(slot));
            var matches = level.getRecipeManager().getRecipesFor(RecipeType.CRAFTING, input, level);
            helper.assertTrue(matches.stream().anyMatch(match -> match.getId().equals(holder.getId())),
                    "Crafting grid does not match " + holder.getId());
            helper.assertTrue(ItemStack.matches(recipe.getResultItem(level.registryAccess()),
                            recipe.assemble(input, level.registryAccess())),
                    "Crafted output/count differs for " + holder.getId());
        }
        boolean changed;
        do {
            changed = false;
            for (var holder : recipes) {
                if (holder.getIngredients().stream().allMatch(ingredient -> ingredient.isEmpty()
                        || java.util.Arrays.stream(ingredient.getItems()).anyMatch(stack -> obtainable.contains(stack.getItem())))) {
                    changed |= obtainable.add(holder.getResultItem(level.registryAccess()).getItem());
                }
            }
        } while (changed);
        for (var entry : LiftRegistries.ITEMS.getEntries()) {
            helper.assertTrue(obtainable.contains(entry.get()), "No survival crafting path for " + entry.getId());
        }
        helper.succeed();
    }

    @GameTest(template = "empty15x25x15", timeoutTicks = 2000)
    public static void placesBothDoorWidthsAtomicallyAndBreaksTheirWholeAssembly(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var player = FakePlayerFactory.getMinecraft(level);
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        player.setYRot(180);
        int index = 0;
        for (LiftDoorItem item : new LiftDoorItem[] {LiftRegistries.DOOR_EVEN_ITEM.get(), LiftRegistries.DOOR_ODD_ITEM.get()}) {
            BlockPos origin = helper.absolutePos(new BlockPos(2 + index * 6, 2, 2));
            player.setPos(Vec3.atCenterOf(origin));
            level.setBlock(origin.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item, 2));
            var hit = new BlockHitResult(Vec3.atCenterOf(origin.below()), Direction.UP, origin.below(), false);
            UseOnContext context = new UseOnContext(player, InteractionHand.MAIN_HAND, hit);
            int width = index == 0 ? 2 : 3;
            BlockPos obstructed = origin.relative(Direction.EAST, width - 1).above();
            level.setBlock(obstructed, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            helper.assertTrue(item.useOn(context) == InteractionResult.FAIL, "Obstructed assembly did not fail");
            helper.assertTrue(level.getBlockState(origin).isAir(), "Failed placement left a partial door");
            helper.assertTrue(player.getMainHandItem().getCount() == 2, "Failed placement consumed an item");
            level.setBlock(obstructed, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            helper.assertTrue(item.useOn(context) == InteractionResult.CONSUME, "Clear door assembly failed to place");
            helper.assertTrue(player.getMainHandItem().getCount() == 1, "Placement did not consume exactly one item");
            for (int x = 0; x < width; x++) {
                for (int y = 0; y < 2; y++) {
                    helper.assertTrue(level.getBlockState(origin.relative(Direction.EAST, x).above(y)).getBlock() instanceof LiftDoorBlock,
                            "Door assembly lost a section");
                }
            }
            level.destroyBlock(origin.relative(Direction.EAST).above(), true);
            for (int x = 0; x < width; x++) {
                for (int y = 0; y < 2; y++) helper.assertTrue(
                        level.getBlockState(origin.relative(Direction.EAST, x).above(y)).isAir(), "Breaking a door left orphaned sections");
            }
            index++;
        }
        helper.succeed();
    }

    @GameTest(template = "empty15x25x15", timeoutTicks = 2000)
    public static void operatesActualLandingDoorsAndPreservesTheCabOnSave(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        LiftWorldData data = LiftWorldData.get(level);
        BlockPos bottom = helper.absolutePos(new BlockPos(4, 2, 4));
        BlockPos top = bottom.above(12);
        makeColumn(level, bottom, top);
        LiftCab cab = data.refresh(bottom);
        var config = cab.configuration;
        cab.configuration = new LiftConfiguration(9, 3, 3, 1, 0, -1, true,
                LiftConfiguration.Style.OPAQUE, config.facing());
        cab.name = "Independent lift";
        cab.color = 0xAA5500;
        cab.musicEnabled = true;
        cab.setMusicVolume(70);
        cab.motion.setDoorDwellSeconds(8);
        var savedConfiguration = cab.configuration;
        helper.assertTrue(data.refresh(bottom.above()) == cab, "Refresher replaced an existing cab");
        helper.assertTrue(cab.configuration.equals(savedConfiguration), "Reopening refresher reset saved dimensions or offsets");
        helper.assertTrue(cab.musicEnabled && cab.name.equals("Independent lift") && cab.color == 0xAA5500,
                "Reopening refresher reset saved music, name or color");
        helper.assertTrue(cab.musicVolume() == 70, "Refresher reset the music volume");
        helper.assertTrue(cab.motion.doorDwellSeconds() == 8, "Refresher reset the door timer");
        BlockPos door = BlockPos.containing(cab.center().x - 1, cab.center().y, cab.center().z + 2);
        placeOddDoor(level, door);
        for (int tick = 0; tick < 50; tick++) data.tick();
        helper.assertTrue(((LiftBlockData) level.getBlockEntity(door)).isOpen(), "Landing doors did not open");
        cab.motion.requestInside(top.getY());
        int ticks = 0;
        while (!cab.motion.stops().isEmpty() && ticks++ < 1500) data.tick();
        helper.assertTrue(ticks < 1500, "Lift failed to reach its landing");
        helper.assertTrue(top.getY() == cab.motion.position(), "Lift did not stop exactly at its landing");
        helper.assertTrue(!((LiftBlockData) level.getBlockEntity(door)).isOpen(), "Departed landing door remained open");
        var saved = data.save(new net.minecraft.nbt.CompoundTag());
        LiftCab restored = LiftCab.read(saved.getList("lifts", net.minecraft.nbt.Tag.TAG_COMPOUND).stream()
                .map(value -> (net.minecraft.nbt.CompoundTag) value)
                .filter(value -> value.getLong("id") == cab.id).findFirst().orElseThrow(), false);
        helper.assertTrue(cab.configuration.equals(restored.configuration), "Saved cab dimensions or offsets changed");
        helper.assertTrue(cab.floors().equals(restored.floors()), "Saved landings changed");
        helper.assertTrue(cab.name.equals(restored.name) && cab.color == restored.color, "Saved cab name or color changed");
        helper.assertTrue(restored.musicEnabled, "Saved music setting changed");
        helper.assertTrue(restored.musicVolume() == 70, "Saved music volume changed");
        helper.assertTrue(restored.motion.doorDwellSeconds() == 8, "Saved door timer changed");
        helper.assertTrue(top.getY() == restored.motion.position(), "Saved cab resumed at the wrong landing");
        BlockPos topDoor = door.above(12);
        placeOddDoor(level, topDoor);
        for (int tick = 0; tick < 250; tick++) data.tick();
        helper.assertTrue(cab.motion.doorValue() == 0 && !((LiftBlockData) level.getBlockEntity(topDoor)).isOpen(),
                "Idle cabin or landing doors did not close after the configured dwell");
        BlockPos station = bottom.west(2);
        level.setBlock(station, LiftRegistries.BUTTONS.get().defaultBlockState(), Block.UPDATE_ALL);
        ((LiftBlockData) level.getBlockEntity(station)).registerFloor(top, true);
        var messages = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        var player = new net.minecraftforge.common.util.FakePlayer(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "LiftCallTest")) {
            @Override public void displayClientMessage(net.minecraft.network.chat.Component message, boolean actionBar) {
                messages.add(message);
            }
        };
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        player.setPos(Vec3.atCenterOf(station));
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(station).add(0, 0.125, 0), Direction.SOUTH, station, false);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        var parked = cab.motion.snapshot();
        helper.assertTrue(!player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit)
                .consumesAction(), "Locked call station accepted a call");
        helper.assertTrue(cab.motion.snapshot().equals(parked), "Locked call station changed cabin motion");
        helper.assertTrue(cab.motion.doorValue() == 0, "Locked call station opened the doors");
        helper.assertTrue(messages.stream().anyMatch(message ->
                        message.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents contents
                                && contents.getKey().equals("port.mtr.call_station_locked")),
                "Locked call station silently ignored the click without explaining how to unlock it");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(LiftRegistries.BRUSH.get()));
        helper.assertTrue(player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit)
                .consumesAction(), "Brush did not unlock the call station");
        helper.assertTrue(level.getBlockState(station).getValue(LiftControlBlocks.UNLOCKED),
                "Brush left the call station locked");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.assertTrue(player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit)
                .consumesAction(), "Unlocked same-floor wall call was not accepted");
        for (int tick = 0; tick < 30; tick++) data.tick();
        helper.assertTrue(((LiftBlockData) level.getBlockEntity(topDoor)).isOpen(),
                "Wall call did not reopen idle landing doors");
        for (int tick = 0; tick < 250; tick++) data.tick();
        helper.assertTrue(cab.motion.doorValue() == 0 && !((LiftBlockData) level.getBlockEntity(topDoor)).isOpen(),
                "Reopened landing doors failed to close automatically");
        helper.succeed();
    }

    @GameTest(template = "empty15x25x15", timeoutTicks = 2000)
    public static void brushStopsTheWholeElevatorBetweenFloorsAndRestoresService(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        LiftWorldData data = LiftWorldData.get(level);
        BlockPos bottom = helper.absolutePos(new BlockPos(4, 2, 4));
        BlockPos top = bottom.above(12);
        makeColumn(level, bottom, top);
        LiftCab cab = data.refresh(bottom);
        cab.configuration = new LiftConfiguration(8, 3, 3, 1, 0, -1, true,
                LiftConfiguration.Style.TRANSPARENT, Direction.NORTH);
        BlockPos lowerDoor = BlockPos.containing(cab.center().x - 1, cab.center().y, cab.center().z + 2);
        BlockPos upperDoor = lowerDoor.above(12);
        placeOddDoor(level, lowerDoor);
        placeOddDoor(level, upperDoor);
        BlockPos rearDoor = lowerDoor.north(4);
        placeOddDoor(level, rearDoor);
        BlockPos other = bottom.east(7);
        makeColumn(level, other, other.above(12));
        LiftCab independent = data.refresh(other);
        cab.motion.requestInside(top.getY());
        int ticks = 0;
        while (cab.motion.position() < bottom.getY() + 2 && ticks++ < 250) data.tick();
        helper.assertTrue(ticks < 250 && cab.motion.position() < top.getY(), "Cab was not moving between floors");
        var route = cab.motion.stops();
        double stoppedY = cab.motion.position();
        var player = FakePlayerFactory.getMinecraft(level);
        player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
        player.setPos(Vec3.atCenterOf(lowerDoor));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(LiftRegistries.BRUSH.get()));
        helper.assertTrue(player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(lowerDoor), Direction.SOUTH, lowerDoor, false)).consumesAction(),
                "Brush did not toggle whole-cab service");
        helper.assertTrue(cab.motion.isOutOfService(), "Brush only locked one landing instead of stopping the cab");
        helper.assertTrue(!independent.motion.isOutOfService(), "Brush disabled an unrelated elevator");
        for (int tick = 0; tick < 100; tick++) data.tick();
        helper.assertTrue(cab.motion.position() == stoppedY && cab.motion.snapshot().speed() == 0,
                "Disabled cab moved or snapped to a landing");
        helper.assertTrue(cab.motion.doorValue() == 0 && !cab.frontCanOpen && !cab.backCanOpen,
                "Emergency stop opened cabin doors between floors");
        for (BlockPos origin : new BlockPos[] {lowerDoor, upperDoor, rearDoor}) {
            for (int x = 0; x < 3; x++) {
                for (int y = 0; y < 2; y++) {
                    BlockPos part = origin.east(x).above(y);
                    helper.assertTrue(!level.getBlockState(part).getValue(LiftControlBlocks.UNLOCKED)
                                    && !((LiftBlockData) level.getBlockEntity(part)).isOpen(),
                            "Emergency stop left a landing or rear door in service");
                }
            }
        }
        BlockPos station = bottom.west(2);
        level.setBlock(station, LiftRegistries.BUTTONS.get().defaultBlockState(), Block.UPDATE_ALL);
        ((LiftBlockData) level.getBlockEntity(station)).registerFloor(bottom, true);
        helper.assertTrue(!data.call(station, true) && route.equals(cab.motion.stops()),
                "Hall call dispatched an out-of-service cab");
        var restored = LiftCab.read(cab.write(false), false);
        helper.assertTrue(restored.motion.isOutOfService() && restored.motion.position() == stoppedY,
                "Saving an emergency-stopped cab teleported or restarted it");
        helper.assertTrue(data.refresh(bottom).motion.isOutOfService() && cab.motion.position() == stoppedY,
                "Opening the refresher bypassed the emergency stop");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(LiftRegistries.BRUSH.get()));
        player.setPos(Vec3.atCenterOf(upperDoor.above()));
        helper.assertTrue(player.gameMode.useItemOn(player, level, player.getOffhandItem(), InteractionHand.OFF_HAND,
                new BlockHitResult(Vec3.atCenterOf(upperDoor.above()), Direction.SOUTH, upperDoor.above(), false)).consumesAction(),
                "Offhand brush could not restore service from another landing");
        helper.assertTrue(!cab.motion.isOutOfService(), "Brush failed to restore service");
        for (int tick = 0; tick < 1500 && !cab.motion.stops().isEmpty(); tick++) data.tick();
        helper.assertTrue(cab.motion.position() == top.getY(), "Restored cab failed to finish its suspended journey");
        for (int tick = 0; tick < 50; tick++) data.tick();
        helper.assertTrue(((LiftBlockData) level.getBlockEntity(upperDoor)).isOpen(),
                "Restored cab did not re-enable its landing doors");
        helper.succeed();
    }

    @GameTest(template = "empty15x25x15", timeoutTicks = 2000)
    public static void choosesTheShortestServiceRouteAcrossLinkedLifts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        LiftWorldData data = LiftWorldData.get(level);
        BlockPos first = helper.absolutePos(new BlockPos(3, 2, 4));
        makeColumn(level, first, first.above(20));
        LiftCab a = data.refresh(first);
        a.motion.requestInside(first.getY() + 20);
        for (int tick = 0; tick < 1500 && !a.motion.stops().isEmpty(); tick++) data.tick();
        helper.assertTrue(a.motion.position() == first.getY() + 20, "First lift failed to reach its upper floor");
        BlockPos second = first.east(6);
        makeColumn(level, second, second.above(20));
        LiftCab b = data.refresh(second);
        b.motion.requestInside(second.getY() + 20);
        for (int tick = 0; tick < 1500 && b.motion.position() < second.getY() + 6; tick++) data.tick();
        var pending = b.motion.stops();
        BlockPos station = first.west(3);
        level.setBlock(station, LiftRegistries.BUTTONS.get().defaultBlockState(), Block.UPDATE_ALL);
        var buttons = (LiftBlockData) level.getBlockEntity(station);
        buttons.registerFloor(first, true);
        buttons.registerFloor(second, true);
        helper.assertTrue(data.call(station, true), "Linked station could not dispatch a lift");
        helper.assertTrue(a.motion.hasRequest(first.getY()), "Dispatch ignored the shorter service route");
        helper.assertTrue(pending.equals(b.motion.stops()), "Dispatch changed the non-selected lift");
        helper.succeed();
    }

    private static void makeColumn(ServerLevel level, BlockPos bottom, BlockPos top) {
        for (int y = bottom.getY(); y <= top.getY(); y++) {
            BlockPos pos = new BlockPos(bottom.getX(), y, bottom.getZ());
            var block = y == bottom.getY() || y == top.getY() ? LiftRegistries.FLOOR.get() : LiftRegistries.TRACK.get();
            level.setBlock(pos, block.defaultBlockState().setValue(LiftTrackBlock.FACING, Direction.NORTH), Block.UPDATE_ALL);
        }
    }

        @GameTest(template = "empty15x25x15", timeoutTicks = 2000)
        public static void boardsRidersRejectsForeignCommandsAndRestoresAbilitiesOnDismount(GameTestHelper helper) {
            var level = helper.getLevel();
            var data = LiftWorldData.get(level);
            BlockPos bottom = helper.absolutePos(new BlockPos(5, 2, 5));
            makeColumn(level, bottom, bottom.above(12));
            LiftCab cab = data.refresh(bottom);
            var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level,
                    new com.mojang.authlib.GameProfile(new java.util.UUID(0, 42), "LiftGameTest"));
            player.connection = FakePlayerFactory.getMinecraft(level).connection;
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setNoGravity(false);
            player.noPhysics = false;
            player.setShiftKeyDown(false);
            player.setPos(cab.center());
            level.addNewPlayer(player);
            try {
                for (int tick = 0; tick < 3; tick++) LiftRiding.tick(level, data);
                helper.assertTrue(cab.riders.containsKey(player.getUUID()), "Player did not board the actual cab");
                helper.assertTrue(!player.isNoGravity() && !player.noPhysics && !player.getAbilities().mayfly,
                        "Parked cab changed normal player physics");
                BlockPos door = BlockPos.containing(cab.center().x - 1, cab.center().y,
                        cab.center().z + cab.configuration.depth() / 2.0 + 0.5);
                placeOddDoor(level, door);
                for (int tick = 0; tick < 250; tick++) {
                    data.tick();
                    LiftRiding.tick(level, data);
                }
                helper.assertTrue(cab.motion.doorValue() == 0 && !((LiftBlockData) level.getBlockEntity(door)).isOpen(),
                        "Idle rider fixture did not close its cabin and landing doors");
                var doors = new net.minecraft.nbt.CompoundTag();
                doors.putLong("id", cab.id);
                doors.putBoolean("open", true);
                LiftPackets.handle(player, new LiftPackets.Command(LiftPackets.Action.DOORS, doors));
                for (int tick = 0; tick < 24; tick++) {
                    data.tick();
                    LiftRiding.tick(level, data);
                }
                helper.assertTrue(cab.motion.doorValue() == 24,
                        "Boarded passenger could not reopen cabin doors using the inside control");
                helper.assertTrue(((LiftBlockData) level.getBlockEntity(door)).isOpen(),
                        "Inside door control did not open landing " + door + "; configuration=" + cab.configuration
                                + "; center=" + cab.center() + "; available=" + cab.frontCanOpen
                                + "; lower=" + level.getBlockState(door) + "; upper=" + level.getBlockState(door.above()));
                helper.assertTrue(cab.motion.position() == bottom.getY(), "Opening doors moved the parked elevator");
                doors.putBoolean("open", false);
                LiftPackets.handle(player, new LiftPackets.Command(LiftPackets.Action.DOORS, doors));
                for (int tick = 0; tick < 24; tick++) {
                    data.tick();
                    LiftRiding.tick(level, data);
                }
                helper.assertTrue(cab.motion.doorValue() == 0 && !((LiftBlockData) level.getBlockEntity(door)).isOpen(),
                        "Boarded passenger could not close cabin and landing doors using the inside control");
                var parked = cab.motion.snapshot();
                doors.putInt("open", 1);
                LiftPackets.handle(player, new LiftPackets.Command(LiftPackets.Action.DOORS, doors));
                helper.assertTrue(cab.motion.snapshot().equals(parked), "Malformed door control changed the parked cabin");
                doors.putBoolean("open", true);
                LiftRiding.setVr(player, true);
                LiftRiding.tick(level, data);
                helper.assertTrue(player.getVehicle() == null, "Parked VR rider was locked into a seat");
                cab.motion.requestInside(bottom.getY() + 12);
                for (int tick = 0; tick < 200 && cab.motion.position() < bottom.getY() + 2; tick++) {
                    data.tick();
                    LiftRiding.tick(level, data);
                }
                helper.assertTrue(cab.motion.position() >= bottom.getY() + 2, "VR seat did not travel with the cab");
                helper.assertTrue(player.getVehicle() instanceof LiftSeatEntity, "Moving VR rider did not receive its seat");
                var seat = player.getVehicle();
                var moving = cab.motion.snapshot();
                LiftPackets.handle(player, new LiftPackets.Command(LiftPackets.Action.DOORS, doors));
                helper.assertTrue(cab.motion.snapshot().equals(moving), "Inside control opened or stopped a moving lift");
                helper.assertTrue(seat.position().distanceTo(player.position()) < 1E-6
                                && seat.position().distanceTo(cab.riderPosition(cab.riders.get(player.getUUID()))) < 1E-6,
                        "Moving VR seat or rider left its cab position");
                cab.setOutOfService(true);
                double emergencyY = cab.motion.position();
                var suspended = cab.motion.stops();
                var blockedRequest = new net.minecraft.nbt.CompoundTag();
                blockedRequest.putLong("id", cab.id);
                blockedRequest.putInt("floor", bottom.getY());
                LiftPackets.handle(player, new LiftPackets.Command(LiftPackets.Action.REQUEST, blockedRequest));
                var emergency = cab.motion.snapshot();
                LiftPackets.handle(player, new LiftPackets.Command(LiftPackets.Action.DOORS, doors));
                helper.assertTrue(cab.motion.snapshot().equals(emergency), "Inside door control bypassed emergency stop");
                for (int tick = 0; tick < 35; tick++) {
                    data.tick();
                    LiftRiding.tick(level, data);
                }
                helper.assertTrue(cab.motion.position() == emergencyY && suspended.equals(cab.motion.stops()),
                        "Emergency stop accepted a rider request or moved the cab");
                helper.assertTrue(cab.riders.containsKey(player.getUUID()) && player.getVehicle() == null
                                && seat.isRemoved() && !player.isNoGravity() && !player.noPhysics,
                        "Emergency stop lost its rider or retained transport overrides");
                cab.setOutOfService(false);
                player.setShiftKeyDown(true);
                for (int tick = 0; tick < 32; tick++) LiftRiding.tick(level, data);
                helper.assertTrue(!cab.riders.containsKey(player.getUUID()), "Holding Shift failed to dismount");
                helper.assertTrue(!player.isNoGravity() && !player.noPhysics && !player.getAbilities().mayfly,
                        "Dismount left transport abilities enabled");
                helper.assertTrue(player.getVehicle() == null && seat.isRemoved(), "Dismount left a VR seat behind");
                var unoccupied = cab.motion.snapshot();
                LiftPackets.handle(player, new LiftPackets.Command(LiftPackets.Action.DOORS, doors));
                helper.assertTrue(cab.motion.snapshot().equals(unoccupied), "Non-rider changed the elevator doors");
                var request = new net.minecraft.nbt.CompoundTag();
                request.putLong("id", cab.id);
                request.putInt("floor", bottom.getY() + 12);
                var before = cab.motion.stops();
                LiftPackets.handle(player, new LiftPackets.Command(LiftPackets.Action.REQUEST, request));
                helper.assertTrue(before.equals(cab.motion.stops()), "Non-rider changed the lift queue");
                var configure = cab.write(true);
                configure.putString("name", "Unauthorized");
                LiftPackets.handle(player, new LiftPackets.Command(LiftPackets.Action.CONFIGURE, configure));
                helper.assertTrue(!cab.name.equals("Unauthorized"), "Configuration without an editor grant was accepted");
                player.setShiftKeyDown(false);
                player.setPos(Vec3.atCenterOf(bottom));
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(LiftRegistries.REFRESHER.get()));
                BlockPos track = bottom.above();
                helper.assertTrue(player.gameMode.useItemOn(player, level, player.getOffhandItem(), InteractionHand.OFF_HAND,
                        new BlockHitResult(Vec3.atCenterOf(track), Direction.SOUTH, track, false)).consumesAction(),
                        "Offhand refresher did not open the cab editor");
                configure = cab.write(true);
                configure.putString("name", "Offhand cab");
                configure.putBoolean("music_enabled", true);
                configure.putInt("music_volume", 70);
                configure.putInt("lift_width", 5);
                configure.putInt("lift_depth", 3);
                configure.putString("lift_style", "OPAQUE");
                configure.putString("lift_door_style", "TRANSPARENT");
                configure.putInt("door_dwell_seconds", 10);
                LiftPackets.handle(player, new LiftPackets.Command(LiftPackets.Action.CONFIGURE, configure));
                helper.assertTrue(cab.name.equals("Offhand cab"), "Offhand refresher could not configure the cab");
                var configured = cab.configuration;
                helper.assertTrue(cab.musicEnabled && configured.width() == 5 && configured.depth() == 3,
                        "Cab editor did not save its music setting or dimensions");
                helper.assertTrue(cab.musicVolume() == 70, "Cab editor did not save music volume");
                helper.assertTrue(configured.style() == LiftConfiguration.Style.OPAQUE
                                && configured.doorStyle() == LiftConfiguration.Style.TRANSPARENT,
                        "Cab editor coupled wall and door styles");
                helper.assertTrue(player.gameMode.useItemOn(player, level, player.getOffhandItem(), InteractionHand.OFF_HAND,
                        new BlockHitResult(Vec3.atCenterOf(track), Direction.SOUTH, track, false)).consumesAction(),
                        "Refresher could not reopen a configured elevator");
                helper.assertTrue(cab.configuration.equals(configured) && cab.musicEnabled,
                        "Reopening the refresher reset saved size or music");
                helper.assertTrue(cab.musicVolume() == 70, "Reopening the refresher reset music volume");
                helper.assertTrue(cab.motion.doorDwellSeconds() == 10, "Reopening the refresher reset its saved door timer");
                for (int invalidTimer : new int[] {2, 21}) {
                    configure.putInt("door_dwell_seconds", invalidTimer);
                    LiftPackets.handle(player, new LiftPackets.Command(LiftPackets.Action.CONFIGURE, configure));
                    helper.assertTrue(cab.motion.doorDwellSeconds() == 10, "Server accepted an invalid door timer");
                }
                configure.putInt("door_dwell_seconds", 10);
                configure.putString("name", "Invalid volume");
                for (int invalidVolume : new int[] {-1, 101}) {
                    configure.putInt("music_volume", invalidVolume);
                    LiftPackets.handle(player, new LiftPackets.Command(LiftPackets.Action.CONFIGURE, configure));
                    helper.assertTrue(cab.musicVolume() == 70 && cab.name.equals("Offhand cab"),
                            "Invalid volume was accepted or partially changed cabin settings");
                }
                configure.putString("music_volume", "70");
                LiftPackets.handle(player, new LiftPackets.Command(LiftPackets.Action.CONFIGURE, configure));
                helper.assertTrue(cab.musicVolume() == 70 && cab.name.equals("Offhand cab"),
                        "Server accepted a music volume with the wrong tag type");
                configure.remove("music_volume");
                LiftPackets.handle(player, new LiftPackets.Command(LiftPackets.Action.CONFIGURE, configure));
                helper.assertTrue(cab.musicVolume() == 70 && cab.name.equals("Offhand cab"),
                        "Server accepted a missing music volume");
                configure.putInt("music_volume", 70);
                for (var malformed : java.util.List.of(net.minecraft.nbt.StringTag.valueOf("INVALID"),
                        net.minecraft.nbt.IntTag.valueOf(1))) {
                    configure.put("lift_door_style", malformed);
                    LiftPackets.handle(player, new LiftPackets.Command(LiftPackets.Action.CONFIGURE, configure));
                    helper.assertTrue(cab.configuration.equals(configured) && cab.name.equals("Offhand cab"),
                            "Invalid door style was accepted or partially changed cabin settings");
                }
                configure.remove("lift_door_style");
                LiftPackets.handle(player, new LiftPackets.Command(LiftPackets.Action.CONFIGURE, configure));
                helper.assertTrue(cab.configuration.equals(configured), "Server accepted a missing door style");
                configure.putString("lift_door_style", "TRANSPARENT");
                player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                configure.putString("name", "No tool");
                LiftPackets.handle(player, new LiftPackets.Command(LiftPackets.Action.CONFIGURE, configure));
                helper.assertTrue(cab.name.equals("Offhand cab"), "Cab editor accepted a command without its tool");
                player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(LiftRegistries.BRUSH.get()));
                helper.assertTrue(player.gameMode.useItemOn(player, level, player.getOffhandItem(), InteractionHand.OFF_HAND,
                        new BlockHitResult(Vec3.atCenterOf(bottom), Direction.SOUTH, bottom, false)).consumesAction(),
                        "Offhand brush did not open the floor editor");
                var floor = (LiftFloorData) level.getBlockEntity(bottom);
                var edit = floor.getUpdateTag();
                edit.putLong("pos", bottom.asLong());
                edit.putString("floor_number", "B2");
                edit.putString("floor_description", "Offhand floor");
                edit.putBoolean("should_ding", true);
                LiftPackets.handle(player, new LiftPackets.Command(LiftPackets.Action.FLOOR, edit));
                helper.assertTrue(floor.floorNumber().equals("B2") && floor.floorDescription().equals("Offhand floor")
                        && floor.shouldDing(), "Offhand brush could not save floor data");
                player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                edit.putString("floor_number", "No tool");
                LiftPackets.handle(player, new LiftPackets.Command(LiftPackets.Action.FLOOR, edit));
                helper.assertTrue(floor.floorNumber().equals("B2"), "Floor editor accepted a command without its tool");
            } finally {
                LiftRiding.release(player, true);
                LiftPackets.closeEditor(player.getUUID());
                player.setShiftKeyDown(false);
                level.removePlayerImmediately(player, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
            }
            helper.succeed();
        }

        @GameTest(template = "empty15x25x15", timeoutTicks = 2000)
        public static void placesAllPanelsAndEscalatorsWithoutPartialAssemblies(GameTestHelper helper) {
            var level = helper.getLevel();
            var player = FakePlayerFactory.getMinecraft(level);
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setYRot(180);
            int index = 0;
            for (var block : new Block[] {LiftRegistries.PANEL_EVEN_1.get(), LiftRegistries.PANEL_ODD_1.get(),
                    LiftRegistries.PANEL_EVEN_2.get(), LiftRegistries.PANEL_ODD_2.get()}) {
                BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2 + index++ * 2));
                player.setPos(Vec3.atCenterOf(origin));
                level.setBlock(origin.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                var item = Block.byItem(net.minecraft.world.item.Item.byBlock(block));
                helper.assertTrue(item == block, "Panel item no longer resolves to its block");
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(block, 2));
                var hit = new BlockHitResult(Vec3.atCenterOf(origin.below()), Direction.UP, origin.below(), false);
                var context = new UseOnContext(player, InteractionHand.MAIN_HAND, hit);
                int width = LiftControlBlocks.Panel.width(block.defaultBlockState());
                level.setBlock(origin.east(width - 1), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                helper.assertTrue(player.getMainHandItem().getItem().useOn(context) == InteractionResult.FAIL,
                        "Obstructed panel did not fail");
                helper.assertTrue(level.getBlockState(origin).isAir() && player.getMainHandItem().getCount() == 2,
                        "Failed panel placement left a block or consumed an item");
                level.setBlock(origin.east(width - 1), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                helper.assertTrue(player.getMainHandItem().getItem().useOn(context) == InteractionResult.CONSUME,
                        "Clear panel could not be placed");
                for (int x = 0; x < width; x++) helper.assertTrue(level.getBlockState(origin.east(x)).is(block),
                        "Panel lost an assembly section");
            }
            BlockPos origin = helper.absolutePos(new BlockPos(9, 2, 2));
            level.setBlock(origin.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(LiftRegistries.ESCALATOR.get(), 2));
            var context = new UseOnContext(player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(origin.below()), Direction.UP, origin.below(), false));
            level.setBlock(origin.east().above(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            helper.assertTrue(LiftRegistries.ESCALATOR.get().useOn(context) == InteractionResult.FAIL, "Obstructed escalator did not fail");
            helper.assertTrue(level.getBlockState(origin).isAir() && player.getMainHandItem().getCount() == 2,
                    "Failed escalator placement changed the world or inventory");
            level.setBlock(origin.east().above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            helper.assertTrue(LiftRegistries.ESCALATOR.get().useOn(context) == InteractionResult.CONSUME, "Clear escalator did not place");
            helper.assertTrue(level.getBlockState(origin).is(LiftRegistries.STEP.get())
                    && level.getBlockState(origin.east().above()).is(LiftRegistries.SIDE.get()), "Escalator assembly is incomplete");
            var escalatorFacing = level.getBlockState(origin).getValue(EscalatorBlocks.FACING);
            for (var direction : new Direction[] {escalatorFacing, escalatorFacing.getOpposite()}) {
                var next = origin.relative(direction);
                level.setBlock(next.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(LiftRegistries.ESCALATOR.get()));
                helper.assertTrue(player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(next.below()), Direction.UP, next.below(), false)).consumesAction(),
                        "Could not extend the escalator");
            }
            helper.assertTrue(level.getBlockState(origin).getValue(EscalatorBlocks.ORIENTATION) == EscalatorBlocks.Orientation.FLAT,
                    "Escalator did not form a flat moving step");
            var oldState = new net.minecraft.nbt.CompoundTag();
            oldState.putString("Name", "mtr:escalator_step");
            var oldProperties = new net.minecraft.nbt.CompoundTag();
            oldProperties.putString("facing", "north");
            oldProperties.putString("side", "left");
            oldProperties.putString("orientation", "flat");
            oldProperties.putString("direction", "true");
            oldState.put("Properties", oldProperties);
            var loaded = net.minecraft.world.level.block.state.BlockState.CODEC
                    .parse(net.minecraft.nbt.NbtOps.INSTANCE, oldState).getOrThrow(false,
                            message -> { throw new AssertionError(message); });
            helper.assertTrue(loaded.getValue(EscalatorBlocks.STATUS) && loaded.getValue(EscalatorBlocks.DIRECTION),
                    "Original escalator state lost its running direction on load");
            player.setPos(Vec3.atCenterOf(origin));
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(LiftRegistries.BRUSH.get()));
            var brushHit = new BlockHitResult(Vec3.atCenterOf(origin), Direction.UP, origin, false);
            helper.assertTrue(player.gameMode.useItemOn(player, level, player.getMainHandItem(),
                    InteractionHand.MAIN_HAND, brushHit).consumesAction(), "Brush did not stop the original running state");
            var pig = net.minecraft.world.entity.EntityType.PIG.create(level);
            helper.assertTrue(pig != null && level.addFreshEntity(pig), "Could not create escalator rider");
            try {
                for (int cycle = 0; cycle < 3; cycle++) {
                    helper.assertTrue(player.gameMode.useItemOn(player, level, player.getMainHandItem(),
                            InteractionHand.MAIN_HAND, brushHit).consumesAction(), "Brush did not operate escalator");
                    var state = level.getBlockState(origin);
                    var partner = level.getBlockState(origin.east());
                    boolean running = cycle < 2;
                    boolean direction = cycle == 0;
                    helper.assertTrue(state.getValue(EscalatorBlocks.STATUS) == running
                                    && state.getValue(EscalatorBlocks.DIRECTION) == direction
                                    && partner.getValue(EscalatorBlocks.STATUS) == running
                                    && partner.getValue(EscalatorBlocks.DIRECTION) == direction
                                    && level.getBlockState(origin.relative(escalatorFacing)).getValue(EscalatorBlocks.STATUS) == running
                                    && level.getBlockState(origin.relative(escalatorFacing.getOpposite())).getValue(EscalatorBlocks.STATUS) == running,
                            "Brush did not propagate the escalator cycle");
                    pig.setPos(origin.getX() + 0.5, origin.getY() + 15 / 16.0, origin.getZ() + 0.5);
                    pig.setDeltaMovement(Vec3.ZERO);
                    pig.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(0.001, 0, 0));
                    var facing = state.getValue(EscalatorBlocks.FACING);
                    double along = pig.getDeltaMovement().x * facing.getStepX()
                            + pig.getDeltaMovement().z * facing.getStepZ();
                    helper.assertTrue(cycle == 0 ? along > 0.09 : cycle == 1 ? along < -0.09 : Math.abs(along) < 1E-6,
                            "Escalator did not move its rider in the selected direction");
                }
            } finally {
                pig.discard();
            }
            testNaturalEscalatorAssembly(helper);
            testSlopedEscalatorMovement(helper);
            testSmoothEscalatorTravel(helper);
            var rollback = new java.util.LinkedHashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
            BlockPos first = helper.absolutePos(new BlockPos(9, 2, 9));
            rollback.put(first, Blocks.STONE.defaultBlockState());
            rollback.put(first.east(), Blocks.AIR.defaultBlockState());
            helper.assertTrue(!BlockAssembly.place(level, rollback) && level.getBlockState(first).isAir(),
                    "A failed block write was not rolled back");
            helper.succeed();
        }

    @GameTest(template = "empty15x25x15", timeoutTicks = 2000)
    public static void linksEveryPanelSectionAndCallStationThroughActualRightClicks(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.getMinecraft(level);
        player.setShiftKeyDown(false);
        player.setYRot(180);
        BlockPos floor = helper.absolutePos(new BlockPos(10, 2, 10));
        level.setBlock(floor, LiftRegistries.FLOOR.get().defaultBlockState(), Block.UPDATE_ALL);
        BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2));
        player.setPos(Vec3.atCenterOf(origin));
        for (var mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) {
            player.gameMode.changeGameModeForPlayer(mode);
            for (var block : new Block[] {LiftRegistries.PANEL_EVEN_1.get(), LiftRegistries.PANEL_ODD_1.get(),
                    LiftRegistries.PANEL_EVEN_2.get(), LiftRegistries.PANEL_ODD_2.get(), LiftRegistries.BUTTONS.get()}) {
                for (int x = 0; x < 3; x++) level.setBlock(origin.east(x), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                level.setBlock(origin.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(block));
                helper.assertTrue(player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(origin.below()), Direction.UP, origin.below(), false)).consumesAction(),
                        "Could not place controls through actual right-click");
                int width = block instanceof LiftControlBlocks.Panel ? LiftControlBlocks.Panel.width(block.defaultBlockState()) : 1;
                for (int x = 0; x < width; x++) {
                    for (boolean floorFirst : new boolean[] {false, true}) {
                        for (var tool : new LiftLinkItem[] {LiftRegistries.CONNECTOR.get(), LiftRegistries.REMOVER.get()}) {
                            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(tool));
                            BlockPos first = floorFirst ? floor : origin.east(x);
                            BlockPos second = floorFirst ? origin.east(x) : floor;
                            for (BlockPos clicked : new BlockPos[] {first, second}) {
                                helper.assertTrue(player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                                        new BlockHitResult(Vec3.atCenterOf(clicked), Direction.SOUTH, clicked, false)).consumesAction(),
                                        "Link click was intercepted for " + block + " in " + mode);
                            }
                            for (int part = 0; part < width; part++) {
                                var data = (LiftBlockData) level.getBlockEntity(origin.east(part));
                                helper.assertTrue(data.tracks().contains(floor) == (tool == LiftRegistries.CONNECTOR.get()),
                                        "Link operation did not reach every section of " + block + " in " + mode);
                            }
                        }
                    }
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty15x25x15", timeoutTicks = 2000)
    public static void savesLoadsAndConvertsEveryLegacyLiftVariant(GameTestHelper helper) {
        var level = helper.getLevel();
        var data = LiftWorldData.get(level);
        BlockPos bottom = helper.absolutePos(new BlockPos(6, 2, 6));
        int[][] sizes = {{2, 2}, {3, 2}, {3, 3}, {4, 3}, {4, 4}};
        for (int[] size : sizes) {
            for (boolean doubleSided : new boolean[] {false, true}) {
                String name = "lift_" + size[0] + "_" + size[1] + (doubleSided ? "_double_sided" : "");
                var key = new net.minecraft.resources.ResourceLocation("mtr", name);
                var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(key);
                var original = type.create(level);
                helper.assertTrue(original instanceof LegacyLiftEntity, "Missing legacy entity " + name);
                original.setPos(bottom.getX() + 0.5, bottom.getY(), bottom.getZ() + 0.5);
                original.setYRot(90);
                var first = net.minecraft.world.entity.EntityType.PIG.create(level);
                var second = net.minecraft.world.entity.EntityType.PIG.create(level);
                helper.assertTrue(first != null && second != null && first.startRiding(original)
                        && second.startRiding(original), "Legacy lift rejected distinct passengers: " + name);
                var entityTag = new net.minecraft.nbt.CompoundTag();
                helper.assertTrue(original.save(entityTag), "Legacy lift could not be saved: " + name);
                var restoredEntity = net.minecraft.world.entity.EntityType.loadEntityRecursive(entityTag, level, entity -> entity);
                helper.assertTrue(restoredEntity instanceof LegacyLiftEntity && restoredEntity.getType() == type
                                && restoredEntity.getPassengers().size() == 2,
                        "Legacy lift or passengers did not survive load: " + name);
                makeColumn(level, bottom, bottom.above(8));
                restoredEntity.tick();
                helper.assertTrue(restoredEntity.isRemoved(), "Legacy lift did not convert: " + name);
                var cab = data.lifts().stream().filter(lift -> lift.floors().contains(bottom)).findFirst().orElseThrow();
                var config = cab.configuration;
                helper.assertTrue(config.width() == size[0] && config.depth() == size[1]
                                && config.doubleSided() == doubleSided && config.offsetX() == 1
                                && config.offsetZ() == 1 && config.facing() == Direction.fromYRot(-90),
                        "Legacy lift converted with incorrect geometry or facing: " + name);
                var saved = data.save(new net.minecraft.nbt.CompoundTag());
                var savedCab = saved.getList("lifts", net.minecraft.nbt.Tag.TAG_COMPOUND).stream()
                        .map(value -> (net.minecraft.nbt.CompoundTag) value)
                        .filter(value -> value.getLong("id") == cab.id).findFirst().orElseThrow();
                var reloaded = LiftCab.read(savedCab, false);
                helper.assertTrue(config.equals(reloaded.configuration) && cab.floors().equals(reloaded.floors()),
                        "Converted lift did not retain its geometry or floors after saving: " + name);
                for (int y = 0; y <= 8; y++) level.setBlock(bottom.above(y), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                data.tick();
                helper.assertTrue(data.find(cab.id).isEmpty(), "Test lift was not removed between variants");
            }
        }
        var unresolvedType = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(
                new net.minecraft.resources.ResourceLocation("mtr", "lift_2_2"));
        var unresolved = unresolvedType.create(level);
        helper.assertTrue(unresolved instanceof LegacyLiftEntity, "Missing unresolved legacy lift fixture");
        unresolved.setPos(bottom.getX() + 0.5, bottom.getY(), bottom.getZ() + 0.5);
        for (int tick = 0; tick < 201; tick++) unresolved.tick();
        helper.assertTrue(!unresolved.isRemoved(), "Unconvertible legacy lift was discarded before its original retry limit");
        unresolved.tick();
        helper.assertTrue(unresolved.isRemoved(), "Unconvertible legacy lift exceeded its original retry limit");
        helper.succeed();
    }

    private static void testNaturalEscalatorAssembly(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.getMinecraft(level);
        int[] heights = {0, 0, 1, 2, 2};
        var orientations = new EscalatorBlocks.Orientation[] {
                EscalatorBlocks.Orientation.LANDING_BOTTOM, EscalatorBlocks.Orientation.TRANSITION_BOTTOM,
                EscalatorBlocks.Orientation.SLOPE, EscalatorBlocks.Orientation.TRANSITION_TOP,
                EscalatorBlocks.Orientation.LANDING_TOP};
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            BlockPos start = helper.absolutePos(new BlockPos(7, 15, 7)).relative(facing.getOpposite(), 2);
            var occupied = new java.util.LinkedHashSet<BlockPos>();
            player.setYRot(facing.toYRot());
            try {
                for (int row = 0; row < heights.length; row++) {
                    BlockPos base = start.relative(facing, row).above(heights[row]);
                    for (int side = 0; side < 2; side++) {
                        BlockPos pos = base.relative(facing.getClockWise(), side);
                        level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                        occupied.add(pos.below());
                        occupied.add(pos);
                        occupied.add(pos.above());
                    }
                    player.setPos(Vec3.atCenterOf(base));
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(LiftRegistries.ESCALATOR.get()));
                    helper.assertTrue(player.gameMode.useItemOn(player, level, player.getMainHandItem(),
                            InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(base.below()),
                                    Direction.UP, base.below(), false)).consumesAction(),
                            "Could not place natural escalator row " + row + " facing " + facing);
                }
                for (int row = 0; row < heights.length; row++) {
                    for (int side = 0; side < 2; side++) {
                        BlockPos pos = start.relative(facing, row).above(heights[row]).relative(facing.getClockWise(), side);
                        var step = level.getBlockState(pos);
                        var rail = level.getBlockState(pos.above());
                        helper.assertTrue(step.is(LiftRegistries.STEP.get()) && rail.is(LiftRegistries.SIDE.get())
                                        && step.getValue(EscalatorBlocks.ORIENTATION) == orientations[row]
                                        && rail.getValue(EscalatorBlocks.ORIENTATION) == orientations[row],
                                "Natural escalator did not form " + orientations[row] + " facing " + facing + " side " + side);
                    }
                }
            } finally {
                for (BlockPos pos : occupied) level.setBlock(pos, Blocks.AIR.defaultBlockState(),
                        Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_CLIENTS);
            }
        }
    }

    private static void testSlopedEscalatorMovement(GameTestHelper helper) {
        var level = helper.getLevel();
        var chicken = net.minecraft.world.entity.EntityType.CHICKEN.create(level);
        helper.assertTrue(chicken != null && level.addFreshEntity(chicken), "Could not create sloped escalator rider");
        try {
            BlockPos center = helper.absolutePos(new BlockPos(7, 9, 7));
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                for (var orientation : new EscalatorBlocks.Orientation[] {
                        EscalatorBlocks.Orientation.TRANSITION_BOTTOM, EscalatorBlocks.Orientation.SLOPE,
                        EscalatorBlocks.Orientation.TRANSITION_TOP}) {
                    BlockPos behind = center.relative(facing.getOpposite());
                    if (orientation != EscalatorBlocks.Orientation.TRANSITION_BOTTOM) behind = behind.below();
                    BlockPos ahead = center.relative(facing);
                    if (orientation != EscalatorBlocks.Orientation.TRANSITION_TOP) ahead = ahead.above();
                    var plan = new java.util.LinkedHashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
                    for (BlockPos section : new BlockPos[] {behind, center, ahead, ahead.relative(facing)}) {
                        for (int side = 0; side < 2; side++) {
                            BlockPos pos = section.relative(facing.getClockWise(), side);
                            var half = side == 0 ? EscalatorBlocks.Side.LEFT : EscalatorBlocks.Side.RIGHT;
                            plan.put(pos, LiftRegistries.STEP.get().defaultBlockState()
                                    .setValue(EscalatorBlocks.FACING, facing).setValue(EscalatorBlocks.SIDE, half));
                            plan.put(pos.above(), LiftRegistries.SIDE.get().defaultBlockState()
                                    .setValue(EscalatorBlocks.FACING, facing).setValue(EscalatorBlocks.SIDE, half));
                        }
                    }
                    helper.assertTrue(BlockAssembly.place(level, plan), "Could not assemble sloped escalator fixture");
                    for (BlockPos pos : plan.keySet()) {
                        var state = level.getBlockState(pos);
                        if (state.getBlock() instanceof EscalatorBlocks.Step step) {
                            level.setBlock(pos, state.setValue(EscalatorBlocks.ORIENTATION, step.orientation(level, pos, state)),
                                    Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_CLIENTS);
                        }
                    }
                    helper.assertTrue(level.getBlockState(center).getValue(EscalatorBlocks.ORIENTATION) == orientation,
                            "Wrong escalator transition for " + facing + " " + orientation);
                    for (int mode = 0; mode < 3; mode++) {
                        boolean running = mode != 2;
                        boolean forward = mode == 0;
                        for (BlockPos pos : plan.keySet()) {
                            var state = level.getBlockState(pos);
                            if (state.getBlock() instanceof EscalatorBlocks.Step) {
                                level.setBlock(pos, state.setValue(EscalatorBlocks.STATUS, running)
                                                .setValue(EscalatorBlocks.DIRECTION, forward),
                                        Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_CLIENTS);
                            }
                        }
                        double height = orientation == EscalatorBlocks.Orientation.TRANSITION_BOTTOM ? 15 / 16.0 : 0.5;
                        double offset = orientation == EscalatorBlocks.Orientation.TRANSITION_BOTTOM ? 0 : -0.3;
                        chicken.setPos(center.getX() + 0.5 + facing.getStepX() * offset, center.getY() + height,
                                center.getZ() + 0.5 + facing.getStepZ() * offset);
                        chicken.setDeltaMovement(Vec3.ZERO);
                        double initialY = chicken.getY();
                        chicken.move(net.minecraft.world.entity.MoverType.SELF,
                                new Vec3(facing.getStepX() * 0.001, 0, facing.getStepZ() * 0.001));
                        double along = chicken.getDeltaMovement().x * facing.getStepX()
                                + chicken.getDeltaMovement().z * facing.getStepZ();
                        helper.assertTrue(mode == 0 ? along > 0.09 : mode == 1 ? along < -0.09 : Math.abs(along) < 1E-6,
                                "Wrong slope impulse: " + facing + " " + orientation + " mode " + mode);
                        helper.assertTrue(Math.abs(chicken.getY() - initialY) < 1E-6
                                        && Math.abs(chicken.getDeltaMovement().y) < 1E-6,
                                "Escalator impulse unexpectedly changed rider Y");
                        Vec3 beforeMove = chicken.position();
                        chicken.move(net.minecraft.world.entity.MoverType.SELF,
                                new Vec3(chicken.getDeltaMovement().x, 0, chicken.getDeltaMovement().z));
                        Vec3 displacement = chicken.position().subtract(beforeMove);
                        double distance = displacement.x * facing.getStepX() + displacement.z * facing.getStepZ();
                        helper.assertTrue(mode == 0 ? distance > 0.08 : mode == 1 ? distance < -0.08 : Math.abs(distance) < 1E-6,
                                "Wrong slope displacement: " + facing + " " + orientation + " mode " + mode);
                    }
                    for (BlockPos pos : plan.keySet()) level.setBlock(pos, Blocks.AIR.defaultBlockState(),
                            Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_CLIENTS);
                }
            }
        } finally {
            chicken.discard();
        }
    }

    private static void testSmoothEscalatorTravel(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.getMinecraft(level);
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        BlockPos floor = helper.absolutePos(new BlockPos(1, 9, 1));
        for (int z = 0; z < 8; z++) level.setBlock(floor.south(z), Blocks.STONE.defaultBlockState(), 3);
        player.setPos(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5);
        player.setYRot(0);
        player.setDeltaMovement(0, -0.0784, 0);
        player.setOnGround(true);
        double walkingSpeed = 0;
        for (int tick = 0; tick < 15; tick++) {
            double before = player.getZ();
            player.travel(new Vec3(0, 0, 1));
            if (tick >= 10) walkingSpeed += (player.getZ() - before) / 5;
        }
        for (int z = 0; z < 8; z++) level.setBlock(floor.south(z), Blocks.AIR.defaultBlockState(), 3);
        helper.assertTrue(walkingSpeed > 0.19 && walkingSpeed < 0.25, "Invalid walking baseline: " + walkingSpeed);
        int[] heights = {0, 0, 1, 2, 2};
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            BlockPos start = helper.absolutePos(new BlockPos(7, 9, 7)).relative(facing.getOpposite(), 2);
            var plan = new java.util.LinkedHashMap<BlockPos, net.minecraft.world.level.block.state.BlockState>();
            plan.put(start.relative(facing.getOpposite()), Blocks.STONE.defaultBlockState());
            plan.put(start.relative(facing.getOpposite()).relative(facing.getClockWise()), Blocks.STONE.defaultBlockState());
            for (int row = 0; row < heights.length; row++) {
                for (int side = 0; side < 2; side++) {
                    BlockPos pos = start.relative(facing, row).above(heights[row]).relative(facing.getClockWise(), side);
                    var half = side == 0 ? EscalatorBlocks.Side.LEFT : EscalatorBlocks.Side.RIGHT;
                    plan.put(pos, LiftRegistries.STEP.get().defaultBlockState()
                            .setValue(EscalatorBlocks.FACING, facing).setValue(EscalatorBlocks.SIDE, half));
                    plan.put(pos.above(), LiftRegistries.SIDE.get().defaultBlockState()
                            .setValue(EscalatorBlocks.FACING, facing).setValue(EscalatorBlocks.SIDE, half));
                }
            }
            helper.assertTrue(BlockAssembly.place(level, plan), "Could not assemble smooth escalator fixture");
            try {
                for (BlockPos pos : plan.keySet()) {
                    var state = level.getBlockState(pos);
                    if (state.getBlock() instanceof EscalatorBlocks.Step step) {
                        level.setBlock(pos, state.setValue(EscalatorBlocks.ORIENTATION, step.orientation(level, pos, state)),
                                Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_CLIENTS);
                    }
                }
                BlockPos middle = start.relative(facing, 2).above();
                var middleState = level.getBlockState(middle)
                        .setValue(EscalatorBlocks.STATUS, true).setValue(EscalatorBlocks.DIRECTION, false);
                var step = (EscalatorBlocks.Step) middleState.getBlock();
                player.setOnGround(true);
                player.setDeltaMovement(Vec3.ZERO);
                step.entityInside(middleState, level, middle, player);
                step.entityInside(middleState, level, middle, player);
                var velocity = player.getDeltaMovement();
                double downhill = -(velocity.x * facing.getStepX() + velocity.z * facing.getStepZ());
                helper.assertTrue(downhill >= 0.419 && downhill <= 0.420001 && velocity.y == 0,
                        "Overlapping downhill steps stacked impulses or forced vertical movement");
                player.setDeltaMovement(-facing.getStepX() * 0.5, 0.42, -facing.getStepZ() * 0.5);
                step.entityInside(middleState, level, middle, player);
                velocity = player.getDeltaMovement();
                downhill = -(velocity.x * facing.getStepX() + velocity.z * facing.getStepZ());
                helper.assertTrue(Math.abs(downhill - 0.5) < 1E-6 && velocity.y == 0.42,
                        "Downhill belt suppressed voluntary movement or jumping");
                player.setDeltaMovement(Vec3.ZERO);
                step.entityInside(middleState.setValue(EscalatorBlocks.STATUS, false), level, middle, player);
                helper.assertTrue(player.getDeltaMovement().equals(Vec3.ZERO), "Stopped escalator moved the rider");
                BlockPos obstacle = middle.relative(facing).above(2);
                var previousBlock = level.getBlockState(obstacle);
                level.setBlock(obstacle, Blocks.STONE.defaultBlockState(), Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_CLIENTS);
                player.setPos(middle.getX() + 0.5, middle.getY() + 1.25, middle.getZ() + 0.5);
                player.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(0, -0.8, 0));
                Vec3 beforeObstacle = player.position();
                player.move(net.minecraft.world.entity.MoverType.SELF,
                        new Vec3(facing.getStepX() * 1.5, -0.1, facing.getStepZ() * 1.5));
                double obstacleProgress = (player.getX() - beforeObstacle.x) * facing.getStepX()
                        + (player.getZ() - beforeObstacle.z) * facing.getStepZ();
                helper.assertTrue(obstacleProgress < 0.3, "Escalator movement passed through an obstacle: " + facing);
                level.setBlock(obstacle, previousBlock, Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_CLIENTS);
                for (int sample = 0; sample < 6; sample++) {
                    double lateralOffset = new double[] {0.15, 0.5, 0.85}[sample / 2];
                    int sign = sample % 2 == 0 ? 1 : -1;
                    for (BlockPos pos : plan.keySet()) {
                        var state = level.getBlockState(pos);
                        if (state.getBlock() instanceof EscalatorBlocks.Step) {
                            level.setBlock(pos, state.setValue(EscalatorBlocks.STATUS, sample != 0)
                                            .setValue(EscalatorBlocks.DIRECTION, sign != 1),
                                    Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_CLIENTS);
                        }
                    }
                    BlockPos landing = sign == 1 ? start : start.relative(facing, 4).above(2);
                    Direction lateral = facing.getClockWise();
                    player.setPos(landing.getX() + 0.5 + lateral.getStepX() * lateralOffset, landing.getY() + 1,
                            landing.getZ() + 0.5 + lateral.getStepZ() * lateralOffset);
                    player.setDeltaMovement(Vec3.ZERO);
                    player.setOnGround(true);
                    double firstY = player.getY();
                    double distance = 0;
                    int stalled = 0;
                    for (int tick = 0; tick < 70 && distance < 3.95; tick++) {
                        Vec3 before = player.position();
                        player.move(net.minecraft.world.entity.MoverType.SELF,
                                new Vec3(sign * facing.getStepX() * 0.1, -0.3, sign * facing.getStepZ() * 0.1));
                        Vec3 displacement = player.position().subtract(before);
                        double along = sign * (displacement.x * facing.getStepX() + displacement.z * facing.getStepZ());
                        distance += along;
                        stalled = along < 0.001 ? stalled + 1 : 0;
                        helper.assertTrue(stalled < 2 && along >= -1E-6 && Math.abs(displacement.y) <= 0.2,
                                "Bumpy or blocked escalator travel: " + facing + " direction " + sign
                                        + " lane " + lateralOffset + " tick " + tick + " position " + before
                                        + " displacement " + displacement + " grounded " + player.onGround());
                    }
                    helper.assertTrue(distance >= 3.95 && sign * (player.getY() - firstY) > 1.8
                                    && !player.isNoGravity() && !player.noPhysics,
                            "Escalator did not reach the other landing with normal physics: " + facing
                                    + " direction " + sign + " lane " + lateralOffset + " distance " + distance
                                    + " elevation " + (player.getY() - firstY));
                    for (BlockPos pos : plan.keySet()) {
                        var state = level.getBlockState(pos);
                        if (state.getBlock() instanceof EscalatorBlocks.Step) {
                            level.setBlock(pos, state.setValue(EscalatorBlocks.STATUS, true)
                                            .setValue(EscalatorBlocks.DIRECTION, sign == 1),
                                    Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_CLIENTS);
                        }
                    }
                    BlockPos section = start.relative(facing, sign == 1 ? 1 : 3).above(sign == 1 ? 0 : 2);
                    player.setPos(section.getX() + 0.5 + lateral.getStepX() * lateralOffset,
                            section.getY() + (sign == 1 ? 15 / 16.0 : 1),
                            section.getZ() + 0.5 + lateral.getStepZ() * lateralOffset);
                    if (sign == -1) player.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(0, -0.8, 0));
                    player.setDeltaMovement(0, -0.0784, 0);
                    player.setOnGround(true);
                    Vec3 initial = player.position();
                    double progress = 0;
                    int slopeTicks = 0;
                    for (int tick = 0; tick < 70 && progress < 2.4; tick++) {
                        Vec3 before = player.position();
                        player.travel(Vec3.ZERO);
                        Vec3 displacement = player.position().subtract(before);
                        progress = sign * ((player.getX() - initial.x) * facing.getStepX()
                                + (player.getZ() - initial.z) * facing.getStepZ());
                        double alongTick = Math.abs(displacement.x * facing.getStepX()
                                + displacement.z * facing.getStepZ());
                        if (tick >= 6 && sign == 1) {
                            helper.assertTrue(alongTick >= walkingSpeed,
                                    "Uphill belt slower than walking: " + alongTick + " vs " + walkingSpeed
                                            + " facing " + facing + " lane " + lateralOffset + " tick " + tick
                                            + " displacement " + displacement + " grounded " + player.onGround());
                        }
                        if (sign == -1 && tick >= 2) {
                            helper.assertTrue(player.onGround() && alongTick <= 0.3 && Math.abs(displacement.y) <= 0.3,
                                    "Downhill ride too fast or bouncy: " + facing + " lane " + lateralOffset
                                            + " tick " + tick + " displacement " + displacement);
                            if (before.y < start.getY() + 2.6 && player.getY() > start.getY() + 1.3) {
                                helper.assertTrue(Math.abs(-displacement.y - alongTick) < 0.04,
                                        "Downhill slope did not follow belt smoothly: " + displacement);
                                slopeTicks++;
                            }
                        }
                        helper.assertTrue(Math.abs(displacement.y) <= 0.4
                                        && Math.abs(displacement.y) <= alongTick + 0.125,
                                "Bumpy powered travel: " + facing + " direction " + sign
                                        + " tick " + tick + " displacement " + displacement);
                    }
                    helper.assertTrue(progress >= 2.4 && !player.isNoGravity() && !player.noPhysics,
                            "Escalator failed to carry rider: " + facing + " direction " + sign + " lane " + lateralOffset
                                    + " progress " + progress + " position " + player.position()
                                    + " velocity " + player.getDeltaMovement() + " grounded " + player.onGround());
                    helper.assertTrue(sign == 1 || slopeTicks >= 3, "Did not measure downhill slope travel");
                    BlockPos jumpSection = start.relative(facing);
                    player.setPos(jumpSection.getX() + 0.5 + lateral.getStepX() * lateralOffset,
                            jumpSection.getY() + 15 / 16.0,
                            jumpSection.getZ() + 0.5 + lateral.getStepZ() * lateralOffset);
                    player.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(0, -0.1, 0));
                    helper.assertTrue(player.onGround(), "Rider did not land on the moving escalator: "
                            + facing + " direction " + sign + " lane " + lateralOffset + " position " + player.position());
                    player.setDeltaMovement(Vec3.ZERO);
                    player.jumpFromGround();
                    double jumpStart = player.getY();
                    player.travel(Vec3.ZERO);
                    helper.assertTrue(player.getY() > jumpStart + 0.2 && !player.isNoGravity() && !player.noPhysics,
                            "Moving escalator prevented a normal jump");
                    BlockPos slope = start.relative(facing, 2).above();
                    player.setPos(slope.getX() + 0.5 + lateral.getStepX() * lateralOffset, slope.getY() + 1.25,
                            slope.getZ() + 0.5 + lateral.getStepZ() * lateralOffset);
                    player.setDeltaMovement(Vec3.ZERO);
                    player.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(0, -0.8, 0));
                    helper.assertTrue(player.onGround(), "Rider did not land on the slope");
                    player.setDeltaMovement(Vec3.ZERO);
                    player.jumpFromGround();
                    jumpStart = player.getY();
                    player.travel(Vec3.ZERO);
                    helper.assertTrue(player.getY() > jumpStart + 0.2 && !player.isNoGravity() && !player.noPhysics,
                            "Slope movement prevented a normal jump");
                    player.setPos(start.getX() + 0.5 + lateral.getStepX() * lateralOffset, start.getY() + 1,
                            start.getZ() + 0.5 + lateral.getStepZ() * lateralOffset);
                    player.setDeltaMovement(Vec3.ZERO);
                    player.setOnGround(true);
                    Vec3 exitStart = player.position();
                    player.move(net.minecraft.world.entity.MoverType.SELF,
                            new Vec3(-facing.getStepX(), -0.1, -facing.getStepZ()));
                    helper.assertTrue(player.position().distanceTo(exitStart) > 0.9 && player.onGround()
                                    && !player.isNoGravity() && !player.noPhysics,
                            "Rider could not leave the escalator with normal physics");
                    player.setDeltaMovement(Vec3.ZERO);
                    player.jumpFromGround();
                    jumpStart = player.getY();
                    player.travel(Vec3.ZERO);
                    helper.assertTrue(player.getY() > jumpStart + 0.2, "Rider could not jump after leaving the escalator");
                }
            } finally {
                for (BlockPos pos : plan.keySet()) level.setBlock(pos, Blocks.AIR.defaultBlockState(),
                        Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_CLIENTS);
            }
        }
    }

    private static void placeOddDoor(ServerLevel level, BlockPos origin) {
        for (int x = 0; x < 3; x++) {
            for (int y = 0; y < 2; y++) {
                var state = LiftRegistries.DOOR_ODD.get().defaultBlockState()
                        .setValue(LiftTrackBlock.FACING, Direction.NORTH)
                        .setValue(EscalatorBlocks.SIDE, x == 0 ? EscalatorBlocks.Side.LEFT : EscalatorBlocks.Side.RIGHT)
                        .setValue(LiftControlBlocks.ODD, x == 1)
                        .setValue(LiftControlBlocks.UNLOCKED, true)
                        .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF,
                                y == 0 ? net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER
                                        : net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER);
                level.setBlock(origin.east(x).above(y), state, Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_CLIENTS);
            }
        }
    }
}
