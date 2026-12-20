"""Native sherpa-onnx BPE hotwords for common Android assistant vocabulary."""
from pathlib import Path
import functools, sys

# Common phone/domain nouns and compositional Turkish clock phrases.
# Contextual number variants bias time expressions, not unrelated words such as "hediye".
WORDS = ("alarm", "zamanlayıcı", "takvim", "hatırlatıcı", "gmail", "outlook",
         "instagram", "facebook", "whatsapp", "youtube", "telegram",
         "bluetooth", "wifi", "kamera", "galeri", "rehber", "telefon", "mesaj",
         "bildirim", "posta", "uygulama", "ayarlar", "fener", "spotify", "chrome")

HOURS = ("bir", "iki", "üç", "dört", "beş", "altı", "yedi", "sekiz", "dokuz", "on", "on bir", "on iki")
HOUR_DATIVE = ("bire", "ikiye", "üçe", "dörde", "beşe", "altıya", "yediye", "sekize", "dokuza", "ona", "on bire", "on ikiye")
CLOCK_PHRASES = tuple(f"{context} {hour}" for context in ("saat", "sabah", "akşam", "gece") for hour in HOURS + HOUR_DATIVE)

# Bias ordinary Turkish command endings and app actions without rewriting the transcript.
ACTION_PHRASES = tuple(f"{obj} {verb}" for obj in ("alarm", "alarmı", "zamanlayıcı", "zamanlayıcıyı")
                       for verb in ("kur", "kapat", "iptal et", "göster")) + tuple(
    f"{obj} {verb}" for obj in ("hatırlatıcı", "hatırlatıcıyı", "görev", "görevi", "plan", "planı")
    for verb in ("ekle", "iptal et", "listele")) + tuple(
    f"{obj} {verb}" for obj in ("mesajları", "mesajlarımı", "e posta", "e postaları", "e postalarımı",
                                "gelen kutusunu", "okunmamış mesajları", "okunmamış mailleri")
    for verb in ("oku", "özetle", "raporla")) + tuple(
    f"{app} {action}" for app in ("gmail", "outlook", "whatsapp", "telegram", "instagram", "facebook")
    for action in ("aç", "mesajları oku", "gelen kutusunu oku"))

def generate(tokens, output):
    vocab={s.rsplit(" ",1)[0] for s in Path(tokens).read_text().splitlines() if " " in s}
    @functools.lru_cache(None)
    def seg(target):
        if not target: return [()]
        out=[]
        for i in range(len(target),0,-1):
            t=target[:i]
            if t in vocab:
                for rest in seg(target[i:]): out.append((t,)+rest)
        return sorted(out,key=lambda x:(len(x),x))[:2]
    rows=[]
    for word in WORDS + CLOCK_PHRASES + ACTION_PHRASES:
        for row in seg("▁"+word.replace(" ","▁")): rows.append(" ".join(row))
    Path(output).write_text("\n".join(dict.fromkeys(rows))+"\n")
    print("Native assistant vocabulary:",len(rows),"BPE entries",flush=True)
if __name__=="__main__": generate(sys.argv[1],sys.argv[2])

