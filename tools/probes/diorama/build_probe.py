"""Build a test-only Forge 1.20.1 mod. Never install this in a player instance."""
import argparse
import json
import subprocess
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mixin", type=Path, help="Forge runtime mixin-0.8.5.jar")
    parser.add_argument("output", type=Path, help="New probe jar in an isolated test directory")
    args = parser.parse_args()
    source = Path(__file__).with_name("TransformProbe.java")
    config = {
        "required": True,
        "minVersion": "0.8",
        "package": "acprobe",
        "compatibilityLevel": "JAVA_17",
        "client": ["TransformProbe"],
        "injectors": {"defaultRequire": 1},
    }
    with TemporaryDirectory() as classes:
        subprocess.run(["javac", "-proc:none", "--release", "17", "-classpath", args.mixin,
                        "-d", classes, source], check=True)
        with ZipFile(args.output, "x") as jar:
            jar.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\n"
                         "MixinConfigs: acprobe.mixins.json\nFMLModType: GAMELIBRARY\n\n")
            jar.writestr("META-INF/mods.toml", 'modLoader="lowcodefml"\nloaderVersion="[47,)"\n'
                         'license="MIT"\n[[mods]]\nmodId="acprobe"\nversion="1"\ndisplayName="AC Probe"\n')
            jar.writestr("acprobe.mixins.json", json.dumps(config))
            jar.write(Path(classes) / "acprobe/TransformProbe.class", "acprobe/TransformProbe.class")


if __name__ == "__main__":
    main()
