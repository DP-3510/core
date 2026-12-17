package io.github.dp3510.core.interfaces.security;
// java
// mvn
// core
// sdk
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Universal security contract implemented BY the protected object —
 * registry, module registry, ModuleManager, managed component, or user
 * module. Never tied to any specific registry or storage contract.
 *
 * <p>Three orthogonal concepts are kept separate:
 *
 * <ul>
 * <li><b>Protection state</b> ({@link ModuleProtectionState}):
 * {@code UNPROTECTED} is the default for functional modules — protection
 * is strictly opt-in, so protecting management mechanisms cannot freeze
 * functional modules.</li>
 * <li><b>LOCK/UNLOCK capability</b>: the state transitions
 * ({@link #requestLock()}, {@link #requestUnlock(Object)},
 * {@link #requestProtect(Object)}, {@link #requestUnprotect(Object)}),
 * linearized under the object's own single monitor. Requesting the
 * already-active state is an idempotent success.</li>
 * <li><b>Security policy</b> ({@link LxSecurityPolicyInt}): the pluggable
 * SPI that decides whether a given {@code authorization} credential may
 * perform a given {@link SecurityOperationKind} on this object. The
 * object delegates the decision; token authorization is one credential
 * kind among others — the contract never names token types.</li>
 * </ul>
 *
 * <p>{@link #checkPermission(SecurityOperationKind, Object)} is the single
 * pre-execution gate every protected operation funnels through: an error
 * result means the operation MUST NOT execute.
 *
 * <p>Thread safety and linearization are implementation concerns; the
 * contract fixes the transition request shape and the gate, not the
 * concurrency mechanism behind them. State reads and transitions MUST be
 * linearizable under one monitor per object.
 *
 * @since 2.0.0-beta
 */
public interface LxModuleSecInt {

    /**
     * @return the stable security identifier of this object, used as the
     *         {@code targetSecurityId} of {@link LxTokenScopeInt} and
     *         {@link LxTokenManagerInt#validateToken}
     */
    public String getSecurityId();

    /**
     * @return the current {@link ModuleProtectionState}
     */
    public ModuleProtectionState getProtectionState();

    /**
     * @return the {@link LxSecurityPolicyInt} this object delegates
     *         authorization decisions to; {@code null} implies
     *         {@link ModuleProtectionState#UNPROTECTED} semantics
     */
    public LxSecurityPolicyInt getSecurityPolicy();

    // LOCK/UNLOCK & PROTECT/UNPROTECT TRANSITIONS
    /**
     * Requests a transition into the locked state.
     *
     * @return the resulting {@link ModuleProtectionState} on success;
     *         an error {@link ProcessingResult} when the transition is
     *         not permitted
     */
    public ProcessingResult<ModuleProtectionState> requestLock();

    /**
     * Requests a transition into the unlocked state.
     *
     * @param authorization the presented credential evaluated by the
     *        security policy
     * @return the resulting {@link ModuleProtectionState} on success;
     *         an error {@link ProcessingResult} when the transition is
     *         not permitted
     */
    public ProcessingResult<ModuleProtectionState> requestUnlock(
        Object authorization
    );

    /**
     * Requests a transition into the protected state.
     *
     * @param authorization the presented credential evaluated by the
     *        security policy
     * @return the resulting {@link ModuleProtectionState} on success;
     *         an error {@link ProcessingResult} when the transition is
     *         not permitted
     */
    public ProcessingResult<ModuleProtectionState> requestProtect(
        Object authorization
    );

    /**
     * Requests a transition into the unprotected state.
     *
     * @param authorization the presented credential evaluated by the
     *        security policy
     * @return the resulting {@link ModuleProtectionState} on success;
     *         an error {@link ProcessingResult} when the transition is
     *         not permitted
     */
    public ProcessingResult<ModuleProtectionState> requestUnprotect(
        Object authorization
    );

    // PRE-EXECUTION GATE
    /**
     * THE pre-execution gate: every protected operation calls this BEFORE
     * acting. The implementation delegates the decision to
     * {@link #getSecurityPolicy()} when present and reports
     * {@link ModuleProtectionState#UNPROTECTED} semantics otherwise.
     *
     * @param operation the {@link SecurityOperationKind} of the pending
     *        operation
     * @param authorization the presented credential, or {@code null}
     * @return {@code true} when the operation is authorized; an error
     *         {@link ProcessingResult} when denied — the operation MUST
     *         NOT execute on an error result
     */
    public ProcessingResult<Boolean> checkPermission(
        SecurityOperationKind operation,
        Object authorization
    );
}
