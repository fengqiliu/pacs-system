import { useState, useEffect } from 'react'
import { useParams, useNavigate } from 'react-router-dom'
import {
  Descriptions, Card, Tabs, List, Image, Button, Space,
  Typography, Divider, Tag, message
} from 'antd'
import { FileImageOutlined, ClockCircleOutlined, UserOutlined } from '@ant-design/icons'
import { studyApi, type Study } from '@/services/api'
import { REPORT_STATUS_MAP, formatDicomDate, formatDicomTime, SEX_MAP, MODALITY_MAP } from '@/utils'

const { Text, Title } = Typography

export default function StudyDetailPage() {
  const { id } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const [loading, setLoading] = useState(true)
  const [study, setStudy] = useState<Study | null>(null)

  useEffect(() => {
    if (id) {
      studyApi.getById(parseInt(id))
        .then((res) => setStudy(res.data))
        .catch((err) => {
          console.error(err)
          message.error('获取检查详情失败')
        })
        .finally(() => setLoading(false))
    }
  }, [id])

  if (!study) return null

  return (
    <div>
      <Card style={{ marginBottom: 16 }}>
        <Title level={4} style={{ marginBottom: 16 }}>检查详情</Title>
        <Descriptions bordered column={3}>
          <Descriptions.Item label="患者 ID">{study.patientId}</Descriptions.Item>
          <Descriptions.Item label="患者姓名">{study.patientName}</Descriptions.Item>
          <Descriptions.Item label="性别">{SEX_MAP[study.patientSex]}</Descriptions.Item>
          <Descriptions.Item label="出生日期">{formatDicomDate(study.patientBirthDate)}</Descriptions.Item>
          <Descriptions.Item label="检查日期">{formatDicomDate(study.studyDate)}</Descriptions.Item>
          <Descriptions.Item label="检查时间">{formatDicomTime(study.studyTime)}</Descriptions.Item>
          <Descriptions.Item label="模态类型">
            <Tag color="blue">{MODALITY_MAP[study.modalitiesInStudy] || study.modalitiesInStudy}</Tag>
          </Descriptions.Item>
          <Descriptions.Item label="报告状态">
            {REPORT_STATUS_MAP[study.reportStatus]?.text || study.reportStatus}
          </Descriptions.Item>
          <Descriptions.Item label="检查描述" span={3}>{study.studyDescription}</Descriptions.Item>
        </Descriptions>
      </Card>

      <Tabs
        items={study.seriesList?.map((series) => ({
          key: series.id.toString(),
          label: (
            <span>
              <FileImageOutlined />
              序列 {series.seriesNumber} - {series.seriesDescription || series.modality}
              <Tag style={{ marginLeft: 8 }}>{series.instanceCount} 幅图像</Tag>
            </span>
          ),
          children: (
            <List
              grid={{ gutter: 16, column: 6 }}
              dataSource={series.instances || []}
              renderItem={(instance) => (
                <List.Item>
                  <Card
                    hoverable
                    cover={
                      <div style={{
                        height: 200,
                        background: '#000',
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        color: '#fff',
                      }}>
                        <FileImageOutlined style={{ fontSize: 48 }} />
                      </div>
                    }
                    actions={[
                      <Button
                        key="view"
                        type="link"
                        onClick={() => navigate(`/viewer/${series.id}?instance=${instance.id}`)}
                      >
                        查看
                      </Button>,
                    ]}
                  >
                    <Card.Meta
                      title={`图像 ${instance.instanceNumber}`}
                      description={instance.dimension}
                    />
                  </Card>
                </List.Item>
              )}
            />
          ),
        })) || []}
      />
    </div>
  )
}
