<script setup>
import { RouterLink } from 'vue-router'
import BasePanel from '@/components/base/BasePanel.vue'

const exampleTrips = [
  { origin: '홍대입구', minutes: 23, position: 'west' },
  { origin: '왕십리', minutes: 20, position: 'east' },
  { origin: '사당', minutes: 25, position: 'south' },
]
</script>

<template>
  <section class="home-hero" aria-labelledby="home-title">
    <div class="home-intro">
      <h1 id="home-title">다 같이 가기 편한 <span>약속 장소</span></h1>
      <p class="home-lead">
        각자 출발지를 넣으면 이동시간과 모임 목적을 고려해 만날 동네를 추천해요.
      </p>

      <div class="home-actions">
        <RouterLink to="/prototype" class="start start--primary">
          약속 장소 찾기 <span aria-hidden="true">→</span>
        </RouterLink>
        <RouterLink to="/meetings/new" class="start start--invite">모임 만들고 초대하기</RouterLink>
      </div>

      <p class="home-area">서울·경기·인천 출발지 지원</p>
    </div>

    <BasePanel class="example" as="figure" padding="lg">
      <figcaption>
        <span class="example-caption-desktop">추천 결과 예시 · 저녁 식사</span>
        <span class="example-caption-mobile">추천 예시 · <strong>종각역</strong> · 모두 25분 이내</span>
      </figcaption>
      <div class="example-destination">
        <span class="example-station">종각역</span>
        <span class="example-summary">모두 25분 이내</span>
      </div>
      <div class="example-map">
        <span class="map-water" aria-hidden="true"></span>
        <span v-for="trip in exampleTrips" :key="trip.position" class="map-route"
          :class="'map-route--' + trip.position" aria-hidden="true"></span>
        <span class="map-destination" aria-hidden="true">종각역</span>
        <dl class="example-trips" aria-label="종각역까지 출발지별 예시 이동시간">
          <div v-for="trip in exampleTrips" :key="trip.origin" class="map-origin"
            :class="'map-origin--' + trip.position">
            <dt>{{ trip.origin }}</dt>
            <dd>{{ trip.minutes }}분</dd>
          </div>
        </dl>
      </div>
    </BasePanel>
  </section>
</template>

<style scoped>
.home-hero {
  display: grid;
  grid-template-columns: minmax(0, 1.12fr) minmax(0, 1fr);
  align-items: center;
  gap: clamp(24px, 4vw, 56px);
  padding: clamp(24px, 5vw, 60px);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-accent-bg);
}

.home-intro h1 {
  margin: 0;
  font: 800 clamp(34px, 5vw, 58px)/1.13 var(--font-heading);
  letter-spacing: -0.04em;
}

.home-intro h1 span {
  display: block;
  color: var(--color-accent-text);
}

.home-lead {
  max-width: 31ch;
  margin: var(--space-4) 0 0;
  color: var(--color-text-muted);
  font-size: clamp(16px, 2vw, 18px);
}

.home-actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  margin-top: var(--space-6);
}

.start {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: var(--space-2);
  min-height: 46px;
  padding: 8px 14px;
  border: 1px solid var(--color-border-strong);
  border-radius: var(--radius-sm);
  background: var(--color-surface);
  color: var(--color-text);
  font-weight: 700;
  text-align: center;
  text-decoration: none;
}

.start:hover {
  background: var(--color-hover-bg);
}

.start--primary {
  border-color: transparent;
  background: var(--color-accent);
  color: var(--color-on-accent);
}

.start--primary:hover {
  background: var(--color-accent-hover);
}

.start:focus-visible {
  outline: 2px solid var(--color-accent-text);
  outline-offset: 3px;
}

.home-area {
  margin: var(--space-3) 0 0;
  color: var(--color-text-muted);
  font-size: var(--font-sm);
}

.example {
  margin: 0;
}

.example figcaption {
  color: var(--color-text-muted);
  font-size: var(--font-sm);
  font-weight: 600;
}

.example-caption-mobile {
  display: none;
}

.example-destination {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--space-2);
}

.example-station {
  font: 800 32px/1.2 var(--font-heading);
  letter-spacing: var(--tracking-heading);
}

.example-summary {
  padding: 3px 9px;
  border-radius: var(--radius-sm);
  background: var(--color-accent-bg);
  color: var(--color-accent-text);
  font-size: var(--font-sm);
  font-weight: 700;
}

.example-map {
  position: relative;
  isolation: isolate;
  min-height: 210px;
  overflow: hidden;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background:
    repeating-linear-gradient(28deg, transparent 0 26px, var(--color-surface) 26px 29px),
    repeating-linear-gradient(111deg, transparent 0 20px, var(--color-surface) 20px 23px),
    var(--color-neutral-bg);
}

.map-water,
.map-route {
  position: absolute;
  inset: 0;
}

.map-water {
  background: color-mix(in srgb, var(--color-accent) 24%, var(--color-accent-bg));
  clip-path: polygon(0 74%, 11% 68%, 25% 69%, 42% 76%, 56% 71%, 70% 62%, 85% 60%, 100% 63%,
    100% 73%, 85% 70%, 72% 72%, 59% 81%, 42% 87%, 24% 80%, 12% 78%, 0 86%);
}

.map-route {
  background: var(--color-accent);
}

.map-route--west {
  clip-path: polygon(17% 51%, 33% 51%, 50% 28%, 51% 30%, 34% 53%, 17% 53%);
}

.map-route--east {
  clip-path: polygon(49% 28%, 67% 43%, 83% 43%, 83% 45%, 67% 45%, 49% 30%);
}

.map-route--south {
  clip-path: polygon(49% 28%, 51% 28%, 51% 58%, 58% 70%, 58% 81%, 56% 81%, 56% 71%, 49% 59%);
}

.map-destination,
.map-origin {
  position: absolute;
  transform: translate(-50%, -100%);
  white-space: nowrap;
  border-radius: var(--radius-sm);
  font-size: var(--font-xs);
}

.map-destination {
  top: 29%;
  left: 50%;
  padding: 5px 11px;
  background: var(--color-accent);
  color: var(--color-on-accent);
  font-weight: 800;
}

.map-origin {
  display: grid;
  justify-items: center;
  padding: 4px 7px;
  border: 1px solid var(--color-border-strong);
  background: var(--color-surface);
  box-shadow: var(--shadow-card);
  line-height: 1.3;
}

.map-origin--west { top: 52%; left: 17%; }
.map-origin--east { top: 44%; left: 83%; }
.map-origin--south {
  top: 80%;
  left: 57%;
  transform: translateX(-50%);
}

.example-trips {
  margin: 0;
}

.example-trips dd {
  margin: 0;
  font-weight: 700;
  white-space: nowrap;
}

@media (max-width: 680px) {
  .home-hero {
    grid-template-columns: minmax(0, 1fr);
  }

  .home-actions {
    margin-top: var(--space-4);
  }

  .start--invite {
    min-height: 44px;
    padding-inline: var(--space-1);
    border-color: transparent;
    background: transparent;
    color: var(--color-accent-text);
    font-size: var(--font-sm);
    font-weight: 600;
    text-decoration: underline;
    text-underline-offset: 3px;
  }

  .start--invite:hover {
    background: transparent;
    color: var(--color-text);
  }

  .example {
    gap: var(--space-2);
    padding: var(--space-3);
  }

  .example-caption-desktop,
  .example-destination {
    display: none;
  }

  .example-caption-mobile {
    display: inline;
  }
}
</style>
