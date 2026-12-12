import { Dashboard } from './pages/Dashboard'
import { BrowserRouter, Link, Route, Routes } from 'react-router-dom'
import { Layout } from './layouts/Layout'
import { Home } from './pages/Home'
import { Directory } from './pages/Directory'

export function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route element={<Layout />}>
          <Route index element={<Home />} />
          <Route path="dashboard" element={<Dashboard />} />
          <Route path="projetos" element={<Directory key="projects" resource="projects" />} />
          <Route path="investigacoes" element={<Directory key="investigations" resource="investigations" />} />
          <Route path="*" element={<><h1>Página não encontrada</h1><Link className="accent" to="/">Voltar ao início</Link></>} />
        </Route>
      </Routes>
    </BrowserRouter>
  )
}
