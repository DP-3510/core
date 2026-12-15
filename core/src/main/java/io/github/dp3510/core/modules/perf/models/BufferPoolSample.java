package io.github.dp3510.core.modules.perf.models;
// java
// mvn
// own

// immutable direct/mapped buffer pool reading (sections/08 §1.1) — one
// BufferPoolMXBean snapshot; the name distinguishes "direct" from "mapped"
// pools and capacity/used counters are bytes
public final class BufferPoolSample {

    // VARIABLES
    private final String name;
    private final long count;
    private final long totalCapacityBytes;
    private final long memoryUsedBytes;

    // CONSTRUCTORS
    public BufferPoolSample(
        String name,
        long count,
        long totalCapacityBytes,
        long memoryUsedBytes
    ) {
        this.name = name;
        this.count = count;
        this.totalCapacityBytes = totalCapacityBytes;
        this.memoryUsedBytes = memoryUsedBytes;
    }

    // GETTERS
    public String getName() { return this.name; }
    public long getCount() { return this.count; }
    public long getTotalCapacityBytes() { return this.totalCapacityBytes; }
    public long getMemoryUsedBytes() { return this.memoryUsedBytes; }
}
