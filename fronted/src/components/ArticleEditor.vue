<template>
  <div class="editor-wrapper">
    <Toolbar :editor="editorRef" :defaultConfig="toolbarConfig" mode="default" />
    <Editor
      :modelValue="modelValue"
      :defaultConfig="editorConfig"
      style="height: 320px; overflow-y: hidden"
      mode="default"
      @update:modelValue="handleContentChange"
      @onCreated="handleCreated" />
  </div>
</template>

<script setup>
import { shallowRef, onBeforeUnmount, watch } from 'vue'
import { Editor, Toolbar } from '@wangeditor/editor-for-vue'
import '@wangeditor/editor/dist/css/style.css'

const props = defineProps({
  modelValue: { type: String, default: '' },
  disabled: { type: Boolean, default: false }
})
const emit = defineEmits(['update:modelValue'])
const editorRef = shallowRef()
const toolbarConfig = { excludeKeys: ['group-video', 'fullScreen'] }
const editorConfig = {
  placeholder: '请输入文章内容...',
  MENU_CONF: {
    uploadImage: {
      server: '/api/upload',
      fieldName: 'file',
      maxFileSize: 5 * 1024 * 1024,
      headers: { Authorization: 'Bearer ' + (sessionStorage.getItem('token') || '') },
      allowedFileTypes: ['image/*'],
    },
  },
}
const syncDisabled = () => {
  if (!editorRef.value) return
  if (props.disabled) editorRef.value.disable()
  else editorRef.value.enable()
}
const handleCreated = editor => {
  editorRef.value = editor
  syncDisabled()
}
const handleContentChange = content => {
  if (!props.disabled) emit('update:modelValue', content)
}
watch(() => props.disabled, syncDisabled, { flush: 'sync' })

// 实例与弹窗内容一起卸载；再次打开会创建新实例。
onBeforeUnmount(() => {
  editorRef.value?.destroy()
  editorRef.value = null
})
</script>

<style scoped lang="scss">
.editor-wrapper {
  width: 100%;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  z-index: 0;

  :deep(.w-e-toolbar) {
    border-bottom: 1px solid #e4e7ed;
  }
}
</style>
