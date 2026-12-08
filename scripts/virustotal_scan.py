#!/usr/bin/env python3
"""Scan release artifacts with VirusTotal and report the results.

Usage: VIRUSTOTAL_API_KEY=... python3 scripts/virustotal_scan.py dist/*.apk

Files up to 32 MiB use the direct upload endpoint; larger files go through
the /files/upload_url flow, per the VirusTotal API v3 docs. Each analysis is
polled until it completes. This scan is informational only: detections are
reported (with a link to each file's VirusTotal page) and never block a
release. Exit code is 0 once a report exists; 2 means the scan itself could
not run (missing key, API error, timeout). Writes vt-scan-report.json and,
when GITHUB_STEP_SUMMARY is set, a Markdown summary for the job page.

VT_API_BASE exists only so the flow can be exercised against a local mock.
"""
import hashlib
import json
import os
import sys
import time
import urllib.error
import urllib.request
import uuid

API_BASE = os.environ.get("VT_API_BASE", "https://www.virustotal.com/api/v3").rstrip("/")
API_KEY = os.environ.get("VIRUSTOTAL_API_KEY", "")
POLL_INTERVAL = int(os.environ.get("VT_POLL_INTERVAL_SEC", "10"))
TIMEOUT = int(os.environ.get("VT_TIMEOUT_SEC", "900"))
DIRECT_LIMIT = 32 * 1024 * 1024
REPORT = "vt-scan-report.json"


def api_request(method, url, data=None, headers=None, timeout=120):
    req = urllib.request.Request(url, data=data, method=method)
    req.add_header("x-apikey", API_KEY)
    for k, v in (headers or {}).items():
        req.add_header(k, v)
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode())


def multipart_body(path):
    boundary = "----vt" + uuid.uuid4().hex
    head = (
        f"--{boundary}\r\n"
        f'Content-Disposition: form-data; name="file"; filename="{os.path.basename(path)}"\r\n'
        "Content-Type: application/octet-stream\r\n\r\n"
    ).encode()
    with open(path, "rb") as fh:
        return boundary, head + fh.read() + f"\r\n--{boundary}--\r\n".encode()


def upload(path):
    size = os.path.getsize(path)
    boundary, body = multipart_body(path)
    headers = {"Content-Type": f"multipart/form-data; boundary={boundary}"}
    if size <= DIRECT_LIMIT:
        url = f"{API_BASE}/files"
    else:
        url = api_request("GET", f"{API_BASE}/files/upload_url")["data"]["upload_url"]
        # upload_url is a one-off presigned endpoint; API key header not needed.
        req = urllib.request.Request(url, data=body, method="POST")
        req.add_header("Content-Type", headers["Content-Type"])
        with urllib.request.urlopen(req, timeout=600) as resp:
            return json.loads(resp.read().decode())["data"]["id"]
    return api_request("POST", url, data=body, headers=headers, timeout=600)["data"]["id"]


def wait_for_analysis(analysis_id):
    deadline = time.time() + TIMEOUT
    while True:
        data = api_request("GET", f"{API_BASE}/analyses/{analysis_id}")["data"]
        status = data.get("attributes", {}).get("status", "")
        if status == "completed":
            return data["attributes"]["stats"]
        if time.time() > deadline:
            raise TimeoutError(f"analysis {analysis_id} not completed within {TIMEOUT}s (status={status})")
        print(f"  ...{status}, polling again in {POLL_INTERVAL}s")
        time.sleep(POLL_INTERVAL)


def main(argv):
    if not API_KEY:
        print("::error::VIRUSTOTAL_API_KEY is not set", file=sys.stderr)
        return 2
    if not argv:
        print("usage: virustotal_scan.py <artifact>...", file=sys.stderr)
        return 2

    def sha256_of(path):
        h = hashlib.sha256()
        with open(path, "rb") as fh:
            for chunk in iter(lambda: fh.read(1 << 20), b""):
                h.update(chunk)
        return h.hexdigest()

    results = []
    for path in argv:
        print(f"Scanning {path} ({os.path.getsize(path)} bytes) on VirusTotal...")
        analysis_id = upload(path)
        stats = wait_for_analysis(analysis_id)
        detections = stats.get("malicious", 0) + stats.get("suspicious", 0)
        verdict = "detected" if detections > 0 else "clean"
        sha256 = sha256_of(path)
        results.append({"file": os.path.basename(path), "analysis_id": analysis_id,
                        "sha256": sha256,
                        "virustotal_url": f"https://www.virustotal.com/gui/file/{sha256}",
                        "stats": stats, "detections": detections, "verdict": verdict})
        print(f"  {verdict}: malicious={stats.get('malicious', 0)} suspicious={stats.get('suspicious', 0)} "
              f"harmless={stats.get('harmless', 0)} undetected={stats.get('undetected', 0)}")

    with open(REPORT, "w") as fh:
        json.dump(results, fh, indent=2)

    summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_path:
        lines = ["## VirusTotal scan", "", "| File | Malicious | Suspicious | Harmless | Undetected | Verdict |",
                 "|---|---|---|---|---|---|"]
        for r in results:
            s = r["stats"]
            lines.append(f"| {r['file']} | {s.get('malicious', 0)} | {s.get('suspicious', 0)} | "
                         f"{s.get('harmless', 0)} | {s.get('undetected', 0)} | {r['verdict']} |")
        with open(summary_path, "a") as fh:
            fh.write("\n".join(lines) + "\n")

    print("VirusTotal scan completed (informational; detections never block a release).")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main(sys.argv[1:]))
    except urllib.error.HTTPError as e:
        print(f"::error::VirusTotal API HTTP {e.code}: {e.read().decode(errors='replace')[:500]}", file=sys.stderr)
        sys.exit(2)
    except Exception as e:  # network, timeout, malformed response
        print(f"::error::VirusTotal scan failed: {e}", file=sys.stderr)
        sys.exit(2)
