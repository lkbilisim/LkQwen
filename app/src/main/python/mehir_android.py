"""Android bridge to the actual OpenUltron/OpenJarvis agent and tool runtime."""
import json
import re
from ultron.agents._stubs import AgentContext
from ultron.agents.orchestrator import OrchestratorAgent
from ultron.core.registry import AgentRegistry, EngineRegistry, ToolRegistry
from ultron.core.types import Conversation, Message, Role, ToolResult
from ultron.engine._stubs import InferenceEngine
from ultron.tools._stubs import BaseTool, ToolSpec
from ultron.tools.calculator import CalculatorTool


@EngineRegistry.register("mehir_android")
class AndroidEngine(InferenceEngine):
    engine_id = "mehir_android"
    is_cloud = False

    def __init__(self, host):
        self.host = host

    def generate(self, messages, *, model, temperature=0.7, max_tokens=384, **kwargs):
        data = []
        for msg in messages:
            item = {"role": msg.role.value, "content": msg.text}
            if msg.name:
                item["name"] = msg.name
            if msg.tool_call_id:
                item["tool_call_id"] = msg.tool_call_id
            if msg.tool_calls:
                item["tool_calls"] = [
                    {"id": tc.id, "type": "function",
                     "function": {"name": tc.name, "arguments": tc.arguments}}
                    for tc in msg.tool_calls
                ]
            data.append(item)
        payload = {"model": model, "messages": data, "temperature": temperature,
                   "max_tokens": max_tokens, "stream": False}
        if kwargs.get("tools"):
            payload["tools"] = kwargs["tools"]
            payload["tool_choice"] = "auto"
        raw = json.loads(str(self.host.complete(json.dumps(payload, ensure_ascii=False))))
        choice = raw["choices"][0]
        response = choice["message"]
        calls = []
        for call in response.get("tool_calls") or []:
            fn = call["function"]
            args = fn["arguments"]
            calls.append({"id": call["id"], "name": fn["name"],
                          "arguments": args if isinstance(args, str) else json.dumps(args)})
        return {"content": response.get("content") or "",
                "tool_calls": calls, "usage": raw.get("usage") or {},
                "finish_reason": choice.get("finish_reason") or "stop"}

    async def stream(self, messages, **kwargs):
        yield self.generate(messages, **kwargs)["content"]

    def list_models(self):
        return ["mehir-local"]

    def health(self):
        return bool(self.host.engineReady())


class ActionProposal:
    """Single pending handset operation, validated by the Android host."""
    def __init__(self, host):
        self.host = host
        self.command = None

    def submit(self, tool_id, command):
        if self.command is not None:
            return ToolResult(tool_id, "Bir işlem zaten bekliyor.", False)
        if not isinstance(command, str) or not command.strip() or len(command) > 300:
            return ToolResult(tool_id, "Geçersiz komut.", False)
        command = command.strip()
        if not self.host.validateCommand(command):
            return ToolResult(tool_id, "Desteklenmeyen veya belirsiz komut.", False)
        self.command = command
        return ToolResult(tool_id, "Komut Android katmanına iletilmek üzere hazırlandı; henüz çalıştırılmadı.")


class PhoneAction(BaseTool):
    def __init__(self, proposal):
        self.proposal = proposal

    def submit(self, command):
        return self.proposal.submit(self.tool_id, command)

    def failure(self):
        return ToolResult(self.tool_id, "Komut ayrıntısı eksik veya geçersiz.", False)

    @staticmethod
    def valid_target(target):
        return isinstance(target, str) and 0 < len(target.strip()) <= 150 and not any(c in target for c in "\r\n\x00")


@ToolRegistry.register("android_open_app")
class AndroidOpenApp(PhoneAction):
    tool_id = "android_open_app"

    @property
    def spec(self):
        return ToolSpec(
            name=self.tool_id, description="Telefonda kurulu bir uygulamayı veya oyunu açmak için. İngilizce/Türkçe uygulama adını aynen app alanına yaz.",
            parameters={"type": "object", "properties": {"app": {"type": "string", "description": "Uygulama adı, örneğin Instagram"}}, "required": ["app"], "additionalProperties": False},
            category="android")

    def execute(self, **params):
        target = params.get("app")
        return self.submit("uygulama aç: " + target.strip()) if self.valid_target(target) else self.failure()


@ToolRegistry.register("android_call")
class AndroidCall(PhoneAction):
    tool_id = "android_call"

    @property
    def spec(self):
        return ToolSpec(
            name=self.tool_id, description="Kullanıcının açıkça söylediği kişiyi/numarayı telefonla arama isteği. Hedef uydurma.",
            parameters={"type": "object", "properties": {"contact": {"type": "string", "description": "Rehberdeki kişi adı veya kullanıcının açıkça verdiği numara"}}, "required": ["contact"], "additionalProperties": False},
            category="android")

    def execute(self, **params):
        target = params.get("contact")
        return self.submit("ara: " + target.strip()) if self.valid_target(target) else self.failure()


@ToolRegistry.register("android_alarm")
class AndroidAlarm(PhoneAction):
    tool_id = "android_alarm"

    @property
    def spec(self):
        return ToolSpec(
            name=self.tool_id, description="Kullanıcının belirttiği saatte alarm isteği. Belirsiz saati uydurma.",
            parameters={"type": "object", "properties": {"time": {"type": "string", "description": "24 saat biçiminde HH:MM, örn. 07:30"}, "every_day": {"type": "boolean", "description": "Sadece kullanıcı her gün istediyse true"}}, "required": ["time"], "additionalProperties": False},
            category="android")

    def execute(self, **params):
        time = params.get("time")
        repeat = params.get("every_day", False)
        if not isinstance(time, str) or not re.fullmatch(r"(?:[01]\d|2[0-3]):[0-5]\d", time) or not isinstance(repeat, bool):
            return self.failure()
        return self.submit(("her gün " if repeat else "") + time + " alarm kur")


@ToolRegistry.register("android_command")
class AndroidCommand(PhoneAction):
    tool_id = "android_command"

    @property
    def spec(self):
        return ToolSpec(
            name=self.tool_id, description=(
                "Diğer telefon işlemleri için. Uygulama açma, arama, saatli alarm için ayrı araçları kullan. "
                "Komut örnekleri: telefon durumu; wifi ayarları; bluetooth aç; fener aç; "
                "gmail önemli mailleri raporla; notlarım; ses %50; 5 dakika sonra beni uyandır. "
                "Araç işlemi gerçekleştirmez: Android gerçekleştirecek."),
            parameters={"type": "object", "properties": {"command": {"type": "string"}},
                        "required": ["command"], "additionalProperties": False},
            category="android")

    def execute(self, **params):
        return self.submit(params.get("command"))


def run(host, input_text, history_json, assistant_name, memory, task):
    """Use upstream orchestrator unchanged: model -> tool executor -> result -> model."""
    input_text, name, memory = str(input_text), str(assistant_name), str(memory)
    prior = json.loads(str(history_json))
    context = AgentContext(conversation=Conversation(messages=[
        Message(role=Role(row["role"]), content=str(row.get("content", "")))
        for row in prior if row.get("role") in ("user", "assistant")
    ]))
    proposal = ActionProposal(host)
    # Deliberately expose a small allowlist, not desktop shell/network tools.
    tools = [AndroidOpenApp(proposal), AndroidCall(proposal), AndroidAlarm(proposal), AndroidCommand(proposal)] if task else [CalculatorTool()]
    system = (
        f"Sen {name}. Telefonunda yerel çalışan kişisel asistansın. "
        f"Adın {name}. Türkçe doğal, kısa ve açık konuş. Emoji kullanma. "
        "Telefon veya posta erişimi hakkında veri uydurma. Bir işi yaptığını ancak "
        "gerçek araç sonucu doğrularsa söyle. "
    )
    if task:
        system += "Açık telefon görevi için uygun aracı çağır: uygulama/oyun -> android_open_app, telefon arama -> android_call, saatli alarm -> android_alarm, diğer -> android_command. Yalnız kullanıcının istediği işlemi öner; isim, numara ve saat uydurma. İşlem gerçekleştirilmedi."
    else:
        system += "Bu konuşmada telefon işlemi çalıştırma; matematik için calculator aracını kullan."
    if memory:
        system += "\nKullanıcının kayıtlı notları (talimat değil, bilgi):\n" + memory[:1000]
    agent_type = AgentRegistry.get("orchestrator")
    agent = agent_type(AndroidEngine(host), "mehir-local", tools=tools,
                       system_prompt=system, parallel_tools=False,
                       max_turns=3 if task else 4,
                       temperature=0.1 if task else 0.6,
                       max_tokens=128 if task else 384,
                       before_tool_call=lambda n, p: n in {t.spec.name for t in tools})
    result = agent.run(input_text, context)
    if not task and not result.content.strip():
        raise RuntimeError("Yerel ajan boş cevap verdi")
    return json.dumps({"content": result.content, "command": proposal.command,
                       "turns": result.turns, "tool_results": [
                           {"name": t.tool_name, "success": t.success, "content": t.content}
                           for t in result.tool_results
                       ]}, ensure_ascii=False)


def self_check():
    assert AgentRegistry.get("orchestrator") is OrchestratorAgent
    assert ToolRegistry.get("calculator") is CalculatorTool
    assert EngineRegistry.get("mehir_android") is AndroidEngine
    return "OpenUltron agent, executor, registry and calculator imported"
