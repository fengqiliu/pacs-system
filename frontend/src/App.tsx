import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom'
import Layout from './components/Layout'
import LoginPage from './pages/LoginPage'
import StudyListPage from './pages/StudyListPage'
import StudyDetailPage from './pages/StudyDetailPage'
import PatientListPage from './pages/PatientListPage'
import ImageViewerPage from './pages/ImageViewerPage'
import ReportPage from './pages/ReportPage'

function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/" element={<Layout />}>
          <Route index element={<Navigate to="/studies" replace />} />
          <Route path="studies" element={<StudyListPage />} />
          <Route path="studies/:id" element={<StudyDetailPage />} />
          <Route path="patients" element={<PatientListPage />} />
          <Route path="viewer/:seriesId" element={<ImageViewerPage />} />
          <Route path="report/:studyId" element={<ReportPage />} />
        </Route>
      </Routes>
    </BrowserRouter>
  )
}

export default App
