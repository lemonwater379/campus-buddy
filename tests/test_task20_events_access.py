#!/usr/bin/env python3
"""Read-only events API checks; --cases accepts a JSON array of case objects."""

import argparse
import fcntl
import json
import os
import urllib.error
import urllib.request


LOCK_PATH = (
    "/home/hatch/workspace/campus-buddy/daily-simulation/runs/"
    "2026-11-29/.backend-db-mutation.lock"
)
DENIED = "无权查看该参与记录"
BASE_URLS = ("http://127.0.0.1:8080", "http://127.0.0.1:8081")


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def positive_id(value):
    return type(value) is int and value > 0


def matches_id(value, expected):
    return (type(value) is int and value == expected) or (
        type(value) is str and value == str(expected)
    )


def load_cases(parser, path):
    try:
        with open(path, encoding="utf-8") as source:
            cases = json.load(source)
    except (OSError, ValueError, UnicodeError):
        parser.error("--cases must be a readable JSON array")
    if not isinstance(cases, list) or not cases:
        parser.error("--cases must contain at least one case")

    allowed = {"label", "participation_id", "token_env", "expect", "owner_id"}
    validated = []
    for index, case in enumerate(cases, 1):
        error = "case {}".format(index)
        if not isinstance(case, dict) or set(case) - allowed:
            parser.error(error + ": unsupported fields or invalid case object")
        if not isinstance(case.get("label"), str) or not case["label"].strip():
            parser.error(error + ": label is required")
        if not positive_id(case.get("participation_id")):
            parser.error(error + ": participation_id must be a positive integer")
        expect = case.get("expect")
        if expect not in ("allow", "deny", "unauthorized"):
            parser.error(error + ": expect must be allow, deny or unauthorized")
        if expect == "allow" and not positive_id(case.get("owner_id")):
            parser.error(error + ": allow requires a positive integer owner_id")
        if "owner_id" in case and not positive_id(case["owner_id"]):
            parser.error(error + ": owner_id must be a positive integer")

        token = None
        if expect == "unauthorized":
            if "token_env" in case:
                parser.error(error + ": anonymous unauthorized cases must omit token_env")
        else:
            name = case.get("token_env")
            if not isinstance(name, str) or not name.isascii() or not name.isidentifier():
                parser.error(error + ": token_env must name an environment variable")
            token = os.environ.get(name)
            if not token or any(character.isspace() for character in token):
                parser.error(error + ": token environment variable is missing or invalid")
        validated.append(dict(case, _token=token))
    return validated


def run_case(opener, base_url, case):
    headers = {"Accept": "application/json"}
    if case["_token"] is not None:
        headers["Authorization"] = "Bearer " + case["_token"]
    request = urllib.request.Request(
        base_url + "/api/v1/participations/{}/events".format(case["participation_id"]),
        headers=headers,
        method="GET",
    )
    status = 0
    raw = b""
    try:
        try:
            response = opener.open(request, timeout=15)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            status = response.code
            raw = response.read()
    except (urllib.error.URLError, OSError, ValueError):
        raw = b""

    try:
        payload = json.loads(raw.decode("utf-8"))
    except (ValueError, UnicodeError):
        payload = None
    envelope = payload if isinstance(payload, dict) else {}
    data = envelope.get("data")
    code = envelope.get("code")
    if type(code) not in (str, int):
        code = None

    if case["expect"] == "unauthorized":
        passed = status == 401
    elif case["expect"] == "deny":
        passed = (
            400 <= status < 500
            and status != 401
            and envelope.get("message") == DENIED
        )
    else:
        passed = (
            status == 200
            and isinstance(data, list)
            and all(
                isinstance(row, dict)
                and matches_id(row.get("participation_id"), case["participation_id"])
                and matches_id(row.get("user_id"), case["owner_id"])
                for row in data
            )
        )
    print(json.dumps({
        "label": base_url + " " + case["label"],
        "status": status,
        "code": code,
        "row_count": len(data) if isinstance(data, list) else None,
        "passed": passed,
    }, ensure_ascii=False))
    return passed


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--base-url", action="append", required=True, choices=BASE_URLS,
        help="Repeat to check both running database environments.",
    )
    parser.add_argument(
        "--cases", required=True,
        help="JSON array containing IDs, labels, expectations and token environment names.",
    )
    args = parser.parse_args()
    cases = load_cases(parser, args.cases)
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())
    failed = False
    try:
        os.makedirs(os.path.dirname(LOCK_PATH), exist_ok=True)
        with open(LOCK_PATH, "a+b") as lock:
            fcntl.flock(lock.fileno(), fcntl.LOCK_EX)
            for base_url in args.base_url:
                for case in cases:
                    if not run_case(opener, base_url, case):
                        failed = True
    except OSError:
        parser.exit(2, "Cannot acquire or maintain the shared database lock.\n")
    raise SystemExit(1 if failed else 0)


if __name__ == "__main__":
    main()
