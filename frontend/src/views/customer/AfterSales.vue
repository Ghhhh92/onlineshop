<template>
  <BuyerLayout>
    <div class="after-sale-container">
      <section class="heading">
        <h1>我的售后</h1>
        <p class="muted">针对已支付及之后状态的订单明细发起售后，多件商品可分别申请。</p>
      </section>

      <div class="filter">
        <el-select v-model="status" clearable placeholder="全部状态" style="width: 180px" @change="search">
          <el-option label="待处理" value="SUBMITTED" />
          <el-option label="已处理" value="FINISHED" />
        </el-select>
        <el-button @click="load">刷新</el-button>
      </div>

      <el-table :data="records" v-loading="loading" empty-text="还没有售后申请">
        <el-table-column prop="afterSaleNo" label="申请单号" min-width="170" />
        <el-table-column prop="orderNo" label="订单号" min-width="160" />
        <el-table-column prop="productName" label="商品" min-width="170" />
        <el-table-column label="标题" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ row.title }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.status === 'FINISHED' ? 'success' : 'warning'" effect="light">
              {{ afterSaleStatusText(row.status) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="处理结果" width="110">
          <template #default="{ row }">{{ resultTypeText(row.resultType) || '—' }}</template>
        </el-table-column>
        <el-table-column prop="createTime" label="申请时间" min-width="170" />
        <el-table-column label="操作" width="90">
          <template #default="{ row }">
            <el-button link type="primary" @click="showDetail(row)">详情</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div v-if="total > size" class="pager">
        <el-pagination
          layout="prev, pager, next, total"
          :total="total"
          :page-size="size"
          :current-page="page"
          @current-change="changePage"
        />
      </div>
    </div>

    <el-dialog v-model="detailVisible" title="售后详情" width="min(680px, 94vw)">
      <div v-loading="detailLoading">
        <p v-if="detail" class="detail-no">
          申请单号：{{ detail.afterSaleNo }} ｜ 状态：{{ afterSaleStatusText(detail.status) }}
        </p>
        <p v-if="detail" class="detail-no">订单号：{{ detail.orderNo }} ｜ 商品：{{ detail.productName }}</p>
        <el-descriptions v-if="detail" :column="2" border>
          <el-descriptions-item label="申请标题">{{ detail.title }}</el-descriptions-item>
          <el-descriptions-item label="申请时间">{{ detail.createTime }}</el-descriptions-item>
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
  </BuyerLayout>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import BuyerLayout from '@/components/BuyerLayout.vue'
import { getAfterSaleList, getAfterSaleDetail } from '@/api/customer'

const records = ref([])
const total = ref(0)
const page = ref(1)
const size = 10
const status = ref('')
const loading = ref(false)

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref(null)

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
    const data = await getAfterSaleList({
      page: page.value,
      size,
      status: status.value || undefined,
    })
    records.value = data.records || []
    total.value = data.total || 0
  } catch {
    records.value = []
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

async function showDetail(row) {
  detailVisible.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await getAfterSaleDetail(row.id)
  } catch {
    detail.value = null
  } finally {
    detailLoading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.after-sale-container {
  max-width: 960px;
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

.filter {
  display: flex;
  justify-content: center;
  gap: 10px;
  margin-bottom: 20px;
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

.pager {
  display: flex;
  justify-content: center;
  margin-top: 24px;
}
</style>