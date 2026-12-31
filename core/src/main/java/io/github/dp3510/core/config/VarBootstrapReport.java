package io.github.dp3510.core.config;
// java
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

// VarBootstrapReport — the immutable latch of ONE successful
// CoreVarBootstrap.process()/resolve() run: WHICH var sources were
// active, the EFFECTIVE precedence chain that was applied, and the
// config FILE LOCATIONS that were consulted (explicit --config-file
// entries with their resolved absolute paths, the --config-dir root
// and the built-in runtime.conf path). "$ var-stats" reads it through
// CoreVarBootstrap.resolveReport() to answer "which env mode is in
// use and where are the files" without re-running resolution.
//
//   sources        the active var sources {env, file, args} as
//                  resolved from --config-source (default {env})
//   order          the EFFECTIVE precedence chain, HIGHEST first —
//                  the explicit --config-order, else the
//                  VARIABLES_PRECEDENCE_ORDER var, else the canonical
//                  args,file,env filtered to the active sources
//   configDir      the raw --config-dir= value (null when unset —
//                  relative file specs then resolve against the
//                  process working directory)
//   fileSpecs      the raw --config-file= entries in argument order
//                  (empty when none were given)
//   resolvedFiles  the absolute Path each fileSpec resolved to,
//                  PARALLEL to fileSpecs (null entries = a spec that
//                  failed path resolution; the file list is only
//                  populated when the file source was active — an
//                  inactive file source consulted nothing)
//   runtimeConf    the built-in runtime.conf path registered with
//                  RuntimeConfFile for this resolution (null when no
//                  file source root existed — env-only mode)
//
// PATHS AND SOURCE NAMES ONLY — this record never carries variable
// VALUES, so it is safe to render in command output. Immutable and
// safe to share; null when CoreVarBootstrap never ran (the latch is
// cleared at the start of every resolve and set only on success, so
// a failed bootstrap never leaves a stale report behind).
public record VarBootstrapReport(
    Set<String> sources,
    List<String> order,
    String configDir,
    List<String> fileSpecs,
    List<Path> resolvedFiles,
    Path runtimeConf
) {

    public VarBootstrapReport {
        // LinkedHashSet — the directive-declared source order is
        // deterministic display order for "$ var-stats" (Set.copyOf
        // would scramble it)
        sources = sources == null ? Set.of()
            : Collections.unmodifiableSet(new LinkedHashSet<>(sources));
        order = order == null ? List.of() : List.copyOf(order);
        fileSpecs = fileSpecs == null ? List.of() : List.copyOf(fileSpecs);

        // resolvedFiles stays PARALLEL to fileSpecs — null entries
        // mark specs that failed path resolution, so a plain
        // List.copyOf (null-hostile) is not usable here
        if (resolvedFiles == null) {
            resolvedFiles = List.of();
        }
        else {
            resolvedFiles = Collections.unmodifiableList(
                new ArrayList<>(resolvedFiles));
        }
    }
}
