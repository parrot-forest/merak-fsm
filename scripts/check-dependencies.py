#!/usr/bin/env python3
"""Match Maven SBOM coordinates against OSV; author: zshuo336@gmail.com."""
import argparse
import json
import sys
import urllib.error
import urllib.request
from datetime import datetime, timezone
from pathlib import Path


def audit(sbom_path, output_path):
    bom = json.loads(sbom_path.read_text(encoding="utf-8"))
    components = {
        (c["group"], c["name"], c["version"])
        for c in bom.get("components", [])
        if c.get("group") and c.get("group") != "merak.fsm" and c.get("version")
    }
    if not components:
        raise ValueError("No third-party Maven components found; refusing an empty audit")
    packages = sorted(components)
    observations = []
    for start in range(0, len(packages), 100):
        batch = packages[start:start + 100]
        queries = [{"package": {"ecosystem": "Maven", "name": group + ":" + name},
                    "version": version} for group, name, version in batch]
        request = urllib.request.Request(
            "https://api.osv.dev/v1/querybatch",
            data=json.dumps({"queries": queries}).encode("utf-8"),
            headers={"Content-Type": "application/json"}, method="POST")
        with urllib.request.urlopen(request, timeout=30) as response:
            results = json.load(response)["results"]
        if len(results) != len(batch) or any(r.get("next_page_token") for r in results):
            raise ValueError("Incomplete OSV response; cannot report a clean audit")
        for (group, name, version), result in zip(batch, results):
            observations.append({"package": group + ":" + name, "version": version,
                                 "advisories": sorted(v["id"] for v in result.get("vulns", []))})
    matches = [r for r in observations if r["advisories"]]
    report = {"status": "complete", "author": "zshuo336@gmail.com", "queried_at_utc": datetime.now(timezone.utc).isoformat(),
              "source": "https://api.osv.dev/v1/querybatch", "sbom": str(sbom_path),
              "scope": "Third-party Maven coordinates exported in this SBOM; excludes own modules. Not an exploitability assessment or build-plugin audit.",
              "queried_components": len(packages), "matched_components": len(matches),
              "components": observations}
    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"OSV advisory matching: {len(packages)} components, {len(matches)} matched components")
    for match in matches:
        print(match["package"], match["version"], ", ".join(match["advisories"]))
    return 1 if matches else 0


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sbom", type=Path, default=Path("target/bom.json"))
    parser.add_argument("--output", type=Path, default=Path("target/dependency-audit.json"))
    arguments = parser.parse_args()
    try:
        return audit(arguments.sbom, arguments.output)
    except (OSError, ValueError, KeyError, urllib.error.URLError) as error:
        arguments.output.parent.mkdir(parents=True, exist_ok=True)
        arguments.output.write_text(json.dumps({"status": "incomplete", "author": "zshuo336@gmail.com",
            "queried_at_utc": datetime.now(timezone.utc).isoformat(), "error": str(error)}, indent=2) + "\n", encoding="utf-8")
        print(f"Dependency audit did not complete: {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
