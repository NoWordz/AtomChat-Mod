import unittest

from summarize_r3_perf_replay import compare_vulkan_attribution


SCOPE = "STEADY/atomchat_layers_per_frame"
ORDER = ("off", "shared", "combined", "batch", "batch", "combined", "shared", "off")


def trials():
    timings = {"off": 10.0, "shared": 9.0, "batch": 8.0, "combined": 6.0}
    runs = []
    for position, state in enumerate(ORDER):
        repetition = 1 if position < 4 else 2
        runs.append({
            "run": f"{state}-{repetition}",
            "metadata": {
                "version": "26.3", "requested_backend": "vulkan",
                "chat_sha256": "consumer-sha", "atomlib_sha256": "library-sha",
                "mods": {"probe.jar": "probe-sha"}, "fixture_sha256": "fixture-sha",
                "component_timing_only": True, "debug": False,
                "gpu_timestamps": False, "submission_events": False,
                "vulkan_submission_batch": state in {"batch", "combined"},
                "vulkan_shared_backdrop": state in {"shared", "combined"},
            },
            "metrics": {SCOPE: {"unit": "ms", "p95": timings[state], "n": 40}},
        })
    return runs


class VulkanAttributionTest(unittest.TestCase):
    def test_preserves_replicates_and_calculates_the_interaction(self):
        runs = trials()
        runs[5]["metrics"][SCOPE]["p95"] = 8.0
        first, second = compare_vulkan_attribution(runs)
        self.assertEqual(first[SCOPE]["interaction_ms"], 1.0)
        self.assertEqual(second[SCOPE]["interaction_ms"], -1.0)
        self.assertEqual(first[SCOPE]["shared_off_batch"]["p95_reduction_pct"], 10.0)
        self.assertEqual(first[SCOPE]["shared_on_batch"]["p95_reduction_pct"], 25.0)

    def test_rejects_a_changed_artifact_in_reverse_block(self):
        runs = trials()
        runs[-1]["metadata"]["atomlib_sha256"] = "different"
        with self.assertRaisesRegex(ValueError, "atomlib_sha256"):
            compare_vulkan_attribution(runs)

    def test_requires_identified_artifacts(self):
        runs = trials()
        for run in runs:
            del run["metadata"]["chat_sha256"]
        with self.assertRaisesRegex(ValueError, "chat_sha256"):
            compare_vulkan_attribution(runs)

    def test_rejects_an_incorrect_switch_state(self):
        runs = trials()
        runs[2]["metadata"]["vulkan_shared_backdrop"] = False
        with self.assertRaisesRegex(ValueError, "combined-1"):
            compare_vulkan_attribution(runs)

    def test_rejects_non_component_recording(self):
        runs = trials()
        for run in runs:
            run["metadata"]["gpu_timestamps"] = True
        with self.assertRaisesRegex(ValueError, "component"):
            compare_vulkan_attribution(runs)

    def test_marks_missing_scope_and_keeps_other_block(self):
        runs = trials()
        del runs[1]["metrics"][SCOPE]
        first, second = compare_vulkan_attribution(runs)
        self.assertEqual(first[SCOPE], {"missing": ["shared-1"]})
        self.assertIn("interaction_ms", second[SCOPE])
