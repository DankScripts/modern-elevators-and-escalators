package mtr.port;

import com.mojang.logging.LogUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.msgpack.core.MessagePack;
import org.msgpack.core.MessagePackException;
import org.msgpack.core.MessageUnpacker;
import org.msgpack.value.Value;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;

public final class LegacyLiftImport {
    private static final Logger LOGGER = LogUtils.getLogger();

    private LegacyLiftImport() {}

    public static Map<Long, LiftCab> read(Path legacySavedData, Path splitDirectory) throws IOException {
        Map<Long, LiftCab> lifts = new LinkedHashMap<>();
        readSavedData(legacySavedData, lifts);
        BasicFileAttributes directory = attributes(splitDirectory);
        if (directory == null) return Collections.unmodifiableMap(lifts);
        if (!directory.isDirectory()) throw new IOException("Original lift directory is inaccessible or not a directory: " + splitDirectory);
        try (var folders = Files.list(splitDirectory)) {
            for (Path folder : folders.sorted().toList()) {
                if (!folder.getFileName().toString().matches("-?\\d+")) continue;
                if (!Files.readAttributes(folder, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isDirectory()) {
                    throw new IOException("Original lift shard is not a directory: " + folder);
                }
                try (var files = Files.list(folder)) {
                    for (Path file : files.sorted().toList()) {
                        if (!file.getFileName().toString().matches("-?\\d+")) continue;
                        LiftCab cab = readFile(file);
                        if (lifts.put(cab.id, cab) != null) {
                            LOGGER.info("Using split-file data for lift {} instead of its older NBT snapshot", cab.id);
                        }
                    }
                }
            }
        }
        return Collections.unmodifiableMap(lifts);
    }

    private static void readSavedData(Path file, Map<Long, LiftCab> lifts) throws IOException {
        BasicFileAttributes attributes = attributes(file);
        if (attributes == null) return;
        if (!attributes.isRegularFile()) throw new IOException("Original lift SavedData is not a regular file: " + file);
        try {
            CompoundTag envelope = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
            if (!envelope.contains("data", Tag.TAG_COMPOUND)) {
                throw new IOException("Missing SavedData compound");
            }
            CompoundTag data = envelope.getCompound("data");
            if (!data.contains("raw_message_pack")) return;
            if (!data.contains("raw_message_pack", Tag.TAG_BYTE_ARRAY)) {
                throw new IOException("Invalid raw_message_pack type");
            }
            try (MessageUnpacker unpacker = MessagePack.newDefaultUnpacker(data.getByteArray("raw_message_pack"))) {
                int fields = unpacker.unpackMapHeader();
                var keys = new HashSet<String>();
                for (int index = 0; index < fields; index++) {
                    String key = unpacker.unpackString();
                    if (!keys.add(key)) throw new IOException("Duplicate legacy data key: " + key);
                    switch (key) {
                        case "mtr_data_version" -> {
                            int version = unpacker.unpackInt();
                            if (version < 0 || version > 1) throw new IOException("Unsupported original MTR data version: " + version);
                        }
                        case "lifts" -> {
                            int count = unpacker.unpackArrayHeader();
                            for (int lift = 0; lift < count; lift++) {
                                LiftCab cab = readRecord(unpacker);
                                if (lifts.putIfAbsent(cab.id, cab) != null) {
                                    throw new IOException("Duplicate legacy lift ID: " + cab.id);
                                }
                            }
                        }
                        default -> unpacker.skipValue();
                    }
                }
                if (unpacker.hasNext()) throw new IOException("Trailing data after legacy MTR map");
            }
        } catch (IOException | MessagePackException | IllegalArgumentException | ArithmeticException exception) {
            throw new IOException("Cannot import original lift SavedData " + file + "; original file left unchanged", exception);
        }
    }

    private static LiftCab readFile(Path file) throws IOException {
        if (!Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isRegularFile()) {
            throw new IOException("Original lift record is not a regular file: " + file);
        }
        try (var input = Files.newInputStream(file); MessageUnpacker unpacker = MessagePack.newDefaultUnpacker(input)) {
            LiftCab cab = readRecord(unpacker);
            if (unpacker.hasNext()) throw new IOException("Trailing data after original lift record");
            if (!file.getFileName().toString().equals(Long.toString(cab.id))
                    || !file.getParent().getFileName().toString().equals(Long.toString(cab.id % 100))) {
                throw new IOException("Original lift ID does not match its save path: " + cab.id);
            }
            return cab;
        } catch (IOException | MessagePackException | IllegalArgumentException | ArithmeticException exception) {
            throw new IOException("Cannot import original lift file " + file + "; original file left unchanged", exception);
        }
    }

    private static LiftCab readRecord(MessageUnpacker unpacker) throws IOException {
        Map<String, Value> values = new LinkedHashMap<>();
        int fields = unpacker.unpackMapHeader();
        for (int index = 0; index < fields; index++) {
            String key = unpacker.unpackString();
            if (values.putIfAbsent(key, unpacker.unpackValue()) != null) {
                throw new IOException("Duplicate original lift field: " + key);
            }
        }
        CompoundTag tag = new CompoundTag();
        tag.putLong("id", required(values, "id").asIntegerValue().toLong());
        for (String key : new String[] {"color", "lift_height", "lift_width", "lift_depth",
                "lift_offset_x", "lift_offset_y", "lift_offset_z", "facing"}) {
            tag.putInt(key, required(values, key).asIntegerValue().toInt());
        }
        for (String key : new String[] {"name", "lift_style"}) {
            tag.putString(key, required(values, key).asStringValue().asString());
        }
        for (String key : new String[] {"current_position_x", "current_position_y", "current_position_z"}) {
            double position = required(values, key).asNumberValue().toDouble();
            if (!Double.isFinite(position)) throw new IOException("Non-finite original lift position: " + key);
            tag.putDouble(key, position);
        }
        tag.putBoolean("is_double_sided", required(values, "is_double_sided").asBooleanValue().getBoolean());
        tag.putLongArray("floors", required(values, "floors").asArrayValue().list().stream()
                .mapToLong(value -> value.asIntegerValue().toLong()).toArray());
        ListTag riders = new ListTag();
        for (Value rider : required(values, "riding_entities").asArrayValue()) {
            riders.add(StringTag.valueOf(rider.asStringValue().asString()));
        }
        tag.put("riding_entities", riders);
        return LiftCab.read(tag, false);
    }

    private static Value required(Map<String, Value> values, String key) throws IOException {
        Value value = values.get(key);
        if (value == null) throw new IOException("Missing original lift field: " + key);
        return value;
    }

    private static BasicFileAttributes attributes(Path path) throws IOException {
        try {
            return Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (NoSuchFileException absent) {
            return null;
        }
    }
}
