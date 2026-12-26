"""Evaluate a Turkish streaming transducer with sherpa-onnx's native KWS.
No handcrafted acoustic template or general speech transcription in KWS mode.
Synthetic test is only a feasibility gate; not a real-phone benchmark.
"""
import functools, json, os, subprocess, sys, wave
from pathlib import Path
import numpy as np
import sherpa_onnx
from voice_hotwords import generate
from huggingface_hub import HfApi, hf_hub_download

root=Path(sys.argv[1])
root.mkdir(exist_ok=True,parents=True)
audio=root/"audio"; audio.mkdir(exist_ok=True)
exe=os.environ["TTS_EXE"]; tts=Path(os.environ["TTS_DIR"])
phrases={
 "pos1":"Hey Mehir.", "pos2":"Hey Mehir!", "pos3":"Hey Mehir.",
 "pos4":"Hey Mehir.", "neg1":"Hey Nehir.", "neg2":"Hey Melih.",
 "neg3":"Hey Mehmet.", "neg4":"Mehir.", "neg5":"Hey şehir.",
 "neg6":"Merhaba, bugün hava çok güzel.", "neg7":"Hey, bir dakika.",
 "neg8":"Mehir, bana yardım et.", "neg9":"Selam Nehir.",
 "cmd1":"Sabah yediye alarm kur.", "cmd2":"İsmail'i ara.", "cmd3":"Instagram uygulamasını aç.",
 "cmd4":"Akşam sekize alarm kur.", "cmd5":"Saat on iki toplantıyı hatırlat.", "cmd6":"Hediye al.",
 "cmd7":"Gmail gelen kutusunu oku.", "cmd8":"Sabah altı alarmını kapat.", "cmd9":"Yemeğe gel.", "cmd10":"Gemiye gel.", "cmd11":"Sabah altıya alarm kur.",
}
for idx,(key,phrase) in enumerate(phrases.items()):
    sid=idx%4
    cmd=[exe,
       "--supertonic-duration-predictor="+str(tts/"duration_predictor.int8.onnx"),
       "--supertonic-text-encoder="+str(tts/"text_encoder.int8.onnx"),
       "--supertonic-vector-estimator="+str(tts/"vector_estimator.int8.onnx"),
       "--supertonic-vocoder="+str(tts/"vocoder.int8.onnx"),
       "--supertonic-tts-json="+str(tts/"tts.json"),
       "--supertonic-unicode-indexer="+str(tts/"unicode_indexer.bin"),
       "--supertonic-voice-style="+str(tts/"voice.bin"),
       "--sid="+str(sid),"--lang=tr","--output-filename="+str(audio/(key+".wav")),phrase]
    proc=subprocess.run(cmd,capture_output=True,text=True)
    if proc.returncode:
        raise RuntimeError(proc.stderr[-3000:])
    print("audio",key,phrase,"sid",sid,flush=True)

def samples(path):
    with wave.open(str(path),"rb") as w:
        assert w.getnchannels()==1 and w.getsampwidth()==2
        return np.frombuffer(w.readframes(w.getnframes()),dtype="<i2").astype(np.float32)/32768,w.getframerate()

def read_model(name):
    repo="atasoglu/"+name
    expected="032365c4fbe10411e3ae367b5f2e8eabb0711a82"
    info=HfApi().model_info(repo,revision=expected)
    assert info.sha==expected
    sha=info.sha
    paths=[x.rfilename for x in info.siblings]
    print("MODEL",repo,sha,"FILES",paths,flush=True)
    def best(suffix,prefer_c8=False):
        options=[p for p in paths if p.split("/")[-1]==suffix]
        if prefer_c8:
            c8=[p for p in options if p.startswith("c8/")]
            if c8: return c8[0]
        if suffix in options: return suffix
        return options[0]
    wanted=[best("encoder.int8.onnx",True),best("decoder.onnx",True),best("joiner.int8.onnx",True),best("tokens.txt")]
    local=[hf_hub_download(repo_id=repo,filename=p,revision=sha) for p in wanted]
    print("PIN",name,sha,wanted,flush=True)
    return sha,wanted,local

def token_candidates(text,tokens):
    target="▁"+text.replace(" ","▁")
    vocab={s.rsplit(" ",1)[0] for s in Path(tokens).read_text().splitlines() if " " in s}
    @functools.lru_cache(None)
    def seg(i):
        if i==len(target): return [()]
        out=[]
        for j in range(len(target),i,-1):
            t=target[i:j]
            if t in vocab:
                for rest in seg(j): out.append((t,)+rest)
        return sorted(out,key=lambda x:(len(x),x))[:16]
    return seg(0)

def detect(kws,path):
    a,sr=samples(path)
    stream=kws.create_stream()
    # Feed short frames as Android does, plus tail silence for endpoint.
    a=np.concatenate([a,np.zeros(int(sr*1.0),dtype=np.float32)])
    for i in range(0,len(a),max(1,sr//10)):
        stream.accept_waveform(sr,a[i:i+sr//10])
        while kws.is_ready(stream):
            kws.decode_stream(stream)
            result=kws.get_result(stream)
            if result: return result
    stream.input_finished()
    while kws.is_ready(stream):
        kws.decode_stream(stream)
        result=kws.get_result(stream)
        if result: return result
    return ""

report=[]
for name in ("seda-v0.2",):
    try:
        sha,files,(enc,dec,join,tokens)=read_model(name)
        seg=token_candidates("hey mehir",tokens)
        print("SEGMENTS",name,seg,flush=True)
        if not seg: continue
        kw=root/(name+".txt")
        # Exact Turkish words encoded as transducer units. No phonetic aliases.
        kw.write_text("\n".join(" ".join(s)+" @wake" for s in seg)+"\n")
        import unicodedata, gc
        def norm(t):return "".join(ch for ch in unicodedata.normalize("NFD",t.casefold()) if unicodedata.category(ch)!="Mn").replace("ı","i")
        wordsets={"cmd1":["yedi","alarm","kur"],"cmd2":["ismail","ara"],"cmd3":["instagram","uygulama","ac"],"cmd4":["sekiz","alarm","kur"],"cmd5":["on iki","toplanti","hatirla"],"cmd6":["hediye","al"],"cmd7":["gmail","gelen","kutu","oku"],"cmd8":["alti","alarm","kapat"],"cmd9":["yeme","gel"],"cmd10":["gemi","gel"],"cmd11":["sabah","alti","alarm","kur"]}
        hotwords=root/"assistant-hotwords.txt"
        generate(tokens,hotwords)
        configurations=[]
        for variant in ("c32",):
            if variant=="c8": e,d,j=enc,dec,join
            else:
                e,d,j=[hf_hub_download(repo_id="atasoglu/"+name,filename=variant+"/"+f,revision=sha) for f in ("encoder.int8.onnx","decoder.onnx","joiner.int8.onnx")]
            for lm_scale in (0.3,):
                args={}
                if lm_scale:
                    args={"lm":hf_hub_download(repo_id="atasoglu/"+name,filename="lm/rnnlm.int8.onnx",revision=sha),"lm_scale":lm_scale}
                rec=sherpa_onnx.OnlineRecognizer.from_transducer(tokens=tokens,encoder=e,decoder=d,joiner=j,num_threads=2,sample_rate=16000,feature_dim=80,decoding_method="modified_beam_search",max_active_paths=16,model_type="zipformer2",hotwords_file=str(hotwords),hotwords_score=2.0,**args)
                results_asr={}
                for key in wordsets:
                    a,sr=samples(audio/(key+".wav"))
                    st=rec.create_stream();st.accept_waveform(sr,np.concatenate([a,np.zeros(int(sr*1.25),dtype=np.float32)]));st.input_finished()
                    while rec.is_ready(st):rec.decode_stream(st)
                    results_asr[key]=rec.get_result(st)
                n=sum(all(word in norm(results_asr[k]) for word in words) for k,words in wordsets.items())
                # Ordinary food/gift commands must not become branded mail actions.
                for key in ("cmd6","cmd9","cmd10"):
                    if any(name in norm(results_asr[key]).split() for name in ("gmail","outlook","whatsapp","telegram","instagram","facebook")):
                        n=-1
                        break
                print("ASR_VARIANT",variant,lm_scale,n,json.dumps(results_asr,ensure_ascii=False),flush=True)
                configurations.append((variant,lm_scale,n,results_asr))
                del st,rec
                gc.collect()
        asr_results=configurations[0][3]
        for score,threshold in ((1.5,.25),):
            kws=sherpa_onnx.KeywordSpotter(tokens=tokens,encoder=enc,decoder=dec,joiner=join,
                num_threads=2,keywords_file=str(kw),max_active_paths=16,keywords_score=score,
                keywords_threshold=threshold,num_trailing_blanks=1,provider="cpu")
            results={key:detect(kws,audio/(key+".wav"))=="wake" for key in phrases}
            pos=sum(results[k] for k in phrases if k.startswith("pos"));neg=sum(results[k] for k in phrases if not k.startswith("pos"))
            row={"asr_variants":configurations,"model":name,"revision":sha,"files":files,"score":score,"threshold":threshold,"positive":pos,"false_positive":neg,"results":results,"segments":[" ".join(x) for x in seg],"asr_commands":{k:v for k,v in asr_results.items() if k.startswith("cmd")}}
            report.append(row);print("RESULT",json.dumps(row,ensure_ascii=False),flush=True)
    except Exception as e:
        print("MODEL ERROR",name,repr(e),flush=True)
(root/"report.json").write_text(json.dumps(report,ensure_ascii=False,indent=2))
passed=[x for x in report if x["positive"]==4 and x["false_positive"]==0]
print("PASSED CANDIDATES",json.dumps(passed,ensure_ascii=False),flush=True)
if not passed or not any(x["asr_variants"][0][2]==sum(k.startswith("cmd") for k in phrases) for x in passed):sys.exit(1)

