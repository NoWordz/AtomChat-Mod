import com.atom.lib.frontend.contract.ContractCodec;
import com.atom.lib.frontend.contract.ContractRegistry;

import java.nio.file.Files;
import java.nio.file.Path;

/** Packages the checked-in settings design in AtomLib's runtime resource format. */
class EmitSettingsResources {
    public static void main(String[] args) throws Exception {
        byte[] design = Files.readAllBytes(Path.of(args[0]));
        var identity = ContractCodec.decode(design);
        Path output = Path.of(args[1]).resolve("META-INF/atomlib/frontend")
                .resolve(identity.namespace()).resolve(identity.version());
        Files.createDirectories(output);
        Files.write(output.resolve("design.fcl"), design);
        Files.write(output.resolve("manifest.fcl"), ContractRegistry.manifest(design, design));
    }
}
