<template>
  <BuyerLayout>
    <div class="orders-container">
      <section class="orders-heading">
        <h1>我的订单</h1>
        <p class="buyer-muted">订单按客户下单 → 待支付 → 已支付 → 商家确认 → 备货完成 → 开始发货 → 交易完成流转；开始发货前可取消。</p>
      </section>

      <div class="orders-filter">
        <el-select v-model="status" clearable placeholder="全部状态" style="width: 180px" @change="search">
          <el-option v-for="(info, key) in ORDER_STATUS" :key="key" :label="info.text" :value="key" />
        </el-select>
        <el-button @click="load">刷新</el-button>
      </div>

      <div v-if="loading" class="orders-state">
        <el-skeleton :rows="5" animated />
      </div>

      <el-empty v-else-if="!orders.length" description="还没有订单" />

      <div v-else class="order-list">
        <el-card v-for="order in orders" :key="order.id" class="order-item">
          <div class="order-head">
            <div>
              <span class="order-no">订单号 {{ order.orderNo }}</span>
              <span class="order-time">{{ order.createTime }}</span>
            </div>
            <el-tag :type="orderStatusType(order.status)" effect="light">
              {{ orderStatusText(order.status) }}
            </el-tag>
          </div>

          <div class="order-body">
            <div class="order-items">
              <div v-for="item in order.items" :key="item.productId" class="order-line">
                <span class="line-name">{{ item.productName }}</span>
                <span class="line-qty">× {{ item.quantity }}</span>
                <el-button
                  v-if="canApplyAfterSale(order.status) && order.afterSaleItems?.includes(item.id)"
                  link
                  type="primary"
                  size="small"
                  @click="$router.push(`/customer/after-sale/apply/${item.id}`)"
                >
                  申请售后
                </el-button>
              </div>
            </div>
            <div class="order-total">合计 ￥{{ Number(order.totalAmount || 0).toFixed(2) }}</div>
          </div>

          <div class="order-actions">
            <el-button size="small" @click="showDetail(order)">详情</el-button>
            <el-button
              v-if="canPay(order.status)"
              size="small"
              type="primary"
              @click="$router.push(`/customer/checkout/${order.id}`)"
            >
              去支付
            </el-button>
            <el-button
              v-if="canEditAddress(order.status)"
              size="small"
              @click="openAddress(order)"
            >
              补/改地址
            </el-button>
            <el-button
              v-if="canConfirmReceipt(order.status)"
              size="small"
              type="success"
              @click="confirmReceipt(order)"
            >
              确认收货
            </el-button>
            <el-button
              v-if="showLogistics(order.status)"
              size="small"
              @click="openLogistics(order)"
            >
              查看物流
            </el-button>
            <el-button
              v-if="customerCanCancel(order.status)"
              size="small"
              type="danger"
              plain
              @click="cancel(order)"
            >
              取消订单
            </el-button>
          </div>
        </el-card>
      </div>

      <div v-if="total > size" class="pager">
        <el-pagination
          layout="prev, pager, next, total"
          :total="total"
          :page-size="size"
          :current-page="page"
          @current-change="changePage"
        />
      </div>

      <el-dialog v-model="detailVisible" title="订单详情" width="min(760px, 94vw)">
        <div v-loading="detailLoading">
          <p v-if="detail" class="detail-order-no">
            订单号：{{ detail.orderNo }} ｜ 状态：{{ orderStatusText(detail.status) }}
          </p>

          <el-descriptions v-if="detail" :column="2" border class="detail-descriptions">
            <el-descriptions-item label="支付方式">{{ payMethodText(detail.payMethod) }}</el-descriptions-item>
            <el-descriptions-item label="支付时间">{{ detail.payTime || '—' }}</el-descriptions-item>
            <el-descriptions-item label="收货人">
              {{ detail.receiverName || '—' }} ｜ {{ detail.receiverPhone || '—' }}
            </el-descriptions-item>
            <el-descriptions-item label="收货地址">{{ detail.receiverAddress || '—' }}</el-descriptions-item>
            <el-descriptions-item label="物流公司">{{ detail.logisticsCompany || '—' }}</el-descriptions-item>
            <el-descriptions-item label="物流单号">{{ detail.trackingNo || '—' }}</el-descriptions-item>
          </el-descriptions>

          <el-table :data="detail?.items || []" empty-text="暂无明细">
            <el-table-column prop="productName" label="商品" min-width="180" />
            <el-table-column prop="price" label="单价（元）" width="120" />
            <el-table-column prop="quantity" label="数量" width="90" />
            <el-table-column label="小计（元）" width="130">
              <template #default="{ row }">{{ (Number(row.price || 0) * row.quantity).toFixed(2) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="120">
              <template #default="{ row }">
                <el-button
                  v-if="canApplyAfterSale(detail?.status) && detail?.afterSaleItems?.includes(row.id)"
                  link
                  type="primary"
                  size="small"
                  @click="applyAfterSale(row.id)"
                >
                  申请售后
                </el-button>
              </template>
            </el-table-column>
          </el-table>
          <p v-if="detail" class="detail-total">订单金额：￥{{ Number(detail.totalAmount || 0).toFixed(2) }}</p>
          <div v-if="detail && canEditAddress(detail.status)" class="detail-address-action">
            <el-button type="primary" plain size="small" @click="openAddress(detail)">补填/修改收货地址</el-button>
          </div>
        </div>
      </el-dialog>

      <el-dialog v-model="addressVisible" title="补填/修改收货地址" width="min(560px, 94vw)">
        <el-form label-position="top" @submit.prevent>
          <el-form-item label="收货人" required>
            <el-input v-model="addressForm.receiverName" maxlength="100" placeholder="请输入收货人姓名" />
          </el-form-item>
          <el-form-item label="联系电话" required>
            <el-input v-model="addressForm.phone" maxlength="32" placeholder="请输入联系电话" />
          </el-form-item>
          <el-form-item label="所在地区" required>
            <el-input v-model="addressForm.region" maxlength="150" placeholder="如：浙江杭州" />
          </el-form-item>
          <el-form-item label="详细地址" required>
            <el-input v-model="addressForm.detail" maxlength="255" placeholder="如：浙江工商大学下沙校区" />
          </el-form-item>
        </el-form>
        <template #footer>
          <el-button @click="addressVisible = false">取消</el-button>
          <el-button type="primary" :loading="addressSaving" @click="saveAddress">保存</el-button>
        </template>
      </el-dialog>

      <el-dialog v-model="logisticsVisible" title="物流信息" width="min(620px, 94vw)">
        <div v-loading="logisticsLoading">
          <template v-if="logistics">
            <el-descriptions :column="2" border>
              <el-descriptions-item label="物流公司">{{ logistics.logisticsCompany || '—' }}</el-descriptions-item>
              <el-descriptions-item label="物流单号">{{ logistics.trackingNo || '—' }}</el-descriptions-item>
            </el-descriptions>
            <el-timeline v-if="logistics.nodes?.length" class="logistics-timeline">
              <el-timeline-item
                v-for="node in logistics.nodes"
                :key="node.id"
                :timestamp="node.time"
                placement="top"
              >
                <strong>{{ node.status }}</strong>
                <p>{{ node.description }}</p>
              </el-timeline-item>
            </el-timeline>
            <el-empty v-else description="暂无物流节点" />
          </template>
        </div>
      </el-dialog>
    </div>
  </BuyerLayout>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import BuyerLayout from '@/components/BuyerLayout.vue'
import {
  getOrderList,
  getOrderDetail,
  cancelCustomerOrder,
  confirmReceipt as confirmReceiptApi,
  getOrderLogistics,
  updateOrderAddress,
} from '@/api/customer'
import {
  ORDER_STATUS,
  orderStatusText,
  orderStatusType,
  canPay,
  customerCanCancel,
  canConfirmReceipt,
  canApplyAfterSale,
  showLogistics,
} from '@/utils/orderStatus'

const route = useRoute()
const router = useRouter()

const orders = ref([])
const total = ref(0)
const page = ref(1)
const size = 10
const status = ref('')
const loading = ref(false)

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref(null)

const logisticsVisible = ref(false)
const logisticsLoading = ref(false)
const logistics = ref(null)

const addressVisible = ref(false)
const addressSaving = ref(false)
const addressOrder = ref(null)
const addressForm = reactive({ receiverName: '', phone: '', region: '', detail: '' })

const PAY_METHODS = {
  BANK_CARD: '银行卡',
  CREDIT_CARD: '信用卡',
  ALIPAY: '支付宝',
  WECHAT: '微信',
}

function payMethodText(method) {
  return PAY_METHODS[method] || method || '—'
}

async function load() {
  loading.value = true
  try {
    const data = await getOrderList({
      page: page.value,
      size,
      status: status.value || undefined,
    })
    orders.value = data.records || []
    total.value = data.total || 0
  } catch {
    orders.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function search() {
  page.value = 1
  load()
}

function changePage(p) {
  page.value = p
  load()
}

async function showDetail(order) {
  detailVisible.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await getOrderDetail(order.id)
  } catch {
    detail.value = null
  } finally {
    detailLoading.value = false
  }
}

async function cancel(order) {
  try {
    await ElMessageBox.confirm('确认取消该订单？已支付订单将记录模拟退款。', '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await cancelCustomerOrder(order.id)
    ElMessage.success('订单已取消')
    await load()
  } catch {}
}

async function confirmReceipt(order) {
  try {
    await ElMessageBox.confirm('确认已收到商品？确认后订单交易完成。', '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await confirmReceiptApi(order.id)
    ElMessage.success('已确认收货')
    await load()
  } catch {}
}

async function openLogistics(order) {
  logisticsVisible.value = true
  logisticsLoading.value = true
  logistics.value = null
  try {
    logistics.value = await getOrderLogistics(order.id)
  } catch {
    logistics.value = null
  } finally {
    logisticsLoading.value = false
  }
}

function applyAfterSale(itemId) {
  detailVisible.value = false
  router.push(`/customer/after-sale/apply/${itemId}`)
}

function canEditAddress(status) {
  return status === 'UNPAID' || status === 'PAID'
}

function openAddress(order) {
  addressOrder.value = order
  const address = order.receiverAddress || ''
  const split = address.indexOf(' ')
  addressForm.receiverName = order.receiverName && order.receiverName !== '智能体买家' ? order.receiverName : ''
  addressForm.phone = order.receiverPhone && order.receiverPhone !== '00000000000' ? order.receiverPhone : ''
  addressForm.region = split > 0 ? address.slice(0, split) : ''
  addressForm.detail = split > 0 ? address.slice(split + 1) : ''
  if (address.includes('待买家在 Web 商城补充收货地址')) {
    addressForm.region = ''
    addressForm.detail = ''
  }
  addressVisible.value = true
}

async function saveAddress() {
  if (!addressOrder.value) return
  const form = {
    receiverName: addressForm.receiverName.trim(),
    phone: addressForm.phone.trim(),
    region: addressForm.region.trim(),
    detail: addressForm.detail.trim(),
  }
  if (!form.receiverName || !form.phone || !form.region || !form.detail) {
    ElMessage.warning('请把收货人、电话、地区和详细地址填写完整')
    return
  }
  addressSaving.value = true
  try {
    await updateOrderAddress(addressOrder.value.id, form)
    ElMessage.success('收货地址已保存')
    addressVisible.value = false
    await load()
    if (detailVisible.value && detail.value?.id === addressOrder.value.id) {
      detail.value = await getOrderDetail(addressOrder.value.id)
    }
  } catch {
    // 错误提示由 http 拦截器统一处理
  } finally {
    addressSaving.value = false
  }
}

onMounted(async () => {
  await load()
  const target = Number(route.query.orderId)
  if (target) showDetail({ id: target })
})
</script>

<style scoped>
.orders-container {
  max-width: 820px;
  margin: 0 auto;
}

.orders-heading {
  text-align: center;
  padding: 10px 0 18px;
}

.orders-heading h1 {
  margin: 0 0 10px;
  font-size: 30px;
}

.buyer-muted {
  color: #71817c;
}

.orders-filter {
  display: flex;
  justify-content: center;
  gap: 10px;
  margin-bottom: 20px;
}

.orders-state {
  min-height: 300px;
}

.order-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.order-item :deep(.el-card__body) {
  padding: 16px 18px;
}

.order-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding-bottom: 12px;
  border-bottom: 1px solid #eef3f1;
}

.order-no {
  font-weight: 700;
}

.order-time {
  margin-left: 14px;
  color: #8a9894;
  font-size: 13px;
}

.order-body {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  padding: 12px 0;
}

.order-items {
  flex: 1;
  min-width: 0;
}

.order-line {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 3px 0;
}

.line-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.line-qty {
  color: #61736e;
  flex-shrink: 0;
}

.order-total {
  flex-shrink: 0;
  color: #168675;
  font-weight: 800;
}

.order-actions {
  display: flex;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: 8px;
}

.detail-order-no {
  margin: 0 0 14px;
  color: #61736e;
}

.detail-descriptions {
  margin-bottom: 16px;
}

.detail-total {
  margin: 16px 0 0;
  text-align: right;
  color: #168675;
  font-weight: 800;
}

.detail-address-action {
  margin-top: 12px;
  text-align: right;
}

.logistics-timeline {
  margin-top: 18px;
}

.logistics-timeline p {
  margin: 4px 0 0;
  color: #61736e;
}

.pager {
  display: flex;
  justify-content: center;
  margin-top: 24px;
}
</style>