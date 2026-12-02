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
