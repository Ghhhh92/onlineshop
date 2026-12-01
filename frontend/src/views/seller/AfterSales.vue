<template>
  <SellerLayout>
    <div class="page-heading">
      <h1>售后管理</h1>
      <el-button @click="load">刷新</el-button>
    </div>

    <section class="panel">
      <el-form inline @submit.prevent="search">
        <el-form-item label="状态">
          <el-select v-model="status" clearable placeholder="全部状态" style="width: 160px">
            <el-option label="待处理" value="SUBMITTED" />
            <el-option label="已处理" value="FINISHED" />
          </el-select>
        </el-form-item>
        <el-button native-type="submit" type="primary">查询</el-button>
      </el-form>

      <el-table :data="rows" v-loading="loading" empty-text="暂无售后申请">
        <el-table-column prop="afterSaleNo" label="申请单号" min-width="170" />
        <el-table-column prop="orderNo" label="订单号" min-width="160" />
        <el-table-column label="客户" min-width="150">
          <template #default="{ row }">
            <template v-if="row.customerUsername">
              <div>{{ row.customerUsername }}</div>
              <div class="customer-phone">{{ row.customerPhone }}</div>
            </template>
            <span v-else>—</span>
          </template>
        </el-table-column>
        <el-table-column prop="productName" label="商品" min-width="170" />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 'FINISHED' ? 'success' : 'warning'" effect="light">
              {{ afterSaleStatusText(row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="结果" width="110">
          <template #default="{ row }">{{ resultTypeText(row.resultType) || '—' }}</template>
        </el-table-column>
        <el-table-column prop="createTime" label="申请时间" min-width="170" />
        <el-table-column label="操作" width="150">
          <template #default="{ row }">
            <el-button link type="primary" @click="showDetail(row)">详情</el-button>
            <el-button v-if="row.status === 'SUBMITTED'" link type="primary" @click="openResult(row)">录入结果</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        v-model:current-page="page"
        :page-size="size"
        :total="total"
        layout="prev, pager, next, total"
        @current-change="load"
      />
    </section>

    <el-dialog v-model="detailVisible" title="售后详情" width="min(720px, 94vw)">
      <div v-loading="detailLoading">
        <p v-if="detail" class="detail-no">
          申请单号：{{ detail.afterSaleNo }} ｜ 状态：{{ afterSaleStatusText(detail.status) }}
        </p>
        <el-descriptions v-if="detail" :column="2" border>
          <el-descriptions-item label="客户">
            {{ detail.customerUsername }} ｜ {{ detail.customerPhone }}
          </el-descriptions-item>
          <el-descriptions-item label="订单号">{{ detail.orderNo }}</el-descriptions-item>
          <el-descriptions-item label="商品">{{ detail.productName }}</el-descriptions-item>
          <el-descriptions-item label="数量 / 单价">
            × {{ detail.quantity }} ｜ ￥{{ Number(detail.price || 0).toFixed(2) }}
          </el-descriptions-item>
          <el-descriptions-item label="申请标题" :span="2">{{ detail.title }}</el-descriptions-item>
          <el-descriptions-item label="问题描述" :span="2">{{ detail.description }}</el-descriptions-item>
          <el-descriptions-item label="处理结果">
            {{ resultTypeText(detail.resultType) || '待处理' }}
          </el-descriptions-item>
          <el-descriptions-item label="处理说明">{{ detail.resultRemark || '—' }}</el-descriptions-item>
          <el-descriptions-item label="退款金额">
            {{ detail.refundAmount ? `￥${Number(detail.refundAmount).toFixed(2)}` : '—' }}
          </el-descriptions-item>
          <el-descriptions-item label="退货单号">{{ detail.returnTrackingNo || '—' }}</el-descriptions-item>
        </el-descriptions>
        <div v-if="detail?.images?.length" class="image-list">
          <el-image
            v-for="url in detail.images"
            :key="url"
            :src="url"
            :preview-src-list="detail.images"
            fit="cover"
            class="after-image"
          />
        </div>
      </div>
    </el-dialog>

    <el-dialog v-model="resultVisible" title="录入售后结果" width="min(560px, 94vw)">
      <el-form ref="resultFormRef" :model="resultForm" :rules="resultRules" label-position="top">
        <el-form-item label="结果类型" prop="resultType">
          <el-select v-model="resultForm.resultType" placeholder="请选择处理结果" style="width: 100%">
            <el-option label="退货" value="RETURN" />
            <el-option label="退款" value="REFUND" />
            <el-option label="换货" value="EXCHANGE" />
            <el-option label="其他" value="OTHER" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="resultForm.resultType === 'REFUND'" label="退款金额（元）">
          <el-input-number
            v-model="resultForm.refundAmount"
            :min="0.01"
            :max="99999999.99"
            :precision="2"
            :controls="false"
            placeholder="留空则按明细金额"
          />
        </el-form-item>
        <el-form-item v-if="resultForm.resultType === 'RETURN' || resultForm.resultType === 'EXCHANGE'" label="退货 / 换货物流单号">
          <el-input v-model="resultForm.returnTrackingNo" maxlength="100" placeholder="选填" />
        </el-form-item>
        <el-form-item label="处理说明" prop="remark">
          <el-input
            v-model="resultForm.remark"
            type="textarea"
            :rows="3"
            maxlength="1000"
            show-word-limit
            placeholder="记录处理结果说明"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="resultVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitResult">保存结果</el-button>
      </template>
    </el-dialog>
  </SellerLayout>
</template>

<script setup>
import { reactive, ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import SellerLayout from '@/components/SellerLayout.vue'
import { getSellerAfterSales, getSellerAfterSale, finishAfterSale } from '@/api/sellerWorkspace'

const rows = ref([])
const page = ref(1)
const size = 10
const total = ref(0)
const status = ref('')
const loading = ref(false)

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref(null)

const resultVisible = ref(false)
const resultFormRef = ref()
const submitting = ref(false)
const current = ref(null)
const resultForm = reactive({
  resultType: '',
  remark: '',
  refundAmount: undefined,
  returnTrackingNo: '',
})

const resultRules = {
  resultType: [{ required: true, message: '请选择结果类型', trigger: 'change' }],
  remark: [{ required: true, whitespace: true, message: '请输入处理说明', trigger: 'blur' }],
}

function afterSaleStatusText(value) {
  return value === 'FINISHED' ? '已处理' : '待处理'
}

function resultTypeText(value) {
  return {
    RETURN: '退货',
    REFUND: '退款',
    EXCHANGE: '换货',
    OTHER: '其他',
  }[value] || ''
}

async function load() {
  loading.value = true
  try {
    const data = await getSellerAfterSales({
      page: page.value,
      size,
      status: status.value || undefined,
    })
    rows.value = data.records || []
    total.value = data.total || 0
  } catch {
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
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
    detail.value = await getSellerAfterSale(row.id)
  } catch {
    detail.value = null
  } finally {
    detailLoading.value = false
  }
}

function openResult(row) {
  current.value = row
  Object.assign(resultForm, {
    resultType: '',
    remark: '',
    refundAmount: undefined,
    returnTrackingNo: '',
  })
  resultFormRef.value?.clearValidate()
  resultVisible.value = true
}

async function submitResult() {
  if (submitting.value || !current.value || !(await resultFormRef.value.validate().catch(() => false))) return
  submitting.value = true
  try {
    await finishAfterSale(current.value.id, {
      resultType: resultForm.resultType,
      remark: resultForm.remark.trim(),
      refundAmount: resultForm.refundAmount || undefined,
      returnTrackingNo: resultForm.returnTrackingNo || undefined,
    })
    ElMessage.success('售后结果已保存')
    resultVisible.value = false
    await load()
  } catch {
  } finally {
    submitting.value = false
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

.image-list {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 16px;
}

.after-image {
  width: 92px;
  height: 92px;
  border-radius: 8px;
}
</style>