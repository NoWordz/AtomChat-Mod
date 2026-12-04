"""Cover the build matrix and the verified artifacts delivered to players."""
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
from zipfile import ZipFile

from frontend_contract_ci import command, route_jobs, verify_product


class FrontendContractCiTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.rows = [dict(target=target, project=f"platforms/{target}", java=java)
                     for target, java in (("1.20.1-forge", 17), ("1.21.1-fabric", 21), ("1.21.1-neoforge", 21))]
        self.port = dict(target="26.3-fabric", project="platforms/26.3-fabric", java=25, fabric_port=True)
        self.candidate = dict(target="1.21.11-fabric", server_candidate=True, buildable=False)

    def test_windows_distribution_does_not_require_a_reviewed_revision(self):
        builds, distributors = route_jobs(self.rows)
        self.assertEqual([row["target"] for row in distributors], [row["target"] for row in self.rows])
        self.assertTrue(all(row["runner"] == "windows-2025" for row in distributors))
        self.assertEqual(3, sum(row["mode"] == "linux-verify" for row in builds))

    def test_windows_setting_rebuild_includes_exactly_the_requested_three(self):
        builds, distributors = route_jobs([*self.rows, self.port, self.candidate],
                                          include_server_candidates=True, windows_settings_only=True)
        self.assertEqual(distributors, builds)
        self.assertEqual([row["target"] for row in self.rows], [row["target"] for row in builds])
        self.assertTrue(all(row["mode"] == "windows" for row in builds))

    def test_server_candidate_build_is_opt_in_and_never_distributes(self):
        self.assertEqual(([], []), route_jobs([self.candidate]))
        builds, distributors = route_jobs([self.candidate], include_server_candidates=True)
        self.assertEqual(["server-candidate"], [entry["mode"] for entry in builds])
        self.assertEqual([], distributors)

    def test_fabric_port_builds_a_release_pair_without_a_store_job(self):
        builds, distributors = route_jobs([self.port])
        self.assertEqual([("fabric-port", "windows-2025")], [(row["mode"], row["runner"]) for row in builds])
        self.assertEqual([], distributors)

    def test_fabric_1201_runs_only_as_a_build_candidate(self):
        row = dict(target="1.20.1-fabric", local_candidate=True, buildable=False)
        builds, distributors = route_jobs([row])
        self.assertEqual([("fabric-1201-validation", "windows-2025")],
                         [(job["mode"], job["runner"]) for job in builds])
        self.assertEqual([], distributors)
        self.assertEqual(([], []), route_jobs([row], windows_settings_only=True))

    def test_windows_build_and_publish_use_the_normal_build_inputs(self):
        project = self.root / "platforms/example"
        repo = self.root / "local repo"
        args = command(project, repo, "windows", "build", "Windows", "AMD64")
        self.assertEqual(["clean", "build", f"-PatomlibMavenRepo={repo}", "--no-daemon"], args[1:])
        self.assertTrue(args[0].endswith("gradlew.bat"))
        publish = command(project, repo, "windows", "publish", "Windows", "AMD64")
        self.assertEqual(["publishMods", "--no-configuration-cache", *args[3:]], publish[1:])

    def test_linux_verification_is_not_a_distribution_job(self):
        project = self.root / "platforms/example"
        maven = self.root / "repository"
        args = command(project, maven, "linux-verify", "build", "Linux", "x86_64")
        self.assertEqual(["clean", "build"], args[1:3])
        self.assertIn("-PatomchatFrontendLinuxVerification", args)
        for mode, operation, system in [("linux-verify", "publish", "Linux"),
                                         ("windows", "build", "Linux"),
                                         ("linux-verify", "build", "Windows")]:
            with self.subTest(mode=mode, operation=operation, system=system):
                with self.assertRaises(ValueError):
                    command(project, maven, mode, operation, system, "x86_64")

    @patch("frontend_contract_ci.subprocess.run")
    def test_distribution_only_accepts_the_archive_with_the_generated_settings_resources(self, archive_checks):
        project = self.root / "platforms/example"
        build = project / "build/atomlib-consumer"
        product = build / "libs/atomchat.jar"
        product.parent.mkdir(parents=True)
        prefix = "META-INF/atomlib/frontend/example/1"
        generated = build / "generated/frontendContractResources" / prefix
        generated.mkdir(parents=True)
        (generated / "design.fcl").write_bytes(b"design")
        (generated / "manifest.fcl").write_bytes(b"admission")
        with ZipFile(product, "w") as jar:
            jar.writestr("atomchat-build.properties", "git_dirty=false\n")
            jar.writestr(prefix + "/design.fcl", b"design")
            jar.writestr(prefix + "/manifest.fcl", b"admission")
        self.assertEqual(product, verify_product(project, "windows"))
        archive_checks.assert_called_once()
        with self.assertRaisesRegex(ValueError, "Linux verification build packaged"):
            verify_product(project, "linux-verify")
        (generated / "manifest.fcl").write_bytes(b"a different admission")
        with self.assertRaisesRegex(ValueError, "missing the generated settings resources"):
            verify_product(project, "windows")


class LocalDeliveryTest(unittest.TestCase):
    targets = {"1.21.1-fabric": 21, "1.20.1-forge": 17, "1.21.1-neoforge": 21}

    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.worktree = self.root / "worktree"
        self.delivery_root = self.root / "main"
        versions = self.worktree / "versions"
        versions.mkdir(parents=True)
        (versions / "targets.json").write_text(json.dumps({
            target: {"buildable": True, "java": java, "project": f"platforms/{target}"}
            for target, java in self.targets.items()
        }), encoding="utf-8")
        for target in self.targets:
            (self.worktree / "platforms" / target).mkdir(parents=True)
            (self.delivery_root / "platforms" / target).mkdir(parents=True)

    def destination(self, target):
        return self.delivery_root / "platforms" / target / "build/atomlib-consumer/libs"

    def product_name(self, target):
        return f"atomchat-{target}-Preview.jar"

    def build(self, *, target=None, failing_target=None):
        from frontend_contract_ci import build_local

        def run(tasks, *, cwd, env, check):
            if cwd.name == failing_target:
                raise subprocess.CalledProcessError(1, tasks)
            # Each successful build after the first must see the previous
            # target's JAR already discoverable in its usual Gradle directory.
            if target is None and cwd.name != "1.21.1-fabric":
                first = self.destination("1.21.1-fabric") / self.product_name("1.21.1-fabric")
                self.assertEqual(b"1.21.1-fabric", first.read_bytes())
            out = cwd / "build/atomlib-consumer/libs"
            out.mkdir(parents=True)
            (out / self.product_name(cwd.name)).write_bytes(cwd.name.encode("ascii"))

        def verified(project, mode, *, require_clean):
            self.assertEqual("windows", mode)
            self.assertFalse(require_clean)
            return project / "build/atomlib-consumer/libs" / self.product_name(project.name)

        with (patch("frontend_contract_ci.command", return_value=["gradlew.bat", "build"]),
              patch("frontend_contract_ci.subprocess.run", side_effect=run),
              patch("frontend_contract_ci.verify_product", side_effect=verified)):
            java_homes = {17: self.root / "jdk17", 21: self.root / "jdk21"}
            if target is None:
                build_local(self.worktree, self.root, self.delivery_root, java_homes, False)
            else:
                build_local(self.worktree, self.root, self.delivery_root, java_homes, False, target=target)

    def test_each_build_delivers_to_the_matching_platform_libs(self):
        self.build()

        for target in self.targets:
            self.assertEqual(target.encode("ascii"),
                             (self.destination(target) / self.product_name(target)).read_bytes())
        self.assertFalse((self.delivery_root / "build-lib").exists())

    def test_single_target_updates_only_its_distribution_jar(self):
        destination = self.destination("1.21.1-fabric")
        destination.mkdir(parents=True)
        previous = destination / self.product_name("1.21.1-fabric")
        previous.write_bytes(b"previous")
        sources = destination / "example-sources.jar"
        sources.write_bytes(b"sources")
        self.build(target="1.21.1-fabric")

        self.assertEqual(b"1.21.1-fabric", previous.read_bytes())
        self.assertEqual(b"sources", sources.read_bytes())
        self.assertFalse(self.destination("1.20.1-forge").exists())
        self.assertFalse(self.destination("1.21.1-neoforge").exists())

    def test_ccb_build_also_delivers_the_verified_fabric_jar(self):
        import deploy_ccb

        target = "1.21.1-fabric"
        instance = self.root / "1.21.1-CCB"
        instance.mkdir()
        (self.worktree / "versions/atomlib.json").write_text(
            json.dumps({"sha256": {target: "runtime-digest"}}), encoding="utf-8")
        product = self.worktree / self.product_name(target)
        product.write_bytes(b"fabric")
        argv = ["deploy_ccb.py", str(instance), str(self.root), str(self.root / "backup"),
                "--delivery-root", str(self.delivery_root)]

        with (patch.object(sys, "argv", argv),
              patch.object(deploy_ccb, "ROOT", self.worktree),
              patch.object(deploy_ccb, "require_closed"),
              patch.object(deploy_ccb, "build_candidate", return_value=product),
              patch.object(deploy_ccb, "install") as install):
            deploy_ccb.main()

        self.assertEqual(b"fabric", (self.destination(target) / product.name).read_bytes())
        self.assertEqual(product, install.call_args.args[2])

    def test_failed_build_retains_its_previous_jar(self):
        destination = self.destination("1.20.1-forge")
        destination.mkdir(parents=True)
        previous = destination / self.product_name("1.20.1-forge")
        previous.write_bytes(b"previous")

        with self.assertRaises(subprocess.CalledProcessError):
            self.build(failing_target="1.20.1-forge")

        self.assertEqual(b"previous", previous.read_bytes())
        self.assertEqual(b"1.21.1-fabric",
                         (self.destination("1.21.1-fabric") / self.product_name("1.21.1-fabric")).read_bytes())


if __name__ == "__main__":
    unittest.main()
