package net.neoforged.neoforgespi;
public interface EarlyBootstrapper {
    String name();
    void bootstrap(net.neoforged.fml.loading.ProgramArgs args);
}
