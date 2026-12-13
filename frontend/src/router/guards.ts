import type { Router } from 'vue-router'
import { pinia } from '@/stores'
import { useUserStore } from '@/stores/modules/user'

export function setupRouterGuards(router: Router): void {
  router.beforeEach(async (to) => {
    const store = useUserStore(pinia)
    await store.initialize()
    if (to.meta.auth && !store.token) {
      return { name: 'login', query: { redirect: to.fullPath } }
    }
    if (to.meta.organizer && !store.isOrganizer) return { name: 'home' }
    if (to.meta.user && store.isOrganizer) return { name: 'studio' }
  })
}
