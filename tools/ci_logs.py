"""Shared helpers of ci-flaky.py and ci-counts.py: list CI runs and read their job logs through the gh CLI."""
import json
import re
import subprocess

ANSI = re.compile(r"\x1b\[[0-9;]*m|\^\[\[[0-9;]*m")
WORKFLOW = "ci-cd.yml"


def runs(branch, limit, status=None):
    """Return the newest CI runs of the branch as dicts with databaseId, headSha, conclusion and createdAt."""
    cmd = ["gh", "run", "list", "--workflow", WORKFLOW, "--limit", str(limit),
           "--json", "databaseId,headSha,conclusion,createdAt,headBranch"]
    if branch:
        cmd += ["--branch", branch]
    if status:
        cmd += ["--status", status]
    return json.loads(subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", check=True).stdout)


def log_lines(run_id):
    """Yield (job, text) for every line of the run log, colour codes and timestamps removed."""
    out = subprocess.run(["gh", "run", "view", str(run_id), "--log"], capture_output=True, text=True,
                         encoding="utf-8", errors="replace").stdout
    for line in out.splitlines():
        parts = line.split("\t", 2)
        if len(parts) < 3:
            continue
        text = ANSI.sub("", parts[2]).lstrip("﻿")
        text = re.sub(r"^\d{4}-\d\d-\d\dT[\d:.]+Z ?", "", text)
        yield parts[0], text
