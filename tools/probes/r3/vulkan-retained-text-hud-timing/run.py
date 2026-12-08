"""Freeze inputs and prepare a serial same-artifact Vulkan HUD timing pair."""
import argparse
import csv
import hashlib
import importlib.util
import json
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import subprocess
import sys
import tempfile
from types import SimpleNamespace
import zipfile
from stats import profile_frames

HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
PARENT=ROOT.parents[1]/"atomchat-preview-r3/AtomChat-Main"
BUILD=ROOT/"build/r3-vulkan-retained-text-hud-timing"
BASE=ROOT/"build/r3-vulkan-retained-text-hud/handoff.json"
LAUNCHER=ROOT/"tools/run_r3_perf_replay.py"
JAVA=Path("C:/Program Files/Microsoft/jdk-25.0.5.21-hotspot/bin/java.exe")
PROFILES=Path("D:/Myworld/.minecraft/versions")
PROFILE={"26.2":"26.2-AtomChat-Preview-r2","26.3":"26.3-Fabric 0.19.5"}
PROPERTY="atomchat.experimental.vulkanRetainedTextHud"
MARKER="ATOMCHAT_VK_TEXT_HUD_TIMING_COMPLETE"
WIDTH,HEIGHT,SCALE,FPS=1279,719,2,260
AFK_OPTION = 'inactivityFpsLimit:"minimized"'
MIXINS=("Driver","Hud","GuiDraw","RowPaint","Motion","Retain","Submit","Copy")
SOURCES=tuple(sorted(HERE.glob("*.java")))


def read(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))


def pin(path, expected=None):
    path=Path(path).resolve(strict=True)
    with path.open("rb") as stream:
        sha=hashlib.file_digest(stream,"sha256").hexdigest()
    if expected and sha!=expected:
        raise ValueError(f"input SHA-256 differs for {path.name}")
    return {"path":str(path),"sha256":sha}


def launcher():
    sys.dont_write_bytecode=True
    sys.path.insert(0,str(LAUNCHER.parent))
    spec=importlib.util.spec_from_file_location("text_hud_timing_launcher",LAUNCHER)
    module=importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    module.ROOT=ROOT
    return module


def inputs(target, prepare):
    source=launcher()
    retained=read(BASE)
    declared,=[item for item in retained["artifacts"] if item["target"]==target]
    java_options={key:os.environ.get(key) for key in ("JAVA_TOOL_OPTIONS","JDK_JAVA_OPTIONS","_JAVA_OPTIONS")}
    reference=PARENT/f"build/r3-native/submission-counts-{target.replace('.','')}"
    api,=(reference/"mods").glob("fabric-api-*.jar")
    profile=PROFILES/PROFILE[target]
    profile_json=profile/(profile.name+".json")
    game=profile/(profile.name+".jar")
    manifest=read(profile_json)
    if manifest["mainClass"]!="net.fabricmc.loader.impl.launch.knot.KnotClient":
        raise ValueError("expected Fabric KnotClient")
    with zipfile.ZipFile(game) as archive:
        if json.loads(archive.read("version.json"))["id"]!=target:
            raise ValueError("wrong actual Minecraft client")
    libraries=profile.parent.parent/"libraries"
    cp=[path for lib in manifest["libraries"] if source.allowed(lib.get("rules"))
        if (path:=source.library_path(libraries,lib)) is not None]
    fixture=BUILD/target/"fixture"
    if prepare and not fixture.exists():
        shutil.copytree(reference/"saves/route-world",fixture,ignore=shutil.ignore_patterns("session.lock"))
    if not (fixture/"level.dat").exists():
        raise ValueError("prepare the identical isolated world first")
    files={key:pin(declared[key]["file"],declared[key]["sha256"]) for key in ("chat","atomlib")}
    for key,path in (("api",api),("client",game),("profile",profile_json),("java_release",JAVA.parent.parent/"release"),
                      ("launcher",LAUNCHER),("config",HERE/"fixture-config.json")):
        files[key]=pin(path)
    return {"target":target,"files":files,"sources":[pin(x) for x in SOURCES],"profile":str(profile),
            "atomchat_source":retained["atomchat_commit"],"atomlib_source":retained["atomlib_commit"],
            "ambient_java_options_sha256":hashlib.sha256(json.dumps(java_options,sort_keys=True).encode()).hexdigest(),
            "java":str(JAVA),"fixture":str(fixture),"fixture_sha256":source.fixture_digest(fixture),
            "framebuffer":[WIDTH,HEIGHT],"scale":SCALE,"fps_cap":FPS,"isolated_afk_option":AFK_OPTION,
            "classpath":[{"path":str(path),"size":path.stat().st_size,"mtime_ns":path.stat().st_mtime_ns} for path in cp]},cp


def build_probe(meta, cp):
    out=BUILD/meta["target"]/"probe"
    out.mkdir(parents=True, exist_ok=True)
    attempt=Path(tempfile.mkdtemp(prefix="compile-",dir=out))
    generated,classes=attempt/"source",attempt/"classes"
    generated.mkdir()
    classes.mkdir()
    files=meta["files"]
    cp=[*cp,*(Path(files[key]["path"]) for key in ("client","chat","atomlib","api"))]
    with zipfile.ZipFile(files["atomlib"]["path"]) as archive:
        for prefix in ("skija-shared-","types-"):
            member,=[name for name in archive.namelist()
                     if PurePosixPath(name).parent.as_posix()=="META-INF/jars"
                     and PurePosixPath(name).name.startswith(prefix)]
            path=out/PurePosixPath(member).name
            path.write_bytes(archive.read(member))
            cp.append(path)
    sources=[]
    for original in SOURCES:
        code=original.read_text(encoding="utf-8")
        if meta["target"]=="26.3":
            code=code.replace("com.mojang.blaze3d.textures.GpuTexture","com.mojang.renderpearl.api.textures.GpuTexture")
            code=code.replace("com.mojang.blaze3d.vulkan.VulkanCommandEncoder","com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder")
        path=generated/original.name
        path.write_text(code,encoding="utf-8")
        sources.append(path)
    args=attempt/"javac.args"
    args.write_text("\n".join(map(launcher().jvm_arg,["-proc:none","--release","25","-encoding","UTF-8",
                    "-cp",";".join(map(str,cp)),"-d",str(classes),*map(str,sources)])),encoding="utf-8")
    subprocess.run([str(JAVA.with_name("javac.exe")),"@"+str(args)],cwd=out,check=True)
    probe=out/"atomchat-vulkan-text-hud-timing.jar"
    with zipfile.ZipFile(probe,"w") as archive:
        def add(name,data):
            archive.writestr(zipfile.ZipInfo(name),data,compress_type=zipfile.ZIP_DEFLATED)
        add("fabric.mod.json",json.dumps({"schemaVersion":1,"id":"atomchat_vulkan_text_hud_timing","version":"1.0",
            "environment":"client","depends":{"minecraft":"="+meta["target"]},"mixins":["timing.mixins.json"]}))
        add("timing.mixins.json",json.dumps({"required":True,"package":"atomchatreplay.mixin","compatibilityLevel":"JAVA_25",
            "injectors":{"defaultRequire":1},"client":["TextHudTimingHooks$"+name for name in MIXINS]}))
        for clazz in sorted(classes.rglob("*.class")):
            add(clazz.relative_to(classes).as_posix(),clazz.read_bytes())
    return pin(probe)


def without_jfr(command,*args,**kwargs):
    args_file=Path(command[1].removeprefix("@")).resolve()
    run=Path(kwargs["cwd"]).resolve()
    if args_file.parent != run or not run.is_relative_to(BUILD.resolve()):
        raise ValueError("Refusing to change options outside the isolated timing run")
    options=run/"options.txt"
    existing=[line for line in options.read_text(encoding="utf-8").splitlines()
              if not line.startswith("inactivityFpsLimit:")]
    options.write_text("\n".join([*existing, AFK_OPTION, ""]),encoding="utf-8")
    lines=args_file.read_text(encoding="utf-8").splitlines()
    trimmed=[line for line in lines if not line.startswith('"-XX:StartFlightRecording=')]
    if len(trimmed)!=len(lines)-1:
        raise ValueError("expected one parent replay JFR option")
    args_file.write_text("\n".join(trimmed),encoding="utf-8")
    return subprocess.run(command,*args,**kwargs)


def execute(meta, probe, output, enabled, launch):
    source=launcher()
    original=source.args_for
    flag=f"-D{PROPERTY}={str(enabled).lower()}"
    def args_for(manifest,scope,values):
        args=list(original(manifest,scope,values))
        if scope=="jvm":
            if any(argument=="-D"+PROPERTY or argument.startswith(f"-D{PROPERTY}=") for argument in args):
                raise ValueError("profile already controls retained HUD mode")
            args.extend([flag,"-Datomchat.experimental.vulkanShortcutRegion=false","-Datomchat.experimental.vulkanRetainedShortcutInk=false",
              f"-Datomchat.timing.hud.width={WIDTH}",f"-Datomchat.timing.hud.height={HEIGHT}",f"-Datomchat.timing.hud.scale={SCALE}"])
        return args
    source.args_for=args_for
    source.subprocess=SimpleNamespace(run=without_jfr,STDOUT=subprocess.STDOUT,
         CREATE_NO_WINDOW=subprocess.CREATE_NO_WINDOW,TimeoutExpired=subprocess.TimeoutExpired)
    name="on" if enabled else "off"
    files=meta["files"]
    sys.argv=[str(LAUNCHER),name,"--profile",meta["profile"],"--java",meta["java"],
              "--chat",files["chat"]["path"],"--library",files["atomlib"]["path"],"--extra-mod",files["api"]["path"],
              "--probe",probe["path"],"--fixture",meta["fixture"],"--config",files["config"]["path"],
              "--backend","vulkan","--width",str(WIDTH),"--height",str(HEIGHT),"--scale",str(SCALE),
              "--fps-limit",str(FPS),"--out",str(output),"--timeout","120","--expect-marker",MARKER]
    if not launch:
        sys.argv.append("--validate-only")
    source.main()
    return name


def inspect(path, enabled, meta, probe, early_reject):
    log=(path/"launcher.log").read_text(encoding="utf-8",errors="replace")
    device,=re.findall(r"ATOMCHAT_VK_TEXT_HUD_DEVICE ([^\r\n]+)",log)
    done,=re.findall(rf"{MARKER} enabled=(\w+) arrivals=(\d+) frames=(\d+)",log)
    if not device.lower().startswith("vulkan ") or not device.endswith(f"{WIDTH}x{HEIGHT} scale={SCALE}"):
        raise ValueError("unexpected real device or viewport")
    if done[:2]!=(str(enabled).lower(),"4"):
        raise ValueError("wrong native switch or arrival count")
    for file in (meta["files"]["chat"],meta["files"]["atomlib"],meta["files"]["api"],probe):
        pin(path/"mods"/Path(file["path"]).name,file["sha256"])
    runtime=read(path/"run.json")
    if (runtime["fixture_sha256"],runtime["requested_backend"],runtime["debug"],runtime["gpu_timestamps"])!=(
            meta["fixture_sha256"],"vulkan",False,False):
        raise ValueError("runtime inputs changed")
    config=read(path/"config/atomchat/atomchat-client.json")
    if not (config["animationEnabled"] and config["messageEntryAnimation"] and not config["chatHudTimedExit"]
            and config["chatHudMaxMessages"]==5 and not config["debug"]):
        raise ValueError("unexpected HUD animation or diagnostics configuration")
    options=(path/"options.txt").read_text(encoding="utf-8").splitlines()
    if [line for line in options if line.startswith("inactivityFpsLimit:")] != [AFK_OPTION]:
        raise ValueError("The isolated AFK limiter changed")
    argv=(path/"launch.args").read_text(encoding="utf-8").splitlines()
    flag=f'"-D{PROPERTY}={str(enabled).lower()}"'
    if [arg for arg in argv if arg.startswith(f'"-D{PROPERTY}')]!=[flag] or any(
            arg.startswith('"-XX:StartFlightRecording=') for arg in argv):
        raise ValueError("unexpected actual switch or JFR")
    common="\n".join("<retained-flag>" if arg==flag else arg.replace(path.resolve().as_posix(),"<run>") for arg in argv)
    with (path/"vulkan-text-hud-frames.csv").open(encoding="utf-8",newline="") as source:
        rows=[{key:int(value) for key,value in row.items()} for row in csv.DictReader(source)]
    if len(rows)!=int(done[2]):
        raise ValueError("native and CSV frame receipts differ")
    return {"device":device,"runtime":runtime,"normalized_arguments_sha256":hashlib.sha256(common.encode()).hexdigest(),
            **profile_frames(rows,enabled,early_reject=early_reject)}


def main():
    global BASE, BUILD
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--target",choices=PROFILE,required=True)
    parser.add_argument("--tag",default="preflight")
    parser.add_argument("--reverse",action="store_true")
    parser.add_argument("--reservation-gate-handoff",type=Path,
                        help="verify early rejection with separately pinned candidate artifacts")
    mode=parser.add_mutually_exclusive_group()
    mode.add_argument("--prepare",action="store_true",help="stage inputs and compile without starting a game")
    mode.add_argument("--launch",action="store_true",help="run only in a coordinated GPU slot")
    args=parser.parse_args()
    early_reject=args.reservation_gate_handoff is not None
    if early_reject:
        BASE=args.reservation_gate_handoff.resolve(strict=True)
        BUILD=ROOT/"build/r3-vulkan-retained-text-hud-reservation-gate"
    if not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9-]*",args.tag):
        parser.error("use an ASCII tag")
    for key in ("JAVA_TOOL_OPTIONS","JDK_JAVA_OPTIONS","_JAVA_OPTIONS"):
        ambient=os.environ.get(key,"")
        if PROPERTY in ambient or "StartFlightRecording" in ambient:
            parser.error(f"{key} overrides timing inputs")
    receipt=BUILD/args.target/"input.json"
    meta,cp=inputs(args.target,args.prepare)
    if args.prepare and not receipt.exists():
        probe=build_probe(meta,cp)
        receipt.write_text(json.dumps({"inputs":meta,"probe":probe},indent=2)+"\n",encoding="utf-8")
    fixed=read(receipt)
    if fixed["inputs"]!=meta or pin(fixed["probe"]["path"])!=fixed["probe"]:
        raise ValueError("Prepared inputs changed")
    order=(True,False) if args.reverse else (False,True)
    output=BUILD/args.target/"runs"/args.tag
    results={}
    for enabled in order:
        name=execute(meta,fixed["probe"],output,enabled,args.launch)
        if args.launch:
            results[name]=inspect(output/name,enabled,meta,fixed["probe"],early_reject)
    if not args.launch:
        print(f"{args.target} off and on preflight passed; shared probe {fixed['probe']['sha256']}")
        print(receipt)
        return
    for field in ("device","runtime","normalized_arguments_sha256"):
        if results["off"][field]!=results["on"][field]:
            raise ValueError(f"paired runs changed {field}")
    changes={}
    for scope,stats in results["off"]["p95"].items():
        changes[scope]={key:round(100*(old["p95_ms"]-results["on"]["p95"][scope][key]["p95_ms"])/old["p95_ms"],2)
                        for key,old in stats.items() if old["p95_ms"] and key in results["on"]["p95"][scope]}
    (output/"pair.json").write_text(json.dumps({"order":["on" if x else "off" for x in order],
        "prepared_inputs":fixed,"arms":results,"p95_reduction_pct":changes},indent=2)+"\n",encoding="utf-8")


if __name__=="__main__":
    main()
