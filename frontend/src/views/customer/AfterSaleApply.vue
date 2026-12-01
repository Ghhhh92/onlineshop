<template>
  <BuyerLayout>
    <div class="apply-container">
      <section class="heading">
        <h1>发起售后</h1>
        <p class="muted">针对订单明细提交问题申请，可上传最多 5 张 JPG / PNG 图片。</p>
      </section>

      <el-card shadow="never" class="form-card">
        <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="submit">
          <el-form-item label="申请标题" prop="title">
            <el-input v-model="form.title" maxlength="100" show-word-limit placeholder="例如：商品外观有瑕疵" />
          </el-form-item>
          <el-form-item label="问题描述" prop="description">
            <el-input
              v-model="form.description"
              type="textarea"
              :rows="5"
              maxlength="2000"
              show-word-limit
              placeholder="请描述商品问题、期望处理方式等"
            />
          </el-form-item>
          <el-form-item label="问题图片（选填，最多 5 张）">
            <input
              type="file"
              accept="image/jpeg,image/png"
              multiple
              :disabled="uploading"
              aria-label="上传售后图片"
              @change="upload"
            />
            <p class="muted">JPG / PNG，单张不超过 5MB。</p>
            <div v-if="form.images.length" class="image-list">
              <div v-for="(url, index) in form.images" :key="url" class="image-item">
                <el-image :src="url" fit="cover" class="preview" />
                <el-button link type="danger" @click="form.images.splice(index, 1)">移除</el-button>
              </div>
            </div>
          </el-form-item>
          <div class="actions">
            <el-button type="primary" native-type="submit" :loading="submitting" :disabled="uploading">
              提交申请
            </el-button>
            <el-button @click="$router.push('/customer/orders')">返回订单</el-button>
          </div>
        </el-form>
      </el-card>
    </div>
  </BuyerLayout>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import BuyerLayout from '@/components/BuyerLayout.vue'
import { uploadAfterSaleImage, createAfterSale } from '@/api/customer'

const route = useRoute()
const router = useRouter()
const orderItemId = Number(route.params.orderItemId)

const formRef = ref()
const uploading = ref(false)
const submitting = ref(false)
const form = reactive({
  title: '',
  description: '',
  images: [],
})

const rules = {
  title: [{ required: true, whitespace: true, message: '请输入申请标题', trigger: 'blur' }],
  description: [{ required: true, whitespace: true, message: '请输入问题描述', trigger: 'blur' }],
}

async function upload(event) {
  const files = [...event.target.files]
  event.target.value = ''
  if (files.length + form.images.length > 5) {
    ElMessage.warning('最多上传 5 张图片')
    return
  }
  if (files.some((file) => !['image/jpeg', 'image/png'].includes(file.type) || file.size > 5 * 1024 * 1024)) {
    ElMessage.warning('请选择不超过 5MB 的 JPG / PNG 图片')
    return
  }
  uploading.value = true
  try {
    for (const file of files) {
      const data = await uploadAfterSaleImage(file)
      if (data?.url) form.images.push(data.url)
    }
  } catch {
  } finally {
    uploading.value = false
  }
}

async function submit() {
  if (submitting.value || uploading.value || !(await formRef.value.validate().catch(() => false))) return
  submitting.value = true
  try {
    await createAfterSale({
      orderItemId,
      title: form.title.trim(),
      description: form.description.trim(),
      images: [...form.images],
    })
    ElMessage.success('售后申请已提交')
    router.push('/customer/after-sale')
  } catch {
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.apply-container {
  max-width: 720px;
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

.form-card :deep(.el-card__body) {
  padding: 22px;
}

.image-list {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  margin-top: 12px;
}

.image-item {
  display: flex;
  align-items: center;
  gap: 8px;
}

.preview {
  width: 88px;
  height: 88px;
  border-radius: 8px;
}

.actions {
  display: flex;
  gap: 10px;
  margin-top: 8px;
}
</style>