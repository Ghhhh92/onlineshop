<template>
  <BuyerLayout>
    <div class="cashier-container">
      <section class="heading">
        <h1>收银台</h1>
        <p class="muted">选择支付方式并完成模拟支付，支付成功后订单将进入已支付状态。</p>
      </section>

      <div v-if="loading" class="state">
        <el-skeleton :rows="5" animated />
      </div>

      <template v-else-if="order">
        <el-result
          v-if="order.status === 'COMPLETED' || order.status === 'CANCELED'"
          :icon="order.status === 'COMPLETED' ? 'success' : 'warning'"
          :title="order.status === 'COMPLETED' ? '订单已交易完成' : '订单已取消'"
          :sub-title="`订单号：${order.orderNo}`"
        >
          <template #extra>
            <el-button type="primary" @click="goOrders">查看订单</el-button>
          </template>
        </el-result>

        <template v-else>
          <el-alert
            v-if="!payable"
            title="当前订单状态不可支付"
            type="warning"
            :closable="false"
            show-icon
          />
          <div v-else class="checkout-card">
            <el-card shadow="never">
              <div class="order-summary">
                <div class="summary-row">
                  <span>订单号</span>
                  <strong>{{ order.orderNo }}</strong>
                </div>
                <div class="summary-row">
                  <span>订单状态</span>
                  <el-tag :type="orderStatusType(order.status)" effect="light">
                    {{ orderStatusText(order.status) }}
                  </el-tag>
                </div>
                <div class="summary-row">
                  <span>支付金额</span>
                  <strong class="amount">￥{{ Number(order.totalAmount || 0).toFixed(2) }}</strong>
                </div>
                <div v-if="order.receiverName" class="summary-row">
                  <span>收货人</span>
                  <span>{{ order.receiverName }} ｜ {{ order.receiverPhone }}</span>
                </div>
                <div v-if="order.receiverAddress" class="summary-row">
                  <span>收货地址</span>
                  <span>{{ order.receiverAddress }}</span>
                </div>
              </div>
            </el-card>

            <el-card shadow="never">
              <h2 class="section-title">选择支付方式</h2>
              <el-radio-group v-model="method" class="pay-methods">
                <el-radio v-for="item in methods" :key="item.value" :value="item.value" border>
                  {{ item.label }}
                </el-radio>
              </el-radio-group>

              <div v-if="payment" class="payment-info">
                <span>当前支付单：{{ payment.paymentNo }}</span>
                <el-tag v-if="payment.status === 'INIT'" type="warning" effect="light">待支付</el-tag>
                <el-tag v-else-if="payment.status === 'SUCCESS'" type="success" effect="light">已成功</el-tag>
                <el-tag v-else type="danger" effect="light">已失败</el-tag>
              </div>

              <div class="pay-actions">
                <el-button type="primary" :loading="paying" @click="pay(true)">确认支付（模拟成功）</el-button>
                <el-button :loading="paying" @click="pay(false)">模拟支付失败</el-button>
              </div>
            </el-card>
          </div>
        </template>
      </template>

      <el-empty v-else description="订单不存在" />
    </div>
  </BuyerLayout>
</template>

<script setup>
import { computed, ref, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import BuyerLayout from '@/components/BuyerLayout.vue'
import { getOrderDetail, getPayment, startPayment, confirmPayment } from '@/api/customer'
import { orderStatusText, orderStatusType } from '@/utils/orderStatus'

const route = useRoute()
const router = useRouter()
const orderId = Number(route.params.orderId)

const methods = [
  { value: 'BANK_CARD', label: '银行卡' },
  { value: 'CREDIT_CARD', label: '信用卡' },
  { value: 'ALIPAY', label: '支付宝' },
  { value: 'WECHAT', label: '微信' },
]

const order = ref(null)
const payment = ref(null)
const method = ref('BANK_CARD')
const loading = ref(false)
const paying = ref(false)

const payable = computed(() => order.value && ['PENDING', 'UNPAID'].includes(order.value.status))

async function load() {
  loading.value = true
  try {
    order.value = await getOrderDetail(orderId)
    payment.value = await getPayment(orderId)
    if (order.value?.payMethod) method.value = order.value.payMethod
  } catch {
    order.value = null
    payment.value = null
  } finally {
    loading.value = false
  }
}

async function pay(success) {
  if (!payable.value || !method.value) {
    ElMessage.warning('请选择支付方式')
    return
  }
  paying.value = true
  try {
    const info = await startPayment(orderId, method.value)
    const detail = await confirmPayment(orderId, info.paymentNo, success)
    order.value = detail
    payment.value = await getPayment(orderId)
    if (success) {
      ElMessage.success('支付成功')
      goOrders()
    } else {
      ElMessage.warning('已模拟支付失败，订单仍为待支付，可重新发起')
    }
  } catch {
  } finally {
    paying.value = false
  }
}

function goOrders() {
  router.push({ path: '/customer/orders', query: { orderId } })
}

onMounted(load)
</script>

<style scoped>
.cashier-container {
  max-width: 760px;
  margin: 0 auto;
}

.heading {
  text-align: center;
  padding: 10px 0 20px;
}

.heading h1 {
  margin: 0 0 10px;
  font-size: 30px;
}

.muted {
  color: #71817c;
}

.state {
  min-height: 300px;
}

.checkout-card {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.order-summary {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.summary-row {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  align-items: center;
}

.summary-row > span:first-child {
  color: #71817c;
}

.amount {
  color: #168675;
  font-size: 22px;
}

.section-title {
  margin: 0 0 14px;
  font-size: 17px;
}

.pay-methods {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

.pay-methods :deep(.el-radio) {
  margin-right: 0;
  height: auto;
  padding: 10px 14px;
}

.payment-info {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 16px;
  color: #61736e;
  font-size: 13px;
}

.pay-actions {
  display: flex;
  gap: 10px;
  margin-top: 20px;
}
</style>