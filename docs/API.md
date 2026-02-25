# API 接口文档

## 统一响应格式

所有 API 接口返回统一的 JSON 格式：

```json
{
  "success": true,
  "code": "0",
  "message": "OK",
  "data": {},
  "traceId": "a1b2c3d4e5",
  "timestamp": 1736666666666
}
```

### 字段说明

| 字段 | 类型 | 说明 |
|------|------|------|
| success | boolean | 业务是否成功 |
| code | string | 业务错误码，成功为 "0" |
| message | string | 面向用户的简要信息 |
| data | object/array/null | 业务数据 |
| traceId | string | 链路追踪 ID |
| timestamp | number | 服务端毫秒时间戳 |

---

## 认证接口

### 1. 用户登录

```
POST /api/auth/login
```

**请求体：**
```json
{
  "username": "admin",
  "password": "admin123",
  "rememberMe": true
}
```

**响应：**
```json
{
  "success": true,
  "code": "0",
  "data": {
    "accessToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
    "tokenType": "Bearer",
    "expiresIn": 86400,
    "user": {
      "id": 1,
      "username": "admin",
      "realName": "管理员",
      "email": "admin@example.com",
      "role": "ADMIN"
    }
  }
}
```

### 2. 用户登出

```
POST /api/auth/logout
Authorization: Bearer {token}
```

### 3. 获取当前用户

```
GET /api/auth/me
Authorization: Bearer {token}
```

---

## 患者接口

### 1. 患者列表

```
GET /api/patients
```

**查询参数：**
| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| page | int | 否 | 页码，默认 0 |
| size | int | 否 | 每页数量，默认 20 |
| keyword | string | 否 | 搜索关键词 |

**响应：**
```json
{
  "success": true,
  "data": {
    "content": [
      {
        "id": 1,
        "patientId": "P001",
        "patientName": "张三",
        "patientSex": "M",
        "patientBirthDate": "19800101",
        "patientAge": "44 岁",
        "phone": "13800138000",
        "studyCount": 5
      }
    ],
    "totalElements": 100,
    "totalPages": 5,
    "size": 20,
    "number": 0
  }
}
```

### 2. 患者详情

```
GET /api/patients/{id}
```

### 3. 根据患者 ID 查询

```
GET /api/patients/pid/{patientId}
```

### 4. 创建/更新患者

```
POST /api/patients
```

**请求体：**
```json
{
  "patientId": "P001",
  "patientName": "张三",
  "patientSex": "M",
  "patientBirthDate": "19800101",
  "phone": "13800138000",
  "address": "北京市朝阳区"
}
```

### 5. 删除患者

```
DELETE /api/patients/{id}
```

---

## 检查接口

### 1. 检查列表

```
GET /api/studies
```

**查询参数：**
| 参数 | 类型 | 必填 | 说明 |
|------|------|------|------|
| page | int | 否 | 页码 |
| size | int | 否 | 每页数量 |
| patientId | string | 否 | 患者 ID |
| patientName | string | 否 | 患者姓名 |
| studyDate | string | 否 | 检查日期 (yyyyMMdd) |
| modality | string | 否 | 模态类型 |
| reportStatus | string | 否 | 报告状态 |

**响应：**
```json
{
  "success": true,
  "data": {
    "content": [
      {
        "id": 1,
        "studyInstanceUid": "1.2.3.4.5.6.7.8.9",
        "patientId": "P001",
        "patientName": "张三",
        "studyDate": "20260224",
        "studyTime": "103000",
        "modalitiesInStudy": "CT",
        "studyDescription": "胸部 CT 平扫",
        "reportStatus": "DRAFT",
        "seriesList": [
          {
            "id": 1,
            "seriesInstanceUid": "1.2.3.4.5.6.7.8.9.1",
            "seriesNumber": 1,
            "modality": "CT",
            "seriesDescription": "胸部轴位",
            "instanceCount": 120
          }
        ]
      }
    ]
  }
}
```

### 2. 检查详情

```
GET /api/studies/{id}
```

### 3. 根据 Study UID 查询

```
GET /api/studies/uid/{studyInstanceUid}
```

### 4. 患者的所有检查

```
GET /api/studies/patient/{patientId}
```

### 5. 更新报告

```
PUT /api/studies/{id}/report
```

**请求体：**
```json
{
  "reportContent": "检查所见：...\n诊断意见：..."
}
```

### 6. 提交报告

```
POST /api/studies/{id}/submit?doctorName=医生姓名
```

---

## DICOM 接口

### 1. 上传 DICOM 文件

```
POST /api/dicom/upload
Content-Type: multipart/form-data
```

**请求：**
```
file: (binary)
```

**响应：**
```json
{
  "success": true,
  "data": {
    "filePath": "/storage/P001/20260224/xxx/yyy/zzz.dcm",
    "metadata": {
      "patientId": "P001",
      "patientName": "张三",
      "modality": "CT",
      "studyDate": "20260224",
      "seriesDescription": "胸部轴位"
    }
  }
}
```

### 2. 获取 DICOM 图像

```
GET /api/dicom/image?path=/storage/xxx.dcm&format=png
```

**响应：** 图像二进制数据 (PNG/JPEG)

### 3. 获取 DICOM 元数据

```
GET /api/dicom/metadata?path=/storage/xxx.dcm
```

**响应：**
```json
{
  "success": true,
  "data": {
    "patientId": "P001",
    "patientName": "张三",
    "patientSex": "M",
    "modality": "CT",
    "studyDate": "20260224",
    "studyTime": "103000",
    "seriesNumber": 1,
    "instanceNumber": 1,
    "rows": 512,
    "columns": 512
  }
}
```

### 4. 匿名化 DICOM

```
POST /api/dicom/anonymize
Content-Type: multipart/form-data
```

### 5. 列出 DICOM 文件

```
GET /api/dicom/list?patientId=P001
```

---

## 错误码

### 系统错误

| Code | HTTP | 说明 |
|------|------|------|
| 0 | 200 | 成功 |
| SYS_000_0001 | 500 | 系统异常 |
| SYS_000_0002 | 400 | 参数错误 |
| SYS_000_0003 | 401 | 未认证 |
| SYS_000_0004 | 403 | 无权限 |
| SYS_000_0005 | 404 | 资源不存在 |
| SYS_000_0009 | 504 | 超时 |

### 业务错误

| Code | 说明 |
|------|------|
| PAT_002_0001 | 患者不存在 |
| STD_003_0001 | 检查不存在 |
| SER_004_0001 | 序列不存在 |
| DCM_005_0001 | DICOM 文件解析失败 |
| DCM_005_0002 | DICOM 文件不存在 |

---

## 分页响应格式

所有列表接口返回统一分页格式：

```json
{
  "content": [],
  "totalElements": 100,
  "totalPages": 5,
  "size": 20,
  "number": 0,
  "first": true,
  "last": false,
  "empty": false
}
```
