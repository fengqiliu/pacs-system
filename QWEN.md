# PACS 医学影像系统 - QWEN.md

## 项目概述

**PACS (Picture Archiving and Communication System)** 医学影像系统是一个基于 Spring Boot 3 + React 18 的全栈应用，用于医疗影像的存储、管理和查看。

### 技术架构

```
┌─────────────────────────────────────────────────────────┐
│                      Frontend                            │
│   React 18 + TypeScript + Vite + Ant Design 5           │
│   Cornerstone.js (DICOM 查看)                            │
└─────────────────────────────────────────────────────────┘
                          ↕ HTTP/REST
┌─────────────────────────────────────────────────────────┐
│                      Backend                             │
│   Spring Boot 3.4.3 + Java 21                            │
│   Spring Data JPA | Spring Security | JWT                │
│   dcm4che 5.32.1 (DICOM 处理)                            │
└─────────────────────────────────────────────────────────┘
                   ↕              ↕
           ┌──────────┐    ┌──────────┐
           │  MySQL   │    │  Redis   │
           │    8.0   │    │   6.0+   │
           └──────────┘    └──────────┘
```

## 目录结构

```
pacs-system/
├── backend/                 # 后端 Spring Boot 项目
│   ├── src/main/java/com/pacs/system/
│   │   ├── PacsSystemApplication.java    # 启动类
│   │   ├── config/                       # 配置类
│   │   │   ├── BusinessException.java
│   │   │   └── GlobalExceptionHandler.java
│   │   ├── controller/                   # REST 控制器
│   │   │   ├── AuthController.java
│   │   │   ├── PatientController.java
│   │   │   ├── StudyController.java
│   │   │   └── DicomController.java
│   │   ├── service/                      # 业务逻辑
│   │   │   ├── PatientService.java
│   │   │   └── StudyService.java
│   │   ├── repository/                   # 数据访问层
│   │   │   ├── PatientRepository.java
│   │   │   ├── StudyRepository.java
│   │   │   ├── SeriesRepository.java
│   │   │   ├── InstanceRepository.java
│   │   │   └── UserRepository.java
│   │   ├── entity/                       # JPA 实体
│   │   │   ├── Patient.java
│   │   │   ├── Study.java
│   │   │   ├── Series.java
│   │   │   ├── Instance.java
│   │   │   └── User.java
│   │   ├── dto/                          # 数据传输对象
│   │   │   ├── ApiResponse.java
│   │   │   ├── SysErrorCode.java
│   │   │   └── ...
│   │   └── dicom/                        # DICOM 处理
│   │       ├── DicomService.java
│   │       ├── DicomScpService.java
│   │       └── DicomMetadata.java
│   └── src/main/resources/
│       └── application.yml               # 配置文件
│
├── frontend/                # 前端 React 项目
│   ├── src/
│   │   ├── main.tsx                    # 入口文件
│   │   ├── App.tsx                     # 根组件
│   │   ├── components/                 # 通用组件
│   │   │   └── Layout.tsx
│   │   ├── pages/                      # 页面组件
│   │   │   ├── LoginPage.tsx
│   │   │   ├── StudyListPage.tsx
│   │   │   ├── StudyDetailPage.tsx
│   │   │   ├── PatientListPage.tsx
│   │   │   ├── ImageViewerPage.tsx
│   │   │   └── ReportPage.tsx
│   │   ├── services/                   # API 服务
│   │   │   ├── request.ts
│   │   │   └── api.ts
│   │   ├── utils/                      # 工具函数
│   │   │   ├── index.ts
│   │   │   └── cornerstone.ts
│   │   └── styles/                     # 样式文件
│   │       └── index.css
│   ├── package.json
│   └── vite.config.ts
│
└── docs/                    # 项目文档
    ├── DATABASE.md          # 数据库设计
    └── API.md               # API 接口文档
```

## 构建和运行

### 后端

```bash
cd backend

# 配置数据库 (编辑 src/main/resources/application.yml)
# 创建数据库：CREATE DATABASE pacs_db;

# 启动开发服务器
./gradlew bootRun
# Windows: gradlew.bat bootRun

# 构建生产包
./gradlew build
```

**端口**: 8080  
**API 地址**: `http://localhost:8080/api`  
**DICOM SCP 端口**: 11112

### 前端

```bash
cd frontend

# 安装依赖
npm install

# 启动开发服务器
npm run dev

# 构建生产包
npm run build
```

**端口**: 3000  
**访问地址**: `http://localhost:3000`

## 核心功能

### 1. 患者管理
- 患者列表查询（支持关键词搜索）
- 患者档案管理
- 检查历史追踪

### 2. 检查管理
- 检查列表查询（支持多条件筛选）
- 检查详情查看
- 序列和实例管理

### 3. DICOM 处理
- DICOM 文件上传（支持 C-STORE）
- DICOM 元数据提取
- DICOM 转 PNG/JPEG
- DICOM 匿名化

### 4. 报告管理
- 报告编写（支持富文本）
- 报告审核
- 报告发布

### 5. 图像查看 (TODO: 完整集成 Cornerstone.js)
- 序列浏览
- 图像缩放/平移
- 窗宽窗位调整
- 测量工具

## 开发规范

遵循用户定义的 [后端工程规范](../../Desktop/后端工程规范.md)：

### API 返回体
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

### 统一错误码
| Code | HTTP | 说明 |
|------|------|------|
| `0` | 200 | 成功 |
| `SYS_000_0001` | 500 | 系统异常 |
| `SYS_000_0002` | 400 | 参数错误 |
| `SYS_000_0003` | 401 | 未认证 |
| `SYS_000_0009` | 504 | 超时 |

### 日志规范
- 结构化输出 (JSON)
- 必须包含：`traceId`, `service`, `env`, `level`, `timestamp`

## 默认配置

### 数据库
```yaml
spring:
  datasource:
    url: jdbc:mysql://localhost:3306/pacs_db
    username: root
    password: root
```

### DICOM
```yaml
dicom:
  ae-title: PACS_SERVER
  port: 11112
  storage-path: D:/dicom-storage
```

### 默认账号
```
用户名：admin
密码：admin
```

## 待办事项

- [ ] 完整的 JWT 认证实现
- [ ] Cornerstone.js 完整集成（DICOM 查看器）
- [ ] 用户权限管理
- [ ] 报告模板管理
- [ ] DICOM 打印支持
- [ ] 工作列表 (MWL) 支持
- [ ] 存储承诺 (Storage Commitment)

## 相关文档

- [README.md](../README.md) - 项目说明
- [DATABASE.md](DATABASE.md) - 数据库设计
- [API.md](API.md) - API 接口文档

---

*最后更新：2026 年 2 月 24 日*
