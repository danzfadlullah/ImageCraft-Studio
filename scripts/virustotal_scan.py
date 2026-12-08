#!/usr/bin/env python3
"""Scan release artifacts with VirusTotal and assess any detections.

Usage: VIRUSTOTAL_API_KEY=... python3 scripts/virustotal_scan.py dist/*.apk

Flow per artifact: upload (direct, or via /files/upload_url above 32 MiB),
poll the analysis to completion, then assess the per-engine results:

- clean                -> nothing to report beyond the VirusTotal link
- false_positive_likely -> generic/heuristic names, no agreement on a specific
                           malware family, no corroboration from established
                           engines. Reported with a false-positive explanation.
- real_threat          -> specific malware names corroborated by established
                           engines (several detections, a shared specific
                           family, or strong malware keywords from established
                           engines). The release is cancelled (exit 1) and a
                           source-code audit of high-risk API patterns is
                           attached to the workflow log/summary.

Detection counts never go into the GitHub Release body — only a per-file
link to https://www.virustotal.com/gui/file/<sha256> plus, for likely false
positives, a short qualitative explanation. Counts stay in the workflow
log/summary. A scan that itself fails (API error, quota, timeout) does not
block a release either; it is reported as scan_failed.

VT_API_BASE exists only so the flow can be exercised against a local mock.
The adjudication is a transparent heuristic, not a proof of safety: a
real_threat verdict always deserves human investigation of the linked
VirusTotal page before anything is dismissed.
"""
import hashlib
import json
import os
import re
import sys
import time
import urllib.error
import urllib.request
import uuid
from collections import Counter

API_BASE = os.environ.get("VT_API_BASE", "https://www.virustotal.com/api/v3").rstrip("/")
API_KEY = os.environ.get("VIRUSTOTAL_API_KEY", "")
POLL_INTERVAL = int(os.environ.get("VT_POLL_INTERVAL_SEC", "20"))  # free tier allows ~4 req/min
TIMEOUT = int(os.environ.get("VT_TIMEOUT_SEC", "900"))
DIRECT_LIMIT = 32 * 1024 * 1024
REPORT = "vt-scan-report.json"
SOURCE_DIR = os.environ.get("VT_AUDIT_SOURCE_DIR", "app/src/main/java")

REPUTABLE_ENGINES = {
    "Kaspersky", "BitDefender", "ESET-NOD32", "Avast", "AVG", "Norton",
    "Sophos", "TrendMicro", "McAfee", "Microsoft", "DrWeb", "F-Secure",
    "Fortinet", "GData", "CrowdStrike", "Malwarebytes", "Symantec", "Emsisoft",
}
GENERIC_TOKENS = (
    "generic", "heur", "ml.", "machinelearning", "virtool", "pua", "pup",
    "riskware", "debug", "unsigned", "adware", "gen.", "variant", "hacktool",
    "risktool", "application.",
)
STRONG_TOKENS = (
    "trojan", "spyware", "backdoor", "ransom", "locker", "stealer", "banker",
    "rootkit", "keylogger", "botnet", "coinminer", "worm",
)
FAMILY_STOPWORDS = {"android", "trojan", "generic", "application", "a", "the"}

# High-risk surfaces a maintainer should eyeball when a real_threat verdict
# fires. Informational only — hits are review prompts, not proof of malware.
AUDIT_PATTERNS = [
    ("dynamic code loading", r"DexClassLoader|PathClassLoader|InMemoryDexClassLoader"),
    ("shell command execution", r"Runtime\.getRuntime\(\)\.exec|ProcessBuilder\("),
    ("SMS access", r"SmsManager|Telephony\.Sms"),
    ("accessibility automation surface", r"AccessibilityService"),
    ("device admin / lock task", r"DevicePolicyManager|startLockTask"),
    ("package installation", r"PackageInstaller|ACTION_INSTALL_PACKAGE|REQUEST_INSTALL_PACKAGES"),
    ("native library from absolute path", r'System\.load\(\s*"/'),
    ("hidden API reflection", r'Class\.forName\("(sun\.|com\.android\.internal)'),
    ("device identifiers", r"getDeviceId\(|getImei\("),
    ("arbitrary-data crypto surface (review only)", r"Cipher\.getInstance"),
]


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


def sha256_of(path):
    h = hashlib.sha256()
    with open(path, "rb") as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def _extract(resp, what):
    """Pull a field out of a VirusTotal response without assuming its shape.

    The upload_url exchange does not return the same envelope as the files
    endpoint on every account tier (observed in CI: data is a bare string),
    so accept data.<key>, a bare-string data, or a top-level key.
    """
    data = resp.get("data") if isinstance(resp, dict) else None
    if isinstance(data, dict) and what in data:
        return data[what]
    if isinstance(data, str) and what == "upload_url":
        return data
    if isinstance(resp, dict) and what in resp:
        return resp[what]
    raise RuntimeError(f"unexpected VirusTotal response shape for {what}: keys={list(resp) if isinstance(resp, dict) else type(resp).__name__}")


def upload(path):
    boundary, body = multipart_body(path)
    headers = {"Content-Type": f"multipart/form-data; boundary={boundary}"}
    if os.path.getsize(path) <= DIRECT_LIMIT:
        url = f"{API_BASE}/files"
    else:
        url = _extract(api_request("GET", f"{API_BASE}/files/upload_url"), "upload_url")
        # The upload_url POST also requires the API key header (observed 401 without it).
        req = urllib.request.Request(url, data=body, method="POST")
        req.add_header("x-apikey", API_KEY)
        req.add_header("Content-Type", headers["Content-Type"])
        with urllib.request.urlopen(req, timeout=600) as resp:
            return _extract(json.loads(resp.read().decode()), "id")
    return _extract(api_request("POST", url, data=body, headers=headers, timeout=600), "id")


def fetch_existing_report(sha256):
    """Return (stats, results) if VirusTotal already analyzed this exact file.

    Saves an upload (and its quota) on rebuilds with identical content.
    Returns None when the hash is unknown (HTTP 404); other errors propagate.
    """
    try:
        data = api_request("GET", f"{API_BASE}/files/{sha256}")["data"]
    except urllib.error.HTTPError as e:
        if e.code == 404:
            return None
        raise
    attrs = data.get("attributes", {}) if isinstance(data, dict) else {}
    stats, results = attrs.get("last_analysis_stats"), attrs.get("last_analysis_results")
    if isinstance(stats, dict) and isinstance(results, dict):
        return stats, results
    return None


def wait_for_analysis(analysis_id):
    deadline = time.time() + TIMEOUT
    interval = float(POLL_INTERVAL)
    while True:
        try:
            data = api_request("GET", f"{API_BASE}/analyses/{analysis_id}")["data"]
        except urllib.error.HTTPError as e:
            if e.code != 429 or time.time() > deadline:
                raise
            retry_after = float(e.headers.get("Retry-After", interval)) if e.headers else interval
            wait_s = max(interval, min(retry_after, 120.0))
            print(f"  ...rate limited (429), waiting {wait_s:.0f}s")
            time.sleep(wait_s)
            continue
        attrs = data.get("attributes", {}) if isinstance(data, dict) else {}
        if attrs.get("status") == "completed":
            return attrs.get("stats", {}), attrs.get("results", {})
        if time.time() > deadline:
            raise TimeoutError(f"analysis {analysis_id} not completed within {TIMEOUT}s (status={attrs.get('status')})")
        print(f"  ...{attrs.get('status')}, polling again in {interval:.0f}s")
        time.sleep(interval)
        interval = min(interval * 1.5, 60.0)  # back off: fewer requests, negligible latency cost


def is_generic(result):
    low = (result or "").lower()
    return any(t in low for t in GENERIC_TOKENS)


def assess(detections):
    """detections: [{"engine": str, "result": str}] with category == malicious."""
    if not detections:
        return "clean", []
    specific = [d for d in detections if not is_generic(d["result"])]
    reputable = [d for d in detections if d["engine"] in REPUTABLE_ENGINES]
    strong = [d for d in specific if any(t in d["result"].lower() for t in STRONG_TOKENS)]
    tokens = Counter(
        tok for d in specific
        for tok in re.findall(r"[a-z]+", d["result"].lower())
        if len(tok) >= 4 and tok not in FAMILY_STOPWORDS
    )
    shared = [t for t, c in tokens.items() if c >= 2]

    reasons = []
    if strong:
        reasons.append("specific (non-generic) malware names are reported")
    if shared:
        reasons.append("multiple engines agree on the same specific detection name")
    if len(reputable) >= 3:
        reasons.append("several established antivirus engines report a detection")

    if (len(reputable) >= 3
            or (shared and reputable)
            or (strong and len(reputable) >= 2)):
        return "real_threat", reasons

    if not specific:
        reasons.append("detection names are generic/heuristic rather than a specific malware family")
    elif not reputable:
        reasons.append("no established antivirus engine reports a specific threat")
    else:
        reasons.append("established-engine detections do not agree on a specific malware family")
    return "false_positive_likely", reasons


def source_audit():
    """Evidence for a human reviewer when assess() says real_threat."""
    findings = []
    if not os.path.isdir(SOURCE_DIR):
        return [f"audit skipped: {SOURCE_DIR} not found (run from the repository root)"]
    compiled = [(label, re.compile(pat)) for label, pat in AUDIT_PATTERNS]
    for root, _dirs, files in os.walk(SOURCE_DIR):
        for name in files:
            if not name.endswith((".kt", ".java")):
                continue
            path = os.path.join(root, name)
            try:
                lines = open(path, encoding="utf-8", errors="replace").read().splitlines()
            except OSError:
                continue
            for lineno, line in enumerate(lines, 1):
                for label, pat in compiled:
                    if pat.search(line):
                        findings.append(f"{path}:{lineno} [{label}] {line.strip()[:160]}")
    return findings or ["no high-risk API patterns found in app sources"]


def main(argv):
    if not API_KEY:
        print("::error::VIRUSTOTAL_API_KEY is not set", file=sys.stderr)
        return 2
    if not argv:
        print("usage: virustotal_scan.py <artifact>...", file=sys.stderr)
        return 2

    results = []
    for path in argv:
        sha256 = sha256_of(path)
        entry = {"file": os.path.basename(path), "sha256": sha256,
                 "virustotal_url": f"https://www.virustotal.com/gui/file/{sha256}"}
        print(f"Scanning {path} ({os.path.getsize(path)} bytes) on VirusTotal...")
        try:
            existing = fetch_existing_report(sha256)
            if existing is not None:
                stats, engine_results = existing
                analysis_id = f"cached:{sha256[:12]}"
                print("  already analyzed by VirusTotal; reusing its report (no upload)")
            else:
                analysis_id = upload(path)
                stats, engine_results = wait_for_analysis(analysis_id)
            if isinstance(engine_results, list):  # defensive: some shapes use a list
                engine_results = {r.get("engine_name", "?"): r for r in engine_results if isinstance(r, dict)}
            elif not isinstance(engine_results, dict):
                engine_results = {}
            if not isinstance(stats, dict):
                stats = {}
            detections = [{"engine": e, "result": r.get("result") or ""}
                          for e, r in engine_results.items() if r.get("category") == "malicious"]
            verdict, reasons = assess(detections)
            entry.update({"analysis_id": analysis_id, "stats": stats, "verdict": verdict,
                          "reasons": reasons,
                          "detections": detections})
            print(f"  {verdict}: malicious={stats.get('malicious', 0)} suspicious={stats.get('suspicious', 0)} "
                  f"harmless={stats.get('harmless', 0)} undetected={stats.get('undetected', 0)}")
            for d in detections:  # workflow log only; never the release page
                print(f"  detected by {d['engine']}: {d['result']}")
            for reason in reasons:
                print(f"  reason: {reason}")
        except Exception as e:  # API/quota/timeout: report, never block on it
            entry.update({"verdict": "scan_failed", "error": str(e)[:300], "reasons": []})
            print(f"  scan_failed: {e}", file=sys.stderr)
            import traceback
            traceback.print_exc()  # workflow log only; keeps surprises debuggable
        results.append(entry)

    real = [r for r in results if r["verdict"] == "real_threat"]
    audit_lines = source_audit() if real else []

    with open(REPORT, "w") as fh:
        json.dump(results, fh, indent=2)

    summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_path:
        lines = ["## VirusTotal scan", "",
                 "| File | Verdict | Malicious | Suspicious | Harmless | Undetected |",
                 "|---|---|---|---|---|---|"]
        for r in results:
            s = r.get("stats", {})
            lines.append(f"| {r['file']} | {r['verdict']} | {s.get('malicious', '-')} | "
                         f"{s.get('suspicious', '-')} | {s.get('harmless', '-')} | {s.get('undetected', '-')} |")
        if audit_lines:
            lines += ["", "### Source audit (real-threat verdict)", "", "```"] + audit_lines + ["```"]
        with open(summary_path, "a") as fh:
            fh.write("\n".join(lines) + "\n")

    if real:
        print("::error::VirusTotal assessment: REAL THREAT suspected — cancelling the release. "
              "Engine-level detail and the source audit are in the job log/summary above.", file=sys.stderr)
        for line in audit_lines:
            print(f"  AUDIT {line}")
        return 1
    print("VirusTotal scan completed (false positives, if any, are explained on the release page; "
          "scan failures never block a release).")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main(sys.argv[1:]))
    except urllib.error.HTTPError as e:
        print(f"::error::VirusTotal API HTTP {e.code}: {e.read().decode(errors='replace')[:500]}", file=sys.stderr)
        sys.exit(2)
