"""Publish installable JARs from GitHub Releases to the two CurseForge projects."""
import argparse
from dataclasses import dataclass
from hashlib import file_digest
import json
import os
from pathlib import Path
import re
import subprocess
import sys
from tempfile import TemporaryDirectory
from time import monotonic, sleep
import tomllib
from urllib.error import HTTPError
from urllib.parse import quote
from urllib.request import Request, urlopen
from zipfile import ZipFile

PROJECTS = {
    "atomlib": ("NoWordz/AtomLib-Mod", 1790947),
    "atomchat": ("NoWordz/AtomChat-Mod", 1681271),
}
REQUIRED_PROJECTS = {"atomlib": 1790947, "fabric-api": 306612}
AUTHOR_API = "https://minecraft.curseforge.com/api"
PUBLIC_SITE = "https://www.curseforge.com"
PUBLIC_API = f"{PUBLIC_SITE}/api/v1/mods"
TARGETS = Path(__file__).resolve().parents[1] / "versions" / "targets.json"
TAG = re.compile(r"v\d+\.\d+\.\d+(?:-[\w.]+(?:-[\w.]+)*)?", re.ASCII)


@dataclass(frozen=True)
class Asset:
    mod: str
    tag: str
    name: str
    loader: str
    minecraft: str
    digest: str | None

    @property
    def target(self):
        return f"{self.minecraft}-{self.loader.lower()}"


def select_assets(mod, tag, assets, target="all"):
    pattern = re.compile(
        rf"{mod}-(?P<loader>Fabric|NeoForge|Forge)-(?P<minecraft>\d+\.\d+(?:\.\d+)?)-"
        rf"{re.escape(tag)}\.jar", re.IGNORECASE
    )
    found = {}
    for item in assets:
        match = pattern.fullmatch(item["name"])
        if not match:
            continue
        loader = next(name for name in ("Fabric", "NeoForge", "Forge")
                      if name.lower() == match["loader"].lower())
        asset = Asset(mod, tag, item["name"], loader, match["minecraft"], item.get("digest"))
        if target != "all" and asset.target != target:
            continue
        if asset.target in found:
            raise ValueError(f"{mod} {tag} has multiple installers for {asset.target}")
        found[asset.target] = asset
    if not found:
        raise ValueError(f"No installable {mod} {tag} JARs for {target}")
    return [found[key] for key in sorted(found)]


def store_changelog(body):
    # Supplemental releases repeat the bilingual layout under a new heading.
    sections = re.split(r"(?m)^##\s+", body.replace("\r\n", "\n"))
    english = []
    for section in sections:
        pair = re.split(r"(?m)^-{3,}[ \t]*$", section, maxsplit=1)
        if len(pair) == 2 and pair[1].strip():
            english.append(pair[1].strip())
    return "\n\n".join(english) or body.strip()


def metadata(asset, path, changelog):
    with ZipFile(path) as jar:
        if asset.loader == "Fabric":
            descriptor = json.loads(jar.read("fabric.mod.json"))
            mod = descriptor
            dependencies = descriptor.get("depends", {})
            required = set(dependencies)
            if "atomlib:client-required" in descriptor.get("custom", {}):
                required.add("atomlib")
            if descriptor.get("environment") == "server":
                raise ValueError(f"{asset.name} is a server-only JAR")
            minecraft = dependencies.get("minecraft", "")
        else:
            filename = "neoforge.mods.toml" if asset.loader == "NeoForge" else "mods.toml"
            descriptor = tomllib.loads(jar.read(f"META-INF/{filename}").decode("utf-8"))
            mod = next((entry for entry in descriptor["mods"] if entry["modId"] == asset.mod), {})
            dependencies = {entry["modId"]: entry
                            for entry in descriptor.get("dependencies", {}).get(asset.mod, [])}
            if asset.loader.lower() not in dependencies:
                raise ValueError(f"{asset.name} does not declare {asset.loader}")
            required = {name for name, entry in dependencies.items()
                        if entry.get("mandatory") is True or entry.get("type") == "required"}
            minecraft = dependencies.get("minecraft", {}).get("versionRange", "")
        if mod.get("id", mod.get("modId")) != asset.mod or mod.get("version") != asset.tag[1:]:
            raise ValueError(f"JAR project/version does not match {asset.name}")
        if not any(v == asset.minecraft for v in re.findall(r"\d+(?:\.\d+)+", str(minecraft))):
            raise ValueError(f"JAR Minecraft version does not match {asset.name}")

    versions = [asset.minecraft, asset.loader, "Client"]
    if asset.mod == "atomchat" and (asset.loader != "Fabric" or descriptor.get("environment") != "client"):
        versions.append("Server")
    relations = [{"slug": slug, "projectID": project, "type": "requiredDependency"}
                 for slug, project in REQUIRED_PROJECTS.items() if slug in required]
    return {
        "displayName": f"{asset.loader}-{asset.tag}",
        "releaseType": "release",
        "gameVersionNames": versions,
        "relations": {"projects": relations},
        "changelog": changelog,
        "changelogType": "markdown",
    }


def version_ids(names, types, versions):
    categories = {item["id"]: item["slug"] for item in types}
    minecraft, _, *environment = names
    minecraft_type = "minecraft-" + "-".join(minecraft.split(".")[:2])
    slugs = [minecraft_type, "modloader", *("environment" for _ in environment)]
    ids = []
    for name, slug in zip(names, slugs, strict=True):
        matches = [item["id"] for item in versions
                   if item["name"] == name and categories.get(item["gameVersionTypeID"]) == slug]
        if len(matches) != 1:
            raise ValueError(f"CurseForge version category {slug!r} has no unique match for {name!r}")
        ids.append(matches[0])
    return ids


def github_jar(repo, tag, name, path):
    url = f"https://github.com/{repo}/releases/download/{quote(tag)}/{quote(name)}"
    subprocess.run(["curl", "--fail", "--silent", "--show-error", "--location",
                    "--retry", "2", "--max-time", "75", "--retry-max-time", "150",
                    "--output", str(path), url], check=True)


def checked_digest(path, expected):
    with path.open("rb") as stream:
        digest = file_digest(stream, "sha256").hexdigest()
    if digest != expected:
        raise ValueError(f"Checksum mismatch for {path.name}")
    return digest


def staged_atomlib(args, directory, expected):
    tag = args.atomlib
    draft_repo = PROJECTS["atomchat"][0]
    release = json.loads(subprocess.check_output([
        "gh", "api", f"repos/{draft_repo}/releases/{args.atomlib_draft_id}",
    ], encoding="utf-8"))
    if not release["draft"] or release["tag_name"] != f"atomlib-{tag}-curseforge-staging":
        raise ValueError("The selected draft is not the staged AtomLib release input")
    bundle_name = f"atomlib-{tag[1:]}-curseforge-transfer.zip"
    if len(release["assets"]) != 1 or release["assets"][0]["name"] != bundle_name:
        raise ValueError("Expected one verified AtomLib transfer archive in the draft")
    bundle = release["assets"][0]
    if bundle.get("digest") != f"sha256:{args.atomlib_draft_sha256}":
        raise ValueError("The draft archive does not match the verified AtomLib transfer")
    source = directory / bundle_name
    with source.open("wb") as destination:
        subprocess.run(["gh", "api", f"repos/{draft_repo}/releases/assets/{bundle['id']}",
                        "--header", "Accept: application/octet-stream"], stdout=destination, check=True)
    checked_digest(source, args.atomlib_draft_sha256)
    patch = directory / "installers.patch"
    with ZipFile(source) as archive:
        if sorted(archive.namelist()) != ["catalog.json", "installers.patch"]:
            raise ValueError("Unexpected files in the AtomLib transfer archive")
        catalog = json.loads(archive.read("catalog.json"))
        patch.write_bytes(archive.read("installers.patch"))
    assets = select_assets("atomlib", tag, [{"name": name} for name in catalog])
    targets = {asset.target for asset in assets}
    required = expected | {"1.20.1-fabric"}
    if set(catalog) != {asset.name for asset in assets} or targets != required:
        raise ValueError(f"Staged AtomLib targets do not match the eight release targets: {sorted(targets)}")
    if args.target != "all" and args.target not in targets:
        raise ValueError(f"No staged AtomLib installer for {args.target}")

    repo = PROJECTS["atomlib"][0]
    bases = select_assets("atomlib", "v0.8.0", [{"name": item["baseName"]} for item in catalog.values()])
    base_by_target = {asset.target: asset.name for asset in bases}
    installers = directory / "atomlib"
    installers.mkdir()
    for asset in assets:
        item = catalog[asset.name]
        if item["baseName"] != base_by_target.get(asset.target):
            raise ValueError(f"Wrong baseline platform for {asset.name}")
        path = installers / asset.name
        github_jar(repo, "v0.8.0", item["baseName"], path)
        checked_digest(path, item["baseSha256"])
    subprocess.run(["git", "apply", "-p2", "--check", str(patch)], cwd=installers, check=True)
    subprocess.run(["git", "apply", "-p2", str(patch)], cwd=installers, check=True)
    changelog = store_changelog(release["body"])
    plans = []
    for asset in assets:
        path = installers / asset.name
        digest = checked_digest(path, catalog[asset.name]["sha256"])
        if args.target in ("all", asset.target):
            plans.append((asset, path, digest, metadata(asset, path, changelog)))
    return plans


def release_plans(args, directory):
    matrix = json.loads(TARGETS.read_text(encoding="utf-8"))
    expected = {key for key, row in matrix.items() if isinstance(row, dict) and row.get("buildable")}
    all_targets = expected
    if args.target != "all":
        expected = {args.target}
    plans = []
    for mod, (repo, _) in PROJECTS.items():
        tag = getattr(args, mod)
        if not tag:
            continue
        if not TAG.fullmatch(tag):
            raise ValueError(f"Invalid release tag: {tag!r}")
        if mod == "atomlib" and getattr(args, "atomlib_draft_id", None):
            plans.extend(staged_atomlib(args, directory, all_targets))
            continue
        release = json.loads(subprocess.check_output([
            "gh", "release", "view", tag, "--repo", repo, "--json", "assets,body,isDraft",
        ], encoding="utf-8"))
        if release["isDraft"]:
            raise ValueError(f"{repo} {tag} is a draft GitHub release")
        assets = select_assets(mod, tag, release["assets"], args.target)
        missing = expected - {asset.target for asset in assets}
        if missing:
            raise ValueError(f"{mod} {tag} is missing installable JARs for: {', '.join(sorted(missing))}")
        if any(not asset.digest for asset in assets):
            raise ValueError(f"{mod} {tag} has an attachment without a GitHub checksum")
        location = directory / mod
        location.mkdir()
        for asset in assets:
            path = location / asset.name
            github_jar(repo, tag, asset.name, path)
            with path.open("rb") as stream:
                digest = file_digest(stream, "sha256").hexdigest()
            if asset.digest != f"sha256:{digest}":
                raise ValueError(f"GitHub Release checksum mismatch for {asset.name}")
            payload = metadata(asset, path, store_changelog(release["body"]))
            plans.append((asset, path, digest, payload))

    library_targets = {asset.target for asset, *_ in plans if asset.mod == "atomlib"}
    if args.atomchat and args.atomlib:
        missing = {asset.target for asset, *_ in plans if asset.mod == "atomchat"} - library_targets
        if missing:
            raise ValueError(f"The selected AtomLib release has no JAR for: {', '.join(sorted(missing))}")
    return plans


def fetch_json(url, token=None):
    request = Request(url, headers={"User-Agent": "AtomChat-CurseForge-Publisher/1.0"})
    if token:
        request.add_unredirected_header("X-Api-Token", token)
    with urlopen(request, timeout=30) as response:
        return json.load(response)


def public_files(project):
    page = 0
    seen = 0
    while True:
        response = fetch_json(f"{PUBLIC_API}/{project}/files?pageIndex={page}&pageSize=50")
        records = response["data"]
        yield from records
        page += 1
        seen += len(records)
        if not records or seen >= response["pagination"]["totalCount"]:
            return


def check_public_file(project, path, digest, payload, record, *, check_bytes):
    if (record["fileName"] != path.name or record["displayName"] != payload["displayName"]
            or record["releaseType"] != 1
            or not set(payload["gameVersionNames"]).issubset(record["gameVersions"])):
        raise ValueError(f"CurseForge file {record['id']} has different metadata for {path.name}")
    relation_url = f"{PUBLIC_API}/{project}/files/{record['id']}/dependencies"
    relations = fetch_json(relation_url)["data"]
    required = {entry["id"] for entry in relations if entry["type"] == "RequiredDependency"}
    expected = {entry["projectID"] for entry in payload["relations"]["projects"]}
    if expected != required:
        raise ValueError(f"CurseForge file {record['id']} has different required dependencies for {path.name}")
    if check_bytes:
        url = f"{PUBLIC_API}/{project}/files/{record['id']}/download"
        with urlopen(url, timeout=60) as response:
            existing_digest = file_digest(response, "sha256").hexdigest()
        if digest != existing_digest:
            raise ValueError(f"CurseForge file {record['id']} has different bytes for {path.name}")


class UploadRejected(ValueError):
    """The server returned a client error before accepting the file."""


def upload(project, path, payload, token):
    # Keep the credential out of process arguments and restrict the POST to the author endpoint.
    curl_config = f"header = {json.dumps('X-Api-Token: ' + token)}\n"
    metadata_file = path.parent / "curseforge-metadata.json"
    metadata_file.write_text(json.dumps(payload, separators=(",", ":")), encoding="utf-8")
    result = subprocess.run([
        "curl", "--silent", "--show-error", "--max-time", "240",
        "--config", "-", "--write-out", "\n%{http_code}",
        "--form", f'metadata=<"{metadata_file}";type=application/json',
        "--form", f'file=@"{path}";type=application/java-archive',
        f"{AUTHOR_API}/projects/{project}/upload-file",
    ], input=curl_config, encoding="utf-8", capture_output=True, check=False)
    if result.returncode:
        raise ValueError(f"Upload result unknown for {path.name}. Check CurseForge before retrying (curl {result.returncode})")
    body, _, status = result.stdout.rpartition("\n")
    try:
        data = json.loads(body)
    except json.JSONDecodeError:
        data = {}
    if status not in {"200", "201"} or not isinstance(data, dict) or not isinstance(data.get("id"), int):
        error = data.get("errorMessage", "") if isinstance(data, dict) else ""
        message = f"CurseForge upload failed for {path.name} (HTTP {status}) {error}"
        if status.isdigit() and 400 <= int(status) < 500:
            raise UploadRejected(message.replace(token, "[redacted]"))
        raise ValueError((message + ". Check the upload status before retrying.").replace(token, "[redacted]"))
    return data["id"]


def report(message):
    print(message, flush=True)
    if summary := os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(summary, "a", encoding="utf-8") as output:
            print(message, file=output)


def file_link(asset, file_id):
    return f"[{asset.name}]({PUBLIC_SITE}/minecraft/mc-mods/{asset.mod}/files/{file_id})"


def save_receipt(receipt, submitted):
    if receipt:
        update = receipt.with_suffix(".tmp")
        update.write_text(json.dumps(submitted, indent=2) + "\n", encoding="utf-8")
        update.replace(receipt)


def publish(plans, token, wait_seconds, receipt):
    submitted = json.loads(receipt.read_text(encoding="utf-8")) if receipt and receipt.exists() else {}
    types = fetch_json(f"{AUTHOR_API}/game/version-types", token)
    versions = fetch_json(f"{AUTHOR_API}/game/versions", token)
    files = {}
    for mod in dict.fromkeys(asset.mod for asset, *_ in plans):
        _, project = PROJECTS[mod]
        files[mod] = {item["fileName"]: item for item in public_files(project)}

    pending = []
    prepared = []
    for asset, path, digest, payload in plans:
        _, project = PROJECTS[asset.mod]
        ids = version_ids(payload["gameVersionNames"], types, versions)
        key = f"{project}/{path.name}"
        if record := files[asset.mod].get(path.name):
            check_public_file(project, path, digest, payload, record, check_bytes=True)
            report(f"- Already public: {file_link(asset, record['id'])}")
        elif previous := submitted.get(key):
            if previous["sha256"] != digest:
                raise ValueError(f"GitHub asset changed after CurseForge submission: {path.name}")
            if previous["id"] is None:
                raise ValueError(f"The previous upload outcome for {path.name} is unknown. "
                                 "Check the CurseForge dashboard before resubmitting.")
            pending.append((asset, path, digest, payload, project, previous["id"]))
            report(f"- Previously submitted: {file_link(asset, previous['id'])}")
        else:
            body = {**payload, "gameVersions": ids}
            del body["gameVersionNames"]
            if not body["relations"]["projects"]:
                del body["relations"]
            prepared.append((asset, path, digest, payload, project, body))

    # release_plans follows PROJECTS order so dependencies are submitted ahead of consumers.
    for asset, path, digest, payload, project, body in prepared:
        key = f"{project}/{path.name}"
        submitted[key] = {"id": None, "sha256": digest}
        save_receipt(receipt, submitted)
        try:
            file_id = upload(project, path, body, token)
        except UploadRejected:
            del submitted[key]
            save_receipt(receipt, submitted)
            raise
        submitted[key]["id"] = file_id
        save_receipt(receipt, submitted)
        report(f"- Submitted: {file_link(asset, file_id)}")
        pending.append((asset, path, digest, payload, project, file_id))

    deadline = monotonic() + wait_seconds
    while pending:
        remaining = []
        for asset, path, digest, payload, project, file_id in pending:
            try:
                record = fetch_json(f"{PUBLIC_API}/{project}/files/{file_id}")["data"]
            except HTTPError as error:
                if error.code != 404:
                    raise
                record = None
            if record is None:
                remaining.append((asset, path, digest, payload, project, file_id))
            else:
                check_public_file(project, path, digest, payload, record, check_bytes=False)
                report(f"- Public and metadata verified: {file_link(asset, file_id)}")
        pending = remaining
        delay = min(15, deadline - monotonic())
        if not pending or delay <= 0:
            break
        sleep(delay)
    for asset, _, _, _, _, file_id in pending:
        report(f"- Awaiting public visibility: {file_link(asset, file_id)}")
    if pending:
        report("\nCheck the listed file IDs for approval. Re-run this same workflow run to recheck submissions.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--atomchat", default="", help="AtomChat GitHub Release tag")
    parser.add_argument("--atomlib", default="", help="AtomLib GitHub Release tag")
    parser.add_argument("--atomlib-draft-id", type=int, help="Private AtomLib staging draft in the AtomChat repository")
    parser.add_argument("--atomlib-draft-sha256", help="SHA-256 of the verified draft transfer archive")
    parser.add_argument("--target", default="all", help="all or a target such as 26.3-fabric")
    parser.add_argument("--dry-run", action="store_true")
    parser.add_argument("--receipt", type=Path, help="Location of previously submitted file IDs")
    parser.add_argument("--wait-seconds", type=int, default=180, help="Time to check public visibility")
    args = parser.parse_args()
    if not (args.atomchat or args.atomlib):
        parser.error("specify at least one release tag")
    if args.atomlib_draft_id is not None and (args.atomlib_draft_id <= 0 or not args.atomlib):
        parser.error("--atomlib-draft-id needs a positive ID and an AtomLib version tag")
    if args.atomlib_draft_id and not re.fullmatch("[a-f0-9]{64}", args.atomlib_draft_sha256 or ""):
        parser.error("--atomlib-draft-id needs --atomlib-draft-sha256 from the verified JARs")
    token = os.environ.get("CURSEFORGE_UPLOAD_TOKEN", "").strip()
    if not args.dry_run and not token:
        parser.error("CURSEFORGE_UPLOAD_TOKEN is required for publication")
    try:
        if not args.dry_run and args.receipt and not args.receipt.exists():
            args.receipt.write_text("{}\n", encoding="utf-8")
        with TemporaryDirectory(prefix="curseforge-") as directory:
            plans = release_plans(args, Path(directory))
            for asset, _, _, payload in plans:
                detail = {"display": payload["displayName"], "tags": payload["gameVersionNames"],
                          "required": [rel["slug"] for rel in payload["relations"]["projects"]]}
                report(f"- {asset.name}: {json.dumps(detail)}")
            if not args.dry_run:
                publish(plans, token, args.wait_seconds, args.receipt)
    except (ValueError, OSError, KeyError, subprocess.CalledProcessError) as error:
        print(f"CurseForge publication failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
