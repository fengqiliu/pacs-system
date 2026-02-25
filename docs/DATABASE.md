# 数据库设计文档

## 实体关系图

```
┌─────────────┐       ┌─────────────┐
│   Patient   │       │    User     │
├─────────────┤       ├─────────────┤
│ id          │       │ id          │
│ patient_id  │       │ username    │
│ patient_name│       │ password    │
│ patient_sex │       │ real_name   │
│ ...         │       │ role        │
└──────┬──────┘       │ ...         │
       │              └─────────────┘
       │ 1
       │
       │ N
       ▼
┌─────────────┐
│    Study    │
├─────────────┤
│ id          │
│ study_uid   │
│ patient_id  │
│ study_date  │
│ modality    │
│ report_...  │
└──────┬──────┘
       │
       │ 1
       │
       │ N
       ▼
┌─────────────┐
│   Series    │
├─────────────┤
│ id          │
│ series_uid  │
│ study_uid   │
│ modality    │
│ description │
└──────┬──────┘
       │
       │ 1
       │
       │ N
       ▼
┌─────────────┐
│  Instance   │
├─────────────┤
│ id          │
│ sop_uid     │
│ series_uid  │
│ file_path   │
│ file_size   │
└─────────────┘
```

## 表结构详情

### 1. patient (患者表)

| 字段 | 类型 | 说明 |
|------|------|------|
| id | BIGINT | 主键 |
| patient_id | VARCHAR(64) | 患者 ID (索引) |
| patient_name | VARCHAR(256) | 患者姓名 |
| patient_name_pinyin | VARCHAR(256) | 姓名拼音 |
| patient_sex | VARCHAR(8) | 性别 (M/F/O) |
| patient_birth_date | VARCHAR(16) | 出生日期 (yyyyMMdd) |
| patient_age | VARCHAR(16) | 年龄 |
| phone | VARCHAR(32) | 电话 |
| address | VARCHAR(512) | 地址 |
| id_card | VARCHAR(64) | 身份证号 |
| insurance_card | VARCHAR(64) | 医保卡号 |
| created_at | TIMESTAMP | 创建时间 |
| updated_at | TIMESTAMP | 更新时间 |

### 2. study (检查表)

| 字段 | 类型 | 说明 |
|------|------|------|
| id | BIGINT | 主键 |
| study_instance_uid | VARCHAR(128) | Study UID (唯一索引) |
| patient_id | VARCHAR(64) | 患者 ID (索引) |
| patient_name | VARCHAR(256) | 患者姓名 |
| patient_sex | VARCHAR(8) | 性别 |
| patient_birth_date | VARCHAR(16) | 出生日期 |
| study_date | VARCHAR(16) | 检查日期 |
| study_time | VARCHAR(16) | 检查时间 |
| study_description | VARCHAR(512) | 检查描述 |
| institution_name | VARCHAR(256) | 机构名称 |
| modalities_in_study | VARCHAR(64) | 模态类型 |
| accession_number | VARCHAR(128) | 申请号 |
| requesting_physician | VARCHAR(256) | 申请医生 |
| performing_physician | VARCHAR(256) | 执行医生 |
| report_status | INT | 报告状态 (0-未报告，1-草稿，2-已审核，3-已发布) |
| report_content | TEXT | 报告内容 |
| audit_doctor | VARCHAR(128) | 审核医生 |
| audit_time | TIMESTAMP | 审核时间 |
| status | INT | 状态 (0-正常，1-已删除) |
| created_at | TIMESTAMP | 创建时间 |
| updated_at | TIMESTAMP | 更新时间 |

### 3. series (序列表)

| 字段 | 类型 | 说明 |
|------|------|------|
| id | BIGINT | 主键 |
| series_instance_uid | VARCHAR(128) | Series UID (唯一索引) |
| study_instance_uid | VARCHAR(128) | Study UID (索引) |
| series_number | INT | 序列号 |
| series_description | VARCHAR(512) | 序列描述 |
| modality | VARCHAR(16) | 模态类型 |
| series_date | VARCHAR(16) | 序列日期 |
| series_time | VARCHAR(16) | 序列时间 |
| body_part_examined | VARCHAR(128) | 检查部位 |
| manufacturer | VARCHAR(256) | 制造商 |
| station_name | VARCHAR(256) | 设备名称 |
| instance_count | INT | 实例数量 |
| status | INT | 状态 |
| created_at | TIMESTAMP | 创建时间 |
| updated_at | TIMESTAMP | 更新时间 |

### 4. instance (实例表)

| 字段 | 类型 | 说明 |
|------|------|------|
| id | BIGINT | 主键 |
| sop_instance_uid | VARCHAR(128) | SOP UID (唯一索引) |
| sop_class_uid | VARCHAR(128) | SOP Class UID |
| series_instance_uid | VARCHAR(128) | Series UID (索引) |
| instance_number | INT | 实例号 |
| file_path | VARCHAR(1024) | 文件存储路径 |
| file_size | BIGINT | 文件大小 |
| rows | INT | 图像高度 |
| columns | INT | 图像宽度 |
| samples_per_pixel | INT | 每样本像素数 |
| bits_allocated | INT | 每样本位数 |
| thumbnail_path | VARCHAR(1024) | 缩略图路径 |
| status | INT | 状态 |
| created_at | TIMESTAMP | 创建时间 |
| updated_at | TIMESTAMP | 更新时间 |

### 5. sys_user (用户表)

| 字段 | 类型 | 说明 |
|------|------|------|
| id | BIGINT | 主键 |
| username | VARCHAR(64) | 用户名 (唯一索引) |
| password | VARCHAR(256) | 密码 (加密) |
| real_name | VARCHAR(128) | 真实姓名 |
| email | VARCHAR(256) | 邮箱 |
| phone | VARCHAR(32) | 手机号 |
| department | VARCHAR(128) | 部门 |
| role | VARCHAR(32) | 角色 (ADMIN/DOCTOR/TECHNICIAN/VIEWER) |
| status | INT | 状态 (0-正常，1-锁定，2-禁用) |
| last_login_time | TIMESTAMP | 最后登录时间 |
| last_login_ip | VARCHAR(64) | 最后登录 IP |
| created_at | TIMESTAMP | 创建时间 |
| updated_at | TIMESTAMP | 更新时间 |

## 索引设计

```sql
-- 患者表索引
CREATE INDEX idx_patient_id ON patient(patient_id);
CREATE INDEX idx_patient_name ON patient(patient_name);
CREATE INDEX idx_patient_birth_date ON patient(patient_birth_date);

-- 检查表索引
CREATE UNIQUE INDEX idx_study_uid ON study(study_instance_uid);
CREATE INDEX idx_patient_id ON study(patient_id);
CREATE INDEX idx_study_date ON study(study_date);
CREATE INDEX idx_accession_number ON study(accession_number);

-- 序列表索引
CREATE UNIQUE INDEX idx_series_uid ON series(series_instance_uid);
CREATE INDEX idx_study_uid ON series(study_instance_uid);
CREATE INDEX idx_modality ON series(modality);

-- 实例表索引
CREATE UNIQUE INDEX idx_sop_uid ON instance(sop_instance_uid);
CREATE INDEX idx_series_uid ON instance(series_instance_uid);
CREATE INDEX idx_file_path ON instance(file_path);

-- 用户表索引
CREATE UNIQUE INDEX idx_username ON sys_user(username);
CREATE INDEX idx_department ON sys_user(department);
```

## 数据字典

### 模态类型 (Modality)

| 代码 | 说明 |
|------|------|
| CT | 计算机断层扫描 |
| MR | 磁共振成像 |
| CR | 计算机 X 线摄影 |
| DR | 数字 X 线摄影 |
| US | 超声 |
| NM | 核医学 |
| MG | 乳腺 X 线 |
| DX | 数字 X 射线 |
| RF | 射频成像 |
| XA | X 射线血管造影 |
| PT | 正电子发射断层扫描 |

### 报告状态

| 值 | 状态 | 说明 |
|----|------|------|
| 0 | NONE | 未报告 |
| 1 | DRAFT | 草稿 |
| 2 | AUDITED | 已审核 |
| 3 | PUBLISHED | 已发布 |
