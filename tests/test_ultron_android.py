"""Contract test: the real upstream OrchestratorAgent and ToolExecutor execute
a tool, pass its actual result to the engine, and return an Android proposal.
Only the model transport is simulated, not the upstream agent or tools."""
import json
import unittest
from mehir_android import run, self_check


class Transport:
    def __init__(self, tool, args, allowed=True):
        self.tool, self.args, self.allowed = tool, args, allowed
        self.requests = []
        self.commands = []
    def engineReady(self):
        return True
    def validateCommand(self, command):
        self.commands.append(command)
        return self.allowed
    def complete(self, payload):
        data = json.loads(payload)
        self.requests.append(data)
        if len(self.requests) == 1:
            assert self.tool in [t["function"]["name"] for t in data["tools"]]
            msg = {"content": "", "tool_calls": [{"id": "call_one", "type": "function", "function": {
                "name": self.tool, "arguments": json.dumps(self.args)}}]}
            reason = "tool_calls"
        else:
            observation = data["messages"][-1]
            assert observation["role"] == "tool", observation
            assert observation["tool_call_id"] == "call_one", observation
            msg = {"content": observation["content"]}
            reason = "stop"
        return json.dumps({"choices": [{"message": msg, "finish_reason": reason}], "usage": {}})


class BridgeTest(unittest.TestCase):
    def test_import(self):
        self.assertIn("OpenUltron", self_check())
    def test_calculator_real_upstream(self):
        host = Transport("calculator", {"expression": "3*7"})
        value = json.loads(run(host, "3 kere 7", "[]", "Mehir", "", False))
        self.assertEqual(value["turns"], 2)
        self.assertTrue(value["tool_results"][0]["success"])
        self.assertIn("21", value["content"])
        self.assertIsNone(value["command"])
    def test_android_proposal(self):
        host = Transport("android_command", {"command": "uygulama aç: Instagram"})
        value = json.loads(run(host, "Instagram'ı aç", "[]", "Mehir", "", True))
        self.assertEqual(value["command"], "uygulama aç: Instagram")
        self.assertEqual(host.commands, ["uygulama aç: Instagram"])
        self.assertIn("henüz çalıştırılmadı", value["content"])
    def test_typed_app(self):
        host = Transport("android_open_app", {"app": "Instagram"})
        value = json.loads(run(host, "Instagram uygulamasını aç", "[]", "Mehir", "", True))
        self.assertEqual(value["command"], "uygulama aç: Instagram")
        self.assertTrue(value["tool_results"][0]["success"])
    def test_typed_alarm(self):
        host = Transport("android_alarm", {"time": "07:30", "every_day": True})
        value = json.loads(run(host, "Her gün 07:30 alarm kur", "[]", "Mehir", "", True))
        self.assertEqual(value["command"], "her gün 07:30 alarm kur")
    def test_invalid_alarm(self):
        host = Transport("android_alarm", {"time": "25:99"})
        value = json.loads(run(host, "Alarm kur", "[]", "Mehir", "", True))
        self.assertIsNone(value["command"])
        self.assertFalse(value["tool_results"][0]["success"])
    def test_deny(self):
        host = Transport("android_command", {"command": "desteklenmeyen"}, False)
        value = json.loads(run(host, "işlem", "[]", "Mehir", "", True))
        self.assertIsNone(value["command"])
        self.assertFalse(value["tool_results"][0]["success"])

if __name__ == "__main__":
    unittest.main()
