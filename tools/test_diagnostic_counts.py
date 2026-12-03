import contextlib
import io
import json
from pathlib import Path
import tempfile
import unittest

from diagnostic_counts import MAX_BYTES, MAX_LINE, MAX_ROWS, main, summarize


STAMP = b"2026-12-03T12:34:56.789-03:00 "


class DiagnosticCountsTest(unittest.TestCase):
    def test_empty(self):
        result = summarize(b"")
        self.assertEqual(result["rows"], 0)
        self.assertEqual(sum(result["events"]["current"].values()), 0)

    def test_counts_and_retained_context(self):
        line = STAMP + b"[vgp] some message\n"
        result = summarize(line * 2 + b"[retained-context] " + line)
        self.assertEqual(result["events"]["current"]["vgp"], 2)
        self.assertEqual(result["events"]["retained"]["vgp"], 1)
        self.assertEqual(result["rows"], 3)

    def test_no_free_text_or_identifiers(self):
        secret = b"secret_TEST_123 account@example.invalid 123.456,-23.45"
        result = summarize(STAMP + b"[export-error] " + secret + b"\n" +
                           STAMP + b"[private-event] " + secret + b"\n" + secret)
        rendered = json.dumps(result)
        for value in ("secret_TEST_123", "example.invalid", "123.456", "private-event", "12:34:56"):
            self.assertNotIn(value, rendered)
        self.assertEqual(result["events"]["current"]["export-error"], 1)
        self.assertEqual((result["unknown"], result["malformed"]), (1, 1))

    def test_invalid_dates_and_oversized_row(self):
        result = summarize(b"2026-02-30T12:34:56.789Z [vgp] x\n" +
                           STAMP + b"[vgp] " + b"x" * MAX_LINE)
        self.assertEqual(result["malformed"], 2)
        self.assertEqual(result["events"]["current"]["vgp"], 0)

    def test_bounds(self):
        for raw in (b"x" * (MAX_BYTES + 1), b"\n" * (MAX_ROWS + 1), b"\xff"):
            with self.assertRaises(ValueError):
                summarize(raw)

    def test_crlf_and_no_final_newline(self):
        result = summarize(STAMP + b"[panel-closed] x\r\n" + STAMP + b"[panel-closed] y")
        self.assertEqual(result["events"]["current"]["panel-closed"], 2)

    def test_conservation_and_no_inference(self):
        result = summarize(STAMP + b"[export-start] x\n" + STAMP + b"[unknown] x\ninvalid\n")
        counted = sum(sum(g.values()) for g in result["events"].values())
        self.assertEqual(counted + result["unknown"] + result["malformed"], result["rows"])
        self.assertEqual(result["events"]["current"]["export-complete"], 0)
        self.assertIn("not verified", result["interpretation"])

    def test_cli_fails_closed(self):
        with tempfile.TemporaryDirectory() as root:
            path = Path(root) / "private_name.txt"
            path.write_bytes(b"\xff")
            out, err = io.StringIO(), io.StringIO()
            with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
                self.assertEqual(main([str(path)]), 2)
            self.assertEqual(out.getvalue(), "")
            self.assertNotIn("private_name", err.getvalue())


if __name__ == "__main__":
    unittest.main()
