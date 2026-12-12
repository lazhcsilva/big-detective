import { ArrowRight, Bug, ScanSearch, FolderGit2, GitBranch, Layers3 } from 'lucide-react'
import { Link } from 'react-router-dom'
import { version } from "../../package.json"

function Radar() {
  return <div className="radar" aria-hidden="true">
    <svg viewBox="0 0 360 280" fill="none">
      <defs>
        <pattern id="dots" width="14" height="14" patternUnits="userSpaceOnUse">
          <circle cx="7" cy="7" r="1" fill="#67edcf" opacity=".32" />
        </pattern>
        <linearGradient id="beam" x1="0" x2="1" y1="0" y2="1">
          <stop stopColor="#47ebc8" stopOpacity=".02"/><stop offset="1" stopColor="#47ebc8" stopOpacity=".44"/>
        </linearGradient>
      </defs>
      <path fill="url(#dots)" d="M0 0h360v280H0z"/>
      <g stroke="#51d9bd" strokeOpacity=".32">
        {[48, 80, 112, 144].map(r => <circle key={r} cx="180" cy="140" r={r} />)}
        <path d="M180 0v280M0 140h360"/>
        <circle cx="180" cy="140" r="102" strokeDasharray="2 7" />
      </g>
      <path d="M180 140V28a112 112 0 0 1 102 66z" fill="url(#beam)" />
      <path d="M180 140l102-46" stroke="#67fadd" />
      {[[102,75],[254,105],[137,207],[299,166]].map(([x,y]) =>
        <g key={x} fill="#67fadd"><circle cx={x} cy={y} r="8" opacity=".14"/><circle cx={x} cy={y} r="3"/></g>)}
      <circle cx="180" cy="140" r="37" fill="#113932" stroke="#63ebcf" />
    </svg>
    <Bug size={38} />
  </div>
}

export function Home() {
  return <>
    <section className="hero">
      <div>
        <small><Layers3 size={15}/> Área de trabalho</small>
        <h1>Central de investigação</h1>
        <p>Consulte seus projetos e acompanhe a investigação de falhas em cada versão do código.</p>
        <Link className="primary" to="/investigacoes">Ver investigações <ArrowRight size={17} /></Link>
      </div>
      <Radar />
    </section>
    <h2>Acesso rápido</h2>
    <div className="cards">
      <Link to="/projetos"><FolderGit2 /><ArrowRight /><h3>Projetos</h3>
        <p>Localize os projetos cadastrados no ambiente local.</p></Link>
      <Link to="/investigacoes"><ScanSearch /><ArrowRight /><h3>Investigações</h3>
        <p>Consulte o histórico e o andamento de cada caso.</p></Link>
    </div>
    <footer><GitBranch size={15} /> Bug Detective <span>v{version}</span></footer>
  </>
}
