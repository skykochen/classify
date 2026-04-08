<script setup>
import { ref, computed, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import api from './api.js'

const folderPath = ref('')
const modelPath = ref('')
const images = ref([])
const classes = ref([])
const loading = ref(false)
const inferLoading = ref(false)
const organizeLoading = ref(false)
const previewUrl = ref('')
const previewVisible = ref(false)
const activeFolder = ref('')

// 文件输入框引用
const folderInputRef = ref(null)
const modelInputRef = ref(null)

// 文件浏览器相关
const folderBrowserVisible = ref(false)
const modelBrowserVisible = ref(false)
const currentBrowserPath = ref('')
const browserItems = ref([])
const browserParentPath = ref(null)
const browserLoading = ref(false)
const browserMode = ref('folder') // 'folder' 或 'model'

// 处理文件夹选择
function handleFolderSelect(e) {
  const files = e.target.files
  if (files.length > 0) {
    // 尝试获取绝对路径（Electron环境）
    const filePath = files[0].path
    if (filePath) {
      // 获取文件夹路径（去掉文件名）
      const lastSlash = filePath.lastIndexOf('\\')
      const lastForwardSlash = filePath.lastIndexOf('/')
      const lastSep = Math.max(lastSlash, lastForwardSlash)
      if (lastSep > 0) {
        folderPath.value = filePath.substring(0, lastSep)
        ElMessage.success('已选择文件夹: ' + folderPath.value)
        // 自动导入
        importFolder()
      }
    } else {
      // 浏览器环境无法获取绝对路径，显示提示
      ElMessage.warning('浏览器限制：无法获取绝对路径，请手动输入文件夹路径')
      // 显示选择的文件名作为参考
      const fileNames = Array.from(files).slice(0, 3).map(f => f.name).join(', ')
      if (files.length > 3) {
        ElMessage.info(`选择了 ${files.length} 个文件，例如: ${fileNames}...`)
      } else {
        ElMessage.info(`选择了 ${files.length} 个文件: ${fileNames}`)
      }
    }
  }
}

// 处理模型文件选择
function handleModelSelect(e) {
  const files = e.target.files
  if (files.length > 0) {
    const filePath = files[0].path
    if (filePath) {
      modelPath.value = filePath
      ElMessage.success('已选择模型: ' + filePath)
    } else {
      // 浏览器环境无法获取绝对路径
      ElMessage.warning('浏览器限制：无法获取绝对路径，请手动输入模型文件路径')
      ElMessage.info('您选择的文件: ' + files[0].name)
    }
  }
}

// 打开文件夹选择器（使用后端文件浏览器）
function openFolderPicker() {
  browserMode.value = 'folder'
  folderBrowserVisible.value = true
  openBrowser('')
}

// 打开模型文件选择器（使用后端文件浏览器）
function openModelPicker() {
  browserMode.value = 'model'
  modelBrowserVisible.value = true
  openBrowser('')
}

// 磁盘列表
const drives = ref([])
const isRootLevel = ref(false)

// 加载磁盘列表
async function loadDrives() {
  try {
    const res = await api.get('/images/drives')
    drives.value = res.data
  } catch (e) {
    console.error('加载磁盘列表失败:', e)
  }
}

// 打开文件浏览器
async function openBrowser(path) {
  browserLoading.value = true
  try {
    // 空路径表示显示磁盘列表
    if (!path) {
      await loadDrives()
      isRootLevel.value = true
      currentBrowserPath.value = '此电脑'
      browserParentPath.value = null
      browserItems.value = drives.value.map(drive => ({
        name: drive.name,
        path: drive.path,
        isDirectory: true,
        size: 0
      }))
      browserLoading.value = false
      return
    }

    const res = await api.get('/images/browse', { params: { path } })
    currentBrowserPath.value = res.data.currentPath
    browserParentPath.value = res.data.parentPath
    browserItems.value = res.data.items.sort((a, b) => {
      // 文件夹排在前面
      if (a.isDirectory && !b.isDirectory) return -1
      if (!a.isDirectory && b.isDirectory) return 1
      return a.name.localeCompare(b.name)
    })
    isRootLevel.value = false
  } catch (e) {
    ElMessage.error('浏览文件夹失败: ' + (e.response?.data?.message || e.message))
  } finally {
    browserLoading.value = false
  }
}

// 返回此电脑（磁盘列表）
function showDrives() {
  openBrowser('')
}

// 选择当前浏览的文件夹
function selectCurrentFolder() {
  folderPath.value = currentBrowserPath.value
  folderBrowserVisible.value = false
  ElMessage.success('已选择文件夹: ' + currentBrowserPath.value)
}

// 选择模型文件
function selectModelFile(item) {
  if (item.isDirectory) {
    openBrowser(item.path)
  } else {
    modelPath.value = item.path
    modelBrowserVisible.value = false
    ElMessage.success('已选择模型: ' + item.path)
  }
}

// 双击进入文件夹
function onBrowserItemDblClick(item) {
  if (item.isDirectory) {
    openBrowser(item.path)
  }
}

// 单击选中文件夹
function onBrowserItemClick(item) {
  if (browserMode.value === 'folder' && item.isDirectory) {
    // 单击即可选择该文件夹
    currentBrowserPath.value = item.path
  }
}

// 分页相关
const currentPage = ref(1)
const pageSize = 24

// 跳过的文件列表
const skippedFiles = ref([])
const skippedDialogVisible = ref(false)

// 分页后的图片
const paginatedImages = computed(() => {
  const start = (currentPage.value - 1) * pageSize
  const end = start + pageSize
  return images.value.slice(start, end)
})

// 总页数
const totalPages = computed(() => Math.ceil(images.value.length / pageSize))

// 处理页码变化
function handlePageChange(page) {
  currentPage.value = page
  // 滚动到顶部
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

async function importFolder() {
  if (!folderPath.value) {
    ElMessage.warning('请输入文件夹路径')
    return
  }
  loading.value = true
  try {
    // 将反斜杠转换为正斜杠，避免 JSON 转义问题
    const normalizedPath = folderPath.value.replace(/\\/g, '/')
    const res = await api.post('/images/import', { folderPath: normalizedPath })
    if (res.data.success) {
      ElMessage.success(`导入成功，新增 ${res.data.count} 张图片`)
      activeFolder.value = folderPath.value
      // 重置分页
      currentPage.value = 1
      // 导入成功后加载该文件夹的图片
      await loadImagesByFolder(folderPath.value)
    } else {
      ElMessage.error(res.data.message)
    }
  } catch (e) {
    ElMessage.error(e.response?.data?.message || '导入失败')
  } finally {
    loading.value = false
  }
}

async function loadImagesByFolder(path) {
  if (!path) return
  try {
    // 将反斜杠转换为正斜杠
    const normalizedPath = path.replace(/\\/g, '/')
    const res = await api.get('/images/folder', { params: { path: normalizedPath } })
    images.value = res.data
  } catch (e) {
    ElMessage.error('加载图片列表失败')
  }
}

async function loadClasses() {
  if (!modelPath.value) {
    ElMessage.warning('请输入模型路径')
    return
  }
  try {
    const res = await api.get('/inference/classes', { params: { modelPath: modelPath.value } })
    if (res.data.success) {
      classes.value = res.data.classes
      ElMessage.success(`加载模型类别成功，共 ${classes.value.length} 类`)
    } else {
      ElMessage.error(res.data.message)
    }
  } catch (e) {
    ElMessage.error(e.response?.data?.message || '加载类别失败')
  }
}

async function runInference() {
  if (!modelPath.value) {
    ElMessage.warning('请输入模型路径')
    return
  }
  inferLoading.value = true
  skippedFiles.value = []
  try {
    // 将反斜杠转换为正斜杠
    const normalizedModelPath = modelPath.value.replace(/\\/g, '/')
    const normalizedFolderPath = activeFolder.value ? activeFolder.value.replace(/\\/g, '/') : ''
    const payload = { modelPath: normalizedModelPath }
    const res = normalizedFolderPath
      ? await api.post('/inference/run-folder?folderPath=' + encodeURIComponent(normalizedFolderPath), payload)
      : await api.post('/inference/run', payload)
    if (res.data.success) {
      // 处理跳过的文件
      if (res.data.skipped && res.data.skipped.length > 0) {
        skippedFiles.value = res.data.skipped
        skippedDialogVisible.value = true
        ElMessage.warning(`推理完成，但跳过了 ${res.data.skipped.length} 个无效文件`)
      } else {
        ElMessage.success(res.data.message + `（处理 ${res.data.count} 张）`)
      }
      // 重新加载当前文件夹图片
      if (activeFolder.value) {
        await loadImagesByFolder(activeFolder.value)
      }
    } else {
      ElMessage.error(res.data.message)
    }
  } catch (e) {
    ElMessage.error(e.response?.data?.message || '推理失败')
  } finally {
    inferLoading.value = false
  }
}

async function updateLabel(item) {
  try {
    const res = await api.post('/images/label', {
      id: item.id,
      manualLabel: item.manualLabel,
      organizeFiles: true
    })
    if (!res.data.success) {
      ElMessage.error(res.data.message)
    }
  } catch (e) {
    ElMessage.error('标签保存失败')
  }
}

async function organizeAll() {
  if (!activeFolder.value) {
    ElMessage.warning('请先导入一个文件夹')
    return
  }
  organizeLoading.value = true
  try {
    // 将反斜杠转换为正斜杠
    const normalizedPath = activeFolder.value.replace(/\\/g, '/')
    const res = await api.post('/images/organize', { folderPath: normalizedPath })
    if (res.data.success) {
      ElMessage.success('文件整理完成')
      // 重新加载当前文件夹图片
      await loadImagesByFolder(activeFolder.value)
    } else {
      ElMessage.error(res.data.message)
    }
  } catch (e) {
    ElMessage.error(e.response?.data?.message || '整理失败')
  } finally {
    organizeLoading.value = false
  }
}

function openPreview(url) {
  // 点击图片时查看原图：直接用后端缩略图的原始大图？这里简化用 originalPath 拼 file 协议
  // 但originalPath是本地绝对路径，前端无法直接访问。我们先尝试用后端提供的缩略图放大，
  // 或者构造一个后端接口来读取原图。为简化，先用缩略图，因为thumbnailator生成的300px也够看。
  // 更好的方式是直接指向 localhost:8080/thumbnails/xxx
  previewUrl.value = 'http://localhost:8080' + url
  previewVisible.value = true
}

// 图片加载错误处理
function handleImageError(e) {
  e.target.src = 'data:image/svg+xml,%3Csvg xmlns="http://www.w3.org/2000/svg" width="300" height="180"%3E%3Crect width="300" height="180" fill="%23f0f0f0"/%3E%3Ctext x="50%25" y="50%25" text-anchor="middle" dy=".3em" fill="%23999"%3E图片加载失败%3C/text%3E%3C/svg%3E'
}

// 页面加载时不自动加载图片，需要用户先输入文件夹路径
onMounted(() => {
  // 可以在这里加载历史文件夹列表或其他初始化操作
})
</script>

<template>
  <div class="app-container">
    <el-card class="toolbar" shadow="never">
      <!-- 第一行：图片路径及加载 -->
      <el-row :gutter="12" align="middle">
        <el-col :span="14">
          <el-input v-model="folderPath" placeholder="输入图片文件夹绝对路径，如 H:\\data\\images" clearable />
        </el-col>
        <el-col :span="5">
          <el-button type="primary" :loading="loading" @click="importFolder" style="width: 100%">导入文件夹</el-button>
        </el-col>
        <el-col :span="5">
          <el-button @click="openFolderPicker" style="width: 100%">浏览...</el-button>
          <!-- 隐藏的文件夹选择输入框 -->
          <input
            ref="folderInputRef"
            type="file"
            webkitdirectory
            directory
            style="display: none"
            @change="handleFolderSelect"
          />
        </el-col>
      </el-row>

      <!-- 第二行：模型路径、加载类别及推理 -->
      <el-row :gutter="12" align="middle" style="margin-top: 12px;">
        <el-col :span="10">
          <el-input v-model="modelPath" placeholder="输入 .pt 模型绝对路径" clearable />
        </el-col>
        <el-col :span="4">
          <el-button @click="openModelPicker" style="width: 100%">浏览...</el-button>
          <!-- 隐藏的模型文件选择输入框 -->
          <input
            ref="modelInputRef"
            type="file"
            accept=".pt,.pth,.onnx,.engine"
            style="display: none"
            @change="handleModelSelect"
          />
        </el-col>
        <el-col :span="3">
          <el-button @click="loadClasses" :disabled="!modelPath" style="width: 100%">加载类别</el-button>
        </el-col>
        <el-col :span="4">
          <el-button type="success" :loading="inferLoading" @click="runInference" :disabled="!modelPath" style="width: 100%">开始推理</el-button>
        </el-col>
        <el-col :span="3">
          <el-button type="warning" :loading="organizeLoading" @click="organizeAll" style="width: 100%">一键整理</el-button>
        </el-col>
      </el-row>

      <!-- 类别标签显示 -->
      <el-row v-if="classes.length" :gutter="8" style="margin-top: 10px;">
        <el-col>
          <el-tag v-for="(c, idx) in classes" :key="idx" style="margin-right: 6px;">{{ c }}</el-tag>
        </el-col>
      </el-row>

      <!-- 当前文件夹显示 -->
      <el-row v-if="activeFolder" :gutter="8" style="margin-top: 10px;">
        <el-col>
          <el-tag type="info">当前: {{ activeFolder }}</el-tag>
        </el-col>
      </el-row>
    </el-card>

    <!-- 图片统计 -->
    <el-row v-if="images.length > 0" style="margin-bottom: 10px;">
      <el-col>
        <el-tag type="info">共 {{ images.length }} 张图片</el-tag>
        <el-tag type="success" style="margin-left: 8px;">每页 {{ pageSize }} 张</el-tag>
        <el-tag type="warning" style="margin-left: 8px;">共 {{ totalPages }} 页</el-tag>
      </el-col>
    </el-row>

    <div class="image-grid">
      <el-row :gutter="16">
        <el-col
          v-for="img in paginatedImages"
          :key="img.id"
          :xs="12"
          :sm="8"
          :md="6"
          :lg="4"
          style="margin-bottom: 16px;"
        >
          <el-card :body-style="{ padding: '8px' }" shadow="hover">
            <img
              :src="'http://localhost:8080' + img.thumbnailPath"
              class="thumb"
              @click="openPreview(img.thumbnailPath)"
              @error="handleImageError"
              alt="thumb"
            />
            <div class="info">
              <div class="filename" :title="img.fileName">{{ img.fileName }}</div>
              <el-tag v-if="img.predictedLabel" size="small" type="success" style="margin-right: 4px;">
                预测: {{ img.predictedLabel }} ({{ (img.confidence * 100).toFixed(1) }}%)
              </el-tag>
              <el-tag v-else size="small" type="info">未推理</el-tag>
            </div>
            <div class="label-select">
              <el-select
                v-model="img.manualLabel"
                placeholder="手动标签"
                clearable
                size="small"
                style="width: 100%;"
                @change="updateLabel(img)"
              >
                <el-option
                  v-for="cls in classes"
                  :key="cls"
                  :label="cls"
                  :value="cls"
                />
              </el-select>
            </div>
          </el-card>
        </el-col>
      </el-row>

      <!-- 分页组件 -->
      <el-row v-if="images.length > pageSize" justify="center" style="margin-top: 20px;">
        <el-col :span="24" style="text-align: center;">
          <el-pagination
            v-model:current-page="currentPage"
            :page-size="pageSize"
            :total="images.length"
            layout="prev, pager, next, jumper"
            @current-change="handlePageChange"
          />
        </el-col>
      </el-row>
    </div>

    <el-dialog v-model="previewVisible" width="80%" top="5vh" align-center>
      <img :src="previewUrl" style="width: 100%; display: block;" />
    </el-dialog>

    <!-- 跳过文件提示对话框 -->
    <el-dialog
      v-model="skippedDialogVisible"
      title="推理完成 - 存在跳过的文件"
      width="600px"
      top="10vh"
    >
      <div style="margin-bottom: 12px;">
        <el-tag type="warning">成功处理 {{ images.filter(i => i.inferred).length }} 张</el-tag>
        <el-tag type="danger" style="margin-left: 8px;">跳过 {{ skippedFiles.length }} 张</el-tag>
      </div>
      <div class="skipped-list">
        <div
          v-for="(file, idx) in skippedFiles"
          :key="idx"
          class="skipped-item"
        >
          <el-icon><Warning /></el-icon>
          <div class="skipped-info">
            <div class="skipped-path" :title="file.path">{{ file.path }}</div>
            <div class="skipped-reason">{{ file.reason }}</div>
          </div>
        </div>
      </div>
      <template #footer>
        <el-button @click="skippedDialogVisible = false">关闭</el-button>
        <el-button type="primary" @click="skippedDialogVisible = false">确定</el-button>
      </template>
    </el-dialog>

    <!-- 文件夹浏览器对话框 -->
    <el-dialog
      v-model="folderBrowserVisible"
      title="选择图片文件夹"
      width="700px"
      top="10vh"
    >
      <div class="browser-header">
        <el-input v-model="currentBrowserPath" readonly>
          <template #prepend>当前路径</template>
        </el-input>
      </div>
      <div class="browser-toolbar">
        <el-button size="small" @click="showDrives" :disabled="isRootLevel">
          <el-icon><Monitor /></el-icon>
          此电脑
        </el-button>
      </div>
      <div class="browser-list" v-loading="browserLoading">
        <div
          v-if="!isRootLevel"
          class="browser-item"
          @click="browserParentPath ? openBrowser(browserParentPath) : showDrives()"
        >
          <el-icon><ArrowUp /></el-icon>
          <span>.. ({{ browserParentPath ? '上级目录' : '返回此电脑' }})</span>
        </div>
        <div
          v-for="item in browserItems.filter(i => i.isDirectory)"
          :key="item.path"
          class="browser-item folder"
          :class="{ selected: currentBrowserPath === item.path }"
          @click="onBrowserItemClick(item)"
          @dblclick="onBrowserItemDblClick(item)"
        >
          <el-icon><Folder /></el-icon>
          <span>{{ item.name }}</span>
        </div>
      </div>
      <template #footer>
        <el-button @click="folderBrowserVisible = false">取消</el-button>
        <el-button type="primary" @click="selectCurrentFolder" :disabled="isRootLevel">选择此文件夹</el-button>
      </template>
    </el-dialog>

    <!-- 模型文件浏览器对话框 -->
    <el-dialog
      v-model="modelBrowserVisible"
      title="选择模型文件"
      width="700px"
      top="10vh"
    >
      <div class="browser-header">
        <el-input v-model="currentBrowserPath" readonly>
          <template #prepend>当前路径</template>
        </el-input>
      </div>
      <div class="browser-toolbar">
        <el-button size="small" @click="showDrives" :disabled="isRootLevel">
          <el-icon><Monitor /></el-icon>
          此电脑
        </el-button>
      </div>
      <div class="browser-list" v-loading="browserLoading">
        <div
          v-if="browserParentPath"
          class="browser-item"
          @click="openBrowser(browserParentPath)"
        >
          <el-icon><ArrowUp /></el-icon>
          <span>.. (上级目录)</span>
        </div>
        <div
          v-for="item in browserItems"
          :key="item.path"
          class="browser-item"
          :class="{
            folder: item.isDirectory,
            selected: modelPath === item.path,
            'model-file': !item.isDirectory && (item.name.endsWith('.pt') || item.name.endsWith('.pth'))
          }"
          @click="item.isDirectory ? onBrowserItemClick(item) : selectModelFile(item)"
          @dblclick="onBrowserItemDblClick(item)"
        >
          <el-icon v-if="item.isDirectory"><Folder /></el-icon>
          <el-icon v-else><Document /></el-icon>
          <span>{{ item.name }}</span>
          <el-tag v-if="!item.isDirectory && (item.name.endsWith('.pt') || item.name.endsWith('.pth'))"
                  size="small" type="success" style="margin-left: 8px;">模型</el-tag>
        </div>
      </div>
      <template #footer>
        <el-button @click="modelBrowserVisible = false">取消</el-button>
        <span class="dialog-footer-text">双击文件或点击选择</span>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.app-container {
  padding: 16px;
  background: #f5f7fa;
  min-height: 100vh;
}
.toolbar {
  margin-bottom: 16px;
}
.image-grid {
  background: #fff;
  padding: 16px;
  border-radius: 4px;
}
.thumb {
  width: 100%;
  height: 180px;
  object-fit: cover;
  border-radius: 4px;
  cursor: pointer;
  display: block;
}
.info {
  margin-top: 8px;
}
.filename {
  font-size: 12px;
  color: #606266;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  margin-bottom: 4px;
}
.label-select {
  margin-top: 6px;
}

.browser-header {
  margin-bottom: 8px;
}

.browser-toolbar {
  margin-bottom: 8px;
  padding: 8px;
  background-color: #f5f7fa;
  border-radius: 4px;
}

.browser-list {
  max-height: 400px;
  overflow-y: auto;
  border: 1px solid #dcdfe6;
  border-radius: 4px;
}

.browser-item {
  display: flex;
  align-items: center;
  padding: 10px 12px;
  cursor: pointer;
  border-bottom: 1px solid #ebeef5;
  transition: background-color 0.2s;
}

.browser-item:hover {
  background-color: #f5f7fa;
}

.browser-item.selected {
  background-color: #ecf5ff;
  color: #409eff;
}

.browser-item.folder {
  color: #e6a23c;
}

.browser-item.model-file {
  color: #67c23a;
}

.browser-item i {
  margin-right: 8px;
  font-size: 16px;
}

.dialog-footer-text {
  color: #909399;
  font-size: 12px;
  margin-right: 12px;
}

.skipped-list {
  max-height: 400px;
  overflow-y: auto;
  border: 1px solid #ebeef5;
  border-radius: 4px;
  padding: 12px;
}

.skipped-item {
  display: flex;
  align-items: flex-start;
  padding: 10px 0;
  border-bottom: 1px solid #ebeef5;
}

.skipped-item:last-child {
  border-bottom: none;
}

.skipped-item i {
  margin-right: 8px;
  color: #f56c6c;
  font-size: 16px;
  margin-top: 2px;
}

.skipped-info {
  flex: 1;
}

.skipped-path {
  font-size: 13px;
  color: #606266;
  word-break: break-all;
  margin-bottom: 4px;
}

.skipped-reason {
  font-size: 12px;
  color: #909399;
}
</style>
