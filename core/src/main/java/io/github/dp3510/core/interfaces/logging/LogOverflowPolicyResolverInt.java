package io.github.dp3510.core.interfaces.logging;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.LogEventCategory;

/**
 * Resolver contract mapping a {@link LogEventCategory} to the
 * {@link LxLogOverflowPolicyInt} an async log sink or route dispatcher
 * applies on queue overflow (lifecycle-hardening c-04).
 *
 * <p>The default resolution is {@code CORE -> core bounded-offer
 * policy} and every other category (including {@code null})
 * {@code -> routine evict-oldest policy}; L1/L2 embedders substitute
 * their own resolver through constructor injection on the sink /
 * dispatcher (for example to route audit categories to a
 * fail-fast policy).
 *
 * @since 2.0.0
 */
public interface LogOverflowPolicyResolverInt {

    /**
     * Resolves the overflow policy for one entry.
     *
     * @param category the producing event's category (may be
     *        {@code null} = uncategorized, resolved as routine)
     * @return the policy to apply; never {@code null}
     */
    public LxLogOverflowPolicyInt resolvePolicy(
        LogEventCategory category
    );
}
