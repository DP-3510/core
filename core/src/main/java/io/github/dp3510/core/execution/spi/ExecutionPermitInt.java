package io.github.dp3510.core.execution.spi;
// java
// mvn
// own

// engine SPI — opaque concurrency permit handle granted by WorkerPoolInt;
// carries the permit identity and the owner/concurrency scope it was
// acquired for. NOT a consumer contract — implementers are built-in engine
// modules only
public interface ExecutionPermitInt {

    public String getPermitId();

    public String getOwnerId();

    // the concurrency demand the permit was acquired for (post-clamp grant)
    public int getMaxConcurrency();
}
