import axios from 'axios'

const api = axios.create({
  baseURL: 'http://localhost:8080/api',
  timeout: 300000 // 推理可能较慢，5分钟超时
})

export default api
