# Arquitetura inicial

O backend usa Java 21, Spring Boot 3.5.12 e Gradle 8.14.3. A linha 3.5 foi escolhida para integrar o BOM do Spring AI 1.1.3. Os módulos compartilham o processo. Crie domínio, casos de uso e adaptadores em cada pacote conforme surgir comportamento real.

- project e investigation vão gerir projetos, versões e investigações. A migração V1 cria essas três tabelas com chaves estrangeiras.
- stacktrace, sourcecode e callgraph vão interpretar exceções e mapear chamadas. JavaParser, Symbol Solver e JGit estão disponíveis.
- evidence, hypothesis e report vão registrar referências verificáveis e separar observações de inferências.
- intelligence reserva a integração com Ollama e OpenAI. Os clientes estão no classpath, sem provedores configurados ou envio de código.
- security permite apenas GET de saúde e documentação. Antes de expor operações de negócio, defina autenticação e autorização. Preserve a proteção CSRF.

React 19 usa TanStack Query e Zod na consulta de saúde. Tailwind 4 e componentes locais seguem a configuração para shadcn/ui. Monaco, React Flow, formulários, roteamento e gráficos estão instalados para as próximas telas. Ao integrar Monaco, empacote os recursos localmente.

Acesso ao código investigado deve ser somente leitura e limitado a diretórios autorizados. Não execute scripts dos projetos analisados. Lucene, pgvector e Tree-sitter ficam para etapas futuras.
