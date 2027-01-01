package io.github.dp3510.core.core;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.LayerDescriptorRegistry.Descriptor;

// LayerDescriptorRegistryTest — hermetic coverage of the keyed
// additional-module registry behind layer-aware output styling
// (plan/layer-colored-output sections/api-contract.md §2): descriptor
// validation (kebab layerId, bounded displayName, styleHint grammar),
// UPSERT-by-layerId registration, the MAX_DESCRIPTORS bound, the
// detached ordered snapshot, unregister semantics, the absent-module
// resolve() contract, and the core bootstrap seed's idempotence. The
// keyed slot is removed after every test so no state leaks into
// sibling test classes.
public class LayerDescriptorRegistryTest {

    @AfterEach
    public void ensureKeyAbsent() {
        if (ModuleManager.existAdditionalModules(LayerDescriptorRegistry.ADDITIONAL_MODULE_KEY))
            ModuleManager.removeAdditionalModule(LayerDescriptorRegistry.ADDITIONAL_MODULE_KEY);
    }

    private static Descriptor descriptor(
        String layerId,
        String displayName,
        String styleHint
    ) {
        return new Descriptor(layerId, displayName, styleHint);
    }

    // ==================== validation ====================

    @Test
    public void registerRejectsNullAndInvalidDescriptors() {
        LayerDescriptorRegistry registry = new LayerDescriptorRegistry();

        // null descriptor
        assertFalse(registry.register(null).getSuccess());

        // layerId: null/blank and every charset violation of the kebab
        // rule [a-z0-9][a-z0-9-]*
        for (String badId : new String[] {
            null, "", "   ",
            "My-Layer", "UPPER", "-leading-dash", "_under_score",
            "dot.id", "space id", "a b", "emoji-😀"
        }) {
            assertFalse(registry.register(descriptor(badId, "Name", "red")).getSuccess(),
                "layerId [" + badId + "] must be rejected");
        }

        // valid boundary ids are accepted (digits, single char, dashes)
        assertTrue(registry.register(descriptor("a", null, null)).getSuccess());
        assertTrue(registry.register(descriptor("layer-1-x", null, null)).getSuccess());
        assertTrue(registry.register(descriptor("0-start-digit", null, null)).getSuccess());

        // displayName: blank or over the 64-char bound is rejected;
        // null and exactly-64 are accepted
        LayerDescriptorRegistry names = new LayerDescriptorRegistry();
        assertFalse(names.register(descriptor("n1", "", null)).getSuccess());
        assertFalse(names.register(descriptor("n2", "   ", null)).getSuccess());
        assertFalse(names.register(descriptor("n3", "x".repeat(65), null)).getSuccess());
        assertTrue(names.register(descriptor("n4", "x".repeat(64), null)).getSuccess());
        assertTrue(names.register(descriptor("n5", null, null)).getSuccess());

        // styleHint: must pass LayerOutput.isValidStyleSyntax when
        // present — two colors, unknown token, injection-shaped and
        // blank values are all rejected; null is accepted
        LayerDescriptorRegistry hints = new LayerDescriptorRegistry();
        assertFalse(hints.register(descriptor("h1", null, "red+blue")).getSuccess());
        assertFalse(hints.register(descriptor("h2", null, "blink")).getSuccess());
        assertFalse(hints.register(descriptor("h3", null, "red;rm -rf")).getSuccess());
        assertFalse(hints.register(descriptor("h4", null, "   ")).getSuccess());
        assertTrue(hints.register(descriptor("h5", null, "blue+bold")).getSuccess());
        assertTrue(hints.register(descriptor("h6", null, null)).getSuccess());

        assertEquals(0, new LayerDescriptorRegistry().size());
    }

    // ==================== registration discipline ====================

    @Test
    public void registerUpsertsByLayerId() {
        LayerDescriptorRegistry registry = new LayerDescriptorRegistry();

        assertTrue(registry.register(descriptor("app", "OLD", "red")).getSuccess());
        assertTrue(registry.register(descriptor("app", "NEW", "blue+bold")).getSuccess());

        // same layerId -> ONE entry carrying the LATEST declaration
        assertEquals(1, registry.size());
        Descriptor current = registry.getDescriptor("app");
        assertEquals("NEW", current.displayName());
        assertEquals("blue+bold", current.styleHint());

        // upsert keeps the FIRST-registration position in the snapshot
        registry.register(descriptor("other", null, null));
        var entries = registry.snapshot();
        assertEquals(2, entries.size());
        assertEquals("app", entries.get(0).layerId());
        assertEquals("other", entries.get(1).layerId());
    }

    @Test
    public void registerEnforcesTheDescriptorBound() {
        LayerDescriptorRegistry registry = new LayerDescriptorRegistry();

        for (int i = 0; i < LayerDescriptorRegistry.MAX_DESCRIPTORS; i++)
            assertTrue(registry.register(descriptor("layer-" + i, null, null)).getSuccess());

        // a NEW id beyond the bound is an honest error
        assertFalse(registry.register(descriptor("layer-overflow", null, null)).getSuccess());
        assertEquals(LayerDescriptorRegistry.MAX_DESCRIPTORS, registry.size());

        // but UPSERT of an existing id still succeeds at the bound —
        // re-declaration never grows the register
        assertTrue(registry.register(descriptor("layer-0", "renamed", null)).getSuccess());
        assertEquals(LayerDescriptorRegistry.MAX_DESCRIPTORS, registry.size());
    }

    @Test
    public void snapshotIsRegistrationOrderedAndDetached() {
        LayerDescriptorRegistry registry = new LayerDescriptorRegistry();
        registry.register(descriptor("gpu", "GPU", null));
        registry.register(descriptor("ui", "UI", "cyan"));

        var entries = registry.snapshot();

        assertEquals(2, entries.size());
        assertEquals("gpu", entries.get(0).layerId());
        assertEquals("ui", entries.get(1).layerId());
        assertEquals("GPU", entries.get(0).displayName());

        // mutating the registry afterwards must not tear the snapshot
        registry.register(descriptor("other", null, null));
        registry.unregister("gpu");
        assertEquals(2, entries.size());
        assertEquals("gpu", entries.get(0).layerId());
    }

    @Test
    public void unregisterRequiresAKnownLayerId() {
        LayerDescriptorRegistry registry = new LayerDescriptorRegistry();
        registry.register(descriptor("app", null, null));

        assertFalse(registry.unregister(null).getSuccess());
        assertFalse(registry.unregister("  ").getSuccess());
        assertFalse(registry.unregister("absent").getSuccess());
        assertTrue(registry.contains("app"));

        assertTrue(registry.unregister("app").getSuccess());
        assertFalse(registry.contains("app"));
        assertNull(registry.getDescriptor("app"));
    }

    // ==================== keyed-module seam ====================

    @Test
    public void resolveReturnsNullWhenKeyIsAbsent() {
        assertNull(LayerDescriptorRegistry.resolve(),
            "an absent keyed module is the honest empty register");
    }

    @Test
    public void resolveReturnsTheLatchedRegistry() {
        LayerDescriptorRegistry registry = new LayerDescriptorRegistry();
        registry.register(descriptor("app", "APP", "green"));
        assertTrue(ModuleManager.addAdditionalModule(
            LayerDescriptorRegistry.ADDITIONAL_MODULE_KEY, registry));

        assertSame(registry, LayerDescriptorRegistry.resolve());
        assertEquals("APP", LayerDescriptorRegistry.resolve().getDescriptor("app").displayName());
    }

    // ==================== core bootstrap seed ====================

    @Test
    public void coreSeedLatchesAndIsIdempotent() {
        // the bootstrap-path seam: CoreStarterModule.seedLayerDescriptorRegistry()
        // is the exact hook CoreStarterModule.processing() invokes beside
        // MemoryReserveModule.initialize() — invoking it twice must
        // converge to ONE registry carrying ONLY core's own descriptor
        CoreStarterModule.seedLayerDescriptorRegistry();
        CoreStarterModule.seedLayerDescriptorRegistry();

        LayerDescriptorRegistry registry = LayerDescriptorRegistry.resolve();
        assertNotNull(registry, "the seed must latch the keyed registry");

        Descriptor core = registry.getDescriptor("core");
        assertNotNull(core);
        assertEquals("CORE", core.displayName());
        assertEquals("cyan", core.styleHint());

        // idempotent: no duplicate entries, no growth on re-invocation
        assertEquals(1, registry.size());
        assertEquals(1, registry.snapshot().size());
    }

    @Test
    public void coreSeedReusesAnExistingRegistryWithoutRelatching() {
        // resolve-first contract: a pre-latched registry (the
        // upper-layer composition case) is REUSED — the seed upserts
        // core's descriptor into it and never replaces the instance
        LayerDescriptorRegistry existing = new LayerDescriptorRegistry();
        existing.register(descriptor("consumer-layer", "CONSUMER", "magenta"));
        assertTrue(ModuleManager.addAdditionalModule(
            LayerDescriptorRegistry.ADDITIONAL_MODULE_KEY, existing));

        CoreStarterModule.seedLayerDescriptorRegistry();
        CoreStarterModule.seedLayerDescriptorRegistry();

        assertSame(existing, LayerDescriptorRegistry.resolve(),
            "the seed must never re-latch over an existing registry");
        assertEquals(2, existing.size());
        assertEquals("CONSUMER", existing.getDescriptor("consumer-layer").displayName());
        assertEquals("cyan", existing.getDescriptor("core").styleHint());
    }
}
