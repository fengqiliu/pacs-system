import { useState, useEffect } from 'react'
import { useParams, useNavigate } from 'react-router-dom'
import { Card, Form, Input, Button, Space, message, Typography, Divider } from 'antd'
import { SaveOutlined, SendOutlined } from '@ant-design/icons'
import { studyApi, type Study } from '@/services/api'

const { Title } = Typography
const { TextArea } = Input

export default function ReportPage() {
  const { studyId } = useParams<{ studyId: string }>()
  const navigate = useNavigate()
  const [form] = Form.useForm()
  const [loading, setLoading] = useState(false)
  const [study, setStudy] = useState<Study | null>(null)
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    if (studyId) {
      studyApi.getById(parseInt(studyId))
        .then((res) => {
          setStudy(res.data)
          form.setFieldsValue({ reportContent: res.data.reportContent })
        })
        .catch((err) => {
          console.error(err)
          message.error('获取检查信息失败')
        })
    }
  }, [studyId])

  const handleSave = async (values: { reportContent: string }) => {
    if (!studyId) return
    setSaving(true)
    try {
      await studyApi.updateReport(parseInt(studyId), values.reportContent)
      message.success('报告已保存')
    } catch (error) {
      console.error(error)
      message.error('保存失败')
    } finally {
      setSaving(false)
    }
  }

  const handleSubmit = async () => {
    if (!studyId) return
    setLoading(true)
    try {
      // TODO: 从登录信息中获取医生姓名
      await studyApi.submitReport(parseInt(studyId), '当前医生')
      message.success('报告已提交')
      navigate(`/studies/${studyId}`)
    } catch (error) {
      console.error(error)
      message.error('提交失败')
    } finally {
      setLoading(false)
    }
  }

  if (!study) return null

  return (
    <div style={{ maxWidth: 1200, margin: '0 auto' }}>
      <Card style={{ marginBottom: 16 }}>
        <Title level={4}>患者信息</Title>
        <Space size="large">
          <span><strong>患者 ID:</strong> {study.patientId}</span>
          <span><strong>姓名:</strong> {study.patientName}</span>
          <span><strong>性别:</strong> {study.patientSex}</span>
          <span><strong>检查日期:</strong> {study.studyDate}</span>
          <span><strong>模态类型:</strong> {study.modalitiesInStudy}</span>
        </Space>
      </Card>

      <Card>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 16 }}>
          <Title level={4} style={{ margin: 0 }}>检查报告</Title>
          <Space>
            <Button onClick={() => navigate(`/studies/${studyId}`)}>
              返回
            </Button>
            <Button
              type="primary"
              icon={<SaveOutlined />}
              onClick={() => form.submit()}
              loading={saving}
            >
              保存
            </Button>
            <Button
              type="primary"
              danger
              icon={<SendOutlined />}
              onClick={handleSubmit}
              loading={loading}
            >
              提交报告
            </Button>
          </Space>
        </div>

        <Form form={form} onFinish={handleSave}>
          <Form.Item name="reportContent">
            <TextArea
              rows={20}
              placeholder="请输入检查报告内容..."
              style={{ fontFamily: 'monospace', fontSize: 14 }}
            />
          </Form.Item>
        </Form>

        <Divider />

        <div style={{ color: '#999', fontSize: 12 }}>
          <p>报告模板提示：</p>
          <ul>
            <li>检查部位：描述检查的具体部位</li>
            <li>检查方法：描述使用的检查技术和参数</li>
            <li>影像表现：详细描述影像学发现</li>
            <li>印象/诊断：给出诊断意见</li>
          </ul>
        </div>
      </Card>
    </div>
  )
}
