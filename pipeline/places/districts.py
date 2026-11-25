"""상권 찾기 실험 — 역과 상관없이 상가 밀집으로 상권을 찾고, 상권 안을 성격별 구역으로 나눈다 [실험]. 역별 상권 특징(stationProfiles)은 추천 카드에 붙는다 (D-39). 순위에는 안 씀.

지금 추천은 역 반경 500m 로 상권을 본다 (station_metrics, D-36). 이 실험은 순서를 뒤집는다.
  1. 상권: 100m 격자마다 음식·주점·카페·놀거리 수를 세고, 주변 3×3 평균이 기준 이상인 칸을 이어 붙인 덩어리.
     덩어리가 너무 크면 (여러 상권이 붙은 경우) 그 안에서 기준을 올려 다시 나눈다.
  2. 역 연결: 상권의 칸 중 가장 가까운 칸까지 도보 시간으로 근처 역을 붙인다 (한 상권에 여러 역 가능).
  3. 구역: 상권 안 칸마다 업종 구성을 수도권 상권 평균과 비교해 술·카페·놀거리·식당 중심으로 이름 붙이고,
     같은 성격의 이웃 칸을 묶는다. 구역 이름은 공공데이터의 도로명 (외부 검색 결과는 저장 안 함, 명세 17.4).
  4. 특성: 규모, 업종 비율, 특화 소분류 (입지계수: 상권 비율 ÷ 수도권 상권 평균 비율), 다양성.

입력  data/raw/소상공인시장진흥공단_상가(상권)정보_*.csv, data/build/subway_graph.json
출력  data/build/districts.json (git 제외), docs/graph/districts-report.md

실행 (프로젝트 루트):  python -m pipeline.places.districts
"""
from __future__ import annotations

import collections
import csv
import json
import math
import re
from datetime import datetime
from pathlib import Path

from pipeline.places import station_metrics as sm

ROOT = sm.ROOT
OUT = ROOT / "data" / "build" / "districts.json"
REPORT = ROOT / "docs" / "graph" / "districts-report.md"

CELL_M = 100            # 격자 크기
DENSE = 6.0             # 상권 칸: 주변 3×3 평균 상가 수 (100m 칸당) [가설, 실험으로 조정]
MIN_STORES = 150        # 상권으로 볼 최소 상가 수
SPLIT_CELLS = 120       # 이보다 넓은 덩어리(1.2km²)는 기준을 올려 다시 나눈다
SPLIT_STEP = 1.5        # 다시 나눌 때 기준 배율
STATION_LINK_M = 700    # 상권 가장자리 칸에서 이 직선거리 안의 역을 붙인다 (도보 약 12분)
ZONE_MIN_STORES = 40    # 구역으로 보여줄 최소 상가 수
ZONE_LQ = 1.35          # 칸 성격: 수도권 상권 평균 대비 이 배 이상이면 그 성격 [가설]
PROFILE_LINK_M = 300    # 추천 카드: 도착점에서 이 거리 안에 상권 칸이 있어야 그 상권 특징을 붙인다
TOP_LQ_MIN_COUNT = 15   # 특화 소분류로 볼 최소 수
SPECIALTY_LQ = 1.5      # 특화 소분류: 다른 상권 평균 비율의 이 배 이상

KINDS = ("restaurant", "bar", "cafe", "play")
KIND_LABEL = {"restaurant": "식당 중심", "bar": "술집 중심", "cafe": "카페 중심", "play": "놀거리 중심", "mixed": "섞임"}
# 놀거리: 모임 2차로 가는 곳만 (헬스장·독서실·복권 등 제외)
PLAY_SMALL = {"노래방", "PC방", "전자 게임장", "기타 오락장", "당구장", "볼링장", "비디오방", "기타 오락관련 서비스업"}
ROAD_SUFFIX = re.compile(r"\d+(번)?(가)?길$")


# ---------------------------------------------------------------- 입력

def kind_of(row: dict) -> tuple[str, str] | None:
    """상가 한 줄 → (성격, 소분류). 디저트는 카페로 본다 (모임 관점에서 같은 '카페·디저트')."""
    big, mid, small = row["상권업종대분류명"], row["상권업종중분류명"], row["상권업종소분류명"].strip()
    if big == "음식":
        k = sm.classify(mid, small)
        return (("cafe" if k == "dessert" else k), small) if k else None
    if big == "예술·스포츠" and small in PLAY_SMALL:
        return "play", small
    return None


def road_of(road: str) -> str:
    """'인천광역시 부평구 부평문화로35번길' → '부평문화로' (번길·길 번호를 떼어 큰 길 이름으로)."""
    name = (road or "").split()[-1] if road else ""
    return ROAD_SUFFIX.sub("", name) or name


def load_stores() -> list[tuple[float, float, str, str, str, str]]:
    """(x, y, 성격, 소분류, 도로명, 시군구 동) 목록."""
    out = []
    for f in sm.store_files():
        with open(f, encoding="utf-8-sig", newline="") as fh:
            for row in csv.DictReader(fh):
                k = kind_of(row)
                if not k:
                    continue
                try:
                    lat, lon = float(row["위도"]), float(row["경도"])
                except ValueError:
                    continue
                x, y = sm.to_xy(lat, lon)
                out.append((x, y, k[0], k[1], road_of(row["도로명"]), f"{row['시군구명']} {row['법정동명']}"))
    return out


# ---------------------------------------------------------------- 상권 찾기

def cell_of(x: float, y: float) -> tuple[int, int]:
    return int(x // CELL_M), int(y // CELL_M)


def smoothed(counts: dict, cells=None) -> dict:
    """칸마다 주변 3×3 평균. cells 가 있으면 그 칸들만 계산하고, 이웃도 그 안에서만 센다."""
    keys = cells if cells is not None else counts.keys()
    targets = set()
    for (i, j) in keys:
        for di in (-1, 0, 1):
            for dj in (-1, 0, 1):
                targets.add((i + di, j + dj))
    if cells is not None:
        targets &= set(cells)
    return {c: sum(counts.get((c[0] + di, c[1] + dj), 0) for di in (-1, 0, 1) for dj in (-1, 0, 1)) / 9
            for c in targets}


def components(cells: set, diagonal: bool = True) -> list[set]:
    steps = [(di, dj) for di in (-1, 0, 1) for dj in (-1, 0, 1) if (di, dj) != (0, 0)]
    if not diagonal:
        steps = [(1, 0), (-1, 0), (0, 1), (0, -1)]
    seen, out = set(), []
    for start in cells:
        if start in seen:
            continue
        comp, stack = set(), [start]
        seen.add(start)
        while stack:
            c = stack.pop()
            comp.add(c)
            for di, dj in steps:
                n = (c[0] + di, c[1] + dj)
                if n in cells and n not in seen:
                    seen.add(n)
                    stack.append(n)
        out.append(comp)
    return out


def find_districts(counts: dict, dense: float = DENSE) -> list[set]:
    """밀집 칸 덩어리 → 상권 칸 집합 목록. 넓은 덩어리는 기준을 올려 다시 나눈다 (작은 조각만 남으면 원래 덩어리 유지)."""
    s = smoothed(counts)
    return _split({c for c, v in s.items() if v >= dense}, s, dense)


def _split(cells: set, s: dict, dense: float) -> list[set]:
    """넓은 덩어리는 기준을 단계적으로 올려 (최대 4단계) 핵심이 둘 이상 생기는 첫 단계에서 나누고,
    나눈 조각이 아직 넓으면 그 조각을 다시 나눈다."""
    out = []
    for comp in components(cells):
        if _stores(comp) < MIN_STORES:
            continue
        if len(comp) > SPLIT_CELLS:
            higher = dense
            for _ in range(4):
                higher *= SPLIT_STEP
                cores = [c for c in components({c for c in comp if s[c] >= higher}) if _stores(c) >= MIN_STORES]
                if len(cores) >= 2:
                    for part in _assign(comp, cores):
                        out.extend(_split(part, s, higher) if len(part) > SPLIT_CELLS else [part])
                    break
            else:
                out.append(comp)
            continue
        out.append(comp)
    return out


def _stores(cells) -> int:
    return sum(counts_cache.get(c, 0) for c in cells)


def _assign(comp: set, cores: list[set]) -> list[set]:
    """덩어리의 나머지 칸을 가장 가까운 핵심 칸 덩어리에 붙인다 (상권 경계를 핵심 사이 중간으로)."""
    groups = [set(c) for c in cores]
    owner = {c: k for k, core in enumerate(cores) for c in core}
    frontier = list(owner)
    while frontier:   # 너비 우선으로 핵심에서 바깥으로 넓힌다
        nxt = []
        for c in frontier:
            for di in (-1, 0, 1):
                for dj in (-1, 0, 1):
                    n = (c[0] + di, c[1] + dj)
                    if n in comp and n not in owner:
                        owner[n] = owner[c]
                        groups[owner[c]].add(n)
                        nxt.append(n)
        frontier = nxt
    return groups


counts_cache: dict = {}   # find_districts 가 쓰는 칸별 상가 수 (build 에서 채움)


def station_label(name: str) -> str:
    """'인하대역' 처럼 원천 이름에 '역'이 붙은 경우가 있어 한 번만 붙인다."""
    return name if name.endswith("역") else name + "역"


# ---------------------------------------------------------------- 구역 나누기·특성

def shares(counter: collections.Counter) -> dict:
    total = sum(counter[k] for k in KINDS) or 1
    return {k: counter[k] / total for k in KINDS}


def cell_label(kc: collections.Counter, base: dict) -> str:
    total = sum(kc[k] for k in KINDS)
    if total < 3:
        return "mixed"
    sh = shares(kc)
    lq = {k: sh[k] / base[k] for k in KINDS if base[k]}
    best = max(("bar", "cafe", "play"), key=lambda k: lq.get(k, 0))
    if lq.get(best, 0) >= ZONE_LQ:
        return best
    return "restaurant" if lq.get("restaurant", 0) >= 1.1 else "mixed"


def zones_of(cells: set, by_cell: dict, base: dict) -> list[dict]:
    """상권 안 구역. 칸 성격은 주변 3×3 (상권 안) 업종 합으로 정해 한 칸짜리 흔들림을 줄인다."""
    labels = {}
    for c in cells:
        kc = collections.Counter()
        for di in (-1, 0, 1):
            for dj in (-1, 0, 1):
                n = (c[0] + di, c[1] + dj)
                if n in cells:
                    kc.update(st[2] for st in by_cell.get(n, ()))
        labels[c] = cell_label(kc, base)
    zones = []
    for label in ("bar", "cafe", "play", "restaurant"):
        for comp in components({c for c, l in labels.items() if l == label}, diagonal=False):
            stores = [st for c in comp for st in by_cell.get(c, ())]
            if len(stores) < ZONE_MIN_STORES:
                continue
            zones.append({"kind": label, "label": KIND_LABEL[label], "stores": len(stores), "cells": len(comp),
                          "center": center_of(comp, by_cell), "roads": top(stores, 4, 3),
                          "mix": mix(stores), "topSmall": [s for s, _ in collections.Counter(
                              st[3] for st in stores if st[2] == label).most_common(3)]})
    return sorted(zones, key=lambda z: -z["stores"])


def top(stores, field: int, n: int) -> list[str]:
    return [k for k, _ in collections.Counter(st[field] for st in stores if st[field]).most_common(n)]


def mix(stores) -> dict:
    kc = collections.Counter(st[2] for st in stores)
    total = len(stores) or 1
    return {k: round(100 * kc[k] / total) for k in KINDS}


def center_of(cells, by_cell) -> dict:
    """상가 가중 중심 (위경도)."""
    pts = [(st[0], st[1]) for c in cells for st in by_cell.get(c, ())]
    x = sum(p[0] for p in pts) / len(pts)
    y = sum(p[1] for p in pts) / len(pts)
    lat, lon = sm.from_xy(x, y)
    return {"lat": round(lat, 6), "lon": round(lon, 6)}


def specialties(stores, base_small: collections.Counter, base_total: int) -> list[dict]:
    """특화 소분류: 상권 안 비율 ÷ 수도권 상권 전체 비율 (입지계수)."""
    kc = collections.Counter(st[3] for st in stores)
    total = len(stores)
    out = []
    for small, n in kc.items():
        if n < TOP_LQ_MIN_COUNT or not base_small[small]:
            continue
        lq = (n / total) / (base_small[small] / base_total)
        if lq >= SPECIALTY_LQ:
            out.append({"small": small, "count": n, "lq": round(lq, 1)})
    return sorted(out, key=lambda s: -s["lq"])[:4]


def tags_of(d: dict, size_rank_pct: float, base: dict) -> list[str]:
    tags = []
    if size_rank_pct >= 90:
        tags.append("대형 번화가")
    elif size_rank_pct >= 60:
        tags.append("중형 번화가")
    m = {k: d["mix"][k] / 100 for k in KINDS}
    if m["bar"] >= base["bar"] * 1.3:
        tags.append("술자리 강함")
    if m["cafe"] >= base["cafe"] * 1.3:
        tags.append("카페 많음")
    if m["play"] >= base["play"] * 1.4:
        tags.append("2차 놀거리 많음")
    if len({z["kind"] for z in d["zones"] if z["kind"] in ("bar", "cafe")}) == 2:
        tags.append("술 구역·카페 구역 나뉨")
    return tags


# ---------------------------------------------------------------- 특징 설명

USE_ZONE_MIN, USE_ZONE_SHARE = 60, 0.05   # 쓰임새 문장의 근거 구역: 60곳 이상이면서 상권의 5% 이상
ZONE_NOUN = {"bar": "술집 구역", "cafe": "카페 구역", "play": "놀거리 구역", "restaurant": "식당 구역"}
SMALL_SHORT = {"요리 주점": "요리주점", "생맥주 전문": "호프집", "기타 오락장": "오락장", "전자 게임장": "게임장",
               "기타 오락관련 서비스업": "기타 오락 서비스", "빵/도넛": "빵집", "아이스크림/빙수": "빙수",
               "백반/한정식": "백반·한정식", "돼지고기 구이/찜": "고깃집", "김밥/만두/분식": "분식",
               "일식 회/초밥": "회·초밥", "국/탕/찌개류": "국밥·찌개", "국수/칼국수": "국수", "떡/한과": "떡집"}


def short(small: str) -> str:
    return SMALL_SHORT.get(small, small)


def has_final(word: str) -> bool:
    """마지막 글자에 받침이 있는지 (조사 이/가 고르기). 한글이 아니면 받침 없음으로 본다."""
    c = word[-1:] if word else ""
    return "가" <= c <= "힣" and (ord(c) - 0xAC00) % 28 != 0


# 특화 업종을 문장에 쓸 때의 이름. 무엇이 들어가는지 확인 안 된 분류는 문장에 쓰지 않는다
SPECIALTY_NOUN = {"경양식": "경양식집", "일식 회/초밥": "횟집·초밥집", "횟집": "횟집", "베트남식 전문": "베트남 음식점",
                  "마라탕/훠궈": "마라탕집", "요리 주점": "요리주점", "생맥주 전문": "호프집", "노래방": "노래방",
                  "기타 오락장": "오락실·실내 놀거리", "전자 게임장": "게임장", "당구장": "당구장", "PC방": "PC방",
                  "빵/도넛": "빵집", "떡/한과": "떡집", "중국집": "중국집", "피자": "피자집", "치킨": "치킨집",
                  "해산물 구이/찜": "조개구이·해산물집", "돼지고기 구이/찜": "고깃집", "소고기 구이/찜": "소고깃집",
                  "일식 면 요리": "라멘·우동집", "토스트/샌드위치/샐러드": "샌드위치·샐러드 가게",
                  "카페": "카페", "아이스크림/빙수": "빙수 가게", "곱창 전골/구이": "곱창집", "족발/보쌈": "족발·보쌈집",
                  "국수/칼국수": "국숫집", "인도/중동": "인도·중동 음식점", "태국식 전문": "태국 음식점"}
HIGH = 1.2                     # 다른 상권 평균 대비 이 배 이상이면 '강점'
TOP_SHARE, GOOD_SHARE = 0.05, 0.15   # 가게 수 순위 상위 5% / 15%


def josa(word: str, with_final: str, without: str) -> str:
    """괄호 뒤 조사는 괄호 앞 낱말 기준 ('술집(1.5배)' → 이)."""
    core = re.sub(r"\(.*\)$", "", word)
    return with_final if has_final(core) else without


def big_zone(d: dict, kind: str) -> dict | None:
    """모임 판단의 근거가 되는 구역: 60곳 이상이면서 상권의 5% 이상 중 가장 큰 것."""
    enough = max(USE_ZONE_MIN, USE_ZONE_SHARE * d["stores"])
    zs = [z for z in d["zones"] if z["kind"] == kind and z["stores"] >= enough]
    return max(zs, key=lambda z: z["stores"]) if zs else None


def roads(z: dict) -> str:
    return "·".join(dict.fromkeys(z["roads"][:2]))


PURPOSE_REASON = {
    "술자리": "술집이 모여 있어 1차 뒤 2차로 옮기기 좋다",
    "카페·대화": "오래 앉아 이야기할 카페를 고르기 쉽다",
    "식사": "식당이 많고 메뉴가 다양해 고르기 쉽다",
    "친목": "밥·술·카페·놀거리를 한 동네에서 이어 가기 좋다",
}


def assess(d: dict, base: dict) -> dict:
    """다른 상권과 비교해 강점·추천 목적·아쉬운 점을 고른다 (수치는 판단에만 쓰고 문장에는 쓰지 않는다).

    큰 상권은 모든 업종 가게 수가 많으므로, 강점은 '비율'이 평균보다 높은 것으로 본다
    (가게 수는 수도권 3위 안일 때만 강점). 추천 목적은 점수가 높은 두 가지까지.
    """
    total = sum(d["counts"].values()) or 1
    ratio = {k: (d["counts"][k] / total) / base[k] for k in KINDS if base[k]}
    rank = d["kindRank"]
    high = {k: ratio[k] >= HIGH or rank[k] <= 3 for k in KINDS}
    zone = {k: big_zone(d, k) for k in ("bar", "cafe", "play")}
    diverse = d["diversityRank"] <= round(GOOD_SHARE * d["total"])
    strengths = []

    if d["rank"] <= max(3, round(TOP_SHARE * d["total"])):
        strengths.append("수도권에서 손꼽히는 큰 번화가라 갈 곳이 넉넉하다")
    elif d["rank"] <= round(GOOD_SHARE * d["total"]):
        strengths.append("규모가 커서 가게 선택지가 많다")
    for k, strong_text, zone_text in (
            ("bar", "다른 상권보다 술집 비중이 높다", "술집이 {r} 쪽에 거리를 이룰 만큼 모여 있다"),
            ("cafe", "다른 상권보다 카페가 많아 앉아서 이야기할 곳을 찾기 쉽다",
             "카페가 {r} 쪽에 몰려 있어 앉아서 이야기할 곳을 찾기 쉽다"),
            ("play", "노래방·오락실 같은 2차 놀거리가 다른 상권보다 많다",
             "노래방·오락실 같은 2차 놀거리가 {r} 쪽에 모여 있다")):
        if high[k]:
            strengths.append(zone_text.format(r=roads(zone[k])) if zone[k] else strong_text)
    if zone["bar"] and zone["cafe"] and ratio["bar"] >= 0.9 and ratio["cafe"] >= 0.9:
        strengths.append("술집 거리와 카페 거리가 걸어서 이어져 1차 뒤 옮기기 편하다")
    if diverse:
        strengths.append("메뉴 종류가 다양해 입맛이 다른 사람끼리도 고르기 쉽다")
    special = [SPECIALTY_NOUN[x["small"]] for x in d["specialties"] if x["small"] in SPECIALTY_NOUN and x["lq"] >= 1.7]
    if special:
        names = special[:2]
        joined = names[0] if len(names) == 1 else names[0] + josa(names[0], "과", "와") + " " + names[1]
        strengths.append(joined + josa(names[-1], "이", "가") + " 다른 곳보다 유난히 많다")
    # 강점으로 말하지 않은 구역도 위치는 알려 준다 (평균보다 적은 업종은 빼서 아쉬운 점과 어긋나지 않게)
    where = [f"{name}{josa(name, '은', '는')} {roads(zone[k])}"
             for k, name in (("bar", "술집"), ("play", "놀거리"), ("cafe", "카페"))
             if zone[k] and not high[k] and ratio[k] > 0.8]

    bonus = lambda k: 0.2 if zone.get(k) else 0.0
    score = {
        "술자리": ratio["bar"] + bonus("bar") + (0.15 if high["play"] else 0),
        "카페·대화": ratio["cafe"] + bonus("cafe"),
        "식사": ratio["restaurant"] + (0.3 if diverse else 0) + (0.15 if special else 0),
        "친목": min(ratio["bar"], max(ratio["cafe"], ratio["play"]))
                + (0.2 if zone["bar"] and (zone["cafe"] or zone["play"]) else 0),
    }
    ranked = sorted(score, key=lambda p: -score[p])
    purposes = [p for p in ranked if score[p] >= 1.1][:2] or ranked[:1]

    caution = None
    if ratio["bar"] <= 0.8 and "술자리" not in purposes:
        caution = "술집은 적은 편이라 술자리에는 아쉽다"
    elif ratio["cafe"] <= 0.8 and "카페·대화" not in purposes:
        caution = "카페는 적은 편이라 오래 이야기할 모임에는 아쉽다"
    return {"strengths": strengths[:4], "where": where, "purposes": purposes, "caution": caution}


def describe(d: dict, base: dict) -> str:
    """강점 → 추천 목적 → 아쉬운 점 한 문단."""
    a = assess(d, base)
    d["strengths"], d["caution"] = a["strengths"], a["caution"]
    d["fitPurposes"] = [{"purpose": p, "reason": PURPOSE_REASON[p]} for p in a["purposes"]]
    parts = []
    st = a["strengths"]
    if st:
        parts.append("".join(x[:-1] + "고, " for x in st[:-1]) + st[-1] + ".")
    if a["where"]:
        parts.append(", ".join(a["where"]) + " 쪽에 모여 있다.")
    p = a["purposes"]
    parts.append(f"특히 {p[0]} 모임에 고를 만하고, {p[1]} 모임으로도 괜찮다." if len(p) > 1
                 else f"{p[0]} 모임이라면 고를 만하다.")
    if a["caution"]:
        parts.append("다만 " + a["caution"] + ".")
    return " ".join(parts)


# ---------------------------------------------------------------- 전체

def build() -> dict:
    graph = json.loads(sm.GRAPH.read_text(encoding="utf-8"))
    stations = [g for g in sm.station_groups(graph) if sm.region_of(g["address"])]
    stores = load_stores()

    by_cell = collections.defaultdict(list)
    for st in stores:
        by_cell[cell_of(st[0], st[1])].append(st)
    counts_cache.clear()
    counts_cache.update({c: len(v) for c, v in by_cell.items()})

    district_cells = find_districts(counts_cache)
    s_all = smoothed(counts_cache, {c for cells in district_cells for c in cells})
    in_district = [st for cells in district_cells for c in cells for st in by_cell.get(c, ())]
    base = shares(collections.Counter(st[2] for st in in_district))           # 수도권 상권 평균 업종 비율
    base_small = collections.Counter(st[3] for st in in_district)

    st_index = sm.GridIndex(cell_m=500)
    for g in stations:
        st_index.add(*sm.to_xy(g["lat"], g["lon"]), g)

    districts = []
    for cells in district_cells:
        ds = [st for c in cells for st in by_cell.get(c, ())]
        near = {}
        for c in cells:
            cx, cy = (c[0] + 0.5) * CELL_M, (c[1] + 0.5) * CELL_M
            for g, dist in st_index.within(cx, cy, STATION_LINK_M):
                if g["groupId"] not in near or dist < near[g["groupId"]][1]:
                    near[g["groupId"]] = (g, dist)
        linked = sorted(near.values(), key=lambda t: t[1])
        peak = max(cells, key=lambda c: (s_all.get(c, 0), c))   # 가장 밀집한 칸 → 이름은 여기서 가장 가까운 역
        px, py = (peak[0] + 0.5) * CELL_M, (peak[1] + 0.5) * CELL_M
        by_peak = sorted(linked, key=lambda t: math.dist(sm.to_xy(t[0]["lat"], t[0]["lon"]), (px, py)))
        d = {"stores": len(ds), "areaKm2": round(len(cells) * CELL_M * CELL_M / 1e6, 2),
             "density": round(len(ds) / (len(cells) * CELL_M * CELL_M / 1e6)),
             "center": center_of(cells, by_cell), "dongs": top(ds, 5, 3), "roads": top(ds, 4, 4),
             "mix": mix(ds), "counts": {k: sum(1 for st in ds if st[2] == k) for k in KINDS}, "diversity": round(sm.entropy(collections.Counter(st[3] for st in ds)), 2),
             "specialties": specialties(ds, base_small, len(in_district)),
             "stations": [{"name": g["name"], "walkMin": round(sm.walk_min(dist), 1)} for g, dist in linked[:4]],
             "zones": zones_of(cells, by_cell, base), "_cells": cells}
        d["peak"] = dict(zip(("lat", "lon"), (round(v, 6) for v in sm.from_xy(px, py))))
        d["_names"] = [station_label(g["name"]) + " 일대" for g, _ in by_peak] + [d["dongs"][0] + " 일대"]
        districts.append(d)

    districts.sort(key=lambda d: -d["stores"])
    used = set()
    for d in districts:   # 큰 상권부터 밀집 지점에 가까운 역 이름. 이미 쓴 이름이면 다음 역 (같은 이름 두 상권 방지)
        d["name"] = next((x for x in d.pop("_names") if x not in used), None) or f"{d['dongs'][0]} 일대 {d['stores']}"
        used.add(d["name"])
    n = len(districts)
    for k in KINDS:   # 업종별 가게 수 순위 (다른 상권과 비교)
        for r, d in enumerate(sorted(districts, key=lambda d: -d["counts"][k]), 1):
            d.setdefault("kindRank", {})[k] = r
    for r, d in enumerate(sorted(districts, key=lambda d: -d["diversity"]), 1):   # 메뉴 다양성 순위
        d["diversityRank"] = r
    for rank, d in enumerate(districts):
        d["rank"], d["sizePct"] = rank + 1, round(100 * (n - rank) / n, 1)
        d["tags"] = tags_of(d, d["sizePct"], base)
        d["total"] = n
        d["description"] = describe(d, base)
    profiles = station_profiles(stations, districts)
    for d in districts:
        d.pop("_cells")
    return {"generatedAt": datetime.now().isoformat(timespec="seconds"),
            "params": {"cellM": CELL_M, "dense": DENSE, "minStores": MIN_STORES, "splitCells": SPLIT_CELLS,
                       "splitStep": SPLIT_STEP, "stationLinkM": STATION_LINK_M, "zoneLq": ZONE_LQ,
                       "playSmall": sorted(PLAY_SMALL)},
            "storeCount": len(stores), "inDistrictStores": len(in_district),
            "baseMix": {k: round(100 * v) for k, v in base.items()},
            "stationsWithoutDistrict": sorted(
                g["name"] for g in stations
                if not any(s["name"] == g["name"] for d in districts for s in d["stations"])),
            "graphVersion": graph["graphVersion"],
            "stationProfiles": profiles,
            "districts": districts}


def station_profiles(stations: list[dict], districts: list[dict]) -> dict:
    """역 → 추천 카드에 붙일 상권 특징. 카드의 도착점(D-36 상권 중심, 없으면 역)에서 PROFILE_LINK_M 안의
    가장 가까운 상권 칸을 가진 상권을 고른다 (같은 거리면 큰 상권). 없으면 그 역에는 붙이지 않는다."""
    centers = {}
    if sm.OUT.exists():
        centers = {s["groupId"]: s["areaCenter"] for s in json.loads(sm.OUT.read_text(encoding="utf-8"))["stations"]
                   if s.get("areaCenter")}
    owner = {c: d for d in districts for c in d["_cells"]}
    reach = int(PROFILE_LINK_M // CELL_M) + 1
    out = {}
    for g in stations:
        c = centers.get(g["groupId"])
        x, y = sm.to_xy(c["lat"], c["lon"]) if c else sm.to_xy(g["lat"], g["lon"])
        ci, cj = cell_of(x, y)
        best = None
        for i in range(ci - reach, ci + reach + 1):
            for j in range(cj - reach, cj + reach + 1):
                d = owner.get((i, j))
                if not d:
                    continue
                dist = 0.0 if (i, j) == (ci, cj) else math.dist((x, y), ((i + 0.5) * CELL_M, (j + 0.5) * CELL_M))
                if dist <= PROFILE_LINK_M and (best is None or (dist, -d["stores"]) < (best[0], -best[1]["stores"])):
                    best = (dist, d)
        if best:
            d = best[1]
            out[g["groupId"]] = {"district": d["name"], "description": d["description"],
                                 "purposes": [p["purpose"] for p in d["fitPurposes"]], "caution": d["caution"],
                                 "strengths": d["strengths"], "stores": d["stores"], "rank": d["rank"]}
    return out


# ---------------------------------------------------------------- 리포트

FOCUS = ["부평", "인천대입구", "센트럴파크", "인하대역", "연수역", "송도역", "강남", "신논현", "홍대입구", "영등포역", "건대입구"]


def find(m: dict, station: str) -> list[dict]:
    """그 역에서 도보 12분 안에 상권 칸이 있는 상권."""
    return [d for d in m["districts"] if any(s["name"] == station and s["walkMin"] <= 12 for s in d["stations"])]


def fmt_district(d: dict) -> list[str]:
    st = ", ".join(f"{s['name']} {s['walkMin']}분" for s in d["stations"]) or "없음 (버스만)"
    sp = ", ".join(f"{s['small']} ×{s['lq']}" for s in d["specialties"]) or "-"
    lines = [f"**{d['name']}** — 상가 {d['stores']}곳 · {d['areaKm2']}km² · 규모 {d['rank']}위/{d['total']}",
             f"- 특징: {d['description']}",
             "- 이럴 때 추천: " + "; ".join(f"{p['purpose']} — {p['reason']}" for p in d["fitPurposes"]),
             f"- 태그: {', '.join(d['tags']) or '-'}",
             f"- 업종 비율(식당/술/카페/놀거리 %): {d['mix']['restaurant']}/{d['mix']['bar']}/{d['mix']['cafe']}/{d['mix']['play']}",
             f"- 특화 업종(수도권 상권 평균 대비 배수): {sp}",
             f"- 붙는 역(가장 가까운 상권 칸까지 도보 추정): {st}",
             f"- 동네·큰 길: {', '.join(d['dongs'])} / {', '.join(d['roads'])}"]
    if d["zones"]:
        lines.append("- 구역:")
        for z in d["zones"][:6]:
            lines.append(f"  - {z['label']} {z['stores']}곳 — {', '.join(z['roads'][:2])} "
                         f"(식/술/카/놀 {z['mix']['restaurant']}/{z['mix']['bar']}/{z['mix']['cafe']}/{z['mix']['play']}, "
                         f"많은 업종: {', '.join(z['topSmall'])})")
    return lines


def report(m: dict) -> str:
    p, ds = m["params"], m["districts"]
    lines = ["# 상권 찾기 실험 리포트", "",
             f"- 생성: {m['generatedAt']} · `python -m pipeline.places.districts` · 상권 특징은 추천 카드에 붙음(D-39), 순위·후보 선정에는 안 씀",
             f"- 상가(음식·주점·카페·놀거리) {m['storeCount']:,}곳 중 상권 안 {m['inDistrictStores']:,}곳 "
             f"({100 * m['inDistrictStores'] / m['storeCount']:.0f}%) · 상권 {len(ds)}개",
             f"- 수도권 상권 평균 업종 비율(식당/술/카페/놀거리 %): "
             f"{m['baseMix']['restaurant']}/{m['baseMix']['bar']}/{m['baseMix']['cafe']}/{m['baseMix']['play']}",
             f"- 기준: {p['cellM']}m 칸, 주변 3×3 평균 {p['dense']}곳 이상, 상권 최소 {p['minStores']}곳, "
             f"{p['splitCells']}칸 넘으면 기준 ×{p['splitStep']} 로 다시 나눔, 구역 성격 평균 대비 ×{p['zoneLq']}",
             f"- 특징 설명은 수도권 상권 {len(ds)}곳과 비교해 고른 강점과 추천 목적 (놀거리 = 노래방·PC방·오락장·게임장·당구장·볼링장 등)",
             f"- 상권이 붙지 않은 역: {len(m['stationsWithoutDistrict'])}개", "",
             "## 확인 대상", ""]
    old = {}
    if sm.OUT.exists():   # 지금 방식 (역 반경 500m, 상권 중심 옮김 포함) 과 비교
        old = {s["name"]: s for s in json.loads(sm.OUT.read_text(encoding="utf-8"))["stations"]}
    for name in FOCUS:
        found = find(m, name)
        lines.append(f"### {name}")
        lines.append("")
        if name in old:
            o = old[name]
            moved = f", 상권 중심 {o['areaCenter']['shiftM']}m 이동" if o.get("areaCenter") else ""
            lines += [f"지금 방식: 역 반경 500m 음식·주점·카페 {o['area500']['foodAll']}곳, "
                      f"활동도 백분위 {o['commercialActivityPct']}{moved}", ""]
        if not found:
            lines += ["상권 없음 (기준 미달)", ""]
        for d in found:
            lines += fmt_district(d) + [""]
    lines += ["## 큰 상권 30", "", "| 순위 | 상권 | 상가 | km² | 식/술/카/놀 % | 구역 수 | 태그 |", "|---|---|---|---|---|---|---|"]
    for i, d in enumerate(ds[:30], 1):
        lines.append(f"| {i} | {d['name']} | {d['stores']} | {d['areaKm2']} | "
                     f"{d['mix']['restaurant']}/{d['mix']['bar']}/{d['mix']['cafe']}/{d['mix']['play']} | "
                     f"{len(d['zones'])} | {', '.join(d['tags'])} |")
    lines += ["", "## 상권별 특징 (큰 상권 50)", ""]
    for d in ds[:50]:
        lines.append(f"- **{d['name']}** — {d['description']}")
    lines.append("")
    return "\n".join(lines)


def main() -> None:
    m = build()
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(m, ensure_ascii=False, indent=1), encoding="utf-8")
    REPORT.write_text(report(m), encoding="utf-8")
    print(f"상권 {len(m['districts'])}개, 상권 안 상가 {m['inDistrictStores']:,}/{m['storeCount']:,} → {OUT.name}, {REPORT.name}")


if __name__ == "__main__":
    main()
