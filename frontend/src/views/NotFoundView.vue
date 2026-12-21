<script setup>
import { RouterLink } from 'vue-router'
import PageHeader from '@/components/base/PageHeader.vue'
</script>

<template>
  <PageHeader title="페이지를 찾을 수 없어요">
    <p>주소가 바뀌었거나 아직 없는 화면이에요.</p>
    <p><RouterLink to="/">처음 화면으로</RouterLink></p>
  </PageHeader>
</template>
