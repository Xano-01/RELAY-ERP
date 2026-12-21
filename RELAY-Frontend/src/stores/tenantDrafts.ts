import { defineStore } from 'pinia'
import { ref } from 'vue'
import type { Company } from '@/api/tenants'

interface Draft {
  id: string
  data: Company
  updated: string
}
export const useTenantDrafts = defineStore('tenantDrafts', () => {
  // Drafts only live in this login session. Passwords are held separately by the form.
  const drafts = ref<Draft[]>([])
  function remove(id: string) {
    drafts.value = drafts.value.filter((d) => d.id !== id)
  }
  function save(id: string, form: Company) {
    remove(id)
    drafts.value.unshift({ id, data: { ...form }, updated: new Date().toLocaleString('zh-CN') })
  }
  function clear() {
    drafts.value = []
  }
  return { drafts, remove, save, clear }
})
