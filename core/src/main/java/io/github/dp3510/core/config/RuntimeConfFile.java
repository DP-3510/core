package io.github.dp3510.core.config;
// java
import java.nio.file.Path;

// RuntimeConfFile — the latch for core's BUILT-IN dedicated variable
// file ("runtime.conf"). CoreVarBootstrap resolves the file's location
// once at boot — the root of the configured files folder:
//
//   --config-dir=<dir>            -> <dir>/runtime.conf
//   --config-file=<spec> only     -> <parent-of-first-file>/runtime.conf
//   --config-manifest=<path> only -> <parent-of-first-manifest-entry>/
//                                    runtime.conf (best-effort probe)
//   DotConfSpec layer             -> <shipped configs dir>/runtime.conf
//   none of the above (env-only)  -> NO file; $ var-sync reports
//                                    honestly that there is nothing
//                                    to sync into
//
// The file is APPENDED to the bootstrap's explicit file list (last =
// highest file precedence, docker-style latest-wins) so variables
// persisted by "$ var-sync" round-trip through the normal parser path
// at the next boot. The filename is RESERVED: DotConfOverlay exempts
// the root-level "runtime.conf" from the manifest warn+skip scan —
// it is loaded through the explicit-file path, never through a spec
// manifest.
//
//   THREADING  volatile immutable Path; register() runs on the
//              bootstrap lane before the terminal exists, resolve()
//              reads come from the terminal lane.
//   TESTS      reset() clears the latch — hermetic tests must not
//              inherit a path from an earlier bootstrap.
public final class RuntimeConfFile {

    // CONSTANTS
    // the reserved built-in file name — also the DotConfOverlay
    // manifest-scan exemption key
    public static final String FILE_NAME = "runtime.conf";

    // VARIABLES
    private static volatile Path path;

    private RuntimeConfFile() { }

    // REGISTER — called by CoreVarBootstrap.resolve on every
    // process() invocation; a null path CLEARS the latch so a later
    // env-only bootstrap never inherits a stale file location
    public static void register(
        Path resolvedPath
    ) {
        path = resolvedPath;
    }

    // RESOLVE — the latched runtime.conf path, or null when no file
    // source root was configured (env-only mode)
    public static Path resolve() {
        return path;
    }

    // RESET — test seam: drops the latch entirely
    public static void reset() {
        path = null;
    }
}
