"""Offline ranking regression check. Builds a separate dictionary, never edits the baseline."""
import hashlib
import json
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "build/ranking"


def summaries(report):
    results = {}
    for dataset in ("curated", "sampled"):
        section = report.split(f"# {dataset} summary\n", 1)[1].split("\n\n", 1)[0]
        header, *rows = section.splitlines()
        for row in rows:
            fields = dict(zip(header.split("\t"), row.split("\t"), strict=True))
            if fields["key_bucket"] == "all":
                results[f"{dataset}/{fields['kind']}"] = [
                    int(fields[k]) for k in ("cases", "top1_hits", "top3_hits", "returned_hits")
                ]
    return results


def check(baseline, actual):
    if baseline["groups"].keys() != actual.keys():
        raise SystemExit("Ranking groups changed. Review the corpus and baseline together.")
    errors = []
    for group, values in actual.items():
        minimum = baseline["groups"][group]["minimum"]
        if values[0] != minimum[0] or any(a < b for a, b in zip(values[1:], minimum[1:], strict=True)):
            errors.append(f"{group}: {values}, required {minimum}")
    if errors:
        raise SystemExit("Ranking regression (cases, top1, top3, returned):\n" + "\n".join(errors))


def main():
    baseline = json.loads((ROOT / "engine/eval/baseline.json").read_text(encoding="utf-8"))
    for name, expected in baseline["sha256_lf"].items():
        text = (ROOT / name).read_text(encoding="utf-8")
        if hashlib.sha256(text.encode("utf-8")).hexdigest() != expected:
            raise SystemExit(f"{name} changed. Re-evaluate both engines on the same corpus before updating the baseline.")

    OUT.mkdir(parents=True, exist_ok=True)
    subprocess.run([sys.executable, "tools/build_emoji_catalog.py", "data_sources/emoji", OUT / "emoji"],
                   cwd=ROOT, check=True)
    cargo = ["cargo", "run", "--manifest-path", "engine/Cargo.toml", "--offline", "--locked", "--release", "--bin"]
    dictionary = OUT / "check.dict"
    report = OUT / "report.tsv"
    subprocess.run([*cargo, "dictgen", "--", ROOT, dictionary, OUT / "emoji/catalog.tsv"], cwd=ROOT, check=True)
    subprocess.run([*cargo, "evaluate", "--", report, "--check", dictionary], cwd=ROOT, check=True)
    check(baseline, summaries(report.read_text(encoding="utf-8")))
    print(f"Ranking and first-choice stability checks passed. Report: {report}")


if __name__ == "__main__":
    main()
