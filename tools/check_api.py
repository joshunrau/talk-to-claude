"""Checks every Android method, constructor and field the app uses against Android's published API list."""
import re,subprocess,sys
api,dex=sys.argv[1:3]
cls={};cur=None;pkg=''
def erase(t):
    t=re.sub(r'@\S+(\([^)]*\))?\s+','',t).strip()
    while '<' in t: t=re.sub(r'<[^<>]*>','',t)
    return t.strip()
def norm(t):
    t=re.sub(r'^java\.lang\.(?=[A-Z]\w*(\[\])*$)','',t)
    return re.sub(r'^[A-Z](?=(\[\])*$)','Object',t) # a type parameter such as T
def split(a):
    out=[];d=0;c=''
    for ch in a:
        if ch in '<(':d+=1
        if ch in '>)':d-=1
        if ch==','and d==0: out.append(c);c=''
        else:c+=ch
    if c.strip():out.append(c)
    return [norm(erase(x).replace('...','[]').split(' ')[0]) for x in out]
for l in open(api):
    m=re.match(r'package (\S+) \{',l)
    if m: pkg=m[1];continue
    m=re.match(r'  (?:@.*?\s)?.*?\b(class|interface|@interface|enum) ([\w.]+)(?:<.*?>)?(.*)\{',l)
    if m and not l.startswith('    '):
        cur=pkg+'.'+m[2]; ext=re.search(r'extends ([\w.<>, ]+?)(?: implements|\s*$)',m[3]); imp=re.search(r'implements (.*)',m[3])
        sup=[erase(ext[1])] if ext else ['java.lang.Object']
        if imp: sup+=[erase(x) for x in imp[1].split()]
        cls[cur]={'sup':sup,'m':set(),'f':set()};continue
    if cur is None: continue
    s=l.strip().rstrip(';')
    m=re.match(r'(ctor|method) (.*)$',s)
    if m:
        b=m[2]; b=re.sub(r' throws .*','',b); i=b.index('(') if b.startswith('@')==False else None
        mm=re.search(r'([\w.]+)\((?=(.*)\)$)',re.sub(r'@\w[\w.]*(\([^()]*\))?\s+','',b))
        if mm:
            n='<init>' if m[1]=='ctor' else mm[1]
            cls[cur]['m'].add((n,tuple(split(mm[2]))))
    m=re.match(r'(field|enum_constant) .*?(\w+)( =.*)?$',s)
    if m: cls[cur]['f'].add(m[2])
def desc(d):
    r=[];i=0;pr=dict(Z='boolean',I='int',J='long',F='float',V='void',D='double',B='byte',C='char',S='short')
    while i<len(d):
        a=0
        while d[i]=='[':a+=1;i+=1
        if d[i]=='L':
            j=d.index(';',i);t=d[i+1:j].replace('/','.').replace('$','.');i=j+1
        else:t=pr[d[i]];i+=1
        r.append(norm(t+'[]'*a))
    return tuple(r)
def has(c,k,v,seen=()):
    if c not in cls: return None
    if v in cls[c][k]: return True
    for s in cls[c]['sup']:
        if '.' not in s: s=c.rsplit('.',1)[0]+'.'+s
        if has(s,k,v): return True
    return False
out=subprocess.run(['dexdump','-d',dex],capture_output=True,text=True).stdout
sup={}
used=set(re.findall(r'L(android/[\w/$]+);\.([\w<>$]+):(\(.*?\)\S+|\S+)',out))
BASE={'HelperService':'android.accessibilityservice.AccessibilityService','HandOffActivity':'android.app.Activity','MainActivity':'android.app.Activity','CarTileService':'android.service.media.MediaBrowserService'}
own=set(re.findall(r'L(personal/[\w/$]+);\.([\w<>$]+):(\(.*?\)\S+)',out))
bad=0;n=0
for c,name,d in sorted(used):
    cn=c.replace('/','.').replace('$','.');n+=1
    if d.startswith('('):
        a=desc(d[1:d.index(')')]); ok=has(cn,'m',(name,a))
    else: ok=has(cn,'f',name)
    if not ok: bad+=1; print('MISSING' if ok is False else 'UNKNOWN CLASS',cn,name,d)
defined=set(re.findall(r"name\s+: '([\w<>$]+)'",out))
for c,name,d in sorted(own):
    b=c.split('/')[-1]
    if b not in BASE or name in defined or name=='<init>': continue
    n+=1
    if not has(BASE[b],'m',(name,desc(d[1:d.index(')')]))): bad+=1; print('MISSING (inherited)',b,name,d)
print(n,'Android references checked,',bad,'problems')
