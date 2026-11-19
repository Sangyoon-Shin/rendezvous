<script setup>
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import RouteSketch from './RouteSketch.vue'
import { candidates, concepts, origins } from './scenario.js'
import photo from './ikseon.jpg'

const route = useRoute()
const concept = computed(() => concepts.find(({ id }) => id === route.query.view) ?? concepts[0])
const selected = ref(0)
const person = ref(-1)
const details = ref(null)
const candidate = computed(() => candidates[selected.value])

watch(() => concept.value.id, () => {
  selected.value = 0
  person.value = -1
  details.value = null
})

function pick(i) {
  selected.value = i
}
</script>

<template>
  <div class="preview" :class="'preview--' + concept.id">
    <header class="preview-bar">
      <div class="preview-bar__inner">
        <RouterLink v-slot="{ href, navigate }" to="/design-preview" custom>
          <a class="wordmark" :href="href" @click="navigate">
            <span class="mark" aria-hidden="true"><i></i><i></i><i></i></span> MeetPoint
          </a>
        </RouterLink>
        <nav class="switcher" aria-label="디자인 시안">
          <RouterLink v-for="item in concepts" :key="item.id" v-slot="{ href, navigate }" custom
            :to="{ name: 'design-preview', query: { view: item.id } }">
            <a :href="href" :data-view="item.id" :aria-current="concept.id === item.id ? 'page' : null"
              @click="navigate">{{ item.name }}</a>
          </RouterLink>
        </nav>
        <RouterLink class="existing-link" to="/prototype">기존 화면 <span aria-hidden="true">↗</span></RouterLink>
      </div>
    </header>

    <main class="preview-main">
      <section v-if="concept.id === 'map'" class="map-concept" aria-labelledby="map-title">
        <div class="map-heading">
          <div>
            <p class="eyeline"><span></span> 식사 모임 · 3명</p>
            <h1 id="map-title">{{ concept.title }}</h1>
            <p class="intro">후보를 고르면 세 사람의 이동 경로와 모임에 어울리는 이유가 보여요.</p>
          </div>
          <p class="sample">디자인 시안 · 예시 데이터</p>
        </div>
        <div class="map-board">
          <div class="map-list" aria-label="추천 후보">
            <h2>만남 후보 <span>3곳</span></h2>
            <button v-for="(item, i) in candidates" :key="item.name" :data-candidate="i" type="button"
              class="map-option" :aria-pressed="selected === i" @click="pick(i)">
              <span class="option-index">{{ i + 1 }}</span>
              <span class="option-copy"><strong>{{ item.name }}</strong><small>{{ item.strength }}</small></span>
              <span class="option-time">최대 <b>{{ Math.max(...item.minutes) }}</b>분</span>
            </button>
            <div class="map-reason" aria-live="polite">
              <h3>{{ candidate.name }}에서 만난다면</h3>
              <p>{{ candidate.detail }}</p>
              <strong>{{ candidate.evidence }}</strong>
            </div>
          </div>
          <div class="map-workspace">
            <RouteSketch :selected="selected" :person="person" @pick="pick" />
            <div class="person-strip" aria-label="참여자별 예시 이동정보">
              <button v-for="(origin, i) in origins" :key="origin.name" :data-person="i" type="button"
                :aria-pressed="person === i" @click="person = person === i ? -1 : i">
                <span class="person-dot" :style="{ background: origin.color }"></span>
                <span><strong>{{ origin.name }} · {{ origin.station }}</strong><small>{{ candidate.modes[i] }} · 환승 {{ candidate.transfers[i] }}회</small></span>
                <b>{{ candidate.minutes[i] }}분</b>
              </button>
            </div>
          </div>
        </div>
      </section>

      <section v-else-if="concept.id === 'guide'" class="guide-concept" aria-labelledby="guide-title">
        <div class="guide-hero">
          <div class="guide-heading">
            <p class="eyeline"><span></span> 식사 모임 · 3명</p>
            <h1 id="guide-title">{{ concept.title }}</h1>
            <p class="intro">메뉴를 고르는 재미, 역 앞에서 만나는 편함, 식사 뒤 이어지는 대화. 이번 모임에서 무엇이 더 중요한가요?</p>
            <p class="sample">디자인 시안 · 예시 데이터</p>
          </div>
          <figure class="guide-photo">
            <img :src="photo" alt="한옥과 가게가 이어지는 서울 종로구 익선동 골목">
            <figcaption>서울 익선동 · <a href="https://commons.wikimedia.org/wiki/File:Ikseon-dong_%EC%9D%B5%EC%84%A0%EB%8F%99_October_1_2020_5.jpg">S h y numis</a> · <a href="https://creativecommons.org/licenses/by-sa/4.0/">CC BY-SA 4.0</a></figcaption>
          </figure>
        </div>
        <div class="guide-list">
          <article v-for="(item, i) in candidates" :key="item.name" class="guide-card" :class="{ 'guide-card--open': details === i }">
            <p class="guide-district">{{ item.district }} <span>·</span> {{ item.lines }}</p>
            <h2>{{ item.name }}</h2>
            <h3>{{ item.strength }}</h3>
            <p>{{ item.detail }}</p>
            <div class="guide-meta">
              <strong>최대 {{ Math.max(...item.minutes) }}분</strong>
              <button type="button" :data-candidate="i" :aria-expanded="details === i"
                :aria-controls="'guide-detail-' + i" @click="details = details === i ? null : i">
                {{ details === i ? '상세 닫기' : '선택 근거' }} <span aria-hidden="true">{{ details === i ? '−' : '↗' }}</span>
              </button>
            </div>
            <div v-show="details === i" :id="'guide-detail-' + i" class="guide-expanded">
              <strong>{{ item.evidence }}</strong>
              <p>{{ item.tradeoff }}</p>
              <p>가볼 만한 곳 유형 · {{ item.places.join(' · ') }}</p>
              <p v-for="(origin, index) in origins" :key="origin.name">{{ origin.name }} · {{ item.minutes[index] }}분 · {{ item.modes[index] }}</p>
            </div>
          </article>
        </div>
      </section>

      <section v-else class="compare-concept" aria-labelledby="compare-title">
        <div class="compare-heading">
          <div>
            <p class="eyeline"><span></span> 식사 모임 · 3명</p>
            <h1 id="compare-title">{{ concept.title }}</h1>
            <p class="intro">이곳을 선택하면 무엇이 좋은지, 우리 각자는 얼마나 걸리는지 나란히 비교해 보세요.</p>
          </div>
          <p class="sample">디자인 시안 · 예시 데이터</p>
        </div>
        <div class="compare-grid">
          <article v-for="(item, i) in candidates" :key="item.name" class="compare-card"
            :class="{ 'compare-card--on': selected === i }">
            <p class="compare-district">{{ item.district }} · {{ item.lines }}</p>
            <h2>{{ item.name }}</h2>
            <dl class="compare-facts">
              <div><dt>이곳을 선택하면</dt><dd>{{ item.strength }}</dd></div>
              <div><dt>추천 근거</dt><dd>{{ item.evidence }}</dd></div>
              <div><dt>고려할 점</dt><dd>{{ item.tradeoff }}</dd></div>
            </dl>
            <div class="compare-travel">
              <p>개인별 이동 <strong>최대 {{ Math.max(...item.minutes) }}분</strong></p>
              <ul>
                <li v-for="(origin, index) in origins" :key="origin.name">
                  <span>{{ origin.name }}</span><small>{{ item.modes[index] }}</small><b>{{ item.minutes[index] }}분</b>
                </li>
              </ul>
            </div>
            <button :data-candidate="i" type="button" :aria-pressed="selected === i" @click="pick(i)">
              {{ item.name }} 자세히 <span aria-hidden="true">↗</span>
            </button>
            <p v-if="selected === i" class="compare-inline" aria-live="polite">{{ candidate.detail }} 예시 장소 유형은 {{ candidate.places.join(' · ') }}이에요.</p>
          </article>
        </div>
        <aside class="compare-note" aria-live="polite">
          <strong>{{ candidate.name }}에서 만난다면</strong>
          <span>{{ candidate.detail }} 예시 장소 유형은 {{ candidate.places.join(' · ') }}이에요.</span>
        </aside>
      </section>
    </main>
  </div>
</template>

<style src="./preview.css" scoped></style>
