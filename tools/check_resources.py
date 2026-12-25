#!/usr/bin/env python3
"""Static resource integrity checks for FARES BLUR.

Runs without the Android SDK, so CI can catch the most common Compose-era breakages before
Gradle starts: a missing string key, a drawable that was never created, a duplicated key that
silently shadows another, or a translation that drifted away from the English source.

Checks
  1. values/strings.xml        — duplicate keys, empty values
  2. values-ar/strings.xml     — duplicate keys, empty values
  3. key parity                — every English key has an Arabic value and vice versa
  4. R.string / R.drawable / R.xml / R.color / R.style references used in Kotlin
     (and in XML attributes @string/…, @drawable/…, @xml/…, @style/…)
  5. format-argument parity    — %1$s style placeholders must match across languages

Exit code 0 = clean, 1 = problems found. Warnings do not fail the build.
"""

from __future__ import annotations

import collections
import pathlib
import re
import sys
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[1]
MAIN = ROOT / "app" / "src" / "main"
RES = MAIN / "res"
KOTLIN_DIRS = [MAIN / "java", MAIN / "kotlin"]

errors: list[str] = []
warnings: list[str] = []

STRINGS_RE = re.compile(r"(?:com\.faresblur\.)?R\.(string|drawable|xml|raw|mipmap|style|color|plurals|array|dimen|id)\.([A-Za-z_][A-Za-z0-9_]*)")
XML_ATTR_RE = re.compile(r'[@?](string|drawable|xml|raw|mipmap|style|color|plurals|array|dimen|id)/([A-Za-z_][A-Za-z0-9_.]*)')
PLACEHOLDER_RE = re.compile(r"%(\d+\$)?[a-zA-Z]")


def parse_strings(path: pathlib.Path) -> dict[str, str]:
    if not path.exists():
        errors.append(f"missing file: {path.relative_to(ROOT)}")
        return {}
    tree = ET.parse(path)
    out: dict[str, str] = {}
    dupes: collections.Counter[str] = collections.Counter()
    for node in tree.getroot():
        name = node.attrib.get("name")
        if not name:
            continue
        dupes[name] += 1
        text = "".join(node.itertext()).strip()
        out[name] = text
        if not text:
            errors.append(f"{path.relative_to(ROOT)}: key '{name}' has an empty value")
    for name, count in dupes.items():
        if count > 1:
            errors.append(f"{path.relative_to(ROOT)}: duplicate key '{name}' ({count}x)")
    return out


def collect_resources() -> dict[str, set[str]]:
    """Names available per resource type, derived from the res/ tree."""
    found: dict[str, set[str]] = collections.defaultdict(set)
    for directory in RES.iterdir():
        if not directory.is_dir():
            continue
        kind = directory.name.split("-")[0]
        for file in directory.iterdir():
            if not file.is_file():
                continue
            if file.suffix == ".xml" and kind in {"values", "xml"} and directory.name.startswith("values"):
                # value resources declare themselves as <string>, <color>, <style> …
                try:
                    for node in ET.parse(file).getroot():
                        tag, name = node.tag, node.attrib.get("name")
                        if name:
                            found[tag].add(name)
                except ET.ParseError as error:
                    errors.append(f"{file.relative_to(ROOT)}: XML parse error: {error}")
            elif kind in {"xml", "raw"}:
                found[kind].add(file.stem)
            else:
                found[kind].add(file.stem)
    # <item type="id"> style declarations are not supported here; ids are only ever generated
    # from XML layouts, and this project is Compose-only.
    return found


def kotlin_sources() -> list[pathlib.Path]:
    files: list[pathlib.Path] = []
    for base in KOTLIN_DIRS:
        if base.exists():
            files.extend(sorted(base.rglob("*.kt")))
    return files


def check_references(available: dict[str, set[str]]) -> None:
    string_keys = available.get("string", set())
    used_strings: set[str] = set()

    for file in kotlin_sources():
        text = file.read_text(encoding="utf-8")
        rel = file.relative_to(ROOT)
        for kind, name in STRINGS_RE.findall(text):
            if kind == "string":
                used_strings.add(name)
            if name in available.get(kind, set()):
                continue
            if kind == "id":
                errors.append(f"{rel}: R.id.{name} — this project has no XML views, so no ids exist")
            elif kind == "style":
                errors.append(f"{rel}: R.style.{name} is not declared in res/values")
            else:
                errors.append(f"{rel}: R.{kind}.{name} does not exist")

    for file in RES.rglob("*.xml"):
        text = file.read_text(encoding="utf-8")
        rel = file.relative_to(ROOT)
        for kind, name in XML_ATTR_RE.findall(text):
            if kind == "string" and name not in string_keys:
                # @string/x may legitimately be a platform string reference (android:...)
                errors.append(f"{rel}: @string/{name} does not exist")
            elif kind in {"drawable", "xml", "raw", "mipmap", "color", "style"}:
                if name in available.get(kind, set()):
                    continue
                if name.startswith("android:"):
                    continue
                errors.append(f"{rel}: @{kind}/{name} does not exist")

    for file in (MAIN / "AndroidManifest.xml",):
        if not file.exists():
            errors.append("missing AndroidManifest.xml")
            continue
        text = file.read_text(encoding="utf-8")
        for name in re.findall(r'android:(?:icon|roundIcon|theme|description|label)="@([a-z]+)/([A-Za-z0-9_.]+)"', text):
            kind, res_name = name
            if res_name in available.get(kind, set()):
                continue
            errors.append(f"AndroidManifest.xml: @{kind}/{res_name} does not exist")

    unused = sorted(string_keys - used_strings)
    if unused:
        warnings.append(
            f"{len(unused)} string(s) are declared but never referenced from Kotlin "
            f"(fine for XML-only or future use): {', '.join(unused[:12])}"
            + ("…" if len(unused) > 12 else "")
        )


def check_escaping() -> None:
    """aapt2 rejects unescaped apostrophes/quotes in <string> values, and reports it only as an
    opaque "Can not extract resource from ParsedResource" build failure. Catch it here instead."""
    pattern = re.compile(r'<string name="([^"]+)">([\s\S]*?)</string>')
    backslash = chr(92)
    for path in (RES / "values" / "strings.xml", RES / "values-ar" / "strings.xml"):
        if not path.exists():
            continue
        raw = path.read_text(encoding="utf-8")
        for match in pattern.finditer(raw):
            name, body = match.group(1), match.group(2)
            for index, char in enumerate(body):
                if char not in ("'", '"'):
                    continue
                if index > 0 and body[index - 1] == backslash:
                    continue
                what = "apostrophe" if char == "'" else "double quote"
                errors.append(
                    f"{path.relative_to(ROOT)}: string '{name}' has an unescaped {what} "
                    f"(precede it with a backslash)"
                )


def check_translations(english: dict[str, str], arabic: dict[str, str]) -> None:
    missing = sorted(set(english) - set(arabic))
    extra = sorted(set(arabic) - set(english))
    for key in missing:
        errors.append(f"values-ar/strings.xml: missing translation for '{key}'")
    for key in extra:
        errors.append(f"values-ar/strings.xml: '{key}' does not exist in values/strings.xml")

    for key in sorted(set(english) & set(arabic)):
        en_ph = sorted(set(PLACEHOLDER_RE.findall(english[key])) or [])
        ar_text = arabic[key]
        ar_ph = sorted(set(re.findall(r"%(\d+\$)?[a-zA-Z]", ar_text)) or [])
        # Compare only the positional/index information, not the literal text.
        def shape(items):
            return sorted(i if i else "plain" for i in items)
        if shape(en_ph) != shape(ar_ph):
            errors.append(
                f"values-ar/strings.xml: placeholder mismatch for '{key}' "
                f"(en={en_ph or 'none'}, ar={ar_ph or 'none'})"
            )

    identical = [k for k in sorted(set(english) & set(arabic))
                 if english[k] == arabic[k] and re.search(r"[A-Za-z]{4,}", english[k])]
    if identical:
        warnings.append(
            f"{len(identical)} Arabic string(s) are byte-identical to English — verify they are "
            f"intentionally untranslated (brand names etc.): {', '.join(identical[:10])}"
            + ("…" if len(identical) > 10 else "")
        )



def _scan_call_arguments(text: str, open_paren: int) -> int | None:
    """Counts top-level arguments of the call whose '(' is at open_paren.

    Understands nested brackets/parens and string literals, and Kotlin trailing commas.
    """
    depth = 0
    commas = 0
    started = False
    last_comma = -1
    i = open_paren
    while i < len(text):
        char = text[i]
        if char == '"':
            i += 1
            while i < len(text) and text[i] != '"':
                if text[i] == "\\":
                    i += 1
                i += 1
        elif char in "([{":
            depth += 1
        elif char in ")]}":
            depth -= 1
            if depth == 0:
                count = commas + (1 if started else 0)
                if last_comma >= 0 and not text[last_comma + 1:i].strip():
                    count -= 1  # trailing comma
                return count
        elif char == "," and depth == 1:
            commas += 1
            last_comma = i
        elif depth == 1 and not char.isspace():
            started = True
        i += 1
    return None


def _placeholder_count(text: str) -> int:
    positional = [int(m.group(1)) if m.group(1) else 1
                  for m in re.finditer(r"%(\d+)\$[a-zA-Z]", text)]
    bare = len(re.findall(r"%[a-zA-Z]", re.sub(r"%\d+\$[a-zA-Z]", "", text)))
    return max(positional) if positional else bare


def check_string_arguments(english: dict[str, str]) -> None:
    """`stringResource(R.string.x, a, b)` must pass exactly as many args as the string formats.

    Kotlin accepts any number of varargs, so a mistake here is a runtime crash or a literal
    "%1$s" shown to the user — worth failing the build for.
    """
    pattern = re.compile(r"(?:stringResource|getString)\(\s*R\.string\.([A-Za-z0-9_]+)")
    sites = 0
    for file in kotlin_sources():
        text = file.read_text(encoding="utf-8")
        for match in pattern.finditer(text):
            key = match.group(1)
            open_paren = text.rfind("(", match.start(), match.end())
            total = _scan_call_arguments(text, open_paren)
            if total is None:
                continue
            passed = total - 1  # first argument is the resource id
            expected = _placeholder_count(english.get(key, ""))
            sites += 1
            if passed != expected:
                line = text[: match.start()].count("\n") + 1
                errors.append(
                    f"{file.relative_to(ROOT)}:{line}: R.string.{key} called with {passed} "
                    f"format argument(s) but the string declares {expected}"
                )
    print(f"format call sites: {sites}")


def main() -> int:
    english = parse_strings(RES / "values" / "strings.xml")
    arabic = parse_strings(RES / "values-ar" / "strings.xml")
    available = collect_resources()
    check_references(available)
    check_translations(english, arabic)
    check_escaping()
    check_string_arguments(english)

    print(f"english strings : {len(english)}")
    print(f"arabic strings  : {len(arabic)}")
    print(f"resources       : " + ", ".join(f"{k}={len(v)}" for k, v in sorted(available.items())))
    print(f"kotlin files    : {len(kotlin_sources())}")

    for message in warnings:
        print(f"WARN  {message}")
    for message in errors:
        print(f"ERROR {message}")

    if errors:
        print(f"\nFAILED with {len(errors)} error(s)")
        return 1
    print("\nOK — resources and translations are consistent")
    return 0


if __name__ == "__main__":
    sys.exit(main())
