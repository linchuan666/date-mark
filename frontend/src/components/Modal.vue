<script setup>
defineProps({
  size: { type: String, default: '' } // '' | 'wide' | 'lg'
})
defineEmits(['close'])
</script>

<template>
  <Teleport to="body">
    <div class="modal-mask" @mousedown.self="$emit('close')">
      <div class="modal" :class="size">
        <slot />
      </div>
    </div>
  </Teleport>
</template>
