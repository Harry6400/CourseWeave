<script setup lang="ts">
const active = defineModel<string>({ required: true })
defineProps<{ items: string[]; label: string }>()
</script>

<template>
  <div class="workspace">
    <div class="top">
      <el-radio-group v-model="active" class="switch" :aria-label="label">
        <el-radio-button v-for="name in items" :key="name" :value="name">{{ name }}</el-radio-button>
      </el-radio-group>
      <div v-if="$slots.actions" class="actions"><slot name="actions"/></div>
    </div>
    <slot />
  </div>
</template>

<style scoped>
.workspace{container-type:inline-size;min-width:0;width:100%;color:var(--ink);font-size:14px;line-height:1.65;overflow-wrap:anywhere;--accent:var(--blue);--rule:#dce7fc;--mint:var(--soft)}
.top,.actions,.switch{display:flex;flex-wrap:wrap;align-items:center;gap:8px;min-width:0}
.top{justify-content:space-between;margin:0 0 16px;gap:12px}
.switch{gap:4px;max-width:100%}
.switch :deep(.el-radio-button__inner){border:0!important;box-shadow:none!important;color:#394968;border-radius:9px!important;font-size:14px;font-weight:500;line-height:20px;padding:8px 13px}
.switch :deep(.el-radio-button__inner:hover){background:var(--soft);color:var(--accent)}
.switch :deep(.el-radio-button.is-active .el-radio-button__inner){background:var(--mint);color:var(--blue-dark);font-weight:650}
.switch :deep(.el-radio-button:focus-within .el-radio-button__inner){outline:2px solid var(--accent);outline-offset:1px}
.workspace :deep(.tools){gap:8px 12px}
.workspace :deep(.tools > *),.workspace :deep(.spread > *),.workspace :deep(.actions > *){min-width:0;max-width:100%}
.workspace :deep(.el-button+.el-button){margin-left:0}
.workspace :deep(.el-button.is-link.el-button--primary){background:transparent;color:var(--blue);border:0}
.workspace :deep(.el-form-item){margin-bottom:0}
.workspace :deep(h2){font-size:18px;line-height:1.45;margin:0}
.workspace :deep(h3){font-size:17px;line-height:1.45;margin:0}
.workspace :deep(p){margin:4px 0;line-height:1.65;color:var(--muted);font-size:14px}
.workspace :deep(small){font-size:13px;line-height:1.6;color:var(--muted)}
.workspace :deep(.lead){margin-bottom:18px}
.workspace :deep(.duo),.workspace :deep(.fields){display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:12px}
.workspace :deep(.duo){grid-template-columns:minmax(0,1.12fr) minmax(0,1fr);gap:clamp(20px,3cqw,40px)}
.workspace :deep(.duo>*){min-width:0}
.workspace :deep(.duo>:last-child){padding-left:clamp(20px,3cqw,40px);border-left:1px solid var(--rule)}
.workspace :deep(.flow){display:flex;flex-direction:column;align-items:stretch;gap:14px;min-width:0}
.workspace :deep(.field){display:flex;flex-direction:column;gap:6px;font-size:14px;line-height:1.55;min-width:0;color:#394968}
.workspace :deep(.field .el-input-number),.workspace :deep(.field .el-date-editor){width:100%}
.workspace :deep(.section-rule){padding-top:18px;margin-top:20px;border-top:1px solid var(--rule)}
.workspace :deep(.spread){display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:8px 16px}
.workspace :deep(.blank){padding:20px;border-left:3px solid #b8ccf5;border-radius:0 12px 12px 0;background:var(--wash);color:var(--muted)}
.workspace :deep(.guide){padding:12px 16px;background:var(--mint);color:var(--blue);border-radius:12px;line-height:1.7}
.workspace :deep(.caution){padding:12px 16px;background:#fff6e6;color:#80500c;border-radius:12px}
.workspace :deep(.guide p),.workspace :deep(.caution p){font-size:14px;color:inherit}
.workspace :deep(.hold){color:#8a530e;font-size:13px}
.workspace :deep(.soft){font-size:13px;color:var(--muted)}
.workspace :deep(.count){font-size:20px;line-height:1.3;font-weight:650;color:var(--accent);font-variant-numeric:tabular-nums}
.workspace :deep(.el-checkbox){height:auto;white-space:normal;line-height:1.55;overflow-wrap:anywhere}
.workspace :deep(.el-checkbox__label){line-height:1.6;white-space:normal}
.workspace :deep(.el-textarea__inner){padding:10px 12px;line-height:1.65}
.workspace :deep(details>summary){cursor:pointer;color:var(--blue);font-weight:550;min-height:28px}
.workspace :deep(details[open]>summary){margin-bottom:8px}
.workspace :deep(input[type=file]){font:inherit;max-width:100%;min-width:0;color:var(--muted)}
.workspace :deep(input[type=file]::file-selector-button){font:inherit;color:var(--accent);border:1px solid #b8ccf5;border-radius:8px;padding:6px 10px;background:white;cursor:pointer;margin-right:8px}
.workspace :deep(progress){width:100%;height:10px;accent-color:var(--accent);display:block;margin:4px 0}
.workspace :deep(.el-button span){white-space:normal}
.workspace :deep(.el-button){min-height:30px;height:auto;line-height:1.45;max-width:100%}
.workspace :deep(a),.workspace :deep(summary),.workspace :deep(button){text-underline-offset:3px}
.workspace :deep(:is(a,summary,button,input[type=file]):focus-visible){outline:2px solid var(--accent);outline-offset:2px}
@container (max-width:820px){
  .workspace :deep(.duo),.workspace :deep(.split){grid-template-columns:minmax(0,1fr);gap:20px}
  .workspace :deep(.duo>:last-child){padding:18px 0 0;border:0;border-top:1px solid var(--rule)}
}
@container (max-width:680px){
  .workspace :deep(.pair){grid-template-columns:minmax(0,1fr)}
  .switch :deep(.el-radio-button__inner){font-size:13px;padding:7px 8px}
}
@container (max-width:520px){
  .workspace :deep(.fields){grid-template-columns:minmax(0,1fr)}
  .workspace :deep(.blank),.workspace :deep(.guide),.workspace :deep(.caution){padding:10px 12px}
}
@container (max-width:350px){
  .switch :deep(.el-radio-button__inner){padding:7px 5px}
  .workspace :deep(.el-radio-button--small .el-radio-button__inner){padding-inline:7px}
}
</style>
