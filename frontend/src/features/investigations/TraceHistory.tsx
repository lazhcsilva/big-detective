import { TraceActions } from '../analysis/History'
import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { FileCode2, Plus } from 'lucide-react'
import { attach, readTrace, traces, traceBytes, traceInput, traceLimit } from '../../services/investigations'
import { Dialog, Actions, Failure } from '../projects/Forms'
import { Pager, Retry } from '../projects/Projects'

function TraceView({ id, traceId, close }: { id: string, traceId: string, close: () => void }) {
  const query = useQuery({
    queryKey: ['trace', id, traceId], queryFn: () => readTrace(id, traceId), gcTime: 0, retry: false,
  })
  return <Dialog title="Stack trace" close={close} busy={false}>
    {query.isPending ? <p role="status">Carregando…</p> : query.isError
      ? <Retry error={query.error} retry={query.refetch}/> : <>
        {query.data.redacted && <p>Linhas sensíveis substituídas por ***.</p>}
        <pre tabIndex={0}>{query.data.content}</pre>
      </>}
  </Dialog>
}

function TraceForm({ id, close, saved }: { id: string, close: () => void, saved: (masked: boolean) => void }) {
  const [text, setText] = useState('')
  const [invalid, setInvalid] = useState('')
  const upload = useMutation({
    mutationFn: () => attach(id, text), gcTime: 0,
    onSuccess: item => saved(item.redacted),
  })
  return <Dialog title="Anexar stack trace" close={close} busy={upload.isPending}>
    <form onSubmit={event => {
      event.preventDefault()
      const parsed = traceInput.safeParse(text)
      if (!parsed.success) return setInvalid(parsed.error.issues[0].message)
      upload.mutate()
    }}>
      <p>Remova credenciais e dados pessoais antes de enviar. O mascaramento automático é parcial. O anexo ficará salvo sem expiração.</p>
      <label>Texto da exceção<textarea className="trace-input" rows={10} spellCheck={false} required
        disabled={upload.isPending} value={text} onChange={event => { setText(event.target.value); setInvalid('') }}/>
        <span>{traceBytes(text).toLocaleString('pt-BR')} / {traceLimit.toLocaleString('pt-BR')} bytes · UTF-8</span>
        {invalid && <span role="alert">{invalid}</span>}</label>
      <Failure error={upload.error}/>
      <Actions close={close} busy={upload.isPending} label="Salvar anexo"/>
    </form>
  </Dialog>
}

export function TraceHistory({ id, open }: { id: string, open: boolean }) {
  const [page, setPage] = useState(0)
  const [selected, select] = useState('')
  const [message, setMessage] = useState('')
  const cache = useQueryClient()
  const history = useQuery({ queryKey: ['traces', id, page], queryFn: () => traces(id, page), retry: false })
  const close = () => select('')
  return <section>
    <div className="project-bar"><h2>Stack traces {history.data && '(' + history.data.total + ')'}</h2>
      {open && <button className="primary" onClick={() => { setMessage(''); select('new') }}><Plus size={16}/>Anexar stack trace</button>}
    </div>
    {message && <p role="status" className="project-notice">{message}</p>}
    {history.isPending ? <p role="status">Carregando anexos…</p> : history.isError
      ? <Retry error={history.error} retry={history.refetch}/> : <>
        {history.data.items.length === 0 ? <p>Nenhum stack trace anexado.</p> :
          <ul className="project-list">{history.data.items.map(item => <li className="trace-entry" key={item.id}>
            <button className="trace-row" onClick={() => select(item.id)}>
              <FileCode2 size={18}/>{new Date(item.createdAt).toLocaleString('pt-BR')}
              {item.redacted && <span className="tag">Mascarado</span>}<span className="accent">Abrir</span>
            </button>
            <TraceActions id={id} trace={item.id} open={open}/>
          </li>)}</ul>}
        <Pager page={page} total={history.data.total} change={setPage}/>
      </>}
    {selected === 'new' ? open && <TraceForm id={id} close={close} saved={masked => {
      close()
      setPage(0)
      setMessage(masked ? 'Anexo salvo com linhas mascaradas.' : 'Anexo salvo.')
      void cache.invalidateQueries({ queryKey: ['traces', id] })
    }}/> : selected && <TraceView id={id} traceId={selected} close={close}/>}
  </section>
}
