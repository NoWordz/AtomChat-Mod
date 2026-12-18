import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

import publish_curseforge as cf


class PublishCurseForgeTest(unittest.TestCase):
    def test_selects_release_jars_and_keeps_minecraft_targets_separate(self):
        names = [
            "AtomChat-Fabric-26.2-v1.0.0-Preview.jar",
            "atomchat-Fabric-1.21.1-v1.0.0-Preview.jar",
            "atomlib-Fabric-1.21.1-v0.8.0.jar",
            "AtomChat-Fabric-26.2-v1.0.0-Preview-sources.jar",
            "AtomChat-Fabric-26.2-server-candidate-v1.0.0-Preview.jar",
        ]
        selected = cf.select_assets("atomchat", "v1.0.0-Preview", [{"name": name} for name in names])
        self.assertEqual([item.target for item in selected], ["1.21.1-fabric", "26.2-fabric"])

    def test_rejects_two_installers_for_the_same_target(self):
        items = [{"name": "atomlib-Forge-1.20.1-v0.8.0.jar"},
                 {"name": "AtomLib-Forge-1.20.1-v0.8.0.jar"}]
        with self.assertRaisesRegex(ValueError, "1.20.1-forge"):
            cf.select_assets("atomlib", "v0.8.0", items)

    def test_preview_is_a_release_with_required_atomlib_and_fabric_api(self):
        asset, = cf.select_assets("atomchat", "v1.0.0-Preview", [
            {"name": "AtomChat-Fabric-26.3-v1.0.0-Preview.jar"}])
        with TemporaryDirectory() as directory:
            jar = Path(directory) / asset.name
            with ZipFile(jar, "w") as archive:
                archive.writestr("fabric.mod.json", json.dumps({
                    "id": "atomchat", "version": "1.0.0-Preview", "environment": "*",
                    "depends": {"fabricloader": ">=0.19.3", "minecraft": "=26.3", "fabric-api": "*"},
                    "suggests": {"atomlib": ">=0.8.0"},
                    "custom": {"atomlib:client-required": ">=0.8.0"},
                }))
            payload = cf.metadata(asset, jar, "Release notes")
        self.assertEqual(payload["displayName"], "Fabric-v1.0.0-Preview")
        self.assertEqual(payload["releaseType"], "release")
        self.assertEqual(payload["gameVersionNames"], ["26.3", "Fabric", "Client", "Server"])
        self.assertEqual(payload["relations"]["projects"], [
            {"slug": "atomlib", "projectID": 1790947, "type": "requiredDependency"},
            {"slug": "fabric-api", "projectID": 306612, "type": "requiredDependency"},
        ])

    def test_resolves_minecraft_versions_in_the_correct_category(self):
        types = [{"id": 615, "slug": "addons"}, {"id": 83806, "slug": "minecraft-26-1"},
                 {"id": 68441, "slug": "modloader"}, {"id": 75208, "slug": "environment"}]
        versions = [
            {"name": "26.1.2", "gameVersionTypeID": 615, "id": 16130},
            {"name": "26.1.2", "gameVersionTypeID": 83806, "id": 16082},
            {"name": "Fabric", "gameVersionTypeID": 68441, "id": 7499},
            {"name": "Client", "gameVersionTypeID": 75208, "id": 9638},
        ]
        self.assertEqual(cf.version_ids(["26.1.2", "Fabric", "Client"], types, versions),
                         [16082, 7499, 9638])
        with self.assertRaisesRegex(ValueError, "Server"):
            cf.version_ids(["26.1.2", "Fabric", "Client", "Server"], types, versions)

    def test_reuses_english_sections_of_a_supplemented_release(self):
        body = "## v0.8.0\n\n中文\n\n----\n\n**Added**\n\n- First change\n\n" \
               "## Fabric 补发\n\n中文\n\n----\n\n- Second change\n"
        self.assertEqual(cf.store_changelog(body), "**Added**\n\n- First change\n\n- Second change")

    def test_rejects_a_release_without_an_english_store_changelog(self):
        with self.assertRaisesRegex(ValueError, "English"):
            cf.store_changelog("## v1.2.3\n\n- 仅有中文说明")


    def test_retry_uses_the_receipt_for_an_upload_still_under_review(self):
        from unittest.mock import patch

        asset, = cf.select_assets("atomlib", "v0.8.0", [
            {"name": "AtomLib-Fabric-26.3-v0.8.0.jar"}])
        payload = {"displayName": "Fabric-v0.8.0", "gameVersionNames": ["26.3", "Fabric", "Client"],
                   "relations": {"projects": []}}
        with TemporaryDirectory() as directory:
            root = Path(directory)
            plan = [(asset, root / asset.name, "package-hash", payload)]
            receipt = root / "receipt.json"
            with (patch.object(cf, "fetch_json", side_effect=[[], [], {"data": None}] * 2),
                  patch.object(cf, "version_ids", return_value=[17045, 7499, 9638]),
                  patch.object(cf, "public_files", return_value=[]),
                  patch.object(cf, "upload", return_value=12000) as send,
                  patch.object(cf, "report")):
                cf.publish(plan, "fake-token", 0, receipt)
                cf.publish(plan, "fake-token", 0, receipt)
            self.assertEqual(send.call_count, 1)
            self.assertNotIn("relations", send.call_args.args[2])
            self.assertIn("12000", receipt.read_text(encoding="utf-8"))
    def test_missing_platform_stops_before_any_jar_download(self):
        from types import SimpleNamespace
        from unittest.mock import patch

        release = {"isDraft": False, "assets": [
            {"name": "AtomChat-Fabric-26.3-v1.0.0-Preview.jar", "digest": "sha256:example"}]}
        args = SimpleNamespace(atomlib="", atomchat="v1.0.0-Preview", target="all")
        with (TemporaryDirectory() as directory,
              patch.object(cf.subprocess, "check_output", return_value=json.dumps(release)),
              patch.object(cf.subprocess, "run") as download):
            with self.assertRaisesRegex(ValueError, "1.20.1-fabric"):
                cf.release_plans(args, Path(directory))
            download.assert_not_called()

    def test_public_files_reads_next_page(self):
        from unittest.mock import patch

        records = [{"id": number} for number in range(51)]
        with patch.object(cf, "fetch_json", side_effect=[
            {"data": records[:50], "pagination": {"totalCount": 51}},
            {"data": records[50:], "pagination": {"totalCount": 51}},
        ]) as fetch:
            self.assertEqual(list(cf.public_files(1790947)), records)
            self.assertIn("pageIndex=1", fetch.call_args.args[0])

    def test_modrinth_retry_checks_all_version_metadata(self):
        from hashlib import sha512
        from unittest.mock import patch

        asset, = cf.select_assets("atomchat", "v1.0.0", [
            {"name": "atomchat-Fabric-1.21.1-v1.0.0.jar"}])
        with TemporaryDirectory() as directory:
            root = Path(directory)
            jar = root / asset.name
            with ZipFile(jar, "w") as archive:
                archive.writestr("fabric.mod.json", json.dumps({"environment": "*"}))
            payload = {
                "project_id": "project", "name": "Fabric-v1.0.0", "version_number": "1.0.0",
                "version_type": "release", "game_versions": ["1.21.1"], "loaders": ["fabric"],
                "environment": "client_and_server",
            }
            receipt = root / "receipt.json"
            receipt.write_text(json.dumps({"project/" + asset.name: {"id": "version", "sha256": "digest"}}), encoding="utf-8")
            plan = [(asset, jar, "digest", payload)]
            record = {**payload, "id": "version", "files": [{"filename": asset.name, "hashes": {"sha512": sha512(jar.read_bytes()).hexdigest()}}]}
            with patch.object(cf, "fetch_json", return_value=record), patch.object(cf, "report") as report:
                cf.publish_modrinth(plan, "token", receipt)
            report.assert_called_once()

            with patch.object(cf, "fetch_json", return_value={**record, "loaders": ["forge"]}):
                with self.assertRaisesRegex(ValueError, "different metadata"):
                    cf.publish_modrinth(plan, "token", receipt)
            with patch.object(cf, "fetch_json", return_value={**record, "files": [{"filename": asset.name, "hashes": {"sha512": "other"}}]}):
                with self.assertRaisesRegex(ValueError, "different file bytes"):
                    cf.publish_modrinth(plan, "token", receipt)

    def test_modrinth_upload_uncertain_failures_keep_unknown_receipt(self):
        from urllib.error import URLError
        from unittest.mock import patch

        asset, = cf.select_assets("atomchat", "v1.0.0", [
            {"name": "atomchat-Fabric-1.21.1-v1.0.0.jar"}])
        with TemporaryDirectory() as directory:
            root = Path(directory)
            jar = root / asset.name
            jar.write_bytes(b"jar-bytes")
            receipt = root / "receipt.json"
            payload = {"project_id": "project", "name": "Fabric-v1.0.0", "version_number": "1.0.0"}
            plan = [(asset, jar, "digest", payload)]
            for failure in (URLError("offline"), json.JSONDecodeError("bad json", "!", 0)):
                with self.subTest(failure=type(failure).__name__):
                    receipt.write_text("{}", encoding="utf-8")
                    with patch.object(cf, "urlopen", side_effect=failure):
                        with self.assertRaisesRegex(ValueError, "outcome unknown"):
                            cf.publish_modrinth(plan, "token", receipt)
                    saved = json.loads(receipt.read_text(encoding="utf-8"))
                    self.assertIsNone(saved["project/" + asset.name]["id"])

    def test_modrinth_upload_has_json_data_and_jar_parts(self):
        from hashlib import sha256
        from unittest.mock import patch

        class Response:
            def __enter__(self):
                return self
            def __exit__(self, *_):
                return False
            def read(self):
                return b'{"id":"version"}'

        asset, = cf.select_assets("atomchat", "v1.0.0", [
            {"name": "atomchat-Fabric-1.21.1-v1.0.0.jar"}])
        with TemporaryDirectory() as directory:
            root = Path(directory)
            jar = root / asset.name
            jar.write_bytes(b"jar-bytes")
            digest = sha256(b"jar-bytes").hexdigest()
            payload = {
                "project_id": "project", "name": "Fabric-v1.0.0", "version_number": "1.0.0",
                "version_type": "release", "changelog": "- change", "game_versions": ["1.21.1"],
                "loaders": ["fabric"], "featured": False, "status": "listed",
                "file_parts": [asset.name], "primary_file": asset.name, "environment": "client_and_server",
            }
            receipt = root / "receipt.json"
            with patch.object(cf, "urlopen", return_value=Response()) as send, patch.object(cf, "report"):
                cf.publish_modrinth([(asset, jar, digest, payload)], "token", receipt)
            request = send.call_args.args[0]
            body = request.data
            self.assertIn(b'Content-Disposition: form-data; name="data"', body)
            self.assertIn(b'Content-Disposition: form-data; name="' + asset.name.encode() + b'"', body)
            self.assertIn(b"jar-bytes", body)
            self.assertEqual(request.get_header("Authorization"), "token")



if __name__ == "__main__":
    unittest.main()
