"""Checks that quick builds reuse signed artifacts and detect code changes."""
import json
import unittest
from unittest.mock import Mock, patch

import pgs_quick_build as quick


class QuickBuildTests(unittest.TestCase):
    def test_ignores_request_bookkeeping_only(self):
        github = Mock()
        self.assertTrue(quick.matching_code(github, "same", "same"))
        github.api.assert_not_called()
        for status, files, expected in (
            ("ahead", [{"filename": quick.REQUEST_PATH}], True),
            ("ahead", [{"filename": "pgs/build.py"}], False),
            ("diverged", [{"filename": quick.REQUEST_PATH}], False),
            ("ahead", None, False),
        ):
            with self.subTest(status=status, files=files):
                github.api.return_value = {"status": status, "files": files}
                self.assertEqual(quick.matching_code(github, "built", "current"), expected)

    def test_reuses_current_draft_without_request_commit(self):
        github = Mock()
        ready = {"tag_name": "v0.0.20", "draft": True, "target_commitish": "current"}
        github.api.return_value = {"commit": {"sha": "current"}}
        github.file.side_effect = [json.dumps(quick.DISABLED), "0.0.19"]
        with patch.object(quick, "GitHub", return_value=github), \
                patch.object(quick, "releases", return_value=[ready]), \
                patch.object(quick, "deliver") as deliver, patch.object(quick, "watch") as watch:
            quick.run(root=False, read_only=False, open_folder=True)
        deliver.assert_called_once_with(github, ready, False, True)
        github.commit_request.assert_not_called()
        watch.assert_not_called()

    def test_submits_exact_main_once_when_source_changes(self):
        github = Mock()
        public = {"tag_name": "v0.0.19", "draft": False}
        prior = {"id": 7, "tag_name": "v0.0.20", "draft": True, "target_commitish": "e" * 40}
        signed = {"tag_name": "v0.0.20", "draft": True, "target_commitish": "new"}
        profile = {"input_sha256": "a" * 64, "game_version": "0.439.0", "version_code": 2026111602}
        github.api.side_effect = [
            {"commit": {"sha": "head"}},
            {"status": "ahead", "files": [{"filename": "pgs/build.py"}]},
            {"commit": {"sha": "new"}},
        ]
        github.file.side_effect = [
            json.dumps(quick.DISABLED), "0.0.19", "steps.request.outputs.build_root",
            "2026111607", '{"profile": "0.439.0.json"}', json.dumps(profile), "{}",
        ]
        github.commit_request.return_value = "new"
        with patch.object(quick, "GitHub", return_value=github), \
                patch.object(quick, "releases", side_effect=[[public, prior], [signed]]), \
                patch.object(quick, "verified_release", side_effect=[
                    ({"sha256": "b" * 64}, {}),
                    ({"sha256": "c" * 64, "version_code": 2026111608}, {}),
                ]), patch.object(quick, "check_build_target"), patch.object(quick, "watch") as watch, \
                patch.object(quick, "deliver") as deliver:
            quick.run(root=False, read_only=False, open_folder=False)
        github.commit_request.assert_called_once()
        head, payload, _ = github.commit_request.call_args.args
        self.assertEqual(head, "head")
        self.assertEqual(payload["supersede_draft"]["release_id"], 7)
        self.assertIs(payload["build_root"], False)
        watch.assert_called_once_with(github, "new", False)
        deliver.assert_called_once_with(github, signed, False, False)
