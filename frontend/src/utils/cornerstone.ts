import { createRoot } from 'react-dom/client'
import * as cornerstone from 'cornerstone-core'
import * as cornerstoneMath from 'cornerstone-math'
import * as cornerstoneTools from 'cornerstone-tools'
import ExternalTool from 'cornerstone-tools/externalTool'
import * as dicomParser from 'dicom-parser'

// 初始化 Cornerstone
export function initCornerstone() {
  cornerstone.externalImageLoader = cornerstoneWebImageLoader.externalImageLoader
  cornerstone.fileImageLoader = cornerstoneWebImageLoader.fileImageLoader
  
  // 初始化 DICOM 解析器
  cornerstoneDICOMImageLoader.configure({
    useWebWorkers: true,
    decodeConfig: {
      convertFloatPixelDataToInt: false,
    },
  })
  
  // 初始化 Web Worker
  const config = {
    maxWebWorkers: navigator.hardwareConcurrency || 4,
    startWebWorkersOnDemand: true,
    taskConfiguration: {
      decodeTask: {
        initializeCodecsOnStartup: true,
        strict: false,
      },
    },
  }
  cornerstoneDICOMImageLoader.webWorkerManager.initialize(config)
  
  // 初始化 Cornerstone Tools
  cornerstoneTools.external.cornerstone = cornerstone
  cornerstoneTools.external.Hammer = Hammer
  cornerstoneTools.external.cornerstoneMath = cornerstoneMath
  
  cornerstoneTools.init()
  
  // 添加工具
  const tools = [
    cornerstoneTools.WwwcTool,
    cornerstoneTools.PanTool,
    cornerstoneTools.ZoomTool,
    cornerstoneTools.LengthTool,
    cornerstoneTools.AngleTool,
    cornerstoneTools.ProbeTool,
    cornerstoneTools.RectangleRoiTool,
    cornerstoneTools.EllipticalRoiTool,
    cornerstoneTools.StackScrollTool,
    cornerstoneTools.PlayClipTool,
  ]
  
  tools.forEach((tool) => {
    cornerstoneTools.addTool(tool)
  })
  
  // 设置默认工具
  cornerstoneTools.setToolActive('Wwwc', { mouseButtonMask: 1 })
  cornerstoneTools.setToolActive('Pan', { mouseButtonMask: 2 })
  cornerstoneTools.setToolActive('Zoom', { mouseButtonMask: 4 })
}

// 注意：需要安装 cornerstone-web-image-loader 和 cornerstone-wado-image-loader
// 这里仅做类型声明
export const cornerstoneWebImageLoader = {
  externalImageLoader: null,
  fileImageLoader: null,
}

export const cornerstoneDICOMImageLoader = {
  configure: () => {},
  webWorkerManager: {
    initialize: () => {},
  },
}

export const Hammer = null
