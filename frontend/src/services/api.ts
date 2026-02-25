import { get, post, put, del } from './request'

// API 类型定义
export interface ApiResponse<T> {
  success: boolean
  code: string
  message: string
  data: T
  traceId: string
  timestamp: number
}

export interface PageResult<T> {
  content: T[]
  totalElements: number
  totalPages: number
  size: number
  number: number
  first: boolean
  last: boolean
  empty: boolean
}

// ============ 认证相关 ============

export interface LoginParams {
  username: string
  password: string
  rememberMe?: boolean
}

export interface UserInfo {
  id: number
  username: string
  realName: string
  email: string
  role: string
}

export interface LoginResult {
  accessToken: string
  tokenType: string
  expiresIn: number
  user: UserInfo
}

export const authApi = {
  login: (data: LoginParams) => post<ApiResponse<LoginResult>>('/auth/login', data),
  logout: () => post<ApiResponse<void>>('/auth/logout'),
  getCurrentUser: () => get<ApiResponse<UserInfo>>('/auth/me'),
}

// ============ 患者相关 ============

export interface Patient {
  id: number
  patientId: string
  patientName: string
  patientSex: string
  patientBirthDate: string
  patientAge: string
  phone: string
  address: string
  studyCount?: number
}

export interface PatientQuery {
  page?: number
  size?: number
  keyword?: string
}

export const patientApi = {
  getList: (params: PatientQuery) => get<ApiResponse<PageResult<Patient>>>('/patients', { params }),
  getById: (id: number) => get<ApiResponse<Patient>>(`/patients/${id}`),
  getByPatientId: (patientId: string) => get<ApiResponse<Patient>>(`/patients/pid/${patientId}`),
  save: (data: Patient) => post<ApiResponse<Patient>>('/patients', data),
  delete: (id: number) => del<ApiResponse<void>>(`/patients/${id}`),
}

// ============ 检查相关 ============

export interface Series {
  id: number
  seriesInstanceUid: string
  studyInstanceUid: string
  seriesNumber: number
  seriesDescription: string
  modality: string
  modalityName: string
  seriesDate: string
  seriesTime: string
  bodyPartExamined: string
  manufacturer: string
  stationName: string
  instanceCount: number
  instances?: Instance[]
}

export interface Instance {
  id: number
  sopInstanceUid: string
  sopClassUid: string
  seriesInstanceUid: string
  instanceNumber: number
  filePath: string
  fileSize: number
  fileSizeFormatted: string
  rows: number
  columns: number
  dimension: string
  createdAt: string
}

export interface Study {
  id: number
  studyInstanceUid: string
  patientId: string
  patientName: string
  patientSex: string
  patientBirthDate: string
  studyDate: string
  studyTime: string
  studyDescription: string
  institutionName: string
  modalitiesInStudy: string
  accessionNumber: string
  requestingPhysician: string
  performingPhysician: string
  reportStatus: string
  reportContent: string
  auditDoctor: string
  auditTime: string
  createdAt: string
  seriesList: Series[]
}

export interface StudyQuery {
  page?: number
  size?: number
  patientId?: string
  patientName?: string
  studyDate?: string
  modality?: string
  reportStatus?: string
}

export const studyApi = {
  getList: (params: StudyQuery) => get<ApiResponse<PageResult<Study>>>('/studies', { params }),
  getById: (id: number) => get<ApiResponse<Study>>(`/studies/${id}`),
  getByUid: (uid: string) => get<ApiResponse<Study>>(`/studies/uid/${uid}`),
  getByPatientId: (patientId: string) => get<ApiResponse<Study[]>>(`/studies/patient/${patientId}`),
  updateReport: (id: number, reportContent: string) =>
    put<ApiResponse<Study>>(`/studies/${id}/report`, { reportContent }),
  submitReport: (id: number, doctorName: string) =>
    post<ApiResponse<Study>>(`/studies/${id}/submit?doctorName=${doctorName}`),
}

// ============ DICOM 相关 ============

export interface DicomUploadResult {
  filePath: string
  metadata: any
}

export const dicomApi = {
  upload: (file: File) => {
    const formData = new FormData()
    formData.append('file', file)
    return post<ApiResponse<DicomUploadResult>>('/dicom/upload', formData, {
      headers: { 'Content-Type': 'multipart/form-data' },
    })
  },
  getImage: (path: string, format: string = 'png') =>
    get(`/dicom/image`, { params: { path, format }, responseType: 'blob' }),
  getMetadata: (path: string) => get<ApiResponse<any>>('/dicom/metadata', { params: { path } }),
  listFiles: (patientId: string) => get<ApiResponse<string[]>>('/dicom/list', { params: { patientId } }),
}
