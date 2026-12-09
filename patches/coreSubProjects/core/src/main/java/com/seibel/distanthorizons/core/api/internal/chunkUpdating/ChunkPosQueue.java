package com.seibel.distanthorizons.core.api.internal.chunkUpdating;

import com.seibel.distanthorizons.core.pos.DhChunkPos;
import com.seibel.distanthorizons.core.pos.DhChunkPosMutable;
import com.seibel.distanthorizons.core.pos.blockPos.DhBlockPosMutable;
import org.jetbrains.annotations.Nullable;
import java.util.HashMap;
import java.util.NavigableSet;
import java.util.TreeSet;

/** One ordered index serves both ends; all compound changes share one monitor. */
public class ChunkPosQueue {
    private final HashMap<DhChunkPos, ChunkUpdateData> data = new HashMap<>();
    private final DhChunkPosMutable center = new DhChunkPosMutable(0, 0);
    private final DhChunkPosMutable nextCenter = new DhChunkPosMutable(0, 0);
    private final NavigableSet<DhChunkPos> order = new TreeSet<>((a, b) -> {
        int result = Double.compare(a.squaredDistance(center), b.squaredDistance(center));
        if (result == 0) result = Integer.compare(a.getX(), b.getX());
        if (result == 0) result = Integer.compare(a.getZ(), b.getZ());
        if (result == 0 && a.getClass() != b.getClass())
            result = a.getClass().getName().compareTo(b.getClass().getName());
        return result;
    });

    public synchronized boolean contains(DhChunkPos pos) { return data.containsKey(pos); }
    public synchronized void clear() { order.clear(); data.clear(); }
    public synchronized void addItem(DhChunkPos pos, ChunkUpdateData updateData) {
        if (!data.containsKey(pos)) {
            data.put(pos, updateData);
            order.add(pos);
        }
    }
    public synchronized int getQueuedCount() { return data.size(); }
    public synchronized boolean isEmpty() { return data.isEmpty(); }
    public synchronized void setCenterChunkPos(DhBlockPosMutable newCenterBlockPos) {
        nextCenter.set(newCenterBlockPos);
        if (nextCenter.equals(center)) return;
        // Clear before changing the comparator's center.
        order.clear();
        center.set(nextCenter);
        order.addAll(data.keySet());
    }
    @Nullable public synchronized ChunkUpdateData popClosest() {
        DhChunkPos pos = order.pollFirst();
        return pos == null ? null : data.remove(pos);
    }
    @Nullable public synchronized ChunkUpdateData popFurthest() {
        DhChunkPos pos = order.pollLast();
        return pos == null ? null : data.remove(pos);
    }
    @Nullable public synchronized ChunkUpdateData peekClosest() {
        return order.isEmpty() ? null : data.get(order.first());
    }
    /** Check debounce and remove the same entry atomically. */
    @Nullable synchronized ChunkUpdateData popClosestIfReady(long debounceNanos) {
        ChunkUpdateData next = peekClosest();
        if (next == null || System.nanoTime() - next.firstQueuedNanoTime < debounceNanos) return null;
        return popClosest();
    }
}
