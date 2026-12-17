"""Export public third-party Maven coordinates from dependency:tree and optionally read OSV batch results."""
import json
import sys
from pathlib import Path

packages = set()

def walk(node):
    if node["scope"] == "test":
        return
    if node["groupId"] != "io.github.ep1401.eventguard":
        packages.add((node["groupId"] + ":" + node["artifactId"], node["version"]))
    for child in node.get("children", []):
        walk(child)

for artifact in ["core", "hook", "junit", "spring"]:
    walk(json.loads(Path("eventguard-" + artifact + "/target/dependencies.json").read_text()))
queries = [{"package": {"ecosystem": "Maven", "name": name}, "version": version}
           for name, version in sorted(packages)]
if len(sys.argv) == 1:
    print(json.dumps({"queries": queries}))
else:
    results = json.loads(Path(sys.argv[1]).read_text())["results"]
    if len(results) != len(queries) or any("next_page_token" in r for r in results):
        raise SystemExit("Incomplete OSV results")
    print(len(results), "third-party coordinates")
    for entry, result in zip(queries, results):
        if result.get("vulns"):
            print(entry["package"]["name"], entry["version"], sorted(v["id"] for v in result["vulns"]))
