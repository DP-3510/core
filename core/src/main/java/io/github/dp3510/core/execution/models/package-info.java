// engine-internal execution models — plain data objects (POJOs/enums)
// shared by the execution engine modules; NOT consumer contracts. Consumer-
// facing boundary types keep the Lx...Int suffix and live in interfaces/;
// internal run descriptors (WorkloadRun, TaskRun, ExecutionTask) must never
// appear in interfaces/ signatures — they cross the boundary only inside the
// TaskRunResult/WorkloadRunResult snapshots
package io.github.dp3510.core.execution.models;
