<template>
  <router-view />
</template>

<script setup>
// App.vue 保持简洁，所有路由逻辑都在路由文件中处理
</script>

<style>
/* 全局样式 */
#app {
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif;
  -webkit-font-smoothing: antialiased;
  -moz-osx-font-smoothing: grayscale;
}

/* 移除默认边距 */
* {
  box-sizing: border-box;
}

/* 平滑滚动，同时尊重系统的减少动态效果设置。 */
html {
  scroll-behavior: smooth;
}

/* 统一键盘焦点样式；不要让悬停动画移动控件或掩盖禁用态。 */
:focus-visible {
  outline: 2px solid #245f9e;
  outline-offset: 3px;
}

.el-button {
  min-height: var(--control-height, 40px);
  border-radius: var(--radius-md, 8px);
  transition: color 0.18s ease, background-color 0.18s ease, border-color 0.18s ease, box-shadow 0.18s ease;
}

.el-input__wrapper, .el-select__wrapper { min-height: var(--control-height, 40px); border-radius: var(--radius-md, 8px); }

@media (max-width: 768px) {
  .el-button, .el-input__wrapper, .el-select__wrapper { min-height: var(--control-height-touch, 44px); }
}

.el-button:hover:not(:disabled) {
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.08);
}

.el-card {
  transition: box-shadow 0.18s ease, border-color 0.18s ease;
}

@media (prefers-reduced-motion: reduce) {
  html { scroll-behavior: auto; }

  *,
  *::before,
  *::after {
    animation-duration: 0.01ms !important;
    animation-iteration-count: 1 !important;
    scroll-behavior: auto !important;
    transition-duration: 0.01ms !important;
  }
}
</style>
