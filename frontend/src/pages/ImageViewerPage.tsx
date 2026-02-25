import { useEffect, useRef, useState } from 'react'
import { useParams, useSearchParams } from 'react-router-dom'
import { Button, Space, Slider, Card } from 'antd'
import {
  ZoomInOutlined,
  ZoomOutOutlined,
  ReloadOutlined,
  LeftOutlined,
  RightOutlined,
} from '@ant-design/icons'

export default function ImageViewerPage() {
  const { seriesId } = useParams<{ seriesId: string }>()
  const [searchParams] = useSearchParams()
  const instanceId = searchParams.get('instance')

  const viewerRef = useRef<HTMLDivElement>(null)
  const [zoom, setZoom] = useState(100)
  const [currentImage, setCurrentImage] = useState(0)

  // TODO: 集成 Cornerstone.js 实现 DICOM 图像查看
  // 当前为简化版本，实际使用时需要完整集成 Cornerstone

  useEffect(() => {
    // 初始化查看器
    if (viewerRef.current) {
      // 这里应该初始化 Cornerstone viewport
      console.log('初始化图像查看器，seriesId:', seriesId, 'instanceId:', instanceId)
    }
  }, [seriesId, instanceId])

  const handleZoomChange = (value: number | number[]) => {
    setZoom(Array.isArray(value) ? value[0] : value)
  }

  return (
    <div style={{ height: 'calc(100vh - 128px)', display: 'flex', flexDirection: 'column' }}>
      {/* 工具栏 */}
      <Card style={{ marginBottom: 8, padding: '8px 16px' }}>
        <Space>
          <Button icon={<LeftOutlined />}>上一序列</Button>
          <Button icon={<RightOutlined />}>下一序列</Button>
          <Button icon={<ZoomOutOutlined />} onClick={() => setZoom(Math.max(25, zoom - 25))}>
            缩小
          </Button>
          <Slider
            value={zoom}
            min={25}
            max={400}
            step={25}
            style={{ width: 150 }}
            onChange={handleZoomChange}
          />
          <Button icon={<ZoomInOutlined />} onClick={() => setZoom(Math.min(400, zoom + 25))}>
            放大
          </Button>
          <Button icon={<ReloadOutlined />}>重置</Button>
        </Space>
      </Card>

      {/* 图像查看区域 */}
      <div
        ref={viewerRef}
        className="viewport"
        style={{
          flex: 1,
          background: '#000',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          position: 'relative',
        }}
      >
        <div
          style={{
            transform: `scale(${zoom / 100})`,
            transformOrigin: 'center center',
          }}
        >
          {/* TODO: 渲染 DICOM 图像 */}
          <div style={{
            width: 512,
            height: 512,
            background: '#1a1a1a',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            color: '#666',
            fontSize: 16,
          }}>
            DICOM 图像查看器
            <br />
            <span style={{ fontSize: 12 }}>
              (需要集成 Cornerstone.js)
            </span>
          </div>
        </div>

        {/* 图像信息叠加层 */}
        <div style={{
          position: 'absolute',
          top: 8,
          left: 8,
          color: '#fff',
          fontSize: 12,
          textShadow: '1px 1px 2px black',
        }}>
          <div>序列：{seriesId}</div>
          <div>图像：{instanceId}</div>
          <div>缩放：{zoom}%</div>
        </div>
      </div>
    </div>
  )
}
