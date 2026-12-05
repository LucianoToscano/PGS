import subprocess
import unittest
import pgs_fork_watch as watch


class ForkWatchTests(unittest.TestCase):
    A, B = "a" * 40, "b" * 40

    def data(self):
        return {"reviewed_on": "2026-11-27", "repositories": [
            {"repo": "Owner/Repo", "refs": [
                {"name": "main", "sha": self.A}, {"name": "old", "sha": self.A}]}]}

    def test_ref_parser(self):
        self.assertEqual(watch.parse_heads(self.A + "\trefs/heads/feature/test\n"), {"feature/test": self.A})
        for bad in ("bad", self.A + "\trefs/tags/x", self.A + "\trefs/heads/a/../b",
                    self.A + "\trefs/heads/x\n" + self.B + "\trefs/heads/x"):
            with self.assertRaises(ValueError):
                watch.parse_heads(bad)

    def test_repository_validation(self):
        for bad in ("https://evil.test/repo", "foo/..", "foo/a.git", "foo/bar;cmd", "foo/bar/baz"):
            with self.assertRaises(ValueError):
                watch.repository(bad)

    def test_changed_missing_new_and_unchanged(self):
        report = watch.scan(self.data(), additional=["owner/repo", "new/Repo"],
                            discovery=lambda: (["Owner/Repo"], True),
                            read=lambda name: {"main": self.B, "new": self.A}
                            if name.casefold() == "owner/repo" else {"main": self.A})
        self.assertEqual(report["repositories_requested"], 2)
        rows = next(r["branches"] for r in report["repositories"] if r["repository"] == "Owner/Repo")
        self.assertEqual({r["branch"]: r["status"] for r in rows},
                         {"main": "changed", "new": "new", "old": "not_listed"})
        self.assertEqual(report["coverage"], "complete_for_requested_list")
        self.assertFalse(report["merge_performed"])
        self.assertFalse(report["source_modified"])
        same = watch.inspect("Owner/Repo", {"main": self.A}, lambda name: {"main": self.A})
        self.assertEqual(same["branches"][0]["status"], "unchanged")

    def test_unavailable_is_not_deleted(self):
        def failed(name):
            raise subprocess.TimeoutExpired("git", 15)
        result = watch.scan(self.data(), discovery=lambda: ([], False), read=failed)
        self.assertEqual(result["coverage"], "partial")
        self.assertEqual(result["unavailable_repositories"], 1)
        self.assertEqual(result["repositories"][0]["branches"], [])

    def test_discovery_failure_retains_known(self):
        def failed():
            raise OSError("network")
        report = watch.scan(self.data(), discovery=failed, read=lambda name: {})
        self.assertEqual(report["repositories_requested"], 1)
        self.assertEqual(report["coverage"], "partial")

    def test_discovery_pagination(self):
        pages = []
        def fetch(url):
            pages.append(url)
            return [{"full_name": "owner/fork" + str(i), "private": False} for i in range(100)] if len(pages) == 1 else []
        names, complete = watch.discover(fetch)
        self.assertEqual(len(names), 100)
        self.assertTrue(complete)
        self.assertEqual(len(pages), 2)

    def test_discovery_cap(self):
        names, complete = watch.discover(lambda url: [{"full_name": "owner/fork" + str(i), "private": False}
                                                       for i in range(100)])
        self.assertFalse(complete)
        self.assertEqual(len(names), 200)

    def test_known_sources_preserved_at_cap(self):
        additional = ["owner/fork" + str(i) for i in range(100)]
        report = watch.scan(self.data(), additional, discovery=lambda: ([], True), read=lambda name: {})
        self.assertTrue(report["repository_cap_reached"])
        self.assertEqual(report["repositories_requested"], watch.MAX_REPOS)
        self.assertTrue(any(r["repository"] == "Owner/Repo" for r in report["repositories"]))
        self.assertEqual(report["coverage"], "partial")


class ActivityWatchTests(unittest.TestCase):
    def row(self, **kw):
        return dict({"id": 1, "updated_at": "2026-11-30T12:00:00Z",
                     "state": "open", "number": 5}, **kw)

    def run_watch(self, pull=None, issue=None, comment=None, release=None, previous=None):
        def fetch(url):
            if "/pulls?" in url:
                return pull or []
            if "/issues/comments?" in url:
                return comment or []
            if "/issues?" in url:
                return issue or []
            if "/releases?" in url:
                return release or []
            raise AssertionError(url)
        return watch.activity_watch(["Owner/Repo"], previous, fetch)

    def test_initial_then_unchanged_then_changed_without_ref(self):
        first = self.run_watch(pull=[self.row()], comment=[self.row(body="old")])
        self.assertEqual({r["change"] for r in first["items"]}, {"unreviewed"})
        same = self.run_watch(pull=[self.row()], comment=[self.row(body="old")], previous=first)
        self.assertEqual({r["change"] for r in same["items"]}, {"unchanged"})
        changed = self.run_watch(pull=[self.row(state="closed", merged_at="2026-11-30T12:01:00Z")],
                                 comment=[self.row(body="new")], previous=first)
        self.assertEqual({r["change"] for r in changed["items"]}, {"changed"})
        self.assertEqual(next(r for r in changed["items"] if r["kind"] == "pull")["state"], "merged")
        self.assertNotIn("body", changed["items"][0])
        self.assertFalse(changed["source_modified"])

    def test_release_edit_and_pr_issue_separation(self):
        r = self.row(draft=False, prerelease=True, tag_name="v1", body="old")
        first = self.run_watch(issue=[self.row(pull_request={}), self.row(id=2, state="closed")], release=[r])
        self.assertEqual(len(first["items"]), 2)
        second = self.run_watch(issue=[self.row(id=2, state="open")],
                                release=[dict(r, body="new")], previous=first)
        self.assertEqual({x["change"] for x in second["items"]}, {"changed"})
        self.assertEqual(next(x for x in second["items"] if x["kind"] == "release")["state"], "prerelease")

    def test_bounded_pagination_and_dedup(self):
        calls = []
        def fetch(url):
            calls.append(url)
            return [self.row(id=i + 1) for i in range(30)] if "/pulls?" in url else []
        report = watch.activity_watch(["Owner/Repo", "owner/repo"], fetch=fetch)
        self.assertEqual(len(calls), 5)
        self.assertEqual(len(report["items"]), 30)
        self.assertEqual(report["coverage"], "partial")
        self.assertEqual(sum(not r["complete"] for r in report["endpoints"]), 1)

    def test_http_failure_does_not_claim_deletion(self):
        from urllib.error import HTTPError
        first = self.run_watch(pull=[self.row()])
        for code in (403, 429, 404):
            def fetch(url):
                raise HTTPError(url, code, "unavailable", None, None)
            report = watch.activity_watch(["Owner/Repo"], first, fetch)
            self.assertEqual(report["coverage"], "partial")
            self.assertEqual(report["items"], [])
            self.assertEqual({r["error"] for r in report["endpoints"]}, {code})

    def test_invalid_baseline_and_repository_bound(self):
        with self.assertRaises(ValueError):
            watch.activity_watch(["a/b"], {"items": [{"key": "x", "digest": "bad"}]})
        with self.assertRaises(ValueError):
            watch.activity_watch(["a/b", "c/d", "e/f", "g/h"])

