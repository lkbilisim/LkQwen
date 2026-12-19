from pathlib import Path
p=Path("app/src/main/java/com/lodoskent/lkqwen")
service=(p/"VoiceService.java").read_text()
adapter=(p/"SedaVoice.java").read_text()
waiting=service.split("if(state==Mode.WAITING||state==Mode.TEST)",1)[1].split("if((state==Mode.DIALOGUE",1)[0]
assert "model.detect(wakeFrame,n)" in waiting
assert "model.recognize(" not in waiting
assert "model.listen()" in waiting
assert "new KeywordSpotter" in adapter and "new OnlineRecognizer" in adapter
for obsolete in ("WakeKeyword", "WakeProfile", "org.vosk", "libmehirwhisper", "whisperProcess"):
    assert obsolete not in service, obsolete
assert "kws.release()" in adapter and "asr.release()" in adapter
print("Native keyword-only standby; single acoustic model, mutually exclusive decoder instances.")
