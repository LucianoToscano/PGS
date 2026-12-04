"""Offline dispatch checks; no credentials, HTTP, or Discord delivery."""
import os
import sys
import unittest
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "tools"))
import discord_release

TAG = "v0.0.1"
BASE = discord_release.RELEASE_PREFIX
HOOK = "https://discord.com/api/webhooks/123456789012345678/fake_test_only"
CHANNEL = "123456789012345678"
ENV = {
    "PGS_DISCORD_RELEASE_WEBHOOK": HOOK,
    "PGS_DISCORD_CHANNEL_ID": CHANNEL,
    "GITHUB_REPOSITORY": discord_release.REPOSITORY,
    "GITHUB_TOKEN": "fake_test_only",
    "RELEASE_TAG": TAG,
}

def published(tag=TAG, **changes):
    name = "PGS." + tag + ".apk"
    prefix = BASE + "download/" + tag + "/"
    result = {
        "tag_name": tag, "html_url": BASE + "tag/" + tag,
        "published_at": "2026-01-01T00:00:00Z", "draft": False,
        "assets": [
            {"name": name, "size": 185000000, "browser_download_url": prefix + name},
            {"name": "SHA256SUMS.txt", "browser_download_url": prefix + "SHA256SUMS.txt"},
        ],
    }
    result.update(changes)
    return result

class DispatchTests(unittest.TestCase):
    def test_mismatched_tag_never_queries_webhook(self):
        with patch.dict(os.environ, ENV, clear=True), patch.object(
            discord_release, "request", return_value=published("v0.0.2")
        ) as request:
            with self.assertRaisesRegex(ValueError, "does not match"):
                discord_release.main()
            self.assertEqual(request.call_count, 1)
            self.assertIn("/releases/tags/" + TAG, request.call_args.args[0])

    def test_draft_or_unpublished_never_queries_webhook(self):
        for changes in ({"draft": True}, {"published_at": None}):
            with self.subTest(changes=changes), patch.dict(os.environ, ENV, clear=True), patch.object(
                discord_release, "request", return_value=published(**changes)
            ) as request:
                with self.assertRaises(ValueError):
                    discord_release.main()
                self.assertEqual(request.call_count, 1)

    def test_wrong_channel_never_posts(self):
        with patch.dict(os.environ, ENV, clear=True), patch.object(
            discord_release, "request", side_effect=[published(), {"channel_id": "0"}]
        ) as request:
            with self.assertRaisesRegex(ValueError, "another channel"):
                discord_release.main()
            self.assertEqual(request.call_count, 2)
            self.assertTrue(all("payload" not in call.kwargs for call in request.call_args_list))

    def test_confirmed_delivery_once_without_mentions(self):
        with patch.dict(os.environ, ENV, clear=True), patch.object(
            discord_release, "request", side_effect=[published(), {"channel_id": CHANNEL}, {"id": "1"}]
        ) as request:
            discord_release.main()
            self.assertEqual(request.call_count, 3)
            self.assertEqual(request.call_args.args[0], HOOK + "?wait=true")
            payload = request.call_args.kwargs["payload"]
            self.assertEqual(payload["allowed_mentions"], {"parse": []})
            self.assertNotIn("content", payload)

    def test_missing_receipt_no_automatic_retry(self):
        with patch.dict(os.environ, ENV, clear=True), patch.object(
            discord_release, "request", side_effect=[published(), {"channel_id": CHANNEL}, {}]
        ) as request:
            with self.assertRaisesRegex(ValueError, "did not confirm"):
                discord_release.main()
            self.assertEqual(request.call_count, 3)

    def test_missing_configuration_no_network(self):
        with patch.dict(os.environ, {}, clear=True), patch.object(discord_release, "request") as request:
            discord_release.main()
            request.assert_not_called()
