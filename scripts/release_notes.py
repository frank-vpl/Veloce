#!/usr/bin/env python3
"""Generate Hiddify-style GitHub release notes for Veloce (Android).

Usage: release_notes.py <version> <owner/repo>
Prints Markdown: Highlights (from CHANGELOG.md section for the version)
plus a Downloads table with badge links and per-asset download counters.
"""

import re
import sys
from pathlib import Path


def groups(version):
    """Download asset groups for the release notes table."""
    return [
        (
            "Android",
            [
                ("APK-Universal", "044d29", "android",
                 f"Veloce-{version}-universal.apk"),
                ("APK-ARMv8", "168039", "android",
                 f"Veloce-{version}-arm64-v8a.apk"),
                ("APK-ARMv7", "45bf55", "android",
                 f"Veloce-{version}-armeabi-v7a.apk"),
                ("APK-x64", "96ed89", "android",
                 f"Veloce-{version}-x86_64.apk"),
                ("APK-x86", "96ed89", "android",
                 f"Veloce-{version}-x86.apk"),
            ],
        ),
    ]


FOOTER = """\
> [!NOTE]
> Not sure which APK to pick? Download **Universal** — it works on every
> device. Each APK ships with a `.sha256` checksum file beside it.
> Minimum Android version: 6.0.

Full changelog: https://github.com/{repo}/blob/main/CHANGELOG.md
"""


def highlights(version):
    """The CHANGELOG section for [version], as Markdown."""
    candidates = [Path("CHANGELOG.md"), Path(__file__).resolve().parent.parent / "CHANGELOG.md"]
    text = next(c for c in candidates if c.exists()).read_text(encoding="utf-8")
    match = re.search(
        rf"^## \[{re.escape(version)}\][^\n]*\n(.*?)(?=^## \[|\Z)",
        text,
        re.M | re.S,
    )
    if not match:
        return f"Veloce {version}."
    body = match.group(1).strip()
    body = re.sub(r"^---\s*$", "", body, flags=re.M).strip()
    return body or f"Veloce {version}."


def row(repo, version, label, color, logo, asset):
    """One downloads-table row: badge link plus download counter."""
    url = f"https://github.com/{repo}/releases/download/v{version}/{asset}"
    badge = f"https://img.shields.io/badge/{label}-{color}?logo={logo}"
    count = (
        f"https://img.shields.io/github/downloads/{repo}/v{version}/{asset}"
        "?displayAssetName=false&label=%20&color=green"
    )
    return (
        f'  <td><a href="{url}"><img src="{badge}" alt="{label}"></a></td>\n'
        f'  <td><a href="{url}"><img src="{count}" alt="downloads"></a></td>'
    )


def main():
    """Print the release notes for <version> <owner/repo>."""
    version, repo = sys.argv[1].lstrip("v"), sys.argv[2]
    lines = [
        "# Highlights",
        highlights(version),
        "",
        "## Downloads",
        "",
        "**Download based on your device:**",
        "",
        "**بر اساس دستگاه خود دانلود کنید:**",
        "",
        "<table>",
        "<thead><tr><th>OS</th><th>Download</th><th>Downloads</th></tr></thead>",
        "<tbody>",
    ]
    for os_label, assets in groups(version):
        for index, (label, color, logo, asset) in enumerate(assets):
            lines.append("<tr>")
            if index == 0:
                lines.append(f'  <td rowspan="{len(assets)}">{os_label}</td>')
            lines.append(row(repo, version, label, color, logo, asset))
            lines.append("</tr>")
    lines += ["</tbody>", "</table>", "", FOOTER.format(repo=repo)]
    print("\n".join(lines))


if __name__ == "__main__":
    main()
