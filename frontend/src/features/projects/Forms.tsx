import { useEffect, useRef, type ReactNode } from 'react'
import { useMutation } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { X } from 'lucide-react'
import { ApiError } from '../../services/http'
import { addVersion, archiveProject, projectInput, saveProject, versionInput, type Project } from '../../services/projects'

type Close = { close: () => void }

export function Dialog({ title, close, busy, children }: Close & { title: string, busy: boolean, children: ReactNode }) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const dialog = ref.current!
    dialog.showModal()
    return () => dialog.close()
  }, [])
  return <dialog className="project-modal" ref={ref} aria-labelledby="modal-title"
    onCancel={event => { event.preventDefault(); if (!busy) close() }}>
    <div className="project-bar">
      <h2 id="modal-title">{title}</h2>
      <button aria-label="Fechar" disabled={busy} onClick={close}><X size={19}/></button>
    </div>
    {children}
  </dialog>
}

export function Failure({ error }: { error: unknown }) {
  if (!error) return null
  return <div role="alert" className="form-error">
    {error instanceof ApiError ? error.message : 'Não foi possível concluir a operação. Verifique a conexão e tente novamente.'}
    {error instanceof ApiError && error.fields?.map(({ field, message }, index) =>
      <div key={index}>{field} · {message}</div>)}
  </div>
}

export function Actions({ close, busy, label, danger }: Close & { busy: boolean, label: string, danger?: boolean }) {
  return <div className="form-actions">
    <button type="button" onClick={close} disabled={busy}>Cancelar</button>
    <button type="submit" className={danger ? 'danger' : 'primary'} disabled={busy}>
      {busy ? 'Processando…' : label}
    </button>
  </div>
}

export function ProjectForm({ project, close, saved }: Close & { project?: Project, saved: (item: Project) => void }) {
  const { register, handleSubmit, setValue, watch, formState: { errors } } = useForm({
    resolver: zodResolver(projectInput),
    defaultValues: { name: project?.name ?? '', sourcePath: project?.sourcePath ?? '', description: project?.description ?? '',
      packageText: project?.applicationPackages.join('\n') ?? '', inheritPackages: project?.inheritPackages ?? true },
  })
  const mutation = useMutation({
    mutationFn: (input: Parameters<typeof saveProject>[0]) => saveProject(input, project?.id), onSuccess: saved,
  })
  return <Dialog title={project ? 'Editar projeto' : 'Novo projeto'} close={close} busy={mutation.isPending}>
    <form onSubmit={handleSubmit(values => mutation.mutate(values))} noValidate>
      <label>Nome do projeto<input {...register('name')} maxLength={160} placeholder="Ex. Sistema de vendas" required/>
        {errors.name && <span role="alert">{errors.name.message}</span>}</label>
      <label>Diretório do código-fonte<input {...register('sourcePath')} placeholder="/caminho/absoluto/do/projeto" required/>
        <span>Use uma pasta dentro da raiz autorizada no backend.</span>
        {errors.sourcePath && <span role="alert">{errors.sourcePath.message}</span>}</label>
      <label>Pacotes da aplicação
        <textarea {...register('packageText', { onChange: () => setValue('inheritPackages', false) })}
          rows={3} spellCheck={false} placeholder="br.com.exemplo" aria-label="Pacotes da aplicação"/>
        <span>Um pacote por linha, sem .* no final. Os subpacotes já estão incluídos.</span>
        {errors.packageText && <span role="alert">{errors.packageText.message}</span>}
      </label>
      <div className="package-mode">
        {watch('inheritPackages') ? <>
          <span>Usando o padrão do servidor.</span>
          {project?.inheritPackages && project.applicationPackages.length > 0 &&
            <button type="button" className="accent" onClick={() => setValue('inheritPackages', false)}>
              Copiar para o projeto
            </button>}
        </> : <>
          <span>{watch('packageText')?.trim() ? 'Configuração deste projeto.' : 'Sem pacotes da aplicação.'}</span>
          <button type="button" className="accent" onClick={() => {
            setValue('packageText', project?.inheritPackages ? project.applicationPackages.join('\n') : '', { shouldValidate: true })
            setValue('inheritPackages', true)
          }}>Usar padrão do servidor</button>
        </>}
      </div>
      <label>Descrição (opcional)<textarea {...register('description')} rows={3}/></label>
      <Failure error={mutation.error}/>
      <Actions close={close} busy={mutation.isPending} label={project ? 'Salvar alterações' : 'Cadastrar projeto'}/>
    </form>
  </Dialog>
}

export function VersionForm({ project, git, close, saved }: Close & { project: Project, git: boolean, saved: () => void }) {
  const { register, handleSubmit, formState: { errors } } = useForm({
    resolver: zodResolver(versionInput), defaultValues: { revision: '', branch: '' },
  })
  const mutation = useMutation({
    mutationFn: (input: Parameters<typeof addVersion>[1]) => addVersion(project.id, input),
    onSuccess: () => saved(),
  })
  return <Dialog title={git ? 'Registrar HEAD do Git' : 'Nova versão manual'} close={close} busy={mutation.isPending}>
    <form noValidate onSubmit={git ? event => { event.preventDefault(); mutation.mutate(undefined) }
      : handleSubmit(values => mutation.mutate(values))}>
      {git ? <p>O backend lerá a referência HEAD em <code>{project.sourcePath}</code>. Alterações sem commit ficam fora da revisão.</p> : <>
        <label>Revisão<input {...register('revision')} maxLength={512} placeholder="Ex. v1.0.0" required/>
          {errors.revision && <span role="alert">{errors.revision.message}</span>}</label>
        <label>Branch (opcional)<input {...register('branch')} maxLength={4096} placeholder="Ex. master"/>
          {errors.branch && <span role="alert">{errors.branch.message}</span>}</label>
      </>}
      <Failure error={mutation.error}/>
      <Actions close={close} busy={mutation.isPending} label={git ? 'Registrar HEAD' : 'Cadastrar versão'}/>
    </form>
  </Dialog>
}

export function ArchiveForm({ project, close, saved }: Close & { project: Project, saved: () => void }) {
  const mutation = useMutation({ mutationFn: () => archiveProject(project.id), onSuccess: () => saved() })
  return <Dialog title="Arquivar projeto?" close={close} busy={mutation.isPending}>
    <form onSubmit={event => { event.preventDefault(); mutation.mutate() }}>
      <p>O projeto <strong>{project.name}</strong> sairá da lista de ativos. As versões serão preservadas e as investigações ficarão disponíveis apenas para leitura.</p>
      <Failure error={mutation.error}/>
      <Actions close={close} busy={mutation.isPending} label="Confirmar arquivamento" danger/>
    </form>
  </Dialog>
}
