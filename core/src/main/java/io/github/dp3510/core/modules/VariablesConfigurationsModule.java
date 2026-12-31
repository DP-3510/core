package io.github.dp3510.core.modules;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.configuration.LxConfigurableInt;

// variables/configuration module — the shared knob module for the
// variables and .conf configuration machinery itself (universal
// variables-config standardization): until now VariablesModule was
// bare infrastructure with no configurations module of its own. The
// knobs bound the residency limits of the config machinery's static
// registries and the overlay scanner; every consumer resolves the
// latched module lazily at use time with absent-module defaults, so
// a missing module reproduces the previously hardcoded bounds
// exactly (TerminalConfigurationsModule precedent).
//
//   VARIABLES_MAX_FILE_PARSERS   bound on registered
//                                LxVarFileParserInt formats
//                                (VarFileParserRegistry; was the
//                                MAX_VAR_FILE_PARSERS constant)
//   VARIABLES_MAX_DOTCONF_SPECS  bound on registered DotConfSpec
//                                app specs (DotConfSpecRegistry;
//                                was the MAX_DOTCONF_SPECS constant)
//   VARIABLES_MAX_SCAN_DEPTH     bound on the .conf layer
//                                subdirectory scan depth
//                                (DotConfOverlay; was the
//                                MAX_SCAN_DEPTH constant)
//   VARIABLES_PRECEDENCE_ORDER   the default var-source precedence
//                                chain, highest first, csv of
//                                {args,file,env} — consumed by
//                                CoreVarBootstrap when --config-order
//                                is absent; "" / unset yields the
//                                canonical args,file,env. The knob
//                                itself is resolved from the ACTIVE
//                                args/env layers only (a file-layer
//                                value cannot steer the merge that
//                                produces it — documented bootstrap
//                                scope)
//
// The bounds are process-lifetime residency caps resolved at USE
// time: registrations and scans that run before the module is built
// (bootstrap var resolution, static parser registration) observe the
// absent-module defaults; a "$ var-set" + "$ rb-modules" cycle picks
// up new values for every LATER registration/scan — the same
// boot-latched semantics every sibling configurations module has.
public class VariablesConfigurationsModule implements LxConfigurableInt {

    public final int VARIABLES_MAX_FILE_PARSERS;    // registered var-file parser formats, >= 1
    public final int VARIABLES_MAX_DOTCONF_SPECS;   // registered DotConfSpec app specs, >= 1
    public final int VARIABLES_MAX_SCAN_DEPTH;      // .conf layer scan depth bound, >= 1
    public final String VARIABLES_PRECEDENCE_ORDER; // default source precedence chain (highest first)

    public final boolean ARE_SET;

    // canonical default precedence, highest first — env is the
    // fallback layer (args > file > env)
    public static final String DEFAULT_PRECEDENCE_ORDER = "args,file,env";

    // absent-module defaults reproduce the previously hardcoded
    // constants exactly (VarFileParserRegistry.MAX_VAR_FILE_PARSERS,
    // DotConfSpecRegistry.MAX_DOTCONF_SPECS,
    // DotConfOverlay.MAX_SCAN_DEPTH, CoreVarBootstrap.DEFAULT_ORDER)
    // and report ARE_SET=false — the module was never var-built
    public VariablesConfigurationsModule() {
        this.VARIABLES_MAX_FILE_PARSERS = 32;
        this.VARIABLES_MAX_DOTCONF_SPECS = 8;
        this.VARIABLES_MAX_SCAN_DEPTH = 2;
        this.VARIABLES_PRECEDENCE_ORDER = DEFAULT_PRECEDENCE_ORDER;

        this.ARE_SET = false;
    }

    public VariablesConfigurationsModule(
        int VARIABLES_MAX_FILE_PARSERS,
        int VARIABLES_MAX_DOTCONF_SPECS,
        int VARIABLES_MAX_SCAN_DEPTH
    ) {
        this(VARIABLES_MAX_FILE_PARSERS, VARIABLES_MAX_DOTCONF_SPECS,
            VARIABLES_MAX_SCAN_DEPTH, DEFAULT_PRECEDENCE_ORDER);
    }

    public VariablesConfigurationsModule(
        int VARIABLES_MAX_FILE_PARSERS,
        int VARIABLES_MAX_DOTCONF_SPECS,
        int VARIABLES_MAX_SCAN_DEPTH,
        String VARIABLES_PRECEDENCE_ORDER
    ) {
        this.VARIABLES_MAX_FILE_PARSERS = VARIABLES_MAX_FILE_PARSERS;
        this.VARIABLES_MAX_DOTCONF_SPECS = VARIABLES_MAX_DOTCONF_SPECS;
        this.VARIABLES_MAX_SCAN_DEPTH = VARIABLES_MAX_SCAN_DEPTH;
        this.VARIABLES_PRECEDENCE_ORDER = VARIABLES_PRECEDENCE_ORDER == null
            ? DEFAULT_PRECEDENCE_ORDER : VARIABLES_PRECEDENCE_ORDER;

        this.ARE_SET = true;
    }
}
