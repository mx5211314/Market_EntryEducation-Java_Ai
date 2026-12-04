<template>
  <main class="unavailable">
    <div class="message">
      <span class="eyebrow">模拟引导</span>
      <h1>模拟组合功能暂不可用</h1>
      <p>当前版本尚未接通标的资料、组合诊断和保存服务，因此不会创建组合、读取持仓或计算收益。</p>
      <p>你仍可在知识库中学习产品规则、风险等级与资产配置基础。</p>
      <RouterLink class="link" to="/knowledge">前往知识库 <span aria-hidden="true">→</span></RouterLink>
    </div>
  </main>
</template>

<style scoped>
.unavailable {
  min-height: 58vh;
  display: grid;
  place-items: center;
  padding: 40px 24px;
}
.message {
  width: min(100%, 560px);
  padding: 32px;
  border: 1px solid #e8edf3;
  border-radius: 12px;
  background: #fff;
}
.eyebrow { color: #68788c; font-size: 13px; }
h1 { margin: 12px 0; color: #202b38; font-size: 24px; }
p { color: #596779; line-height: 1.8; }
.link { display: inline-block; margin-top: 12px; color: #2878c7; text-decoration: none; }
.link:hover { text-decoration: underline; }
</style>
