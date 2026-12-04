"""Offline checks for the opt-in candidate retention boundary."""
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import pgs_candidate_draft as draft
from pgs_build_request import BuildRequest


class CandidateDraftTests(unittest.TestCase):
    commit = "a" * 40
    request = BuildRequest("v0.0.5", "v0.0.4", 2026111607, 2026111608, "d" * 64, True)
    profile = {"game_version": "0.439.0", "version_code": 2026111602, "input_sha256": "b" * 64}

    def fixture(self, source):
        apk = source / "PGS.apk"
        apk.write_bytes(b"synthetic candidate test data")
        sha = draft.digest(apk)
        receipt = {"status": "STATIC_CANDIDATE_CHECKS_PASSED", "release_asset": self.request.asset,
                   "bytes": apk.stat().st_size, "sha256": sha, "version_code": self.request.previous_code + 1,
                   "device_tested": False, "in_place_update_tested": False, "publish_ready": False}
        info = {"source_commit": self.commit, "device_tested": False, "game_version": self.profile["game_version"],
                "game_version_code": self.profile["version_code"], "input_sha256": self.profile["input_sha256"],
                "apk_version_code": receipt["version_code"], "apk_sha256": sha}
        (source / "PGS.json").write_text(json.dumps(receipt), encoding="utf-8")
        (source / "build-info.json").write_text(json.dumps(info), encoding="utf-8")
        (source / "SHA256SUMS.txt").write_text(sha + "  PGS.apk\n", encoding="utf-8")
        return receipt

    def test_candidate_allocation(self):
        self.assertEqual(self.request.tag, "v0.0.5")
        self.assertEqual(self.request.previous_code, 2026111607)
        self.assertEqual(self.request.asset, "PGS.v0.0.5.apk")

    def test_authorization_requires_exact_request_and_main_context(self):
        valid = {"PGS_RETAIN_AUTHORIZED": "true", "GITHUB_REPOSITORY": draft.REPOSITORY,
                 "GITHUB_EVENT_NAME": "push", "GITHUB_REF": "refs/heads/main",
                 "GITHUB_SHA": self.commit, "PGS_VERSION": self.request.tag,
                 "PGS_EXPECTED_VERSION_CODE": str(self.request.expected_code)}
        self.assertEqual(draft.authorized_commit(valid, self.request), self.commit)
        for key in valid:
            with self.subTest(key=key), self.assertRaises(ValueError):
                draft.authorized_commit(dict(valid, **{key: "invalid"}), self.request)
        manual = dict(valid, GITHUB_EVENT_NAME="workflow_dispatch",
                      PGS_MANUAL_AUTHORIZED="true", PGS_MANUAL_RETAIN="true")
        self.assertEqual(draft.authorized_commit(manual, self.request), self.commit)
        with self.assertRaises(ValueError):
            draft.authorized_commit(dict(manual, PGS_MANUAL_RETAIN="false"), self.request)

    def test_refuses_existing_release_or_tag(self):
        with patch.object(draft, "releases", return_value=[{"tag_name": self.request.tag, "draft": True}]):
            with self.assertRaises(ValueError):
                draft.require_unused_target("gh", {}, self.request)
        with patch.object(draft, "releases", return_value=[]), patch.object(
                draft, "run_gh", return_value=json.dumps([{"ref": "refs/tags/" + self.request.tag}])):
            with self.assertRaises(ValueError):
                draft.require_unused_target("gh", {}, self.request)

    def test_previous_signed_candidate_is_bound_to_receipt_and_digest(self):
        request = self.request
        apk = {"name": "PGS." + request.previous_tag + ".apk", "id": 1,
               "state": "uploaded", "size": 185000000,
               "digest": "sha256:" + request.previous_apk_sha256}
        receipt_asset = {"name": "PGS.json", "id": 2, "state": "uploaded", "size": 1000}
        rows = [{"tag_name": request.previous_tag, "assets": [apk, receipt_asset]}]
        receipt = {"pgs_version": request.previous_tag, "release_asset": apk["name"],
                   "version_code": request.previous_code, "sha256": request.previous_apk_sha256,
                   "bytes": apk["size"], "signing_certificate_sha256": draft.SIGNER}
        with patch.object(draft, "releases", return_value=rows), patch.object(
                draft, "run_gh", return_value=json.dumps(receipt)):
            draft.require_previous_candidate("gh", {}, request)
        for changed in ({"version_code": request.previous_code - 1}, {"sha256": "wrong"},
                        {"signing_certificate_sha256": "other"}):
            with patch.object(draft, "releases", return_value=rows), patch.object(
                    draft, "run_gh", return_value=json.dumps(dict(receipt, **changed))):
                with self.assertRaises(ValueError):
                    draft.require_previous_candidate("gh", {}, request)

    def test_stage_only_canonical_four_files(self):
        with tempfile.TemporaryDirectory() as tmp:
            source, target = Path(tmp) / "source", Path(tmp) / "target"
            source.mkdir()
            target.mkdir()
            receipt = self.fixture(source)
            (source / "game.apkm").write_bytes(b"not for retention")
            (source / "key.jks").write_bytes(b"not for retention")
            expected = draft.stage_bundle(source, target, self.profile, self.commit, lambda *a, **k: receipt, self.request)
            self.assertEqual(set(expected), set(self.request.names))
            self.assertEqual({p.name for p in target.iterdir()}, set(self.request.names))
            self.assertEqual((target / "SHA256SUMS.txt").read_text(encoding="utf-8").split(),
                             [receipt["sha256"], self.request.asset])

    def test_stage_verified_root_artifacts_and_combined_checksums(self):
        with tempfile.TemporaryDirectory() as tmp:
            source, target = Path(tmp) / "source", Path(tmp) / "target"
            source.mkdir()
            target.mkdir()
            receipt = self.fixture(source)
            root = source / "root"
            root.mkdir()
            for name in draft.ROOT_NAMES[:2]:
                (root / name).write_bytes(name.encode())
            root_info = {"source_commit": self.commit, "device_tested": False, "publish_ready": False}
            with patch.object(draft, "verify_root_bundle", return_value=root_info) as verify:
                expected = draft.stage_bundle(source, target, self.profile, self.commit,
                                              lambda *a, **k: receipt, self.request)
            verify.assert_called_once_with(root, self.request.tag, self.commit, self.profile, receipt["sha256"])
            self.assertEqual(set(expected), set(self.request.names) | set(draft.ROOT_NAMES))
            sums = dict(line.split("  ", 1)[::-1] for line in
                        (target / "SHA256SUMS.txt").read_text(encoding="utf-8").splitlines())
            for name in (self.request.asset, *draft.ROOT_NAMES[:2]):
                self.assertEqual(sums[name], draft.digest(target / name))
            self.assertEqual(json.loads((target / draft.ROOT_NAMES[2]).read_text(encoding="utf-8")), root_info)

    def test_invalid_root_does_not_stage_any_assets(self):
        with tempfile.TemporaryDirectory() as tmp:
            source, target = Path(tmp) / "source", Path(tmp) / "target"
            source.mkdir()
            target.mkdir()
            receipt = self.fixture(source)
            (source / "root").mkdir()
            with patch.object(draft, "verify_root_bundle", side_effect=ValueError("invalid Root")):
                with self.assertRaises(ValueError):
                    draft.stage_bundle(source, target, self.profile, self.commit,
                                       lambda *a, **k: receipt, self.request)
            self.assertEqual(list(target.iterdir()), [])

    def test_tampered_candidate_and_receipt_rejected(self):
        for corrupt in ("apk", "receipt", "source"):
            with self.subTest(corrupt=corrupt), tempfile.TemporaryDirectory() as tmp:
                source, target = Path(tmp) / "source", Path(tmp) / "target"
                source.mkdir()
                target.mkdir()
                receipt = self.fixture(source)
                if corrupt == "apk":
                    (source / "PGS.apk").write_bytes(b"tampered")
                elif corrupt == "receipt":
                    (source / "PGS.json").write_text(json.dumps(dict(receipt, publish_ready=True)), encoding="utf-8")
                else:
                    info = json.loads((source / "build-info.json").read_text(encoding="utf-8"))
                    info["source_commit"] = "wrong"
                    (source / "build-info.json").write_text(json.dumps(info), encoding="utf-8")
                with self.assertRaises(ValueError):
                    draft.stage_bundle(source, target, self.profile, self.commit, lambda *a, **k: receipt, self.request)
                self.assertEqual(list(target.iterdir()), [])

    def test_verify_retained_draft_requires_exact_assets_and_source(self):
        expected = {name: {"size": 10, "digest": "sha256:" + "c" * 64} for name in self.request.names}
        assets = [dict(meta, name=name, state="uploaded") for name, meta in expected.items()]
        row = {"tag_name": self.request.tag, "draft": True, "target_commitish": self.commit, "assets": assets}
        draft.verify_retained([row], expected, self.commit, self.request)
        for override in ({"draft": False}, {"target_commitish": "wrong"}, {"assets": assets[:-1]},
                         {"assets": [dict(assets[0], digest="wrong"), *assets[1:]]}):
            with self.subTest(override=override), self.assertRaises(ValueError):
                draft.verify_retained([dict(row, **override)], expected, self.commit, self.request)

    def test_superseded_archive_preserves_exact_assets(self):
        from dataclasses import replace
        request = replace(self.request, expected_code=self.request.expected_code + 1,
                          superseded_id=12, superseded_source="e" * 40,
                          superseded_digest="f" * 64,
                          superseded_code=self.request.expected_code)
        assets = [{"name": name, "id": i + 1, "size": 185000000 if name == request.asset else 500,
                   "digest": "sha256:" + (request.superseded_digest if name == request.asset else "b" * 64),
                   "state": "uploaded"} for i, name in enumerate((*request.names, *draft.ROOT_NAMES))]
        row = {"id": 12, "tag_name": request.tag, "target_commitish": request.superseded_source,
               "draft": True, "assets": assets}
        archived = dict(row, tag_name=request.archive_tag)
        receipt = {"pgs_version": request.tag, "release_asset": request.asset,
                   "version_code": request.superseded_code, "sha256": request.superseded_digest,
                   "bytes": 185000000, "signing_certificate_sha256": draft.SIGNER}
        def response(cli, env, args, **kwargs):
            if "--method" in args:
                return json.dumps(archived)
            return json.dumps(receipt if "/releases/assets/" in args[-1] else [])
        with patch.object(draft, "releases", side_effect=[[row], [archived]]), patch.object(
                draft, "run_gh", side_effect=response) as gh:
            draft.archive_superseded_draft("gh", {"GITHUB_SHA": self.commit}, request)
            commands = [call.args[2] for call in gh.call_args_list]
            writes = [cmd for cmd in commands if "--method" in cmd]
            self.assertEqual(len(writes), 1)
            self.assertIn("PATCH", writes[0])
            self.assertIn("tag_name=" + request.archive_tag, writes[0])
            self.assertNotIn("--clobber", writes[0])
        with patch.object(draft, "releases", return_value=[dict(row, draft=False)]), patch.object(
                draft, "run_gh") as gh:
            with self.assertRaises(ValueError):
                draft.archive_superseded_draft("gh", {"GITHUB_SHA": self.commit}, request)
            gh.assert_not_called()

    def test_distinct_version_verifies_old_receipt_and_unused_new_target(self):
        from dataclasses import replace
        request = replace(self.request, tag="v0.0.6", expected_code=self.request.expected_code+1,
                          superseded_id=12, superseded_source="e"*40,
                          superseded_digest="f"*64, superseded_code=self.request.expected_code,
                          superseded_version="v0.0.5")
        assets = [{"name": name, "id": i+1, "size": 185000000 if name == request.prior_draft_asset else 500,
                   "digest": "sha256:" + (request.superseded_digest if name == request.prior_draft_asset else "b"*64),
                   "state": "uploaded"} for i, name in enumerate((*request.prior_draft_names, *draft.ROOT_NAMES))]
        row = {"id": 12, "tag_name": request.prior_draft_tag, "target_commitish": request.superseded_source,
               "draft": True, "assets": assets}
        archived = dict(row, tag_name=request.archive_tag)
        receipt = {"pgs_version": request.prior_draft_tag, "release_asset": request.prior_draft_asset,
                   "version_code": request.superseded_code, "sha256": request.superseded_digest,
                   "bytes": 185000000, "signing_certificate_sha256": draft.SIGNER}
        env = {"GITHUB_SHA": self.commit}
        def response(cli, env, args, **kwargs):
            if "--method" in args:
                return json.dumps(archived)
            return json.dumps(receipt if "/releases/assets/" in args[-1] else [])
        with patch.object(draft, "releases", return_value=[row]), patch.object(draft, "run_gh", side_effect=response):
            draft.check_build_target("gh", env, request)
        for tag in (request.tag, "archive/v0.0.6-code-2026111610", "v0.0.7"):
            with self.subTest(tag=tag), patch.object(draft, "releases", return_value=[row, {"tag_name":tag}]), patch.object(draft, "run_gh", side_effect=response):
                with self.assertRaises(ValueError):
                    draft.check_build_target("gh", env, request)
        with patch.object(draft, "releases", side_effect=[[row], [archived]]), patch.object(
                draft, "run_gh", side_effect=response) as gh:
            draft.archive_superseded_draft("gh", env, request)
            writes = [call.args[2] for call in gh.call_args_list if "--method" in call.args[2]]
            self.assertEqual(len(writes), 1)
            self.assertIn("tag_name=" + request.archive_tag, writes[0])
            self.assertIn("name=ARCHIVED - v0.0.5 candidate 2026111608", writes[0])
        with patch.object(draft, "releases", return_value=[row]), patch.object(draft, "run_gh",
                side_effect=lambda cli, env, args, **kwargs: json.dumps(dict(receipt, pgs_version=request.tag) if "/releases/assets/" in args[-1] else [])):
            with self.assertRaises(ValueError):
                draft.check_build_target("gh", env, request)

    def test_receipt_resolution_pins_id_to_same_authorized_build(self):
        from dataclasses import replace
        request = replace(self.request, expected_code=self.request.expected_code + 1,
                          superseded_source="e" * 40, superseded_digest="f" * 64,
                          superseded_code=self.request.expected_code, resolve_superseded_id=True)
        row = {"id": 12, "tag_name": request.tag}
        pinned = replace(request, superseded_id=12, resolve_superseded_id=False)
        with tempfile.TemporaryDirectory() as tmp:
            output = Path(tmp) / "env"
            env = {"GITHUB_REPOSITORY": draft.REPOSITORY, "GITHUB_REF": "refs/heads/main",
                   "GITHUB_SHA": self.commit, "GITHUB_ENV": str(output)}
            with patch.object(draft, "releases", return_value=[row]), patch.object(
                    draft, "superseded_draft") as verify:
                self.assertEqual(draft.bind_superseded_id("gh", env, request, preflight=True), pinned)
                verify.assert_called_once_with("gh", env, pinned)
                self.assertEqual(output.read_text(), "PGS_VERIFIED_SUPERSEDED_ID=12:" + self.commit + "\n")
            bound = dict(env, PGS_VERIFIED_SUPERSEDED_ID="12:" + self.commit)
            with patch.object(draft, "superseded_draft") as verify:
                self.assertEqual(draft.bind_superseded_id("gh", bound, request, preflight=False), pinned)
                verify.assert_called_once_with("gh", bound, pinned)
            for wrong in (env, dict(bound, GITHUB_SHA="b" * 40),
                          dict(bound, GITHUB_REF="refs/heads/dev"),
                          dict(bound, PGS_VERIFIED_SUPERSEDED_ID="0:" + self.commit)):
                with self.subTest(wrong=wrong), self.assertRaises(ValueError):
                    draft.bind_superseded_id("gh", wrong, request, preflight=False)
            for rows in ([], [row, dict(row, id=13)], [dict(row, id=0)], [dict(row, id=True)]):
                with self.subTest(rows=rows), patch.object(draft, "releases", return_value=rows):
                    with self.assertRaises(ValueError):
                        draft.bind_superseded_id("gh", env, request, preflight=True)
            before = output.read_text()
            with patch.object(draft, "releases", return_value=[row]), patch.object(
                    draft, "superseded_draft", side_effect=ValueError("receipt mismatch")):
                with self.assertRaises(ValueError):
                    draft.bind_superseded_id("gh", env, request, preflight=True)
                self.assertEqual(output.read_text(), before)
            with self.assertRaises(ValueError):
                draft.check_build_target("gh", env, request)

    def test_failed_rebuild_does_not_archive(self):
        from dataclasses import replace
        request = replace(self.request, superseded_id=12)
        with tempfile.TemporaryDirectory() as tmp:
            source = Path(tmp)
            with patch.object(draft, "check_build_target"), patch.object(
                    draft, "stage_bundle", side_effect=ValueError("failed verification")), patch.object(
                    draft, "archive_superseded_draft") as archive:
                with self.assertRaises(ValueError):
                    draft.retain("gh", {}, source, self.profile, self.commit, None, request)
                archive.assert_not_called()
            with patch.object(draft, "check_build_target"), patch.object(
                    draft, "stage_bundle", return_value={name: {} for name in request.names}), patch.object(
                    draft, "archive_superseded_draft") as archive:
                with self.assertRaises(ValueError):
                    draft.retain("gh", {}, source, self.profile, self.commit, None, request)
                archive.assert_not_called()

    def test_retention_command_is_draft_only(self):
        with tempfile.TemporaryDirectory() as tmp:
            source = Path(tmp) / "source"
            source.mkdir()
            receipt = self.fixture(source)
            with patch.object(draft, "require_unused_target") as unused, patch.object(
                    draft, "run_gh", return_value="") as gh, patch.object(
                    draft, "releases", return_value=[]) as releases, patch.object(draft, "verify_retained") as verify:
                draft.retain("gh", {}, source, self.profile, self.commit, lambda *a, **k: receipt, self.request)
            args = gh.call_args.args[2]
            self.assertEqual(args[:3], ["release", "create", self.request.tag])
            self.assertIn("--draft", args)
            self.assertIn(self.commit, args)
            self.assertEqual({Path(p).name for p in args[-4:]}, set(self.request.names))
            self.assertNotIn("--clobber", args)
            self.assertEqual(unused.call_count, 2)
            releases.assert_called_once()
            verify.assert_called_once()


if __name__ == "__main__":
    unittest.main()
