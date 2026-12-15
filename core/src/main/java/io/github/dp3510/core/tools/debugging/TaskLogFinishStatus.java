package io.github.dp3510.core.tools.debugging;
// java
// mvn
// own

// terminal status of one task execution as reported by the execution engine
// through TaskLogSessionControllerModule.taskFinished; UNFINISHED is reserved
// for the controller's own abandoned-run marker and is never caller-supplied
public enum TaskLogFinishStatus {
    COMPLETED,
    FAILED,
    CANCELLED,
    INTERRUPTED
}
