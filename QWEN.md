# PACS 医学影像系统 - QWEN.md

## 项目概述

**PACS (Picture Archiving and Communication System) 医学影像系统** 是一个基于 Spring Boot 3 + React 18 的全栈应用，用于医疗影像的存储、管理和查看。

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

### 技术栈详情

| 层级 | 技术 | 版本 |
|------|------|------|
| **后端** | Java | 21 |
| | Spring Boot | 3.4.3 |
| | Spring Data JPA | - |
| | Spring Security | - |
| | JWT | 0.12.5 |
| | dcm4che (DICOM) | 5.32.1 |
| | Lombok | - |
| **前端** | React | 18.3.1 |
| | TypeScript | 5.6.3 |
| | Vite | 5.4.10 |
| | Ant Design | 5.22.0 |
| | React Router | 6.28.0 |
| | Cornerstone.js | 2.6.1 |
| | Axios | 1.7.7 |
| | Zustand | 5.0.1 |
| **数据库** | MySQL | 8.0+ |
| | PostgreSQL | 14+ (可选) |
| **缓存** | Redis | 6.0+ |

---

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
│   │   │   ├── AuthController.java       # 认证接口
│   │   │   ├── PatientController.java    # 患者接口
│   │   │   ├── StudyController.java      # 检查接口
│   │   │   └── DicomController.java      # DICOM 接口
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
│   │   │   ├── Patient.java              # 患者实体
│   │   │   ├── Study.java                # 检查实体
│   │   │   ├── Series.java               # 序列实体
│   │   │   ├── Instance.java             # 实例实体
│   │   │   └── User.java                 # 用户实体
│   │   ├── dto/                          # 数据传输对象
│   │   │   ├── ApiResponse.java          # 统一响应体
│   │   │   ├── SysErrorCode.java         # 错误码定义
│   │   │   ├── PatientDTO.java
│   │   │   ├── StudyDTO.java
│   │   │   ├── SeriesDTO.java
│   │   │   ├── InstanceDTO.java
│   │   │   ├── LoginRequest.java
│   │   │   └── LoginResponse.java
│   │   ├── dicom/                        # DICOM 处理
│   │   │   ├── DicomService.java
│   │   │   ├── DicomScpService.java
│   │   │   └── DicomMetadata.java
│   │   └── config/                       # 配置类
│   │       ├── SecurityConfig.java
│   │       ├── CorsConfig.java
│   │       └── JwtConfig.java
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
│   │   │   ├── LoginPage.tsx           # 登录页
│   │   │   ├── StudyListPage.tsx       # 检查列表
│   │   │   ├── StudyDetailPage.tsx     # 检查详情
│   │   │   ├── PatientListPage.tsx     # 患者列表
│   │   │   ├── ImageViewerPage.tsx     # 图像查看
│   │   │   └── ReportPage.tsx          # 报告页面
│   │   ├── services/                   # API 服务
│   │   │   ├── request.ts              # HTTP 请求封装
│   │   │   └── api.ts                  # API 接口定义
│   │   ├── utils/                      # 工具函数
│   │   │   ├── index.ts
│   │   │   └── cornerstone.ts          # Cornerstone 工具
│   │   ├── types/                      # TypeScript 类型定义
│   │   └── styles/                     # 样式文件
│   │       └── index.css
│   ├── package.json
│   ├── tsconfig.json
│   └── vite.config.ts
│
└── docs/                    # 项目文档
    ├── 产品 PRD 文档.md        # 产品需求文档
    ├── API.md                # API 接口文档
    └── DATABASE.md           # 数据库设计
```

---

## 构建和运行

### 环境要求

- **JDK**: 21+
- **Node.js**: 18+
- **MySQL**: 8.0+ 或 PostgreSQL 14+
- **Redis**: 6.0+

### 后端

```bash
cd backend

# 1. 配置数据库（编辑 src/main/resources/application.yml）
# 创建数据库：
# mysql -u root -p -e "CREATE DATABASE pacs_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"

# 2. 启动开发服务器
./gradlew bootRun
# Windows: gradlew.bat bootRun

# 3. 构建生产包
./gradlew build

# 4. 运行测试
./gradlew test
```

**端口**: 8080  
**API 地址**: `http://localhost:8080/api`  
**DICOM SCP 端口**: 11112

### 前端

```bash
cd frontend

# 1. 安装依赖
npm install

# 2. 启动开发服务器
npm run dev

# 3. 构建生产包
npm run build

# 4. 预览生产构建
npm run preview

# 5. 代码检查
npm run lint
```

**端口**: 3000  
**访问地址**: `http://localhost:3000`

---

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

### 5. 图像查看
- 序列浏览
- 图像缩放/平移
- 窗宽窗位调整
- 测量工具（长度、角度、ROI）

---

## 开发规范

### API 返回体格式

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

### 统一错误码

| Code | HTTP | 说明 |
|------|------|------|
| `0` | 200 | 成功 |
| `SYS_000_0001` | 500 | 系统异常 |
| `SYS_000_0002` | 400 | 参数错误 |
| `SYS_000_0003` | 401 | 未认证 |
| `SYS_000_0004` | 403 | 无权限 |
| `SYS_000_0005` | 404 | 资源不存在 |
| `SYS_000_0009` | 504 | 超时 |

### 日志规范

- 结构化输出 (JSON)
- 必须包含：`traceId`, `service`, `env`, `level`, `timestamp`

### 代码风格

**后端 (Java)**:
- 使用 Lombok 简化代码
- 遵循 Spring Boot 最佳实践
- 实体类使用 JPA 注解

**前端 (TypeScript)**:
- 严格模式 (`strict: true`)
- 使用 `@/` 路径别名
- ESLint 代码检查

---

## 默认配置

### 数据库配置

```yaml
spring:
  datasource:
    url: jdbc:mysql://localhost:3306/pacs_db
    username: root
    password: root
```

### DICOM 配置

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

---

## 配置说明

| 配置项 | 默认值 | 说明 |
|--------|--------|------|
| 后端端口 | 8080 | API 服务端口 |
| 前端端口 | 3000 | 开发服务器端口 |
| DICOM SCP 端口 | 11112 | DICOM C-STORE 接收端口 |
| 数据库地址 | localhost:3306 | MySQL 地址 |
| Redis 地址 | localhost:6379 | Redis 地址 |
| JWT 过期时间 | 86400000ms | 24 小时 |

---

## 待办事项

### P0 - 核心必备
- [ ] 完整的 JWT 认证实现
- [ ] Cornerstone.js 完整集成（窗宽窗位、测量工具）
- [ ] 用户权限管理 (RBAC)
- [ ] 报告模板管理
- [ ] 报告 PDF 导出
- [ ] 电子签名集成
- [ ] 微信小程序开发

### P1 - 建立竞争力
- [ ] AI 辅助诊断集成（肺结节/骨折/脑出血）
- [ ] 危急值提醒
- [ ] 医生端 App
- [ ] 语音输入报告
- [ ] 历史对比功能
- [ ] 远程会诊

### P2 - 高级功能
- [ ] MPR 多平面重建
- [ ] 3D 重建 (VR/MIP)
- [ ] 工作列表 (MWL) 支持
- [ ] 存储承诺 (Storage Commitment)
- [ ] 统计分析模块
- [ ] 图像质控 AI

---

## 相关文档

- [README.md](README.md) - 项目说明
- [docs/产品 PRD 文档.md](docs/产品 PRD 文档.md) - 产品需求文档
- [docs/DATABASE.md](docs/DATABASE.md) - 数据库设计
- [docs/API.md](docs/API.md) - API 接口文档

---

*最后更新：2026 年 3 月 9 日*
