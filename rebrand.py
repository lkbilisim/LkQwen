"""Brand upstream Android only; no replacement AI, tools, voice or command engine."""
from pathlib import Path
import json, re, shutil, sys, struct, zlib

root=Path(sys.argv[1]).resolve()
front=root/'frontend'
android=root/'android'
native=android/'src-tauri/gen/android'
old='com.ultron.phone'
new='com.lodoskent.mehirai'

def edit(path, fn):
    s=path.read_text(encoding='utf-8')
    t=fn(s)
    if s!=t: path.write_text(t, encoding='utf-8')

def replace_exact(p, a, b):
    def change(s):
        assert a in s, f'Missing branding target in {p}: {a}'
        return s.replace(a,b)
    edit(p,change)

# External protocol and service identifiers stay intact. Only standalone display
# name tokens are replaced. Code identifiers such as UltronPage are unchanged.
def brand(s):
    s=s.replace('Open Ultron · by Nitish','Mehir AI · LodosKent')
    s=s.replace('Open Ultron','Mehir AI')
    s=re.sub(r'(?<![\w./-])Ultron(?![\w/-])','Mehir',s)
    s=re.sub(r'(?<![\w./-])ULTRON(?![\w/-])','MEHIR AI',s)
    return s

# Apply to app source, not lockfiles, dependency names, source attribution,
# generated files, test fixtures or desktop backend.
for p in (front/'src').rglob('*'):
    if p.suffix in ('.ts','.tsx','.css') and not re.search(r'\.test\.',p.name):
        edit(p,brand)
for p in (front/'index.html',front/'vite.config.ts',front/'public/sentinel/index.html'):
    edit(p,brand)
for p in (native/'app/src/main').rglob('*'):
    if p.suffix in ('.kt','.xml'):
        edit(p,brand)
# Explicitly separate the app identity from both upstream and old LKQwen.
for p in (android/'src-tauri').rglob('*'):
    if p.is_file() and p.suffix in ('.kt','.kts','.rs','.json','.xml','.pro','.properties'):
        edit(p,lambda s:s.replace(old,new).replace('com/ultron/phone','com/lodoskent/mehirai'))
for p in sorted(native.rglob('phone'),key=lambda p:len(p.parts),reverse=True):
    if p.is_dir() and p.parent.name=='ultron' and p.parent.parent.name=='com':
        dest=p.parent.parent/'lodoskent/mehirai'
        dest.parent.mkdir(parents=True,exist_ok=True)
        shutil.move(str(p),str(dest))
        p.parent.rmdir()
conf=android/'src-tauri/tauri.conf.json'
def config(s):
    c=json.loads(s)
    c['productName']='Mehir AI'
    c['identifier']=new
    for w in c['app']['windows']: w['title']='Mehir AI'
    return json.dumps(c,ensure_ascii=False,indent=2)+'\n'
edit(conf,config)
strings=native/'app/src/main/res/values/strings.xml'
replace_exact(strings,'<string name="app_name">"Mehir"</string>','<string name="app_name">"Mehir AI"</string>')
replace_exact(strings,'<string name="main_activity_title">"Mehir"</string>','<string name="main_activity_title">"Mehir AI"</string>')
replace_exact(front/'index.html','<title>Mehir</title>','<title>Mehir AI</title>')
replace_exact(front/'vite.config.ts',"name: 'Mehir',","name: 'Mehir AI',")
replace_exact(front/'src/components/PhoneHud.tsx','<b>MEHIR AI</b>','<b>MEHIR AI</b>')
# Rename the spoken name in matching rules without changing their behavior.
page=front/'src/pages/UltronPage.tsx'
replace_exact(page,'ultron|ultrons|ultran|altron|alltron|all tron|ul tron|ultra on','mehir|mehır|me heer|meher|ultron|ultrons|ultran|altron|alltron|all tron|ul tron|ultra on')
for relative in ['src/pages/UltronPage.tsx','src/lib/phone.ts','src/lib/skills.ts','src/lib/teach.ts','src/lib/notices.ts','src/lib/commands.ts','src/lib/routines.ts']:
    p=front/relative
    if p.exists():
        edit(p,lambda s:s.replace('(ultron\\W+)', '((?:mehir|ultron)\\W+)').replace('(?:ultron[','(?:(?:mehir|ultron)[').replace('(ultron[','((?:mehir|ultron)[').replace('(ultron|please','(mehir|ultron|please').replace('please|ultron|sir','please|mehir|ultron|sir'))
# Do not present another author's donation account, social promotion, or
# updater as the rebranded product. Retain the actual Pilot consent and buttons.
phone_settings=front/'src/components/PhoneSettings.tsx'
def settings(s):
    s='\n'.join(l for l in s.split('\n') if not ('<Row icon={Heart} name=' in l))
    s=s.replace('ExternalLink, Heart, KeyRound','ExternalLink, KeyRound')
    s=s.replace('Open source, by Nitish and contributors','Open source · LodosKent')
    s=s.replace("['instagram', 'Made by Nitish', '@mrashwathama on Instagram'], ", '')
    return s
edit(phone_settings,settings)
def pilot_dialog(s):
    s=s.replace('title="Pilot is a premium feature. You get it free."','title="Mehir AI Pilot"')
    s=s.replace('            <Instagram className="jv-reset" />\n','')
    s=s.replace('            ⭐ Star on GitHub\n','            Source code\n')
    return s
edit(page,pilot_dialog)
support=front/'src/components/SupportBill.tsx'
# Keep component API and layout; remove upstream donation destination from this build.
# Mobile Pilot reuses this modal, so preserve its child warnings and start/allow buttons.
def no_donation(s):
    marker='export function SupportBill('
    assert marker in s
    return '''import { type ReactNode } from 'react';
import { X } from 'lucide-react';
import { useDialogFocus } from '../lib/useDialogFocus';
export const WAYS = { upi: { id: '', qr: '', treats: ['chai'] }, usdt: { id: '', qr: '', treats: ['coffee'] } };
export function SupportBill({ title, onClose, foot, children }: { title?: string; onClose: () => void; foot?: ReactNode; children: ReactNode }) {
  const dialog = useDialogFocus<HTMLElement>(true);
  return (
    <div className="jv-scrim jv-tour-scrim" onClick={onClose}>
      <section ref={dialog} tabIndex={-1} className={`jv-panel jv-bill ${foot ? 'jv-bill-footed' : ''}`} role="dialog" aria-modal="true" aria-label="Mehir AI" onClick={(e) => e.stopPropagation()}>
        <button className="jv-icon jv-bill-x" onClick={onClose} aria-label="Close" autoFocus><X size={18} /></button>
        <div className="jv-bill-ask">{title && <h2>{title}</h2>}<div className="jv-bill-free">{children}<button className="jv-reset" onClick={onClose}>Close</button></div></div>
        {foot && <div className="jv-bill-foot">{foot}</div>}
      </section>
    </div>
  );
}
'''.replace('\\`','`').replace('\\${','${')
edit(support,no_donation)
# Retain the release mechanism, but only consult the owner's repository.
# Provider names and upstream credits remain factual.
for p in [front/'src/lib/update.ts',front/'src/lib/errorReport.ts',front/'src/pages/UltronPage.tsx',front/'src/lib/brain.ts',native/'app/src/main/java/com/lodoskent/mehirai/UpdatePlugin.kt',native/'app/src/main/java/com/lodoskent/mehirai/BrainPlugin.kt']:
    edit(p,lambda s:s.replace('codeWithNitish01/OpenUltron','lkbilisim/LkQwen'))
for p in (native/'app/src/test').rglob('UpdateRulesTest.kt'):
    edit(p,lambda s:s.replace('codeWithNitish01/OpenUltron','lkbilisim/LkQwen'))
# Preserve correct source link for licenses, independent of app update location.
brain=native/'app/src/main/java/com/lodoskent/mehirai/BrainPlugin.kt'
edit(brain,lambda s:s.replace('https://github.com/lkbilisim/LkQwen/blob/main/android/CREDITS.md','https://github.com/codeWithNitish01/OpenUltron/blob/06c4a7314b424253424c27a6e8105bb7f9ceabd1/android/CREDITS.md').replace('https://github.com/lkbilisim/LkQwen#privacy','https://github.com/codeWithNitish01/OpenUltron/blob/06c4a7314b424253424c27a6e8105bb7f9ceabd1/android/README.md#security'))
# Store complete mandatory unmodified licenses and notices inside installed APK.
legal=front/'public/legal'; legal.mkdir(exist_ok=True)
for source,target in [(root/'LICENSE','LICENSE.txt'),(root/'NOTICE','NOTICE.txt'),(android/'CREDITS.md','CREDITS.md')]:
    shutil.copyfile(source,legal/target)
(legal/'MODIFICATIONS.txt').write_text('Mehir AI is a rebranded derivative of OpenUltron Android (upstream commit 06c4a7314b424253424c27a6e8105bb7f9ceabd1). Branding, app package identity, promotional links and update channel changed. Original licenses and notices retained.\n',encoding='utf-8')
# Generic M icon until a LodosKent crest file is supplied. Preserve original
# orb / humanoid interface. Generate PNGs at the original resource dimensions.
def png(w,h,foreground=False):
    def distance(x,y,a,b,c,d):
        along=max(0,min(1,((x-a)*(c-a)+(y-b)*(d-b))/((c-a)**2+(d-b)**2)))
        return ((x-(a+along*(c-a)))**2+(y-(b+along*(d-b)))**2)**.5
    seg=[(.29,.69,.29,.31),(.29,.31,.5,.53),(.5,.53,.71,.31),(.71,.31,.71,.69)]
    rows=[]
    for j in range(h):
        row=bytearray([0])
        for i in range(w):
            x,y=(i+.5)/w,(j+.5)/h
            on=min(distance(x,y,*g) for g in seg)<.035
            row.extend((242,240,238,255) if on else ((0,0,0,0) if foreground else (10,2,3,255)))
        rows.append(row)
    def chunk(n,data):
        return struct.pack('>I',len(data))+n+data+struct.pack('>I',zlib.crc32(n+data)&0xffffffff)
    return b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',w,h,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(b''.join(rows),9))+chunk(b'IEND',b'')
for p in list((native/'app/src/main/res').glob('mipmap-*/*.png'))+[android/'src-tauri/icons/icon.png']+[front/'public'/f for f in ['pwa-192x192.png','pwa-512x512.png','apple-touch-icon.png']]:
    data=p.read_bytes(); assert data[:8]==b'\x89PNG\r\n\x1a\n'
    w,h=struct.unpack('>II',data[16:24]); p.write_bytes(png(w,h,'foreground' in p.name))
ico=png(32,32)
(front/'public/favicon.ico').write_bytes(struct.pack('<HHHBBBBHHII',0,1,1,32,32,0,0,1,32,len(ico),22)+ico)
# Remove original donation QR assets from the Android bundle.
shutil.rmtree(front/'public/support',ignore_errors=True)
print('Original Android source retained; Mehir AI branding applied.')
