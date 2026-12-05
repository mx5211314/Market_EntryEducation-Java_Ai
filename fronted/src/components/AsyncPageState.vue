<template>
  <section class="async-page-state" :class="['is-' + type, { 'is-compact': compact }]" :role="type === 'error' ? 'alert' : 'status'" :aria-busy="type === 'loading' || loading" aria-live="polite">
    <span class="state-icon" aria-hidden="true">{{ icon }}</span>
    <h2>{{ title }}</h2>
    <p v-if="description">{{ description }}</p>
    <div v-if="actionLabel || secondaryLabel || $slots.actions" class="state-actions">
      <slot name="actions">
        <button v-if="actionLabel" type="button" class="state-primary" :disabled="loading" @click="$emit('action')">
          {{ loading ? '正在加载…' : actionLabel }}
        </button>
        <button v-if="secondaryLabel" type="button" class="state-secondary" @click="$emit('secondary')">{{ secondaryLabel }}</button>
      </slot>
    </div>
  </section>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  type: { type: String, default: 'empty', validator: value => ['loading', 'error', 'empty'].includes(value) },
  title: { type: String, required: true },
  description: { type: String, default: '' },
  actionLabel: { type: String, default: '' },
  secondaryLabel: { type: String, default: '' },
  compact: { type: Boolean, default: false },
  loading: { type: Boolean, default: false }
})
defineEmits(['action', 'secondary'])
const icon = computed(() => ({ loading: '…', error: '!', empty: '—' }[props.type]))
</script>

<style scoped>
.async-page-state {
  display: grid;
  justify-items: center;
  gap: 10px;
  width: 100%;
  min-height: 190px;
  padding: 28px 20px;
  border: 1px solid var(--surface-border, #dfe6ed);
  border-radius: var(--radius-card, 16px);
  background: var(--surface-raised, #fff);
  color: var(--text-primary, #303133);
  text-align: center;
}
.state-icon { display: grid; place-items: center; width: 40px; height: 40px; border-radius: 50%; background: var(--surface-muted, #f1f5f9); color: var(--primary-color, #337ecc); font-size: 20px; font-weight: 700; }
.is-loading .state-icon { animation: state-pulse 1.2s ease-in-out infinite; }
.is-error .state-icon { color: #a33b34; background: #fff1ef; }
.async-page-state h2 { margin: 0; font-size: 16px; line-height: 1.5; }
.async-page-state p { max-width: 520px; margin: 0; color: var(--text-secondary, #606266); font-size: 14px; line-height: 1.7; }
.state-actions { display: flex; justify-content: center; flex-wrap: wrap; gap: 10px; margin-top: 4px; }
.state-actions button { min-height: 40px; padding: 0 16px; border: 1px solid var(--surface-border, #dfe6ed); border-radius: var(--radius-md, 8px); background: #fff; color: var(--text-primary, #303133); font: inherit; cursor: pointer; }
.state-actions .state-primary { border-color: var(--primary-color, #337ecc); background: var(--primary-color, #337ecc); color: #fff; }
.state-actions button:disabled { opacity: .65; cursor: wait; }
.state-actions button:focus-visible { outline: 2px solid var(--focus-ring, #245f9e); outline-offset: 3px; }
.is-compact { min-height: 0; padding: 16px; gap: 8px; }
.is-compact .state-icon { display: none; }
.is-compact h2 { font-size: 14px; }
.is-compact p { font-size: 13px; }
@media (pointer: coarse) { .state-actions button { min-height: var(--control-height-touch, 44px); } }
@keyframes state-pulse { 50% { opacity: .48; transform: scale(.94); } }
@media (prefers-reduced-motion: reduce) { .is-loading .state-icon { animation: none; } }
</style>
