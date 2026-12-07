package cpw.mods.modlauncher.api;

import java.util.Set;

/** ModLauncher 8 à 10 (Forge 1.16 à 1.20.1) : forme minimale pour compiler, jamais embarquée. */
public interface ITransformer<T> {
    T transform(T input, ITransformerVotingContext context);
    TransformerVoteResult castVote(ITransformerVotingContext context);
    Set<Target> targets();

    final class Target {
        public static Target targetClass(String className) { throw new UnsupportedOperationException(); }
    }
}
