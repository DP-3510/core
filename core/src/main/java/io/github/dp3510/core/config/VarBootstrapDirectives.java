package io.github.dp3510.core.config;
// java
import java.util.List;
import java.util.Set;

// VarBootstrapDirectives — the parsed, validated LEVEL-0 meta-config
// of CoreVarBootstrap: the --config-* bootstrap arguments that
// configure HOW var resolution works. Directives are consumed by the
// resolver and NEVER enter the var store — they are not variables.
//
//   sources        the active var sources, drawn from {env, file,
//                  args}; default {env} — no directives at all means
//                  today's behavior: OS process variables only
//   files          the --config-file= entries (raw, in argument
//                  order); resolved against configDir/pathMode at
//                  load time
//   manifests      the --config-manifest= entries (raw manifest
//                  paths, in argument order; each occurrence names
//                  ONE line-based manifest file — never csv). Each
//                  manifest expands to file specs that load BEFORE
//                  the spec overlay and the --config-file entries
//   formats        the --config-format= ids (validated against
//                  VarFileParserRegistry at parse time); empty means
//                  "infer per file by extension"
//   configDir      the raw --config-dir= value (null = unset —
//                  relative file specs then resolve against the
//                  process working directory)
//   absolutePaths  --config-path=absolute (false = relative, the
//                  default)
//   fallback       --config-fallback=on (false = off, the default —
//                  honest failure)
//   order          the precedence chain, HIGHEST precedence FIRST,
//                  always a permutation of `sources`; derived from
//                  --config-order= or the canonical default
//                  args,file,env filtered to the active sources
//
// Immutable and safe to share; exposed for diagnostics and tests.
public record VarBootstrapDirectives(
    Set<String> sources,
    List<String> files,
    List<String> manifests,
    Set<String> formats,
    String configDir,
    boolean absolutePaths,
    boolean fallback,
    List<String> order
) {
}
