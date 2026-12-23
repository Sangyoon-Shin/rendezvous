"""문서 안의 접힌 Mermaid 원본과 화면별 단계에서 고정 폭 SVG를 생성한다."""
from pathlib import Path
from html import escape
import re
import unicodedata

root = Path(__file__).resolve().parents[2] / 'artifact'
out = root/'diagrams'
out.mkdir(exist_ok=True)
navy, blue, teal = '#173458','#235692','#08665c'
pale, mint = '#eaf2ff','#e4f6f2'
svg = []

def rect(x,y,w,h,color,r=8):
    svg.append(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{r}" fill="{color}"/>')

def text(x,y,s,size=16,color=navy,bold=500,anchor='start',width=610):
    length = sum(1 if unicodedata.east_asian_width(c) in 'WF' else .58 for c in s)
    size = min(size,round(width/max(length,1),1))
    assert size>=13,(s,size)
    svg.append(f'<text x="{x}" y="{y+size*.34}" font-size="{size}" fill="{color}" font-weight="{bold}" text-anchor="{anchor}">{escape(s)}</text>')

def line(d,dashed=False):
    dash = ' stroke-dasharray="5 3"' if dashed else ''
    svg.append(f'<path d="{d}" fill="none" stroke="#496886" stroke-width="1.8"{dash}/>')

def save(name,h,title):
    data = [f'<svg xmlns="http://www.w3.org/2000/svg" width="640" height="{h}" viewBox="0 0 640 {h}" font-family="Apple SD Gothic Neo,Malgun Gothic,sans-serif" role="img" aria-label="{escape(title)}">',
            '<rect width="100%" height="100%" fill="#fff"/>',*svg,'</svg>']
    (out/name).write_text('\n'.join(data)+'\n')
    svg.clear()

def heading(title,sub):
    text(20,26,title,19,navy,700)
    text(620,26,sub,15,blue,600,'end')
    line('M20 49H620')

def words(s):
    return re.sub(r'(?<=[a-z])(?=[A-Z])|(?<=_)(?=[a-z])',' ',s).split()

def node(x,y,s,color,bg):
    rect(x,y-26,246,52,bg)
    parts=words(s)
    lines=[s]
    if len(s)>24 and len(parts)>1:
        k=min(range(1,len(parts)),key=lambda i:abs(len(''.join(parts[:i]))-len(s)/2))
        lines=[''.join(parts[:k]),''.join(parts[k:])]
    for n,t in enumerate(lines):
        text(x+123,y+20*n-10*(len(lines)-1),t,16,color,600,'middle',230)

kinds={'-->':'의존','..>':'사용','*--':'포함','<|..':'구현','<|--':'상속'}
def relations(edges,db):
    heading('테이블 관계' if db else '클래스 관계', '양쪽 숫자는 연결 가능한 개수' if db else '왼쪽 클래스에서 오른쪽으로 읽기')
    y=58
    for a,op,b,note in edges:
        if op.startswith('<'):
            a,b=b,a
        y+=34
        node(14,y,a,blue,pale)
        node(380,y,b,teal,mint)
        line(f'M260 {y+8}H380','..' in op)
        if db:
            text(272,y-9,'1' if op.startswith('||') else '0..1',15,blue,650)
            text(368,y-9,'0..N' if op.endswith('{') else '0..1',15,teal,650,'end')
        else:
            text(320,y-9,kinds[op],15,navy,650,'middle')
            line(f'M370 {y+2}l9 6 -9 6')
        if len(note)>12:
            text(320,y+42,note,14,navy,500,"middle")
            y+=22
        elif note:
            rect(267,y+13,106,22,'#fff')
            text(320,y+22,note,14,navy,500,'middle',105)
        y+=38
    return y+8

def definition(name,rows,db,y):
    rect(14,y,612,38,navy)
    text(28,y+19,name,18,'white',650)
    text(610,y+19,'TABLE' if db else 'CLASS',14,'#cae0ff',600,'end')
    y+=41
    for j,row in enumerate(rows):
        field,_,note=row.partition('"') if db else (row,'','')
        h=48 if note else 29
        rect(14,y,612,h,'#f2f6fb' if j%2==0 else '#ffffff',3)
        if db:
            typ,col,*key=field.split()
            text(27,y+15,','.join(key),14,teal,700,width=72)
            text(110,y+15,col,16,navy,600,width=333)
            text(610,y+15,typ,15,blue,500,'end',150)
            if note:text(110,y+35,note.strip('"'),14,'#50657d')
        else:
            text(27,y+15,row,16,teal if row.startswith('<<') else navy,500,width=580)
        y+=h
    return y+14

def generate(doc,prefix,db):
    path=root/(doc+'.md')
    s=path.read_text()
    count=0
    def render(src):
        nonlocal count
        count+=1
        base=f'{prefix}-{count:02}'
        defs=re.findall(r'^    (?:class )?(\w+) \{\n(.*?)^    \}',src,re.M|re.S)
        edges=re.findall(r'^    (\w+) (\S*[.-]{2}\S*) (\w+)(?: : (.*))?$',src,re.M)
        assert len(edges)==sum(bool(re.match(r'^    \w+ \S*[.-]{2}',l)) for l in src.splitlines())
        imgs=[]
        def emit(suffix,h,alt):
            filename=f'{base}-{suffix}.svg'
            save(filename,h,alt)
            imgs.append(f'![{alt}](diagrams/{filename})')
        if edges:
            emit('links',relations([(a,o,b,n.strip('"')) for a,o,b,n in edges],db),'테이블 연결과 개수' if db else '클래스 간 의존 관계')
        page,y,names=1,12,[]
        for name,body in defs:
            rows=[l.strip() for l in body.splitlines() if l.strip()]
            if not rows:continue
            if names and y+55+sum(48 if '"' in r else 29 for r in rows)>660:
                emit(page,y,' · '.join(names))
                page,y,names=page+1,12,[]
            names.append(name)
            y=definition(name,rows,db,y)
        if names:emit(page,y,' · '.join(names))
        name=f'erd-domain-{count}' if db else f'uml-{count:02}'
        alt=f'영역별 ERD {count}' if db else f'UML 클래스 다이어그램 {count}'
        main=f'![{alt}](diagrams/{name}.svg)\n\n[원본 크기로 열기](diagrams/{name}.svg)'
        small='<details>\n<summary>분할 화면용 · 관계와 세부 정의 보기</summary>\n\n'
        return main+'\n\n'+small+'\n\n'.join(imgs)+f'\n\n</details>\n\n<details>\n<summary>Mermaid 원본 보기</summary>\n\n```text\n{src}```\n\n</details>'
    s=re.sub(r'!\[(?:영역별 ERD|UML 클래스 다이어그램) [^\n]+\n\n\[원본 크기로 열기\][^\n]+\n\n<details>\n<summary>분할 화면용[^\n]+\n\n(.*?)\n\n</details>\n\n<details>',r'\1\n\n<details>',s,flags=re.S)
    s=re.sub(r'(?:!\[[^\n]*\]\(diagrams/[^\n]+\)\n\n)+(?:<details>\n<summary>Mermaid 원본 보기</summary>\n\n)```text\n(.*?)```\n\n</details>|```mermaid\n(.*?)```',lambda m:render(m[1] or m[2]),s,flags=re.S)
    assert count==(5 if db else 17),count
    if path.read_text()!=s:path.write_text(s)

generate('ERD','erd',True)
generate('ClassDiagram','class',False)

# 같은 행에서 단계와 조건을 함께 읽는다.
flows = {
'engine': ('추천 엔진의 처리 순서',[
('01','교통망 구축','노선별 거점 783개를 역 638곳으로 묶음'),
('02','상권 분석','100m 격자로 찾은 상권 중심과 업종 지표 저장'),
('03','모임 참여','출발 좌표와 개인별 이동 조건 등록'),
('04','이동시간 추정','접근 시간과 승차, 환승, 도착 후 도보 합산'),
('05','경로 확인','4인 기준 최대 10곳의 이동 경로 조회'),
('06','균형 추천','제한을 통과한 후보 중 최대 5곳 선정')]),
'host': ('방장 · 모임 만들기와 공유',[
('01','홈에서 모임 만들기','SCR-01  ·  비로그인 시 카카오 로그인'),
('02','목적과 일정 선택','SCR-04  ·  이름을 생략하면 기본 이름 사용'),
('03','방장 출발지 입력','SCR-05  ·  방장도 참여자로 등록'),
('04','되는 시간 칠하기','함께 정할 때만 입력 · 직접 지정 시 생략'),
('05','참여 링크 공유','링크 또는 카카오톡 → SCR-07 방문자 화면'),
('06','추천과 투표','참여자 2명 이상 · 일정이 있으면 시간 확정'),
('07','장소 확정','방장이 결정한 장소와 출발 시각 확인')]),
'join': ('초대받은 사람 · 모임 참여',[
('01','참여 링크 열기','SCR-07  ·  모임 정보 확인'),
('02','참여하기 선택','SCR-06  ·  로그인 없이도 참여 가능'),
('03','카카오 로그인','선택 사항 · 복귀하면 참여 창 다시 열기'),
('04','출발지와 조건 입력','닉네임과 이동 제한을 정하고 참여'),
('05','참여자 화면','일정에 응답하고 추천 결과 확인')]),
'home': ('홈에서 바로 시작하기',[
('홈','빠른 추천','SCR-01 → SCR-03  ·  출발역 입력'),
('홈','사용법','SCR-01 → SCR-02  ·  자주 묻는 질문')]),
'menu': ('상단 메뉴에서 이동하기',[
('메뉴','내 모임','SCR-09 → 내가 만든 모임 선택 → SCR-05'),
('메뉴','친구 · 그룹','SCR-11  ·  친구와 그룹 관리'),
('메뉴','MY','SCR-08 → 내 장소 선택 → SCR-10')]),
'service': ('모임이 정해지는 과정',[
('01','모임 만들기','방장이 목적과 날짜를 정하고 링크 공유'),
('02','참여하기','각자 출발지와 이동 조건 입력'),
('03','시간 정하기','가능 시간 투표 후 확정 또는 방장이 지정'),
('04','장소 추천 받기','이동 조건을 충족하는 후보를 최대 5곳 비교'),
('05','투표와 결정','참여자가 투표하고 방장이 장소 확정'),
('06','출발 준비','각자의 출발 시각과 경로 확인')]),
}
for key,(title,rows) in flows.items():
    sequential=key not in ('menu','home')
    heading(title,'위에서 아래로' if sequential else '메뉴별 이동 경로')
    for j,(step,label,desc) in enumerate(rows):
        y=94+j*76
        if sequential and j:
            line(f'M42 {y-57}v36')
            line(f'M36 {y-28}l6 7 6 -7')
        rect(21,y-19,42,38,blue,16)
        text(42,y,step,16,'white',700,'middle')
        rect(77,y-28,543,56,mint if j==len(rows)-1 and sequential else '#f1f6fd')
        text(94,y,label,17,navy,700,width=161)
        text(264,y,desc,16,teal,550,width=342)
    save('flow-'+key+'.svg',y+46,title)

# 서로 다른 두 프로젝트가 합쳐지고 배포와 제출 준비가 병행된 경로
heading('랑데부 프로젝트 전체 흐름','2026.11.18 – 12.24')
def stage(x,y,w,title,detail,bg=pale,fg=blue):
    rect(x,y,w,78,bg,13)
    text(x+w/2,y+25,title,19,fg,700,'middle')
    text(x+w/2,y+54,detail,16,navy,500,'middle')
def arrow(x,y):
    line(f'M{x-6} {y-7}l6 7 6 -7')
stage(20,68,290,'MeetPoint','장소 추천 · 모임 투표')
stage(330,68,290,'AI 코어','모임 장소 플래너')
line('M165 146V166H475V146 M320 166V188')
arrow(320,188)
stage(95,190,450,'12월 10일  ·  랑데부 통합','공동 기획과 기술 설계 확정',mint,teal)
line('M320 268V304')
arrow(320,304)
stage(95,306,450,'약속 조율 기능 확장','회원 · 친구 · 일정 조율 · AI 조건 분석',mint,teal)
line('M320 384V404 M165 426V404H475V426')
for x in (165,475):arrow(x,426)
stage(20,428,290,'12월 21일  ·  서비스 배포','통합 테스트와 운영 환경 확인')
stage(330,428,290,'제출 준비','설계 문서 7종 · 발표 자료 작성')
save('flow-project.svg',528,'프로젝트 전체 흐름')

# 한 열에서 영역 이름과 소속 테이블을 함께 찾을 수 있게 한다.
heading('데이터베이스 전체 구조','5개 영역  ·  27개 테이블')
seen=set()
y=62
for i,area in enumerate(['회원 · 친구','모임 · 참여','추천 · 투표','지하철 · 상권','운영'],1):
    src=(root/'ERD.md').read_text().split('```text\n')[i].split('```')[0]
    tables=[t for t in re.findall(r'^    (\w+) \{',src,re.M) if t not in seen]
    seen.update(tables)
    h=46+30*((len(tables)+1)//2)
    rect(15,y,610,h,'#f2f6fd' if i%2 else '#ebf8f5')
    text(30,y+21,f'0{i}    {area}',18,blue if i%2 else teal,700)
    text(605,y+21,f'{len(tables)}개',15,navy,600,'end')
    for j,t in enumerate(tables):
        text(31+j%2*293,y+53+j//2*30,t,16,navy,500,width=285)
    y+=h+10
assert len(seen)==27
save('overview.svg',y+5,'데이터베이스 전체 구조')
(out/'overview.svg').replace(root/'erd-overview.svg')

heading('영역 사이의 주요 연결','운영 테이블은 독립 관리')
for j,(a,link,b) in enumerate([
    ('회원 · 친구','모임 생성과 참여','모임 · 참여'),
    ('모임 · 참여','추천 요청과 투표','추천 · 투표'),
    ('추천 · 투표','장소 확정','모임 · 참여'),
    ('지하철 · 상권','후보 역 제공','추천 · 투표')]):
    y=90+66*j
    rect(20,y-24,205,48,pale)
    text(122,y,a,17,blue,600,'middle')
    rect(415,y-24,205,48,mint)
    text(518,y,b,17,teal,600,'middle')
    text(320,y-9,link,15,navy,600,'middle')
    line(f'M225 {y+9}H413l-9 -6 M413 {y+9}l-9 6')
save('erd-map.svg',y+44,'영역 사이의 주요 연결')

# WBS HTML은 단독 파일로 열어도 그림이 보이도록 직접 포함한다.
wbs=root/'WBS.html'
project=(out/'flow-project.svg').read_text()
page=re.sub('<!--project-->.*?<!--/project-->', '<!--project-->\n'+project+'<!--/project-->',wbs.read_text(),flags=re.S)
if page!=wbs.read_text():wbs.write_text(page)
