import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import type { Credentials, Identity, MenuGroup } from '@/api/types'
import * as api from '@/api/auth'
import { onIdentityChange } from '@/api/http'
import { menuFor, pageByKey } from '@/router/menu'

export const useAuthStore = defineStore('auth', () => {
  const identity = ref<Identity | null>(null)
  let initialized = false
  let initializing: Promise<void> | null = null
  onIdentityChange((value) => {
    identity.value = value
    initialized = true
  })
  const menus = computed<MenuGroup[]>(() => {
    const user = identity.value
    if (!user) return []
    if (user.menus)
      return user.menus
        .map((group) => ({
          label: group.label,
          icon: group.icon,
          pages: group.pages.flatMap((page) => {
            const registered = pageByKey[page.key]
            return registered && user.menuKeys.includes(page.key)
              ? [{ ...registered, title: page.title, group: group.label, icon: page.icon }]
              : []
          }),
        }))
        .filter((group) => group.pages.length)
    return menuFor(user.scope)
      .map((group) => ({ ...group, pages: group.pages.filter((page) => user.menuKeys.includes(page.key)) }))
      .filter((group) => group.pages.length)
  })
  const home = computed(() => (identity.value?.scope === 'platform' ? 'overview' : 'home'))
  const page = (key: string) =>
    menus.value.flatMap((group) => group.pages).find((p) => p.key === key) || pageByKey[key]
  const canAccess = (key: string) => Boolean(identity.value?.menuKeys.includes(key))
  const can = (permission: string) => Boolean(identity.value?.permissions.includes(permission))
  async function initialize() {
    if (initialized) return
    if (!initializing)
      initializing = api
        .restore()
        .then((value) => {
          identity.value = value
          initialized = true
        })
        .finally(() => {
          initializing = null
        })
    await initializing
  }
  async function signIn(credentials: Credentials) {
    identity.value = await api.login(credentials)
    initialized = true
  }
  async function signOut() {
    identity.value = null
    await api.logout()
  }
  return { identity, menus, home, page, canAccess, can, initialize, signIn, signOut }
})
