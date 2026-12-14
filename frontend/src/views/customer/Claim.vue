<template>
  <BuyerLayout>
    <div class="claim-container">
      <el-card v-loading="loading" class="claim-card">
        <template v-if="summary">
          <div class="claim-head">
            <div>
              <h1>订单认领</h1>
              <p class="buyer-muted">订单号 {{ summary.orderNo }}</p>
            </div>
            <el-tag :type="summary.expired ? 'info' : summary.claimed ? 'success' : 'warning'" effect="light">
              {{ summary.expired ? '链接已过期' : summary.claimed ? '已认领' : '待认领' }}
            </el-tag>
          </div>

          <el-descriptions :column="2" border class="claim-desc">
            <el-descriptions-item label="订单状态">{{ summary.statusText }}</el-descriptions-item>
            <el-descriptions-item label="订单金额">￥{{ Number(summary.totalAmount || 0).toFixed(2) }}</el-descriptions-item>
            <el-descriptions-item label="商品件数">{{ summary.itemCount }}</el-descriptions-item>
            <el-descriptions-item label="收货人">{{ summary.receiverName }}</el-descriptions-item>
            <el-descriptions-item label="联系电话">{{ summary.receiverPhone }}</el-descriptions-item>
            <el-descriptions-item label="收货地址">{{ summary.receiverAddress }}</el-descriptions-item>
          </el-descriptions>

          <el-alert
            v-if="summary.expired"
            type="info"
            :closable="false"
            show-icon
            title="认领链接已过期，请让商家重新生成或联系商家处理。"
          />
          <el-alert
            v-else-if="loggedIn && summary.claimed && !summary.canOperate"
            type="warning"
            :closable="false"
            show-icon
            title="该订单已被其他买家认领，当前账号不能操作。"
          />
          <el-alert
            v-else-if="!loggedIn"
            type="info"
            :closable="false"
            show-icon
            title="当前未登录。登录后可以认领订单、补地址、支付和查看物流。"
          />

          <div class="claim-actions">
            <el-button v-if="!loggedIn && !summary.expired" type="primary" @click="goLogin">
              {{ summary.claimed ? '登录后查看' : '登录后认领' }}
            </el-button>
            <template v-else-if="summary.canOperate">
              <el-button type="primary" @click="goOrders">进入我的订单</el-button>
            </template>
            <template v-else-if="summary.canClaim">
              <el-input
                v-if="summary.requiresPhoneLast4"
                v-model="phoneLast4"
                maxlength="4"
                placeholder="收货手机号后四位"
                class="phone-input"
              />
              <el-button type="primary" :loading="claiming" @click="claim">认领订单</el-button>
            </template>
          </div>
        </template>

        <el-empty v-else-if="!loading" description="认领链接不存在或已过期" />
      </el-card>
    </div>
  </BuyerLayout>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import BuyerLayout from '@/components/BuyerLayout.vue'
import { getClaim, claimOrder } from '@/api/customer'
import { useCustomerStore } from '@/stores/customer'

const route = useRoute()
const router = useRouter()
const store = useCustomerStore()

const loading = ref(true)
const claiming = ref(false)
const summary = ref(null)
const phoneLast4 = ref('')
const loggedIn = ref(false)

async function load() {
  loading.value = true
  try {
    summary.value = await getClaim(route.params.token)
  } catch {
    summary.value = null
  } finally {
    loading.value = false
  }
}

function goLogin() {
  router.push({ path: '/customer/login', query: { redirect: route.fullPath } })
}

function goOrders() {
  router.push({ path: '/customer/orders', query: { orderId: summary.value?.orderId } })
}

async function claim() {
  if (!summary.value) return
  const suffix = phoneLast4.value.trim()
  if (summary.value.requiresPhoneLast4 && !/^[0-9]{4}$/.test(suffix)) {
    ElMessage.warning('请输入 4 位数字')
    return
  }
  claiming.value = true
  try {
    summary.value = await claimOrder(route.params.token, suffix)
    ElMessage.success('认领成功')
    goOrders()
  } catch {
    // 错误提示由 http 拦截器统一处理
  } finally {
    claiming.value = false
  }
}

onMounted(async () => {
  try {
    await store.restore()
    loggedIn.value = store.loggedIn
  } catch {
    loggedIn.value = false
  }
  await load()
})
</script>

<style scoped>
.claim-container {
  display: flex;
  justify-content: center;
  padding: 24px 0;
}

.claim-card {
  width: 100%;
  max-width: 680px;
}

.claim-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  margin-bottom: 16px;
}

.claim-head h1 {
  margin: 0 0 6px;
  font-size: 26px;
}

.claim-desc {
  margin-bottom: 16px;
}

.claim-actions {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 10px;
  margin-top: 18px;
}

.phone-input {
  width: 180px;
}
</style>
