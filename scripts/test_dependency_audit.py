"""Offline checks preventing false-clean dependency audits; author: zshuo336@gmail.com."""
import importlib.util
import io
import json
import sys
import tempfile
import unittest
import urllib.error
from pathlib import Path
from unittest.mock import patch

spec = importlib.util.spec_from_file_location("dependency_audit", Path(__file__).with_name("check-dependencies.py"))
audit = importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)


class DependencyAuditTest(unittest.TestCase):
    def setUp(self):
        self.folder = tempfile.TemporaryDirectory()
        self.addCleanup(self.folder.cleanup)
        self.sbom = Path(self.folder.name) / "bom.json"
        self.output = Path(self.folder.name) / "result.json"
        self.sbom.write_text(json.dumps({"components": [
            {"group": "merak.fsm", "name": "own", "version": "1"},
            {"group": "org.example", "name": "library", "version": "1"}]}))

    def response(self, result):
        return io.BytesIO(json.dumps(result).encode())

    def test_clean_complete_response(self):
        with patch.object(audit.urllib.request, "urlopen", return_value=self.response({"results": [{}]})):
            self.assertEqual(audit.audit(self.sbom, self.output), 0)
        report = json.loads(self.output.read_text())
        self.assertEqual(report["status"], "complete")
        self.assertEqual(report["queried_components"], 1)
        self.assertEqual(report["matched_components"], 0)

    def test_advisory_match_is_nonzero(self):
        with patch.object(audit.urllib.request, "urlopen", return_value=self.response({"results": [{"vulns": [{"id": "TEST-ADVISORY"}]}]})):
            self.assertEqual(audit.audit(self.sbom, self.output), 1)
        self.assertEqual(json.loads(self.output.read_text())["matched_components"], 1)

    def test_incomplete_response_is_not_clean(self):
        with patch.object(audit.urllib.request, "urlopen", return_value=self.response({"results": []})):
            with self.assertRaises(ValueError):
                audit.audit(self.sbom, self.output)

    def test_network_failure_replaces_stale_clean_report(self):
        self.output.write_text('{"status":"complete","matched_components":0}')
        arguments = ["audit", "--sbom", str(self.sbom), "--output", str(self.output)]
        with patch.object(sys, "argv", arguments), patch.object(audit.urllib.request, "urlopen", side_effect=urllib.error.URLError("offline")):
            self.assertEqual(audit.main(), 2)
        self.assertEqual(json.loads(self.output.read_text())["status"], "incomplete")


if __name__ == "__main__":
    unittest.main()
