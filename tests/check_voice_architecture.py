from pathlib import Path
p=Path("app/src/main/java/com/lodoskent/lkqwen")
service=(p/"VoiceService.java").read_text()
adapter=(p/"SedaVoice.java").read_text()
waiting=service.split("if(state==Mode.WAITING||state==Mode.TEST)",1)[1].split("if((state==Mode.DIALOGUE",1)[0]
assert "model.detect(wakeFrame,n)" in waiting
assert "model.recognize(" not in waiting
# Keyword detection must not pause recording or load ASR before command capture.
detection=waiting.split("if(!model.detect(wakeFrame,n))continue;",1)[1]
assert "pauseRecord(rec)" not in detection
assert "model.listen()" not in detection
assert "wakeAudio.drain()" in detection
assert "wakeAudio.add(wakeFrame,n)" in waiting
# Playback and reply preparation cannot be fed into command recognition.
capture=service.split("private Capture capture(",1)[1].split("private static void append",1)[0]
assert "playbackGuard.blocked(speech.active()||speech.playing(),VoiceBridge.busy,now)" in capture
assert "out.reset()" in capture and "wakePrefix=null;start=now" in capture
assert "if(speech.enabled())speech.speak(" not in detection
assert "araya girebilirsin" not in service
assert "new KeywordSpotter" in adapter and "new OnlineRecognizer" in adapter
for obsolete in ("WakeKeyword", "WakeProfile", "org.vosk", "libmehirwhisper", "whisperProcess"):
    assert obsolete not in service, obsolete
assert "kws.release()" in adapter and "asr.release()" in adapter
print("Native keyword-only standby; single acoustic model, mutually exclusive decoder instances.")
