package io.github.dp3510.core.registry;
// java
// mvn
// own

// ur-04 root-protection capability token (D-UR-2): an opaque handle bound
// to exactly one registry id; possessing it is the UNLOCK privilege. The
// constructor is package-private so only code inside io.github.dp3510.core
// .registry can mint tokens — in practice RegistryManagerModule
// .issueUnlockToken, which the composition root reaches through
// RegistryBootstrapModule.issueRootUnlockToken. Consumers holding the
// LxRegistryInt/LxRegistryManagerInt interfaces cannot mint or even name
// the privileged paths without an explicit cast to the implementation,
// the same trust model as ModuleManagerModule.storeFixedRootModule
//
// a token is reusable (it grants the right to UNLOCK its bound registry,
// not a single window) and is never single-use consumed; revocation is
// out of scope — the holder is responsible for not leaking it
public final class RegistryUnlockToken {

    // VARIABLES
    private final String REGISTRY_ID;

    // CONSTRUCTORS
    // package-private on purpose: minting is restricted to this package
    RegistryUnlockToken(
        String registryId
    ) {
        this.REGISTRY_ID = registryId;
    }

    // GETTERS & SETTERS
    public String getRegistryId() { return this.REGISTRY_ID; }

}
