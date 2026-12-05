<template>
  <div class="frontend-layout">
    <el-container>
      <el-header height="60px">
        <div class="header-content">
          <router-link to="/" class="logo" aria-label="入市学习助手首页">
            <el-icon size="24" color="var(--primary-color)"><Monitor /></el-icon>
            <span>入市学习助手</span>
          </router-link>
          <el-menu
            mode="horizontal"
            :router="true"
            :default-active="$route.path"
            class="nav-menu"
          >
            <el-menu-item index="/">首页</el-menu-item>
            <el-menu-item index="/knowledge">知识库</el-menu-item>
            <el-menu-item index="/chat">智能问答</el-menu-item>
            <el-menu-item index="/assessment">
              风险测评
              <!-- 风险测评结果过期或缺失时提示用户更新 -->
              <span
                class="need-dot"
                v-if="isLoggedIn && suitability.needsAssessment"
                :title="suitability.expired ? '风险测评已过期，建议重新测评' : '还没有完成风险测评'"></span>
            </el-menu-item>
            <el-menu-item index="/diary">投资日记</el-menu-item>
          </el-menu>
          <div class="user-actions" v-if="isLoggedIn">
            <el-dropdown @command="handleCommand">
              <button type="button" class="user-info" aria-label="打开账户菜单">
                <el-avatar :size="32">{{ nickname }}</el-avatar>
                <span class="nickname">{{ nickname }}</span>
              </button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="profile">个人中心</el-dropdown-item>
                  <el-dropdown-item command="favorites">我的收藏</el-dropdown-item>
                  <el-dropdown-item divided command="logout">退出登录</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </div>
          <router-link v-else to="/auth/login" class="login-link">登录</router-link>
          <button type="button" class="mobile-menu-toggle" aria-label="打开导航菜单"
            :aria-expanded="mobileMenuOpen" aria-controls="mobile-navigation" @click="mobileMenuOpen = true">
            <el-icon :size="22"><svg viewBox="0 0 24 24" fill="none" aria-hidden="true"><path d="M4 6h16M4 12h16M4 18h16" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" /></svg></el-icon>
          </button>
        </div>
      </el-header>
      <el-drawer v-model="mobileMenuOpen" title="导航菜单" size="min(300px, 90vw)" append-to-body>
        <nav id="mobile-navigation" class="mobile-navigation" aria-label="主导航">
          <router-link v-for="item in navigation" :key="item.path" :to="item.path"
            :aria-current="route.path === item.path ? 'page' : undefined" @click="mobileMenuOpen = false">
            {{ item.label }}
            <span v-if="item.path === '/assessment' && isLoggedIn && suitability.needsAssessment" class="assessment-note">待更新</span>
          </router-link>
          <template v-if="isLoggedIn">
            <router-link to="/profile" @click="mobileMenuOpen = false">个人中心</router-link>
            <router-link to="/favorites" @click="mobileMenuOpen = false">我的收藏</router-link>
            <button type="button" @click="mobileMenuOpen = false; handleCommand('logout')">退出登录</button>
          </template>
          <router-link v-else to="/auth/login" @click="mobileMenuOpen = false">登录 / 注册</router-link>
        </nav>
      </el-drawer>

      <el-main :class="{ 'no-pad': isFullBleed }">
        <router-view />
      </el-main>
    </el-container>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onBeforeUnmount, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { Monitor } from '@element-plus/icons-vue'
import { useSuitabilityStore } from '@/stores/suitability'

const router = useRouter()
const route = useRoute()
const suitability = useSuitabilityStore()
const nickname = ref('用户')
const mobileMenuOpen = ref(false)
const navigation = [
  { path: '/', label: '首页' },
  { path: '/knowledge', label: '知识库' },
  { path: '/chat', label: '智能问答' },
  { path: '/assessment', label: '风险测评' },
  { path: '/diary', label: '投资日记' }
]

// 这几个页面自己控制内边距和背景，el-main 再套一层灰底会显得没铺满浏览器
const isFullBleed = computed(() =>
  ['/', '/chat', '/assessment', '/diary'].includes(route.path) || route.path.startsWith('/knowledge')
)

const isLoggedIn = ref(false)

const updateUserInfo = () => {
  const token = sessionStorage.getItem('token')
  const userInfo = sessionStorage.getItem('userInfo')

  if (token && userInfo) {
    isLoggedIn.value = true
    const user = JSON.parse(userInfo)
    nickname.value = user.nickname || user.username || '用户'
    suitability.load()
  } else {
    isLoggedIn.value = false
    nickname.value = '用户'
    suitability.reset()
  }
}

watch(() => sessionStorage.getItem('token'), (newToken) => {
  updateUserInfo()
})

onMounted(() => {
  updateUserInfo()
  window.addEventListener('profile-updated', updateUserInfo)
})
onBeforeUnmount(() => { window.removeEventListener('profile-updated', updateUserInfo) })

watch(() => route.path, (newPath) => {
  mobileMenuOpen.value = false
  updateUserInfo()
})

const handleCommand = (command) => {
  switch (command) {
    case 'profile':
      router.push('/profile')
      break
    case 'favorites':
      router.push('/favorites')
      break
    case 'logout':
      ElMessageBox.confirm('确定要退出登录吗？', '提示', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }).then(() => {
        sessionStorage.clear()
        updateUserInfo()
        router.push('/auth/login')
      }).catch(() => {})
      break
  }
}
</script>

<style scoped lang="scss">
.frontend-layout {
  --el-color-primary: #337ecc;
  --el-color-primary-light-3: #70a5da;
  --el-color-primary-light-5: #99bee5;
  --el-color-primary-light-7: #c2d8ee;
  --el-color-primary-light-8: #d6e4f2;
  --el-color-primary-light-9: #edf3fa;
  --el-color-primary-dark-2: #246bb2;
  .el-container {
    height: 100vh;
    height: 100dvh;
    min-width: 0;
  }

  .el-header {
    background-color: #fff;
    border-bottom: 1px solid var(--border-light);
    box-shadow: 0 1px 4px rgba(0, 21, 41, 0.08);
    padding: 0 !important;
    height: 60px !important;
    position: relative;
    z-index: 10;

    .header-content {
      display: flex;
      align-items: center;
      height: 100%;
      max-width: 1200px;
      margin: 0 auto;
      padding: 0 20px;
      box-sizing: border-box;

      .logo {
        display: flex;
        align-items: center;
        gap: 10px;
        font-size: 20px;
        font-weight: bold;
        color: var(--primary-color);
        white-space: nowrap;
      }

      .nav-menu {
        justify-content: center;
        border-bottom: none;
        flex: 1;
        min-width: 0;

        .need-dot {
          width: 6px;
          height: 6px;
          margin-left: 5px;
          border-radius: 50%;
          background: #f56c6c;
          align-self: flex-start;
          margin-top: 18px;
        }
      }

      .user-actions {
        display: flex;
        align-items: center;
        min-width: 120px;

        :deep(.el-dropdown) {
          display: flex;
          align-items: center;
          height: 100%;
        }

        .user-info {
          display: flex;
          align-items: center;
          gap: 8px;
          cursor: pointer;
          padding: 0 8px;
          border: 0;
          background: transparent;

          .nickname {
            font-size: 14px;
            color: #606266;
            max-width: 120px;
            overflow: hidden;
            text-overflow: ellipsis;
            white-space: nowrap;
          }
        }
      }
    }
  }

  .el-main {
    min-width: 0;
    min-height: 0;
    padding: 24px;
    background: #f5f7fa;

    &.no-pad {
      padding: 0;
      background: transparent;
    }
  }
}

.login-link { color: #337ecc; font-size: 14px; padding: 10px 12px; flex-shrink: 0; }
.mobile-menu-toggle { display: none; }
.mobile-navigation {
  display: flex;
  flex-direction: column;
  gap: 6px;
  a, button {
    display: flex; align-items: center; justify-content: space-between;
    min-height: 44px; padding: 0 14px; border: 0; border-radius: 8px;
    background: transparent; color: #303133; text-align: left; font: inherit; cursor: pointer;
  }
  a[aria-current="page"] { background: #ecf5ff; color: #337ecc; font-weight: 600; }
  .assessment-note { font-size: 12px; color: #a65f08; }
}
@media (max-width: 900px) {
  .frontend-layout .el-header .header-content {
    padding: 0 16px; gap: 8px;
    .logo { font-size: 17px; gap: 8px; margin-right: auto; min-width: 0; }
    .nav-menu, .user-actions { display: none; }
  }
  .mobile-menu-toggle {
    display: inline-flex; align-items: center; justify-content: center;
    width: 44px; height: 44px; flex-shrink: 0;
    border: 0; border-radius: 8px; background: transparent; color: #303133; cursor: pointer;
  }
  .frontend-layout .el-main:not(.no-pad) { padding: 12px; }
}
</style>
