# Projetos locais

A API é de uso local e não exige login. Qualquer processo local com acesso HTTP pode consultar os registros e obter uma sessão. Mantenha a API e o Vite em loopback. O CSRF protege as operações de escrita no navegador.

Antes de iniciar o backend, escolha uma raiz absoluta que contenha apenas projetos autorizados. Exemplo a partir da raiz do Bug Detective para autorizar somente este projeto e seus subdiretórios:

```bash
export BUG_DETECTIVE_SOURCE_ROOT="$(pwd -P)"
./dev-backend.sh
```

Sem a variável, criação e edição retornam 422 para entradas válidas. O caminho enviado deve apontar para a raiz ou um subdiretório existente, legível e acessível. O cadastro armazena o caminho real, sem indexar arquivos. A autorização deverá ser verificada novamente antes de ler arquivos em etapas futuras.

| Método | Rota | Resultado |
| --- | --- | --- |
| GET | /api/v1/csrf | Token e nome do cabeçalho da sessão |
| POST | /api/v1/projects | 201, projeto e cabeçalho Location |
| GET | /api/v1/projects?name=erp&page=0&size=20 | 200, items, total, page e size |
| GET | /api/v1/projects/{id} | 200 ou 404 |
| PUT | /api/v1/projects/{id} | 200, substitui os dados editáveis |
| DELETE | /api/v1/projects/{id} | 204, arquiva e preserva as versões |

A busca usa parte do nome sem distinguir maiúsculas de minúsculas. A página começa em zero, com 20 itens por padrão e até 100. Os resultados são ordenados por nome e UUID. Projetos arquivados ficam fora da listagem e retornam 404 nas operações por ID.

## Exemplo no console do navegador

Abra a interface local do Vite. Ajuste sourcePath ao diretório autorizado. Este exemplo cria um registro no banco local.

```js
const csrf = await (await fetch('/api/v1/csrf')).json()
const response = await fetch('/api/v1/projects', {
  method: 'POST',
  headers: { 'Content-Type': 'application/json', [csrf.headerName]: csrf.token },
  body: JSON.stringify({
    name: 'Bug Detective',
    description: 'Projeto de desenvolvimento',
    sourcePath: '/caminho/absoluto/bug-detective'
  })
})
console.log(response.status, await response.json())
```

Use o mesmo cookie de sessão e cabeçalho CSRF em POST, PUT e DELETE. Solicite um novo token se a sessão expirar. POST e PUT exigem name com até 160 caracteres e sourcePath. A descrição é opcional e sua omissão no PUT limpa o valor anterior.

## Versões de projetos • etapa 1.5

Use a base /api/v1/projects/{projectId}/versions para um projeto ativo. Substitua os identificadores pelos UUIDs retornados pela API. Ambos os POST exigem o mesmo mecanismo CSRF do cadastro de projetos.

| Método e caminho relativo à base | Resultado |
| --- | --- |
| POST na base | Registra uma revisão informada pelo usuário |
| POST /git | Lê a referência HEAD do diretório cadastrado, sem corpo |
| GET ?page=0&size=20 | Lista versões da mais recente para a mais antiga, até 100 por página |
| GET /{id} | Consulta uma versão pelo projeto e pelo identificador da versão |

Exemplo de corpo para o POST manual:

```json
{"revision":"release-2026.12","branch":"release"}
```

A revisão manual é obrigatória e aceita até 512 caracteres. A branch é opcional e aceita até 4096. Espaços nas extremidades são removidos. A revisão é comparada como texto e precisa ser única dentro do projeto, independentemente da branch. O cadastro manual funciona sem Git e não verifica se a revisão existe.

Os dois modos retornam 201 com Location e os campos id, projectId, revision, branch e createdAt. Use id como projectVersionId ao criar uma investigação. Os erros seguem ProblemDetail para entrada inválida (400), projeto ausente ou arquivado ou versão fora do projeto (404), duplicidade (409) e Git indisponível (422).

O modo Git revalida a raiz autorizada e lê apenas referências locais de um diretório .git convencional. Aceita HEAD destacado (branch nula), referências soltas e packed-refs de até 8 MiB. Usa JGit para validar nome de referência e identificador SHA-1. Não verifica a existência do objeto, não inclui modificações sem commit e não cria snapshot. Worktrees com arquivo .git, reftable e SHA-256 exigem cadastro manual. Não usa rede ou comandos Git.

## Interface de projetos • etapa 1.10

Em Projetos, clique em Novo projeto e informe nome e diretório absoluto na máquina do backend. O servidor confere a raiz autorizada. A descrição é opcional. Ao salvar, a interface abre /projetos/{id}. Use o link Projetos nessa página para retornar à busca e à página anteriores.

Em Histórico de versões, escolha Nova versão para informar a revisão ou Usar Git para confirmar a leitura do HEAD. Se o projeto não tiver diretório, edite o cadastro antes de usar Git. Uma rejeição mantém o formulário aberto. Consulte os limites e as restrições do modo Git acima.

Arquivar pede confirmação, preserva as versões e retira o projeto da lista ativa. O histórico de investigações permanece visível, somente para leitura. O dashboard consulta os dados atualizados quando aberto novamente.

## Pacotes da aplicação

A migração V6 adiciona a coluna opcional project.application_packages. Projetos existentes herdam os prefixos configurados no servidor para seu UUID. A raiz autorizada e a verificação da revisão Git continuam independentes dos pacotes.

Em **Projetos → Novo projeto** ou **Editar**, digite um prefixo por linha. Por exemplo, `br.com.oldtown.pharma` inclui `br.com.oldtown.pharma.order`. O formulário ignora linhas vazias e duplicatas. Os nomes diferenciam maiúsculas e minúsculas e não admitem curingas, palavras reservadas ou caminhos. Limites de 50 entradas e 255 caracteres por pacote.

### POST e PUT

| Entrada JSON | Efeito |
| --- | --- |
| `"applicationPackages": ["br.com.loja", "com.erp"]` | Substitui os prefixos do servidor para o projeto |
| `"applicationPackages": []` | Desativa os prefixos da aplicação neste projeto |
| `"inheritPackages": true` | Restaura o padrão do servidor, com precedência sobre a lista |
| Campos ausentes | Herda na criação e conserva a configuração no PUT |

A resposta traz a lista efetiva em applicationPackages, por ordem decrescente de comprimento, e a origem em inheritPackages. Para migrar uma configuração já herdada, clique em **Copiar para o projeto** e **Salvar alterações** antes de remover os argumentos antigos. Confira a origem nos detalhes.

Novas análises usam a configuração salva sem reiniciar o serviço. Use **Reprocessar** para obter outra análise de um anexo antigo. O histórico mantém os resultados anteriores. A consulta ao código revalida o escopo atual e pode ficar indisponível se o pacote for removido.
