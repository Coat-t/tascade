package com.coatt.tascade.replay.play;

import com.coatt.tascade.replay.ReplayFormat;
import com.coatt.tascade.replay.io.Records;
import io.netty.buffer.Unpooled;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.s2c.play.ChunkDataS2CPacket;
import net.minecraft.network.packet.s2c.play.LightUpdateS2CPacket;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

// the game sends a chunk again whenever the player comes back to it. one that hasn't changed is written as a REPEAT of the first
public final class RepeatedChunks implements Function<List<byte[]>, List<byte[]>> {
    private final Map<ByteBuffer, Integer> written = new HashMap<>();
    private final MessageDigest digest;

    public RepeatedChunks() {
        try {
            digest = MessageDigest.getInstance("MD5");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // what REPEAT counts, the same for writing and reading
    static boolean counts(Class<?> type) {
        return type == ChunkDataS2CPacket.class || type == LightUpdateS2CPacket.class;
    }

    @Override
    public List<byte[]> apply(List<byte[]> records) {
        List<byte[]> out = new ArrayList<>(records.size());
        for (byte[] record : records) out.add(shorten(record));
        return out;
    }

    private byte[] shorten(byte[] record) {
        Records.Cursor cursor = new Records.Cursor(record, record.length);
        if (!cursor.next() || cursor.kind != ReplayFormat.PACKET) return record;
        if (!counts(PacketTypes.classOf(new ByteReader(record, cursor.payloadOffset).readVarInt()))) return record;
        digest.update(record, cursor.payloadOffset, cursor.payloadLength);
        Integer first = written.putIfAbsent(ByteBuffer.wrap(digest.digest()), written.size());
        if (first == null) return record;
        PacketByteBuf payload = new PacketByteBuf(Unpooled.buffer(5));
        payload.writeVarInt(first);
        return Records.frame(cursor.time, ReplayFormat.REPEAT, payload);
    }
}
