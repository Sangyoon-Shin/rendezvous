"""산출물 열람본 생성. npm install --prefix /tmp/rdv-reader marked@15 mermaid@11.12.2 @viz-js/viz@3.25.0
python3 tools/docs/build_reader.py /tmp/rdv-reader/node_modules
"""
from pathlib import Path
import html
import json
import re
import subprocess
import sys
import zipfile
import xml.etree.ElementTree as ET

here = Path(__file__).resolve().parent
root = here.parents[1] / 'artifact'
modules = Path(sys.argv[1]).resolve()
docs = {}
for script in ('usecase.py', 'diagrams.py'):
    subprocess.run([sys.executable, str(here / script)], check=True)


subprocess.run([sys.executable, str(here/'models.py'), str(modules)], check=True)


def add(key, name, path, body):
    docs[key] = dict(name=name, path=path.name, body=body)


for key, name in [('Requirements','요구사항 정의서'), ('UseCase','유스케이스'),
                  ('Screens','화면 정의서'), ('ERD','데이터베이스 관계도'),
                  ('ClassDiagram','클래스 다이어그램'), ('API','API 설계서'),
                  ('시연영상_시나리오','시연 영상 시나리오')]:
    path = root / (key + '.md')
    body = path.read_text().split('\n',1)[1]
    body = re.sub(r'^.*index.html#.*$|^- 그림은 GitLab.*$', '', body, flags=re.M)
    add(key, name, path, body)

path = root / 'schema.sql'
body = ''
for part in re.split(r'(?=^-- [1-5]\. )', path.read_text(), flags=re.M):
    title = part.splitlines()[0][3:]
    if re.match(r'\d\.',title):
        body += '\n## ' + title.split('. ',1)[1] + '\n'
    for block in re.split(r'(?=^CREATE TABLE )',part,flags=re.M):
        if block.startswith('CREATE TABLE'):
            body += '\n### ' + block.split()[2] + '\n'
        if block.strip():
            body += '\n```sql\n' + block.strip() + '\n```\n'
add('schema','SQL 스키마',path,body)

path = next(root.glob('*발표.pptx'))
body = ''
with zipfile.ZipFile(path) as deck:
    def paragraphs(part, i):
        tree = ET.fromstring(deck.read(f'ppt/{part}s/{part}{i}.xml'))
        return [s for p in tree.findall('.//{*}p')
                if (s := ''.join(t.text or '' for t in p.findall('.//{*}t')).strip())]
    for i in range(1,17):
        title, *lines = paragraphs('slide', i)
        notes = paragraphs('notesSlide',i)
        if notes and notes[-1] == str(i):
            notes.pop()
        body += f'\n## {i:02}　{html.escape(title)}\n\n'
        body += '\n'.join('- '+html.escape(s) for s in lines)
        body += '\n\n> **발표자 노트**\n>\n> ' + ' '.join(map(html.escape, notes)) + '\n'
add('talk','발표 자료 · 읽기용',path,body)
js = """const md=require('marked');let data=JSON.parse(require('fs').readFileSync(0,'utf8'));
for(const doc of Object.values(data))doc.body=md.parse(doc.body);
process.stdout.write(JSON.stringify(data))"""
payload = subprocess.run(['node','-e',js],cwd=modules.parent,input=json.dumps(docs),
                         capture_output=True,text=True,check=True).stdout
# 그림을 불러오기 전에 공간을 확보해 목차 이동 위치가 바뀌지 않게 한다.
def reserve_space(match):
    image = ET.parse(root / match[1]).getroot()
    _, _, w, h = image.attrib['viewBox'].split()
    return f'<img src="{match[1]}" width="{w}" height="{h}"'

rendered = json.loads(payload)
for doc in rendered.values():
    doc['body'] = re.sub(r'<img src="([^"]+\.svg)"', reserve_space, doc['body'])
payload = json.dumps(rendered, ensure_ascii=False)
template = (here/'reader.html').read_text()
(root/'index.html').write_text(template.replace('/*DOCS*/',payload.replace('<','\\u003c')))
lib = modules/'mermaid'
(root/'mermaid.min.js').write_text('/*\n'+(lib/'LICENSE').read_text()+'\n*/\n'+
                                  (lib/'dist/mermaid.min.js').read_text())
