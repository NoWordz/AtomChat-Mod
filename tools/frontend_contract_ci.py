#!/usr/bin/env python3
"""Build and verify AtomChat platform archives."""
import argparse
from hashlib import sha256
import json
import os
from pathlib import Path
import platform
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory
from urllib.request import urlopen
from xml.etree import ElementTree
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parent.parent
CONTRACT_RESOURCES = "META-INF/atomlib/frontend/"
FABRIC_PORT_LOCK = ROOT / "versions/atomlib-fabric-ports.json"
FABRIC_1201_LOCK = ROOT / "versions/atomlib-1.20.1-fabric.json"
FABRIC_SETTINGS = ROOT / "versions/frontend-contract/1.21.1-fabric"
FABRIC_SETTINGS_PATHS = (
    CONTRACT_RESOURCES + "atomchat-settings/3/design.fcl",
    CONTRACT_RESOURCES + "atomchat-settings/3/manifest.fcl",
)
DISTRIBUTION_LIBS = Path("build/atomlib-consumer/libs")
WINDOWS_TARGETS = {"1.20.1-forge", "1.21.1-fabric", "1.21.1-neoforge"}


def route_jobs(targets, *, include_server_candidates=False, windows_settings_only=False):
    builds, distributors = [], []
    for target in targets:
        if windows_settings_only and target["target"] not in WINDOWS_TARGETS:
            continue
        if target["target"] == "1.20.1-fabric":
            builds.append(dict(target, mode="fabric-1201-validation", runner="windows-2025"))
            continue
        if target.get("server_candidate"):
            if include_server_candidates:
                builds.append(dict(target, mode="server-candidate", runner="ubuntu-latest"))
            continue
        if target.get("fabric_port"):
            builds.append(dict(target, mode="fabric-port", runner="windows-2025"))
            continue
        if target["target"] in WINDOWS_TARGETS:
            official = dict(target, mode="windows", runner="windows-2025")
            builds.append(official)
            if not windows_settings_only:
                builds.append(dict(target, mode="linux-verify", runner="ubuntu-latest"))
        else:
            official = dict(target, mode="legacy", runner="ubuntu-latest")
            builds.append(official)
        distributors.append(official)
    return builds, distributors


def command(project, maven, mode, operation, system, machine):
    if operation == "publish" and mode == "linux-verify":
        raise ValueError("Linux verification builds cannot publish")
    if mode == "windows" and (system != "Windows" or machine.lower() not in {"amd64", "x86_64"}):
        raise ValueError("Windows distribution requires Windows x64")
    if mode != "windows" and system != "Linux":
        raise ValueError(f"{mode} CI requires Linux")
    wrapper = project / ("gradlew.bat" if system == "Windows" else "gradlew")
    args = [str(wrapper), *(["clean", "build"] if operation == "build" else ["publishMods"])]
    if mode == "linux-verify":
        args.append("-PatomchatFrontendLinuxVerification")
    if mode == "windows" and operation == "publish":
        # The Gradle store plugins access Project during task execution.
        args.append("--no-configuration-cache")
    return [*args, f"-PatomlibMavenRepo={maven}", "--no-daemon"]


def stage_pair(product, project, maven, dist, lock_path):
    lock = json.loads(lock_path.read_text(encoding="utf-8"))
    artifact = lock["targets"][project.name]["artifact"]
    version = lock["version"]
    library = maven / "com/atom/lib" / artifact / version / f"{artifact}-{version}.jar"
    product_name, library_name = product.name, library.name
    if lock_path == FABRIC_PORT_LOCK:
        minecraft = project.name.removesuffix("-fabric")
        with ZipFile(product) as jar:
            chat_metadata = json.loads(jar.read("fabric.mod.json"))
        with ZipFile(library) as jar:
            lib_metadata = json.loads(jar.read("fabric.mod.json"))
        if chat_metadata["depends"]["fabricloader"] != lib_metadata["depends"]["fabricloader"]:
            raise ValueError(f"AtomChat and AtomLib declare different Fabric Loader requirements for {minecraft}")
        product_name = f"AtomChat-Fabric-{minecraft}-v{chat_metadata['version']}.jar"
        library_name = f"AtomLib-Fabric-{minecraft}-v{version}.jar"
    elif lock_path == FABRIC_1201_LOCK:
        library_name = f"AtomLib-Fabric-1.20.1-v{version}.jar"
    dist.mkdir(parents=True, exist_ok=True)
    shutil.copy2(product, dist / product_name)
    shutil.copy2(library, dist / library_name)


def fabric_settings_seed(maven, version, folder, base_jar=None, *, settings=FABRIC_SETTINGS):
    runtime = folder / "runtime"
    design = settings / "fields-candidate.fcl"
    source = ROOT / "tools/java/EmitSettingsResources.java"
    core = maven / "com/atom/lib/atomlib-core" / version / f"atomlib-core-{version}.jar"
    java_home = os.environ.get("JAVA_HOME")
    java = str(Path(java_home) / "bin" / "java.exe") if java_home else "java"
    subprocess.run([java, "-cp", str(core), str(source), str(design), str(runtime)], check=True)
    data = {name: (runtime / name).read_bytes()
            for name in FABRIC_SETTINGS_PATHS}
    if data[FABRIC_SETTINGS_PATHS[0]] != design.read_bytes():
        raise ValueError("Fabric settings design differs from the checked-in design")
    if base_jar is not None:
        with ZipFile(base_jar) as supplied:
            for name, contents in data.items():
                if supplied.read(name) != contents:
                    raise ValueError(f"Supplied Fabric settings resource differs: {name}")
    seed = folder / "fabric-settings.jar"
    with ZipFile(seed, "w") as output:
        for name, contents in data.items():
            output.writestr(name, contents)
    return seed


def install_fabric_1201_input(maven, jar=None):
    lock = json.loads(FABRIC_1201_LOCK.read_text(encoding="utf-8"))
    target = "1.20.1-fabric"
    artifact = lock["targets"][target]["artifact"]
    version = lock["version"]
    if jar is None:
        with urlopen(lock["input_jar_url"], timeout=90) as response:
            data = response.read()
    else:
        data = jar.read_bytes()
    if sha256(data).hexdigest() != lock["sha256"][target]:
        raise ValueError(f"AtomLib SHA-256 mismatch for {target}")
    directory = maven / "com/atom/lib" / artifact / version
    directory.mkdir(parents=True, exist_ok=True)
    (directory / f"{artifact}-{version}.jar").write_bytes(data)
    # Both 1.20.1 packages share the pinned Skija, HumbleUI and Yoga dependencies.
    reference = maven / "com/atom/lib/atomlib-1.20.1-forge" / version / f"atomlib-1.20.1-forge-{version}.pom"
    pom = ElementTree.parse(reference)
    namespace = {"pom": "http://maven.apache.org/POM/4.0.0"}
    ElementTree.register_namespace("", namespace["pom"])
    pom.find("pom:artifactId", namespace).text = artifact
    pom.find("pom:name", namespace).text = "AtomLib 1.20.1-fabric"
    pom.write(directory / f"{artifact}-{version}.pom", encoding="utf-8", xml_declaration=True)


def build_fabric_port(project, maven, dist, contract_jar=None):
    if platform.system() != "Windows":
        raise ValueError("Fabric port distribution requires Windows")
    is_1201 = project.name == "1.20.1-fabric"
    lock_path = FABRIC_1201_LOCK if is_1201 else FABRIC_PORT_LOCK
    settings = ROOT / "versions/frontend-contract/1.20.1-forge" if is_1201 else FABRIC_SETTINGS
    lock = json.loads(lock_path.read_text(encoding="utf-8"))
    artifact = lock["targets"][project.name]["artifact"]
    version = lock["version"]
    library = maven / "com/atom/lib" / artifact / version / f"{artifact}-{version}.jar"
    if sha256(library.read_bytes()).hexdigest() != lock["sha256"][project.name]:
        raise ValueError(f"AtomLib SHA-256 mismatch for {project.name}")

    with TemporaryDirectory(prefix="atomchat-fabric-contract-") as temporary:
        seed = fabric_settings_seed(maven, version, Path(temporary), contract_jar, settings=settings)

        tasks = [str(project / "gradlew.bat"), "clean", "build", "--no-daemon",
                 f"-PatomlibMavenRepo={maven}", f"-PatomchatSettingsContractJar={seed}"]
        if project.name == "1.21.11-fabric":
            tasks.append(f"-PatomlibComparisonJar={library}")
        print(subprocess.list2cmdline(tasks), flush=True)
        subprocess.run(tasks, cwd=project, check=True)
        products = [jar for jar in (project / DISTRIBUTION_LIBS).glob("*.jar")
                    if "sources" not in jar.name and "-slim" not in jar.name]
        if len(products) != 1:
            raise ValueError(f"Expected one AtomChat Fabric distribution JAR, found {products}")
        product = products[0]
        prefix = CONTRACT_RESOURCES + "atomchat-settings/3/"
        with ZipFile(seed) as settings, ZipFile(product) as packaged:
            for filename in ("design.fcl", "manifest.fcl"):
                path = prefix + filename
                if packaged.read(path) != settings.read(path):
                    raise ValueError(f"Fabric settings resource differs from the generated resource: {path}")
        subprocess.run([sys.executable, ROOT / "tools/verify_jars.py", "--profile", "atomlib-consumer",
                        "--lock", lock_path, product], check=True, cwd=ROOT)
    if dist:
        stage_pair(product, project, maven, dist, lock_path)
    return product


def verify_product(project, mode, *, require_clean=True):
    build = project / "build/atomlib-consumer"
    products = [jar for jar in (project / DISTRIBUTION_LIBS).glob("*.jar")
                if "sources" not in jar.name and "-slim" not in jar.name]
    if len(products) != 1:
        raise ValueError(f"Expected one AtomChat distribution JAR, found {products}")
    product = products[0]
    with ZipFile(product) as archive:
        stamp = archive.read("atomchat-build.properties").decode("ascii")
        print(f"Build stamp for {product.name}\n{stamp}", flush=True)
        if require_clean and "git_dirty=false" not in stamp.splitlines():
            raise ValueError("CI artifact requires a clean checkout")
        packaged = {name: archive.read(name) for name in archive.namelist()
                    if name.startswith(CONTRACT_RESOURCES) and name.endswith(".fcl")}
    if mode == "windows":
        generated_root = build / "generated/frontendContractResources"
        generated = {file.relative_to(generated_root).as_posix(): file.read_bytes()
                     for file in (generated_root / CONTRACT_RESOURCES).rglob("*.fcl")}
        names = {Path(name).name for name in generated}
        if names != {"design.fcl", "manifest.fcl"} or packaged != generated:
            raise ValueError("Windows artifact is missing the generated settings resources")
    elif packaged:
        raise ValueError("Linux verification build packaged the Windows settings resources")
    subprocess.run([sys.executable, ROOT / "tools/verify_jars.py", "--profile", "atomlib-consumer", project],
                   check=True, cwd=ROOT)
    return product



def publish_local_product(product, delivery_project):
    libs = delivery_project / DISTRIBUTION_LIBS
    destination = libs / product.name
    if product.resolve() == destination.resolve():
        return destination
    libs.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(prefix=".atomchat-delivery-", dir=libs) as directory:
        staged = Path(directory) / product.name
        shutil.copy2(product, staged)
        os.replace(staged, destination)
    return destination


def build_local(root, maven, delivery_root, java_homes, offline, *, target=None):
    targets = json.loads((root / "versions/targets.json").read_text(encoding="utf-8"))
    wanted = {target} if target is not None else WINDOWS_TARGETS
    enabled = {key: definition for key, definition in targets.items()
               if key in wanted and definition.get("buildable")}
    if enabled.keys() != wanted:
        raise ValueError(f"Local build targets unavailable: {sorted(wanted - enabled.keys())}")
    missing_java = {definition["java"] for definition in enabled.values()} - java_homes.keys()
    if missing_java:
        raise ValueError(f"Pass a JDK directory for Java {sorted(missing_java)}")
    for definition in enabled.values():
        relative = definition["project"]
        project = root / relative
        delivery_project = (delivery_root / relative).resolve(strict=True)
        java = java_homes[definition["java"]]
        tasks = command(project, maven, "windows", "build", platform.system(), platform.machine())
        if offline:
            tasks.append("--offline")
        print(subprocess.list2cmdline(tasks), flush=True)
        subprocess.run(tasks, cwd=project, env=dict(os.environ, JAVA_HOME=str(java)), check=True)
        product = verify_product(project, "windows", require_clean=False)
        print(publish_local_product(product, delivery_project))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="operation", required=True)
    matrix = sub.add_parser("matrix")
    matrix.add_argument("targets", type=Path)
    matrix.add_argument("--include-server-candidates", action="store_true")
    matrix.add_argument("--windows-settings-only", action="store_true")
    for operation in ("build", "publish"):
        job = sub.add_parser(operation)
        job.add_argument("project", type=Path)
        job.add_argument("maven", type=Path)
        modes = ("legacy", "windows", "linux-verify", "fabric-port", "fabric-1201-validation") if operation == "build" else (
            "legacy", "windows", "linux-verify"
        )
        job.add_argument("--mode", choices=modes, required=True)
        if operation == "build":
            job.add_argument("--dist", type=Path)
            job.add_argument("--settings-contract-jar", type=Path)
    local = sub.add_parser("build-local", help="build Windows targets and mirror their JARs into each platform's libs")
    local.add_argument("maven", type=Path)
    local.add_argument("--java17", type=Path)
    local.add_argument("--java21", type=Path)
    local.add_argument("--target", choices=sorted(WINDOWS_TARGETS), help="build only this platform")
    local.add_argument("--delivery-root", type=Path, required=True, help="checkout containing the destination platforms")
    local.add_argument("--offline", action="store_true")
    prepare_1201 = sub.add_parser("prepare-fabric-1201")
    prepare_1201.add_argument("maven", type=Path)
    prepare_1201.add_argument("--jar", type=Path)
    args = parser.parse_args()
    if args.operation == "prepare-fabric-1201":
        install_fabric_1201_input(args.maven, args.jar)
        return
    if args.operation == "build-local":
        java_homes = {version: path.resolve(strict=True) for version, path in
                      ((17, args.java17), (21, args.java21)) if path is not None}
        build_local(ROOT, args.maven.resolve(strict=True),
                    args.delivery_root.resolve(strict=True), java_homes, args.offline, target=args.target)
        return
    if args.operation == "matrix":
        builds, distributors = route_jobs(json.loads(args.targets.read_text(encoding="utf-8")),
                                          include_server_candidates=args.include_server_candidates,
                                          windows_settings_only=args.windows_settings_only)
        with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8", newline="\n") as output:
            print(f"build={json.dumps(builds, separators=(',', ':'))}", file=output)
            print(f"distribution={json.dumps(distributors, separators=(',', ':'))}", file=output)
            pair_jobs = sum(row["mode"] not in ("linux-verify", "server-candidate") for row in builds)
            print(f"release_pair_count={pair_jobs}", file=output)
        return
    project, maven = args.project.resolve(), args.maven.resolve()
    dist = getattr(args, "dist", None)
    if args.mode in ("fabric-port", "fabric-1201-validation"):
        build_fabric_port(project, maven, dist, args.settings_contract_jar)
        return
    if dist and args.mode == "linux-verify":
        raise ValueError("Linux verification builds cannot stage distribution artifacts")
    tasks = command(project, maven, args.mode, args.operation, platform.system(), platform.machine())
    if args.operation == "publish":
        verify_product(project, args.mode)
    print(subprocess.list2cmdline(tasks), flush=True)
    subprocess.run(tasks, cwd=project, check=True)
    if args.operation == "build":
        product = verify_product(project, args.mode)
        if dist:
            stage_pair(product, project, maven, dist, ROOT / "versions/atomlib.json")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, subprocess.CalledProcessError) as error:
        raise SystemExit(str(error)) from error
