import axios from 'axios'
import { ElMessage } from 'element-plus'

// 创建公开API实例（无需登录）
const publicService = axios.create({
  baseURL: '/api',
  timeout: 30000,
})

// 游客仍可阅读；已登录时让后端识别用户并记录学习进度。
publicService.interceptors.request.use((config) => {
  const token = sessionStorage.getItem('token')
  if (token) {
    config.headers = config.headers || {}
    config.headers.Authorization = 'Bearer ' + token
  }
  return config
})

// 响应拦截器
publicService.interceptors.response.use(
  (response) => {
    const { data } = response
    if (response.config.responseType === 'blob' || response.config.responseType === 'arraybuffer') {
      return data
    }
    // 处理后端返回格式
    if (data && typeof data === 'object' && 'code' in data) {
      if (data.code === 200) {
        return data.data
      } else {
        const error = new Error(data.message || '请求失败')
        error.response = { ...response, status: data.code }
        if (!response.config.silentError) {
          ElMessage.error({ message: data.code === 401 || data.code === 403 ? '此内容需要登录后查看' : error.message, grouping: true })
        }
        return Promise.reject(error)
      }
    }
    return data
  },
  (error) => {
    if (error.config?.silentError) return Promise.reject(error)
    const status = error.response?.status
    if (status === 401 || status === 403) {
      ElMessage.error({ message: '此内容需要登录后查看', grouping: true })
    } else {
      // 后端全局异常处理带的中文 message 比 axios 自带的英文提示有用
      ElMessage.error({ message: error.response?.data?.message || error.message || '网络错误', grouping: true })
    }
    return Promise.reject(error)
  }
)

export default publicService
