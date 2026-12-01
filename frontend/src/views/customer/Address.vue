<template>
  <BuyerLayout>
    <div class="address-container">
      <section class="heading">
        <h1>收货地址</h1>
        <el-button type="primary" @click="openAdd">新增地址</el-button>
      </section>

      <div v-if="loading" class="state">
        <el-skeleton :rows="4" animated />
      </div>
      <el-empty v-else-if="!addresses.length" description="还没有收货地址" />

      <div v-else class="address-list">
        <el-card v-for="addr in addresses" :key="addr.id" class="address-item">
          <div class="addr-head">
            <div class="addr-line">
              <strong>{{ addr.receiverName }}</strong>
              <span>{{ addr.phone }}</span>
              <el-tag v-if="addr.isDefault" size="small" effect="light">默认</el-tag>
            </div>
            <div class="addr-actions">
              <el-button v-if="!addr.isDefault" link type="primary" @click="setDefault(addr)">设为默认</el-button>
              <el-button link type="primary" @click="openEdit(addr)">编辑</el-button>
              <el-button link type="danger" @click="remove(addr)">删除</el-button>
            </div>
          </div>
          <div class="addr-detail">{{ addr.region }} {{ addr.detail }}</div>
        </el-card>
      </div>
    </div>

    <el-dialog v-model="dialogVisible" :title="editing ? '编辑地址' : '新增地址'" width="min(520px, 94vw)">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <el-form-item label="收货人" prop="receiverName">
          <el-input v-model="form.receiverName" maxlength="100" />
        </el-form-item>
        <el-form-item label="联系电话" prop="phone">
          <el-input v-model="form.phone" maxlength="32" />
        </el-form-item>
        <el-form-item label="省市区" prop="region">
          <el-input v-model="form.region" placeholder="例如：浙江省 杭州市 西湖区" maxlength="150" />
        </el-form-item>
        <el-form-item label="详细地址" prop="detail">
          <el-input v-model="form.detail" type="textarea" :rows="2" maxlength="255" />
        </el-form-item>
        <el-form-item label="设为默认地址">
          <el-switch v-model="form.isDefault" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </BuyerLayout>
</template>

<script setup>
import { reactive, ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import BuyerLayout from '@/components/BuyerLayout.vue'
import { getAddresses, addAddress, updateAddress, deleteAddress, setDefaultAddress } from '@/api/customer'

const addresses = ref([])
const loading = ref(false)
const saving = ref(false)
const dialogVisible = ref(false)
const editing = ref(null)
const formRef = ref()

const form = reactive({ receiverName: '', phone: '', region: '', detail: '', isDefault: false })
const rules = {
  receiverName: [{ required: true, message: '请输入收货人', trigger: 'blur' }],
  phone: [{ required: true, message: '请输入联系电话', trigger: 'blur' }],
  region: [{ required: true, message: '请输入省市区', trigger: 'blur' }],
  detail: [{ required: true, message: '请输入详细地址', trigger: 'blur' }],
}

async function load() {
  loading.value = true
  try {
    addresses.value = (await getAddresses()) || []
  } catch {
    addresses.value = []
  } finally {
    loading.value = false
  }
}

function resetForm() {
  Object.assign(form, { receiverName: '', phone: '', region: '', detail: '', isDefault: false })
  formRef.value?.clearValidate()
}

function openAdd() {
  editing.value = null
  resetForm()
  dialogVisible.value = true
}

function openEdit(addr) {
  editing.value = addr
  Object.assign(form, {
    receiverName: addr.receiverName,
    phone: addr.phone,
    region: addr.region,
    detail: addr.detail,
    isDefault: !!addr.isDefault,
  })
  dialogVisible.value = true
}

async function save() {
  if (saving.value || !(await formRef.value.validate().catch(() => false))) return
  saving.value = true
  try {
    if (editing.value) {
      await updateAddress(editing.value.id, { ...form })
    } else {
      await addAddress({ ...form })
    }
    ElMessage.success('已保存')
    dialogVisible.value = false
    await load()
  } catch {
  } finally {
    saving.value = false
  }
}

async function setDefault(addr) {
  try {
    await setDefaultAddress(addr.id)
    ElMessage.success('已设为默认')
    await load()
  } catch {}
}

async function remove(addr) {
  try {
    await ElMessageBox.confirm('确认删除该收货地址？', '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deleteAddress(addr.id)
    ElMessage.success('已删除')
    await load()
  } catch {}
}

onMounted(load)
</script>

<style scoped>
.address-container {
  max-width: 760px;
  margin: 0 auto;
}

.heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  margin-bottom: 20px;
}

.heading h1 {
  margin: 0;
  font-size: 28px;
}

.state {
  min-height: 240px;
}

.address-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.address-item :deep(.el-card__body) {
  padding: 16px 18px;
}

.addr-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.addr-line {
  display: flex;
  align-items: center;
  gap: 10px;
}

.addr-detail {
  margin-top: 10px;
  color: #61736e;
}

.addr-actions {
  display: flex;
  gap: 4px;
}
</style>