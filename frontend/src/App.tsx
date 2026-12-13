import { AnalysisPage } from './features/analysis/AnalysisPage'
import { Projects } from './features/projects/Projects'
import { Dashboard } from './pages/Dashboard'
import { BrowserRouter, Link, Route, Routes } from 'react-router-dom'
import { Layout } from './layouts/Layout'
import { Home } from './pages/Home'
import { Investigations } from './features/investigations/Investigations'

export function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route element={<Layout />}>
          <Route index element={<Home />} />
          <Route path="dashboard" element={<Dashboard />} />
          <Route path="projetos/:id?" element={<Projects />} />
          <Route path="investigacoes/:id/anexos/:trace/analises/:analysis" element={<AnalysisPage />} />
          <Route path="investigacoes/:id?" element={<Investigations />} />
          <Route path="*" element={<><h1>Página não encontrada</h1><Link className="accent" to="/">Voltar ao início</Link></>} />
        </Route>
      </Routes>
    </BrowserRouter>
  )
}
