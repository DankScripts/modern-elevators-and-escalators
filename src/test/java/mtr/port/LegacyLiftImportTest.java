package mtr.port;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.msgpack.core.MessagePack;
import org.msgpack.core.MessagePacker;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

public final class LegacyLiftImportTest {
    @TempDir Path world;

    @Test
    public void importsBothOriginalFormatsWithoutChangingThemAndPrefersTheNewerSplitRecord() throws IOException {
        LiftCab stale = cab(-43, LiftConfiguration.defaults(Direction.NORTH));
        LiftCab nbtOnly = cab(22, LiftConfiguration.defaults(Direction.EAST));
        LiftCab current = cab(-43, new LiftConfiguration(13, 8, 5, -2, 4, 7,
                true, LiftConfiguration.Style.OPAQUE, Direction.WEST));
        current.name = "Icarus|Hangar";
        current.color = 0x85A4B0;
        current.riders.put(UUID.randomUUID(), new LiftCab.Rider(0.5F, 0.5F));
        Path nbt = writeSavedData(1, stale, nbtOnly);
        Path split = splitDirectory();
        Path record = writeSplit(split, current);
        byte[] originalNbt = Files.readAllBytes(nbt);
        byte[] originalRecord = Files.readAllBytes(record);

        var imported = LegacyLiftImport.read(nbt, split);

        assertEquals(Set.of(-43L, 22L), imported.keySet());
        assertEquals(current.write(false), imported.get(-43L).write(false));
        assertEquals(nbtOnly.write(false), imported.get(22L).write(false));
        assertArrayEquals(originalNbt, Files.readAllBytes(nbt));
        assertArrayEquals(originalRecord, Files.readAllBytes(record));
    }

    @Test
    public void rejectsATruncatedSplitRecordInsteadOfReturningAPartialImport() throws IOException {
        Path split = splitDirectory();
        Path good = writeSplit(split, cab(-43, LiftConfiguration.defaults(Direction.NORTH)));
        byte[] goodBytes = Files.readAllBytes(good);
        Path corrupted = split.resolve("22").resolve("22");
        Files.createDirectories(corrupted.getParent());
        byte[] corruptedBytes = {(byte) 0xDE, 0, 18};
        Files.write(corrupted, corruptedBytes);

        IOException error = assertThrows(IOException.class,
                () -> LegacyLiftImport.read(world.resolve("absent.dat"), split));

        assertTrue(error.getMessage().contains(corrupted.toString()));
        assertArrayEquals(goodBytes, Files.readAllBytes(good));
        assertArrayEquals(corruptedBytes, Files.readAllBytes(corrupted));
    }

    @Test
    public void rejectsUnsupportedLegacyVersionsAndKeepsTheirOriginalData() throws IOException {
        Path nbt = writeSavedData(2, cab(22, LiftConfiguration.defaults(Direction.NORTH)));
        byte[] original = Files.readAllBytes(nbt);

        IOException error = assertThrows(IOException.class, () -> LegacyLiftImport.read(nbt, splitDirectory()));

        assertTrue(error.getMessage().contains(nbt.toString()));
        assertArrayEquals(original, Files.readAllBytes(nbt));
    }

    private static LiftCab cab(long id, LiftConfiguration configuration) {
        return new LiftCab(id, List.of(new BlockPos(-17, -16, 25), new BlockPos(-17, 50, 25)), configuration, 50);
    }

    private Path splitDirectory() {
        return world.resolve("mtr").resolve("minecraft").resolve("the_nether").resolve("lifts");
    }

    private Path writeSavedData(int version, LiftCab... lifts) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (MessagePacker packer = MessagePack.newDefaultPacker(bytes)) {
            packer.packMapHeader(3);
            packer.packString("mtr_data_version").packInt(version);
            packer.packString("stations").packArrayHeader(1);
            packer.packMapHeader(1).packString("name").packString("Unrelated railway data");
            packer.packString("lifts").packArrayHeader(lifts.length);
            for (LiftCab lift : lifts) writeRecord(packer, lift);
        }
        CompoundTag data = new CompoundTag();
        data.putByteArray("raw_message_pack", bytes.toByteArray());
        CompoundTag envelope = new CompoundTag();
        envelope.put("data", data);
        envelope.putInt("DataVersion", 3120);
        Path file = world.resolve("DIM-1").resolve("data").resolve("mtr_train_data.dat");
        Files.createDirectories(file.getParent());
        NbtIo.writeCompressed(envelope, file.toFile());
        return file;
    }

    private static Path writeSplit(Path directory, LiftCab cab) throws IOException {
        Path file = directory.resolve(Long.toString(cab.id % 100)).resolve(Long.toString(cab.id));
        Files.createDirectories(file.getParent());
        try (MessagePacker packer = MessagePack.newDefaultPacker(Files.newOutputStream(file))) {
            writeRecord(packer, cab);
        }
        return file;
    }

    private static void writeRecord(MessagePacker packer, LiftCab cab) throws IOException {
        CompoundTag fields = cab.write(false);
        packer.packMapHeader(fields.getAllKeys().size() + 1);
        packer.packString("transport_mode").packString("TRAIN");
        for (String key : fields.getAllKeys()) {
            packer.packString(key);
            Tag value = fields.get(key);
            if (value instanceof NumericTag number) {
                switch (value.getId()) {
                    case Tag.TAG_BYTE -> packer.packBoolean(number.getAsByte() != 0);
                    case Tag.TAG_INT -> packer.packInt(number.getAsInt());
                    case Tag.TAG_LONG -> packer.packLong(number.getAsLong());
                    case Tag.TAG_DOUBLE -> packer.packDouble(number.getAsDouble());
                    default -> throw new IllegalArgumentException("Unsupported fixture number: " + key);
                }
            } else if (value instanceof StringTag text) {
                packer.packString(text.getAsString());
            } else if (value instanceof LongArrayTag positions) {
                packer.packArrayHeader(positions.getAsLongArray().length);
                for (long position : positions.getAsLongArray()) packer.packLong(position);
            } else if (value instanceof ListTag riders) {
                packer.packArrayHeader(riders.size());
                for (Tag rider : riders) packer.packString(rider.getAsString());
            } else {
                throw new IllegalArgumentException("Unsupported fixture field: " + key);
            }
        }
    }
}
