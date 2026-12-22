import { ref } from 'vue'

/** 시작 화면이 떠 있는 동안 true. 가려지면 안 되는 장면(약속 확정 도장)은 false 가 된 뒤에 시작한다 */
export const splashShowing = ref(false)
