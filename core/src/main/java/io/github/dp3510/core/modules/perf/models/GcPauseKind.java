package io.github.dp3510.core.modules.perf.models;
// java
// mvn
// own

// pause classification of one GC notification event (sections/08 §2.3) —
// derived from the GcInfo name; OTHER covers concurrent cycles and any
// collector whose name matches no known pause class
public enum GcPauseKind {
    YOUNG,
    OLD,
    FULL,
    OTHER
}
