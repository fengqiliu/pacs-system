import { useState, useEffect } from 'react'
import { Table, Input, Select, DatePicker, Button, Space, Tag, Typography } from 'antd'
import { SearchOutlined, ReloadOutlined } from '@ant-design/icons'
import { studyApi, type Study, type StudyQuery } from '@/services/api'
import { REPORT_STATUS_MAP, formatDicomDate, formatDicomTime, SEX_MAP } from '@/utils'
import { useNavigate } from 'react-router-dom'
import type { ColumnsType } from 'antd/es/table'

const { Text } = Typography

export default function StudyListPage() {
  const navigate = useNavigate()
  const [loading, setLoading] = useState(false)
  const [studies, setStudies] = useState<Study[]>([])
  const [total, setTotal] = useState(0)
  const [page, setPage] = useState(1)
  const [pageSize, setPageSize] = useState(20)

  const [query, setQuery] = useState<StudyQuery>({
    patientName: '',
    modality: '',
    reportStatus: '',
  })

  const fetchStudies = async () => {
    setLoading(true)
    try {
      const res = await studyApi.getList({
        ...query,
        page: page - 1,
        size: pageSize,
      })
      setStudies(res.data.content)
      setTotal(res.data.totalElements)
    } catch (error) {
      console.error('获取检查列表失败:', error)
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    fetchStudies()
  }, [page, pageSize])

  const columns: ColumnsType<Study> = [
    {
      title: '患者 ID',
      dataIndex: 'patientId',
      width: 120,
      fixed: 'left',
    },
    {
      title: '患者姓名',
      dataIndex: 'patientName',
      width: 120,
      render: (name, record) => (
        <Text strong>{name}</Text>
      ),
    },
    {
      title: '性别',
      dataIndex: 'patientSex',
      width: 60,
      render: (sex) => SEX_MAP[sex] || '-',
    },
    {
      title: '检查日期',
      dataIndex: 'studyDate',
      width: 120,
      render: (date) => formatDicomDate(date),
    },
    {
      title: '检查时间',
      dataIndex: 'studyTime',
      width: 100,
      render: (time) => formatDicomTime(time),
    },
    {
      title: '模态类型',
      dataIndex: 'modalitiesInStudy',
      width: 100,
      render: (modality) => (
        <Tag color="blue">{modality || '-'}</Tag>
      ),
    },
    {
      title: '检查描述',
      dataIndex: 'studyDescription',
      ellipsis: true,
      minWidth: 200,
    },
    {
      title: '报告状态',
      dataIndex: 'reportStatus',
      width: 100,
      render: (status) => {
        const config = REPORT_STATUS_MAP[status] || { text: '未知', color: 'default' }
        return <Tag color={config.color}>{config.text}</Tag>
      },
    },
    {
      title: '操作',
      key: 'action',
      width: 150,
      fixed: 'right',
      render: (_, record) => (
        <Space>
          <Button
            type="link"
            size="small"
            onClick={() => navigate(`/studies/${record.id}`)}
          >
            查看
          </Button>
          <Button
            type="link"
            size="small"
            onClick={() => navigate(`/report/${record.id}`)}
          >
            报告
          </Button>
        </Space>
      ),
    },
  ]

  const handleSearch = () => {
    setPage(1)
    fetchStudies()
  }

  const handleReset = () => {
    setQuery({})
    setPage(1)
  }

  return (
    <div>
      <div style={{ marginBottom: 16 }}>
        <Space wrap>
          <Input
            placeholder="患者姓名"
            value={query.patientName}
            onChange={(e) => setQuery({ ...query, patientName: e.target.value })}
            onPressEnter={handleSearch}
            style={{ width: 150 }}
          />
          <Select
            placeholder="模态类型"
            value={query.modality}
            onChange={(value) => setQuery({ ...query, modality: value })}
            style={{ width: 120 }}
            allowClear
            options={[
              { label: 'CT', value: 'CT' },
              { label: 'MR', value: 'MR' },
              { label: 'DR', value: 'DR' },
              { label: 'CR', value: 'CR' },
              { label: 'US', value: 'US' },
            ]}
          />
          <Select
            placeholder="报告状态"
            value={query.reportStatus}
            onChange={(value) => setQuery({ ...query, reportStatus: value })}
            style={{ width: 120 }}
            allowClear
            options={[
              { label: '未报告', value: 'NONE' },
              { label: '草稿', value: 'DRAFT' },
              { label: '已审核', value: 'AUDITED' },
              { label: '已发布', value: 'PUBLISHED' },
            ]}
          />
          <Button type="primary" icon={<SearchOutlined />} onClick={handleSearch}>
            搜索
          </Button>
          <Button icon={<ReloadOutlined />} onClick={handleReset}>
            重置
          </Button>
        </Space>
      </div>

      <Table
        columns={columns}
        dataSource={studies}
        rowKey="id"
        loading={loading}
        scroll={{ x: 1200 }}
        pagination={{
          current: page,
          pageSize,
          total,
          showSizeChanger: true,
          showTotal: (t) => `共 ${t} 条`,
          onChange: (p, s) => {
            setPage(p)
            setPageSize(s)
          },
        }}
      />
    </div>
  )
}
