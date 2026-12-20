# -*- coding: utf-8 -*-
"""Raises the app's version by one patch, in version.properties.

Kept out of release.sh because quoting a Python program inside a shell
heredoc that is itself written by a tool is exactly how the newlines in the
first attempt turned into literal line breaks.
"""
import io
import os

PATH = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                    "version.properties")


def main():
    out = []
    code = name = None
    for line in io.open(PATH, encoding="utf-8").read().splitlines():
        if line.startswith("versionCode="):
            code = int(line.split("=", 1)[1]) + 1
            out.append("versionCode=%d" % code)
        elif line.startswith("versionName="):
            major, minor, patch = line.split("=", 1)[1].split(".")
            name = "%s.%s.%d" % (major, minor, int(patch) + 1)
            out.append("versionName=%s" % name)
        else:
            out.append(line)

    if code is None or name is None:
        raise SystemExit("version.properties is missing versionCode or versionName")

    io.open(PATH, "w", encoding="utf-8").write("\n".join(out) + "\n")
    print("  %s (%d)" % (name, code))


if __name__ == "__main__":
    main()
