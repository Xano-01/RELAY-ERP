import type { Directive } from 'vue'
import { useAuthStore } from '@/stores/auth'
export const permission: Directive<HTMLElement, string> = {
  mounted(el, binding) {
    el.hidden = !useAuthStore().can(binding.value)
  },
  updated(el, binding) {
    el.hidden = !useAuthStore().can(binding.value)
  },
}
