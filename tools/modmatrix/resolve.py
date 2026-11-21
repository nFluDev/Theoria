#!/usr/bin/env python3
"""Modrinth'te bir adı ara, her sonucun NeoForge 26.3 sürümü var mı göster (Faz 13 araştırma yardımcısı).
  SSL_CERT_FILE=/etc/ssl/cert.pem python3 -I tools/modmatrix/resolve.py "ftb ultimine" "sethome"
"""
import json, sys, time, urllib.parse, urllib.request
UA = {"User-Agent": "theoria-mod-research/0.1"}
def get(path):
    return json.load(urllib.request.urlopen(urllib.request.Request("https://api.modrinth.com/v2" + path, headers=UA), timeout=30))
q26 = urllib.parse.urlencode({"game_versions": json.dumps(["26.3"]), "loaders": json.dumps(["neoforge"])})
for query in sys.argv[1:]:
    hits = get("/search?" + urllib.parse.urlencode({"query": query, "facets": json.dumps([["project_type:mod"]]), "limit": 5, "index": "relevance"}))["hits"]
    print(f"## {query}")
    for h in hits[:4]:
        try:
            vs = get(f"/project/{h['slug']}/version?{q26}")
        except Exception:
            vs = []
        v = vs[0] if vs else None
        tag = f"✓ {v['version_number'][:28]} ({v['version_type']}, {v['date_published'][:10]})" if v else "✗ no 26.3 neoforge"
        print(f"  {h['slug']:34} {h['downloads']:>11,} {tag} | {h['title'][:28]} | {h['description'][:70]}")
    time.sleep(0.2)
