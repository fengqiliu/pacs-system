import { useState, useEffect } from 'react'
import { Table, Input, Button, Space, Typography } from 'antd'
import { SearchOutlined, ReloadOutlined } from '@ant-design/icons'
import { patientApi, type Patient } from '@/services/api'
import { useNavigate } from 'react-router-dom'
import type { ColumnsType } from 'antd/es/table'

const { Text } = Typography

export default function PatientListPage() {
  const navigate = useNavigate()
  const [loading, setLoading] = useState(false)
  const [patients, setPatients] = useState<Patient[]>([])
  const [total, setTotal] = useState(0)
  const [page, setPage] = useState(1)
  const [pageSize, setPageSize] = useState(20)
  const [keyword, setKeyword] = useState('')

  const fetchPatients = async () => {
    setLoading(true)
    try {
      const res = await patientApi.getList({
        keyword,
        page: page - 1,
        size: pageSize,
      })
      setPatients(res.data.content)
      setTotal(res.data.totalElements)
    } catch (error) {
      console.error('获取患者列表失败:', error)
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    fetchPatients()
  }, [page, pageSize])

  const columns: ColumnsType<Patient> = [
    {
      title: '患者 ID',
      dataIndex: 'patientId',
      width: 150,
    },
    {
      title: '姓名',
      dataIndex: 'patientName',
      width: 120,
      render: (name) => <Text strong>{name}</Text>,
    },
    {
      title: '性别',
      dataIndex: 'patientSex',
      width: 60,
    },
    {
      title: '出生日期',
      dataIndex: 'patientBirthDate',
      width: 120,
    },
    {
      title: '年龄',
      dataIndex: 'patientAge',
      width: 80,
    },
    {
      title: '电话',
      dataIndex: 'phone',
      width: 130,
    },
    {
      title: '检查次数',
      dataIndex: 'studyCount',
      width: 100,
      sorter: (a, b) => (a.studyCount || 0) - (b.studyCount || 0),
    },
    {
      title: '操作',
      key: 'action',
      width: 150,
      render: (_, record) => (
        <Space>
          <Button
            type="link"
            size="small"
            onClick={() => navigate(`/studies?patientId=${record.patientId}`)}
          >
            检查列表
          </Button>
          <Button type="link" size="small">
            详情
          </Button>
        </Space>
      ),
    },
  ]

  const handleSearch = () => {
    setPage(1)
    fetchPatients()
  }

  return (
    <div>
      <div style={{ marginBottom: 16 }}>
        <Space>
          <Input
            placeholder="搜索患者 ID、姓名、电话"
            value={keyword}
            onChange={(e) => setKeyword(e.target.value)}
            onPressEnter={handleSearch}
            style={{ width: 300 }}
          />
          <Button type="primary" icon={<SearchOutlined />} onClick={handleSearch}>
            搜索
          </Button>
          <Button icon={<ReloadOutlined />} onClick={() => { setKeyword(''); setPage(1); }}>
            重置
          </Button>
        </Space>
      </div>

      <Table
        columns={columns}
        dataSource={patients}
        rowKey="id"
        loading={loading}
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
