# Turns models/*.json and *.png into one Java pack, one Bedrock pack and the bone list the plugin moves. No Mojang textures.
import json,math,os,shutil,zipfile
NS='oddzombies'; HEAD=(1,-1.2); n4=lambda q: round(q,4); rig=[]; count={}      # HEAD: how far up and forward the ordinary heads sit, so the jaw clears the shirt
STYLES=json.load(open('models/styles.json')); RISE=json.load(open('models/rise.json')); SPECIAL=['halfgone','headinhand','sleeper','rooted']
def w(p,o): os.makedirs(os.path.dirname(p),exist_ok=True); json.dump(o,open(p,'w'),indent=1)
for d in('jpack','bpack'): shutil.rmtree(d,ignore_errors=True)
os.makedirs(f'jpack/assets/{NS}/textures/item'); os.makedirs('bpack/textures/entity')
w('jpack/pack.mcmeta',{"pack":{"description":"Odd zombies","min_format":97,"max_format":97}})
def model(kind,faces=('',)):
    for s in faces: shutil.copy(f'models/{kind}{s}.png',f'jpack/assets/{NS}/textures/item/{kind}{s}.png'); shutil.copy(f'models/{kind}{"_bedrock" if kind=="halfgone" else s}.png',f'bpack/textures/entity/{kind}{s}.png')
    bones=[]
    for b in json.load(open(f'models/{kind}.json')):
        n,pv,rt=b['name'],b['pivot'],b['rot']; rig.append(' '.join(map(str,[kind,n,b['parent'] or '-',*map(n4,pv),*rt,1 if b['cubes'] else 0]))); els=[]; cubes=[]
        for c in b['cubes']:
            i=c.get('puff',0); f={k:(u,v,u+a,v+h) for k,(u,v,a,h) in c['uv'].items()}
            if 'down' in f: u1,v1,u2,v2=f['down']; f['down']=(u1,v2,u2,v1)
            fr=[n4(8+c['lo'][k]-pv[k]-i) for k in range(3)]; to=[n4(8+c['hi'][k]-pv[k]+i) for k in range(3)]; assert all(-16<=q<=32 for q in fr+to),(n,fr,to)
            els.append({"from":fr,"to":to,"faces":{k:{"uv":[q/8 for q in a],"texture":"#skin","tintindex":0} for k,a in f.items()}})
            q={"origin":[n4(-c['hi'][0]),c['lo'][1],c['lo'][2]],"size":[n4(c['hi'][k]-c['lo'][k]) for k in range(3)],"uv":{k:{"uv":[a2,b2],"uv_size":[a1-a2,b1-b2]} if k in('up','down') else {"uv":[a1,b1],"uv_size":[a2-a1,b2-b1]} for k,(a1,b1,a2,b2) in f.items()}}
            if i: q["inflate"]=i
            cubes.append(q)
        if els:
            count[kind]=count.get(kind,0)+1
            for s in (faces if n=='head' else ('',)):     # only a head can have more than one face
                w(f'jpack/assets/{NS}/models/item/{kind}_{n}{s}.json',{"textures":{"skin":f"{NS}:item/{kind}{s}","particle":f"{NS}:item/{kind}{s}"},"elements":els})
                # the tint is white until the plugin turns it red for a moment after a hit
                w(f'jpack/assets/{NS}/items/{kind}_{n}{s}.json',{"model":{"type":"minecraft:model","model":f"{NS}:item/{kind}_{n}{s}","tints":[{"type":"minecraft:custom_model_data","index":0,"default":16777215}]}})
        g={"name":n,"pivot":[-pv[0] if pv[0] else 0,pv[1],pv[2]]}
        if b['parent']: g["parent"]=b['parent']
        if any(rt): g["rotation"]=[-rt[0],-rt[1],rt[2]]
        if cubes: g["cubes"]=cubes
        bones.append(g)
    w(f'bpack/models/entity/{kind}.geo.json',{"format_version":"1.12.0","minecraft:geometry":[{"description":{"identifier":f"geometry.{kind}","texture_width":128,"texture_height":128,"visible_bounds_width":4,"visible_bounds_height":3,"visible_bounds_offset":[0,1,0]},"bones":bones}]})
model('halfgone'); model('headinhand',('','_awake'))
for kind in('sleeper','rooted'):
    model(kind); rig+=[f'{kind}-win {i+1} {a} {b}' for i,(a,b) in enumerate(RISE[kind]['win'])]
    rig+=[' '.join(map(str,[f'{kind}-key',k,n,*v])) for k,K in enumerate(RISE[kind]['keys']) for n,v in K.items()]
for kind,q in STYLES.items(): model(kind); rig.append(' '.join(map(str,[f'{kind}-style',*q['body'],*q['head'],*q['arm_r'],*q['arm_l'],*q['fore'],q['leg'],1 if q.get('baby') else 0])))
open('rig.txt','w').write('\n'.join(rig)+'\n')
# ---- Bedrock moves them itself, with the same numbers as Rig.java
S=f"query.property('halfgone:stage')"; CH=f"query.property('halfgone:chase')"; t="query.life_time"; sp="math.min(query.modified_move_speed * 8.0, 1.0)"; D="query.modified_distance_moved"
def R(x=0,y=0,z=0): # model angles to Bedrock angles
    neg=lambda q: f"-({q})" if isinstance(q,str) else -q
    return [neg(x),neg(y),z]
wv=lambda k,ph,a: f"math.cos({D} * {k} + {ph}) * {a} * {sp}"
st={ # the same numbers as Rig.java (Gone)
 "body":{"rotation":R(f"-24 + math.sin({t}*70)*1.5",f"8 + {wv(64,0,5)}",f"({S} >= 2 ? 6 : -10) + {wv(64,90,4)}"),"position":[0,f"math.abs(math.sin({D}*64))*0.6*{sp}",0]},
 "head":{"rotation":["query.target_x_rotation - 14","query.target_y_rotation",f"-8 + math.sin({t}*43)*4"]},
 "jaw":{"rotation":R(f"-1.5 - math.abs(math.sin({t}*130))*5",0,1)},
 "arm_l":{"rotation":R(f"({CH} ? 90 : 34) + math.sin({t}*85)*4 - math.sin(variable.attack_time*180)*55",-8,-4)},
 "arm_r":{"rotation":R(f"30 + {wv(64,0,12)}",0,2)},"sleeve":{"rotation":R(f"{S} >= 2 ? 4 : 30 + {wv(64,0,12)}",0,f"{S} >= 2 ? 4 : 2")},
 "fore_r":{"rotation":R(f"14 + math.sin({t}*85+40)*4")},"hand_r":{"rotation":R(f"16 + math.sin({t}*85+90)*7")},
 "leg_l":{"rotation":R(f"3 + {wv(64,0,28)}"),"position":[0,f"math.max(0, -math.sin({D}*64))*1.4*{sp}",0]},
 "leg_r":{"rotation":R(f"-6 - {sp}*5 - {wv(64,0,17)}",-14)},"shin_r":{"rotation":R(f"-4 - {sp}*10")},"foot_r":{"rotation":R(f"10 + {sp}*16",-24)}}
pull=f"math.cos({D}*82)*{sp}"
cr={"root":{"position":[0,-10.8,f"6 + {pull}*1.6"]},"body":{"rotation":R(f"-68 + math.sin({t}*70)*1.5",f"4 + {pull}*7",f"{pull}*4")},
 "head":{"rotation":["query.target_x_rotation - 62","query.target_y_rotation * 0.6",f"-6 + math.sin({t}*43)*4"]},
 "arm_l":{"rotation":R(f"140 + {pull}*20 - math.sin(variable.attack_time*180)*30",-6,-6)},"sleeve":{"rotation":R(0,0,0)},
 "tail":{"rotation":R(-4,0,f"10 - {pull}*12")},"tail2":{"rotation":R(-6,0,f"22 - {pull}*16")}}
w(f'bpack/animations/halfgone.json',{"format_version":"1.8.0","animations":{f"animation.halfgone.stand":{"loop":True,"bones":st},f"animation.halfgone.crawl":{"loop":True,"bones":cr}}})
w(f'bpack/entity/halfgone.entity.json',{"format_version":"1.10.0","minecraft:client_entity":{"description":{"identifier":f"halfgone:zombie","materials":{"default":"entity_alphatest","eye":"entity_emissive_alpha"},"textures":{"default":f"textures/entity/halfgone"},"geometry":{"default":f"geometry.halfgone"},
 "scripts":{"animate":[{"stand":f"{S} < 3"},{"crawl":f"{S} >= 3"}]},"animations":{"stand":f"animation.halfgone.stand","crawl":f"animation.halfgone.crawl"},"render_controllers":[f"controller.render.halfgone"]}}})
vis=[{"*":True},{"jaw":f"{S} < 1"}]+[{k:f"{S} < 2"} for k in('arm_r','fore_r','hand_r')]+[{k:f"{S} < 3"} for k in('hips','leg_l','leg_r','shin_r','foot_r')]+[{k:f"{S} >= 3"} for k in('tail','tail2')]
w(f'bpack/render_controllers/halfgone.json',{"format_version":"1.8.0","render_controllers":{f"controller.render.halfgone":{"geometry":"Geometry.default","materials":[{"*":"Material.default"},{"eye":"Material.eye"}],"textures":["Texture.default"],"part_visibility":vis}}})
# ---- Head in Hand on Bedrock; the same numbers as Rig.java (Head)
AW="query.property('headinhand:chase')"
hd={"body":{"rotation":R(f"-7 - {AW}*4 + math.sin({t}*65)*1.5",f"-2 + {wv(64,0,3)}",f"2 + {wv(64,90,2)}"),"position":[0,f"math.abs(math.sin({D}*64))*0.4*{sp}",0]},
 "head":{"rotation":[f"{AW} ? math.clamp(query.target_x_rotation, -20, 20) : (10 + math.sin({t}*55)*4)",f"{AW} ? math.clamp(query.target_y_rotation, -30, 30) : 0",f"{AW} ? math.sin({t}*50)*3 : math.sin({t}*38)*6"],"position":[0,0,f"{AW} ? -math.abs(math.clamp(query.target_y_rotation, -30, 30))*0.07 : 0"]},
 "arm_l":{"rotation":R(6,0,-6)},"fore_l":{"rotation":R(84,18,0)},
 "arm_r":{"rotation":R(f"({AW} ? 72 : 14 + {wv(64,0,14)}) + math.sin({t}*85)*4 - math.sin(variable.attack_time*180)*50",0,f"{AW} ? 8 : 4")},"fore_r":{"rotation":R(f"12 + math.sin({t}*85+40)*4")},
 "leg_l":{"rotation":R(f"2 + {wv(64,0,28)}"),"position":[0,f"math.max(0, -math.sin({D}*64))*{sp}",0]},"leg_r":{"rotation":R(f"-2 - {wv(64,0,28)}"),"position":[0,f"math.max(0, math.sin({D}*64))*{sp}",0]},
 "shin_l":{"rotation":R(f"-3 - math.max(0, -math.sin({D}*64))*16*{sp}")},"shin_r":{"rotation":R(f"-3 - math.max(0, math.sin({D}*64))*16*{sp}")}}
w('bpack/animations/headinhand.json',{"format_version":"1.8.0","animations":{"animation.headinhand.stand":{"loop":True,"bones":hd}}})
w('bpack/entity/headinhand.entity.json',{"format_version":"1.10.0","minecraft:client_entity":{"description":{"identifier":"headinhand:zombie","materials":{"default":"entity_alphatest"},"textures":{"default":"textures/entity/headinhand","awake":"textures/entity/headinhand_awake"},"geometry":{"default":"geometry.headinhand"},
 "scripts":{"animate":["stand"]},"animations":{"stand":"animation.headinhand.stand"},"render_controllers":["controller.render.headinhand"]}}})
w('bpack/render_controllers/headinhand.json',{"format_version":"1.8.0","render_controllers":{"controller.render.headinhand":{"arrays":{"textures":{"Array.face":["Texture.default","Texture.awake"]}},"geometry":"Geometry.default","materials":[{"*":"Material.default"}],"textures":[f"Array.face[{AW}]"]}}})
# ---- the Sleeper and the Rooted on Bedrock; the same numbers as Rig.java, and the same key poses
def blend(ks,last): # telescoping: start + each step times how far that step has got
    out=[str(ks[0])]+[f"({ks[i]-ks[i-1]:g})*variable.w{i}" for i in range(1,len(ks)) if ks[i]!=ks[i-1]]
    if last!=ks[-1]: out.append(f"(({last}) - ({ks[-1]:g}))*variable.w{len(ks)}")
    return ' + '.join(out)
ph=f"math.sin({D}*64)"; hit="math.sin(variable.attack_time*180)"
def sleeper_stand(UP_): return {"body":((f"-8 - {UP_}*3 + math.sin({t}*60)*1.5",wv(64,0,3),wv(64,90,2)),f"math.abs({ph})*0.4*{sp}"),
 "head":(("4 - math.max(query.target_x_rotation*0.6, query.target_x_rotation*0.4)","-(query.target_y_rotation)",f"-3 + math.sin({t}*47)*2"),(1,-1.2)),"jaw":((f"-1 - math.abs(math.sin({t}*110))*2.5",0,0),0),
 "arm_r":((f"({UP_} ? 82 : 14 + {wv(64,0,14)}) + math.sin({t}*85)*4 - {hit}*50",0,4),0),"arm_l":((f"({UP_} ? 74 : 14 - {wv(64,0,14)}) - math.sin({t}*85)*4 - {hit}*50",0,-4),0),
 "fore_r":((8,0,0),0),"fore_l":((12,0,0),0),
 "leg_l":((f"2 + {wv(64,0,28)}",0,0),f"math.max(0, -{ph})*{sp}"),"leg_r":((f"-2 - {wv(64,0,28)}",0,0),f"math.max(0, {ph})*{sp}"),
 "shin_l":((f"-3 - math.max(0, -{ph})*16*{sp}",0,0),0),"shin_r":((f"-3 - math.max(0, {ph})*16*{sp}",0,0),0),"root":((0,0,0),0),"hips":((0,0,0),0)}
def rooted_stand(UP_): return {"body":((f"-10 - {UP_}*4 + math.sin({t}*45)*1.5",f"-4 + {wv(64,0,3)}",f"7 + {wv(64,90,4)}"),f"math.abs({ph})*0.4*{sp}"),
 "head":(("6 - math.max(query.target_x_rotation*0.6, query.target_x_rotation*0.4)","-(query.target_y_rotation)",f"-9 + math.sin({t}*37)*2"),(1,-1.2)),"jaw":((f"-1 - math.abs(math.sin({t}*90))*2.5",0,0),0),
 "arm_r":((f"({UP_} ? 62 : 26 + {wv(64,0,8)}) + math.sin({t}*60)*3 - {hit}*50",0,f"{UP_} ? 18 : 28"),0),"arm_l":((f"({UP_} ? 74 : 16 - {wv(64,0,14)}) - math.sin({t}*70)*4 - {hit}*50",0,-5),0),
 "fore_r":((16,0,6),0),"fore_l":((14,0,0),0),
 "leg_l":((f"2 + {wv(64,0,26)}",0,0),f"math.max(0, -{ph})*{sp}"),"leg_r":((f"-3 - {wv(64,0,17)}",-6,0),f"math.max(0, {ph})*0.8*{sp}"),
 "shin_l":((f"-3 - math.max(0, -{ph})*16*{sp}",0,0),0),"shin_r":((f"-2 - math.max(0, {ph})*4*{sp}",0,0),0),"root":((0,0,0),0),"hips":((0,0,0),0)}
def riser(kind,KEYS,WIN,secs,make_stand,extra,clods):
    SS=f"query.property('{kind}:state')"; stand=make_stand(f"query.property('{kind}:chase')"); sb={}
    for n,(rot_,y_) in stand.items():
        y_,z_=y_ if isinstance(y_,tuple) else (y_,0); ks=[K.get(n,(0,)*6) for K in KEYS]; r_=[blend([k[i] for k in ks],rot_[i]) for i in range(3)]
        for i,more in extra.get(n,{}).items(): r_[i]+=" + "+more.replace("SS",SS)     # what he does while he waits
        sb[n]={"rotation":R(*r_)}; yy=blend([k[4] for k in ks],y_); zz=blend([k[5] for k in ks],z_)
        if yy!='0' or zz!='0': sb[n]["position"]=[0,yy,zz]
    for k in clods: sb[f'clod{k}']={"position":[0,"-4 + 4*variable.w1",0]}
    w(f'bpack/animations/{kind}.json',{"format_version":"1.8.0","animations":{f"animation.{kind}.all":{"loop":True,"bones":sb}}})
    pre=[f"variable.rise = {SS} == 2 ? 1 : ({SS} == 1 ? math.min(1, variable.rise + query.delta_time / {secs}) : 0);"]
    for i,(a_,b_) in enumerate(WIN,1): pre+=[f"variable.q = math.clamp((variable.rise - {a_}) / {b_-a_:g}, 0, 1);",f"variable.w{i} = variable.q * variable.q * (3 - 2 * variable.q);"]
    w(f'bpack/entity/{kind}.entity.json',{"format_version":"1.10.0","minecraft:client_entity":{"description":{"identifier":f"{kind}:zombie","materials":{"default":"entity_alphatest"},"textures":{"default":f"textures/entity/{kind}"},"geometry":{"default":f"geometry.{kind}"},
     "scripts":{"initialize":["variable.rise = 0;"]+[f"variable.w{i} = 0;" for i in range(1,len(WIN)+1)],"pre_animation":pre,"animate":["all"]},"animations":{"all":f"animation.{kind}.all"},"render_controllers":[f"controller.render.{kind}"]}}})
    w(f'bpack/render_controllers/{kind}.json',{"format_version":"1.8.0","render_controllers":{f"controller.render.{kind}":{"geometry":"Geometry.default","materials":[{"*":"Material.default"}],"textures":["Texture.default"],"part_visibility":[{"*":True},{"clod*":f"{SS} < 2"}]}}})
riser('sleeper',RISE['sleeper']['keys'],RISE['sleeper']['win'],2.2,sleeper_stand,{"fore_r":{0:f"(SS == 0 ? math.pow(math.max(0, math.sin({t}*60)), 14)*math.sin({t}*1300)*9 : 0)"}},(4,5,6))     # now and then the hand twitches
riser('rooted',RISE['rooted']['keys'],RISE['rooted']['win'],RISE['rooted']['seconds'],rooted_stand,{"body":{2:f"math.sin({t}*28)*0.8*(1 - variable.w1)"}},())                       # he sways like a tree
# ---- the ordinary ones, big and small
for kind,q in STYLES.items():
    ST=120 if q.get('baby') else 64; k_=.5 if q.get('baby') else 1; UP_=f"query.property('{kind}:chase')"; s_=f"math.sin({D}*{ST})"; c_=f"math.cos({D}*{ST})*{sp}"; b,hd_,ar,al,fo,lg=(q[k] for k in('body','head','arm_r','arm_l','fore','leg'))
    an={"body":{"rotation":R(f"{b[0]} - {UP_}*3 + math.sin({t}*60)*1.5",f"{b[1]} + {c_}*3",f"{b[2]} + math.cos({D}*{ST}+90)*{sp}*2"),"position":[0,f"math.abs({s_})*{.4*k_:g}*{sp}",0]},
     "head":{"rotation":R(f"{hd_[0]} - math.max(query.target_x_rotation*0.6, query.target_x_rotation*0.4)","-(query.target_y_rotation)",f"{hd_[1]} + math.sin({t}*47)*2"),"position":[0,HEAD[0]*k_,HEAD[1]*k_]},
     "jaw":{"rotation":R(f"-1 - math.abs(math.sin({t}*110))*2.5")},
     "arm_r":{"rotation":R(f"({UP_} ? {ar[0]} : 14 + {c_}*14) + math.sin({t}*85)*4 - {hit}*50",0,ar[1])},"arm_l":{"rotation":R(f"({UP_} ? {al[0]} : 14 - {c_}*14) - math.sin({t}*85)*4 - {hit}*50",0,al[1])},
     "fore_r":{"rotation":R(fo[0])},"fore_l":{"rotation":R(fo[1])},
     "leg_l":{"rotation":R(f"2 + {c_}*{lg}"),"position":[0,f"math.max(0, -{s_})*{k_}*{sp}",0]},"leg_r":{"rotation":R(f"-2 - {c_}*{lg}"),"position":[0,f"math.max(0, {s_})*{k_}*{sp}",0]},
     "shin_l":{"rotation":R(f"-3 - math.max(0, -{s_})*16*{sp}")},"shin_r":{"rotation":R(f"-3 - math.max(0, {s_})*16*{sp}")}}
    w(f'bpack/animations/{kind}.json',{"format_version":"1.8.0","animations":{f"animation.{kind}.all":{"loop":True,"bones":an}}})
    w(f'bpack/entity/{kind}.entity.json',{"format_version":"1.10.0","minecraft:client_entity":{"description":{"identifier":f"{kind}:zombie","materials":{"default":"entity_alphatest"},"textures":{"default":f"textures/entity/{kind}"},"geometry":{"default":f"geometry.{kind}"},"scripts":{"animate":["all"]},"animations":{"all":f"animation.{kind}.all"},"render_controllers":[f"controller.render.{kind}"]}}})
    w(f'bpack/render_controllers/{kind}.json',{"format_version":"1.8.0","render_controllers":{f"controller.render.{kind}":{"geometry":"Geometry.default","materials":[{"*":"Material.default"}],"textures":["Texture.default"]}}})
VER=[0,5,0]; w('bpack/manifest.json',{"format_version":2,"header":{"name":"Odd zombies","description":"Seven ordinary zombies and four odd ones","uuid":"9d1c2f7e-6a35-4e0b-b1c8-27f04a6e5d13","version":VER,"min_engine_version":[1,21,0]},"modules":[{"type":"resources","uuid":"3f8b7a10-c2d4-4b96-8e57-a90d1f3c6b42","version":VER}]})
w('bpack/textures/textures_list.json',[f"textures/entity/{k}" for k in ['halfgone','headinhand','headinhand_awake','sleeper','rooted',*STYLES]]); shutil.copy('models/halfgone.png','jpack/pack.png'); shutil.copy('models/halfgone.png','bpack/pack_icon.png')
def pack(d,out): # fixed dates, so the same model always gives the same file
    with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as z:
        for r,ds,fs in os.walk(d):
            ds.sort()
            for f in sorted(fs): i=zipfile.ZipInfo(os.path.relpath(os.path.join(r,f),d),(2026,1,1,0,0,0)); i.compress_type=zipfile.ZIP_DEFLATED; z.writestr(i,open(os.path.join(r,f),'rb').read())
pack('jpack',f'{NS}-java.zip'); pack('bpack',f'{NS}.mcpack'); print(count,'pieces, java',os.path.getsize(f'{NS}-java.zip'),'bedrock',os.path.getsize(f'{NS}.mcpack'))
