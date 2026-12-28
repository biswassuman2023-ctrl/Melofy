"""Writes app/src/main/assets/licences/google_notices.txt: the notices Google packs into its own libraries.

  gradlew :app:dependencies --configuration releaseRuntimeClasspath --console=plain > deps.txt
  python tools/licences/list.py deps.txt > licences.tsv
  python tools/licences/google_notices.py licences.tsv app/src/main/assets/licences

Each AAR lists its third parties (third_party_licenses.json) and their texts (.txt). The same text comes
up many times, so it is written once: a text is left out only when every paragraph of it stands in one
that is kept, and its projects are then named there. No text is shortened. Run it again after an update.
"""
import glob, json, os, re, sys, zipfile

CACHE = os.path.expanduser("~/.gradle/caches/modules-2/files-2.1")
LINE = "=" * 60

def paragraphs(text):
    found = (re.sub(r"\W+", " ", p).strip().lower() for p in re.split(r"\n[ \t]*\n", text))
    return {p for p in found if p}

texts = {}
libraries = []
for line in open(sys.argv[1], encoding="utf-8"):
    group, name, version = line.split("\t")[1].split(":")
    if not group.startswith("com.google.android"): continue
    with zipfile.ZipFile(glob.glob(os.path.join(CACHE, group, name, version, "*", f"{name}-{version}.aar"))[0]) as aar:
        index, raw = json.loads(aar.read("third_party_licenses.json")), aar.read("third_party_licenses.txt")
    libraries.append(f"{name} {version}")
    for project, at in index.items():
        text = raw[at["start"]:at["start"] + at["length"]].decode("utf-8").replace("\r\n", "\n").strip("\n")
        texts.setdefault(text, set()).add(project)

apache = open(os.path.join(sys.argv[2], "apache2.txt"), encoding="utf-8").read().replace("\r\n", "\n").strip("\n")
kept = [[apache, paragraphs(apache), set()]]
for text, projects in sorted(texts.items(), key=lambda t: (-len(paragraphs(t[0])), t[0])):
    own = paragraphs(text)
    home = next((k for k in kept if own <= k[1] and (k[0] is apache or k[2] & projects)), None)
    if home: home[2] |= projects
    else: kept.append([text, own, set(projects)])

out = ["Google's libraries in Melofy (" + ", ".join(libraries) + ") are under Google's own terms, linked above.",
       "They contain work by the projects below, whose notices Google supplies with them. They are given here in full; "
       "a text that several projects share is given once, after their names."]
first, rest = kept[0], sorted(kept[1:], key=lambda k: min(k[2]).lower())
for text, _, projects in [first] + rest:
    out += [LINE, ", ".join(sorted(projects, key=str.lower)), text]
with open(os.path.join(sys.argv[2], "google_notices.txt"), "w", encoding="utf-8", newline="\n") as f:
    f.write("\n\n".join(out) + "\n")
missing = {p for ps in texts.values() for p in ps} - {p for k in kept for p in k[2]}
print(len(texts), "texts,", len(kept), "kept; projects left out:", missing or "none")
for text, _, projects in kept: print(len(text), sorted(projects)[:4], len(projects))
