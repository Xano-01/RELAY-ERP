<script setup lang="ts">
import { computed, onMounted, onBeforeUnmount, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { money } from '@/utils/format'
import { pageByKey } from '@/router/menu'
import { listRecords } from '@/api/records'
import { businessMock, isMock } from '@/api/http'
import TenantTable from '@/views/system/TenantTable.vue'
import { tenantApi, type TenantSummary } from '@/api/tenants'
import { catalogApi, dictApi, type DictItem } from '@/api/system'
import type { Row } from '@/api/types'
import AppIcon from '@/components/AppIcon.vue'
import StatusTag from '@/components/StatusTag.vue'
import hero from '@/assets/warehouse.svg'
import * as echarts from 'echarts/core'
import { LineChart } from 'echarts/charts'
import { GridComponent, TooltipComponent, LegendComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
echarts.use([LineChart, GridComponent, TooltipComponent, LegendComponent, CanvasRenderer])
const auth = useAuthStore(),
  router = useRouter(),
  period = ref(14),
  chart = ref<HTMLElement>(),
  rows = ref<Row[]>([])
const platform = computed(() => auth.identity?.scope === 'platform')
const tenantRows = ref<TenantSummary[]>([]),
  industries = ref<DictItem[]>([]),
  tenantError = ref('')
const platformCounts = ref({ tenants: 0, active: 0, resources: 0, dictionaries: 0, attention: 0 })
const todoTotal = ref(0)
const todoRows = ref<Row[]>([])
const today = new Date().toLocaleDateString('zh-CN')
const metrics = computed(() =>
  platform.value
    ? !isMock
      ? [
          {
            label: '全部公司',
            value: String(platformCounts.value.tenants),
            caption: `${platformCounts.value.active} 家已启用`,
            icon: 'building',
            tone: 'blue',
            key: 'tenants',
          },
          {
            label: '菜单资源',
            value: String(platformCounts.value.resources),
            caption: '已启用资源',
            icon: 'route',
            tone: 'purple',
            key: 'menus',
          },
          {
            label: '公共字典',
            value: String(platformCounts.value.dictionaries),
            caption: '已启用字典类型',
            icon: 'book',
            tone: 'teal',
            key: 'dictionary',
          },
          {
            label: '需关注租户',
            value: String(platformCounts.value.attention),
            caption: '停用或到期的租户',
            icon: 'alert',
            tone: 'orange',
            key: 'tenants',
          },
        ]
      : [
          {
            label: '全部公司',
            value: '2',
            caption: '2 家服务正常',
            icon: 'OfficeBuilding',
            tone: 'blue',
            key: 'tenants',
          },
          {
            label: '可用模型',
            value: '3',
            caption: '已配置 5 个 AI 场景',
            icon: 'MagicStick',
            tone: 'purple',
            key: 'models',
          },
          {
            label: '公共字典',
            value: '12',
            caption: '48 个已启用选项',
            icon: 'Collection',
            tone: 'teal',
            key: 'dictionary',
          },
          {
            label: '需关注租户',
            value: '0',
            caption: '当前运行正常',
            icon: 'Warning',
            tone: 'orange',
            key: 'monitor',
          },
        ]
    : [
        {
          label: '本月销售订单',
          value: '¥1,284,560',
          caption: '已生效 27 笔 · 含税',
          icon: 'TrendCharts',
          tone: 'blue',
          key: 'sorder',
        },
        {
          label: '本月采购订单',
          value: '¥862,360',
          caption: '在途 8 笔 · 含税',
          icon: 'ShoppingCart',
          tone: 'purple',
          key: 'porder',
        },
        {
          label: '存货账面余额',
          value: '¥2,365,840',
          caption: '4 座仓库 · 移动加权平均',
          icon: 'Box',
          tone: 'teal',
          key: 'stock',
        },
        {
          label: '应收账款',
          value: '¥326,580',
          caption: '应付及暂估 ¥213,420',
          icon: 'Wallet',
          tone: 'orange',
          key: 'ar',
        },
      ],
)
const shortcuts = [
  ['pr', '发起请购', 'ShoppingCart'],
  ['rfq', '采购询价', 'Search'],
  ['quote', '新建报价', 'DocumentAdd'],
  ['stock', '库存查询', 'Box'],
  ['receipt', '采购收货', 'Van'],
  ['writeoffs', '收付款核销', 'Wallet'],
  ['flow', '工作流设计', 'Operation'],
]
const tasks = computed(() =>
  [
    ['采购管理', 'ShoppingCart', 'blue'],
    ['仓库管理', 'Box', 'teal'],
    ['销售管理', 'TrendCharts', 'purple'],
    ['财务管理', 'Wallet', 'orange'],
  ].map(
    ([title, icon, tone]) =>
      [
        title,
        icon,
        tone,
        todoRows.value.filter((row) => pageByKey[String(row.documentType)]?.group === title).length,
      ] as const,
  ),
)
let chartInstance: echarts.EChartsType | undefined, observer: ResizeObserver | undefined
function draw() {
  if (!chart.value) return
  if (!chartInstance) chartInstance = echarts.init(chart.value)
  const dates = Array.from({ length: period.value }, (_, i) => {
    const d = new Date()
    d.setDate(d.getDate() - period.value + i + 1)
    return `${d.getMonth() + 1}/${d.getDate()}`
  })
  const sales = [3.4, 4.1, 3.6, 5.8, 5.1, 6.5, 4.9, 7.1, 6.6, 8.9, 7.6, 8.3, 6.9, 9.2].slice(-period.value),
    purchase = [2.1, 2.9, 1.8, 3.6, 3.4, 4.5, 3.0, 4.7, 4.1, 6.4, 4.9, 5.8, 5.4, 6.1].slice(-period.value)
  chartInstance.setOption({
    color: ['#225bfa', '#10a98e'],
    tooltip: { trigger: 'axis' },
    legend: { top: 0, left: 12, textStyle: { color: '#63718b' } },
    grid: { left: 42, right: 16, top: 42, bottom: 22 },
    xAxis: {
      type: 'category',
      boundaryGap: false,
      data: dates,
      axisLine: { lineStyle: { color: '#e6eaf2' } },
      axisLabel: { color: '#8490a5' },
    },
    yAxis: { type: 'value', axisLabel: { color: '#8490a5' }, splitLine: { lineStyle: { color: '#eef1f6' } } },
    series: [
      {
        name: '销售订单',
        type: 'line',
        data: sales,
        smooth: true,
        symbolSize: 5,
        areaStyle: { opacity: 0.08 },
      },
      {
        name: '采购订单',
        type: 'line',
        data: purchase,
        smooth: true,
        symbolSize: 5,
        areaStyle: { opacity: 0.06 },
      },
    ],
  })
}
function jump(key: string, create = false) {
  if (auth.canAccess(key)) router.push(create ? `/document/${key}` : `/${key}`)
}
onMounted(async () => {
  if (platform.value && !isMock) {
    try {
      const [tenants, resources, dictionaries, options] = await Promise.all([
        auth.canAccess('tenants') ? tenantApi.list() : [],
        auth.canAccess('menus') ? catalogApi.resources() : null,
        auth.canAccess('dictionary') ? dictApi.types() : [],
        dictApi.options('industry'),
      ])
      tenantRows.value = tenants
      industries.value = options
      const active = tenants.filter((tenant) => tenant.enabled && !tenant.expired).length
      platformCounts.value = {
        tenants: tenants.length,
        active,
        resources: resources?.resources.filter((resource) => resource.enabled).length || 0,
        dictionaries: dictionaries.filter((dictionary) => dictionary.enabled).length,
        attention: tenants.length - active,
      }
    } catch (e) {
      tenantError.value = e instanceof Error ? e.message : '平台数据加载失败'
    }
    return
  }
  if (!platform.value) {
    draw()
    if (chart.value) {
      observer = new ResizeObserver(() => chartInstance?.resize())
      observer.observe(chart.value)
    }
  }
  const id = platform.value
    ? 'tenants'
    : auth.canAccess('todo')
      ? 'todo'
      : auth.menus.flatMap((g) => g.pages).find((p) => p.kind === 'document')?.key
  if (id && auth.identity) {
    try {
      const result = await listRecords(pageByKey[id], auth.identity, {
        keyword: '',
        status: '',
        pageNum: 1,
        pageSize: id === 'todo' && businessMock ? 10000 : 5,
      })
      rows.value = result.list.slice(0, 5)
      if (id === 'todo') {
        todoTotal.value = result.total
        todoRows.value = result.list
      }
    } catch {
      rows.value = []
    }
  }
})
watch(period, draw)
onBeforeUnmount(() => {
  observer?.disconnect()
  chartInstance?.dispose()
})
</script>
<template>
  <div class="dashboard stack">
    <section class="hero-card" :class="{ 'admin-banner': platform }">
      <div v-if="platform" class="constellation"><AppIcon name="building" :size="64" /></div>
      <img v-else :src="hero" class="hero-art" alt="" />
      <div>
        <div v-if="platform" class="eyebrow">RELAY / SYSTEM ADMIN</div>
        <div v-else class="eyebrow">{{ auth.identity?.tenantName }} / {{ today }}</div>
        <h1>{{ platform ? '系统管理员控制台' : '供应链运营中心' }}</h1>
        <p v-if="platform">管理全部公司、菜单、模型和公共数据，查看运行状态与平台操作记录。</p>
        <p v-else>
          有 <b>{{ todoTotal }}</b> 项审批待处理，<b>2</b> 种物料需要关注。
        </p>
        <div class="hero-actions" v-if="platform">
          <el-button
            v-if="!isMock && auth.can('tenants:create')"
            type="primary"
            @click="router.push('/tenants/new')"
            ><AppIcon name="plus" />新增租户</el-button
          ><el-button v-else type="primary" @click="jump('tenants')"
            ><AppIcon name="Plus" /> 公司租户</el-button
          ><el-button @click="jump('menus')"><AppIcon name="route" :size="16" />菜单管理</el-button
          ><el-button @click="jump('models')">配置 AI 模型</el-button>
        </div>
        <div v-else class="hero-actions">
          <el-button v-if="auth.canAccess('todo')" type="primary" @click="jump('todo')"
            ><AppIcon name="List" /> 我的待办</el-button
          ><el-button v-if="auth.canAccess('quote')" @click="jump('quote', true)"
            ><AppIcon name="Plus" /> 新建报价</el-button
          ><el-button v-if="auth.canAccess('pr')" @click="jump('pr', true)"
            ><AppIcon name="ShoppingCart" /> 发起请购</el-button
          >
        </div>
      </div>
    </section>
    <section v-if="!platform" class="shortcut-grid">
      <button
        v-for="[key, title, icon] in shortcuts.filter((x) => auth.canAccess(x[0]))"
        :key="key"
        class="shortcut"
        @click="jump(key, ['pr', 'quote'].includes(key))"
      >
        <span class="metric-icon blue"><AppIcon :name="icon" /></span><span>{{ title }}</span
        ><AppIcon name="ArrowRight" :size="12" />
      </button>
    </section>
    <section class="metric-grid">
      <button v-for="metric in metrics" :key="metric.label" class="metric-card" @click="jump(metric.key)">
        <div class="metric-label">
          <span :class="['metric-icon', metric.tone]"><AppIcon :name="metric.icon" /></span>{{ metric.label }}
        </div>
        <strong>{{ metric.value }}</strong><small>{{ metric.caption }}</small
        ><svg viewBox="0 0 100 36" class="sparkline" aria-hidden="true">
          <path
            d="M0 32C13 28 12 19 25 22S35 30 46 16 62 20 74 12 91 14 100 3"
            fill="none"
            stroke="currentColor"
            stroke-width="2.5"
          />
        </svg>
      </button>
    </section>
    <section v-if="!platform" class="dashboard-grid">
      <div class="panel chart-panel">
        <div class="panel-heading">
          <h2>购销趋势 <small>单位：万元</small></h2>
          <el-segmented
            v-model="period"
            :options="[
              { label: '近 7 天', value: 7 },
              { label: '近 14 天', value: 14 },
            ]"
          />
        </div>
        <div ref="chart" class="chart" />
      </div>
      <div class="panel">
        <div class="panel-heading">
          <h2>跨岗待办</h2>
          <el-button link type="primary" @click="jump('todo')"
            >查看全部 <AppIcon name="ArrowRight" :size="12"
          /></el-button>
        </div>
        <div class="task-list">
          <button v-for="[title, icon, tone, count] in tasks" :key="title" @click="jump('todo')">
            <span :class="['metric-icon', tone]"><AppIcon :name="icon" /></span><span>{{ title }}</span
            ><b>{{ count }}</b
            ><AppIcon name="ArrowRight" :size="13" />
          </button>
        </div>
      </div>
    </section>
    <section class="panel">
      <div class="panel-heading">
        <h2>{{ platform ? '公司列表' : '业务进度' }}</h2>
        <el-button link type="primary" @click="jump(platform ? 'tenants' : 'todo')"
          >查看全部 <AppIcon name="ArrowRight" :size="12"
        /></el-button>
      </div>
      <el-alert v-if="tenantError" :title="tenantError" type="error" :closable="false" /><TenantTable
        v-else-if="platform && !isMock"
        :rows="tenantRows.slice(0, 5)"
        :industries="industries"
      /><el-table v-else :data="rows" stripe
        ><el-table-column prop="code" label="编号" min-width="155" /><el-table-column
          prop="name"
          :label="platform ? '公司名称' : '物料及规格'"
          min-width="200" /><el-table-column
          v-if="!platform"
          prop="partner"
          label="往来单位"
          min-width="155" /><el-table-column
          v-if="platform"
          prop="detail"
          label="服务周期"
          min-width="155" /><el-table-column v-if="!platform" label="含税金额" min-width="125"
          ><template #default="{ row }">{{ money(row.amount) }}</template></el-table-column
        ><el-table-column prop="status" label="状态" min-width="115"
          ><template #default="{ row }"><StatusTag :status="row.status" /></template></el-table-column
      ></el-table>
    </section>
  </div>
</template>

<style scoped>
.admin-banner {
  background: linear-gradient(110deg, #122856, #234ba0 68%, #326ffa);
  color: white;
  isolation: isolate;
  border: 0;
  padding: 26px 30px;
}
.admin-banner p,
.admin-banner .eyebrow {
  color: #d8e6ff;
}
.admin-banner .hero-actions .el-button:not(.el-button--primary) {
  color: #243f70;
  background: white;
}
.constellation {
  position: absolute;
  right: 10%;
  top: 50%;
  transform: translateY(-50%) rotate(-12deg);
  z-index: -1;
  background: #ffffff18;
  width: 126px;
  height: 126px;
  border: 1px solid #ffffff40;
  border-radius: 32px;
  display: grid;
  place-items: center;
  box-shadow:
    0 0 0 31px #ffffff0c,
    0 0 0 65px #ffffff0d,
    0 0 0 102px #ffffff0f;
}
.constellation {
  color: #cfe2ff;
}
@media (max-width: 880px) {
  .constellation {
    display: none;
  }
  .admin-banner {
    padding: 18px;
  }
}
</style>
