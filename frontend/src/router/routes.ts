import type { RouteRecordRaw } from 'vue-router'

export const routes: RouteRecordRaw[] = [
  {
    path: '/feed',
    name: 'feed',
    component: () => import('@/views/Feed.vue'),
    meta: { auth: true, user: true },
  },
  {
    path: '/points',
    name: 'points',
    component: () => import('@/views/Points.vue'),
    meta: { auth: true, user: true },
  },
  { path: '/me', name: 'me', component: () => import('@/views/Profile.vue'), meta: { auth: true } },
  { path: '/profiles/:id', name: 'profile', component: () => import('@/views/Profile.vue') },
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
