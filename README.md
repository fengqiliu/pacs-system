# PACS 医学影像系统

> 基于 Spring Boot 3 + React 18 的医学影像存档与通信系统

## 项目简介

PACS (Picture Archiving and Communication System) 医学影像系统是一个用于医疗影像管理的全栈应用，支持 DICOM 图像的存储、查看、管理和报告功能。

## 技术栈

### 后端
- **Java 21** + **Spring Boot 3.4.3**
- **Spring Data JPA** - 数据持久化
- **Spring Security** + **JWT** - 认证授权
- **dcm4che 5.32.1** - DICOM 图像处理
- **MySQL 8.0** / **PostgreSQL** - 数据库
- **Redis** - 缓存

### 前端
- **React 18** + **TypeScript**
- **Vite 5** - 构建工具
- **Ant Design 5** - UI 组件库
- **React Router 6** - 路由管理
- **Cornerstone.js** - 医学图像查看
- **Axios** - HTTP 客户端
- **Zustand** - 状态管理

## 项目结构

```
pacs-system/
├── backend/                 # 后端 Spring Boot 项目
│   ├── src/main/
│   │   ├── java/com/pacs/system/
│   │   │   ├── config/      # 配置类
│   │   │   ├── controller/  # REST 控制器
│   │   │   ├── service/     # 业务逻辑
│   │   │   ├── repository/  # 数据访问层
│   │   │   ├── entity/      # JPA 实体
│   │   │   ├── dto/         # 数据传输对象
│   │   │   └── dicom/       # DICOM 处理
│   │   └── resources/
│   │       └── application.yml
│   └── build.gradle
│
├── frontend/                # 前端 React 项目
│   ├── src/
│   │   ├── components/      # 通用组件
│   │   ├── pages/           # 页面组件
│   │   ├── services/        # API 服务
│   │   ├── utils/           # 工具函数
│   │   ├── styles/          # 样式文件
│   │   └── types/           # TypeScript 类型
│   ├── package.json
│   └── vite.config.ts
│
└── docs/                    # 项目文档
```

## 快速开始

### 环境要求

- JDK 21+
- Node.js 18+
- MySQL 8.0+ 或 PostgreSQL 14+
- Redis 6.0+

### 1. 克隆项目

```bash
cd E:\Workspace\Qwen Code\pacs-system
```

### 2. 后端启动

```bash
# 进入后端目录
cd backend

# 配置数据库（编辑 application.yml）
# 创建数据库
mysql -u root -p -e "CREATE DATABASE pacs_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"

# 启动服务
./gradlew bootRun
# Windows:
gradlew.bat bootRun
```

后端服务将在 `http://localhost:8080` 启动

### 3. 前端启动

```bash
# 进入前端目录
cd frontend

# 安装依赖
npm install

# 启动开发服务器
npm run dev
```

前端服务将在 `http://localhost:3000` 启动

## 核心功能

### 1. 患者管理
- 患者信息查询
- 患者档案管理
- 检查历史追踪

### 2. 检查管理
- 检查列表查询
- 检查详情查看
- 序列和实例管理

### 3. DICOM 图像处理
- DICOM 文件上传 (C-STORE)
- DICOM 元数据提取
- DICOM 转 PNG/JPEG
- DICOM 匿名化

### 4. 报告管理
- 报告编写
- 报告审核
- 报告发布

### 5. 图像查看
- 序列浏览
- 图像缩放/平移
- 窗宽窗位调整
- 测量工具 (长度、角度、ROI)

## API 接口

### 认证接口
| 方法 | 路径 | 描述 |
|------|------|------|
| POST | /api/auth/login | 用户登录 |
| POST | /api/auth/logout | 用户登出 |
| GET | /api/auth/me | 获取当前用户 |

### 患者接口
| 方法 | 路径 | 描述 |
|------|------|------|
| GET | /api/patients | 患者列表 |
| GET | /api/patients/{id} | 患者详情 |
| POST | /api/patients | 创建患者 |
| DELETE | /api/patients/{id} | 删除患者 |

### 检查接口
| 方法 | 路径 | 描述 |
|------|------|------|
| GET | /api/studies | 检查列表 |
| GET | /api/studies/{id} | 检查详情 |
| PUT | /api/studies/{id}/report | 更新报告 |
| POST | /api/studies/{id}/submit | 提交报告 |

### DICOM 接口
| 方法 | 路径 | 描述 |
|------|------|------|
| POST | /api/dicom/upload | 上传 DICOM |
| GET | /api/dicom/image | 获取图像 |
| GET | /api/dicom/metadata | 获取元数据 |

## 数据库设计

### 主要表结构

```sql
-- 患者表
CREATE TABLE patient (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    patient_id VARCHAR(64) NOT NULL,
    patient_name VARCHAR(256),
    patient_sex VARCHAR(8),
    patient_birth_date VARCHAR(16),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 检查表
CREATE TABLE study (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    study_instance_uid VARCHAR(128) NOT NULL UNIQUE,
    patient_id VARCHAR(64) NOT NULL,
    study_date VARCHAR(16),
    study_description VARCHAR(512),
    report_status INT DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 序列表
CREATE TABLE series (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    series_instance_uid VARCHAR(128) NOT NULL UNIQUE,
    study_instance_uid VARCHAR(128) NOT NULL,
    modality VARCHAR(16) NOT NULL,
    instance_count INT DEFAULT 0
);

-- 实例表
CREATE TABLE instance (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    sop_instance_uid VARCHAR(128) NOT NULL UNIQUE,
    series_instance_uid VARCHAR(128) NOT NULL,
    file_path VARCHAR(1024),
    file_size BIGINT
);
```

## DICOM 配置

### SCP 配置 (接收图像)

在 `application.yml` 中配置：

```yaml
dicom:
  ae-title: PACS_SERVER
  port: 11112
  storage-path: D:/dicom-storage
```

### 模态设备配置

在 CT/MR 等设备上配置：
- **AE Title**: PACS_SERVER
- **Host**: 服务器 IP
- **Port**: 11112

## 开发规范

遵循 [后端工程规范.md](../../Desktop/后端工程规范.md) 中的标准：

- 统一 API 返回体格式
- 统一错误码规范
- 日志结构化输出
- 超时和线程池配置

## 默认账号

```
用户名：admin
密码：admin
```

## 注意事项

1. **DICOM 存储路径** 需要有写权限
2. **端口 11112** 用于 DICOM 通信，需确保未被占用
3. **生产环境** 请修改 JWT 密钥和数据库密码
4. **Cornerstone.js** 需要额外安装相关依赖以支持 DICOM 查看

## 后续开发

- [ ] 完整的 JWT 认证实现
- [ ] Cornerstone.js 完整集成
- [ ] 报告模板管理
- [ ] 用户权限管理
- [ ] DICOM 打印支持
- [ ] 工作列表 (MWL) 支持
- [ ] 存储承诺 (Storage Commitment)

## License

MIT
