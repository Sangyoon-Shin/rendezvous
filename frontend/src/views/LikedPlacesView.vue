<script setup>
import { computed, ref } from 'vue'
import { RouterLink } from 'vue-router'
import BaseButton from '@/components/base/BaseButton.vue'
import PageHeader from '@/components/base/PageHeader.vue'
import RdvIcon from '@/components/app/RdvIcon.vue'
import RdvMascot from '@/components/app/RdvMascot.vue'
import PlaceItem from '@/components/prototype/PlaceItem.vue'
import { favoritePlaces } from '@/components/prototype/placeFavorites'

/**
 * 좋아요한 가게 (12-22 상윤). 하트는 이 브라우저에만 저장되므로 로그인 없이도 보인다.
 * 목록은 화면을 열 때 한 번 읽는다: 하트를 잘못 풀어도 화면을 떠나기 전에는 그 자리에서 다시 누를 수 있게.
 */
const PAGE_SIZE = 6
const places = ref(favoritePlaces())
const page = ref(1)
const pages = computed(() => Math.max(1, Math.ceil(places.value.length / PAGE_SIZE)))
const shown = computed(() => places.value.slice((page.value - 1) * PAGE_SIZE, page.value * PAGE_SIZE))
</script>

<template>
  <PageHeader title="좋아요한 가게" />

  <template v-if="places.length">
    <ul class="list">
      <PlaceItem v-for="p in shown" :key="p.placeId" :place="p" :area="p.area ?? ''" />
    </ul>
    <nav v-if="pages > 1" class="pager" aria-label="쪽 넘기기">
      <BaseButton variant="ghost" class="pager__btn" aria-label="이전 쪽" :disabled="page === 1" @click="page--"><RdvIcon name="chevron-left" :size="18" /></BaseButton>
      <span role="status">{{ page }} / {{ pages }}</span>
      <BaseButton variant="ghost" class="pager__btn" aria-label="다음 쪽" :disabled="page === pages" @click="page++"><RdvIcon name="chevron" :size="18" /></BaseButton>
    </nav>
  </template>
  <div v-else class="empty">
    <RdvMascot mood="idle" :size="72" />
    <p>아직 좋아요한 가게가 없어요</p>
    <RouterLink to="/me/meetings" class="cta">내 모임에서 가게 둘러보기</RouterLink>
  </div>
</template>

<style scoped>
.list { list-style: none; margin: 0; padding: 4px 18px; border: 1px solid var(--color-border); border-radius: var(--radius-lg); background: var(--color-surface); }
.pager { display: flex; align-items: center; justify-content: center; gap: 16px; margin-top: 16px; font-weight: 700; font-variant-numeric: tabular-nums; }
.pager__btn { width: 44px; min-height: 44px; padding: 0; }
.empty { text-align: center; padding: 40px 16px; border-radius: var(--radius-lg); background: var(--color-surface); border: 1px solid var(--color-border); display: grid; gap: 8px; justify-items: center; }
.empty p { margin: 0; font-weight: 600; }
.cta { margin-top: 6px; padding: 10px 18px; border-radius: var(--radius-sm); background: var(--color-accent); color: var(--color-on-accent); font-weight: 700; text-decoration: none; }
</style>
