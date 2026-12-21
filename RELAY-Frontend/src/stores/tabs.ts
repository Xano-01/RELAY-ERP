import { defineStore } from 'pinia'
import { ref } from 'vue'
export interface Tab {
  key: string
  title: string
  path: string
  pinned?: boolean
}
export const useTabsStore = defineStore('tabs', () => {
  const tabs = ref<Tab[]>([])
  function open(tab: Tab) {
    const existing = tabs.value.find((t) => t.key === tab.key)
    if (existing) Object.assign(existing, tab)
    else tabs.value.push(tab)
  }
  function retain(keys: string[]) {
    tabs.value = tabs.value.filter((tab) => keys.includes(tab.key))
  }
  function close(key: string) {
    tabs.value = tabs.value.filter((t) => t.key !== key || t.pinned)
  }
  function closeOthers(key: string) {
    tabs.value = tabs.value.filter((t) => t.key === key || t.pinned)
  }
  function clear() {
    tabs.value = []
  }
  return { tabs, open, close, closeOthers, clear, retain }
})
