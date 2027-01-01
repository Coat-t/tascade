package com.coatt.tascade.replay.play;

import com.coatt.tascade.replay.ReplayFormat;
import com.coatt.tascade.replay.io.Records;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.network.Packet;
import net.minecraft.network.packet.s2c.play.ChunkRenderDistanceCenterS2CPacket;
import net.minecraft.network.packet.s2c.play.GameJoinS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerRespawnS2CPacket;
import net.minecraft.network.packet.s2c.play.UnloadChunkS2CPacket;
import net.minecraft.util.registry.RegistryKey;
import net.minecraft.world.World;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.function.Function;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

// leaves chunks the player never gets near out of a recording. the server sends each only once, so they're held back until the player is close enough or they're unloaded
public final class FarChunks implements Function<byte[], List<byte[]>> {
    public static final int MAX_RENDER_DISTANCE = 20;
    // the game loads one more than it shows
    private static final int RANGE = MAX_RENDER_DISTANCE + 1;

    private final Long2ObjectOpenHashMap<List<Held>> held = new Long2ObjectOpenHashMap<>();
    private final LongOpenHashSet recorded = new LongOpenHashSet();
    private final Deflater deflater = new Deflater(Deflater.BEST_SPEED);
    private final Inflater inflater = new Inflater();
    private final byte[] buffer = new byte[8192];
    private RegistryKey<World> dimension;
    private boolean centered = false;
    private int centerX;
    private int centerZ;

    // compressed, at 32 chunks there are over 2000 of them
    private static final class Held {
        final byte[] compressed;
        final int length;

        Held(byte[] compressed, int length) {
            this.compressed = compressed;
            this.length = length;
        }
    }

    @Override
    public List<byte[]> apply(byte[] record) {
        Records.Cursor cursor = new Records.Cursor(record, record.length);
        if (!cursor.next() || cursor.kind != ReplayFormat.PACKET) return Collections.singletonList(record);
        ByteReader reader = new ByteReader(record, cursor.payloadOffset);
        int id = reader.readVarInt();
        Class<?> type = PacketTypes.classOf(id);
        if (type == GameJoinS2CPacket.class || type == PlayerRespawnS2CPacket.class) {
            int offset = cursor.payloadOffset + Records.varIntSize(id);
            enter(ReplayIndex.decode(id, record, offset, cursor.payloadLength - Records.varIntSize(id)));
            return Collections.singletonList(record);
        }
        if (type == ChunkRenderDistanceCenterS2CPacket.class) {
            centered = true;
            centerX = reader.readVarInt();
            centerZ = reader.readVarInt();
            return withNear(record, cursor.time);
        }
        if (PacketTypes.category(id) != PacketTypes.CHUNK) return Collections.singletonList(record);

        long key = PacketTypes.chunkKey(type, reader);
        List<Held> waiting = held.get(key);
        if (type == UnloadChunkS2CPacket.class) {
            recorded.remove(key);
            return held.remove(key) != null ? Collections.emptyList() : Collections.singletonList(record);
        }
        if (waiting == null) {
            if (!centered || recorded.contains(key) || distance(key) <= RANGE) {
                recorded.add(key);
                return Collections.singletonList(record);
            }
            held.put(key, waiting = new ArrayList<>(2));
        }
        waiting.add(compress(record));
        return Collections.emptyList();
    }

    // the last dimension's chunks aren't unloaded one by one
    private void enter(Packet<?> packet) {
        RegistryKey<World> entered = packet instanceof GameJoinS2CPacket ? ((GameJoinS2CPacket) packet).getDimensionId()
                : ((PlayerRespawnS2CPacket) packet).getDimension();
        if (entered.equals(dimension)) return;
        dimension = entered;
        held.clear();
        recorded.clear();
    }

    private List<byte[]> withNear(byte[] center, int time) {
        List<byte[]> out = new ArrayList<>();
        out.add(center);
        for (Iterator<Long2ObjectMap.Entry<List<Held>>> entries = held.long2ObjectEntrySet().iterator(); entries.hasNext(); ) {
            Long2ObjectMap.Entry<List<Held>> entry = entries.next();
            if (distance(entry.getLongKey()) > RANGE) continue;
            for (Held packet : entry.getValue()) out.add(decompress(packet, time));
            recorded.add(entry.getLongKey());
            entries.remove();
        }
        return out;
    }

    private int distance(long key) {
        return Math.max(Math.abs(PacketTypes.chunkX(key) - centerX), Math.abs(PacketTypes.chunkZ(key) - centerZ));
    }

    private Held compress(byte[] record) {
        deflater.reset();
        deflater.setInput(record);
        deflater.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream(record.length / 4);
        while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer));
        return new Held(out.toByteArray(), record.length);
    }

    // stamped as arriving now, records are in order of time
    private byte[] decompress(Held packet, int time) {
        byte[] record = new byte[packet.length];
        inflater.reset();
        inflater.setInput(packet.compressed);
        try {
            int done = 0;
            while (done < record.length && !inflater.finished()) done += inflater.inflate(record, done, record.length - done);
        } catch (DataFormatException e) {
            throw new IllegalStateException(e);
        }
        record[0] = (byte) (time >>> 24);
        record[1] = (byte) (time >>> 16);
        record[2] = (byte) (time >>> 8);
        record[3] = (byte) time;
        return record;
    }
}
