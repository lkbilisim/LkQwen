#!/usr/bin/env python3
"""Retain the complete lint report; fail for every unexpected diagnostic.
Only explicit platform-scope findings are eligible, not code warnings.
"""
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

root = ET.parse(sys.argv[1]).getroot()
allowed = {
    ("ChromeOsAbiSupport", "app/build.gradle"): "This distribution explicitly targets ARM64 Android phones, not x86 ChromeOS.",
    ("OldTargetApi", "app/build.gradle"): "API 36 is the selected tested-build baseline; a newer Android runtime opt-in needs device validation.",
}
unexpected = []
for issue in root.findall("issue"):
    rule = issue.attrib.get("id")
    severity = issue.attrib.get("severity")
    loc = issue.find("location")
    file = loc.attrib.get("file", "") if loc is not None else ""
    match = next((key for key in allowed if rule == key[0] and file.replace("\\", "/").endswith(key[1])), None)
    if severity == "Warning" and match:
        print(f"Known platform-scope warning: {rule}: {allowed[match]}")
    elif severity in ("Warning","Error","Fatal"):
        unexpected.append(issue)
        print(f"Unexpected {severity}: {rule}: {issue.attrib.get('message')} ({file})")
print(f"{len(unexpected)} unexpected lint finding(s)")
sys.exit(bool(unexpected))
