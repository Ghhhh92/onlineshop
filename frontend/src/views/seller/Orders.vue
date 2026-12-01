<template>
  <SellerLayout>
    <div class="page-heading">
      <h1>订单管理</h1>
      <el-button @click="load">刷新</el-button>
    </div>

    <section class="panel">
      <el-form inline @submit.prevent="search">
        <el-form-item label="状态">
          <el-select v-model="status" clearable placeholder="全部状态" style="width: 160px">
            <el-option v-for="(info, key) in ORDER_STATUS" :key="key" :label="info.text" :value="key" />
          </el-select>
        </el-form-item>
        <el-button native-type="submit" type="primary">查询</el-button>
      </el-form>

      <el-alert v-if="error" :title="error" type="error" :closable="false" />
      <el-table v-else :data="rows" v-loading="loading" empty-text="暂无订单">
        <el-table-column prop="orderNo" label="订单号" min-width="180" />
        <el-table-column label="客户" min-width="160">
          <template #default="{ row }">
            <template v-if="row.customerUsername">
              <div>{{ row.customerUsername }}</div>
              <div class="customer-phone">{{ row.customerPhone }}</div>
            </template>
            <span v-else>—</span>
          </template>
        </el-table-column>
        <el-table-column label="支付方式" width="110">
          <template #default="{ row }">{{ payMethodText(row.payMethod) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="120">
          <template #default="{ row }">
            <el-tag :type="orderStatusType(row.status)" effect="light">{{ orderStatusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="金额（元）" width="130">
          <template #default="{ row }">{{ Number(row.totalAmount || 0).toFixed(2) }}</template>
        </el-table-column>
        <el-table-column prop="createTime" label="下单时间" min-width="170" />
        <el-table-column label="操作" min-width="330">
          <template #default="{ row }">
            <el-button link type="primary" @click="showDetail(row)">详情</el-button>
            <el-button v-if="row.status === 'PAID'" link type="primary" @click="act(row, confirmOrder)">确认</el-button>
            <el-button v-if="row.status === 'CONFIRMED'" link type="primary" @click="act(row, prepareOrder)">备货完成</el-button>
            <el-button v-if="row.status === 'PREPARED'" link type="primary" @click="openShip(row)">发货</el-button>
            <el-button v-if="row.status === 'SHIPPED'" link type="primary" @click="openLogistics(row)">更新物流</el-button>
            <el-button v-if="sellerCanCancel(row.status)" link type="danger" @click="act(row, cancelSellerOrder, '确认取消该订单？')">取消</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        v-model:current-page="page"
        :page-size="10"
        :total="total"
        layout="prev, pager, next, total"
        @current-change="load"
      />
    </section>

    <el-dialog v-model="detailVisible" title="订单详情" width="min(760px, 94vw)">
      <div v-loading="detailLoading">
        <p v-if="detail?.customerUsername" class="detail-no">
          客户：{{ detail.customerUsername }} ｜ {{ detail.customerPhone }}
        </p>
        <p v-if="detail" class="detail-no">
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
          <el-table-column prop="productName" label="商品" min-width="200" />
          <el-table-column prop="price" label="单价（元）" width="120" />
          <el-table-column prop="quantity" label="数量" width="90" />
          <el-table-column label="小计（元）" width="130">
            <template #default="{ row }">{{ (Number(row.price || 0) * row.quantity).toFixed(2) }}</template>
          </el-table-column>
        </el-table>
        <p v-if="detail" class="detail-total">订单金额：￥{{ Number(detail.totalAmount || 0).toFixed(2) }}</p>
      </div>
    </el-dialog>

    <el-dialog v-model="shipVisible" title="订单发货" width="min(520px, 94vw)">
      <el-form ref="shipFormRef" :model="shipForm" :rules="shipRules" label-position="top">
        <el-form-item label="物流公司" prop="logisticsCompany">
          <el-input v-model="shipForm.logisticsCompany" maxlength="100" placeholder="例如：顺丰速运" />
        </el-form-item>
        <el-form-item label="物流单号" prop="trackingNo">
          <el-input v-model="shipForm.trackingNo" maxlength="100" placeholder="请输入运单号" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="shipVisible = false">取消</el-button>
        <el-button type="primary" :loading="acting" @click="submitShip">确认发货</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="logisticsVisible" title="更新物流" width="min(680px, 94vw)">
      <div v-loading="logisticsLoading">
        <el-descriptions v-if="logistics" :column="2" border class="logistics-descriptions">
          <el-descriptions-item label="物流公司">{{ logistics.logisticsCompany || '—' }}</el-descriptions-item>
          <el-descriptions-item label="物流单号">{{ logistics.trackingNo || '—' }}</el-descriptions-item>
        </el-descriptions>

        <el-timeline v-if="logistics?.nodes?.length" class="logistics-timeline">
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

        <el-form ref="logisticsFormRef" :model="logisticsForm" :rules="logisticsRules" label-position="top" class="logistics-form">
          <el-form-item label="节点状态" prop="status">
            <el-input v-model="logisticsForm.status" maxlength="100" placeholder="例如：运输中" />
          </el-form-item>
          <el-form-item label="节点描述" prop="description">
            <el-input v-model="logisticsForm.description" type="textarea" :rows="2" maxlength="500" />
          </el-form-item>
          <el-form-item label="节点时间">
            <el-input v-model="logisticsForm.time" placeholder="选填，格式：2026-12-01 10:00:00" maxlength="30" />
          </el-form-item>
        </el-form>
      </div>
      <template #footer>
        <el-button @click="logisticsVisible = false">关闭</el-button>
        <el-button type="primary" :loading="acting" @click="submitLogistics">追加节点</el-button>
      </template>
    </el-dialog>
  </SellerLayout>
</template>

<script setup>
import { reactive, ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import SellerLayout from '@/components/SellerLayout.vue'
import {
  getSellerOrders,
  getSellerOrder,
  confirmOrder,
  prepareOrder,
  shipOrder,
  cancelSellerOrder,
  getSellerLogistics,
  appendSellerLogistics,
} from '@/api/sellerWorkspace'
import {
  ORDER_STATUS,
  orderStatusText,
  orderStatusType,
  sellerCanCancel,
} from '@/utils/orderStatus'

const rows = ref([])
const page = ref(1)
const total = ref(0)
const status = ref('')
const loading = ref(false)
const error = ref('')
const acting = ref(false)

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref(null)

const shipVisible = ref(false)
const shipFormRef = ref()
const shipForm = reactive({ logisticsCompany: '', trackingNo: '' })
const shipRules = {
  logisticsCompany: [{ required: true, message: '请输入物流公司', trigger: 'blur' }],
  trackingNo: [{ required: true, message: '请输入物流单号', trigger: 'blur' }],
}
let shipOrderId = null

const logisticsVisible = ref(false)
const logisticsLoading = ref(false)
const logistics = ref(null)
const logisticsFormRef = ref()
const logisticsForm = reactive({ status: '', description: '', time: '' })
const logisticsRules = {
  status: [{ required: true, whitespace: true, message: '请输入节点状态', trigger: 'blur' }],
  description: [{ required: true, whitespace: true, message: '请输入节点描述', trigger: 'blur' }],
}
let logisticsOrderId = null

const PAY_METHODS = {
  BANK_CARD: '银行卡',
  CREDIT_CARD: '信用卡',
  ALIPAY: '支付宝',
  WECHAT: '微信',
}

function payMethodText(method) {
  return PAY_METHODS[method] || method || '—'
}

let request = 0

async function load() {
  const token = ++request
  loading.value = true
  error.value = ''
  try {
    const data = await getSellerOrders({
      page: page.value,
      size: 10,
      status: status.value || undefined,
    })
    if (token === request) {
      rows.value = data.records || []
      total.value = data.total || 0
    }
  } catch {
    if (token === request) error.value = '订单加载失败，请刷新重试'
  } finally {
    if (token === request) loading.value = false
  }
}

function search() {
  page.value = 1
  load()
}

async function showDetail(row) {
  detailVisible.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await getSellerOrder(row.id)
  } catch {
    detail.value = null
  } finally {
    detailLoading.value = false
  }
}

async function act(row, api, confirmText) {
  if (confirmText) {
    try {
      await ElMessageBox.confirm(confirmText, '提示', { type: 'warning' })
    } catch {
      return
    }
  }
  acting.value = true
  try {
    await api(row.id)
    ElMessage.success('操作成功')
    await load()
  } catch {
  } finally {
    acting.value = false
  }
}

function openShip(row) {
  shipOrderId = row.id
  Object.assign(shipForm, { logisticsCompany: '', trackingNo: '' })
  shipFormRef.value?.clearValidate()
  shipVisible.value = true
}

async function submitShip() {
  if (acting.value || !(await shipFormRef.value.validate().catch(() => false))) return
  acting.value = true
  try {
    await shipOrder(shipOrderId, { ...shipForm })
    ElMessage.success('发货成功')
    shipVisible.value = false
    await load()
  } catch {
  } finally {
    acting.value = false
  }
}

async function openLogistics(row) {
  logisticsOrderId = row.id
  Object.assign(logisticsForm, { status: '', description: '', time: '' })
  logisticsFormRef.value?.clearValidate()
  logisticsVisible.value = true
  logisticsLoading.value = true
  logistics.value = null
  try {
    logistics.value = await getSellerLogistics(row.id)
  } catch {
    logistics.value = null
  } finally {
    logisticsLoading.value = false
  }
}

async function submitLogistics() {
  if (acting.value || !(await logisticsFormRef.value.validate().catch(() => false))) return
  acting.value = true
  try {
    await appendSellerLogistics(logisticsOrderId, {
      status: logisticsForm.status.trim(),
      description: logisticsForm.description.trim(),
      time: logisticsForm.time || undefined,
    })
    ElMessage.success('物流节点已追加')
    logisticsForm.status = ''
    logisticsForm.description = ''
    logisticsForm.time = ''
    logistics.value = await getSellerLogistics(logisticsOrderId)
    await load()
  } catch {
  } finally {
    acting.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.customer-phone {
  color: #71817c;
  font-size: 12px;
}
.detail-no {
  margin: 0 0 14px;
  color: #61736e;
}

.detail-descriptions,
.logistics-descriptions {
  margin-bottom: 16px;
}

.detail-total {
  margin: 16px 0 0;
  text-align: right;
  color: #168675;
  font-weight: 800;
}

.logistics-timeline {
  margin: 0 0 20px;
}

.logistics-timeline p {
  margin: 4px 0 0;
  color: #61736e;
}

.logistics-form {
  margin-top: 20px;
  border-top: 1px solid #e1e9e6;
  padding-top: 16px;
}
</style>