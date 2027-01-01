#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
"""Takes the widget's translations into the app, and checks that no text is missing in any language.

The app's texts are English in app/src/main/res/values/*.xml. For every other
language each of them comes from exactly one of three places:

    translate/<language>.po     when the Plasma widget has the same English
                                text. A colon at its end, which the app leaves
                                out, does not matter.
    tools/stays-english.txt     when it stays English in that language.
    values-<language>/strings_app.xml   all others, translated by hand.

This script writes the first two into values-<language>/strings_generated.xml.

Usage:  python3 android/tools/po-to-strings.py          writes the files, then checks
        python3 android/tools/po-to-strings.py --check  only checks; fails if a file is
                                                        out of date or a text is missing
"""

import ast
import re
import sys
import xml.etree.ElementTree as ElementTree
from pathlib import Path
from xml.sax.saxutils import escape

ANDROID = Path(__file__).resolve().parent.parent
TRANSLATIONS = ANDROID.parent / "translate"
RES = ANDROID / "app" / "src" / "main" / "res"
STAYS_ENGLISH = ANDROID / "tools" / "stays-english.txt"

# Android has no plural rules for Klingon and Quenya and always takes "other".
# A "one" there would never be shown, so it is left out.
LANGUAGES = {
    "de": ("values-de", ["one", "other"]),
    "tlh": ("values-b+tlh", ["other"]),
    "qya": ("values-b+qya", ["other"]),
}

HEADER = """<?xml version="1.0" encoding="utf-8"?>
<!--
SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
SPDX-License-Identifier: GPL-3.0-or-later
-->
<!-- Written by tools/po-to-strings.py. Do not edit: change translate/{language}.po or tools/stays-english.txt. -->
"""

# A text is a dict from quantity to words; one without a plural has the quantity None.


def read_strings(folder, problems, leave_out=()):
    """All texts of a resource folder, by name."""
    texts = {}
    for file in sorted((RES / folder).glob("*.xml")):
        if file.name in leave_out:
            continue
        for node in ElementTree.parse(file).getroot():
            if node.tag not in ("string", "plurals") or node.get("translatable") == "false":
                continue
            name = node.get("name")
            if name in texts:
                problems.append(f"{folder}: {name} is there twice")
            items = [(None, node)] if node.tag == "string" else [(item.get("quantity"), item) for item in node]
            texts[name] = {}
            for quantity, item in items:
                raw = item.text or ""
                if len(item):
                    problems.append(f"{folder}: {name} has markup, which this script does not know")
                if re.search(r"(?<!\\)['\"]", raw):
                    problems.append(f"{folder}: {name} needs a \\ before ' and \", or Android leaves them out")
                texts[name][quantity] = re.sub(r"\\(.)", lambda m: "\n" if m[1] == "n" else m[1], raw)
    return texts


def read_po(language):
    """The widget's translations, by (English, English plural or None)."""
    found = {}
    for block in (TRANSLATIONS / f"{language}.po").read_text(encoding="utf-8").split("\n\n"):
        lines = [line for line in block.splitlines() if line]
        if any(line.startswith("#,") and "fuzzy" in line for line in lines):
            continue
        entry, key = {}, None
        for line in lines:
            if line.startswith("#"):
                continue
            match = re.match(r"(msg\w+(?:\[\d+\])?)\s+(\".*\")$", line)
            if match:
                key = match[1]
                entry[key] = ""
            entry[key] += ast.literal_eval(match[2] if match else line)
        # Those with a context are the widget's name and description.
        if not entry.get("msgid") or "msgctxt" in entry:
            continue
        translated = [entry[key] for key in sorted(entry) if key.startswith("msgstr")]
        if all(translated):
            found[entry["msgid"], entry.get("msgid_plural")] = translated
    return found


def from_widget(english, quantities, po):
    """The widget's translation of an English text of the app, or None."""
    # Android writes %1$s or %1$d where the widget has %1.
    kinds = dict(re.findall(r"%(\d)\$([sd])", " ".join(english.values())))
    plain = {quantity: re.sub(r"%(\d)\$[sd]", r"%\1", text) for quantity, text in english.items()}
    is_plural = None not in plain
    key = (plain["one"], plain["other"]) if is_plural else (plain[None], None)
    translated = po.get(key)
    if translated is None and not is_plural:
        translated = po.get((plain[None] + ":", None))
        translated = translated and [text.removesuffix(":").rstrip() for text in translated]
    if translated is None:
        return None
    # The widget's last plural is the one for many.
    forms = {"one": translated[0], "other": translated[-1]} if is_plural else {None: translated[0]}
    return {
        quantity: re.sub(r"%(\d)", lambda m: f"%{m[1]}${kinds.get(m[1], 's')}", forms[quantity])
        for quantity in (quantities if is_plural else [None])
    }


def read_stays_english(problems):
    """For each language the names of the texts that stay English in it."""
    stays = {language: set() for language in LANGUAGES}
    for line in STAYS_ENGLISH.read_text(encoding="utf-8").splitlines():
        line = line.split("#")[0].strip()
        if not line:
            continue
        name, _, languages = line.partition(":")
        for language in languages.split():
            if language not in stays or name in stays[language]:
                problems.append(f"stays-english.txt: unknown or repeated language in \"{line}\"")
            else:
                stays[language].add(name)
    return stays


def to_xml(name, text):
    def words(value):
        value = escape(value).replace("\\", "\\\\").replace("'", "\\'").replace('"', '\\"').replace("\n", "\\n")
        return "\\" + value if value[:1] in ("@", "?") else value

    if None in text:
        return [f'    <string name="{name}">{words(text[None])}</string>']
    items = [f'        <item quantity="{quantity}">{words(value)}</item>' for quantity, value in text.items()]
    return [f'    <plurals name="{name}">', *items, "    </plurals>"]


def placeholders(text):
    return set(re.findall(r"%\d\$[sd]", text)) | set(re.findall(r"%(?!\d\$[sd])", text))


def main():
    only_check = sys.argv[1:] == ["--check"]
    if sys.argv[1:] and not only_check:
        sys.exit(__doc__)
    problems = []
    english = read_strings("values", problems)
    stays = read_stays_english(problems)
    for language, (folder, quantities) in LANGUAGES.items():
        by_hand = read_strings(folder, problems, leave_out=["strings_generated.xml"])
        po = read_po(language)
        taken, copied = {}, {}
        for name, text in english.items():
            translated = from_widget(text, quantities, po)
            places = [translated is not None, name in stays[language], name in by_hand]
            if sum(places) == 0:
                problems.append(f"{language}: {name} is missing: \"{list(text.values())[-1]}\"")
            elif sum(places) > 1:
                where = zip(("the widget's .po file", "stays-english.txt", f"{folder}/strings_app.xml"), places)
                problems.append(f"{language}: {name} is in {' and '.join(place for place, there in where if there)}")
            if translated is not None:
                taken[name] = translated
            elif name in stays[language]:
                copied[name] = {quantity: text[quantity] for quantity in (quantities if None not in text else [None])}
            elif by_hand.get(name) == text:
                problems.append(f"{language}: {name} is the same as in English; list it in stays-english.txt")

        for name in sorted((set(by_hand) | stays[language]) - set(english)):
            problems.append(f"{language}: {name} does not exist in English")
        for name, text in {**by_hand, **taken}.items():
            if name not in english:
                continue
            wanted = [None] if None in english[name] else quantities
            if sorted(text, key=str) != sorted(wanted, key=str):
                problems.append(f"{language}: {name} has the quantities {list(text)}, not {wanted}")
            expected = placeholders(list(english[name].values())[-1])
            for value in text.values():
                if not value.strip() or placeholders(value) != expected:
                    problems.append(f"{language}: {name} is empty or has other placeholders than in English: \"{value}\"")

        lines = ["<resources>", "    <!-- From the Plasma widget. -->"]
        lines += [line for name, text in taken.items() for line in to_xml(name, text)]
        if copied:
            lines += ["", "    <!-- Stays English. -->"]
            lines += [line for name, text in copied.items() for line in to_xml(name, text)]
        content = HEADER.format(language=language) + "\n".join(lines) + "\n</resources>\n"
        file = RES / folder / "strings_generated.xml"
        if not only_check:
            file.write_text(content, encoding="utf-8")
        elif not file.exists() or file.read_text(encoding="utf-8") != content:
            problems.append(f"{file.relative_to(ANDROID)} is out of date; run python3 android/tools/po-to-strings.py")
        print(f"{language}: {len(taken)} texts from the widget, {len(by_hand)} by hand, {len(copied)} stay English")
    for problem in problems:
        print(f"ERROR {problem}")
    sys.exit(1 if problems else 0)


if __name__ == "__main__":
    main()
