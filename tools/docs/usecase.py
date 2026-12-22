"""UseCase.md의 표에서 분할 미리보기용 SVG를 만든다."""
from pathlib import Path
from html import escape
import re

root = Path(__file__).resolve().parents[2] / 'artifact'
source = (root/'UseCase.md').read_text().split('## 3.')[0]
cases = {i: (role, name) for i, name, role in re.findall(
    r'^\| UC-([\da-z]+) \| (.*?) \| (.*?) \|', source, re.M)}
groups = {
    'account': '01 02 03 04 25',
    'member': '05 06 07',
    'meeting': '08 09 10 14',
    'join': '11 12 13',
    'schedule': '20 21 22 24',
    'conditions': '12a 23',
    'recommend': '15 17 16',
    'decision': '18 19',
}
details = {
    '02': [('결과','세션 종료')],
    '03': [('수정','닉네임')],
    '05': [('예시','집 · 회사')],
    '25': [('선택','캐릭터 · 내 사진')],
    '01': [('조건','첫 로그인 시 가입')],
    '04': [('필수','카카오 연결 해제')],
    '06': [('선택','비회원 기록 연결')],
    '07': [('기능','친구 요청 · 수락'),('선택','그룹 · 즐겨찾기')],
    '08': [('필수','목적 고르기'),('조건','필요할 때 AI 해석')],
    '09': [('대상','내가 만든 모임')],
    '10': [('선택','카카오톡으로 공유')],
    '14': [('대상','등록한 친구')],
    '11': [('필수','출발지 검색')],
    '12': [('선택','조건 해석 · UC-12a')],
    '13': [('필수','출발지 검색')],
    '20': [('방식','투표 또는 직접 지정')],
    '21': [('조건','날짜 투표 방식')],
    '22': [('조건','방장 지정 방식')],
    '24': [('기준','확정 장소와 시간')],
    '12a': [('선택','가능 시간 · UC-21'),('선택','귀가 마감 · UC-23')],
    '23': [('입력','집에 도착할 시각')],
    '16': [('선택','참여자별 경로'),('선택','주변 가게'),('선택','AI 상권 소개')],
    '18': [('규칙','한 사람 한 표')],
    '19': [('대상','추천 후보 중 한 곳')],
}
details['15'] = details['17'] = [('필수','이동시간 계산'),('필수','목적별 상권 평가')]
assert sorted(' '.join(groups.values()).split()) == sorted(cases)

def label(x,y,s,size=17,color='#142b48',weight=600):
    return (f'<text x="{x}" y="{y+size*.34}" font-size="{size}" fill="{color}" '
            f'font-weight="{weight}">{escape(s)}</text>')

def rect(x,y,w,h,r,fill,stroke='none'):
    return f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{r}" fill="{fill}" stroke="{stroke}"/>'

for group, ids in groups.items():
    y = 46
    out = [label(x,24,s,15,'#425772') for x,s in [(60,'사용자'),(244,'유스케이스'),(505,'세부 동작 · 조건')]]
    for i in ids.split():
        role,name = cases[i]
        api = 'API 전용' in name
        name = name.split(' (API')[0]
        items = details.get(i,[])
        h = max(84, len(items)*54+20)
        mid = y+h//2
        out.append(f'<path d="M16 {y}H604" stroke="#d7e1ed"/>')
        out.append(rect(16,mid-20,88,40,8,'#214477'))
        out.append(label(60,mid,role,17,'white'))
        out.append(f'<path d="M104 {mid}H130" stroke="#526987" stroke-width="2"/>')
        out.append(rect(130,mid-32,228,64,32,'#fff6e8' if api else '#edf4ff','#c08736' if api else '#87a8d7'))
        out.append(label(244,mid-12,'UC-'+i+('   ·   API 전용' if api else ''),14,'#894c09' if api else '#285da7'))
        out.append(label(244,mid+11,name,16 if len(name)>13 else 17))
        for j,(kind,desc) in enumerate(items):
            cy = mid+(2*j-len(items)+1)*27
            out.append(f'<path d="M358 {mid}H377V{cy}H397" stroke="#536e89" stroke-width="1.8" fill="none" stroke-dasharray="5 3"/>')
            out.append(rect(397,cy-25,207,50,10,'#eff8f6'))
            out.append(label(500,cy-11,kind,14,'#08675b'))
            out.append(label(500,cy+9,desc,16))
        y += h
    height=y+4
    svg = [f'<svg xmlns="http://www.w3.org/2000/svg" width="620" height="{height}" viewBox="0 0 620 {height}" text-anchor="middle" font-family="Apple SD Gothic Neo, Malgun Gothic, sans-serif">',
           rect(0,0,620,height,0,'#ffffff'),*out,'</svg>']
    (root/f'uc-{group}.svg').write_text('\n'.join(svg)+'\n')
