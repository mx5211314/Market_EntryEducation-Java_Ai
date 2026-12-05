<template>
  <div class="profile-page">
    <div class="pg-grid">
        <div class="page-card card-me">
          <el-upload
            class="avatar-uploader"
            action="/api/upload"
            accept="image/jpeg,image/png"
            :disabled="profileLoading || !profileLoaded || savingProfile || avatarUploading"
            :show-file-list="false"
            :headers="uploadHeaders"
            :on-success="handleAvatarSuccess"
            :on-error="handleAvatarError"
            :before-upload="beforeAvatarUpload">
            <img v-if="profile.avatar" :src="profile.avatar" class="avatar-img" alt="当前头像，点击更换" />
            <div v-else class="avatar-placeholder">{{ avatarUploading ? '上传中…' : '上传头像' }}</div>
          </el-upload>
          <h3 class="me-name">{{ profile.nickname || profile.username || '用户' }}</h3>
          <p class="me-sign">{{ profile.signature || '还没有个性签名' }}</p>
          <p class="avatar-tip" role="status">{{ avatarUploading ? '正在上传并保存头像…' : '点击头像更换（jpg/png，不超过 5MB）' }}</p>
        </div>

        <div class="page-card card-profile">
          <h2>个人资料</h2>
          <div v-if="profileError" class="load-error" role="alert">
            <p>{{ profileError }}</p>
            <el-button :loading="profileLoading" @click="loadProfile">重新加载个人资料</el-button>
          </div>
          <p v-if="profileLoading && !profileLoaded" class="study-empty" role="status">正在加载个人资料…</p>
          <el-form v-if="profileLoaded" label-width="72px" class="profile-form" :disabled="savingProfile || avatarUploading || profileLoading" @submit.prevent="saveProfile()">
            <el-form-item label="用户名">
              <el-input :model-value="profile.username" disabled />
            </el-form-item>
            <el-form-item label="昵称">
              <el-input v-model="profile.nickname" maxlength="50" />
            </el-form-item>
            <el-form-item label="手机号">
              <el-input v-model="profile.phone" placeholder="请输入手机号" inputmode="tel" autocomplete="tel" maxlength="11" />
            </el-form-item>
            <el-form-item label="性别">
              <el-radio-group v-model="profile.gender">
                <el-radio label="男">男</el-radio>
                <el-radio label="女">女</el-radio>
                <el-radio label="保密">保密</el-radio>
              </el-radio-group>
            </el-form-item>
            <el-form-item label="年龄">
              <el-input-number v-model="profile.age" :min="18" :max="100" />
            </el-form-item>
            <el-form-item label="个性签名">
              <el-input v-model="profile.signature" type="textarea" :rows="2" maxlength="255" show-word-limit />
            </el-form-item>
            <el-form-item>
              <el-button class="save-btn" type="primary" native-type="submit" :loading="savingProfile" :disabled="avatarUploading || profileLoading">{{ savingProfile ? '保存中…' : '保存修改' }}</el-button>
            </el-form-item>
          </el-form>
        </div>

        <div class="page-card card-study">
          <h2>学习进度</h2>
          <div v-if="studyError" class="load-error" role="alert">
            <p>{{ studyError }}</p>
            <span v-if="studyLoaded">已保留上次加载的学习记录。</span>
            <el-button :loading="studyLoading" @click="loadStudy">重新加载学习进度</el-button>
          </div>
          <p v-if="studyLoading && !studyLoaded" class="study-empty" role="status">正在加载学习进度…</p>
          <div v-else-if="studyLoaded" class="study-top" :aria-busy="studyLoading">
            <el-progress v-if="study.total > 0" type="circle" :width="96" :percentage="study.percent || 0" :color="progressColor" />
            <div class="study-num">
              <p v-if="study.total > 0" class="sn-main"><b>{{ study.readCount || 0 }}</b> / {{ study.total }} 篇</p>
              <p v-else class="study-empty">暂无已发布文章</p>
              <p v-if="study.total > 0" class="sn-tip">已读 / 知识库已发布总数</p>
            </div>
          </div>
        </div>

        <div class="page-card card-recent">
          <h2>最近阅读</h2>
          <p v-if="studyLoading && !studyLoaded" class="study-empty" role="status">正在加载阅读记录…</p>
          <div class="study-recent" v-if="study.recent?.length">
            <router-link
              v-for="item in study.recent"
              :key="item.articleId"
              class="sr-item"
              :to="'/knowledge/' + item.articleId">
              <span class="sr-title">{{ item.title }}</span>
              <span class="sr-cat" v-if="item.category">{{ item.category }}</span>
              <span class="sr-time">{{ shortTime(item.lastReadAt) }}</span>
            </router-link>
          </div>
          <p class="study-empty" v-else-if="studyLoaded">还没有阅读记录，<router-link to="/knowledge">去知识库看看</router-link></p>
          <p class="study-empty" v-else-if="studyError">阅读记录暂时无法显示，请重试加载学习进度。</p>
        </div>

        <div class="page-card card-password">
          <h2>修改密码</h2>
          <el-form label-width="72px" :disabled="savingPassword" @submit.prevent="changePassword">
            <el-form-item label="旧密码">
              <el-input
                v-model="passwordForm.oldPassword"
                type="password"
                autocomplete="current-password"
                show-password />
            </el-form-item>
            <el-form-item label="新密码">
              <el-input
                v-model="passwordForm.newPassword"
                type="password"
                autocomplete="new-password"
                show-password />
            </el-form-item>
            <el-form-item>
              <el-button class="save-btn" type="primary" native-type="submit" :loading="savingPassword">{{ savingPassword ? '修改中…' : '修改密码' }}</el-button>
            </el-form-item>
          </el-form>
        </div>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted, onBeforeUnmount } from 'vue'
import axios from 'axios'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { getStudyStats } from '@/api/frontend'

const router = useRouter()
const profile = ref({})
const passwordForm = ref({ oldPassword: '', newPassword: '' })
const study = ref({})
const profileLoading = ref(true)
const profileLoaded = ref(false)
const profileError = ref('')
const studyLoading = ref(true)
const studyLoaded = ref(false)
const studyError = ref('')
const savingProfile = ref(false)
const savingPassword = ref(false)
const avatarUploading = ref(false)
let profileRequest = 0
let studyRequest = 0

const uploadHeaders = { Authorization: 'Bearer ' + (sessionStorage.getItem('token') || '') }

const handleAvatarSuccess = async (res) => {
  if (res?.errno !== 0 || !res.data?.url) {
    ElMessage.error(res?.msg || '上传失败')
    avatarUploading.value = false
    return
  }
  const previousAvatar = profile.value.avatar
  profile.value.avatar = res.data.url
  // 上传只是把文件放到服务器，不写库；不顺手保存的话刷新一下头像又变回去了
  try {
    if (!await saveProfile('头像已更新')) profile.value.avatar = previousAvatar
  } finally {
    avatarUploading.value = false
  }
}

const beforeAvatarUpload = (file) => {
  if (avatarUploading.value || savingProfile.value || profileLoading.value || !profileLoaded.value) return false
  if (!['image/jpeg', 'image/png'].includes(file.type)) {
    ElMessage.error('请选择 JPG 或 PNG 图片')
    return false
  }
  if (file.size > 5 * 1024 * 1024) {
    ElMessage.error('图片不能超过 5MB')
    return false
  }
  avatarUploading.value = true
  return true
}
const handleAvatarError = () => {
  avatarUploading.value = false
  ElMessage.error('头像上传失败，请检查网络连接后重试')
}

const loadProfile = async () => {
  const requestId = ++profileRequest
  profileLoading.value = true
  profileError.value = ''
  try {
    const res = await axios.get('/api/user/profile')
    if (requestId !== profileRequest) return
    profile.value = res.data
    profileLoaded.value = true
  } catch (e) {
    if (requestId === profileRequest) profileError.value = '个人资料加载失败，请重试'
  } finally {
    if (requestId === profileRequest) profileLoading.value = false
  }
}

// 全局 axios 拦截器只处理 401，其它错误一律静默；不自己提示的话保存失败像是什么都没发生
const errText = (e, fallback) => e?.response?.data?.message || e?.message || fallback

// 顶栏的头像和昵称是从 sessionStorage 读的，保存完必须一起同步，否则要重新登录才变
const syncSession = (savedProfile) => {
  sessionStorage.setItem('nickname', savedProfile.nickname || '')
  const raw = sessionStorage.getItem('userInfo')
  if (!raw) return
  try {
    const info = JSON.parse(raw)
    info.nickname = savedProfile.nickname
    info.avatar = savedProfile.avatar || ''
    sessionStorage.setItem('userInfo', JSON.stringify(info))
    window.dispatchEvent(new Event('profile-updated'))
  } catch (e) {
    console.error('同步本地用户信息失败:', e)
  }
}

const saveProfile = async (message = '保存成功') => {
  if (savingProfile.value || profileLoading.value || !profileLoaded.value) return false
  if (profile.value.phone && !/^1[3-9][0-9]{9}$/.test(profile.value.phone)) {
    ElMessage.warning('请输入正确的手机号')
    return false
  }
  const savedProfile = { ...profile.value }
  savingProfile.value = true
  try {
    await axios.put('/api/user/profile', {
      nickname: savedProfile.nickname,
      gender: savedProfile.gender,
      age: savedProfile.age,
      signature: savedProfile.signature,
      phone: savedProfile.phone,
      avatar: savedProfile.avatar,
    })
    syncSession(savedProfile)
    ElMessage.success(message)
    return true
  } catch (e) {
    ElMessage.error(errText(e, '保存失败'))
    return false
  } finally {
    savingProfile.value = false
  }
}

const changePassword = async () => {
  if (savingPassword.value) return
  if (!passwordForm.value.oldPassword || !passwordForm.value.newPassword) {
    ElMessage.warning('请输入旧密码和新密码')
    return
  }
  if (passwordForm.value.newPassword.length < 6 || new Blob([passwordForm.value.newPassword]).size > 72) {
    ElMessage.warning('新密码至少6位，且 UTF-8 长度不能超过72字节')
    return
  }
  savingPassword.value = true
  try {
    await axios.put('/api/user/password', {
      oldPassword: passwordForm.value.oldPassword,
      newPassword: passwordForm.value.newPassword,
    })
    ElMessage.success('密码修改成功')
    passwordForm.value = { oldPassword: '', newPassword: '' }
  } catch (e) {
    ElMessage.error(errText(e, '密码修改失败'))
  } finally {
    savingPassword.value = false
  }
}

// 进度低的时候用暖色提醒，读完一半以上转绿
const progressColor = (percent) => {
  if (percent >= 60) return '#67c23a'
  if (percent >= 30) return '#409eff'
  return '#e6a23c'
}

const loadStudy = async () => {
  const requestId = ++studyRequest
  studyLoading.value = true
  studyError.value = ''
  try {
    const data = await getStudyStats()
    if (requestId !== studyRequest) return
    study.value = data || {}
    studyLoaded.value = true
  } catch (e) {
    if (requestId === studyRequest) studyError.value = '学习进度加载失败'
  } finally {
    if (requestId === studyRequest) studyLoading.value = false
  }
}

const goArticle = (id) => {
  if (id) router.push(`/knowledge/${id}`)
}

const shortTime = (v) => (v ? String(v).replace('T', ' ').slice(5, 16) : '')

onMounted(() => {
  loadProfile()
  loadStudy()
})
onBeforeUnmount(() => { profileRequest++; studyRequest++ })
</script>

<style scoped>
.profile-page {
  max-width: 1000px;
  margin: 0 auto;
}
.pg-grid {
  display: grid;
  grid-template-columns: 280px minmax(0, 1fr);
  grid-template-areas: 'me profile' 'study profile' '. recent' '. password';
  gap: 18px;
  align-items: start;
}
.card-me { grid-area: me; }
.card-study { grid-area: study; }
.card-profile { grid-area: profile; }
.card-recent { grid-area: recent; }
.card-password { grid-area: password; }
.page-card {
  background: #fff;
  min-width: 0;
  border: 1px solid var(--surface-border);
  border-radius: 16px;
  padding: 24px;
}
h2 {
  font-size: 17px;
  color: #333;
  margin: 0 0 18px;
}
.card-me {
  text-align: center;
}
.me-name {
  margin: 12px 0 0;
  font-size: 17px;
  font-weight: 700;
  color: var(--ink);
  overflow-wrap: anywhere;
}
.me-sign {
  margin: 6px 0 0;
  font-size: 13px;
  line-height: 1.6;
  color: #666;
  overflow-wrap: anywhere;
}
.avatar-uploader {
  display: inline-block;
}
.avatar-img {
  width: 96px;
  height: 96px;
  border-radius: 50%;
  object-fit: cover;
  border: 3px solid #fff;
  box-shadow: 0 4px 14px rgba(64, 158, 255, 0.18);
  cursor: pointer;
}
.avatar-placeholder {
  width: 96px;
  height: 96px;
  border-radius: 50%;
  border: 2px dashed rgba(64, 158, 255, 0.4);
  display: flex;
  align-items: center;
  justify-content: center;
  color: #409eff;
  font-size: 13px;
  cursor: pointer;
  background: rgba(255, 255, 255, 0.6);
}
.avatar-tip {
  color: var(--ink-muted);
  font-size: 12px;
  margin: 10px 0 0;
}
.profile-form {
  margin-bottom: 0;
}
.save-btn {
  min-height: 44px;
  padding: 10px 24px;
  border-radius: 8px;
}
/* 侧栏只有 300px，环形和数字竖排才不挤 */
.study-top {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}
.study-num {
  text-align: center;
}
.sn-main {
  font-size: 15px;
  color: #666;
  margin: 0 0 6px;
}
.sn-main b {
  font-size: 26px;
  font-weight: 800;
  color: #409eff;
  margin-right: 2px;
}
.sn-tip {
  font-size: 12px;
  color: #999;
  margin: 0;
}
.sr-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 10px;
  border-radius: 10px;
  min-height: 44px;
  cursor: pointer;
  transition: background 0.3s cubic-bezier(0.22, 1, 0.36, 1);
}
.sr-item:hover {
  background: rgba(64, 158, 255, 0.06);
}
.sr-item:hover .sr-title {
  color: #409eff;
}
.sr-item:focus-visible, .study-empty a:focus-visible { outline: 2px solid var(--primary-hover); outline-offset: 3px; }
.study-empty a { color: var(--primary-color); }
.sr-title {
  flex: 1;
  min-width: 0;
  font-size: 14px;
  color: #333;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  transition: color 0.3s ease;
}
.sr-cat {
  flex-shrink: 0;
  font-size: 12px;
  color: #67c23a;
  background: rgba(103, 194, 58, 0.1);
  border: 1px solid rgba(103, 194, 58, 0.2);
  border-radius: 6px;
  padding: 2px 9px;
}
.sr-time {
  flex-shrink: 0;
  font-size: 12px;
  color: #999;
}
.study-empty {
  margin: 0;
  font-size: 13px;
  color: var(--ink-muted);
}
.load-error {
  display: flex; flex-direction: column; align-items: flex-start; gap: 10px;
  padding: 14px; margin-bottom: 14px; border: 1px solid #e6d5b2;
  border-radius: 10px; background: #fffaf0; color: #805c20; font-size: 13px; line-height: 1.7;
}
@media (max-width: 900px) {
  .pg-grid {
    grid-template-columns: minmax(0, 1fr);
    grid-template-areas: 'me' 'profile' 'study' 'recent' 'password';
    gap: 14px;
  }
  .page-card { padding: 18px; }
  .card-me { display: grid; grid-template-columns: 64px minmax(0, 1fr); column-gap: 14px; text-align: left; align-items: center; }
  .avatar-uploader { grid-column: 1; grid-row: 1 / span 3; }
  .avatar-img, .avatar-placeholder { width: 64px; height: 64px; box-sizing: border-box; font-size: 12px; }
  .me-name, .me-sign, .avatar-tip { grid-column: 2; margin-top: 0; }
  .me-name { font-size: 16px; }
  .avatar-tip { margin-top: 3px; line-height: 1.6; }
  .study-top { flex-direction: row; justify-content: flex-start; gap: 20px; }
  .study-num { text-align: left; }
  .sr-item { flex-wrap: wrap; gap: 6px; }
  .sr-title { flex-basis: 100%; white-space: normal; }
}
</style>
