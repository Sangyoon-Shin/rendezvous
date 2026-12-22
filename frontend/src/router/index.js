import { createRouter, createWebHistory } from 'vue-router'
import DefaultLayout from '@/layouts/DefaultLayout.vue'

// 기능 화면(모임 생성, 참여, 추천 결과)은 각 단계에서 이 레이아웃의 children 으로 추가한다.
const routes = [
  {
    path: '/',
    component: DefaultLayout,
    children: [
      {
        path: '',
        name: 'home',
        component: () => import('@/views/HomeView.vue'),
        meta: { title: '' },
      },
      {
        path: 'prototype',
        name: 'prototype',
        component: () => import('@/views/PrototypeView.vue'),
        meta: { title: '빠른 추천' },
      },
      {
        path: 'status',
        name: 'status',
        component: () => import('@/views/StatusView.vue'),
        meta: { title: '시스템 상태' },
      },
      {
        path: 'evaluation',
        name: 'evaluation',
        component: () => import('@/views/EvaluationSummaryView.vue'),
        meta: { title: '모임 평가 집계' },
      },
      {
        path: 'guide',
        name: 'guide',
        component: () => import('@/views/GuideView.vue'),
        meta: { title: '사용법' },
      },
      {
        path: 'meetings/new',
        name: 'meeting-create',
        component: () => import('@/views/MeetingCreateView.vue'),
        meta: { title: '모임 만들기' },
      },
      {
        path: 'm/:shareToken',
        name: 'meeting',
        component: () => import('@/views/MeetingView.vue'),
        meta: { title: '모임' },
      },
      // 회원 화면 (001-member US4 · US5 · US6). 비로그인이면 각 화면이 로그인 안내를 보여 준다
      {
        path: 'me',
        name: 'my-account',
        component: () => import('@/views/MyAccountView.vue'),
        meta: { title: '내 정보' },
      },
      {
        path: 'me/meetings',
        name: 'my-meetings',
        component: () => import('@/views/MyMeetingsView.vue'),
        meta: { title: '내 모임' },
      },
      {
        path: 'dev/login',
        name: 'dev-login',
        component: () => import('@/views/DevLoginView.vue'),
        meta: { title: '개발용 로그인' },
      },
      {
        path: 'me/friends',
        name: 'my-friends',
        component: () => import('@/views/FriendsView.vue'),
        meta: { title: '친구' },
      },
      {
        path: 'me/friends/:code',
        name: 'my-friend',
        component: () => import('@/views/FriendView.vue'),
        meta: { title: '친구' },
      },
      {
        path: 'me/places',
        name: 'my-places',
        component: () => import('@/views/MyPlacesView.vue'),
        meta: { title: '내 장소' },
      },
      {
        path: 'me/likes',
        name: 'my-likes',
        component: () => import('@/views/LikedPlacesView.vue'),
        meta: { title: '좋아요한 가게' },
      },
      {
        path: ':pathMatch(.*)*',
        name: 'not-found',
        component: () => import('@/views/NotFoundView.vue'),
        meta: { title: '페이지를 찾을 수 없어요' },
      },
    ],
  },
]

// 콘셉트 비교는 Vite 개발 서버에서만 제공한다.
if (import.meta.env.DEV) {
  routes.unshift({
    path: '/design-preview',
    name: 'design-preview',
    component: () => import('@/design-preview/DesignPreview.vue'),
    meta: { title: '디자인 시안' },
  })
}

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
  // 다른 화면으로 가면 맨 위부터 (뒤로 가기는 보던 자리로). 같은 화면 안 쿼리만 바뀔 때는 그대로 둔다
  scrollBehavior(to, from, saved) {
    if (saved) return saved
    if (to.path === from.path) return false
    return { top: 0 }
  },
})

router.afterEach((to) => {
  document.title = to.meta.title ? `${to.meta.title} | 랑데부` : '랑데부 | 모두에게 공평한 약속 장소'
})

export default router
