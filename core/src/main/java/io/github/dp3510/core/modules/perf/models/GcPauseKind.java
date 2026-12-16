package io.github.dp3510.core.modules.perf.models;
// java
// mvn
// own

/**
 * Pause classification of one GC notification event (sections/08 §2.3) —
 * derived from the {@code GcInfo} name; {@link #OTHER} covers concurrent
 * cycles and any collector whose name matches no known pause class.
 *
 * @since 2.0.0-beta
 */
public enum GcPauseKind {
    /** Young-generation collection. */
    YOUNG,
    /** Old-generation collection. */
    OLD,
    /** Full-heap collection. */
    FULL,
    /** Concurrent cycle or unrecognized collector name. */
    OTHER
}
