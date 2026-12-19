"""Native sherpa-onnx BPE hotwords for common Android assistant vocabulary."""
from pathlib import Path
import functools, sys

# Common phone/domain nouns, not full commands or phrases copied from the test.
WORDS = ("alarm", "zamanlayıcı", "takvim", "hatırlatıcı", "gmail", "outlook",
         "instagram", "facebook", "whatsapp", "youtube", "telegram",
         "bluetooth", "wifi", "kamera", "galeri", "rehber", "telefon", "mesaj",
         "bildirim", "posta", "uygulama", "ayarlar", "fener", "spotify", "chrome")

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
    for word in WORDS:
        for row in seg("▁"+word): rows.append(" ".join(row))
    Path(output).write_text("\n".join(dict.fromkeys(rows))+"\n")
    print("Native assistant vocabulary:",len(rows),"BPE entries",flush=True)
if __name__=="__main__": generate(sys.argv[1],sys.argv[2])
