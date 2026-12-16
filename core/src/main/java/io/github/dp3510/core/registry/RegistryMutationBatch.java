package io.github.dp3510.core.registry;
// java
import java.util.ArrayList;
import java.util.List;
// mvn
// own

// ur-04 atomic mutation batch: an ordered, all-or-nothing list of entry
// mutations executed by RegistryModule.mutateUnlocked inside a single
// MUTATION_LOCK hold — the UNLOCK -> mutate -> LOCK window is never
// observable from outside because the lock state is restored before the
// monitor is released and the ProcessingResult is built after release
// (T-0002). Ops are plain data (no callbacks/lambdas), so the critical
// section never constructs a ProcessingResult
//
// argument validation is deferred to execution time: a malformed op fails
// the whole batch and every earlier op is rolled back from the pre-batch
// snapshots, so observers see either all ops applied or none
//
// the op list is caller-owned: build the batch FULLY before handing it to
// RegistryModule.mutateUnlocked and do not add ops while it executes —
// the module snapshots the ops inside the atomic window, but a concurrent
// mutation during that snapshot can still produce a torn copy that fails
// the whole batch (review-ur-04 F4; never a partial apply)
public final class RegistryMutationBatch {

    // VARIABLES
    private final List<Mutation> MUTATIONS;

    // CONSTRUCTORS
    public RegistryMutationBatch(

    ) {
        this.MUTATIONS = new ArrayList<>();
    }

    // BATCH BUILDING
    public void addTypedRegister(
        String owner,
        Class<?> type,
        Object entry
    ) {
        this.MUTATIONS.add(new Mutation(MutationKind.TYPED_REGISTER, owner, type, null, entry));
    }

    public void addTypedReplace(
        String owner,
        Class<?> type,
        Object entry
    ) {
        this.MUTATIONS.add(new Mutation(MutationKind.TYPED_REPLACE, owner, type, null, entry));
    }

    public void addTypedRemove(
        Class<?> type
    ) {
        this.MUTATIONS.add(new Mutation(MutationKind.TYPED_REMOVE, null, type, null, null));
    }

    public void addKeyedRegister(
        String owner,
        String key,
        Object entry
    ) {
        this.MUTATIONS.add(new Mutation(MutationKind.KEYED_REGISTER, owner, null, key, entry));
    }

    public void addKeyedReplace(
        String owner,
        String key,
        Object entry
    ) {
        this.MUTATIONS.add(new Mutation(MutationKind.KEYED_REPLACE, owner, null, key, entry));
    }

    public void addKeyedRemove(
        String key
    ) {
        this.MUTATIONS.add(new Mutation(MutationKind.KEYED_REMOVE, null, null, key, null));
    }

    // INTERNAL — package-private read access for RegistryModule
    List<Mutation> getMutations() {
        return this.MUTATIONS;
    }

    // INTERNAL TYPES
    enum MutationKind {
        TYPED_REGISTER,
        TYPED_REPLACE,
        TYPED_REMOVE,
        KEYED_REGISTER,
        KEYED_REPLACE,
        KEYED_REMOVE
    }

    // fields are package-private: RegistryModule (same package) reads them
    // directly when dispatching ops inside the atomic window
    static final class Mutation {

        final MutationKind KIND;
        final String OWNER;
        final Class<?> TYPE;
        final String KEY;
        final Object ENTRY;

        Mutation(
            MutationKind kind,
            String owner,
            Class<?> type,
            String key,
            Object entry
        ) {
            this.KIND = kind;
            this.OWNER = owner;
            this.TYPE = type;
            this.KEY = key;
            this.ENTRY = entry;
        }

    }

}
