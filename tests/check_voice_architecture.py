"""Assert the explicit wake-service state boundaries remain free of speech decoding."""
from pathlib import Path
p=Path("app/src/main/java/com/lodoskent/lkqwen/VoiceService.java")
s=p.read_text(encoding="utf-8")
start=s.index("if(state==Mode.WAITING){")
end=s.index("if((state==Mode.DIALOGUE||state==Mode.DICTATION)",start)
waiting=s[start:end]
for banned in ("recognized(", "transcribe(", "VoiceText.afterWake(", "whisperProcess"):
    assert banned not in waiting, f"Standby must never use {banned}"
assert "keyword.matches(candidate.pcm)" in waiting
assert "Mode.ACKNOWLEDGING" in waiting
assert "pauseRecord(rec);status(message)" in s
assert "idleWake?18:65" in s
print("Voice architecture: standby is acoustic-only; explicit acknowledgement and conversation boundary verified")
