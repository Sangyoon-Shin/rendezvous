import { ref } from 'vue'

/** 시작 화면이 떠 있는 동안 true. 가려지면 안 되는 장면(약속 확정 도장)은 false 가 된 뒤에 시작한다 */
export const splashShowing = ref(false)

/**
 * 모임 화면에서 첫 방문 사용법 안내를 띄워도 되는지. 모임을 읽어 확정 전인 것을 안 뒤에만 true.
 * 확정된 약속 링크로 처음 온 사람은 도장 장면이 먼저라, 안내는 다른 화면으로 갔을 때 뜬다.
 */
export const tourAllowedOnMeeting = ref(false)
