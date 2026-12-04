"""Offline tests for explicit, monotonic PGS build requests and event gates."""
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch, Mock

import pgs_build_request as build


class BuildRequestTests(unittest.TestCase):
    profile = {"game_version": "0.439.0", "version_code": 2026111602,
               "input_sha256": "a" * 64}
    previous = 2026111607
    data = {"schema": 1, "enabled": True, "version": "v0.0.5",
            "previous_version_code": previous, "previous_apk_sha256": "b" * 64,
            "game_version": profile["game_version"], "game_version_code": profile["version_code"],
            "input_sha256": profile["input_sha256"], "authorized_input": True,
            "retain_authorized_candidate": True}
    env = {"GITHUB_REPOSITORY": build.REPOSITORY, "GITHUB_REF": "refs/heads/main",
           "GITHUB_SHA": "c" * 40, "GITHUB_EVENT_NAME": "push"}

    def parse(self, data):
        return build.parse_request(data, "0.0.4", self.previous, self.profile)

    def test_disabled_and_next_version(self):
        self.assertIsNone(self.parse({"schema": 1, "enabled": False}))
        request = self.parse(self.data)
        self.assertEqual(request.tag, "v0.0.5")
        self.assertEqual(request.previous_tag, "v0.0.4")
        self.assertEqual(request.expected_code, 2026111608)
        self.assertEqual(request.asset, "PGS.v0.0.5.apk")
        self.assertTrue(build.authorize(request, self.env))

    def test_retry_metadata_does_not_change_version_or_authorization(self):
        self.assertEqual(self.parse(dict(self.data, retry_attempt=1)), self.parse(self.data))
        for value in (0, -1, True, "1", 101):
            with self.subTest(value=value), self.assertRaises(ValueError):
                self.parse(dict(self.data, retry_attempt=value))

    def test_supersession_increases_code_without_changing_public_ledger(self):
        old = {"release_id": 123, "source": "e" * 40, "sha256": "f" * 64,
               "version_code": self.previous + 1}
        request = self.parse(dict(self.data, supersede_draft=old))
        self.assertEqual(request.previous_code, self.previous)
        self.assertEqual(request.build_floor, self.previous + 1)
        self.assertEqual(request.expected_code, self.previous + 2)
        self.assertEqual(request.archive_tag, "archive/v0.0.5-code-2026111608")
        for invalid in (dict(old, release_id=True), dict(old, source="bad"),
                        dict(old, sha256="bad"), dict(old, version_code=self.previous)):
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                self.parse(dict(self.data, supersede_draft=invalid))
        with self.assertRaises(ValueError):
            self.parse(dict(self.data, supersede_draft=old, retain_authorized_candidate=False))
        # Explicit receipt-bound resolution retains every anti-downgrade
        # constraint and does not turn a replacement into a fresh allocation.
        resolved = self.parse(dict(self.data, supersede_draft=dict(old, release_id="from-verified-receipt")))
        self.assertTrue(resolved.resolve_superseded_id)
        self.assertEqual(resolved.superseded_id, 0)
        self.assertEqual(resolved.superseded_source, old["source"])
        self.assertEqual(resolved.superseded_digest, old["sha256"])
        self.assertEqual(resolved.build_floor, request.build_floor)
        self.assertEqual(resolved.expected_code, request.expected_code)
        for invalid in (None, 0, -1, True, "123", "auto"):
            with self.subTest(release_id=invalid), self.assertRaises(ValueError):
                self.parse(dict(self.data, supersede_draft=dict(old, release_id=invalid)))

    def test_supersession_allocates_distinct_visible_version(self):
        old = {"release_id": 123, "source": "e" * 40, "sha256": "f" * 64,
               "version_code": self.previous + 3, "version": "v0.0.5"}
        request = self.parse(dict(self.data, version="v0.0.6", supersede_draft=old))
        self.assertEqual(request.previous_tag, "v0.0.4")
        self.assertEqual(request.prior_draft_tag, "v0.0.5")
        self.assertEqual(request.prior_draft_asset, "PGS.v0.0.5.apk")
        self.assertEqual(request.tag, "v0.0.6")
        self.assertEqual(request.asset, "PGS.v0.0.6.apk")
        self.assertEqual(request.archive_tag, "archive/v0.0.5-code-2026111610")
        self.assertEqual(request.expected_code, self.previous + 4)
        self.assertTrue(build.authorize(request, self.env))
        next_request = self.parse(dict(self.data, version="v0.0.7",
                                       supersede_draft=dict(old, version="v0.0.6", version_code=self.previous+4)))
        self.assertEqual(next_request.expected_code, self.previous+5)
        for version in ("v0.0.5", "v0.0.7", "v1.0.0"):
            with self.subTest(version=version), self.assertRaises(ValueError):
                self.parse(dict(self.data, version=version, supersede_draft=old))
        for previous in ("v0.0.4", "v0.1.5", "0.0.5", "", None, True):
            with self.subTest(previous=previous), self.assertRaises(ValueError):
                self.parse(dict(self.data, version="v0.0.6",
                                supersede_draft=dict(old, version=previous)))
        legacy = dict(old)
        legacy.pop("version")
        historical = self.parse(dict(self.data, supersede_draft=legacy))
        with self.assertRaises(ValueError):
            build.authorize(historical, self.env)

    def test_invalid_requests_fail_closed(self):
        for override in ({"enabled": False}, {"schema": True}, {"authorized_input": False},
                         {"retain_authorized_candidate": "true"}, {"version": "v0.0.4"},
                         {"version": "v0.0.6"}, {"previous_version_code": self.previous - 1},
                         {"previous_apk_sha256": "wrong"}, {"game_version": "0.440.0"},
                         {"game_version_code": self.profile["version_code"] + 1},
                         {"input_sha256": "c" * 64}, {"unknown": True}):
            with self.subTest(override=override), self.assertRaises(ValueError):
                self.parse(dict(self.data, **override))

    def test_context_and_manual_retention(self):
        request = self.parse(self.data)
        for override in ({"GITHUB_REPOSITORY": "other/PGS"}, {"GITHUB_REF": "refs/heads/dev"},
                         {"GITHUB_SHA": "bad"}, {"GITHUB_EVENT_NAME": "pull_request"},
                         {"GITHUB_EVENT_NAME": "workflow_dispatch"}):
            with self.subTest(override=override), self.assertRaises(ValueError):
                build.authorize(request, dict(self.env, **override))
        manual = dict(self.env, GITHUB_EVENT_NAME="workflow_dispatch", PGS_MANUAL_AUTHORIZED="true")
        self.assertFalse(build.authorize(request, manual))
        self.assertTrue(build.authorize(request, dict(manual, PGS_MANUAL_RETAIN="true")))
        self.assertFalse(build.authorize(self.parse(dict(self.data, retain_authorized_candidate=False)),
                                         dict(manual, PGS_MANUAL_RETAIN="true")))

    def test_push_requires_changed_request_at_exact_sha(self):
        with tempfile.TemporaryDirectory() as tmp:
            event = Path(tmp) / "event.json"
            event.write_text(json.dumps({"before": "d" * 40, "after": self.env["GITHUB_SHA"]}))
            env = dict(self.env, GITHUB_EVENT_PATH=str(event))
            with patch.object(build.subprocess, "run", return_value=Mock(returncode=1)) as run:
                build.check_changed_request(env, Path(tmp))
                self.assertEqual(run.call_args.args[0][-2:], ["--", build.REQUEST_PATH])
            for code in (0, 128):
                with patch.object(build.subprocess, "run", return_value=Mock(returncode=code)):
                    with self.assertRaises(ValueError):
                        build.check_changed_request(env, Path(tmp))
            event.write_text(json.dumps({"before": "d" * 40, "after": "e" * 40}))
            with self.assertRaises(ValueError):
                build.check_changed_request(env, Path(tmp))


if __name__ == "__main__":
    unittest.main()
