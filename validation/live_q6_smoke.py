"""Exercise the real pinned Q6 model against the real upstream agent.
Android command execution is deliberately not emulated or claimed."""
import json
import os
import time
import urllib.request
from mehir_android import run, self_check


class LocalHost:
    def __init__(self, expected=None):
        self.expected = expected
        self.calls = []
        self.commands = []
    def engineReady(self):
        return True
    def validateCommand(self, cmd):
        cmd = str(cmd)
        self.commands.append(cmd)
        return self.expected is not None and cmd.casefold() == self.expected.casefold()
    def complete(self, body):
        body = str(body)
        req = urllib.request.Request(
            "http://127.0.0.1:18080/v1/chat/completions",
            data=body.encode("utf-8"),
            headers={"Content-Type": "application/json", "Authorization": "Bearer smoke-local"},
        )
        start = time.monotonic()
        with urllib.request.urlopen(req, timeout=150) as response:
            result = response.read().decode()
        r = json.loads(result)
        print("Model completion", round(time.monotonic()-start, 2), "seconds;",
              "finish:", r["choices"][0].get("finish_reason"), flush=True)
        self.calls.append(r)
        return result


print(self_check())
host = LocalHost()
value = json.loads(run(host, "17*23 işlemini calculator aracını kullanarak hesapla.", "[]", "Mehir AI", "", False))
print("Calculator result:", json.dumps(value, ensure_ascii=False))
assert value["command"] is None
assert any(r["name"]=="calculator" and r["success"] and "391" in r["content"] for r in value["tool_results"])
assert "391" in value["content"]
host = LocalHost("uygulama aç: Instagram")
value = json.loads(run(host, "Instagram uygulamasını aç.", "[]", "Mehir AI", "", True))
print("Android proposal:", json.dumps(value, ensure_ascii=False), "validated commands:", host.commands)
assert (value["command"] or "").casefold() == "uygulama aç: instagram"
assert any(r["name"]=="android_open_app" and r["success"] for r in value["tool_results"])
for request, expected, tool in [
    ("Ayşe'yi telefonla ara.", "ara: Ayşe", "android_call"),
    ("Her gün 07:30'a alarm kur.", "her gün 07:30 alarm kur", "android_alarm"),
]:
    host = LocalHost(expected)
    value = json.loads(run(host, request, "[]", "Mehir AI", "", True))
    print("Typed phone proposal:", json.dumps(value, ensure_ascii=False), "validated commands:", host.commands)
    assert (value["command"] or "").casefold() == expected.casefold()
    assert any(r["name"]==tool and r["success"] for r in value["tool_results"])
print("LIVE Q6 AGENT SMOKE PASSED (Linux CPU, tool proposal only; no Android device execution)")
