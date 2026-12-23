#!/usr/bin/env python3
"""Writes a placeholder google-services.json so CI can compile without the real one.

The values are fake: the resulting build compiles but cannot talk to Firebase.
Usage: python3 scripts/ci-google-services.py
"""
import json
import pathlib
import re

ROOT = pathlib.Path(__file__).resolve().parent.parent


def application_id(module):
    """The applicationId a module builds with, from version.properties or its build file."""
    props = (ROOT / "version.properties").read_text(encoding="utf-8")
    match = re.search(r"^applicationId=(\S+)$", props, re.M)
    if match:
        return match.group(1)
    gradle = (ROOT / module / "build.gradle.kts").read_text(encoding="utf-8")
    return re.search(r'applicationId\s*=\s*"([^"]+)"', gradle).group(1)


for module in ("app", "wear"):
    config = {
        "project_info": {"project_number": "1", "project_id": "ci-placeholder"},
        "client": [{
            "client_info": {
                "mobilesdk_app_id": "1:1:android:0000000000000000",
                "android_client_info": {"package_name": application_id(module)},
            },
            "oauth_client": [{"client_id": "ci-placeholder.apps.googleusercontent.com", "client_type": 3}],
            "api_key": [{"current_key": "AIzaSyCiPlaceholderCiPlaceholder00000"}],
        }],
    }
    path = ROOT / module / "google-services.json"
    if path.exists():
        print(f"{path} already exists, leaving it alone")
    else:
        path.write_text(json.dumps(config), encoding="utf-8")
