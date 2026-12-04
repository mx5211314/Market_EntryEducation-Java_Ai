<template>
  <div class="markdown-body" :class="{ 'color-bg': colorBg }" v-html="safeHtml"></div>
</template>

<script setup>
import { computed } from 'vue'
import { marked } from 'marked'
import DOMPurify from 'dompurify'

const props = defineProps({
  content: { type: String, default: '' },
  colorBg: { type: Boolean, default: false }
})

const safeHtml = computed(() => DOMPurify.sanitize(marked.parse(props.content || '', {
  gfm: true,
  breaks: true
})))
</script>

<style scoped>
.markdown-body {
  color: #364152;
  font-size: 15px;
  line-height: 1.85;
  overflow-wrap: anywhere;
}

.markdown-body.color-bg { color: #fff; }
.markdown-body.color-bg :deep(h1),
.markdown-body.color-bg :deep(h2),
.markdown-body.color-bg :deep(h3),
.markdown-body.color-bg :deep(h4),
.markdown-body.color-bg :deep(strong),
.markdown-body.color-bg :deep(em),
.markdown-body.color-bg :deep(li),
.markdown-body.color-bg :deep(blockquote),
.markdown-body.color-bg :deep(code),
.markdown-body.color-bg :deep(th),
.markdown-body.color-bg :deep(td) { color: inherit; }
.markdown-body.color-bg :deep(a) { color: #fff; text-decoration: underline; }
.markdown-body.color-bg :deep(code),
.markdown-body.color-bg :deep(pre) { background: rgba(255, 255, 255, 0.14); }
.markdown-body.color-bg :deep(blockquote) { border-left-color: rgba(255, 255, 255, 0.7); }
.markdown-body.color-bg :deep(th),
.markdown-body.color-bg :deep(td) { border-color: rgba(255, 255, 255, 0.45); }

.markdown-body :deep(h1),
.markdown-body :deep(h2),
.markdown-body :deep(h3),
.markdown-body :deep(h4) {
  margin: 1.5em 0 0.65em;
  color: #243247;
  line-height: 1.4;
}

.markdown-body :deep(p),
.markdown-body :deep(ul),
.markdown-body :deep(ol),
.markdown-body :deep(blockquote),
.markdown-body :deep(pre) {
  margin: 0.8em 0;
}

.markdown-body :deep(a) {
  color: #3973b9;
}

.markdown-body :deep(blockquote) {
  padding: 0.25em 1em;
  border-left: 3px solid #bfd3e9;
  color: #64748b;
}

.markdown-body :deep(code) {
  padding: 0.12em 0.35em;
  border-radius: 4px;
  background: #f1f4f8;
}

.markdown-body :deep(pre) {
  overflow-x: auto;
  padding: 14px;
  border-radius: 8px;
  background: #f5f7fa;
}

.markdown-body :deep(pre code) {
  padding: 0;
  background: transparent;
}

.markdown-body :deep(table) {
  width: 100%;
  border-collapse: collapse;
}

.markdown-body :deep(th),
.markdown-body :deep(td) {
  padding: 8px 10px;
  border: 1px solid #e5eaf0;
  text-align: left;
}
</style>
