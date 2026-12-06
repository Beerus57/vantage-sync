package cpw.mods.modlauncher.api;
import java.util.List;
import java.util.Set;
/** Méthodes communes à ModLauncher 2 à 10 (signatures effacées identiques), plus beginScanning de ModLauncher ≤ 8. */
public interface ITransformationService {
    String name();
    void initialize(IEnvironment environment);
    void beginScanning(IEnvironment environment);
    void onLoad(IEnvironment env, Set<String> otherServices);
    @SuppressWarnings("rawtypes") List<ITransformer> transformers();
}
