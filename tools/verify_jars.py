"""产物级断言：绿灯只证明零件接上了，这些断言看的是 **jar 里面**。

单测跑的是类路径，构建闸盯的是源码目录与 AP 输出 —— 两者都拦不住「打包这一步
少塞了一个嵌套 jar」或者「重定位只做了一半」。这些断言补的就是那一格：

  1. 内嵌的 FlatLaf 是**重定位后**的那一份（而且确实内嵌了）；
  2. 我们自己的类不再引用公共包 `com.formdev.flatlaf`（重定位的全部意义在这里）；
  3. 内嵌那份带着 JarJar 要求的 `Automatic-Module-Name`；
  4. Skija 共享库和指定平台的一个原生包都已内嵌；禁止混入其他系统的原生包。

用法：
    python3 tools/verify_jars.py --platform windows-x64 platforms/1.21.1-fabric
    python3 tools/verify_jars.py --platform linux-x64 platforms/1.21.1-fabric

取件规则与 CI 里那一步完全一致（不要 `-sources`、不要 `-slim`），并且**必须恰好一个**：
产物名有歧义时宁可红，也不要挑一个自己觉得对的。
（CI 是干净检出，不会有多余产物；本机反复构建会在 `build/libs` 里堆下旧版本号的 jar，
先清掉再跑 —— 这条规则是有意严格的。）
"""
import argparse
import io
import json
import struct
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
NESTED_PREFIXES = ("META-INF/jars/", "META-INF/jarjar/")
SHADED = "com/atom/chat/shaded/flatlaf/"
PLAIN = b"com/formdev/flatlaf"
MODULE_NAME = "Automatic-Module-Name: com.atom.chat.shaded.flatlaf"
PLATFORMS = ("windows-x64", "windows-arm64", "linux-x64")

failures = []


def properties(text):
    return dict(line.split('=', 1) for line in text.splitlines()
                if '=' in line and not line.startswith(('#', '!')))


def jar_version(jar, artifact):
    name = f'META-INF/maven/io.github.humbleui/{artifact}/pom.properties'
    return properties(jar.read(name).decode('utf-8')).get('version') if name in jar.namelist() else None


def check(name, ok, detail=""):
    print(f"[{'ok' if ok else 'FAIL'}] {name}{(' -- ' + detail) if detail else ''}")
    if not ok:
        failures.append(name)


def find_jar(project, platform):
    build = "build" if platform == "windows-x64" else "build/" + platform
    libs = ROOT / project / build / "libs"
    jars = [p for p in sorted(libs.glob("*.jar"))
            if "sources" not in p.name and "-slim" not in p.name]
    return jars


def verify(project, platform="windows-x64"):
    print(f"\n=== {project} ===")
    candidate = Path(project)
    jars = [candidate] if candidate.suffix == ".jar" and candidate.is_file() else find_jar(project, platform)
    if len(jars) != 1:
        check(f"{project}: 恰好一个发布 jar", False,
              f"找到 {len(jars)} 个: {[p.name for p in jars]}")
        return
    jar_path = jars[0]
    check(f"{project}: 恰好一个发布 jar", True,
          f"{jar_path.name} ({jar_path.stat().st_size} bytes)")

    check(f"{project}: 文件名与平台一致",
          jar_path.stem.endswith("-" + platform), jar_path.name)

    with zipfile.ZipFile(jar_path) as jar:
        names = jar.namelist()
        nested = [n for n in names if n.startswith(NESTED_PREFIXES) and n.endswith(".jar")]
        flatlaf_nested = [n for n in nested if "flatlaf" in n.lower()]
        check(f"{project}: 重定位后的 FlatLaf 已内嵌", bool(flatlaf_nested),
              ", ".join(flatlaf_nested) or f"内嵌的有: {nested}")

        jarjar = any(n.startswith("META-INF/jarjar/") for n in nested)
        registered_nested = set()
        if jarjar:
            metadata_path = "META-INF/jarjar/metadata.json"
            try:
                metadata = json.loads(jar.read(metadata_path))
                if not isinstance(metadata, dict) or not isinstance(metadata.get("jars"), list):
                    raise ValueError("invalid JarJar metadata structure")
                registered_nested = {
                    item["path"] for item in metadata.get("jars", [])
                    if isinstance(item, dict) and isinstance(item.get("path"), str)
                }
                check(f"{project}: JarJar metadata is valid", True)
            except (KeyError, json.JSONDecodeError, TypeError, ValueError):
                registered_nested = set()
                check(f"{project}: JarJar metadata is valid", False, metadata_path)
        else:
            try:
                metadata = json.loads(jar.read('fabric.mod.json'))
                registered_nested = {item['file'] for item in metadata.get('jars', [])
                                     if isinstance(item, dict) and isinstance(item.get('file'), str)}
                check(f"{project}: Fabric nested-jar metadata is valid", True)
            except (KeyError, json.JSONDecodeError, TypeError, AttributeError):
                check(f"{project}: Fabric nested-jar metadata is valid", False)

        for want in ("skija-shared", "skija-" + platform):
            matches = [n for n in nested if want in n]
            registered_matches = [n for n in matches if n in registered_nested]
            check(f"{project}: 内嵌并登记 {want}", len(registered_matches) == 1,
                  ", ".join(matches) or f"内嵌的有: {nested}")

        types_nested = [n for n in nested
                        if Path(n).name.startswith("types-") and n in registered_nested]
        has_types = False
        for nested_name in types_nested:
            with zipfile.ZipFile(io.BytesIO(jar.read(nested_name))) as types_jar:
                has_types |= "io/github/humbleui/types/Rect.class" in types_jar.namelist()
        check(f"{project}: 内嵌 HumbleUI types", has_types, ", ".join(types_nested))

        native_jars = [n for n in nested if "skija-" in n and "skija-shared" not in n]
        native_ok = (len(native_jars) == 1
                     and ("skija-" + platform) in native_jars[0]
                     and native_jars[0] in registered_nested)
        check(f"{project}: 指定平台原生包唯一且已登记", native_ok,
              f"嵌套: {', '.join(native_jars)}; 已登记: {', '.join(sorted(registered_nested))}")
        if len(native_jars) == 1 and native_jars[0] in registered_nested:
            shared_jars = [n for n in registered_nested if Path(n).name.startswith('skija-shared-')]
            shared_version = Path(shared_jars[0]).stem.removeprefix('skija-shared-') if len(shared_jars) == 1 else None
            native_version = Path(native_jars[0]).stem.removeprefix('skija-' + platform + '-')
            check(f"{project}: Skija 版本一致", shared_version == native_version,
                  f"shared={shared_version}, native={native_version}")
            expected_version = properties((ROOT / 'gradle.properties').read_text(encoding='utf-8'))['skija_version']
            shared_metadata_version = None
            if len(shared_jars) == 1 and shared_jars[0] in names:
                with zipfile.ZipFile(io.BytesIO(jar.read(shared_jars[0]))) as shared_jar:
                    shared_metadata_version = jar_version(shared_jar, 'skija-shared')
            with zipfile.ZipFile(io.BytesIO(jar.read(native_jars[0]))) as native_jar:
                resource = 'io/github/humbleui/skija/' + platform.replace('-', '/') + '/'
                version_resource = resource + 'skija.version'
                embedded_version = (native_jar.read(version_resource).decode('utf-8').strip()
                                    if version_resource in native_jar.namelist() else None)
                check(f"{project}: Skija 版本符合配置",
                      all(v == expected_version for v in (shared_version, native_version,
                          shared_metadata_version, jar_version(native_jar, 'skija-' + platform), embedded_version)),
                      f"expected={expected_version}, shared={shared_metadata_version}, native={embedded_version}")
                extension = ".dll" if platform.startswith("windows-") else ".so"
                library_path = resource + ('skija.dll' if platform.startswith('windows-') else 'libskija.so')
                check(f"{project}: 原生包含 {extension} 库",
                      library_path in native_jar.namelist())
                if platform == 'linux-x64' and library_path in native_jar.namelist():
                    content = native_jar.read(library_path)
                    elf_ok = (len(content) >= 20 and content[:6] == b'\x7fELF\x02\x01'
                              and struct.unpack_from('<H', content, 18)[0] == 62)
                    check(f"{project}: ELF 架构", elf_ok, library_path)
                if platform.startswith('windows-'):
                    dlls = [n for n in native_jar.namelist() if n.endswith('.dll')]
                    for dll in dlls:
                        content = native_jar.read(dll)
                        machine = None
                        if len(content) >= 64 and content[:2] == b'MZ':
                            offset = struct.unpack_from('<I', content, 0x3c)[0]
                            if offset + 6 <= len(content) and content[offset:offset + 4] == b'PE\0\0':
                                machine = struct.unpack_from('<H', content, offset + 4)[0]
                        expected = 0xAA64 if platform == 'windows-arm64' else 0x8664
                        check(f"{project}: PE 架构", machine == expected,
                              f"{dll}: {machine}, expected={expected}")

        # 我们自己的类不许再提公共包 —— 重定位就是为了不再引用它。
        own = [n for n in names if n.endswith(".class") and not n.startswith(NESTED_PREFIXES)]
        hits = [n for n in own if PLAIN in jar.read(n)]
        check(f"{project}: 自己的类不再引用 com.formdev.flatlaf", not hits,
              f"{len(hits)} 处: {hits[:5]}")

        if flatlaf_nested:
            with zipfile.ZipFile(io.BytesIO(jar.read(flatlaf_nested[0]))) as inner_jar:
                inner = inner_jar.namelist()
                check(f"{project}: 内嵌那份装着重定位后的类",
                      f"{SHADED}FlatLightLaf.class" in inner)
                check(f"{project}: 内嵌那份不含公共包",
                      not any(n.startswith("com/formdev/flatlaf") for n in inner))
                manifest = inner_jar.read("META-INF/MANIFEST.MF").decode("utf-8", "replace")
                check(f"{project}: 内嵌那份声明了 Automatic-Module-Name",
                      MODULE_NAME in manifest)


def verify_consumer(project, lock_path=ROOT / "versions/atomlib.json"):
    """The consumer owns the file picker; AtomLib owns the UI runtime."""
    candidate = Path(project)
    jars = ([candidate] if candidate.suffix == '.jar' and candidate.is_file() else
            [p for p in sorted((ROOT / project / 'build/atomlib-consumer/libs').glob('*.jar'))
             if 'sources' not in p.name and '-slim' not in p.name])
    check(f'{project}: exactly one AtomLib consumer jar', len(jars) == 1, str(jars))
    if len(jars) != 1:
        return
    path = jars[0]
    check(f'{project}: architecture-independent name', not any(path.stem.endswith('-'+p) for p in PLATFORMS), path.name)
    lock = json.loads(lock_path.read_text(encoding='utf-8'))
    required = lock['version']
    # 依赖范围串直接取自锁，不在校验器里另立一套字面量。
    # 【为什么这条断言非有不可】Forge 的 mods.toml 曾写 versionRange=""，看着像
    # 「任意版本」，实际被 Maven 的 VersionRange 解析成「没有任何版本可满足」，
    # 任何版本的 AtomLib 都匹配不上。校验器当时也在期待那个空串，于是它一路绿到发布。
    # 现在只认锁里的值，并且它必须非空 —— 空串就是那个 bug 的形状。
    expected_range = lock['compatibility_range']
    check(f'{project}: lock declares a dependency range', bool(str(expected_range).strip()), repr(expected_range))
    classes, all_names, flatlaf, bad = set(), set(), [], []

    def scan(raw, location, depth=0):
        if depth > 8:
            bad.append(f'nested depth: {location}')
            return
        with zipfile.ZipFile(io.BytesIO(raw)) as archive:
            names = archive.namelist()
            if len(names) != len(set(names)):
                bad.append(f'duplicate ZIP entries: {location}')
            for info in archive.infolist():
                name = info.filename
                if info.is_dir():
                    continue
                data = archive.read(info)
                all_names.add(name)
                if name.startswith(('io/github/humbleui/skija/', 'io/github/humbleui/types/', 'org/lwjgl/', 'com/atom/lib/')):
                    bad.append(f'UI runtime payload: {location}!{name}')
                if name.endswith('.jar'):
                    if Path(name).name.lower().startswith(('atomlib-', 'skija-', 'types-', 'lwjgl-')):
                        bad.append(f'embedded UI dependency: {location}!{name}')
                    scan(data, location+'!'+name, depth+1)
                elif name.endswith('.class') and not name.endswith('module-info.class'):
                    if name in classes:
                        bad.append(f'duplicate class: {name}')
                    classes.add(name)
                    if depth == 0 and PLAIN in data:
                        bad.append(f'unrelocated FlatLaf reference: {name}')
                    if name == SHADED+'FlatLightLaf.class':
                        manifest = archive.read('META-INF/MANIFEST.MF').decode('utf-8','replace')
                        flatlaf.append(MODULE_NAME in manifest and not any(n.startswith('com/formdev/flatlaf/') for n in names))
                elif name.lower().endswith(('.dll','.so','.dylib')):
                    picker_dll = depth == 0 and name == 'win32-x86-64/atomchat-nfde.dll'
                    if picker_dll:
                        pe_offset = int.from_bytes(data[60:64], 'little')
                        if (not data.startswith(b'MZ') or data[pe_offset:pe_offset+6] != b'PE\x00\x00\x64\x86'
                                or 'META-INF/licenses/NFDe.txt' not in names):
                            bad.append(f'invalid Windows picker native: {location}!{name}')
                    elif (not name.startswith(SHADED+'natives/') or 'skija' in name.lower() or 'yoga' in name.lower()):
                        bad.append(f'foreign native: {location}!{name}')

    try:
        scan(path.read_bytes(), str(path))
        check(f'{project}: no duplicated UI Java/native payload', not bad, '; '.join(bad[:12]))
        check(f'{project}: private relocated FlatLaf retained', len(flatlaf) == 1 and all(flatlaf))
        with zipfile.ZipFile(path) as archive:
            names = archive.namelist()
            nested = {n for n in names if n.startswith(NESTED_PREFIXES) and n.endswith('.jar')}
            if 'fabric.mod.json' in names:
                meta = json.loads(archive.read('fabric.mod.json'))
                registered = {j['file'] for j in meta.get('jars', [])}
                upper = expected_range[1:-1].split(',')[1]
                fabric_range = f'>={required}' + (f' <{upper}' if upper else '')
                valid = (meta.get('environment') == '*' and
                         meta.get('suggests', {}).get('atomlib') == fabric_range and
                         meta.get('custom', {}).get('atomlib:client-required') == fabric_range and
                         'atomlib' not in meta.get('depends', {}) and
                         'com/atom/chat/compat/AtomLibDependencyCheck.class' in names and
                         b'AtomLibDependencyCheck' in archive.read('com/atom/chat/AtomChatClient.class'))
            else:
                import tomllib
                metadata = json.loads(archive.read('META-INF/jarjar/metadata.json'))
                registered = {j['path'] for j in metadata.get('jars', [])}
                neo = 'META-INF/neoforge.mods.toml' in names
                meta = tomllib.loads(archive.read('META-INF/neoforge.mods.toml' if neo else 'META-INF/mods.toml').decode('utf-8'))
                deps = [d for d in meta.get('dependencies', {}).get('atomchat', []) if d.get('modId') == 'atomlib']
                # Forge 与 NeoForge 同一个期望值：范围串的语义由 Maven 的 VersionRange
                # 决定，加载器之间没有差别（空串对两端都是「一个都不匹配」）。
                valid = (len(deps) == 1 and deps[0].get('side') == 'CLIENT' and
                         deps[0].get('versionRange') == expected_range and
                         (deps[0].get('type') == 'required' if neo else deps[0].get('mandatory') is True))
            check(f'{project}: all nested jars registered', registered == nested)
            check(f'{project}: client-scoped AtomLib dependency', valid)
            identity = properties(archive.read('atomchat-atomlib.properties').decode('utf-8'))
            check(f'{project}: compiled AtomLib input agrees with lock', identity.get('version') == required)
            if 'fabric.mod.json' in names:
                check(f'{project}: Fabric bootstrap range agrees with metadata', identity.get('fabricRange') == fabric_range)
    except (OSError, ValueError, KeyError, TypeError, zipfile.BadZipFile) as error:
        check(f'{project}: valid consumer archive', False, str(error))


def main(argv):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--platform', choices=PLATFORMS, default='windows-x64')
    parser.add_argument('--profile', choices=['legacy', 'atomlib-consumer'], default='legacy')
    parser.add_argument('--lock', type=Path, default=ROOT / 'versions/atomlib.json')
    parser.add_argument('projects', nargs='+')
    args = parser.parse_args(argv[1:])
    failures.clear()
    for project in args.projects:
        if args.profile == 'atomlib-consumer':
            verify_consumer(project, args.lock)
        else:
            verify(project, args.platform)
    print()
    if failures:
        print(f"产物断言未通过：{len(failures)} 条")
        for name in failures:
            print(f"  x {name}")
        return 1
    print("产物断言全部通过。")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
