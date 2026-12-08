"""Lists the Playwright tests that CI reported as flaky (failed, then passed on a retry) in recent runs.

Usage: python tools/ci-flaky.py [--branch develop] [--runs 20]
Prints each flaky test with the number of runs it was flaky in, most frequent first.
"""
import argparse
import collections
import re

from ci_logs import log_lines, runs

COUNT = re.compile(r"^\s*(\d+) flaky\s*$")
TEST = re.compile(r"^\s+(\[[^\]]+\] › .+)$")


def flaky_tests(run_id):
    """Return the set of flaky test titles of one run."""
    found, reading = set(), False
    for _job, text in log_lines(run_id):
        if COUNT.match(text):
            reading = True
            continue
        match = TEST.match(text) if reading else None
        if match:
            found.add(re.sub(r":\d+:\d+ ›", " ›", match.group(1)).strip())
        else:
            reading = False
    return found


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--branch", default="develop")
    parser.add_argument("--runs", type=int, default=20)
    args = parser.parse_args()
    selected = [r for r in runs(args.branch, args.runs) if r["conclusion"] in ("success", "failure")]
    counts = collections.Counter()
    for run in selected:
        counts.update(flaky_tests(run["databaseId"]))
    print(f"{len(selected)} runs of {args.branch}; {len(counts)} flaky tests")
    for title, n in counts.most_common():
        print(f"{n:3}  {title}")


if __name__ == "__main__":
    main()
