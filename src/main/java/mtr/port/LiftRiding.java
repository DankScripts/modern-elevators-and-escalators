package mtr.port;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import mtr.port.mixin.ServerPlayerAccess;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class LiftRiding {
    private static final Map<UUID, PlayerState> PLAYERS = new HashMap<>();

    private static final class PlayerState {
        ServerPlayer player;
        LiftCab cab;
        int shift = -1000;
        int cooldown = 2;
        boolean vr;
        boolean transporting;
        LiftRiderState movement;
        boolean mayfly;
        boolean flying;
        GameType gameType;
        LiftSeatEntity seat;
    }

    private LiftRiding() {}

    public static void setVr(ServerPlayer player, boolean enabled) {
        state(player).vr = enabled;
    }

    public static LiftRiderState clientState(ServerPlayer player) {
        PlayerState state = PLAYERS.get(player.getUUID());
        if (state == null || state.cab == null || state.player != player) return null;
        return state.transporting ? state.movement : LiftRiderState.capture(state.cab.id, player, false);
    }

    private static PlayerState state(ServerPlayer player) {
        PlayerState state = PLAYERS.computeIfAbsent(player.getUUID(), uuid -> new PlayerState());
        state.player = player;
        return state;
    }

    public static void tick(ServerLevel level, LiftWorldData data) {
        for (ServerPlayer player : level.players()) {
            PlayerState state = state(player);
            if (state.cooldown > 0) state.cooldown--;
            int oldShift = state.shift;
            state.shift = player.isShiftKeyDown() ? oldShift < 0 ? 0 : Math.min(1000, oldShift + 1)
                    : oldShift > 30 ? 0 : oldShift > 0 ? -1000 : Math.max(-1000, oldShift - 1);
            boolean dismount = state.shift > 30 || state.shift < 0 && state.shift > -60;
            if (state.cab != null && (!data.lifts().contains(state.cab) || player.isSpectator() || !player.isAlive())) {
                releaseState(state, true);
            }
            if (state.cab == null && !player.isSpectator() && player.isAlive() && !dismount && state.cooldown == 0) {
                for (LiftCab cab : data.lifts()) {
                    if (cab.riders.containsKey(player.getUUID())) {
                        mount(state, cab, cab.riders.get(player.getUUID()));
                        break;
                    }
                    Vec3 local = player.position().subtract(cab.center()).yRot(-cab.yaw());
                    double width = cab.configuration.depth() - 1;
                    double length = cab.configuration.width() - 1;
                    if (Math.abs(local.x) < width / 2 + 0.5 && Math.abs(local.y) < 2.5 && Math.abs(local.z) <= length / 2) {
                        mount(state, cab, new LiftCab.Rider((float) (local.x / width + 0.5),
                                (float) (local.z / length + 0.5)));
                        data.setDirty();
                        break;
                    }
                }
            }
            if (state.cab != null) {
                LiftCab cab = state.cab;
                LiftCab.Rider rider = cab.riders.get(player.getUUID());
                if (rider == null) { releaseState(state, true); continue; }
                if (state.transporting && !cab.motion.isMoving()) {
                    player.setPos(cab.riderPosition(rider));
                    endTransport(state);
                }
                Vec3 local = player.position().subtract(cab.center()).yRot(-cab.yaw());
                double width = cab.configuration.depth() - 1;
                double length = cab.configuration.width() - 1;
                if (dismount || cab.motion.doorValue() > 0 && Math.abs(local.z) <= length / 2
                        && (Math.abs(local.x) > width / 2 + 0.5 || Math.abs(local.y) > 2)) {
                    releaseState(state, true);
                    data.setDirty();
                    continue;
                }
                if (!cab.motion.isMoving()) {
                    cab.riders.put(player.getUUID(), new LiftCab.Rider(
                            (float) net.minecraft.util.Mth.clamp(local.x / width + 0.5, -3, 4),
                            (float) net.minecraft.util.Mth.clamp(local.z / length + 0.5, 0, 1)));
                    continue;
                }
                if (!state.transporting) beginTransport(state);
                Vec3 target = cab.riderPosition(rider);
                player.fallDistance = 0;
                player.setDeltaMovement(Vec3.ZERO);
                player.setPos(target);
                player.setNoGravity(true);
                player.noPhysics = true;
                player.getAbilities().mayfly = true;
                ((ServerPlayerAccess) player).mtr$changingDimension(true);
                if (state.vr) {
                    if (state.seat == null || state.seat.isRemoved()) {
                        state.seat = LiftRegistries.SEAT.get().create(level);
                        if (state.seat == null) throw new IllegalStateException("Could not create a VR lift seat");
                        state.seat.setPos(target);
                        if (!level.addFreshEntity(state.seat)) throw new IllegalStateException("Could not spawn a VR lift seat");
                    }
                    state.seat.refresh(player);
                    state.seat.setPos(target);
                    if (!state.seat.hasPassenger(player)) player.startRiding(state.seat, true);
                } else if (state.seat != null) {
                    player.stopRiding();
                    state.seat.discard();
                    state.seat = null;
                }
            }
        }
    }

    private static void mount(PlayerState state, LiftCab cab, LiftCab.Rider rider) {
        state.cab = cab;
        cab.riders.put(state.player.getUUID(), rider);
    }

    private static void beginTransport(PlayerState state) {
        ServerPlayer player = state.player;
        state.movement = LiftRiderState.capture(state.cab.id, player, true);
        state.mayfly = player.getAbilities().mayfly;
        state.flying = player.getAbilities().flying;
        state.gameType = player.gameMode.getGameModeForPlayer();
        state.transporting = true;
        player.setNoGravity(true);
        player.noPhysics = true;
        player.getAbilities().mayfly = true;
        player.onUpdateAbilities();
    }

    public static void release(ServerPlayer player, boolean remove) {
        PlayerState state = PLAYERS.remove(player.getUUID());
        if (state != null && state.cab != null) {
            boolean transporting = state.transporting;
            releaseState(state, remove);
            if (transporting && state.player != player) restorePlayer(state, player);
        }
    }

    private static void restorePlayer(PlayerState state, ServerPlayer player) {
        state.movement.restore(player);
        if (state.gameType == player.gameMode.getGameModeForPlayer()) {
            player.getAbilities().mayfly = state.mayfly;
            player.getAbilities().flying = state.flying;
        } else {
            player.gameMode.getGameModeForPlayer().updatePlayerAbilities(player.getAbilities());
        }
        ((ServerPlayerAccess) player).mtr$changingDimension(false);
        player.onUpdateAbilities();
    }

    private static void releaseState(PlayerState state, boolean remove) {
        if (state.cab == null) return;
        if (remove) state.cab.riders.remove(state.player.getUUID());
        endTransport(state);
        state.cab = null;
        state.cooldown = 3;
    }

    private static void endTransport(PlayerState state) {
        if (!state.transporting) return;
        ServerPlayer player = state.player;
        if (state.seat != null) {
            player.stopRiding();
            state.seat.discard();
            state.seat = null;
        }
        restorePlayer(state, player);
        state.transporting = false;
    }

    public static void resetMovement(ServerPlayer player) {
        release(player, true);
        LiftRiderState.reset(player);
        player.gameMode.getGameModeForPlayer().updatePlayerAbilities(player.getAbilities());
        if (!player.isSpectator()) player.getAbilities().flying = false;
        ((ServerPlayerAccess) player).mtr$changingDimension(false);
        player.onUpdateAbilities();
    }

    public static void clear() {
        PLAYERS.values().forEach(state -> releaseState(state, false));
        PLAYERS.clear();
    }
}
