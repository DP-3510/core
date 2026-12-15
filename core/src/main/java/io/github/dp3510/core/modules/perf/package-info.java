// live perf-module runtime modules — PerfCoordinatorModule umbrella
// (LxPerfModuleInt) owns engine lifecycle order; PerformanceConstraintsModule
// (LxPerformanceConstraintsInt) serves live ceilings to the execution
// resolver/worker pool; MemoryManagerModule, GcControllerModule,
// AdaptivePolicyEngineModule and PerfMetricsRegistryModule land here as
// PERF-04+ steps implement them
package io.github.dp3510.core.modules.perf;
