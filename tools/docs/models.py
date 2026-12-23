"""ERD / UML 벡터 도면 생성. npm install --prefix /tmp/rdv-reader @viz-js/viz@3.25.0
python3 tools/docs/models.py /tmp/rdv-reader/node_modules
"""
from pathlib import Path
from html import escape
import re, json, subprocess, sys, unicodedata


root=Path(__file__).resolve().parents[2]/'artifact'
dest=root/'diagrams'
colors=['#24559b','#087965','#7145a5','#a54b15','#485c72']
areas=['회원 · 친구','모임 · 참여','추천 · 투표','지하철 · 상권','운영']
tables='member member_avatar saved_place friend_request friendship friend_favorite friend_group friend_group_member meeting participant participant_location participant_suggestion meeting_invite member_meeting_link recommendation recommendation_candidate recommendation_metric meeting_vote station_group transit_hub subway_edge station_area_metric station_district_profile bus_stop bus_route external_api_usage pipeline_load_log'.split()
title=dict(zip(tables,'회원|프로필 사진|저장 장소|친구 요청|친구 관계|즐겨찾기|친구 그룹|그룹 구성원|모임|참여자|출발 좌표|참여 조건 제안|모임 초대|회원 모임 연결|추천 이력|추천 후보|후보 평가 지표|장소 투표|역 묶음|교통 거점|지하철 구간|상권 지표|상권 프로필|버스 정류장|버스 노선|외부 API 사용량|적재 기록'.split('|'),strict=True))
# 같은 물리명은 영역에 관계없이 같은 용어로 표기한다.
logical = dict(line.split(' ',1) for line in """added_by_host 방장 대리 등록
address 주소
analysis_version 분석 버전
api API 이름
area_point 상권 중심 좌표
area_walk_minutes 상권 도보 시간(분)
attendance 참석 여부
attendance_at 참석 응답 시각
availability 가능 시간
availability_at 시간 응답 시각
balanced_rank 균형 순위
benefit_codes 장점 코드
calls 호출 수
candidate_dates 후보 날짜
candidate_id 후보 ID
confirmed_at 장소 확정 시각
confirmed_recommendation_id 확정 추천 ID
confirmed_station_group_id 확정 역 ID
confirmed_station_name 확정 역 이름
constraints 제한 조건
content_type 파일 형식
coord_source 좌표 출처
created_at 생성 시각
custom_keyword 직접 입력 키워드
custom_source 해석 출처
custom_theme_code 해석된 테마 코드
data 사진 데이터
data_as_of 데이터 기준일
dataset 데이터셋
delete_after 삭제 예정 시각
description 설명
display_location 공개 출발지
display_name 표시 이름
display_rank 표시 순위
district_name 상권명
error_code 오류 코드
error_message 오류 메시지
estimated 추정 여부
estimated_minutes 예상 시간(분)
excluded_reason 제외 사유
expires_at 만료 시각
final_score 최종 점수
finished_at 완료 시각
friend_code 친구 코드
friend_member 친구 회원
from_hub 출발 거점
from_member 요청한 회원
graph_version 그래프 버전
group_id 그룹 ID
home_by_at 귀가 조건 입력 시각
home_by_min 귀가 마감(분)
host_token_hash 방장 토큰 해시
id 식별자
input_snapshot 추천 입력 기록
invited_by 초대한 회원
kakao_id 카카오 회원번호
kind 종류
label 표시 문구
lat 위도
last_login_at 마지막 로그인
length_m 거리(m)
line_code 노선 코드
line_name 노선명
linked_at 연결 시각
loaded_at 적재 시각
lon 경도
location_version 위치 버전
max_transfers 최대 환승 수
max_travel_minutes 최대 이동 시간(분)
max_walking_minutes 최대 도보 시간(분)
meeting_id 모임 ID
member_high 큰 회원 ID
member_id 회원 ID
member_low 작은 회원 ID
method 추천 방식
metric_code 지표 코드
minutes 소요 시간(분)
name 이름
nearby_rank 이동시간 순위
nickname 닉네임
offset_tenths 누적 시간(0.1분)
owner_member 소유 회원
owner_member_id 방장 ID
participant_id 참여자 ID
place_calls 장소 조회 수
point 좌표
policy_version 정책 버전
preference 교통 선호
provider 제공자
purposes 목적 목록
quality 품질
quota_hit 한도 도달 여부
raw_value 원본 값
recommendation_id 추천 ID
region 지역
result_count 결과 수
ridership 이용객 수
route_calls 경로 조회 수
route_count 노선 수
row_counts 적재 행 수
sample_count 표본 수
schedule_mode 일정 방식
score 점수
score_a 목적 적합도 점수
scoring_version 채점 버전
share_route 경로 공개 여부
share_token 공유 토큰
share_token_hash 공유 토큰 해시
source_ids 원본 ID 목록
stage 진행 단계
stale 조건 변경 여부
started_at 시작 시각
station_group_id 역 묶음 ID
status 상태
stop_ids 정류장 순서
subpurpose_code 세부 목적 코드
time_confirmed_at 시간 확정 시각
time_date 모임 날짜
time_end_min 종료 시각(분)
time_source 시간 출처
time_start_min 시작 시각(분)
title 제목
to_hub 도착 거점
to_member 받은 회원
token_hash 참여 토큰 해시
transit_provider 교통 정보 제공자
type 유형
updated_at 수정 시각
usage_date 사용일
value 값
version 버전
voted_at 투표 시각
wait_minutes 대기 시간(분)""".splitlines())
area={t:sum(i>=k for k in [8,14,18,25]) for i,t in enumerate(tables)}
sql=re.sub('--[^\n]*','',(root/'schema.sql').read_text())
columns={}
refs={}
for t,body in re.findall(r'CREATE TABLE (\w+) \((.*?)\n\);',sql,re.S):
    columns[t]={}
    for row in re.split(r',\s*\n',body.strip()):
        row=' '.join(row.split())
        if row.startswith(('UNIQUE','CONSTRAINT','CHECK','PRIMARY KEY','FOREIGN')):continue
        m=re.match(r'(\w+)\s+(DOUBLE PRECISION|\w+(?:\([^)]*\))?(?:\[\])?)',row)
        c,typ=m.groups()
        columns[t][c]=typ.lower().replace('geometry(point, 4326)','Point · 4326')
        if (ref:=re.search(r'REFERENCES (\w+)\((\w+)\)',row)):
            refs[t,c]=(*ref.groups(),'NOT NULL' not in row and 'PRIMARY KEY' not in row)
for t,c,p,k in re.findall(r'ALTER TABLE (\w+)[^;]*FOREIGN KEY \((\w+)\) REFERENCES (\w+)\((\w+)\)',sql):
    refs[t,c]=(p,k,True)
assert len(refs)==33 and set(columns)==set(tables)
def source(doc):
    return re.findall(r'```text\n(.*?)```',(root/(doc+'.md')).read_text(),re.S)
def defs(src):
    return {k:[v.strip() for v in body.strip().splitlines()] for k,body in re.findall(r'^    (?:class )?(\w+) \{\n(.*?)^    \}',src,re.S|re.M)}
def links(src):
    return re.findall(r'^    (\w+) (\S*[.-]{2}\S*) (\w+)(?: : (.*))?$',src,re.M)
keys={}
for i,src in enumerate(source('ERD')):
    for t,rows in defs(src).items():
        if area[t]!=i:continue
        for row in rows:
            typ,c,*key=row.split('"')[0].split()
            keys[t,c]=''.join(key)
assert set(keys)=={(t,c) for t in columns for c in columns[t]},(set(keys)^{(t,c) for t in columns for c in columns[t]})
assert {k for k,v in keys.items() if 'FK' in v}==set(refs)
jobs=[]
def label(x,y,s,size=15,fill='#162f4e',weight=500,anchor='start'):
    return f'<text x="{x}" y="{y}" font-size="{size}" font-weight="{weight}" text-anchor="{anchor}" fill="{fill}">{escape(s)}</text>'
def rect(x,y,w,h,fill,stroke='none',r=0):
    return f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{r}" fill="{fill}" stroke="{stroke}"/>'
def diagram(file,heading,legend,nodes,edges,db,extra=()):
    dot=['digraph G {',f'graph [rankdir={"LR" if db else "TB"}, nodesep=0.50,ranksep=1.15, splines=spline, newrank=true];',
         'node [shape=plain];edge [color="#476489",penwidth=1.65,arrowsize=1.12];']
    for n,(w,h,parts,body) in nodes.items():
        rows=''.join(f'<TR><TD PORT="p{i}" WIDTH="{w}" HEIGHT="{size}" FIXEDSIZE="TRUE"></TD></TR>' for i,size in enumerate(parts))
        dot.append(f'"{n}" [label=<<TABLE BORDER="0" CELLBORDER="0" CELLPADDING="0" CELLSPACING="0">{rows}</TABLE>>];')
    if file=='erd-all':dot.append('{rank=same; recommendation_metric; pipeline_load_log; external_api_usage;}')
    dot.extend(edges)
    dot.extend(extra)
    dot.append('}')
    jobs.append((file,heading,legend,nodes,'\n'.join(dot),len(edges)))

for ix in range(-1,5):
    full=ix<0
    focus=[t for t in tables if full or area[t]==ix]
    used={t:list(columns[t]) if not full else [c for c in columns[t] if keys[t,c]] for t in focus}
    rel=[]
    for (t,c),(p,k,opt) in refs.items():
        if t not in focus and not (ix==2 and t=='meeting' and p=='recommendation') and not (ix==3 and p=='station_group' and t=='recommendation_candidate'):continue
        for name,field in [(t,c),(p,k)]:
            if field not in used.setdefault(name,[]):used[name].append(field)
        rel.append((t,c,p,k,opt))
    nodes={}
    for t,cols in used.items():
        w=342 if full else 578
        h=58+26*len(cols)
        color=colors[area[t]]
        body=rect(0,0,w,h,'white','#aec1d6',8)+rect(0,0,w,58,color,r=7)+rect(0,46,w,12,color)
        body+=label(14,22,title[t],17,'white',700)+label(14,45,t,16,'white',550)
        body+=label(w-13,21,'참조' if t not in focus else areas[area[t]],13,'#fff',500,'end')
        for j,c in enumerate(cols):
            y=58+26*j
            if j%2==0:body+=rect(1,y,w-2,25,'#f1f5fa')
            body+=label(10,y+18,keys[t,c].replace(',','·'),13,color,700)
            if not full:body+=label(65,y+18,logical[c],14,'#28486a')
            body+=label(68 if full else 210,y+18,c,15)
            if not full:body+=label(w-12,y+18,columns[t][c],14,'#47617b',500,'end')
        nodes[t]=(w,h,[58]+[26]*len(cols),body)
    edges=[]
    for t,c,p,k,opt in rel:
        back=t=='meeting' and p=='recommendation' and ix!=1
        left=full and t in ('member_avatar','saved_place','friend_request','friendship','friend_favorite')
        a,b=('w','e') if back or left else ('e','w')
        tail='teeodot' if opt else 'teetee'
        head='teeodot' if keys[t,c].startswith('PK') and sum('PK' in keys[t,x] for x in columns[t])==1 else 'crowodot'
        start=f'"{p}":p{used[p].index(k)+1}:{a}'
        end=f'"{t}":p{used[t].index(c)+1}:{b}'
        if left:
            start,end,tail,head=end,start,head,tail
        edges.append(f'{start} -> {end} [dir=both,arrowtail={tail},arrowhead={head},constraint={"false" if back else "true"},color="{colors[area[t]]}"];')
    name='erd-all' if full else f'erd-domain-{ix+1}'
    heading='전체 데이터 모델' if full else areas[ix]
    diagram(name,heading,f'{len(focus)}개 테이블   /   외래 키 {len(rel)}개   ·   '+('키 컬럼만 표시' if full else '소속 테이블 전체 컬럼'),nodes,edges,True)

def measure(s,size=15):
    return size/15*sum(14 if unicodedata.east_asian_width(ch) in 'WF' else 9.6 if ch.isupper() else 7.6 for ch in s)
doc=(root/'ClassDiagram.md').read_text()
headings=re.findall(r'^### (\d+)-\d+\. (.*)$',doc,re.M)
assert len(headings)==17
groups=['계층 구조','회원 · 친구','모임 · 일정','추천 · 장소','생성형 AI','공통']
palette=[colors[4],colors[0],colors[1],colors[2],colors[3],colors[4]]
labels,current={},''
for row in (Path(__file__).parent/'class_labels.txt').read_text().splitlines():
    if m:=re.match(r'\[(\w+)\] (.+)',row):
        current=m[1]
        labels[current]=m[2]
    elif row and not row.startswith('#'):
        member,ko=row.split(' ',1)
        labels[current,member]=ko
sheets=[]
home={}
stereo={}
for (group,heading),src in zip(headings,source('ClassDiagram'),strict=True):
    classes={}
    for n,rows in defs(src).items():
        rows=[re.sub(r'~([^~]+)~',r'<\1>',s) for s in rows]
        kind=next((s[2:-2] for s in rows if s.startswith('<<')),'')
        rows=[s for s in rows if not s.startswith('<<')]
        classes[n]=rows
        if rows or n not in home:
            home[n]=int(group)
            stereo[n]=kind or stereo.get(n,'')
    rel=[]
    for a,op,b,note in links(src):
        classes.setdefault(a,[])
        classes.setdefault(b,[])
        if op.startswith('<'):a,b=b,a
        rel.append((a,op,b))
    sheets.append((int(group),heading,classes,rel))
full={n for _,_,classes,_ in sheets for n,rows in classes.items() if rows}
for _,_,classes,_ in sheets:
    for n in classes:
        home.setdefault(n,5)
styles={'<|..':'arrowhead=empty,style=dashed','<|--':'arrowhead=empty','*--':'dir=back,arrowtail=diamond','-->':'arrowhead=vee','..>':'arrowhead=vee,style=dashed'}
def member(n,s):
    """그림 한 줄을 (구분, 한글 설명, 이름, 타입)으로 나눈다."""
    if m:=re.match(r'([+~-]?[\w]+)(\(.*\)) ?(.*)$',s):
        return '메서드',labels[n,m[1].lstrip('+~-')],m[1]+m[2],m[3]
    if m:=re.match(r'([A-Z]\w*|[a-z]+) ([a-z]\w*)$',s):
        return '속성',labels[n,m[2]],m[2],m[1]
    if (n,s.split(' ')[0]) in labels:
        return '속성',labels[n,s.split(' ')[0]],s,''
    return '설명',s,'',''
def class_node(n,rows,w,cut,group):
    """ERD 테이블 상자와 같은 형식의 클래스 상자."""
    color=palette[home[n]]
    h=58+26*len(rows)
    body=rect(0,0,w,h,'white','#aec1d6',8)+rect(0,0,w,58,color,r=7)
    if rows:body+=rect(0,46,w,12,color)
    body+=label(14,22,labels[n],17,'white',700)+label(14,45,n,16,'white',550)
    tag='참조' if group is not None and n in full and not rows else stereo.get(n) or 'class'
    body+=label(w-13,21,tag,13,'#fff',500,'end')
    before=''
    for j,(kind,ko,name,typ) in enumerate(rows):
        y=58+26*j
        if j%2==0:body+=rect(1,y,w-2,25,'#f1f5fa')
        if before=='속성' and kind=='메서드':body+=rect(1,y-1,w-2,1.5,'#93a8bd')
        before=kind
        body+=label(10,y+18,kind,13,color,700)+label(58,y+18,ko,14,'#28486a')
        if name:body+=label(cut,y+18,name,15)
        if typ:body+=label(w-12,y+18,typ,14,'#47617b',500,'end')
    return w,h,[58]+[26]*len(rows),body
def depth(rel):
    """왼쪽에서 오른쪽으로 놓일 단의 수."""
    level={}
    for _ in rel:
        for a,_,b in rel:level[b]=max(level.get(b,1),level.get(a,1)+1)
    return max(level.values(),default=1)
def class_edges(rel,fold=False,split=()):
    # split 에 든 클래스는 상속, 구현 화살표를 첫 행으로 받아 다른 화살표와 겹치지 않게 한다.
    # 네 단이 넘으면 record 를 저장소 아래에 두어 글자가 작아지지 않게 한다.
    if fold and depth(rel)>3:
        below=[r for r in rel if stereo.get(r[2])=='record']
        rest=[r for r in rel if r not in below]
        repo=below[0][0]
        assert len(below)<=2 and all(a==repo for a,_,_ in below)
        chain=[b for _,_,b in below[1:]]+[repo,below[0][2]]
        same='{rank=same; '+' '.join(f'"{n}";' for n in chain)+'}'
        # 첫 record 는 저장소 아래, 둘째는 위에 둔다.
        down=f'"{repo}":s -> "{below[0][2]}":n [{styles[below[0][1]]},color="{palette[home[repo]]}"];'
        up=[f'"{b}":s -> "{repo}":n [dir=back,arrowtail=vee,style=dashed,color="{palette[home[repo]]}"];' for _,_,b in below[1:]]
        return class_edges(rest,split=split),[same],[down,*up]
    return [f'"{a}":p0:e -> "{b}":p{int(op.startswith("<") and b in split)}:w [{styles[op]},color="{palette[home[a]]}"];' for a,op,b in rel]
every=[]
for i,(group,heading,classes,rel) in enumerate(sheets,1):
    parsed={n:[member(n,s) for s in rows] for n,rows in classes.items()}
    flat=[r for rows in parsed.values() for r in rows]
    cut=int(max([150]+[58+measure(r[1],14)+16 for r in flat if r[2]]))
    w=int(max([380]+[cut+measure(r[2])+(measure(r[3],14)+18 if r[3] else 0)+12 for r in flat]+[58+measure(r[1],14)+14 for r in flat if not r[2]]
              +[measure(n,16)+30 for n in classes]+[measure(labels[n],17)+measure(stereo.get(n) or 'class',13)+50 for n in classes]))
    nodes={n:class_node(n,rows,w,cut,group) for n,rows in parsed.items()}
    split={n for n,rows in classes.items() if rows}
    edges,extra=class_edges(rel,split=split),[]
    if depth(rel)>3 and any(stereo.get(b)=='record' for _,_,b in rel):
        edges,extra,below=class_edges(rel,True,split)
        edges+=below
    own=sum(bool(rows) for rows in classes.values())
    diagram(f'uml-{i:02}',heading,f'{own}개 클래스   /   관계 {len(rel)}개   ·   핵심 메서드 표시',nodes,edges,True,extra)
    if group:every+=[r for r in rel if r not in every]
names=[n for n in home if home[n] and any(n in (a,b) for a,_,b in every)]
diagram('uml-all','전체 클래스 구조',f'{len(names)}개 클래스   /   관계 {len(every)}개   ·   클래스 이름만 표시',
        {n:class_node(n,[],342,0,None) for n in names},class_edges(every),True)

js="""const viz=require('@viz-js/viz');viz.instance().then(v=>{
const graphs=JSON.parse(require('fs').readFileSync(0,'utf8'));
process.stdout.write(JSON.stringify(graphs.map(dot=>{
const g=v.renderJSON(dot);return [g.bb,g.objects.filter(o=>o.pos).map(o=>[o.name,o.pos]),v.renderString(dot,{format:'svg'})]})))})"""
data=json.loads(subprocess.check_output(['node','-e',js],cwd=Path(sys.argv[1]).resolve().parent,input=json.dumps([j[4] for j in jobs]),text=True))
for (file,heading,legend,nodes,dot,count),(box,positions,drawing) in zip(jobs,data,strict=True):
    _,_,width,height=map(float,box.split(','))
    offset=max(0,(650-width)/2)
    width=max(650,width)
    W,H=width+60,height+130
    svg=[f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" font-family="Apple SD Gothic Neo,Malgun Gothic,sans-serif" aria-label="{escape(heading)}" role="img">',
         rect(0,0,W,H,'#f6f9fd'),label(30,37,heading,23,'#173458',700),label(30,64,legend,16,'#425d7c'),
         rect(30,79,width,1,'#c9d8e7'),f'<g transform="translate({30+offset} {height+100})">']
    paths=re.findall(r'<g id="edge\d+" class="edge">.*?</g>',drawing,re.S)
    svg.extend(paths)
    assert len(paths)==count and len(positions)==len(nodes)
    assert {n for n,_ in positions}==set(nodes)
    for n,pos in positions:
        x,y=map(float,pos.split(','))
        w,h,_,body=nodes[n]
        svg.append(f'<g transform="translate({x-w/2} {-y-h/2})"><title>{n}</title>{body}</g>')
    svg.append('</g></svg>')
    (dest/(file+'.svg')).write_text('\n'.join(svg)+'\n')
