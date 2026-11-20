# 공통 컴포넌트 (components/base)

화면마다 따로 쓰던 상자·버튼·알림·입력 칸을 하나로 모은 것이다. 새 화면은 아래 컴포넌트와 `assets/main.css` 의 토큰(`--space-*`, `--radius-*`, `--font-*`, `--control-height`)을 먼저 쓴다.

| 컴포넌트 | 쓰임 | 주요 props |
|---|---|---|
| `PageHeader` | 화면 머리글 (윗줄 + 제목 + 설명 슬롯) | `title`, `eyebrow` |
| `BasePanel` | 테두리 상자 (폼·카드·지도 칸·평가 기록) | `as`, `title`, `level`, `padding`(md/lg), 슬롯 `subtitle`·`actions` |
| `BaseButton` | 버튼 | `variant`(primary/secondary/ghost/link/icon), `type`(기본 button), `block`, `pressed`(토글) |
| `ToggleGroup` | 하나만 고르는 토글 버튼 묶음 (결과 1/2, 지도 후보) | `v-model`, `options[{value,label}]`, `label` |
| `ChoiceCards` | 카드 모양 라디오 (모임 목적, 예/아니오) | `v-model`, `options[{value,label,hint}]`, `name`, `columns` |
| `FormField` | 라벨 + 입력 칸 | `label`, `for`(입력 id), `hint` |
| `BaseSelect` | 선택 상자. `null`·숫자 값이 그대로 돌아옴 | `v-model`, `options[{value,label}]`, `id`, `placeholder`(값 '') |
| `BaseAlert` | 알림 상자 (error 는 role=alert) | `tone`(error/warning/info/neutral), `title`, 슬롯 `actions` |
| `BaseBadge` | 작은 상태 표시 | `tone`(good/warning/error/accent/neutral) |
| `BaseDisclosure` | 접었다 펴는 부가 정보 | `summary` |
| `CopyField` | 읽기 전용 값 + 복사 버튼 (공유·주최자 링크). 성공·실패를 알리고 실패 시 글자를 선택해 둠 | `value`, `id`, `name`(알림 문구용) |
| `ShareButton` | 카카오톡 공유 버튼. 못 쓰면 휴대폰 공유 창 → 링크 복사로 넘어가고 결과를 알림 | `text`, `url`, `label`, `buttonTitle`, `variant` |

전역 유틸리티 클래스: `.muted`(회색 글씨), `.small`(작은 글씨), `.visually-hidden`(화면에는 숨기고 읽기 프로그램에는 읽힘).

## 규칙

- 버튼은 `<button>` 대신 `BaseButton` 을 쓴다. 지도 경로 목록처럼 모양이 특수한 버튼만 예외로 둔다.
- 부모 컴포넌트의 scoped 스타일에서 `button {}` 같은 태그 선택자를 쓰지 않는다. Vue 는 자식 컴포넌트의 루트 요소에도 부모 scoped 스타일을 붙이므로 `BaseButton` 모양이 바뀐다. 클래스로 좁힌다.
- 색은 `--color-*` 토큰만 쓴다 (라이트·다크 모드가 함께 맞춰짐). 예외: 지도·흐름 그래프의 수단·참여자 색.
