#!/usr/bin/env python3
"""Route enrolled AtomChat targets through the Windows distribution build."""
import argparse
from hashlib import sha256
import json
import os
from pathlib import Path
import platform
import re
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parent.parent
CONTRACT_RESOURCES = "META-INF/atomlib/frontend/"
FABRIC_PORT_LOCK = ROOT / "versions/atomlib-fabric-ports.json"
FABRIC_SETTINGS = ROOT / "versions/frontend-contract/1.21.1-fabric"
FABRIC_SETTINGS_PATHS = (
    CONTRACT_RESOURCES + "atomchat-settings/3/design.fcl",
    CONTRACT_RESOURCES + "atomchat-settings/3/manifest.fcl",
)
DISTRIBUTION_LIBS = Path("build/atomlib-consumer/libs")
LOCAL_TARGETS = {"1.20.1-forge", "1.21.1-fabric", "1.21.1-neoforge"}


def git(root, *args):
    return subprocess.run(["git", "--no-replace-objects", "-C", str(root), *args],
                          text=True, capture_output=True)


def resolve(root, ref):
    if not ref:
        return ""
    result = git(root, "rev-parse", "--verify", "--end-of-options", f"{ref}^{{commit}}")
    if result.returncode:
        raise ValueError(f"MISSING_EVIDENCE reviewed Git revision is unavailable: {ref}")
    return result.stdout.strip()


def in_revision(root, ref, path):
    return bool(ref) and git(root, "cat-file", "-e", f"{ref}:{path}").returncode == 0


def route_jobs(root, targets, pr_base, reviewed, tag, *, include_server_candidates=False):
    base = resolve(root, pr_base)
    approved = resolve(root, reviewed)
    historically_before_approval = (tag and approved and resolve(root, "HEAD") != approved and
                                    git(root, "merge-base", "--is-ancestor", "HEAD", approved).returncode == 0)
    builds, distributors = [], []
    for target in targets:
        if target.get("server_candidate"):
            if include_server_candidates:
                builds.append(dict(target, mode="server-candidate", runner="ubuntu-latest", reviewed=""))
            continue
        if target.get("fabric_port"):
            builds.append(dict(target, mode="fabric-port", runner="windows-2025", reviewed=""))
            continue
        config = f"versions/frontend-contract/{target['target']}/contract.properties"
        candidate = (root / config).is_file()
        base_enrolled = in_revision(root, base, config)
        reviewed_enrolled = in_revision(root, approved, config)
        history = git(root, "log", "-1", "--format=%H", "HEAD", "--", config)
        if history.returncode:
            raise ValueError(f"Cannot read Git history for {config}: {history.stderr.strip()}")
        enrolled = candidate or base_enrolled or bool(history.stdout.strip()) or (
            reviewed_enrolled and not historically_before_approval)
        if enrolled:
            revision = base if base_enrolled else approved if reviewed_enrolled else ""
            if not candidate or not revision:
                raise ValueError(f"MISSING_EVIDENCE {config} and its reviewed Git revision are required")
            official = dict(target, mode="strict", runner="windows-2025", reviewed=revision)
            builds.extend([official, dict(target, mode="linux-verify", runner="ubuntu-latest", reviewed="")])
        else:
            official = dict(target, mode="legacy", runner="ubuntu-latest", reviewed="")
            builds.append(official)
        distributors.append(official)
    return builds, distributors


def command(project, maven, mode, revision, operation, system, machine):
    if operation == "publish" and mode == "linux-verify":
        raise ValueError("Linux verification builds cannot publish")
    if mode == "strict" and (system != "Windows" or machine.lower() not in {"amd64", "x86_64"}):
        raise ValueError("The approved frontend contract requires Windows x64")
    if mode != "strict" and system != "Linux":
        raise ValueError(f"{mode} CI requires Linux")
    wrapper = project / ("gradlew.bat" if system == "Windows" else "gradlew")
    args = [str(wrapper), *(["clean", "build"] if operation == "build" else ["publishMods"])]
    if mode == "strict":
        if not re.fullmatch(r"[0-9a-f]{40}|[0-9a-f]{64}", revision):
            raise ValueError("MISSING_EVIDENCE resolved reviewed Git revision required")
        relative = f"versions/frontend-contract/{project.name}/contract.properties"
        config = project.parents[1] / relative
        if not config.is_file():
            raise ValueError(f"MISSING_EVIDENCE {config}")
        if operation == "build":
            args.append("frontendContractCheck")
        args += [f"-PatomchatFrontendContract={config}", f"-PatomchatFrontendReviewedConfig={relative}",
                 f"-PatomchatFrontendReviewedRevision={revision}", "--no-configuration-cache"]
    elif mode == "linux-verify":
        args.append("-PatomchatFrontendLinuxVerification")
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
    dist.mkdir(parents=True, exist_ok=True)
    shutil.copy2(product, dist / product_name)
    shutil.copy2(library, dist / library_name)


def fabric_settings_seed(maven, version, folder, base_jar=None):
    # The port needs only these resources. Use the same AtomLib emitter as the
    # 1.21.1 host, so the checked-in contract and the port build cannot drift.
    runtime = folder / "runtime"
    source = folder / "EmitFabricSettings.java"
    source.write_text(
        "import java.nio.file.Path;\n"
        "import com.atom.lib.frontend.checker.ProjectCheck;\n"
        "class EmitFabricSettings {\n"
        "  public static void main(String[] args) throws Exception {\n"
        "    var config = Path.of(args[0]);\n"
        "    ProjectCheck.emitRuntime(config, config, Path.of(args[1]));\n"
        "  }\n"
        "}\n",
        encoding="utf-8",
    )
    jars = [maven / "com" / "atom" / "lib" / name / version / f"{name}-{version}.jar"
            for name in ("atomlib-frontend-checker", "atomlib-core")]
    java_home = os.environ.get("JAVA_HOME")
    java = str(Path(java_home) / "bin" / "java.exe") if java_home else "java"
    subprocess.run([java, "-cp", os.pathsep.join(str(jar) for jar in jars), str(source),
                    str(FABRIC_SETTINGS / "contract.properties"), str(runtime)], check=True)
    data = {name: (runtime / name.removeprefix(CONTRACT_RESOURCES)).read_bytes()
            for name in FABRIC_SETTINGS_PATHS}
    if data[FABRIC_SETTINGS_PATHS[0]] != (FABRIC_SETTINGS / "fields-candidate.fcl").read_bytes():
        raise ValueError("Fabric settings design differs from the checked-in candidate")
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


def build_fabric_port(project, maven, dist, contract_jar=None):
    if platform.system() != "Windows":
        raise ValueError("Fabric port distribution requires Windows")
    lock = json.loads(FABRIC_PORT_LOCK.read_text(encoding="utf-8"))
    artifact = lock["targets"][project.name]["artifact"]
    version = lock["version"]
    library = maven / "com/atom/lib" / artifact / version / f"{artifact}-{version}.jar"
    if sha256(library.read_bytes()).hexdigest() != lock["sha256"][project.name]:
        raise ValueError(f"AtomLib SHA-256 mismatch for {project.name}")

    with TemporaryDirectory(prefix="atomchat-fabric-contract-") as temporary:
        seed = fabric_settings_seed(maven, version, Path(temporary), contract_jar)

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
        with ZipFile(seed) as approved, ZipFile(product) as packaged:
            for filename in ("design.fcl", "manifest.fcl"):
                path = prefix + filename
                if packaged.read(path) != approved.read(path):
                    raise ValueError(f"Fabric settings resource differs from the approved input: {path}")
        subprocess.run([sys.executable, ROOT / "tools/verify_jars.py", "--profile", "atomlib-consumer",
                        "--lock", FABRIC_PORT_LOCK, product], check=True, cwd=ROOT)
    if dist:
        stage_pair(product, project, maven, dist, FABRIC_PORT_LOCK)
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
    if mode == "strict":
        generated_root = build / "generated/frontendContractResources"
        generated = {file.relative_to(generated_root).as_posix(): file.read_bytes()
                     for file in (generated_root / CONTRACT_RESOURCES).rglob("*.fcl")}
        names = {Path(name).name for name in generated}
        if names != {"design.fcl", "manifest.fcl"} or packaged != generated:
            raise ValueError("Windows artifact is missing the generated frontend admission")
    elif packaged:
        raise ValueError("Non-contracted build packaged frontend admission")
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


def build_local(root, maven, reviewed, delivery_root, java_homes, offline, *, target=None):
    targets = json.loads((root / "versions/targets.json").read_text(encoding="utf-8"))
    wanted = {target} if target is not None else LOCAL_TARGETS
    enabled = {key: definition for key, definition in targets.items()
               if key in wanted and definition.get("buildable")}
    if enabled.keys() != wanted:
        raise ValueError(f"Local build targets unavailable: {sorted(wanted - enabled.keys())}")
    missing_java = {definition["java"] for definition in enabled.values()} - java_homes.keys()
    if missing_java:
        raise ValueError(f"Pass a JDK directory for Java {sorted(missing_java)}")
    revision = resolve(root, reviewed)
    environment = os.environ.copy()
    environment.pop("FCL_REVIEWED_REVISION", None)
    for definition in enabled.values():
        relative = definition["project"]
        project = root / relative
        delivery_project = (delivery_root / relative).resolve(strict=True)
        java = java_homes[definition["java"]]
        tasks = command(project, maven, "strict", revision, "build", platform.system(), platform.machine())
        if offline:
            tasks.append("--offline")
        print(subprocess.list2cmdline(tasks), flush=True)
        subprocess.run(tasks, cwd=project, env=dict(environment, JAVA_HOME=str(java)), check=True)
        product = verify_product(project, "strict", require_clean=False)
        print(publish_local_product(product, delivery_project))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="operation", required=True)
    matrix = sub.add_parser("matrix")
    matrix.add_argument("targets", type=Path)
    matrix.add_argument("--include-server-candidates", action="store_true")
    for operation in ("build", "publish"):
        job = sub.add_parser(operation)
        job.add_argument("project", type=Path)
        job.add_argument("maven", type=Path)
        modes = ("legacy", "strict", "linux-verify", "fabric-port") if operation == "build" else (
            "legacy", "strict", "linux-verify"
        )
        job.add_argument("--mode", choices=modes, required=True)
        job.add_argument("--reviewed", default="")
        if operation == "build":
            job.add_argument("--dist", type=Path)
            job.add_argument("--settings-contract-jar", type=Path)
    local = sub.add_parser("build-local", help="build Windows targets and mirror their JARs into each platform's libs")
    local.add_argument("maven", type=Path)
    local.add_argument("--reviewed", required=True)
    local.add_argument("--java17", type=Path)
    local.add_argument("--java21", type=Path)
    local.add_argument("--target", choices=sorted(LOCAL_TARGETS), help="build only this platform")
    local.add_argument("--delivery-root", type=Path, required=True, help="checkout containing the destination platforms")
    local.add_argument("--offline", action="store_true")
    args = parser.parse_args()
    if args.operation == "build-local":
        java_homes = {version: path.resolve(strict=True) for version, path in
                      ((17, args.java17), (21, args.java21)) if path is not None}
        build_local(ROOT, args.maven.resolve(strict=True), args.reviewed,
                    args.delivery_root.resolve(strict=True), java_homes, args.offline, target=args.target)
        return
    if args.operation == "matrix":
        builds, distributors = route_jobs(ROOT, json.loads(args.targets.read_text(encoding="utf-8")),
                                          os.environ.get("CONTRACT_PR_BASE", ""),
                                          os.environ.get("CONTRACT_REVIEWED", ""),
                                          os.environ.get("GITHUB_REF", "").startswith("refs/tags/"),
                                          include_server_candidates=args.include_server_candidates)
        with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8", newline="\n") as output:
            print(f"build={json.dumps(builds, separators=(',', ':'))}", file=output)
            print(f"distribution={json.dumps(distributors, separators=(',', ':'))}", file=output)
            pair_jobs = sum(row["mode"] not in ("linux-verify", "server-candidate") for row in builds)
            print(f"release_pair_count={pair_jobs}", file=output)
        return
    project, maven = args.project.resolve(), args.maven.resolve()
    dist = getattr(args, "dist", None)
    if args.mode == "fabric-port":
        build_fabric_port(project, maven, dist, args.settings_contract_jar)
        return
    if dist and args.mode == "linux-verify":
        raise ValueError("Linux verification builds cannot stage distribution artifacts")
    environment = os.environ.copy()
    # The reviewed SHA is passed to Gradle as a property resolved by the matrix.
    environment.pop("FCL_REVIEWED_REVISION", None)
    tasks = command(project, maven, args.mode, args.reviewed, args.operation, platform.system(), platform.machine())
    if args.operation == "publish":
        verify_product(project, args.mode)
    print(subprocess.list2cmdline(tasks), flush=True)
    subprocess.run(tasks, cwd=project, env=environment, check=True)
    if args.operation == "build":
        product = verify_product(project, args.mode)
        if dist:
            stage_pair(product, project, maven, dist, ROOT / "versions/atomlib.json")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, subprocess.CalledProcessError) as error:
        raise SystemExit(str(error)) from error
