"""Prints the test counts and the frontend coverage of the newest green CI run, for reports and slides.

Usage: python tools/ci-counts.py [--branch develop] [--run <id>]
Backend unit (Surefire), backend integration and functional (Failsafe shards), OCR engine, frontend unit
(Vitest) and e2e (Playwright shards), each with the job lines it was read from.
"""
import argparse
import collections
import re

from ci_logs import log_lines, runs

MAVEN = re.compile(r"Tests run: (\d+), Failures: \d+, Errors: \d+, Skipped: \d+$")
VITEST = re.compile(r"^\s+Tests\s+(\d+) passed")
PLAYWRIGHT = re.compile(r"^\s+(\d+) passed \(")
COVERAGE = re.compile(r"^(Statements|Branches|Functions|Lines)\s+:\s+([\d.]+%)")


def group(job):
    """Map a job name to the reported group."""
    for prefix, name in (("Backend Unit", "backend unit"), ("Backend Integration", "backend IT/FT"),
                         ("OCR Engine", "OCR engine"), ("Frontend Build", "frontend unit"),
                         ("Playwright E2E", "e2e")):
        if job.startswith(prefix):
            return name
    return None


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--branch", default="develop")
    parser.add_argument("--run", type=int)
    args = parser.parse_args()
    run_id = args.run or runs(args.branch, 1, "success")[0]["databaseId"]
    totals = collections.Counter()
    coverage = {}
    for job, text in log_lines(run_id):
        name = group(job)
        if not name:
            continue
        if (match := MAVEN.search(text)) and "[INFO] Tests run" in text and " in " not in text:
            totals[name] += int(match.group(1))
        elif name == "frontend unit" and (match := VITEST.match(text)):
            totals[name] += int(match.group(1))
        elif name == "e2e" and (match := PLAYWRIGHT.match(text)):
            totals[name] += int(match.group(1))
        elif name == "frontend unit" and (match := COVERAGE.match(text)):
            coverage[match.group(1)] = match.group(2)
    print(f"CI run {run_id}")
    for name in ("backend unit", "backend IT/FT", "OCR engine", "frontend unit", "e2e"):
        print(f"  {name:14} {totals[name]:6}")
    if coverage:
        print("  frontend coverage " + ", ".join(f"{k.lower()} {v}" for k, v in coverage.items()))


if __name__ == "__main__":
    main()
