#!/usr/bin/env python3
"""Safe one-shot GitHub storage cleanup for Onda Player.

Keeps recovery builds, the two newest artifacts per name/branch, and all artifacts
created in the last 48 hours. Deletes only one verified duplicate prerelease.
"""
import datetime as dt
import json
import os
import re
import sys
import time
import urllib.error
import urllib.request

REPO = os.environ["GITHUB_REPOSITORY"]
TOKEN = os.environ["GH_TOKEN"]
NOW = dt.datetime.now(dt.timezone.utc)
RECENT = NOW - dt.timedelta(hours=48)
CACHE_CUTOFF = NOW - dt.timedelta(days=7)
MILESTONE = re.compile(r"build42|recovery|stable|backup|histor|hist[oó]ric|reverb|rescue|golden", re.I)
errors = []

def request(path, method="GET"):
    req = urllib.request.Request(
        "https://api.github.com" + path,
        headers={
            "Authorization": "Bearer " + TOKEN,
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "onda-storage-cleanup",
        },
        method=method,
    )
    try:
        with urllib.request.urlopen(req, timeout=45) as response:
            raw = response.read()
            return json.loads(raw) if raw else {}
    except urllib.error.HTTPError as e:
        raise RuntimeError(f"{method} {path}: HTTP {e.code}") from e

def collection(path, key):
    page = 1
    while True:
        sep = "&" if "?" in path else "?"
        data = request(f"{path}{sep}per_page=100&page={page}")
        items = data if isinstance(data, list) else data.get(key, [])
        yield from items
        if len(items) < 100:
            break
        page += 1

def timestamp(value):
    return dt.datetime.fromisoformat(value.replace("Z", "+00:00"))

def remove(path, label):
    try:
        request(path, "DELETE")
        print("REMOVIDO:", label)
        time.sleep(0.20)
        return True
    except Exception as e:
        errors.append(f"{label}: {e}")
        print("ERRO:", label, e)
        return False

artifacts = list(collection(f"/repos/{REPO}/actions/artifacts", "artifacts"))
groups = {}
for item in artifacts:
    branch = (item.get("workflow_run") or {}).get("head_branch") or "_desconhecida_"
    groups.setdefault((item["name"], branch), []).append(item)
keep_ids = set()
for group in groups.values():
    group.sort(key=lambda a: a["created_at"], reverse=True)
    keep_ids.update(item["id"] for item in group[:2])

deleted_artifact_bytes = 0
deleted_artifacts = 0
for item in artifacts:
    name = item["name"]
    head = (item.get("workflow_run") or {}).get("head_branch") or ""
    if (item.get("expired") or item["id"] in keep_ids or
        timestamp(item["created_at"]) >= RECENT or
        MILESTONE.search(name) or MILESTONE.search(head)):
        continue
    if remove(f"/repos/{REPO}/actions/artifacts/{item['id']}", f"artefato {item['id']} ({name})"):
        deleted_artifact_bytes += item.get("size_in_bytes", 0)
        deleted_artifacts += 1

caches = list(collection(f"/repos/{REPO}/actions/caches", "actions_caches"))
deleted_cache_bytes = 0
deleted_caches = 0
for item in caches:
    last_access = item.get("last_accessed_at")
    if not last_access or timestamp(last_access) >= CACHE_CUTOFF:
        continue
    if remove(f"/repos/{REPO}/actions/caches/{item['id']}", f"cache {item['id']}"):
        deleted_cache_bytes += item.get("size_in_bytes", 0)
        deleted_caches += 1

releases = list(collection(f"/repos/{REPO}/releases", "releases"))
by_tag = {item["tag_name"]: item for item in releases}
duplicate = by_tag.get("apk-codex-onda-online-catalogo")
original = by_tag.get("apk-codex-onda-online-youtube")
deleted_release_bytes = 0
if duplicate and original and duplicate.get("prerelease") and original.get("prerelease"):
    def target_asset(release):
        return next((x for x in release.get("assets", []) if x["name"] == "Onda-Online-8cfdca5.apk"), None)
    a, b = target_asset(duplicate), target_asset(original)
    if a and b and a["size"] == b["size"] == 15695977 and duplicate["id"] == 439435115:
        if remove(f"/repos/{REPO}/releases/{duplicate['id']}", "release duplicada apk-codex-onda-online-catalogo"):
            deleted_release_bytes = sum(x.get("size", 0) for x in duplicate["assets"])
    else:
        print("SKIP: release parecida, mas identidade da duplicata nao confere")
else:
    print("SKIP: release duplicada ja removida ou nao verificavel")

total = deleted_artifact_bytes + deleted_cache_bytes + deleted_release_bytes
lines = [
    "## Secagem de armazenamento do Onda",
    f"- Artefatos examinados: {len(artifacts)}; removidos: {deleted_artifacts}; liberados: {deleted_artifact_bytes / 1e6:.2f} MB",
    f"- Caches examinados: {len(caches)}; removidos: {deleted_caches}; liberados: {deleted_cache_bytes / 1e6:.2f} MB",
    f"- Duplicata de release removida: {'sim' if deleted_release_bytes else 'nao'}; liberados: {deleted_release_bytes / 1e6:.2f} MB",
    f"- **Total aproximado liberado: {total / 1e6:.2f} MB**",
    "- Preservados: releases historicos, Build42, recuperacoes, duas copias recentes por nome/branch e artefatos das ultimas 48 horas.",
]
if errors:
    lines.extend(["", "### Erros"] + ["- " + e for e in errors])
summary = "\n".join(lines) + "\n"
print(summary)
summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
if summary_path:
    with open(summary_path, "a", encoding="utf-8") as out:
        out.write(summary)
if errors:
    sys.exit(1)
