import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'

const simTrade = readFileSync(new URL('../src/views/SimTradeView.vue', import.meta.url), 'utf8')
const assessment = readFileSync(new URL('../src/views/RiskAssessmentView.vue', import.meta.url), 'utf8')
const chartModules = Object.fromEntries(['dashboard', 'diary', 'assessment', 'sim-trade'].map((name) => [
  name, readFileSync(new URL(`../src/utils/charts/${name}.js`, import.meta.url), 'utf8')
]))
const adminArticles = readFileSync(new URL('../src/views/AdminArticleView.vue', import.meta.url), 'utf8')
const chat = readFileSync(new URL('../src/views/ChatView.vue', import.meta.url), 'utf8')
const app = readFileSync(new URL('../src/App.vue', import.meta.url), 'utf8')

test('模拟组合页使用按需注册的 ECharts 入口', () => {
  assert.match(simTrade, /import\s*\{\s*init\s+as\s+initChart\s*\}\s*from\s*['"]@\/utils\/charts\/sim-trade['"]?/)
  assert.doesNotMatch(simTrade, /from\s*['"]echarts['"]?/)
  assert.match(simTrade, /initChart\(chartRef\.value\)/)
  assert.match(chartModules.dashboard, /LineChart, BarChart, PieChart/)
  assert.doesNotMatch(chartModules.dashboard, /RadarChart/)
  assert.match(chartModules.diary, /LineChart/)
  assert.doesNotMatch(chartModules.diary, /RadarChart|BarChart|PieChart/)
  assert.match(chartModules.assessment, /RadarChart/)
  assert.doesNotMatch(chartModules.assessment, /LineChart|BarChart|PieChart/)
  for (const source of Object.values(chartModules)) {
    assert.match(source, /from\s*['"]echarts\/core['"]?/)
    assert.match(source, /CanvasRenderer/)
    assert.match(source, /use\(/)
  }
})

test('文章编辑器仍仅在打开新建或编辑弹窗时加载', () => {
  assert.match(adminArticles, /defineAsyncComponent\(\{[\s\S]*loader:\s*\(\)\s*=>\s*import\(['"]@\/components\/ArticleEditor\.vue['"]\)/)
  assert.match(adminArticles, /loadingComponent:[\s\S]*正在加载文章编辑器/)
  assert.match(adminArticles, /errorComponent:[\s\S]*重试加载/)
  assert.match(adminArticles, /retryArticleEditorLoad = retry/)
})

test('全局交互支持键盘焦点并尊重减少动态效果偏好', () => {
  assert.match(app, /:focus-visible\s*\{[\s\S]*outline:/)
  assert.match(app, /prefers-reduced-motion:\s*reduce/)
  assert.doesNotMatch(app, /\.el-button:hover\s*\{\s*transform:/)
})

test('聊天中的图标操作可由键盘聚焦和激活', () => {
  assert.match(chat, /<button type="button" class="ops-btn" :aria-label=/)
  assert.match(chat, /<button type="button" class="session-title"[\s\S]*:aria-pressed=/)
  assert.match(chat, /<button[\s\S]*class="emotion-chip"[\s\S]*aria-label="查看本轮对话分析"/)
  assert.match(chat, /\.ops-btn:focus-visible|&:focus-visible\s*\{[^}]*outline:/)
})

test('风险测评仅在结果页雷达图即将显示时加载 ECharts 模块', () => {
  assert.doesNotMatch(assessment, /import\s+\*\s+as\s+echarts\s+from\s+['"]@\/utils\/charts\/assessment['"]?/)
  assert.match(assessment, /const renderRadar\s*=\s*async\s*\(\)\s*=>/)
  assert.match(assessment, /await import\(['"]@\/utils\/charts\/assessment['"]\)/)
  assert.match(assessment, /requestId !== radarRenderRequest \|\| stage\.value !== ['"]result['"] \|\| !radarRef\.value/)
  assert.match(assessment, /const disposeRadar\s*=\s*\(\)\s*=>\s*\{[\s\S]*radarRenderRequest\+\+/)
})
