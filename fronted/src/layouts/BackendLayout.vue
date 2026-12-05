<template>
  <div class="backend-layout">
    <el-container>
      <el-aside width="210px">
        <div class="logo">
          <el-icon size="22"><Monitor /></el-icon>
          <span>管理后台</span>
        </div>
        <el-menu
          :default-active="$route.path"
          :router="true"
          class="sidebar-menu"
        >
          <el-menu-item index="/admin/dashboard">
            <el-icon><DataLine /></el-icon>
            <span>数据看板</span>
          </el-menu-item>
          <el-menu-item index="/admin/users">
            <el-icon><User /></el-icon>
            <span>用户管理</span>
          </el-menu-item>
          <el-menu-item index="/admin/articles">
            <el-icon><Document /></el-icon>
            <span>文章管理</span>
          </el-menu-item>
          <el-menu-item index="/admin/content-audit">
            <el-icon><ChatDotRound /></el-icon>
            <span>内容审核</span>
          </el-menu-item>
        </el-menu>
        <div class="aside-foot" @click="router.push('/')">
          <el-icon><Back /></el-icon>
          <span>返回前台</span>
        </div>
      </el-aside>

      <el-container>
        <el-header height="60px">
          <div class="header-content">
            <button type="button" class="admin-menu-toggle" aria-label="打开后台导航"
              :aria-expanded="mobileMenuOpen" aria-controls="admin-mobile-navigation" @click="mobileMenuOpen = true">
              <el-icon :size="22"><svg viewBox="0 0 24 24" fill="none" aria-hidden="true"><path d="M4 6h16M4 12h16M4 18h16" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" /></svg></el-icon>
            </button>
            <div class="header-title">
              {{ route.meta.title || '管理后台' }}
              <span class="header-sub">{{ subtitle }}</span>
            </div>
            <div class="user-actions">
              <el-dropdown @command="handleCommand">
                <button type="button" class="user-info" aria-label="打开后台账户菜单">
                  <el-avatar :size="30">{{ nickname.slice(0, 1) }}</el-avatar>
                  <span class="nickname">{{ nickname }}</span>
                  <el-icon size="12"><ArrowDown /></el-icon>
                </button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item command="front">返回前台</el-dropdown-item>
                    <el-dropdown-item divided command="logout">退出登录</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </div>
          </div>
        </el-header>

        <el-main>
          <router-view />
        </el-main>
      </el-container>
    </el-container>
    <el-drawer v-model="mobileMenuOpen" title="后台导航" size="min(280px, 90vw)" direction="ltr" append-to-body>
      <nav id="admin-mobile-navigation" class="admin-mobile-navigation" aria-label="后台主导航">
        <router-link v-for="item in adminNavigation" :key="item.path" :to="item.path"
          :aria-current="route.path === item.path ? 'page' : undefined" @click="mobileMenuOpen = false">{{ item.label }}</router-link>
        <router-link to="/" @click="mobileMenuOpen = false">返回前台</router-link>
      </nav>
    </el-drawer>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { Monitor, DataLine, User, Document, Back, ArrowDown, ChatDotRound, Briefcase } from '@element-plus/icons-vue'

const router = useRouter()
const route = useRoute()
const nickname = ref('管理员')
const mobileMenuOpen = ref(false)
const adminNavigation = [
  { path: '/admin/dashboard', label: '数据看板' },
  { path: '/admin/users', label: '用户管理' },
  { path: '/admin/articles', label: '文章管理' },
  { path: '/admin/content-audit', label: '内容审核' }
]
watch(() => route.path, () => { mobileMenuOpen.value = false })

const SUBTITLES = {
  '/admin/dashboard': '平台整体运营数据',
  '/admin/users': '账号、角色与状态维护',
  '/admin/articles': '知识库内容的创建与上下架',
  '/admin/content-audit': '投资日记与问答记录的人工审核'
}
const subtitle = computed(() => SUBTITLES[route.path] || '')

onMounted(() => {
  const userInfo = sessionStorage.getItem('userInfo')
  if (userInfo) {
    const user = JSON.parse(userInfo)
    nickname.value = user.nickname || user.username || '管理员'
  }
})

const handleCommand = (command) => {
  switch (command) {
    case 'front':
      router.push('/')
      break
    case 'logout':
      ElMessageBox.confirm('确定要退出登录吗？', '提示', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }).then(() => {
        sessionStorage.clear()
        router.push('/auth/login')
      })
      break
  }
}
</script>

<style scoped lang="scss">
$brand: #409eff;
$green: #67c23a;

.backend-layout {
  .el-container {
    height: 100vh;
    height: 100dvh;
    min-width: 0;
    min-height: 0;
  }

  .el-aside {
    position: relative;
    background: linear-gradient(180deg, #071b34, #04101f);
    color: #fff;
    display: flex;
    flex-direction: column;

    .logo {
      display: flex;
      align-items: center;
      gap: 10px;
      padding: 0 20px;
      height: 60px;
      font-size: 17px;
      font-weight: 700;
      letter-spacing: 0.5px;
      color: #fff;
      border-bottom: 1px solid rgba(255, 255, 255, 0.08);

      .el-icon {
        color: $brand;
      }
    }

    .sidebar-menu {
      flex: 1;
      border: none;
      background-color: transparent;
      padding: 14px 10px;

      .el-menu-item {
        height: 46px;
        margin-bottom: 6px;
        border-radius: 10px;
        color: rgba(255, 255, 255, 0.7);
        transition: all 0.3s cubic-bezier(0.22, 1, 0.36, 1);

        &:hover {
          color: #fff;
          background-color: rgba(64, 158, 255, 0.14);
        }

        &.is-active {
          color: #fff;
          font-weight: 600;
          background: linear-gradient(94deg, rgba(64, 158, 255, 0.9), rgba(103, 194, 58, 0.55));
          box-shadow: 0 6px 16px rgba(64, 158, 255, 0.28);
        }
      }
    }

    // 管理员经常要回前台核对改动效果，钉在侧栏底部比藏在下拉里顺手
    .aside-foot {
      display: flex;
      align-items: center;
      gap: 8px;
      padding: 14px 22px;
      font-size: 13px;
      cursor: pointer;
      color: rgba(255, 255, 255, 0.55);
      border-top: 1px solid rgba(255, 255, 255, 0.08);
      transition: color 0.3s;

      &:hover {
        color: #fff;
      }
    }
  }

  .el-header {
    background-color: #fff;
    border-bottom: 1px solid #e9edf2;
    padding: 0;

    .header-content {
      display: flex;
      align-items: center;
      justify-content: space-between;
      height: 100%;
      padding: 0 24px;

      .header-title {
        display: flex;
        align-items: baseline;
        gap: 10px;
        font-size: 17px;
        font-weight: 600;
        color: #1f2329;

        .header-sub {
          font-size: 12.5px;
          font-weight: 400;
          color: #a8adb7;
        }
      }

      .user-actions {
        .user-info {
          border: 0;
          background: transparent;
          font: inherit;
          display: flex;
          align-items: center;
          gap: 8px;
          cursor: pointer;
          padding: 5px 10px;
          border-radius: 20px;
          transition: background-color 0.3s;

          &:hover {
            background-color: rgba(64, 158, 255, 0.08);
          }
          &:focus-visible { outline: 2px solid #245f9e; outline-offset: 2px; }

          :deep(.el-avatar) {
            background: linear-gradient(135deg, $brand, $green);
            font-size: 13px;
          }

          .nickname {
            font-size: 13.5px;
            color: #606266;
          }

          .el-icon {
            color: #b6bac1;
          }
        }
      }
    }
  }

  .el-main {
    min-width: 0;
    min-height: 0;
    background-color: #f4f6fa;
    padding: 22px 24px 32px;
  }
}
.admin-menu-toggle { display: none; }
.admin-mobile-navigation {
  display: flex; flex-direction: column; gap: 6px;
  a { display: flex; align-items: center; min-height: 44px; padding: 0 14px; border-radius: 8px; color: #303133; font-size: 14px; }
  a[aria-current="page"] { background: #edf3fa; color: #246bb2; font-weight: 600; }
  a:focus-visible { outline: 2px solid #245f9e; outline-offset: 2px; }
}
@media (max-width: 900px) {
  .backend-layout {
    .el-aside { display: none; }
    .el-header .header-content {
      padding: 0 12px; gap: 10px;
      .header-title { flex: 1; min-width: 0; font-size: 16px; white-space: nowrap; }
      .header-sub, .user-actions .user-info .nickname { display: none; }
      .user-actions { flex-shrink: 0; }
    }
    .el-main { padding: 16px 14px 24px; }
  }
  .admin-menu-toggle { display: inline-flex; align-items: center; justify-content: center; width: 44px; height: 44px; border: 0; border-radius: 8px; background: #edf3fa; color: #246bb2; flex-shrink: 0; cursor: pointer; }
  .admin-menu-toggle:focus-visible { outline: 2px solid #245f9e; outline-offset: 2px; }
}
</style>
