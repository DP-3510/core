package io.github.dp3510.core.modules.perf.models;
// java
// mvn
// own

/**
 * Immutable per-pool memory breakdown entry (sections/08 §1.1) — one
 * {@code MemoryPoolMXBean} usage reading (eden/old-gen/survivor/
 * metaspace/code-cache); pools without a current usage reading are
 * skipped by the capture layer and never appear here.
 *
 * @since 2.0.0-beta
 */
public final class MemoryPoolSample {

    // VARIABLES
    private final String name;
    private final String type;
    private final long usedBytes;
    private final long committedBytes;
    private final long maxBytes;

    // CONSTRUCTORS
    public MemoryPoolSample(
        String name,
        String type,
        long usedBytes,
        long committedBytes,
        long maxBytes
    ) {
        this.name = name;
        this.type = type;
        this.usedBytes = usedBytes;
        this.committedBytes = committedBytes;
        this.maxBytes = maxBytes;
    }

    // GETTERS
    public String getName() { return this.name; }
    public String getType() { return this.type; }
    public long getUsedBytes() { return this.usedBytes; }
    public long getCommittedBytes() { return this.committedBytes; }
    public long getMaxBytes() { return this.maxBytes; }
}
