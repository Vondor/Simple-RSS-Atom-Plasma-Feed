#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
# SPDX-License-Identifier: GPL-3.0-or-later
"""Writes what the widget's own contents/ui/feedparser.js answers, for the app's tests.

The app reads feeds in Kotlin; the widget's JavaScript is the source of truth.
This script runs that JavaScript in Qt's engine, the way ci/test-parser.py does,
and writes inputs and answers to android/core/src/test/resources/golden/*.json.
The Kotlin tests compare with those files, so no expectation is written by hand.

    widget.json   every case of ci/test-parser.py whose function the app has
    reading.json  more feeds, for the places where Kotlin and JavaScript differ
    berlin.json   dates without a zone, read in the zone Europe/Berlin

Run it after a change to feedparser.js, ci/test-parser.py or the cases below:

Usage:  python3 android/tools/export-golden.py          writes the files
        python3 android/tools/export-golden.py --check  fails if they are out of date
Needs:  PySide6 6.12, as ci/test-parser.py. Every feed here is synthetic.
"""

import json
import os
import subprocess
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent.parent
WIDGET_TESTS = REPO / "ci" / "test-parser.py"
GOLDEN = REPO / "android" / "core" / "src" / "test" / "resources" / "golden"

# Functions the app does not have: old formats of Plasma's settings, and the
# date pictures, which Android makes itself in the phone's own format.
LEFT_OUT = {"parseSources", "plainSourcesJson", "restoresStoredSettings", "parseExcludes", "formatDateTime", "formatTime"}
USED = {"parseFeed", "isFeedText"}
# Lists, search and settings input follow with their Kotlin code (step A4).
LATER = {"combineResults", "mergeArticles", "filterArticles", "normalizeFeedUrl", "blacklistPattern", "isValidPattern"}


def load_widget_tests(zone):
    """The feeds, cases and Qt harness of ci/test-parser.py, without its run at the end."""
    source = WIDGET_TESTS.read_text(encoding="utf-8")
    head, end, _ = source.partition("# --- Run ---")
    set_zone = 'os.environ["TZ"] = "UTC"'
    if not end or head.count(set_zone) != 1:
        sys.exit("ci/test-parser.py has changed its layout; adjust load_widget_tests()")
    scope = {"__file__": str(WIDGET_TESTS), "__name__": "widget_tests"}
    exec(compile(head.replace(set_zone, 'os.environ["TZ"] = "%s"' % zone), str(WIDGET_TESTS), "exec"), scope)
    return scope


def expand(arg):
    """{"$join": [[text, count], ...]} stands for a long text, to keep the files small."""
    if isinstance(arg, dict) and "$join" in arg:
        return "".join(text * count for text, count in arg["$join"])
    return arg


def answer(call, fn, args):
    args = [expand(a) for a in args]
    if fn == "parseDate":
        return call(fn, *args)
    result = call(fn, *args)
    if fn == "parseFeed":
        # The formatted date is the phone's business; only text that is no date is kept.
        epoch = call("formatDateTime", {"$date": 0})
        for a in result:
            readable = a["timestamp"] != 0 or a["date"] == epoch
            timestamp, date = a.pop("timestamp"), a.pop("date")
            a["time"] = timestamp if readable else None
            a["rawDate"] = "" if readable else date
    return result


def item(body):
    return "<rss><channel><title>F</title><item>%s</item></channel></rss>" % body


# --- Extra cases -------------------------------------------------------------
DATES = """
2026-11-17|2026-11|2026|2026-11-17T10|2026-11-17T10:00|2026-11-17T10:00:00|2026-11-17T10:00:00z|2026-11-17t10:00:00Z
2026-11-17T10:00:00.1Z|2026-11-17T10:00:00.12Z|2026-11-17T10:00:00.123456Z|2026-11-17T10:00:00.1239Z|2026-11-17T10:00:00,5Z
2026-11-17T10:00+0200|2026-11-17T10:00:00+02|2026-11-17T10:00:00-0230|2026-11-17T10:00+23:59|2026-11-17T10:00+24:00|2026-11-17T10:00+02:60
2026-11-17T24:00:00Z|2026-11-17T25:00:00Z|2026-11-17T10:00:60Z|2026-11-17T10:00:61Z|2026-11-17T10:60:00Z|2026-13-01|2026-11-32
2026-02-30|2026-02-30T10:00:00Z|2026-02-30 10:00:00|2026-11-7|26-11-17|20261117|2026-11-17T1:00Z|2026-11-17T10:00:00 GMT
+002026-11-17T10:00:00Z|-000044-03-15|2026-11-17T|2026Z|2026-11-17Z|2026-11-17junk|1794909600|12:30|today|0050-01-01|9999-12-31
2026-11-17 10:00|2026-11-17 10:00:00|2026-11-17 10:00:00.250|2026-11-17 10:00:00Z|2026-11-17 10:00:00 Z|2026-11-17 10:00:00 UTC
2026-11-17 10:00:00 +0200|2026-11-17 10:00:00+02:00|2026/11/17|2026/11/17 10:00|2026.11.17|17.11.2026|2026/02/30
11/17/2026|1/2/2026|17/11/2026|11/17/26|11/17/2026 10:00|11/17/2026, 10:00|11/17/2026 10:00 AM|11/17/2026 10:00 pm|11/17/2026 12:00 AM
Nov 17, 2026|Nov 17 2026|November 17, 2026|nov 7 2026|NOV 7 2026|Sept 7 2026|Nov 31 2026|Nov 17, 2026 10:00|Nov 17, 2026, 10:00:00|2026-11-17 10|2026-11-17 10:00:00 UTC-02:00
17 Nov 2026|17 November 2026|17 Nov, 2026|17-Nov-2026|17 Mai 2026|Tue, 17 Nov 2026|Tue Nov 17 10:00:00 2026|Tue Nov 17 10:00:00 2026 GMT+0200
Tue, 17 Nov 2026 10:00:00 GMT|Tue, 17 Nov 2026 10:00:00 +2:00|Tue, 17 Nov 2026 10:00:00 +020|Tue, 17 Nov 2026 10:00:00 +02000
Tue, 17 Nov 2026 24:00:00 GMT|Tue, 17 Nov 2026 10:60:00 GMT|Tue, 17 Nov 2026 23:59:60 GMT|Tue, 17 Nov 2026 10:00:00 GMT (a) b
Tue, 17 Nov 2026 10:00:00 (PDT)|Tue, 17 Nov 2026 10:00:00 EUROPE|Tue, 17 Nov 2026 10:00:00Z|Tue, 17 Nov 2026 9:00 MSK|Tue 17-Nov-2026 10:00
Tue., 31 Feb 2026 10:00:00 GMT|Tue, 0 Nov 2026 10:00:00 GMT|17 Nov. 2026 10:00|17 Nov 126 10:00|17 Nov 0026 10:00|17 Nov 49 10:00|17 Nov 50 10:00
Thu, 01 Jan 1970 00:00:00 GMT|Fri, 31 Dec 1999 23:59:59 -1200|  17 Nov 2026 10:00  |17  -  Nov  -  2026 10:00|17 Nov 2026 10:00:0
""".strip().replace("\n", "|").split("|")

LOCAL_DATES = ["2026-11-17T10:00:00", "2026-07-17T10:00:00", "2026-03-29T02:30:00", "2026-10-25T02:30:00", "2026-11-17", "2026-11-17 10:00",
               "2026/07/17 10:00", "7/17/2026 10:00 PM", "Jul 17, 2026 10:00", "17 July 2026", "Tue Nov 17 10:00:00 2026",
               "Tue, 17 Nov 2026 10:00:00", "2026-07-17T10:00:00Z", "2026-11-17T10"]

def reading_cases():
    """Reading feeds."""
    def feed(name, xml, *more):
        return name, "parseFeed", [xml, "u", "NT", *more]

    for text in DATES:
        yield "date: %s" % text, "parseDate", [text]
    for name, title in [
        ("no-break space and U+FEFF collapse", "a\u00a0\u00a0b \ufeff c\ufeff"), ("next line and zero-width space stay", "a\u0085b\u200bc"), ("nbsp entity", "a&nbsp;&nbsp;b"),
        ("numeric no-break space", "a&#160;b"), ("reference without end", "a &amp b &#60 c &#x; &#; &; &"), ("reference with leading zeros", "&#0000000060;&#x0000003c;"),
        ("name every JavaScript object has", "a &constructor; b"), ("huge number", "&#99999999999999999999;"), ("case of names", "&AMP; &Lt;"), ("name after number", "&#60a;&#x3cg;"), ("two ampersands", "&&amp;&"),
        ("comment", "a<!-- <b> x > -->b"), ("open comment", "a<!-- b"), ("short comment", "a<!-->b-->c"), ("comment makes a tag", "a<<!-- x -->b>c"),
        ("open tag", "a <b"), ("nested tag starts", "a<b<i>c"), ("tag with > in attribute", "a<b x='>'>c"), ("closing tag alone", "a</b>c</ b>d"), ("processing instruction", "a<?x?>b<!x>c"),
        ("open CDATA", "a<![CDATA[b<i>c"), ("two CDATA", "<![CDATA[a]]><![CDATA[b]]>"), ("CDATA in CDATA", "<![CDATA[a<![CDATA[b]]>c]]>"), ("CDATA lower case", "<![cdata[a]]>"),
        ("tag across CDATA", "<b<![CDATA[x]]>>y"), ("entity across CDATA", "&am<![CDATA[p;]]>"), ("emoji halves", "&#xD83D;&#xDE00;\U0001f600"), ("empty", ""), ("only tags", "<b></b>"),
        ("line separator", "a\u2028b"), ("control characters", "a\u0001\u001cb")]:
        yield feed("title: %s" % name, item("<title>%s</title>" % title))

    for name, body in [
        ("last alternate in a tag", '<link rel="alternate" href="a" href="b"/>'), ("href before and after rel", '<link href="a" rel="alternate" href="b"/>'),
        ("quotes mixed", "<link rel='alternate\" href=\"a'/>"), ("no quotes", "<link rel=alternate href=a />"), ("empty href", '<link rel="alternate" href=""/><guid>http://g/</guid>'),
        ("href value with >", '<link rel="alternate" href="a>b"/>'), ("href value with > before rel", '<link href="a>b" rel="alternate"/>'), ("rel after the tag", '<link href="a"/><link href="b"/> rel="alternate"'),
        ("data-href", '<link rel="alternate" data-href="a"/>'), ("xhref", '<link rel="alternate" xhref="a"/>'), ("xhref without rel", '<link xhref="a"/>'),
        ("spaces around =", '<link rel = "alternate" href = "a"/>'), ("second tag", '<link rel="self" href="a"/>\n<link\nhref="b"\nrel="alternate"\n/>'),
        ("rel first wins over href first", '<link href="a" rel="alternate"/><link rel="alternate" href="b"/>'), ("rel in capitals", '<link REL="alternate" href="a"/><link rel="ALTERNATE" href="b"/>'),
        ("two words in rel", '<link rel="alternate nofollow" href="a"/><link rel="self" href="b"/>'), ("open tag", '<link rel="alternate" href="a"'), ("tag in tag", '<link <link rel="alternate" href="a">'),
        ("longer tag name", '<linked rel="alternate" href="a"/>'), ("longer tag name as text", "<links>a</link>"), ("atom:link before link", '<atom:link href="a" rel="self"/><link>b</link>'),
        ("text with href=", "<link>x href='y'</link>"), ("empty link", "<link></link><guid>https://g/1</guid>"), ("self-closed then text", "<link/><b>x</b><link>c</link>"),
        ("CDATA", "<link><![CDATA[ https://example.org/?a=1&b=2 ]]></link>"), ("spaces in attribute", '<link href=" a&#32;b "/>'), ("nbsp in attribute", '<link href="&nbsp;a&nbsp;"/>'),
        ("guid in capitals", '<guid ISPERMALINK="FALSE">HTTP://g/1</guid>'), ("guid HTTP", "<guid>HTTP://g/1</guid>"), ("guid with xisPermaLink", '<guid xisPermaLink="false">http://g/1</guid>'),
        ("guid ftp", "<guid>ftp://g/1</guid>"), ("guid open", "<guid>http://g/1"), ("href value over two tags", '<link href="a> <link rel="alternate" x="y">'),
        ("no value but rel", '<link rel="alternate" href="'), ("href directly after rel", '<link rel="alternate"href="a"/>'), ("rel directly after href", '<link href="a"rel="alternate"/>')]:
        yield feed("link: %s" % name, item("<title>x</title>" + body))

    for name, body in [("empty published, then updated", "<published></published><updated>2026-11-17T10:00:00Z</updated>"), ("unreadable first one stays", "<published>soon</published><updated>2026-11-17T10:00:00Z</updated>"),
                       ("dc:date with attribute", "<dc:date x='y'>2026-11-17</dc:date>"), ("first of two", "<pubDate>17 Nov 2026 10:00</pubDate><pubDate>18 Nov 2026 10:00</pubDate>"),
                       ("epoch", "<pubDate>Thu, 01 Jan 1970 00:00:00 GMT</pubDate>"), ("before the epoch", "<pubDate>Wed, 31 Dec 1969 00:00:00 GMT</pubDate>"),
                       ("CDATA", "<pubDate><![CDATA[Tue, 17 Nov 2026 10:00:00 GMT]]></pubDate>"), ("raw text is cleaned", "<pubDate> next  &lt;week&gt; <b>x</b></pubDate>")]:
        yield feed("date element: %s" % name, item("<title>x</title>" + body))

    for name, xml in [
        ("item closed by the other name", "<item><title>a</title></entry><item><title>b</title></item>"), ("entry inside item", "<item><title>a</title><entry>b</entry></item><entry><title>c</title></entry>"),
        ("open item before a good entry", "<item><title>a</title><entry><title>b</title></entry>"), ("open entry before good items", "<entry><title>x</title><item><title>a</title></item><item><title>b</title></item>"),
        ("item in capitals", "<ITEM><title>a</title></ITEM>"), ("item-like names", "<itemx><title>a</title></itemx><item-x><title>b</title></item>"), ("end tag with space", "<item><title>a</title></item >"),
        ("title-like names", "<title>F</title><item><titles>a</titles><title >b</title></item>"), ("media:title", "<item><media:title>a</media:title><title>b</title></item>"),
        ("open image", "<image><title>Logo</title><title>F</title><item></item>"), ("two images", "<image><title>1</title></image><image x='y'><title>2</title></image><title>F</title><item></item>"),
        ("empty feed title", "<title> </title><item></item>"), ("only the first feed title counts", "<title></title><title>F</title><item></item>"), ("open tag at the end", "<item><title>a</title></item><item"),
        ("text around", "x<item>a</item>y"), ("self-closed item", "<item/><title>a</title><item><title>b</title></item>"), ("title only in a later item", "<item><link>l</link></item><item><title>b</title></item>")]:
        yield feed("structure: %s" % name, xml)

    # Long and broken documents. The original takes minutes for some of these at full
    # length, so they are short here; the Kotlin tests time the full length.
    long = [("open tags", "<item><title>a</title></item>", "<item ", "", 2000), ("open items", "", "<item><title>a</title>", "", 1000), ("open links in an item", "<item>", "<link ", "</item>", 2000),
            ("references without end", "<item><title>", "&amp", "</title></item>", 100), ("spaces in a date", "<item><pubDate>", " ", "x</pubDate></item>", 1000),
            ("letters in a date", "<item><pubDate>", "a", " 1</pubDate></item>", 100)]
    for name, start, piece, end, count in long:
        yield feed("long: %s" % name, {"$join": [[start, 1], [piece, count], [end, 1]]})
    small = "<item><title>t</title><link>https://example.org/1</link></item>"
    yield feed("limit: article behind 2 million characters", {"$join": [[small, 1], [" ", 1999900], [small, 2]]})
    yield feed("limit: article ends exactly at the limit", {"$join": [["x", 2000000 - len(small)], [small, 1]]})
    yield feed("limit: article ends one character behind", {"$join": [["x", 2000001 - len(small)], [small, 1]]})

    for xml in ["<rssx>", "<rss", "<RSS>", "<feedburner:x>", "<rdf:RDF>", "<rdf:rdf>", "", "x<feed\n>", "<feeds>", "<feed-x>"]:
        yield "feed check: %s" % xml, "isFeedText", [xml]


def build(name):
    zone = "Europe/Berlin" if name == "berlin" else "UTC"
    widget = load_widget_tests(zone)
    left_out = []
    if name == "widget":
        cases = []
        for title, fn, args, _, _ in widget["CASES"]:
            if fn not in USED | LEFT_OUT | LATER:
                sys.exit("%s uses %s, which this script does not know: does the app need it?" % (title, fn))
            if fn in LEFT_OUT | LATER:
                left_out.append(title)
            else:
                cases.append((title, fn, args))
    elif name == "reading":
        cases = reading_cases()
    else:
        cases = [("local date: %s" % d, "parseDate", [d]) for d in LOCAL_DATES]
    lines = [json.dumps({"name": n, "fn": fn, "args": args, "result": answer(widget["call"], fn, args)}) for n, fn, args in cases]
    # One case a line, so a change of the original shows as a readable difference.
    return '{"zone": %s, "leftOut": %s, "cases": [\n%s\n]}\n' % (json.dumps(zone), json.dumps(left_out), ",\n".join(lines))


def main():
    if sys.argv[1:2] == ["--build"]:
        sys.stdout.write(build(sys.argv[2]))
        return
    check = sys.argv[1:] == ["--check"]
    outdated = []
    for name in ["widget", "reading", "berlin"]:
        # Qt reads the time zone once, so each file is made by its own process.
        run = subprocess.run([sys.executable, __file__, "--build", name], stdout=subprocess.PIPE, encoding="utf-8", check=True)
        path = GOLDEN / (name + ".json")
        if check:
            if not path.exists() or path.read_text(encoding="utf-8") != run.stdout:
                outdated.append(path.name)
        else:
            GOLDEN.mkdir(parents=True, exist_ok=True)
            path.write_text(run.stdout, encoding="utf-8")
        print("%s: %d cases" % (path.name, run.stdout.count('\n{"name"')))
    if outdated:
        sys.exit("Out of date: %s. Run python3 android/tools/export-golden.py" % ", ".join(outdated))


if __name__ == "__main__":
    main()
