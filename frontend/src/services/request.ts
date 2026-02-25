import axios, { type AxiosInstance, type AxiosRequestConfig } from 'axios'
import { message } from 'antd'

// API 基础 URL
const BASE_URL = '/api'

// 创建 axios 实例
const request: AxiosInstance = axios.create({
  baseURL: BASE_URL,
  timeout: 30000,
  headers: {
    'Content-Type': 'application/json',
  },
})

// 请求拦截器
request.interceptors.request.use(
  (config) => {
    // 添加 token
    const token = localStorage.getItem('access_token')
    if (token) {
      config.headers.Authorization = `Bearer ${token}`
    }
    return config
  },
  (error) => {
    return Promise.reject(error)
  }
)

// 响应拦截器
request.interceptors.response.use(
  (response) => {
    const res = response.data
    
    // 如果响应码不是成功状态
    if (res.code !== '0' && res.code !== 0) {
      message.error(res.message || '请求失败')
      
      // 401: 未授权，跳转到登录页
      if (res.code === 'SYS_000_0003') {
        localStorage.removeItem('access_token')
        window.location.href = '/login'
      }
      
      return Promise.reject(new Error(res.message || '请求失败'))
    }
    
    return res
  },
  (error) => {
    console.error('请求错误:', error)
    message.error(error.message || '网络错误')
    return Promise.reject(error)
  }
)

// 封装请求方法
export function get<T = any>(url: string, config?: AxiosRequestConfig): Promise<T> {
  return request.get(url, config).then((res) => res.data)
}

export function post<T = any>(url: string, data?: any, config?: AxiosRequestConfig): Promise<T> {
  return request.post(url, data, config).then((res) => res.data)
}

export function put<T = any>(url: string, data?: any, config?: AxiosRequestConfig): Promise<T> {
  return request.put(url, data, config).then((res) => res.data)
}

export function del<T = any>(url: string, config?: AxiosRequestConfig): Promise<T> {
  return request.delete(url, config).then((res) => res.data)
}

export default request
