import unittest

from stats import ARRIVALS, profile_frames


def sample(enabled):
    frames = []
    arrival = 0
    for i in range(160):
        if i in (20, 50, 80, 110):
            arrival += 1
        moving = i in (20, 21, 50, 51, 80, 81, 110, 111)
        first = arrival if i in (21, 51, 81, 111) else 0
        hit = int(enabled and not moving and i > 0)
        checked = int(enabled and i == 0)
        frames.append({"at_ns": i * 8_000_000, "interval_ns": 8_000_000, "game_ns": 6_000_000,
                       "extract_ns": 500_000, "draw_ns": 700_000, "rows_ns": 400_000, "arrival": arrival,
                       "first_visible": first, "arrival_to_visible_ns": 8_500_000 if first else -1,
                       "painted": 1, "animated": 1, "animation_begins": int(i in (20,50,80,110)),
                       "eligible": int(not moving), "attempts": int(enabled and not moving), "hits": hit,
                       "copies": 1, "ordinary": 1-hit-checked, "checked": checked})
    return frames


class TimedHudTest(unittest.TestCase):
    def test_all_frames_include_stable_hits_and_animation(self):
        result = profile_frames(sample(True),True)
        self.assertEqual(result["counts"]["all_hud_frames"],160)
        self.assertEqual(result["counts"]["ineligible_frames"],8)
        self.assertEqual(result["counts"]["retained_no_submit_frames"],151)
        self.assertEqual([f["arrival"] for f in result["first_visible"]],list(ARRIVALS))
        self.assertEqual(result["p95"]["all_hud_frames"]["hud_extract_plus_draw"],{"n":160,"p95_ms":1.2})
        self.assertEqual(result["p95"]["first_visible_after_insertion"]["rows"]["n"],4)

    def test_off_arm_keeps_all_frames_and_takes_no_retention_branch(self):
        result = profile_frames(sample(False),False)
        self.assertEqual(result["counts"]["retain_attempts"],0)
        self.assertEqual(result["counts"]["ordinary_submits"],160)

    def test_early_reject_requires_original_reservation_during_arrival_and_recovery(self):
        frames = sample(True)
        for i, frame in enumerate(frames):
            frame["deferred"] = int(frame["eligible"] and (i == 0 or frames[i - 1]["eligible"]))
            if not frame["deferred"]:
                frame.update(attempts=0, hits=0, ordinary=1, checked=0)
        result = profile_frames(frames, True, early_reject=True)
        self.assertEqual(result["counts"]["deferred_reservations"], 148)
        for index in (20, 21, 22):
            changed = [row.copy() for row in frames]
            changed[index]["deferred"] = 1
            with self.assertRaisesRegex(ValueError, "early rejection"):
                profile_frames(changed, True, early_reject=True)

    def test_rejects_missing_first_drawn_row(self):
        frames = sample(True)
        frames[21]["first_visible"]=0
        with self.assertRaisesRegex(ValueError,"first drawable"):
            profile_frames(frames,True)

    def test_rejects_hidden_submit_and_hits_during_motion(self):
        frames = sample(True)
        frames[10]["ordinary"]=1
        with self.assertRaisesRegex(ValueError,"still submitted"):
            profile_frames(frames,True)
        frames = sample(True)
        frames[21].update(hits=1,attempts=1,ordinary=0)
        with self.assertRaisesRegex(ValueError,"ineligible"):
            profile_frames(frames,True)


if __name__ == "__main__":
    unittest.main()
