import type { RouteRecordRaw } from 'vue-router'

export const routes: RouteRecordRaw[] = [
  { path: '/', name: 'home', component: () => import('@/views/Home.vue') },
  { path: '/events/:id', name: 'event-detail', component: () => import('@/views/EventDetail.vue') },
  {
    path: '/orders',
    name: 'orders',
    component: () => import('@/views/Orders.vue'),
    meta: { auth: true, user: true },
  },
  {
    path: '/studio',
    name: 'studio',
    component: () => import('@/views/Studio.vue'),
    meta: { auth: true, organizer: true },
  },
  { path: '/login', name: 'login', component: () => import('@/views/Login.vue') },
  { path: '/:pathMatch(.*)*', redirect: '/' },
]
