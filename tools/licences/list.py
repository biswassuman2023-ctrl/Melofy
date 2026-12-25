"""Reads what the release build of Melofy really contains, and each part's licence from its own POM.

  gradlew :app:dependencies --configuration releaseRuntimeClasspath --console=plain > deps.txt
  python tools/licences/list.py deps.txt      # prints: licence <tab> group:name:version <tab> project's name

The About page's list (assets/licences/components.json) is written by hand from this output, because
one project is often many modules. AboutComponentsTest checks that every group here is named there.
"""
import glob, os, re, sys
import xml.etree.ElementTree as ET

CACHE = os.path.expanduser("~/.gradle/caches/modules-2/files-2.1")
NS = re.compile(r"\{.*?\}")

def pom(g, n, v):
    found = glob.glob(os.path.join(CACHE, g, n, v, "*", f"{n}-{v}.pom"))
    if not found: return None
    root = ET.parse(found[0]).getroot()
    for e in root.iter(): e.tag = NS.sub("", str(e.tag))
    return root

def licences(g, n, v, depth=0):
    p = pom(g, n, v)
    if p is None: return ["(no POM)"]
    got = [(l.findtext("name") or "").strip() + " | " + (l.findtext("url") or "").strip() for l in p.findall("licenses/license")]
    parent = p.find("parent")
    if not got and parent is not None and depth < 5:
        return licences(parent.findtext("groupId"), parent.findtext("artifactId"), parent.findtext("version"), depth + 1)
    return got or ["(none stated)"]

seen = set()
for line in open(sys.argv[1], encoding="utf-8", errors="replace"):
    m = re.search(r"--- ([\w.-]+):([\w.-]+)(?::(\S+))?(?: -> (?:([\w.-]+):([\w.-]+):)?(\S+))?", line)
    if not m or line.rstrip().endswith("(c)"): continue
    g, n, v = m[4] or m[1], m[5] or m[2], m[6] or m[3]
    if v and "{" not in v: seen.add((g, n, v))
for g, n, v in sorted(seen):
    p = pom(g, n, v)
    name = (p.findtext("name") or "").strip() if p is not None else ""
    print(" + ".join(licences(g, n, v)), f"{g}:{n}:{v}", name, sep="\t")
